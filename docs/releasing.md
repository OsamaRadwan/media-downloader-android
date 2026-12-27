# Publishing an Android release

The public repository is `OsamaRadwan/media-downloader-android`. GitHub Pages publishes `docs/index.html` from `main`; that page reads public GitHub Releases and lists each published version with its APK, release notes, and source archive. Only versions with an actual generic-package APK are listed. The first available build is v1.49.

1. Update `android:versionCode` and `android:versionName` in `AndroidManifest.xml`, and write `docs/releases/v<version>.md` with changes and install notes.
2. Run `./test.ps1` and `./build.ps1`. Confirm the signed `MediaDownloader.apk` reports the expected package and version with Android SDK `aapt dump badging`.
3. Record the APK's SHA-256 in the release notes. Copy it to `MediaDownloader-v<version>.apk` for the GitHub Release asset. Keep the root `MediaDownloader.apk` in the source commit as requested.
4. Commit and push `main`; create and push the `v<version>` tag on that exact commit.
5. Publish a GitHub Release from the tag. Paste the matching release notes and upload the versioned APK. Check the asset's SHA-256 and direct download URL.
6. Open the [download page](https://osamaradwan.github.io/media-downloader-android/) and confirm the new version, APK link, and notes appear. GitHub Pages lists prereleases in the archive. Update the static archive, featured stable version, links, and checksum in docs/index.html alongside each stable release so they work when the API is unavailable. Keep the same version and links in README.md. A release whose phone journey has not been tested should say so clearly and remain a prerelease until verified.

The build uses the local Android SDK at `D:\Random\AndroidSdk` and defaults to `C:\apktool\uber-apk-signer.jar`. Use `-Signer` to specify another copy of the tool. For updates to the debug-signed sideload builds, use `./build.ps1 -LegacyDebugSigning`. Verify the signer against the previous public APK, then check the package name and increasing version code. Keep local keys and diagnostic exports out of the repository.
