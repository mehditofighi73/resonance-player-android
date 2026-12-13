# Architecture notes

- **UI:** native Android Activities and XML layouts, with local library filters for albums, artists, folders, recent plays, and play counts.
- **Playback:** MusicService owns the MediaPlayer, queue state, MediaSession, foreground notification, audio focus, and service-level sleep timer.
- **Queue:** QueueManager owns the current and original queues, shuffle/repeat state, and queue position.
- **Persistence:** DatabaseHelper stores favorites, playlists, and play statistics in SQLite. Playlist backups use user-selected Storage Access Framework documents; LRC file permissions and queue snapshots are stored in app-private SharedPreferences.
- **Metadata and lyrics:** MediaStore metadata edits request Android's write confirmation; synchronized lyrics are read from a user-selected local text document.
- **Artwork:** AlbumArtCache and HighQualityAlbumArtCache provide in-memory and disk caching.
- **Build:** Gradle Wrapper + Android Gradle Plugin; JDK 17; compile/target API 36; minimum API 21.
- **Release:** a repository-scoped GitHub Actions workflow signs the APK from encrypted repository secrets.
- **Privacy:** automatic Android backups are disabled; the app has no network permission and does not upload library data.
