# Media Downloader for Android

Save videos, photos, and albums from TikTok, Instagram, and RedNote to Android’s Downloads folder. Tap the floating arrow on a post, or send its link to Media Downloader through the Android Share menu.

**[Download v2.0.0 APK](https://github.com/OsamaRadwan/media-downloader-android/releases/download/v2.0.0/MediaDownloader-v2.0.0.apk)** · [Release notes](docs/releases/v2.0.0.md) · [All versions](https://osamaradwan.github.io/media-downloader-android/) · [SHA-256](https://github.com/OsamaRadwan/media-downloader-android/releases/download/v2.0.0/MediaDownloader-v2.0.0.apk.sha256)

## What’s new in 2.0

Calibrate Share controls on your phone, save just the TikTok Story tab you’re viewing, and choose the right post more reliably in scrolling feeds. The first-launch guide lets you start calibration or skip it. Open **Settings → Detection** anytime to review, reset, or rescan one app or all apps. Detection can check Share controls in other social apps without enabling downloads from them.

**Change from v1.68** — One tap saves just the visible TikTok Story photo or video. Tap again on a different tab to save it.

## Get started

1. Install the APK on Android 10 or newer. This is a debug-signed sideload build. Install over a previous release of `com.codex.mediadownloader` to preserve its settings and download history. The earlier prototype used a separate package.
2. For the floating arrow, allow display over other apps and enable Media Downloader in Android Accessibility. It uses the source app’s Share and Copy link controls to capture a fresh link. Allow notifications for silent progress and completion updates.
3. Open a supported post and tap the arrow. Long-press it to open Downloads. Tap a notification to go to the relevant entry.

## Downloads and settings

- Run up to three downloads at once. Browse or search history, check speed, size, and thumbnails, open files or source posts, retry failures, and recover missing photos from partial albums.
- Adjust placement by app and view, including Instagram Home and Reels. Preview size, padding, color, background, and opacity live. Choose a built-in icon or import up to 30 transparent images.
- The app ranks accessible renditions and checks the resulting media. Availability and resolution depend on the source. Instagram Stories require access to the exact Story media. A public link alone may be insufficient.
- New files use available profile, account, post, and publication details. Supported MP4s and JPEGs store clean source links and available captions and hashtags. Original HEIC files are kept intact, with details in the download record.
- **Export diagnostic report** saves a report you can review and share yourself. Local failure and operation logs cover the current UTC day and the preceding six days. The app cleans up its own logs and does not automatically send reports.

See the [feature catalog](FEATURES.md) for supported views, quality checks, permissions, privacy, and limitations.

## Build and verify

Use PowerShell with the Android SDK and signer paths configured in [build.ps1](build.ps1). The build produces `MediaDownloader.apk` at the repository root.

```powershell
./test.ps1
./build.ps1
```

[Architecture](docs/architecture.md) · [Project instructions](AGENTS.md) · [Release checklist](docs/releasing.md) · [Change requests](DEVELOPMENT_GOAL.md) · [Pending changes](PENDING_CHANGES.md) · [Changelog](CHANGELOG.md)
