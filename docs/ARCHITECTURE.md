# Architecture notes

- **UI:** native Android Activities and XML layouts.
- **Playback:** MusicService owns the MediaPlayer, queue state, MediaSession, foreground notification, audio focus, and service-level sleep timer.
- **Queue:** QueueManager owns the current and original queues, shuffle/repeat state, and queue position.
- **Persistence:** DatabaseHelper stores favorites, playlists, and play statistics in SQLite. Saved queue snapshots are stored by QueueActivity in app-private SharedPreferences.
- **Artwork:** AlbumArtCache and HighQualityAlbumArtCache provide in-memory and disk caching.
- **Build:** Gradle Wrapper + Android Gradle Plugin; JDK 17; compile/target API 36; minimum API 21.
- **Release:** a repository-scoped GitHub Actions workflow signs the APK from encrypted repository secrets.
