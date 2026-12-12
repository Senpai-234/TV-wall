package de.senpai234.tvwall

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A named list of library files, in the order they were added. */
data class Playlist(val id: String, val name: String, val items: List<String>)

/**
 * The user's playlists, kept as JSON in the app's private storage. Besides these there is
 * always the built-in "all media" list, which is the library itself (id [ALL]).
 * Files that were deleted from the library are simply skipped when a playlist is played.
 */
class PlaylistStore(context: Context, private val library: MediaLibrary) {

    private val file = File(context.filesDir, "playlists.json")
    private val _lists = MutableStateFlow(load())
    val lists: StateFlow<List<Playlist>> = _lists.asStateFlow()

    init {
        library.onRenamed = { from, to ->
            change { lists -> lists.map { p -> p.copy(items = p.items.map { if (it == from) to else it }) } }
        }
    }

    fun find(id: String): Playlist? = _lists.value.firstOrNull { it.id == id }

    /** The files of a playlist that still exist; [ALL] is the whole library. */
    fun files(id: String): List<File> {
        if (id == ALL) return library.items.value.map { it.file }
        return find(id)?.items.orEmpty().mapNotNull { library.find(it)?.file }
    }

    /** New empty playlist called "Playlist N"; returns its id. */
    fun create(baseName: String): String {
        val id = UUID.randomUUID().toString()
        change { lists ->
            var n = lists.size + 1
            while (lists.any { it.name == "$baseName $n" }) n++
            lists + Playlist(id, "$baseName $n", emptyList())
        }
        return id
    }

    fun rename(id: String, name: String) {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return
        change { lists -> lists.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    fun delete(id: String) = change { lists -> lists.filter { it.id != id } }

    /** Adds the file at the end, or removes it if it is already in the playlist. */
    fun toggle(id: String, fileName: String) = change { lists ->
        lists.map { p ->
            if (p.id != id) p
            else if (fileName in p.items) p.copy(items = p.items - fileName)
            else p.copy(items = p.items + fileName)
        }
    }

    @Synchronized
    private fun change(edit: (List<Playlist>) -> List<Playlist>) {
        val new = edit(_lists.value)
        save(new)
        _lists.value = new
    }

    private fun load(): List<Playlist> = try {
        if (!file.exists()) emptyList()
        else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val items = o.getJSONArray("items")
                Playlist(o.getString("id"), o.getString("name"), (0 until items.length()).map { items.getString(it) })
            }
        }
    } catch (e: Exception) {
        emptyList() // damaged file: start over rather than crash
    }

    private fun save(lists: List<Playlist>) {
        val arr = JSONArray()
        lists.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("items", JSONArray(p.items)))
        }
        // Write to a temporary file first, so a crash never leaves half a file behind.
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    companion object {
        /** Id of the built-in list with all media. */
        const val ALL = ""
    }
}
