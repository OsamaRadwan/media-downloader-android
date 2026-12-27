# Media Downloader for Android

Save videos, photos, and albums to Android’s Downloads folder. Tap the floating arrow on a post, or send its link to Media Downloader through the Android Share menu.

**[Download v2.3.0 APK](https://github.com/OsamaRadwan/media-downloader-android/releases/download/v2.3.0/MediaDownloader-v2.3.0.apk)** · [Release notes](docs/releases/v2.3.0.md) · [All versions](https://osamaradwan.github.io/media-downloader-android/) · [SHA-256](https://github.com/OsamaRadwan/media-downloader-android/releases/download/v2.3.0/MediaDownloader-v2.3.0.apk.sha256)

**Android 10+ · Build 88 · 2.28 MiB · Debug-signed APK**

## What’s new in v2.3.0

- **15 enabled sources.** TikTok, Instagram and RedNote now come with Facebook, YouTube Shorts and image posts, Likee, Pinterest, Threads, X, Douyin, Weibo, Bluesky, Reddit, Snapchat Spotlight and 9GAG. Kwai remains a separate draft, off by default. Check [coverage by app](docs/SUPPORTED_APP_TESTS.md#at-a-glance) for the difference between native arrow tests, shared links and controlled examples.
- **Download again.** Replace a saved single video in place. The app checks the post and file before writing, keeps the existing copy if the new one has fewer pixels or loses audio, and updates the preview and file details after a successful save.
- **Optional full-resolution TikTok video.** In Settings, enable **TikTok full resolution** to combine a higher-resolution picture with audio from the same post. Original mode stays on by default. A playback stream takes priority over an export that may carry a platform watermark.
- **Automatic setup.** Add a compatible app with its name and package ID, then test the arrow on a post. There are 33 built-in placement options. Once the app captures the link, you can keep scrolling.
- **Public page recovery.** If a normal lookup cannot find the media, an eligible request can try one isolated, muted browser session in the background. Private posts, sign-in prompts and rate limits can still prevent a download.

For a [Reddit comment picture](FEATURES.md#reddit-integration), tap **Share** on that reply and choose **Download with Media Downloader**. The arrow on the feed saves the post. For [9GAG](FEATURES.md#9gag-integration), share a public picture or clip, or use the arrow in a supported feed or viewer.

## Automatic profiles

Open **Settings → Applications → Add application**, choose the installed app and tap **Open app**. Open one media item and tap Download. The first tap can discover the screen and its sharing controls. A verified download saves a real file. The app keeps learning as you visit other feeds, Stories and players.

You can also import just an app name and package ID. A [Minimal profile](tests/fixtures/AutomaticProfiles/minimal.json) starts empty. [Partial](tests/fixtures/AutomaticProfiles/partial.json) supplies hints and [Complete](tests/fixtures/AutomaticProfiles/complete.json) describes a declared set of workflows. Every phone checks the live controls and learns its own positions. Downloading still requires a supported link or permission to read the shared image.

When a source app moves Share or changes its button ID, the downloader looks for the action on the current item and can remember a verified replacement. This works for the built-in sources and apps you add. A fixed button can use a shortcut after confirmation. A scrolling post still needs its live action. If Android exposes too little information to identify Share, use the source app’s Share menu or repair the control.

See [setup and repair](FEATURES.md#adding-another-source-application), the [profile format](docs/CR-014.md), the [controlled tests](docs/CR-014-REPORT.md) and the [HMD results for all four apps](docs/CR-014-PHONE.md).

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

Use `-Signer <path-to-jar>` when your copy of the signing tool is elsewhere. For a development phone that already uses the original bundled debug certificate, add `-LegacyDebugSigning` to the build command. It checks that certificate before copying the APK and leaves your normal debug keys alone. Use a private signing key for production distribution.

[Architecture](docs/architecture.md) · [Project instructions](AGENTS.md) · [Release checklist](docs/releasing.md) · [Change requests](DEVELOPMENT_GOAL.md) · [Pending changes](PENDING_CHANGES.md) · [Changelog](CHANGELOG.md)
