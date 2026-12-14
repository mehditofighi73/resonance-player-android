# Changelog

## 1.0.5 — stable release

- Improved local music library browsing with album, artist, folder, recent-play, and most-played filters.
- Added responsive search filtering while preserving the song adapter and album-art cache.
- Improved playback queue state synchronization, shuffle/repeat behavior, and repeat-one support.
- Added local synchronized LRC lyrics and playlist backup/restore.
- Refined album-art caching and playback UI behavior.
- Preserved the native Java/XML architecture and background playback service.

## 1.0.0 — initial repository baseline

- Imported the native Java/XML Android source.
- Added a reproducible Gradle Wrapper and modern Android build configuration.
- Updated media and notification permissions for current Android versions.
- Added guarded receiver registration, foreground media service typing, and API-compatible notification builders.
- Implemented current-song access, saved queue persistence, and service-owned sleep timer behavior.
- Added CI and signed-release GitHub Actions workflows.
