# Changelog

## 1.0.6-test — player UI refresh

- Reworked the main player screen into a compact dark, card-based layout.
- Added a circular album-art presentation with a violet/cyan ambient ring.
- Added native Android Sharesheet support for the currently playing track.
- Added a service-backed mini-player to queue, favorites, playlist, and playlist-detail screens.
- Preserved the existing playback service, MediaSession, notification, and queue contracts.
- Increased the Android version code to 7 for upgrade installation testing.

## 1.0.0 — initial repository baseline

## Unreleased

- Refresh the player and library screens with a consistent dark theme and more accessible spacing.
- Add album, artist, folder, recent-play, and most-played library filters.
- Add user-approved MediaStore metadata editing and locally selected synchronized LRC lyrics.
- Add user-controlled playlist backup and restore, and disable automatic app-data backups.

- Imported the native Java/XML Android source.
- Added a reproducible Gradle Wrapper and modern Android build configuration.
- Updated media and notification permissions for current Android versions.
- Added guarded receiver registration, foreground media service typing, and API-compatible notification builders.
- Implemented current-song access, saved queue persistence, and service-owned sleep timer behavior.
- Added CI and signed-release GitHub Actions workflows.
