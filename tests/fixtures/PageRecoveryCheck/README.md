# Replaying the background recovery checks

These are offline Android fixtures. The [verification report](../../../docs/BACKGROUND_BROWSER_VERIFICATION.md) distinguishes fixture results from real posts. Start in the repository root with PowerShell, the project's JDK and Android SDK, Python 3 and either FFmpeg on PATH or `imageio-ffmpeg` installed. Use a disposable emulator with no personal accounts. Keep the device serial explicit throughout.

## Build the test package

The signing example uses this project's existing development certificate. Supply the local path to the APK signing tool. A baseline for the screen comparison requires copies of `MediaDownloader.apk`, `AndroidManifest.xml` and `build/compiled-classes.jar` from **the same pre-change build** in one directory, with the jar at its root. Keep that directory separate from the current build.

```powershell
$signer = 'C:\apktool\uber-apk-signer.jar'
$adb = 'D:\Random\AndroidSdk\platform-tools\adb.exe'
$device = 'emulator-5584'  # Replace with the disposable emulator's serial.
& .\build.ps1 -LegacyDebugSigning -Signer $signer
& .\test.ps1
$build = & .\tests\fixtures\PageRecoveryCheck\build.ps1 -Signer $signer
$probe = ($build | Where-Object { $_ -like 'Page probe *' } | Select-Object -Last 1).Substring(11)
& $adb -s $device install -t -r $probe
```

The builder checks the original DEX against the APK, keeps it as `classes.dex` and adds the fixture in `classes2.dex`. The separate `.pagecheck` package has no Internet permission. The WebView runs the actual inspection asset, and test pages and binary files are generated locally. The test tones are 661 Hz and 917 Hz. No production APK is modified by the fixture build.

## Exercise the service, single-use process and storage

```powershell
function Invoke-RecoveryChecks([string]$Checks) {
    $runner = 'com.codex.mediadownloader.pagecheck/com.codex.mediadownloader.PageCheck'
    $report = & $adb -s $device shell am instrument -w -e checks $Checks $runner
    $report
    if ($LASTEXITCODE -or !($report -match '^INSTRUMENTATION_CODE: -1\s*$') -or
        ($report -match '^INSTRUMENTATION_RESULT: error=')) { throw 'Fixture failed' }
}
Invoke-RecoveryChecks 'DIRECT,DIRECT_ALBUM,DIRECT_VIDEO,PASSIVE,PHOTO,DELAYED,STRUCTURED,VIDEO,MANIFEST,OBSERVED,STREAM_RETRY,SILENT,PHOTOS,VIDEOS,MIXED,NUMBERED,UNKNOWN,DUPLICATES,RESUME,CANCEL'
Invoke-RecoveryChecks 'guards,grant,RENDERER,PHOTO,REDDIT,REDDIT_WRONG,REDDIT_DENY,REDDIT_RATE,REDDIT_LONG,CONFLICT,RATE,DENY,LOGIN,SIGNIN,WRONG_PAGE,WRONG,CHANGE,STALLED,LOOP,OPENEND,LOGIN_JS,BLOB,TIMEOUT,PHOTO'
Invoke-RecoveryChecks 'THREADS'
Invoke-RecoveryChecks 'layouts'
Invoke-RecoveryChecks 'TRANSIENT,LATE_PAIR,LATE_CONFLICT'
Invoke-RecoveryChecks 'responseEnds,lowOnly'
Invoke-RecoveryChecks 'tiktokQuality,providers:tiktok_.*'
Invoke-RecoveryChecks 'providers'
Invoke-RecoveryChecks 'privacy'
```

The `guards` run also checks an Instagram album where the canonical link and creator-prefixed Open Graph link share a post code. Expect `authorAlbum` to save three originals in order at 4000 × 3000, 1600 × 1200 and 2048 × 1536 with zero rendering sessions. The companion host cases reject a different creator, a missing canonical link, ambiguous owners, a different post and a different host.

The `layouts` group verifies the strip, permalink, delayed record, same-post embed and missing-container cases. The `lateAlbum` case replaces the initial error route with three real records 9.8 seconds after script startup. Each album must save the same three distinct originals in order. The complete embed needs zero browser sessions. The scripted cases each need one. The player case must save a fresh 960 × 540 file with matching audio. The `latePlayer` case starts with a rejected transfer and a 640 × 360 listing. A fresh 960 × 540 source appears 3.8 seconds later. Only that full file should transfer. Four ambiguous, conflicting or partial strips must fail without a handoff. The offline fixture cannot establish whether a website makes the selected post available.

`responseEnds` serves generated files to an offline, detached Android WebView. It runs the production inspection asset with the native request list deliberately empty. A mismatched audio timeline arrives before the correct one. The test checks completed response sizes inside the page and the final track pair returned by the reader. This test isolates the observation mechanism. The separate `LATE_PAIR` test verifies transfer and saved tracks. `lowOnly` imposes a shorter 7.5-second deadline and verifies that a 360p-only listing never replaces a failed 1080p stream, even when the page is stable.

`TRANSIENT` exposes an original for 900 ms and then reverts to a thumbnail. The saved image must still be 4000 × 3000. `LATE_PAIR` introduces 175 site resources, a lower-quality video and then the 1080p stream and matching audio separately. The saved file must match both reference tracks, with no full transfer of the lower-quality or neighboring file. `LATE_CONFLICT` switches the post ID before handoff and must save nothing. The fixture verifies the observed request path and saved media with generated files. It does not simulate successful Internet delivery of the browser subresources.

