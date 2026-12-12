package de.senpai234.tvwall

import android.webkit.MimeTypeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.net.UnknownHostException

/**
 * Downloads files from the internet into the library: from a URL the user typed (on the TV or
 * in the upload portal) and from web search results. Runs in the background while the app
 * lives; [states] shows the progress on every screen. Two downloads at a time at most, so
 * the TV's Wi-Fi stays usable for playback.
 */
class Downloader(private val http: OkHttpClient, private val library: MediaLibrary) {

    sealed interface State {
        /** [total] is -1 if the server does not say how big the file is. */
        data class Running(val label: String, val bytes: Long, val total: Long) : State
        data class Done(val name: String) : State
        data class Failed(val label: String, val reason: Reason) : State
    }

    enum class Reason { BAD_URL, NO_NETWORK, NOT_FOUND, UNSUPPORTED, NO_SPACE, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(2)

    /** Downloads by key (the URL), newest last. */
    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    /**
     * Starts a download unless the same one is already running.
     * @param fileName name in the library; null takes it from the server or the URL.
     * @param key what the progress is listed under (default: the URL); search results use
     *   their own address here, also when the real file address is looked up first.
     */
    fun start(url: String, fileName: String? = null, key: String = url.trim()) {
        val u = url.trim()
        if (_states.value[key] is State.Running && _states.value[key] != PREPARING) return
        val parsed = u.toHttpUrlOrNull()
        if (parsed == null) {
            set(key, State.Failed(fileName ?: u, Reason.BAD_URL))
            return
        }
        val label = fileName ?: parsed.pathSegments.lastOrNull { it.isNotBlank() } ?: parsed.host
        set(key, State.Running(label, 0, -1))
        scope.launch { slots.withPermit { run(u, fileName, label, key) } }
    }

    /** Shows a download as started while its real address is still being looked up. */
    fun preparing(key: String) = set(key, PREPARING)

    /** The lookup before the download failed. */
    fun failed(key: String, label: String, reason: Reason) = set(key, State.Failed(label, reason))

    /** Removes finished and failed entries from the list. */
    fun clearFinished() = _states.update { m -> m.filterValues { it is State.Running } }

    private fun run(url: String, fileName: String?, label: String, key: String) {
        val result: State = try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (resp.code == 404 || resp.code == 410) return@use State.Failed(label, Reason.NOT_FOUND)
                if (!resp.isSuccessful) return@use State.Failed(label, Reason.FAILED)
                val body = resp.body ?: return@use State.Failed(label, Reason.FAILED)
                val name = withExtension(
                    fileName ?: nameFromHeader(resp.header("Content-Disposition"))
                        ?: URLDecoder.decode(label, "UTF-8"),
                    body.contentType()?.let { "${it.type}/${it.subtype}" },
                ) ?: return@use State.Failed(label, Reason.UNSUPPORTED)
                val total = body.contentLength()
                val counting = Counting(body.byteStream()) { read -> set(key, State.Running(label, read, total)) }
                State.Done(library.save(name, total, counting))
            }
        } catch (e: MediaLibrary.LibraryException) {
            State.Failed(label, if (e.reason == MediaLibrary.Reason.NO_SPACE) Reason.NO_SPACE else Reason.UNSUPPORTED)
        } catch (e: UnknownHostException) {
            State.Failed(label, Reason.NO_NETWORK)
        } catch (e: IOException) {
            State.Failed(label, Reason.FAILED)
        } catch (e: IllegalArgumentException) {
            State.Failed(label, Reason.BAD_URL)
        }
        set(key, result)
    }

    private fun set(key: String, state: State) = _states.update { it - key + (key to state) }

    /** Reports progress at most every 512 KB, so the screens are not flooded with updates. */
    private class Counting(input: InputStream, private val onProgress: (Long) -> Unit) : FilterInputStream(input) {
        private var read = 0L
        private var reported = 0L
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                read += n
                if (read - reported >= 512 * 1024) { reported = read; onProgress(read) }
            }
            return n
        }
    }

    companion object {
        private val PREPARING = State.Running("", 0, -1)

        /** Keeps a known extension, otherwise derives one from the content type; null = not media. */
        fun withExtension(name: String, contentType: String?): String? {
            if (MediaLibrary.typeOf(name) != null) return name
            val ext = when (contentType) {
                "image/jpeg" -> "jpg"
                "video/quicktime" -> "mov"
                null -> null
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(contentType)
            } ?: return null
            val withExt = "${name.substringBeforeLast('.').ifBlank { "download" }}.$ext"
            return withExt.takeIf { MediaLibrary.typeOf(it) != null }
        }

        private fun nameFromHeader(header: String?): String? =
            header?.let { Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(it) }
                ?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
    }
}
