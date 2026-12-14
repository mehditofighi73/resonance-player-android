# Changelog

## [1.0.7-test] - UI redesign iteration

- Reworked the main screen into a restrained, dark premium layout.
- Rebalanced the Now Playing area, playback controls, utility actions, and library list.
- Refined search, filter chips, player controls, and song rows for clearer hierarchy.
- Preserved existing view IDs and playback event wiring; no MusicService or MediaSession changes.
- Kept the build on an isolated test branch; not merged into main and not an official release.

## [1.0.5-test]

- Debounced library search input and reused the song adapter during filtering.
- Added three-state repeat behavior (off, repeat all, repeat one).
- Included queue state in playback status broadcasts.
