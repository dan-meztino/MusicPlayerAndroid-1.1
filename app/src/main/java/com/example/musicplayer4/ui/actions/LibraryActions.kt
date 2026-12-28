// ════════════════════════════════════════════════════════════════════════════════════════════════
//                                      LIBRARY ACTIONS
// ════════════════════════════════════════════════════════════════════════════════════════════════
// Whole-library jobs (like LibraryActions on the desktop):
//   refresh / relink missing / recalculate durations      import files / import a folder as a playlist
//   remove songs from the library / clear library         rename an artist, album or genre everywhere
// Slow jobs run on a background thread (Dispatchers.IO); the popups and state updates go back to the main thread.

package com.example.musicplayer4.ui.actions

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.musicplayer4.core.TagKind
import com.example.musicplayer4.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryActions(private val vm: MainViewModel) {

    private val lib get() = vm.library

    // ───────────────────────────────── checking the files ─────────────────────────────────

    fun refresh() {
        val missing = lib.allSongs().count { !vm.files.exists(it.path) }
        vm.refresh()
        vm.toast(if (missing == 0) "All ${lib.songs.size} songs found." else "$missing song(s) are missing (marked ⚠).")
    }

    /** Look for missing songs by FILE NAME anywhere under the Music folder and fix their paths. */
    fun relinkMissing() {
        vm.busy = "Searching for missing songs…"
        vm.viewModelScope.launch {
            val fixed = withContext(Dispatchers.IO) {
                val index = vm.files.indexByName()
                var n = 0
                lib.batch {
                    for (s in lib.allSongs()) {
                        if (vm.files.exists(s.path)) continue
                        val hit = index[s.path.substringAfterLast('/').lowercase()] ?: continue
                        val rel = vm.files.relative(hit) ?: continue
                        lib.setPath(s.id, rel); n++
                    }
                }
                n
            }
            vm.busy = null
            vm.reload()
            vm.toast(if (fixed == 0) "No missing songs could be relinked." else "Relinked $fixed song(s).")
        }
    }

    fun recalculateDurations() {
        vm.busy = "Reading song lengths…"
        vm.viewModelScope.launch {
            val n = withContext(Dispatchers.IO) {
                var count = 0
                lib.batch {
                    for (s in lib.allSongs()) {
                        val f = vm.files.file(s.path)
                        if (!f.isFile) continue
                        val d = vm.files.duration(f)
                        if (d > 0 && d != s.duration) { lib.setDuration(s.id, d); count++ }
                    }
                }
                count
            }
            vm.busy = null
            vm.reload()
            vm.toast("Updated $n duration(s).")
        }
    }

    // ───────────────────────────────────── importing ─────────────────────────────────────

    /** Files picked with the system file picker. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        askTags { useTags -> runImport(uris.map { it to (vm.files.describe(it).first) }, null, useTags) }
    }

    /** A picked folder: its audio files are imported and put into a playlist named after the folder. */
    fun importFolder(tree: Uri) {
        val (folderName, files) = vm.files.listAudioInTree(tree)
        if (files.isEmpty()) { vm.showMessage("Nothing to import", "No audio files were found directly inside that folder."); return }
        askTags { useTags -> runImport(files, folderName, useTags) }
    }

    private fun askTags(then: (Boolean) -> Unit) {
        vm.choose("Import", listOf("Use tags found in the files", "Use file names only")) { then(it.startsWith("Use tags")) }
    }

    private fun runImport(items: List<Pair<Uri, String>>, playlistName: String?, useTags: Boolean) {
        vm.busy = "Importing ${items.size} file(s)…"
        vm.viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                // songs already in the library, recognised by file name + size (so re-importing is harmless)
                val known = lib.allSongs().mapNotNull { s ->
                    val f = vm.files.file(s.path); if (f.isFile) f.name.lowercase() to f.length() else null
                }.toHashSet()
                val ids = mutableListOf<String>()
                var added = 0; var duplicates = 0; var failed = 0
                lib.batch {
                    for ((uri, name) in items) {
                        val (_, size) = vm.files.describe(uri)
                        if ((name.lowercase() to size) in known) {
                            // already there: still put the existing song into the new playlist
                            lib.allSongs().firstOrNull { vm.files.file(it.path).name.equals(name, true) }?.let { ids += it.id }
                            duplicates++; continue
                        }
                        val copy = vm.files.copyFromUri(uri, name) ?: run { failed++; null } ?: continue
                        val meta = vm.files.readMeta(copy)
                        val relPath = vm.files.relative(copy) ?: continue
                        val id = if (useTags) lib.addSong(relPath, meta.durationSeconds, meta.title, meta.artists, meta.albums, meta.genres)
                                 else lib.addSong(relPath, meta.durationSeconds)
                        ids += id; added++
                        known += copy.name.lowercase() to copy.length()
                    }
                    if (playlistName != null && ids.isNotEmpty()) {
                        val baseName: String = playlistName
                        var finalName: String = baseName
                        var n = 2
                        while (!lib.validPlaylistName(finalName)) {
                            finalName = "$baseName ($n)"
                            n++
                        }
                        lib.createPlaylist(finalName, ids)
                    }
                }
                Triple(added, duplicates, failed)
            }
            vm.busy = null
            vm.reload()
            val (added, dup, failed) = result
            vm.showMessage("Import finished", "Added $added song(s).\nSkipped $dup already in the library.\nFailed: $failed.")
        }
    }

    // ───────────────────────────────────── removing ─────────────────────────────────────

    /** Remove the selected songs from the library (and every playlist). The audio files stay on the phone. */
    fun removeSelected() {
        val ids = vm.selectedIds()
        if (ids.isEmpty()) { vm.toast("Select at least one song first."); return }
        vm.confirm("Remove from library", "Remove ${ids.size} song(s) from the library and every playlist? The audio files are not deleted.") {
            lib.batch { ids.forEach { lib.removeSong(it) } }
            vm.stopIfCurrentGone(vm.session.remove(ids))
            vm.clearSelection(); vm.reload()
        }
    }

    fun clearLibrary() {
        vm.confirm("Clear library", "Remove ALL songs and playlists from the library? Audio files are not deleted.") {
            val everything = lib.songs.keys.toList()
            lib.clearAll()
            vm.stopIfCurrentGone(vm.session.remove(everything))
            vm.view.source = com.example.musicplayer4.core.Source.All
            vm.session.playlist = null
            vm.reload()
        }
    }

    // ───────────────────────────────────── tags everywhere ─────────────────────────────────────

    fun renameTag(kind: TagKind) {
        val name = kind.name.lowercase()
        val options = lib.allTagValues(kind)
        if (options.isEmpty()) { vm.toast("No ${name}s in the library yet."); return }
        vm.choose("Rename a $name", options) { old ->
            vm.ask("Rename $name", "New name", old) { new ->
                if (new.isEmpty() || new == old) return@ask
                if (!lib.validName(new)) { vm.showMessage("Invalid name", "The name cannot contain  < > : \" / \\ | ? *"); return@ask }
                val n = lib.renameTagEverywhere(kind, old, new)
                vm.toast("Renamed on $n song(s).")
                vm.reload()
            }
        }
    }
}
