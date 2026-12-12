package de.senpai234.tvwall

import android.content.Context
import android.text.Html
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** One search hit, already filtered to fit a 16:9 TV. */
data class SearchResult(
    val id: Long,
    val source: WebSearch.Source,
    val isVideo: Boolean,
    val previewUrl: String,
    val downloadUrl: String,
    val width: Int,
    val height: Int,
    /** Approximate download size in bytes, 0 if unknown. */
    val bytes: Long,
    val seconds: Int,
    /** Photographer or author. */
    val user: String,
    /** Comma-separated keywords (Pixabay) or the file title (Wikimedia). */
    val tags: String,
    /** Licence to show next to the author, e.g. "CC BY-SA 4.0"; empty for Pixabay. */
    val license: String = "",
    /** True when the search word is in the tags or title: shown first. */
    val exact: Boolean = false,
    /** File extension of the download. */
    val ext: String = if (isVideo) "mp4" else "jpg",
    /** Coverr's own id, for reporting the download. */
    val coverrId: String = "",
) {
    val topic: String get() = tags.split(',').firstOrNull()?.trim().orEmpty()

    /** Always the same name for the same hit, so the screen can tell it is already downloaded. */
    val fileName: String
        get() {
            val label = source.label
            val t = topic.take(40).ifBlank { label }
            return MediaLibrary.cleanName("$t $label $id.$ext")
        }
}

/**
 * Web search for wallpapers from two legal sources:
 *
 * - Pixabay (videos and photos, needs a free personal API key). Its API rules allow this kind
 *   of app (Pexels forbids wallpaper apps; Unsplash has no videos). Pixabay asks to show the
 *   source, keep results for 24 hours and download instead of hotlinking: all done here.
 *   Pixabay is stock material: brand names and games are rare there.
 * - Wikimedia Commons (freely licensed photos and WebM videos, no key). Much better for brands,
 *   cars, places; authors and licences are shown with each hit.
 *
 * - NASA Image and Video Library (space and earth, public domain, no key).
 * - Coverr (short stock video loops, free personal key; downloads are reported back to
 *   Coverr as its API asks).
 *
 * Pexels and Unsplash are left out on purpose: their API guidelines forbid wallpaper apps.
 * The tabs (all / videos / pictures) always ask every source; a source that fails or has no
 * key is skipped, so the others still show their results.
 *
 * The Pixabay key is entered in the upload portal and stays on the TV; it is never in the APK.
 */
class WebSearch(context: Context, private val http: OkHttpClient) {

    enum class Source(val label: String) { PIXABAY("Pixabay"), WIKIMEDIA("Wikimedia"), NASA("NASA"), COVERR("Coverr") }
    /** Sources that need a personal key, entered in the upload portal. */
    enum class Provider(val pref: String) { PIXABAY("pixabay_key"), COVERR("coverr_key") }
    /** The search tabs. */
    enum class Tab { ALL, VIDEOS, IMAGES }
    /** One kind of request to one source. */
    private enum class Feed(val source: Source, val video: Boolean) {
        PIXABAY_VIDEOS(Source.PIXABAY, true), PIXABAY_IMAGES(Source.PIXABAY, false),
        WIKI_VIDEOS(Source.WIKIMEDIA, true), WIKI_IMAGES(Source.WIKIMEDIA, false),
        NASA_VIDEOS(Source.NASA, true), NASA_IMAGES(Source.NASA, false),
        COVERR_VIDEOS(Source.COVERR, true),
    }

    class SearchException(val reason: Reason) : Exception(reason.name)
    enum class Reason { NO_KEY, BAD_KEY, NO_NETWORK, LIMIT, FAILED }

    /** [failed]: sources that could not be asked this time (e.g. no internet to Pixabay). */
    data class Page(val results: List<SearchResult>, val hasMore: Boolean, val failed: Set<Source> = emptySet())

    private val prefs = context.getSharedPreferences("web_search", Context.MODE_PRIVATE)
    private val cacheDir = File(context.cacheDir, "search").apply { mkdirs() }

