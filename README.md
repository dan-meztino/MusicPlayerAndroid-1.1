# Music Player 4 — Android

Android version of the MusicPlayer4 desktop app. Native Kotlin + Jetpack Compose, Media3 ExoPlayer, youtubedl-android.
Built in the cloud by GitHub Actions — no Android Studio needed. See `GITHUB_AND_PHONE_GUIDE.md`.

## Same as desktop
Library (All / Favorites / Hidden / by artist, album, genre), playlists with a saved session each (order, shuffle, loop,
removed-from-queue marks, position), sort / filter (sort cancels shuffle, filter doesn't), fuzzy search, multi-select
actions, tags, favorites, relink missing songs, YouTube song / playlist download, background playback with notification.

## Different on a phone
* No writing tags INTO the audio files (tags live in the app's library).
* No volume slider (use the phone's buttons).
* No drag-and-drop: select a song in a plain playlist and use "Move up / Move down" in the ⋮ menu of the selection bar.
* Desktop menus became the ⋮ sheet at the top right.

## Folder layout
* `core/`     pure Kotlin logic (no Android) — tested with `tools/core-tests` (57 checks)
* `data/`     Storage (JSON files) and FileTools (file copy / tags / duration)
* `player/`   PlaybackService (ExoPlayer) and Downloader (yt-dlp)
* `ui/`       view model, screens, dialogs, and `actions/` (the controllers)

## Music location
`Android/data/com.example.musicplayer4/files/Music` — copy files there over USB, then Menu > Library > Check for missing files,
or just use Menu > Library > Import audio files.

## Status
The `core` package is compiled and tested. The Android layer (UI, service, downloader) was written without being able to
compile it, so the first GitHub build may show errors — paste the red error text back and it gets fixed.
