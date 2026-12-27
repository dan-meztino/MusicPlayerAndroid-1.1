// ════════════════════════════════════════════════════════════════════════════════════════════════
//                                       FILE TOOLS
// ════════════════════════════════════════════════════════════════════════════════════════════════
// Everything that touches audio FILES (the Android twin of the file helpers in playback_manager.py):
//   duration + tags   read with MediaMetadataRetriever
//   import            copy files / folders chosen with the system picker into the Music folder
//   rename / delete   the real file
//   relink            find files that moved (by file name)

package com.example.musicplayer4.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** Tags read from a file. */
data class FileMeta(
    val title: String?, val artists: List<String>, val albums: List<String>, val genres: List<String>,
    val durationSeconds: Double,
)

class FileTools(private val context: Context, val root: File) {

    private val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma")

    // ───────────────────────────────── paths ─────────────────────────────────

    /** Full file for a stored path (relative paths are inside the Music folder). */
    fun file(path: String): File = File(path).let { if (it.isAbsolute) it else File(root, path) }

    fun exists(path: String): Boolean = file(path).isFile

    /** Path to STORE for a file: relative to the Music folder when it lives there. */
    fun relative(f: File): String =
        if (f.absolutePath.startsWith(root.absolutePath + File.separator)) f.absolutePath.removePrefix(root.absolutePath + File.separator)
        else f.absolutePath

    /** A free file name in [dir]: "Song.mp3", else "Song (1).mp3", "Song (2).mp3"... */
    fun uniqueTarget(name: String, dir: File = root): File {
        dir.mkdirs()
        var target = File(dir, name)
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var n = 1
        while (target.exists()) { target = File(dir, "$base ($n)$ext"); n++ }
        return target
    }

    // ─────────────────────────────── tags / duration ──────────────────────────────

    private fun splitValues(text: String?): List<String> =
        text?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: emptyList()

    /** Title / artist / album / genre / length of an audio file (empty values when unreadable). */
    fun readMeta(f: File): FileMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(f.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            FileMeta(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
                artists = splitValues(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)),
                albums = splitValues(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)),
                genres = splitValues(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)),
                durationSeconds = ms / 1000.0,
            )
        } catch (e: Exception) {
            FileMeta(null, emptyList(), emptyList(), emptyList(), 0.0)
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    fun duration(f: File): Double = readMeta(f).durationSeconds

    // ─────────────────────────────────── import ───────────────────────────────────

    /** Display name and size of a picked document. */
    fun describe(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
        var size = -1L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                }
            }
        } catch (_: Exception) {}
        return name to size
    }

    /** Copy a picked file into [dir]. Returns the new file, or null on failure. */
    fun copyFromUri(uri: Uri, name: String, dir: File = root): File? {
        val target = uniqueTarget(name, dir)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            if (target.exists() && target.length() > 0) target else { target.delete(); null }
        } catch (e: Exception) {
            target.delete(); null
        }
    }

    /** Audio files directly inside a picked folder (not recursive): (document uri, file name). */
    fun listAudioInTree(treeUri: Uri): Pair<String, List<Pair<Uri, String>>> {
        val dir = DocumentFile.fromTreeUri(context, treeUri) ?: return "" to emptyList()
        val files = dir.listFiles()
            .filter { it.isFile && (it.name ?: "").substringAfterLast('.', "").lowercase() in audioExtensions }
            .mapNotNull { f -> f.name?.let { f.uri to it } }
        return (dir.name ?: "Imported") to files
    }

    // ───────────────────────────── rename / delete / scan ─────────────────────────────

    /** Rename the real file. Returns the new STORED path, or null if it failed (missing / name taken). */
    fun renameFile(path: String, newName: String): String? {
        val old = file(path)
        if (!old.isFile) return null
        val target = File(old.parentFile, newName)
        if (target.exists()) return null
        return if (old.renameTo(target)) relative(target) else null
    }

    fun delete(path: String) { try { file(path).delete() } catch (_: Exception) {} }

    /** Every audio file under the Music folder, keyed by lower-case file name. */
    fun indexByName(): Map<String, File> {
        val index = HashMap<String, File>()
        root.walkTopDown().filter { it.isFile && it.extension.lowercase() in audioExtensions }
            .forEach { index.putIfAbsent(it.name.lowercase(), it) }
        return index
    }
}
