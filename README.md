# MX Style Player

A dark, flat-structure Android video and audio player, inspired by MX Player.

- Folder library with automatic scan, thumbnails, new badges, list and grid views, search and sort.
- Full-screen player: swipe to seek, brightness and volume gestures, double tap, lock, speed, screen size, rotate, mini screen, SRT/VTT subtitles, resume.
- Music section: tracks, playlists, albums, artists, folders, shuffle, background play.
- Private folder with PIN (hides items in this app only, no encryption), network stream links, light and dark themes.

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

Equalizer, file transfer, local network and cloud drive, opening files from other apps.
