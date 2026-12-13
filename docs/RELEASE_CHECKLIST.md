# Release checklist

## Before a public release

- [ ] GitHub CI succeeds on main.
- [ ] A signed Release build succeeds with the configured repository secrets.
- [ ] apksigner verify --verbose --print-certs succeeds.
- [ ] The APK installs on a clean Android 13+ device.
- [ ] A library with a small, medium, and large music collection is scanned correctly.
- [ ] Playback survives screen-off, app navigation, and Activity recreation.
- [ ] Notification controls, lock-screen controls, and audio-focus interruptions work.
- [ ] Queue reorder, save, restore, shuffle, repeat, and repeat-one are tested.
- [ ] Favorites, playlists, equalizer presets, cache clearing, and sleep timer are tested.
- [ ] Playlist backup export/import works with valid, duplicate, malformed, and oversized files.
- [ ] Metadata editing honors MediaStore write confirmation and updates the library.
- [ ] LRC file permissions persist after app restart; lyrics stop updating after leaving the player.
- [ ] Album, artist, folder, recent, and most-played filters work with empty and large libraries.
- [ ] Permission-denied and notification-denied paths do not crash.
- [ ] The SHA-256 checksum is published beside the APK.
- [ ] The repository visibility and release notes are reviewed before public distribution.

## Versioning

Use a new, increasing versionCode for every published update and a matching semantic version tag (for example v1.0.1). Never replace or regenerate the release signing key for an ordinary app update.