`tiktokQuality` uses distinct generated recordings for clean playback and the larger export. It checks the TikTok address fields, HTML tags, structured listings and rendered player sources. No request should reach the export when any clean video works, including after a broken mirror. A 404, missing required audio or an export-only listing must still produce one saved file. The tests read the saved frame and compare compressed video and audio samples with the expected recording. `tiktokFiles` runs the eight cases that work without starting a WebView and leaves out only `RENDERED_PLAY`. Use it on devices whose browser lacks the required audio mute control.

- Use a current Android WebView with mute support for the full suite. On a WebView lacking that feature, run `Invoke-RecoveryChecks 'DIRECT,DIRECT_ALBUM,DIRECT_VIDEO,PASSIVE,unsupported,grant'`. The two deliberate refusals confirm that the normal error survives and no page runs.
- Negative tests expect a failed job with zero files. Inspect the instrumentation result code as well as the shell exit status. Two cases deliberately wait for the full browser deadline. Repeated cases in one invocation are checked each time and share the same final result key.
- `PageJobs` exercises normal intake, receipt replay, duplicate protection, actual Android storage and interrupted retry. `PageProviders` supplies a known failed first lookup, then uses the real browser and existing transfer handoff. It inspects each saved file. The independent profile example tests only ordered source discovery. The matrix does not contact provider websites.
- For the optional network-isolation check use `Invoke-RecoveryChecks 'vpn'` **only on an offline test emulator with no other VPN**. Review Android's emulator confirmation for Offline document checks if prompted. The fixture limits its disposable interface to its own offline package, verifies Android's active transport and absence of a process binding, then closes it. It reads and forwards no packets. This checks route selection, storage separation and two saved jobs. It cannot establish public Internet reachability. See [Android per-app network selection](https://developer.android.com/reference/android/net/VpnService.Builder#addAllowedApplication(java.lang.String)).

## Compare the screen recordings

The [flow fixture](../PageFlowCheck) uses the real app and Instagram **package names** on an isolated emulator. It will conflict with real installs. Use an empty disposable image only. Both fixture APKs are test-only and offline. The feed draws synthetic posts, renders a video with a test tone and records the Share, Copy and playback events. The service receives local responses. Each recording resets fixture rows, opens this test feed and taps the normal arrow. The comparison includes Android's notification shade and the actual Downloads page.

1. Build the three APKs with the commands below. Each command prints an `Offline flow` path. All three must use the same test key. Existing app resources and screen settings must match the baseline.
2. Install the feed and the **before** package on the disposable emulator using `adb -s <serial> install -r -t <path>`. Enable the test app's Accessibility service, grant notification permission and complete setup. Use portrait 720 × 1600 at 300 dpi, English, the normal left arrow at (56, 839) and matching animation, font and notification settings. The recorded screen comparator uses this geometry.
3. Run the three baseline recordings. Replace the downloader with the **after** test APK using the same install command. Verify Accessibility and notifications are still enabled. Keep the same emulator, settings, feed and post codes. Run the other seven recordings. Use a fresh output directory each time.

```powershell
$flow = '.\tests\fixtures\PageFlowCheck'
$baseline = '.\build\page-recovery-20261225\before'
$out = '.\build\recovery-replay'
& "$flow\build.ps1" -Signer $signer -Case feed
& "$flow\build.ps1" -Signer $signer -Case before -Baseline $baseline
& "$flow\build.ps1" -Signer $signer -Case after

# With the offline feed and the baseline installed
& "$flow\record.ps1" -Device $device -Out "$out\before-normal" -Mode DIRECT_ALBUM
& "$flow\record.ps1" -Device $device -Out "$out\before-retry" -Mode TIMEOUT -Code 0042 -Retry
& "$flow\record.ps1" -Device $device -Out "$out\active-before" -Mode DIRECT_ALBUM -InspectProgress

# After replacing only the test downloader with the current test build
& "$flow\record.ps1" -Device $device -Out "$out\verified-normal" -Mode DIRECT_ALBUM
& "$flow\record.ps1" -Device $device -Out "$out\verified-recovery" -Mode PHOTOS
& "$flow\record.ps1" -Device $device -Out "$out\verified-slow" -Mode SLOW_ALBUM
& "$flow\record.ps1" -Device $device -Out "$out\verified-retry" -Mode TIMEOUT -Code 0042 -Retry
& "$flow\record.ps1" -Device $device -Out "$out\verified-stop" -Mode CANCEL -Code 0043
& "$flow\record.ps1" -Device $device -Out "$out\active-normal" -Mode DIRECT_ALBUM -InspectProgress
& "$flow\record.ps1" -Device $device -Out "$out\active-recovery" -Mode PHOTOS -InspectProgress
python -B "$flow\compare.py" $out verified
```

Check for ten job lines and one normalized active notification line. The comparator checks the arrow crop against the baseline, the notification labels and destinations, the event sequence, terminal job identity and file order, plus video frames against the corresponding stills. Also inspect the recordings for visible prompts, browser feedback or interruptions. The interruption case stops the real service during a deliberately slow lookup through a test-only hook. It adds no user control. Discard the test emulator when finished. Use only the ordinary root APK for a separate live check.
