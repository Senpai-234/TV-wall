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
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

/**
 * Holds the media library and runs the upload server while any of our screens or the
 * screensaver is visible.
 * Fire OS may kill the app in standby; then the server simply starts again with the next screen.
 */
class TvWallApp : Application(), SingletonImageLoader.Factory {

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
    lateinit var playlists: PlaylistStore
        private set
    lateinit var downloader: Downloader
        private set
    lateinit var webSearch: WebSearch
        private set
    private lateinit var http: OkHttpClient

    private val _portal = MutableStateFlow<PortalState>(PortalState.Starting)
    val portal: StateFlow<PortalState> = _portal.asStateFlow()

    @Volatile private var server: UploadServer? = null
    @Volatile private var ip: String? = null
    private var visibleScreens = 0

    override fun onCreate() {
        super.onCreate()
        library = MediaLibrary(this)
        settings = SettingsStore(this)
        playlists = PlaylistStore(this, library)
        // Files picked for the screensaver keep up with renames, like playlists do.
        val playlistRename = library.onRenamed
        library.onRenamed = { from, to ->
            playlistRename?.invoke(from, to)
            settings.update { s -> s.copy(dreamFiles = s.dreamFiles.map { if (it == from) to else it }) }
        }
        // One HTTP client for search and downloads; generous read timeout for slow servers.
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // Wikimedia asks every app to name itself; generic library names get blocked.
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
            }
            .build()
        this.http = http
        downloader = Downloader(http, library)
        webSearch = WebSearch(this, http)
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

    /** Previews of search results load through the same client, with the same User-Agent. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .build()

    /**
     * What the screensaver (and its test) shows: the chosen playlist, else all media.
     * In the evening (schedule on) the evening playlist is used, if it has any files.
     */
    fun screensaverFiles(phase: Schedule.Phase = Schedule.phase(settings.values.value)): List<File> {
        val s = settings.values.value
        val evening = if (phase == Schedule.Phase.EVENING) playlists.files(s.eveningPlaylist) else emptyList()
        val chosen = if (evening.isNotEmpty()) evening
        else if (s.dreamPlaylist == Settings.DREAM_PICKED) s.dreamFiles.mapNotNull { library.find(it)?.file }
        else playlists.files(s.dreamPlaylist)
        val files = chosen.ifEmpty { playlists.files(PlaylistStore.ALL) }
        return if (s.dreamShuffle) files.shuffled() else files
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
            val s = UploadServer(port, this)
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
        private const val USER_AGENT = "TVWall (https://github.com/Senpai-234/TV-wall)"
    }
}
