package de.senpai234.tvwall

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings as SystemSettings
import android.util.Log

/**
 * Reads and, if allowed, changes the system's screensaver settings.
 *
 * Changing them needs WRITE_SECURE_SETTINGS. Apps cannot request it in a dialog; it is
 * granted once with `adb shell pm grant …` (see the guide on the screensaver screen).
 * Without it the app still works, the user then picks the screensaver in the system menu.
 */
object ScreensaverSetup {

    // Hidden Settings.Secure keys, stable since Android 4.2 and used by Fire OS as well.
    private const val ENABLED = "screensaver_enabled"
    private const val COMPONENTS = "screensaver_components"
    private const val PREFS = "screensaver"
    private const val PREVIOUS = "previous_component"
    private const val TAG = "ScreensaverSetup"

    sealed interface Status {
        data object Ours : Status
        data object Other : Status
        /** The system does not let us read the setting. */
        data object Unknown : Status
    }

    /** Start delays offered when the app may change it, in minutes. */
    val DELAY_MINUTES = listOf(1, 2, 5, 10, 15, 30, 60)

    fun component(context: Context) = ComponentName(context, TvWallDream::class.java).flattenToString()

    fun isFireTv(context: Context) = context.packageManager.hasSystemFeature("amazon.hardware.fire_tv")

    fun canWrite(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun status(context: Context): Status = try {
        val current = SystemSettings.Secure.getString(context.contentResolver, COMPONENTS)
        val enabled = SystemSettings.Secure.getInt(context.contentResolver, ENABLED, 1) == 1
        // The setting may hold several components separated by commas; the first one is used.
        val first = current?.split(',')?.firstOrNull()?.let(ComponentName::unflattenFromString)
        if (enabled && first?.flattenToString() == component(context)) Status.Ours else Status.Other
    } catch (e: SecurityException) {
        Log.w(TAG, "Cannot read screensaver setting", e)
        Status.Unknown
    }

    /** Makes TVWall the screensaver and remembers the previous one for [restore]. */
    fun activate(context: Context): Boolean = write {
        val cr = context.contentResolver
        val before = SystemSettings.Secure.getString(cr, COMPONENTS)
        if (!before.isNullOrBlank() && before != component(context)) {
            prefs(context).edit().putString(PREVIOUS, before).apply()
        }
        SystemSettings.Secure.putInt(cr, ENABLED, 1)
        SystemSettings.Secure.putString(cr, COMPONENTS, component(context))
    }

    fun previous(context: Context): String? = prefs(context).getString(PREVIOUS, null)

    /** Puts back the screensaver that was set before TVWall. */
    fun restore(context: Context): Boolean {
        val before = previous(context) ?: return false
        return write {
            SystemSettings.Secure.putString(context.contentResolver, COMPONENTS, before)
            prefs(context).edit().remove(PREVIOUS).apply()
        }
    }

    /** Idle time until the screensaver starts, in milliseconds, or null if unknown. */
    fun delayMs(context: Context): Int? =
        SystemSettings.System.getInt(context.contentResolver, SystemSettings.System.SCREEN_OFF_TIMEOUT, -1).takeIf { it > 0 }

    fun setDelayMinutes(context: Context, minutes: Int): Boolean = write {
        SystemSettings.System.putInt(context.contentResolver, SystemSettings.System.SCREEN_OFF_TIMEOUT, minutes * 60_000)
    }

    /** Opens the system's screensaver menu; false if the device has none. */
    fun openSystemSettings(context: Context): Boolean {
        for (action in listOf(SystemSettings.ACTION_DREAM_SETTINGS, SystemSettings.ACTION_DISPLAY_SETTINGS)) {
            try {
                context.startActivity(Intent(action))
                return true
            } catch (e: ActivityNotFoundException) {
                Log.i(TAG, "No activity for $action")
            } catch (e: SecurityException) {
                Log.i(TAG, "Not allowed to open $action")
            }
        }
        return false
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private inline fun write(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "Not allowed to change settings", e)
        false
    }
}