    init {
        // Results older than a day are not used any more.
        cacheDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > CACHE_MS }?.forEach { it.delete() }
    }

    private val _hasKey = MutableStateFlow(key(Provider.PIXABAY) != null)
    /** Pixabay key set (the source with the most videos). */
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    fun hasKey(p: Provider) = key(p) != null

    private fun key(p: Provider): String? = prefs.getString(p.pref, null)?.takeIf { it.isNotBlank() }

    /** Checks the key with a tiny test search and stores it if the provider accepts it. Blocking. */
    fun setKey(p: Provider, raw: String) {
        val k = raw.trim()
        if (!k.matches(Regex("[A-Za-z0-9._-]{10,200}"))) throw SearchException(Reason.BAD_KEY)
        when (p) {
            Provider.PIXABAY -> get(pixabayUrl(k, video = false, "test", "en", 1, perPage = 3))
            Provider.COVERR -> get(coverrUrl("test", 1, 1), coverrKey = k)
        }
        prefs.edit().putString(p.pref, k).apply()
        if (p == Provider.PIXABAY) _hasKey.value = true
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    fun clearKey(p: Provider) {
        prefs.edit().remove(p.pref).apply()
        if (p == Provider.PIXABAY) _hasKey.value = false
    }

    /**
     * One page of results for [query] from all sources; blocking, call from a background thread.
     * Throws only if every source failed.
     */
    fun search(query: String, tab: Tab, page: Int): Page {
        val q = query.trim()
        val feeds = Feed.entries.filter {
            (tab == Tab.ALL || it.video == (tab == Tab.VIDEOS)) &&
                (it.source != Source.PIXABAY || hasKey(Provider.PIXABAY)) &&
                (it.source != Source.COVERR || hasKey(Provider.COVERR))
        }
        val pages = mutableListOf<Page>()
        val failed = mutableSetOf<Source>()
        var error: SearchException? = null
        for (f in feeds) {
            try {
                pages += when (f) {
                    Feed.PIXABAY_VIDEOS -> pixabay(q, video = true, page)
                    Feed.PIXABAY_IMAGES -> pixabay(q, video = false, page)
                    Feed.WIKI_VIDEOS -> wikimedia(q, video = true, page)
                    Feed.WIKI_IMAGES -> wikimedia(q, video = false, page)
                    Feed.NASA_VIDEOS -> nasa(q, video = true, page)
                    Feed.NASA_IMAGES -> nasa(q, video = false, page)
                    Feed.COVERR_VIDEOS -> coverr(q, page)
                }
            } catch (e: SearchException) {
                failed += f.source
                if (error == null || e.reason == Reason.BAD_KEY) error = e
            } catch (e: org.json.JSONException) {
                failed += f.source
            }
        }
        if (pages.isEmpty() && error != null) throw error
        // Mix the sources (one from each in turn), then the hits that really carry the search
        // word first and the rest ("similar") after them; the sort keeps the mixed order.
        val mixed = mutableListOf<SearchResult>()
        val lists = pages.map { it.results }
        for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }
        return Page(mixed.sortedByDescending { it.exact }, pages.any { it.hasMore }, failed)
    }

    // ---- Pixabay ----

    private fun pixabay(query: String, video: Boolean, page: Int): Page {
        val k = key(Provider.PIXABAY) ?: throw SearchException(Reason.NO_KEY)
        // German and English: tags exist in both languages, and the English index is larger.
        // Brand names like "Mercedes" are often only tagged in one of them.
        val results = LinkedHashMap<Long, SearchResult>()
        var more = false
        for (lang in listOf("de", "en")) {
            val json = cached("pixabay|$video|$lang|${query.lowercase()}|$page") {
                get(pixabayUrl(k, video, query, lang, page, PER_PAGE))
            }
            val obj = JSONObject(json)
            val hits = obj.optJSONArray("hits") ?: continue
            for (i in 0 until hits.length()) {
                val h = hits.getJSONObject(i)
                val r = (if (video) video(h) else image(h)) ?: continue
                val withMatch = r.copy(exact = matches(query, r.tags))
                // Same hit in both languages: keep it once, as exact if either language matched.
                val old = results[r.id]
                if (old == null || (!old.exact && withMatch.exact)) results[r.id] = withMatch
            }
            if (page * PER_PAGE < obj.optInt("totalHits")) more = true
        }
        return Page(results.values.toList(), more)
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
            source = Source.PIXABAY,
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
            source = Source.PIXABAY,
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

    private fun pixabayUrl(key: String, video: Boolean, query: String, lang: String, page: Int, perPage: Int): HttpUrl =
        (if (video) "https://pixabay.com/api/videos/" else "https://pixabay.com/api/")
            .toHttpUrl().newBuilder()
            .addQueryParameter("key", key)
            .addQueryParameter("q", query.take(100))
            .addQueryParameter("lang", lang)
            .addQueryParameter("safesearch", "true")
            // HD and up; the landscape check happens per hit, as videos have no orientation filter.
            .addQueryParameter("min_width", "1200")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("per_page", perPage.toString())
            .apply { if (!video) addQueryParameter("orientation", "horizontal") }
            .build()

    // ---- Wikimedia Commons ----

    private fun wikimedia(query: String, video: Boolean, page: Int): Page {
        val offset = (page - 1) * WIKI_PER_PAGE
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrnamespace", "6") // files
            // Photos/pictures or videos, at least HD wide.
            .addQueryParameter("gsrsearch", "${query.take(100)} filetype:${if (video) "video" else "bitmap"} filew:>1279")
            .addQueryParameter("gsrlimit", WIKI_PER_PAGE.toString())
            .addQueryParameter("gsroffset", offset.toString())
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|size|extmetadata")
            .addQueryParameter("iiurlwidth", "1920")
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName")
            .build()
        val obj = JSONObject(cached("wiki|$video|${query.lowercase()}|$page") { get(url) })
        val pages = obj.optJSONObject("query")?.optJSONArray("pages") ?: return Page(emptyList(), false)
        val results = (0 until pages.length())
            .map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index") } // the API returns pages unordered; index is the rank
            .mapNotNull { p -> if (video) wikiVideo(query, p) else wikiResult(query, p) }
        return Page(results, obj.has("continue"))
    }

    private fun wikiResult(query: String, p: JSONObject): SearchResult? {
        val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return null
        val w = info.optInt("width")
        val hgt = info.optInt("height")
        if (!fitsTv(w, hgt)) return null
        // thumburl is the 1920 px version (or the original if that is smaller).
        val full = info.optString("thumburl").ifBlank { info.optString("url") }
        if (full.isBlank()) return null
        val meta = info.optJSONObject("extmetadata")
        val title = p.optString("title").removePrefix("File:").substringBeforeLast('.')
        return SearchResult(
            id = p.optLong("pageid"),
            source = Source.WIKIMEDIA,
            isVideo = false,
            previewUrl = full.replace("/1920px-", "/960px-"),
            downloadUrl = full,
            width = w, height = hgt,
            bytes = 0,
            seconds = 0,
            user = plain(meta?.optJSONObject("Artist")?.optString("value")),
            tags = title,
            license = plain(meta?.optJSONObject("LicenseShortName")?.optString("value")),
            exact = matches(query, title),
        )
    }

    private fun wikiVideo(query: String, p: JSONObject): SearchResult? {
        val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return null
        val original = info.optString("url")
        // Only WebM: the player has no decoder for Ogg Theora, the other Commons video format.
        if (!original.endsWith(".webm", ignoreCase = true)) return null
        val w = info.optInt("width")
        val hgt = info.optInt("height")
        if (!fitsTv(w, hgt)) return null
        val size = info.optLong("size")
        // Big originals (often 4K): take Commons' own 1080p copy, which every video above 1080p has.
        val download = if (size > MAX_ORIGINAL && hgt > 1080) {
            val name = original.substringAfterLast('/')
            original.replace("/wikipedia/commons/", "/wikipedia/commons/transcoded/") + "/$name.1080p.vp9.webm"
        } else original
        val meta = info.optJSONObject("extmetadata")
        val title = p.optString("title").removePrefix("File:").substringBeforeLast('.')
        return SearchResult(
            id = p.optLong("pageid"),
            source = Source.WIKIMEDIA,
            isVideo = true,
            // For videos thumburl is a still picture of the video.
            previewUrl = info.optString("thumburl").replace("/1920px-", "/960px-"),
            downloadUrl = download,
            width = w, height = hgt,
            bytes = if (download == original) size else 0,
            seconds = 0,
            user = plain(meta?.optJSONObject("Artist")?.optString("value")),
            tags = title,
            license = plain(meta?.optJSONObject("LicenseShortName")?.optString("value")),
            exact = matches(query, title),
            ext = "webm",
        )
    }

    // ---- NASA ----

    private fun nasa(query: String, video: Boolean, page: Int): Page {
        val url = "https://images-api.nasa.gov/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.take(100))
            .addQueryParameter("media_type", if (video) "video" else "image")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("page_size", NASA_PER_PAGE.toString())
            .build()
        val obj = JSONObject(cached("nasa|$video|${query.lowercase()}|$page") { get(url) })
        val col = obj.optJSONObject("collection") ?: return Page(emptyList(), false)
        val items = col.optJSONArray("items") ?: return Page(emptyList(), false)
        val results = (0 until items.length()).mapNotNull { i ->
            val item = items.getJSONObject(i)
            val d = item.optJSONArray("data")?.optJSONObject(0) ?: return@mapNotNull null
            val id = d.optString("nasa_id").ifBlank { return@mapNotNull null }
            val links = item.optJSONArray("links")
            val preview = (0 until (links?.length() ?: 0)).map { links!!.getJSONObject(it) }
                .firstOrNull { it.optString("rel") == "preview" && it.optString("render") == "image" }
            // Newer answers give the preview's size: skip clear portrait pictures.
            val pw = preview?.optInt("width") ?: 0
            val ph = preview?.optInt("height") ?: 0
            if (pw > 0 && ph > 0 && !fitsTv(pw, ph)) return@mapNotNull null
            val keywords = d.optJSONArray("keywords")?.let { k -> (0 until k.length()).joinToString(", ") { k.optString(it) } }.orEmpty()
            val title = d.optString("title")
            SearchResult(
                id = id.hashCode().toLong() and 0xffffffffL,
                source = Source.NASA,
                isVideo = video,
                previewUrl = preview?.optString("href").orEmpty().replace("http://", "https://"),
                // The real file is looked up in the asset list when the user downloads it.
                downloadUrl = "https://images-api.nasa.gov/asset/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20"),
                width = pw, height = ph,
                bytes = 0, seconds = 0,
                user = d.optString("center").ifBlank { "NASA" }.let { "NASA $it".trim() }.replace("NASA NASA", "NASA"),
                tags = listOf(title, keywords).filter { it.isNotBlank() }.joinToString(", "),
                license = "NASA",
                exact = matches(query, "$title $keywords"),
                ext = if (video) "mp4" else "jpg",
            )
        }
        val total = col.optJSONObject("metadata")?.optInt("total_hits") ?: 0
        return Page(results, page * NASA_PER_PAGE < total)
    }

    /** Picks the file to download from NASA's list of sizes: big enough for a TV, not huge. */
    private fun nasaFile(assetUrl: String, video: Boolean): String {
        val col = JSONObject(get(assetUrl.toHttpUrl())).optJSONObject("collection")
        val items = col?.optJSONArray("items") ?: throw SearchException(Reason.FAILED)
        val hrefs = (0 until items.length()).map { items.getJSONObject(it).optString("href") }
        val order = if (video) listOf("~large.mp4", "~medium.mp4", "~orig.mp4", "~mobile.mp4")
        else listOf("~large.jpg", "~orig.jpg", "~medium.jpg")
        val href = order.firstNotNullOfOrNull { suffix -> hrefs.firstOrNull { it.endsWith(suffix, ignoreCase = true) } }
            ?: throw SearchException(Reason.FAILED)
        return href.replace("http://", "https://").replace(" ", "%20")
    }

    // ---- Coverr ----

    private fun coverrUrl(query: String, page: Int, pageSize: Int): HttpUrl =
        "https://api.coverr.co/videos".toHttpUrl().newBuilder()
            .addQueryParameter("query", query.take(100))
            .addQueryParameter("page", (page - 1).toString()) // Coverr counts pages from 0
            .addQueryParameter("page_size", pageSize.toString())
            .addQueryParameter("urls", "true")
            .build()

    private fun coverr(query: String, page: Int): Page {
        val k = key(Provider.COVERR) ?: throw SearchException(Reason.NO_KEY)
        val obj = JSONObject(cached("coverr|${query.lowercase()}|$page") { get(coverrUrl(query, page, COVERR_PER_PAGE), coverrKey = k) })
        val hits = obj.optJSONArray("hits") ?: return Page(emptyList(), false)
        val results = (0 until hits.length()).mapNotNull { i ->
            val h = hits.getJSONObject(i)
            if (h.optBoolean("is_vertical")) return@mapNotNull null
            val w = h.optInt("max_width")
            val hgt = h.optInt("max_height")
            if (w > 0 && hgt > 0 && !fitsTv(w, hgt)) return@mapNotNull null
            val urls = h.optJSONObject("urls") ?: return@mapNotNull null
            val file = urls.optString("mp4_download").ifBlank { urls.optString("mp4") }.ifBlank { return@mapNotNull null }
            val tags = h.optJSONArray("tags")?.let { t -> (0 until t.length()).joinToString(", ") { t.optString(it) } }.orEmpty()
            val title = h.optString("title")
            val id = h.optString("id")
            SearchResult(
                id = id.hashCode().toLong() and 0xffffffffL,
                source = Source.COVERR,
                isVideo = true,
                previewUrl = h.optString("thumbnail").ifBlank { h.optString("poster") },
                downloadUrl = file,
                width = w, height = hgt,
                bytes = 0,
                seconds = h.optDouble("duration", 0.0).toInt(),
                user = "Coverr",
                tags = listOf(title, tags).filter { it.isNotBlank() }.joinToString(", "),
                exact = matches(query, "$title $tags"),
                coverrId = id,
            )
        }
        return Page(results, obj.optInt("page") + 1 < obj.optInt("pages"))
    }

    /**
     * The address to download for [r]. NASA needs one more request to find the right file;
     * Coverr asks apps to report each download. Blocking.
     */
    fun prepareDownload(r: SearchResult): String = when (r.source) {
        Source.NASA -> nasaFile(r.downloadUrl, r.isVideo)
        Source.COVERR -> {
            key(Provider.COVERR)?.let { k ->
                runCatching {
                    val ping = Request.Builder()
                        .url("https://api.coverr.co/videos/${r.coverrId}/stats/downloads")
                        .header("x-api-key", k)
                        .patch(ByteArray(0).toRequestBody(null))
                        .build()
                    http.newCall(ping).execute().close()
                }
            }
            r.downloadUrl
        }
        else -> r.downloadUrl
    }

    // ---- shared ----

    /** Every word of the query appears in the tags or title (case-insensitive). */
    private fun matches(query: String, text: String): Boolean {
        val t = text.lowercase()
        return query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }.all { it in t }
    }

    /** Wikimedia gives author names as HTML links. */
    private fun plain(html: String?): String =
        if (html.isNullOrBlank()) "" else Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim().take(60)

    /** Landscape and close to 16:9 (from 3:2 to about 2:1), so it fills the screen nicely. */
    private fun fitsTv(w: Int, h: Int) = h > 0 && w.toFloat() / h in 1.4f..2.1f

    private fun get(url: HttpUrl, coverrKey: String? = null): String {
        try {
            val req = Request.Builder().url(url).apply { if (coverrKey != null) header("x-api-key", coverrKey) }.build()
            http.newCall(req).execute().use { resp ->
                when {
                    resp.code == 429 -> throw SearchException(Reason.LIMIT)
                    // Pixabay answers 400 "[ERROR 400] Invalid or missing API key".
                    // Coverr: 401/403 means a wrong key.
                    coverrKey != null && (resp.code == 401 || resp.code == 403) -> throw SearchException(Reason.BAD_KEY)
                    resp.code == 400 || resp.code == 401 || resp.code == 403 -> {
                        val text = resp.body?.string().orEmpty()
                        throw SearchException(if (text.contains("key", ignoreCase = true)) Reason.BAD_KEY else Reason.FAILED)
                    }
                    !resp.isSuccessful -> throw SearchException(Reason.FAILED)
                }
                return resp.body?.string() ?: throw SearchException(Reason.FAILED)
            }
        } catch (e: IOException) {
            throw SearchException(Reason.NO_NETWORK)
        }
    }

    /** Search results are kept for 24 hours (Pixabay asks for it, and it saves requests). */
    private fun cached(id: String, load: () -> String): String {
        val hash = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val f = File(cacheDir, "$hash.json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < CACHE_MS) return f.readText()
        return load().also { f.writeText(it) }
    }

    private companion object {
        const val NASA_PER_PAGE = 30
        const val COVERR_PER_PAGE = 20
        const val PER_PAGE = 50
        const val WIKI_PER_PAGE = 40
        /** Larger Commons videos are downloaded as their 1080p copy. */
        const val MAX_ORIGINAL = 300L * 1024 * 1024
        const val CACHE_MS = 24L * 60 * 60 * 1000
    }
}
