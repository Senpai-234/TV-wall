package de.senpai234.tvwall

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.security.MessageDigest

/** One search hit, already filtered to fit a 16:9 TV. */
data class SearchResult(
    val id: Long,
    val isVideo: Boolean,
    val previewUrl: String,
    val downloadUrl: String,
    val width: Int,
    val height: Int,
    /** Approximate download size in bytes, 0 if unknown. */
    val bytes: Long,
    val seconds: Int,
    val user: String,
    val tags: String,
) {
    /** Always the same name for the same hit, so the screen can tell it is already downloaded. */
    val fileName: String
        get() {
            val topic = tags.split(',').firstOrNull()?.trim().orEmpty().ifBlank { "Pixabay" }
            return MediaLibrary.cleanName("$topic Pixabay $id.${if (isVideo) "mp4" else "jpg"}")
        }
}

/**
 * Web search for wallpapers via the Pixabay API (free, needs a personal API key).
 *
 * Why Pixabay: it has videos and photos, understands German search words, and its API rules
 * allow this kind of app. (Pexels' API rules forbid wallpaper apps; Unsplash has no videos.)
 * Pixabay asks for three things, all done here: show where the results come from, keep search
 * results for 24 hours instead of asking again, and download files instead of hotlinking them.
 *
 * The key is entered in the upload portal and stays on the TV; it is never part of the APK.
 */
class WebSearch(context: Context, private val http: OkHttpClient) {

    enum class Kind { VIDEOS, IMAGES }

    class SearchException(val reason: Reason) : Exception(reason.name)
    enum class Reason { NO_KEY, BAD_KEY, NO_NETWORK, LIMIT, FAILED }

    data class Page(val results: List<SearchResult>, val hasMore: Boolean)

    private val prefs = context.getSharedPreferences("web_search", Context.MODE_PRIVATE)
    private val cacheDir = File(context.cacheDir, "search").apply { mkdirs() }

    init {
        // Results older than a day are not used any more.
        cacheDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > CACHE_MS }?.forEach { it.delete() }
    }

    private val _hasKey = MutableStateFlow(key() != null)
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    private fun key(): String? = prefs.getString(KEY, null)?.takeIf { it.isNotBlank() }

    /** Checks the key with a tiny test search and stores it if Pixabay accepts it. Blocking. */
    fun setKey(raw: String) {
        val k = raw.trim()
        if (!k.matches(Regex("[A-Za-z0-9-]{10,80}"))) throw SearchException(Reason.BAD_KEY)
        request(k, Kind.IMAGES, "test", 1, perPage = 3)
        prefs.edit().putString(KEY, k).apply()
        _hasKey.value = true
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    fun clearKey() {
        prefs.edit().remove(KEY).apply()
        _hasKey.value = false
    }

    /** One page of results for [query]; blocking, call from a background thread. */
    fun search(query: String, kind: Kind, page: Int): Page {
        val k = key() ?: throw SearchException(Reason.NO_KEY)
        val json = cached(kind, query, page) { request(k, kind, query, page, PER_PAGE) }
        val obj = JSONObject(json)
        val hits = obj.optJSONArray("hits") ?: return Page(emptyList(), false)
        val results = (0 until hits.length()).mapNotNull { i ->
            val h = hits.getJSONObject(i)
            if (kind == Kind.VIDEOS) video(h) else image(h)
        }
        val total = obj.optInt("totalHits")
        return Page(results, page * PER_PAGE < total)
    }

    private fun video(h: JSONObject): SearchResult? {
        val videos = h.optJSONObject("videos") ?: return null
        // Full HD is enough and easier on the Fire TV Cube than 4K; smaller only for old videos.
        val file = listOf("medium", "large", "small")
            .mapNotNull { videos.optJSONObject(it) }
            .firstOrNull { it.optString("url").isNotBlank() && it.optInt("width") > 0 } ?: return null
        val w = file.optInt("width")
        val hgt = file.optInt("height")
        if (!fitsTv(w, hgt)) return null
        return SearchResult(
            id = h.optLong("id"),
            isVideo = true,
            previewUrl = file.optString("thumbnail").ifBlank { videos.optJSONObject("tiny")?.optString("thumbnail").orEmpty() },
            downloadUrl = file.optString("url"),
            width = w, height = hgt,
            bytes = file.optLong("size"),
            seconds = h.optInt("duration"),
            user = h.optString("user"),
            tags = h.optString("tags"),
        )
    }

    private fun image(h: JSONObject): SearchResult? {
        val w = h.optInt("imageWidth")
        val hgt = h.optInt("imageHeight")
        if (!fitsTv(w, hgt)) return null
        val url = h.optString("largeImageURL").ifBlank { return null }
        return SearchResult(
            id = h.optLong("id"),
            isVideo = false,
            previewUrl = h.optString("webformatURL").ifBlank { url },
            downloadUrl = url,
            width = w, height = hgt,
            bytes = 0,
            seconds = 0,
            user = h.optString("user"),
            tags = h.optString("tags"),
        )
    }

    /** Landscape and close to 16:9 (from 3:2 to about 2:1), so it fills the screen nicely. */
    private fun fitsTv(w: Int, h: Int) = h > 0 && w.toFloat() / h in 1.45f..2.1f

    private fun request(key: String, kind: Kind, query: String, page: Int, perPage: Int): String {
        val url = (if (kind == Kind.VIDEOS) "https://pixabay.com/api/videos/" else "https://pixabay.com/api/")
            .toHttpUrl().newBuilder()
            .addQueryParameter("key", key)
            .addQueryParameter("q", query.take(100))
            .addQueryParameter("lang", "de")
            .addQueryParameter("safesearch", "true")
            .addQueryParameter("min_width", "1280")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("per_page", perPage.toString())
            .apply {
                if (kind == Kind.IMAGES) {
                    addQueryParameter("orientation", "horizontal")
                    addQueryParameter("image_type", "photo")
                }
            }
            .build()
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                when {
                    resp.code == 429 -> throw SearchException(Reason.LIMIT)
                    // Pixabay answers 400 "[ERROR 400] Invalid or missing API key".
                    resp.code == 400 || resp.code == 401 || resp.code == 403 -> {
                        val text = resp.body?.string().orEmpty()
                        throw SearchException(if (text.contains("key", ignoreCase = true)) Reason.BAD_KEY else Reason.FAILED)
                    }
                    !resp.isSuccessful -> throw SearchException(Reason.FAILED)
                }
                return resp.body?.string() ?: throw SearchException(Reason.FAILED)
            }
        } catch (e: UnknownHostException) {
            throw SearchException(Reason.NO_NETWORK)
        } catch (e: IOException) {
            throw SearchException(Reason.NO_NETWORK)
        }
    }

    /** Pixabay wants search results kept for 24 hours rather than asked for again. */
    private fun cached(kind: Kind, query: String, page: Int, load: () -> String): String {
        val id = MessageDigest.getInstance("SHA-1")
            .digest("$kind|${query.trim().lowercase()}|$page".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val f = File(cacheDir, "$id.json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < CACHE_MS) {
            return f.readText()
        }
        return load().also { f.writeText(it) }
    }

    private companion object {
        const val KEY = "pixabay_key"
        const val PER_PAGE = 30
        const val CACHE_MS = 24L * 60 * 60 * 1000
    }
}
