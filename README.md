# MX Style Player

A dark, flat-structure Android video and audio player, inspired by MX Player.

- Plays video and audio files (picked with the system file picker).
- Keeps playing in the background, with a media notification.
- Mini screen (picture-in-picture) for video.
- Dark theme, built with Media3 ExoPlayer and Jetpack Compose.
- Library screen with All / Video / Audio tabs, list and grid views, search, and sort by date or title (oldest or newest).
- Per-item menu (play, remove from list), mini player bar, and a video preview when a video is playing.

## Build

1. Make sure `.github/workflows/build.yml` exists with this content (create it by typing that path in GitHub's "Add file > Create new file"):

```yaml
name: Build APK
on: [push, workflow_dispatch]
jobs:
  apk:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Restore folders
        run: python3 restore.py
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: android-actions/setup-android@v3
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.9'
      - run: gradle assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: mx-style-player-apk
          path: app/build/outputs/apk/debug/app-debug.apk
```

2. Push. Download the `mx-style-player-apk` artifact from the Actions tab and install `app-debug.apk`.

## Not yet included

Subtitles, gesture controls (brightness and volume by swiping), network streams, folder browsing, private folder, and opening files from other apps.
