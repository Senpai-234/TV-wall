package de.senpai234.tvwall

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
 *   POST /api/fetch?url=…            the TV downloads the file itself (web address from the phone)
 *   GET  /api/downloads             progress of the TV's downloads
 *   GET  /api/search-key?provider=… {"set": true|false}  (provider: pixabay or coverr)
 *   POST /api/search-key?provider=… body: API key (checked, then stored); empty clears it
 *
 * The upload uses the raw body instead of multipart/form-data: the file is then written to
 * disk exactly as it arrives, without NanoHTTPD's temp-file copy, which matters for large
 * 4K videos on the TV's small storage.
 */
class UploadServer(port: Int, private val app: TvWallApp) : NanoHTTPD(port) {

    private val library = app.library
    private val assets = app.assets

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
                method == Method.POST && uri == "/api/fetch" -> {
                    app.downloader.start(param(session, "url"))
                    json(JSONObject().put("ok", true))
                }
                method == Method.GET && uri == "/api/downloads" -> downloads()
                method == Method.GET && uri == "/api/search-key" ->
                    json(JSONObject().put("set", app.webSearch.hasKey(provider(session))))
                method == Method.POST && uri == "/api/search-key" -> searchKey(provider(session), readText(session))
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
        var html = assets.open("web/index.html").use { it.readBytes() }.toString(Charsets.UTF_8)
        // The portal follows the TV's light/dark setting (read at each page load).
        if (!app.settings.values.value.darkMode) html = html.replaceFirst("<html lang=\"de\">", "<html lang=\"de\" data-theme=\"light\">")
        val bytes = html.toByteArray(Charsets.UTF_8)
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

    private fun downloads(): Response {
        val arr = JSONArray()
        app.downloader.states.value.forEach { (url, st) ->
            val o = JSONObject().put("url", url)
            when (st) {
                is Downloader.State.Running -> o.put("state", "running").put("name", st.label)
                    .put("bytes", st.bytes).put("total", st.total)
                is Downloader.State.Done -> o.put("state", "done").put("name", st.name)
                is Downloader.State.Failed -> o.put("state", "failed").put("name", st.label)
                    .put("error", downloadError(st.reason))
            }
            arr.put(o)
        }
        return json(JSONObject().put("downloads", arr))
    }

    private fun downloadError(r: Downloader.Reason) = when (r) {
        Downloader.Reason.BAD_URL -> "Das ist keine gültige Web-Adresse (http:// oder https://)."
        Downloader.Reason.NO_NETWORK -> "Der Fernseher kommt nicht ins Internet."
        Downloader.Reason.NOT_FOUND -> "Unter dieser Adresse gibt es keine Datei."
        Downloader.Reason.UNSUPPORTED -> "Das ist kein Video oder Bild, das TVWall abspielen kann. Tipp: Die Adresse muss direkt auf die Datei zeigen (z. B. …/film.mp4), nicht auf eine Webseite."
        Downloader.Reason.NO_SPACE -> "Der Speicher des Fernsehers ist voll."
        Downloader.Reason.FAILED -> "Der Download ist fehlgeschlagen."
    }

    /** Which provider's key a request is about; Pixabay if not given (older portal pages). */
    private fun provider(session: IHTTPSession) =
        if (session.parameters["provider"]?.firstOrNull() == "coverr") WebSearch.Provider.COVERR else WebSearch.Provider.PIXABAY

    private fun searchKey(p: WebSearch.Provider, body: String): Response {
        if (body.isBlank()) {
            app.webSearch.clearKey(p)
            return json(JSONObject().put("set", false))
        }
        val name = if (p == WebSearch.Provider.COVERR) "Coverr" else "Pixabay"
        return try {
            app.webSearch.setKey(p, body)
            json(JSONObject().put("set", true))
        } catch (e: WebSearch.SearchException) {
            val msg = when (e.reason) {
                WebSearch.Reason.BAD_KEY -> "$name kennt diesen Schlüssel nicht. Bitte den API-Schlüssel genau so kopieren, wie er dort steht."
                WebSearch.Reason.NO_NETWORK -> "Der Fernseher kommt nicht ins Internet, der Schlüssel konnte nicht geprüft werden."
                WebSearch.Reason.LIMIT -> "$name meldet zu viele Anfragen. Bitte später nochmal."
                else -> "$name hat nicht geantwortet. Bitte später nochmal."
            }
            text(Response.Status.BAD_REQUEST, msg)
        }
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
