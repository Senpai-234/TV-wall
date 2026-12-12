package de.senpai234.tvwall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream

/** One file in the library. */
data class MediaFile(val file: File) {
    val name: String get() = file.name
    val isVideo: Boolean get() = MediaLibrary.typeOf(name) == MediaLibrary.Type.VIDEO
    val size: Long get() = file.length()
}

/**
 * Media library in app-specific storage (getExternalFilesDir, no permission needed).
 * The user-defined order is kept in a small text file, one name per line; files that are
 * not in it (e.g. copied in some other way) are appended at the end.
 * All methods are thread-safe: the upload server calls them from its own threads.
 */
class MediaLibrary(context: Context) {

    enum class Type { VIDEO, IMAGE }

    class LibraryException(val reason: Reason, message: String) : IOException(message)
    enum class Reason { UNSUPPORTED, NOT_FOUND, EXISTS, INVALID_NAME, NO_SPACE }

    val dir: File = (context.getExternalFilesDir("media") ?: File(context.filesDir, "media"))
        .apply { mkdirs() }
    private val orderFile = File(context.filesDir, "library_order.txt")
    private val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }

    /** Told about renames and deletions, so playlists can follow. */
    @Volatile var onRenamed: ((from: String, to: String) -> Unit)? = null

    private val _items = MutableStateFlow<List<MediaFile>>(emptyList())
    val items: StateFlow<List<MediaFile>> = _items.asStateFlow()

    init {
        // Leftovers of uploads that were interrupted (app killed, network lost).
        dir.listFiles { f -> f.name.endsWith(PART_SUFFIX) }?.forEach { it.delete() }
        refresh()
    }

    val freeBytes: Long get() = dir.usableSpace

    @Synchronized
    fun refresh() {
        val files = dir.listFiles { f -> f.isFile && typeOf(f.name) != null }.orEmpty()
        val byName = files.associateBy { it.name }
        val order = readOrder().filter { it in byName }
        val rest = files.filter { it.name !in order }.sortedBy { it.lastModified() }.map { it.name }
        val names = order + rest
        if (names != readOrder()) writeOrder(names)
        _items.value = names.map { MediaFile(byName.getValue(it)) }
    }

    fun find(name: String): MediaFile? = _items.value.firstOrNull { it.name == name }

    /**
     * Streams [input] into the library under a cleaned-up version of [requestedName].
     * Writes to a temporary file first, so an interrupted upload never shows up as a broken file.
     * [length] below 0 means unknown (downloads without size): then it reads until the end and
     * checks the free space along the way.
     * Returns the final file name (may get a " (2)" suffix if the name is taken).
     */
    fun save(requestedName: String, length: Long, input: InputStream): String {
        val clean = cleanName(requestedName)
        if (typeOf(clean) == null) throw LibraryException(Reason.UNSUPPORTED, clean)
        // Keep 50 MB free so the system itself does not run out of space.
        if (length > 0 && length + SPACE_RESERVE > freeBytes) {
            throw LibraryException(Reason.NO_SPACE, clean)
        }
        val part = File(dir, ".${System.nanoTime()}$PART_SUFFIX")
        try {
            part.outputStream().buffered(BUFFER).use { out ->
                val buf = ByteArray(BUFFER)
                if (length >= 0) {
                    var remaining = length
                    while (remaining > 0) {
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n < 0) throw IOException("Upload abgebrochen")
                        out.write(buf, 0, n)
                        remaining -= n
                    }
                } else {
                    var written = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        // Every 16 MB: stop before the TV's storage is completely full.
                        if (written % (16L * 1024 * 1024) < n && freeBytes < SPACE_RESERVE) {
                            throw LibraryException(Reason.NO_SPACE, clean)
                        }
                    }
                    if (written == 0L) throw IOException("Die Datei ist leer.")
                }
            }
            synchronized(this) {
                val target = uniqueFile(clean)
                if (!part.renameTo(target)) throw IOException("rename failed")
                refresh()
                return target.name
            }
        } catch (e: IOException) {
            part.delete()
            if (e !is LibraryException && freeBytes < SPACE_RESERVE) {
                throw LibraryException(Reason.NO_SPACE, clean)
            }
            throw e
        }
    }

    @Synchronized
    fun rename(from: String, to: String): String {
        val src = find(from)?.file ?: throw LibraryException(Reason.NOT_FOUND, from)
        // The extension decides how the file is played, so it is kept.
        val ext = src.extension
        var base = cleanName(to).let { if (it.endsWith(".$ext", true)) it.dropLast(ext.length + 1) else it }
        if (base.isBlank()) throw LibraryException(Reason.INVALID_NAME, to)
        base = base.take(MAX_NAME - ext.length - 1)
        val newName = "$base.$ext"
        if (newName == from) return from
        if (File(dir, newName).exists()) throw LibraryException(Reason.EXISTS, newName)
        if (!src.renameTo(File(dir, newName))) throw IOException("rename failed")
        thumbFile(from).delete()
        writeOrder(readOrder().map { if (it == from) newName else it })
        refresh()
        onRenamed?.invoke(from, newName)
        return newName
    }

    @Synchronized
    fun delete(name: String) {
        val f = find(name)?.file ?: throw LibraryException(Reason.NOT_FOUND, name)
        f.delete()
        thumbFile(name).delete()
        refresh()
    }

    /** Sets a new order; names not mentioned keep their relative order at the end. */
    @Synchronized
    fun reorder(names: List<String>) {
        val current = _items.value.map { it.name }
        val known = names.filter { it in current }.distinct()
        writeOrder(known + current.filter { it !in known })
        refresh()
    }

    /** Small JPEG preview (about 320 px wide), cached and rebuilt when the file changes. */
    fun thumbnail(name: String): File? {
        val src = find(name)?.file ?: return null
        val thumb = thumbFile(name)
        if (thumb.exists() && thumb.lastModified() >= src.lastModified()) return thumb
        val bmp = try {
            if (typeOf(name) == Type.VIDEO) videoFrame(src) else scaledImage(src)
        } catch (e: Exception) {
            null // broken or unsupported file: no preview, the player reports the error
        } ?: return null
        thumb.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
        return thumb
    }

    private fun thumbFile(name: String) = File(thumbDir, "$name.jpg")

    private fun videoFrame(src: File): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(src.absolutePath)
            val frame = r.getFrameAtTime(1_000_000) ?: r.frameAtTime ?: return null
            val w = THUMB_WIDTH
            val h = (frame.height * w.toFloat() / frame.width).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(frame, w, h, true).also { if (it != frame) frame.recycle() }
        } finally {
            r.release()
        }
    }

    private fun scaledImage(src: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_WIDTH) sample *= 2
        return BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun uniqueFile(name: String): File {
        var f = File(dir, name)
        var i = 2
        while (f.exists()) {
            f = File(dir, "${name.substringBeforeLast('.')} ($i).${name.substringAfterLast('.')}")
            i++
        }
        return f
    }

    private fun readOrder(): List<String> =
        if (orderFile.exists()) orderFile.readLines().filter { it.isNotBlank() } else emptyList()

    private fun writeOrder(names: List<String>) = orderFile.writeText(names.joinToString("\n"))

    companion object {
        private const val PART_SUFFIX = ".part"
        private const val BUFFER = 256 * 1024
        private const val SPACE_RESERVE = 50L * 1024 * 1024
        private const val THUMB_WIDTH = 320
        private const val MAX_NAME = 100

        private val VIDEO_EXT = setOf("mp4", "m4v", "mov", "mkv", "webm")
        private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")

        fun typeOf(name: String): Type? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                in VIDEO_EXT -> Type.VIDEO
                in IMAGE_EXT -> Type.IMAGE
                else -> null
            }
        }

        /** Strips paths and characters that are unsafe in file names; no hidden files. */
        fun cleanName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.map { c ->
                if (c.isLetterOrDigit() || c in " ._-()+") c else '_'
            }.joinToString("").trim().trimStart('.')
            return cleaned.takeLast(MAX_NAME).ifBlank { "datei" }
        }
    }
}
