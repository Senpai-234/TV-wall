package de.senpai234.tvwall

import android.app.Activity
import android.app.Application
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.Inet4Address

/**
 * Holds the media library and runs the upload server while any of our screens or the
 * screensaver is visible.
 * Fire OS may kill the app in standby; then the server simply starts again with the next screen.
 */
class TvWallApp : Application() {

    /** What the start screen shows about the upload portal. */
    sealed interface PortalState {
        data object Starting : PortalState
        data object NoNetwork : PortalState
        data class Ready(val url: String) : PortalState
        data object Failed : PortalState
    }

    lateinit var library: MediaLibrary
        private set
    lateinit var settings: SettingsStore
        private set

    private val _portal = MutableStateFlow<PortalState>(PortalState.Starting)
    val portal: StateFlow<PortalState> = _portal.asStateFlow()

    @Volatile private var server: UploadServer? = null
    @Volatile private var ip: String? = null
    private var visibleScreens = 0

    override fun onCreate() {
        super.onCreate()
        library = MediaLibrary(this)
        settings = SettingsStore(this)
        watchNetwork()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = screenShown()
            override fun onActivityStopped(activity: Activity) = screenHidden()
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** Called by every screen when it becomes visible; the first one starts the server. */
    fun screenShown() {
        if (visibleScreens++ == 0) startServer()
    }

    /** Counterpart of [screenShown]; the last screen to go stops the server. */
    fun screenHidden() {
        if (--visibleScreens == 0) stopServer()
    }

    private fun startServer() {
        if (server != null) return
        // Port 8080 first; if another app uses it, try the next few.
        for (port in UploadServer.DEFAULT_PORT until UploadServer.DEFAULT_PORT + 10) {
            val s = UploadServer(port, library, assets)
            try {
                // Generous read timeout: phones on weak Wi-Fi pause between upload chunks.
                s.start(30_000, true)
                server = s
                updatePortal()
                return
            } catch (e: IOException) {
                Log.w(TAG, "Port $port not available", e)
            }
        }
        _portal.value = PortalState.Failed
    }

    private fun stopServer() {
        server?.stop()
        server = null
        _portal.value = PortalState.Starting
    }

    @Synchronized
    private fun updatePortal() {
        val s = server ?: return
        val address = ip
        _portal.value = if (address == null) PortalState.NoNetwork
        else PortalState.Ready("http://$address:${s.listeningPort}")
    }

    /** Tracks the TV's IPv4 address, so the shown address stays right after a network change. */
    private fun watchNetwork() {
        val cm = getSystemService(ConnectivityManager::class.java)
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                ip = lp.linkAddresses.map { it.address }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
                updatePortal()
            }
            override fun onLost(network: Network) {
                ip = null
                updatePortal()
            }
        })
    }

    companion object {
        private const val TAG = "TvWallApp"
    }
}
