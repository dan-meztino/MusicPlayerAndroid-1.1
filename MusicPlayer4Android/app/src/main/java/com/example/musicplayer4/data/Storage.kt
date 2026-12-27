// ════════════════════════════════════════════════════════════════════════════════════════════════
//                                       STORAGE
// ════════════════════════════════════════════════════════════════════════════════════════════════
// The ONLY place that reads/writes the JSON files (like core/storage.py on the desktop).
//
//   Music folder   <external app folder>/Music   (visible over USB at Android/data/<package>/files/Music)
//   library.json   songs + playlists   (same field names as the desktop app)
//   sessions.json  one saved session per playlist + last_playlist + view_state
//   settings.json  download options
//
// Writes are ATOMIC (temp file then rename). A corrupt file is renamed "<name>.corrupt-<time>" and
// replaced by an empty one, so nothing is ever lost silently.

package com.example.musicplayer4.data

import android.content.Context
import com.example.musicplayer4.core.Library
import com.example.musicplayer4.core.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Storage(context: Context) {

    /** Where audio files live. Falls back to private storage if no external folder exists. */
    val musicRoot: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Music").apply { mkdirs() }

    private val dataDir = File(context.filesDir, "data").apply { mkdirs() }
    private val libraryFile = File(dataDir, "library.json")
    private val sessionsFile = File(dataDir, "sessions.json")
    private val settingsFile = File(dataDir, "settings.json")

    // ───────────────────────────── safe read / write ─────────────────────────────

    private fun readJson(file: File): JSONObject {
        if (!file.exists() || file.length() == 0L) return JSONObject()
        return try {
            JSONObject(file.readText())
        } catch (e: Exception) {                                   // corrupt: keep a copy, start fresh
            file.renameTo(File(file.parentFile, file.name + ".corrupt-" + System.currentTimeMillis()))
            JSONObject()
        }
    }

    private fun writeJson(file: File, json: JSONObject) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.toString(2))
        if (!temp.renameTo(file)) {                                // rename can fail on some file systems
            file.delete()
            temp.renameTo(file)
        }
    }

    // ─────────────────────────────── library.json ────────────────────────────────

    private fun JSONArray.toStringList(): MutableList<String> {
        val list = mutableListOf<String>()
        for (i in 0 until length()) list.add(optString(i))
        return list
    }

    fun loadLibrary(): Library {
        val lib = Library()
        val root = readJson(libraryFile)
        val songs = root.optJSONObject("songs") ?: JSONObject()
        for (id in songs.keys()) {
            val d = songs.getJSONObject(id)
            lib.songs[id] = Song(
                id = d.optString("id", id),
                title = d.optString("title", "Untitled"),
                path = d.optString("filepath", ""),
                duration = d.optDouble("duration", 0.0),
                artists = (d.optJSONArray("artists") ?: JSONArray()).toStringList(),
                albums = (d.optJSONArray("albums") ?: JSONArray()).toStringList(),
                genres = (d.optJSONArray("genres") ?: JSONArray()).toStringList(),
                favorite = d.optBoolean("favorite", false),
            )
        }
        val playlists = root.optJSONObject("playlists") ?: JSONObject()
        for (name in playlists.keys()) {
            val d = playlists.getJSONObject(name)
            lib.playlists[name] = com.example.musicplayer4.core.Playlist(
                d.optString("name", name),
                (d.optJSONArray("song_ids") ?: JSONArray()).toStringList(),
            )
        }
        return lib
    }

    fun saveLibrary(lib: Library) {
        val songs = JSONObject()
        for ((id, s) in lib.songs) {
            songs.put(id, JSONObject()
                .put("id", s.id).put("title", s.title).put("filepath", s.path).put("duration", s.duration)
                .put("artists", JSONArray(s.artists)).put("albums", JSONArray(s.albums))
                .put("genres", JSONArray(s.genres)).put("favorite", s.favorite))
        }
        val playlists = JSONObject()
        for ((name, p) in lib.playlists) {
            playlists.put(name, JSONObject().put("name", p.name).put("song_ids", JSONArray(p.songIds)).put("folder_path", ""))
        }
        writeJson(libraryFile, JSONObject().put("songs", songs).put("playlists", playlists))
    }

    // ─────────────────────────────── sessions.json ───────────────────────────────

    fun loadSessions(): JSONObject = readJson(sessionsFile)
    fun saveSessions(json: JSONObject) = writeJson(sessionsFile, json)

    // ─────────────────────────────── settings.json ───────────────────────────────

    fun loadSettings(): JSONObject = readJson(settingsFile)
    fun saveSettings(json: JSONObject) = writeJson(settingsFile, json)
}
