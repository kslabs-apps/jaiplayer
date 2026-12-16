---
type: Specification
title: Song tags
description: How JaiPlayer reads a song's title, artist, album and cover from the file and where they show.
tags: [songs, metadata, ui]
---

# Song tags

A song (an audio-only file, `isSong`) shows what its file says about itself instead of the file name.

- **Read:** title, artist, album and the embedded cover. Android: the system's `MediaMetadataRetriever`, the cover scaled to 512 px (the notification passes it through the system). Desktop: `TagParser`, our own small reader of ID3v2.3/2.4 (mp3), FLAC and MP4 (m4a); other types keep the file name. No new dependency.
- **Fallback:** a missing tag falls back to the file name; a missing cover to `cover`, `folder` or `front` (jpg, jpeg, png) beside the file. Android finds that only for a `file:` URI, since a `content:` URI hides its folder.
- **When:** in the background when a list starts, the playing song first (with its cover), the others text only; only the playing song keeps its cover in memory.
- **Where it shows:** the player (cover, title, artist, album) and the queue through `EpisodeItem` and `SongDetails`; the cover through the player's `artwork` slot; the Recent list (the title is kept once the tags are read); the notification, lock screen and Bluetooth through `PlayerSession` (Android).
- Music videos are not songs: they keep their file name.
- **Still a song after renaming:** a library song has no extension in its address (`content://media/external/audio/media/42`) and its tag title has none either, so `isSong` also accepts library audio addresses, and Recent remembers each song it stored (`recent.songs`, `KnownSongs`). Folder cover for `content:` URIs is not done: reading a picture beside the song needs the images permission or a folder grant the app does not hold.
- **Owner's decision (2026-12-02):** no `READ_MEDIA_IMAGES` permission to find a folder cover for `content:` URIs ("No, leave as is"). Folder covers stay for `file:` URIs (and all desktop files) only; embedded covers cover the rest.
