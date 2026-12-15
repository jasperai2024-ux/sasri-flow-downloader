# SaSri Flow Downloader 2.0

Download links, videos, playlists and sound. Mac (Apple silicon) and Android.

## Get the apps
Every push builds both apps automatically (about 15 minutes).
Open the **Releases** page of this repository and download:
- `SaSri-Flow-Downloader-2.0.0-AppleSilicon.dmg` for Mac (macOS 13 or later)
- `SaSri-Flow-Downloader-2.0.0.apk` for Android (8.0 or later)

## Android signing
The APK is signed with the SaSri release key, so it installs as an update over earlier versions.
The key is never stored in this repository. It comes from four repository secrets:
`SASRI_KEYSTORE_B64`, `SASRI_STORE_PASSWORD`, `SASRI_KEY_ALIAS`, `SASRI_KEY_PASSWORD`.

## What's inside
- `app/` Android app (Kotlin, Jetpack Compose, yt-dlp via youtubedl-android)
- `mac/` Mac app (SwiftUI, bundled yt-dlp and ffmpeg)

Download only what you own or have permission to save. Private and copy-protected videos are not supported.
