package de.senpai234.tvwall

import android.content.res.AssetManager
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Upload portal for the local network. Serves the single page from assets/web and a small
 * JSON API that the page uses:
 *
 *   GET  /api/files                 library as JSON (name, type, size) + free space
 *   PUT  /api/upload?name=…          file content as the raw request body, streamed to disk
 *   GET  /api/thumb?name=…           JPEG preview
 *   POST /api/rename?from=…&to=…
 *   POST /api/delete?name=…
 *   POST /api/order                 body: file names, one per line
 *
 * The upload uses the raw body instead of multipart/form-data: the file is then written to
 * disk exactly as it arrives, without NanoHTTPD's temp-file copy, which matters for large
 * 4K videos on the TV's small storage.
 */
class UploadServer(
    port: Int,
    private val library: MediaLibrary,
    private val assets: AssetManager,
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        // Only answer devices in the local network (private, link-local and loopback addresses).
        if (!isLocal(session.remoteIpAddress)) return text(Response.Status.FORBIDDEN, "Nur im lokalen Netz erreichbar.")

        val method = session.method
        val uri = session.uri
        // Changing requests need a custom header. Browsers do not let other web sites send it
        // without asking first (CORS), so a foreign page cannot delete files on the TV.
        if (method != Method.GET && session.headers["x-tvwall"] != "1") {
            return text(Response.Status.FORBIDDEN, "Ungültige Anfrage.").also { it.closeConnection(true) }
        }

        return try {
            when {
                method == Method.GET && (uri == "/" || uri == "/index.html") -> page()
                method == Method.GET && uri == "/api/files" -> files()
                method == Method.GET && uri == "/api/thumb" -> thumb(param(session, "name"))
                method == Method.PUT && uri == "/api/upload" -> upload(session)
                method == Method.POST && uri == "/api/rename" -> {
                    val newName = library.rename(param(session, "from"), param(session, "to"))
                    json(JSONObject().put("name", newName))
                }
                method == Method.POST && uri == "/api/delete" -> {
                    library.delete(param(session, "name"))
                    json(JSONObject().put("ok", true))
                }
                method == Method.POST && uri == "/api/order" -> {
                    library.reorder(readText(session).lines().filter { it.isNotBlank() })
                    json(JSONObject().put("ok", true))
                }
                else -> text(Response.Status.NOT_FOUND, "Nicht gefunden.")
            }
        } catch (e: MediaLibrary.LibraryException) {
            val (status, msg) = when (e.reason) {
                MediaLibrary.Reason.UNSUPPORTED -> Response.Status.UNSUPPORTED_MEDIA_TYPE to
                    "Dateityp wird nicht unterstützt. Erlaubt: MP4, M4V, MOV, MKV, WEBM, JPG, PNG, WEBP."
                MediaLibrary.Reason.NO_SPACE -> INSUFFICIENT_STORAGE to "Der Speicher des Fernsehers ist voll."
                MediaLibrary.Reason.NOT_FOUND -> Response.Status.NOT_FOUND to "Datei nicht gefunden."
                MediaLibrary.Reason.EXISTS -> Response.Status.CONFLICT to "Eine Datei mit diesem Namen gibt es schon."
                MediaLibrary.Reason.INVALID_NAME -> Response.Status.BAD_REQUEST to "Ungültiger Name."
            }
            // The request body may not have been read completely: do not reuse the connection.
            text(status, msg).also { it.closeConnection(true) }
        } catch (e: IllegalArgumentException) {
            text(Response.Status.BAD_REQUEST, e.message ?: "Ungültige Anfrage.").also { it.closeConnection(true) }
        } catch (e: IOException) {
            text(Response.Status.INTERNAL_ERROR, "Fehler beim Speichern: ${e.message}").also { it.closeConnection(true) }
        }
    }

    private fun page(): Response {
        val bytes = assets.open("web/index.html").use { it.readBytes() }
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", bytes.inputStream(), bytes.size.toLong())
    }

    private fun files(): Response {
        val arr = JSONArray()
        library.items.value.forEach {
            arr.put(JSONObject().put("name", it.name).put("type", if (it.isVideo) "video" else "image").put("size", it.size))
        }
        return json(JSONObject().put("files", arr).put("free", library.freeBytes))
    }

    private fun thumb(name: String): Response {
        val f = library.thumbnail(name) ?: return text(Response.Status.NOT_FOUND, "Keine Vorschau.")
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", FileInputStream(f), f.length()).also {
            it.addHeader("Cache-Control", "no-cache")
        }
    }

    private fun upload(session: IHTTPSession): Response {
        val name = param(session, "name")
        val length = session.headers["content-length"]?.toLongOrNull()
            ?: throw IllegalArgumentException("Dateigröße fehlt.")
        require(length > 0) { "Die Datei ist leer." }
        val saved = library.save(name, length, session.inputStream)
        return json(JSONObject().put("name", saved))
    }

    private fun readText(session: IHTTPSession): String {
        val length = session.headers["content-length"]?.toIntOrNull() ?: 0
        require(length in 0..MAX_TEXT_BODY) { "Anfrage zu groß." }
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = session.inputStream.read(buf, read, length - read)
            if (n < 0) break
            read += n
        }
        return String(buf, 0, read, Charsets.UTF_8)
    }

    private fun param(session: IHTTPSession, key: String): String =
        session.parameters[key]?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Parameter „$key“ fehlt.")

    private fun json(obj: JSONObject) =
        newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", obj.toString())

    private fun text(status: Response.IStatus, msg: String) =
        newFixedLengthResponse(status, "text/plain; charset=utf-8", msg)

    private fun isLocal(ip: String?): Boolean {
        val addr = try { InetAddress.getByName(ip ?: return false) } catch (e: Exception) { return false }
        if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) return true
        // IPv6 unique local addresses (fc00::/7), the IPv6 equivalent of 192.168.x.x.
        return addr is Inet6Address && (addr.address[0].toInt() and 0xFE) == 0xFC
    }

    companion object {
        const val DEFAULT_PORT = 8080
        private const val MAX_TEXT_BODY = 256 * 1024

        // NanoHTTPD has no constant for 507.
        private val INSUFFICIENT_STORAGE = object : Response.IStatus {
            override fun getDescription() = "507 Insufficient Storage"
            override fun getRequestStatus() = 507
        }
    }
}
