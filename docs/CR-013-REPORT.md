# CR-013 verification report

13–14 December 2026 · [Approved plan](../CR-013-PLAN.md) · [Original requirements](../CR-009.md) · [Project tracker](../DEVELOPMENT_GOAL.md) · [Verification data](verification/cr-013/README.md)

[Release APK](#release-apk) · [Development APK](#current-apk) · [Clean build](#clean-rebuild-and-independent-checks) · [Physical phone](#physical-phone-and-live-media) · [Source tests](#built-in-sources-on-the-revised-apk) · [Adding an app](#same-build-acceptance) · [Import and restart](#local-calibration-after-import) · [Android export](#direct-android-profile-round-trip) · [Story timing](#story-timing-on-the-revised-apk) · [Scaling](#scaling-on-the-revised-apk) · [Scrolling](#scrolling-and-changing-layouts-on-android-10)

[All 12 implementation questions](#25--capability-assessment) · [Targeting inventory](#targeting-inventory) · [Original Stage 7 results](#initial-stage-7-evidence) · [Remaining limits](#remaining-verification-limits)

## Release APK

[Version 2.1.0](releases/v2.1.0.md) (84) packages the verified development revision. SHA-256 of the 2,075,013-byte APK is `337acb8451c57e8bb0279f3767b038ce0e06ff00c0e1473301f79fb095a5690e`. The manifest changes only the version name and code. A comparison of all 31 APK entries found changes to the binary manifest and three signing records. The DEX, resources and signing certificate match the final development APK below. The release passed 53 host groups, signature v3 verification and ZIP alignment.

The HMD Skyline on Android 15 received the release as an in-place update over `e4fb87fb`. The installed file matched the release digest. The application ID and first installation time were unchanged. Android still resolved the launcher, allowed the overlay and bound the Accessibility service to the updated process. This upgrade check did not exercise live transfers. The test matrix and performance results below refer to their original development builds. In those sections, **current** identifies the final development APK `a7286593`.

## Current APK

**Media Downloader 2.1.0-dev (83) adds compatible apps on the device and selects controls per action.** The same signed APK passed 127 controlled source checks per emulator on Android 10 and 15. All source outcomes agreed across the two devices. The HMD saved a live TikTok Story video with the first Story correction. Its last install was the subsequent Copy-button fix. The [physical results](#physical-phone-and-live-media) identify the APK for each test.

[Menu and identity evidence](verification/cr-013/menu/README.md) · [Requests](verification/cr-013/menu/requests.csv) · [Every recorded attempt](verification/cr-013/menu/controls.csv) · [Image evidence](verification/cr-013/menu/images.json) · [Android test commands](../tests/android/README.md)

| Build identity | Result |
| --- | --- |
| App | 2.1.0-dev (83), minimum API 29, target 35, 2,075,013 bytes |
| Signed APK SHA-256 | `a7286593afbc19daac55aa41802291e00276e88aaca7af724a47d0a17cdd2464` |
| DEX SHA-256 | `95b7265848f7b2f8573bc81d9c2dc974e23d6c44ad1ec169ee43a8241f340350` |
| Certificate SHA-256 | `1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953` |
| Recoverable source | `4719e8b7ba94a807dad4aae3eaed79a9eaca611a`. Local development checkpoint. No remote release or version change. |
| Packaging | Signature v3 and ZIP alignment passed. One DEX, no native libraries. Searched all 31 archive members in UTF-8 and UTF-16LE. The test gallery identities and synthetic Reel IDs were absent. |

### Current build results

| Environment | Captures | Control attempts | New PNGs checked twice | Bytes |
| --- | ---: | ---: | ---: | ---: |
| Android 10 emulator | 902 | 1,922 | 623 | 12,448,008 |
| Android 15 emulator | 435 | 1,035 | 147 | 2,980,623 |
| Total | 1,337 | 2,957 | 770 | 15,428,631 |

On the current signed build the fixture checks recorded 895 accepted results, 309 active duplicates and 133 deliberate stops. Accepted results include offline jobs and retries of the original job. **770 separate transfers** saved new files with distinct SHA-256 hashes. Each file matched its independently selected identifier, name, dimensions, color samples and byte count. Each used a single downloader read. The call to Share and the Copy event identified that same item. This is controlled gallery evidence. Live third-party downloads are listed separately below.

The [device reread](../tests/android/reread_gallery.py) also verified all 147 older Android 10 images after the in-place update. The [offline verifier](../tests/android/verify_evidence.py) recomputes the two Android 10 digests from the update test and the two direct export test digests, covering file fields in item order. Base disk hashes, sizes and modification times were unchanged after the read-only emulator sessions. A prior test-disk reset and host interruption are recorded in the historical results.

The 100 ms p95 performance goal was **met in some conditions**. The [Story measurements](#story-timing-on-the-revised-apk), [restarts](#process-restarts-and-the-methods-actually-used) and [toolbar comparison](#scrollbar-comparison) retain the misses. Only one physical manufacturer was available. No physical test of the final hash is claimed.

### Clean rebuild and independent checks

The local recovery checkpoint `refs/checkpoints/cr-013/android-export-verified` points to `cedd027266b4aaecdd437e4b1069fd3bea4d86ef`. The application code, resources, manifest and signed APK match the production source checkpoint above. The later changes cover the test harness, serialized inputs, evidence and documentation.

A Git archive of the inputs below contained neither an APK for Media Downloader nor a prior build directory. On the same Windows machine with JDK 21.0.7 and Android SDK 35, all 53 host groups matched the archived test names in order. The clean build produced the identical 2,075,013 bytes. ZIP alignment and v3 signature verification passed. Java emitted 12 warnings about Java 8 compatibility and missing Kotlin annotation metadata, plus a deprecation note. Reproducing the signed hash requires the same signing key and toolchain.

The earlier clean export had built the correct APK but failed profile verification. After the [byte preservation fix](#direct-android-profile-round-trip), six profile files matched their working copies, committed bytes, ZIP entries and recorded SHA-256 values. The exported verifier replayed the archive, including all 1,826 menu and identity cases across builds. Its [negative tests](../tests/android/evidence_selftest.py) rejected 61 individual changes to evidence and passed again with the original data. Separate checks matched all ten saved development APKs to their recorded digests, ZIP alignment and common signing certificate.

To recreate the source-only test from this local checkpoint, choose unused paths for the ZIP and output directory. Run the following in PowerShell from the repository root with the project toolchain installed.

```powershell
$ref = 'refs/checkpoints/cr-013/android-export-verified'
git archive --format zip --output build/cr013-replay.zip $ref -- AndroidManifest.xml src res libs build.ps1 test.ps1 tests docs FEATURES.md
if ($LASTEXITCODE) { throw 'Archive failed' }
Expand-Archive -LiteralPath build/cr013-replay.zip -DestinationPath build/cr013-replay
Push-Location -LiteralPath build/cr013-replay
try {
    .\test.ps1
    if ($LASTEXITCODE) { throw 'Host tests failed' }
    .\build.ps1
    if ($LASTEXITCODE) { throw 'Build failed' }
    if ((Get-FileHash -LiteralPath MediaDownloader.apk).Hash -ne 'a7286593afbc19daac55aa41802291e00276e88aaca7af724a47d0a17cdd2464') { throw 'APK mismatch' }
    python -B -X utf8 tests/android/verify_evidence.py --apk MediaDownloader.apk
    if ($LASTEXITCODE) { throw 'Evidence check failed' }
    python -B -X utf8 tests/android/evidence_selftest.py
    if ($LASTEXITCODE) { throw 'Negative tests failed' }
} finally {
    Pop-Location
}
```

### Physical phone and live media

The physical device was one HMD Skyline running Android 15. The last phone session was limited to the downloader and a temporary gallery. CR-008 remains closed.

| APK prefix | Direct evidence |
| --- | --- |
| `b3d7bbe2` | Initial [Stage 7 registration and live checks](#initial-stage-7-evidence). Subsequent on-device Story attempts included a stop at Copy and separate successful video and photo captures. |
| `12fc9534` | [First Story correction](#story-copy-follow-up). HMD job 4404 saved a new 1080 × 1920 HEVC/AAC Story. A physical reboot later verified profile and calibration persistence, with a new image after unlock. |
| `e4fb87fb` | Last physical install, in place. Linden Frames had no integration before setup. English, reordered Arabic, expanding and mirrored expanding menus plus a final normal item saved five distinct PNGs. Jobs 4415–4419 each opened one image for the downloader. Item 35104 exposed two Copy actions and neither was activated. The next healthy item used a validated static position. All five hashes, byte counts, dimensions and pixel checks passed again after removing the integration and fixture. Accessibility remained bound and the phone was returned to Home. |
| `f6a73fb3` through `a7286593` | Later changes were tested in the isolated Android environments. The HMD was already returned. No subsequent physical installation, social-media transfer or phone reboot is claimed. No second manufacturer was available. |

### Corrections after the live Story test

- **Covered Copy controls.** The mirrored fallback path could prefer a caption with a resource ID over its clickable parent. The caller could then miss a cover beside the real click owner. [CaptureFlow](../src/com/codex/mediadownloader/CaptureFlow.java) now makes the same choice by text lookup or bounded traversal. [LiveControl](../src/com/codex/mediadownloader/LiveControl.java) and [ControlTargeting](../src/com/codex/mediadownloader/ControlTargeting.java) check partial intersection, including the click owner when only its caption is named. An unreadable group or more than 16 children prevents activation.
- **Wrong Reel.** The disconnected Android 15 fixture displayed A and returned B. The prior APK admitted job 3016. The creator occupied y=0–51 under a system bar ending at y=136. Moving the creator below the bar restored rejection. Removing it reproduced the failure. A generic accessibility description could also hide an explicit text link. [InstagramReelPostIdentity](../src/com/codex/mediadownloader/InstagramReelPostIdentity.java) now reads the caption independently of the author. [InstagramReelView](../src/com/codex/mediadownloader/InstagramReelView.java) merges independent IDs from text and description. [OverlayAccessibilityService](../src/com/codex/mediadownloader/OverlayAccessibilityService.java) checks the selection before Share and when returning. [GenericShareDetector](../src/com/codex/mediadownloader/GenericShareDetector.java) uses the same reader in calibration. A known mismatch cannot be submitted. Contradictory IDs stop before Share. Ordinary captions without explicit identifiers still depend on the source’s visible clues.
- **Opening menu.** Two earlier registration requests stopped before Copy, then succeeded on a fresh request. A separate test showed a single labelled button failing at 408 ms while a neighboring action still overlapped it. The original gallery frames were unavailable. The same two-observation budget now covers a single clickable Copy button with a nonempty, unchanged resource ID in the same window. Each observation reacquires the action. The app never repeats a dispatched Copy. Two labels must still describe the same tile. TikTok Stories still use a single fresh link without a second tab or motion comparison.
- **Fixture visibility.** An early Android 15 RedNote test placed Share behind the status bar. The original location remains available as a negative test. The fixture now also lays out its controls in the usable window. The test at y=79 stopped without tapping. The test at y=215 succeeded. The downloader’s system-window guard was unchanged.

- **ID-less Copy button.** A single actionable label can be checked again under the same non-scrolling group with a stable resource ID. Both the label and the group ID must still match. Only an unobstructed, fully validated action may be clicked. The English and Arabic opening tests each used one recheck and one Copy. Six covered, partially covered or competing cases used zero Copy actions.
- **Delayed post return.** On `1cfa7abe`, a link could take 1,476 ms to arrive and exhaust the 1,100 ms source check before dismissal. The check now starts on receipt of the fresh payload, within the original Copy deadline. Testing also found a cached focused sheet with no active root. After closing a verified RedNote sheet, the app allows the Android transition interval, then verifies the live root against the top application window and inspects post identity. All six API 35 focused checks observed the source return before the decision. Four matching items were acquired. Two changed items stopped without submission. The [test history](verification/cr-013/menu/README.md) includes the initial failures and diagnostic builds.

### Instagram return after closing Share

In the Android 15 fixture, the viewer temporarily disappears behind Share. On `153c97c5` a correct A link failed 165 ms after dismissal. A returned at 555 ms. On `a7286593` the app waits for a missing clue within the existing 1,100 ms return window, capped by the Copy deadline. It dismisses only an owned sheet, at most once. An explicit mismatch or conflicting IDs end the attempt. This check never reopens Share or copies again.

| Independent event | Return after close | Decision after close | Outcome on Android 15 |
| --- | ---: | ---: | --- |
| A visible before and after, copied A | 566 ms | 676 ms | One new job |
| A changed to B, copied A | 554 ms | 771 ms | Refused |
| A still visible, copied B | 567 ms | 793 ms | Refused |
| A never returned, copied A | Absent | 1,486 ms | Refused |

Each row used one Share and one Copy. The three refusals saved no targeting rule. Times come from the fixture’s Close event and the downloader’s first acquisition or refusal. The 1,100 ms limit controls further observations. A scheduled check can finish later. These are single observations. The disconnected source fixture proves acquisition and selection, with separate gallery tests for final file identity.

Android 10 repeated the same four independent cases on the identical APK. The original item returned at 552 ms and was acquired at 684 ms. The changed item returned at 552 ms and stopped at 761 ms. A wrong URL with the original item available at 553 ms stopped at 663 ms. The absent viewer stopped at 1,499 ms. All had one Copy and only the exact match reached the queue.

### Built-in sources on the revised APK

Android 10 and Android 15 each reached the expected outcome in 127 controlled source checks. The [individual attempts](verification/cr-013/menu/controls.csv) separate recognition, fallback, validation and action. The test driver opened the fixtures, scrolled or rotated when required, and pressed the downloader overlay. The app selected each source control. Test sources were disconnected from the network.

| Coverage | Checks per device | What the fixture verified |
| --- | ---: | --- |
| TikTok Story menus | 40 | 18 usable controls copied once each. 22 covered, clipped or competing cases copied nothing. English and mirrored Arabic each covered labels, duplicate captions, single actions with an ID, and actions identified by the menu and label. |
| Instagram Reel and return | 17 | 13 identity cases and four viewer-return cases, including absent creators, contradictory IDs and valid links for different items. |
| Instagram scrolling Home column | 3 | Real swipe and return. The correct column copied left1, left2 and left1. All three looked up the current element without a coordinate probe. |
| Combined TikTok and Instagram | 26 | Includes the rotated player, movement in feeds, the retained Reel sheet and the distinct Story workflows. |
| RedNote | 41 | 23 acquisitions, eight changed posts, seven missing controls and three ambiguous targets. Each of the six retained-sheet transitions observed the source before deciding. The four delayed links took 1,430–1,441 ms on Android 10 and 1,426–1,521 ms on Android 15. |

On each emulator, the 127 checks included 30 new jobs and 34 active duplicates. The 63 deliberate stops yielded no acquisition or verified rule. For the landscape player change, Android 10 copied the first item before rejecting the switch and Android 15 rejected the switch before Copy. Neither submitted. RedNote used separate item ranges on each device. The verifier checks the expected ID within each range and compares all screens, chosen controls and terminal results. These offline outcomes provide no evidence of a live transfer.

### Same-build acceptance

On `a7286593`, the Android 15 emulator started without an Alder Photos integration or overlay, and with all reserved files absent. The [regular APK](../MediaDownloader.apk) had the same hash, signing certificate, first installation time and last update time at the end. The harness restored the emulator’s service after a deliberate force-stop. The newly launched process loaded the saved profile. No build or reinstall occurred during this test.

| Phase | Selected item | Job | Saved PNG | Bytes | SHA-256 prefix | Actual Share method |
| --- | ---: | ---: | --- | ---: | --- | --- |
| Register from Settings | 37300 | 3037 | 690 × 726 | 18,134 | `5c77ab64e313` | Dynamic |
| Process restart | 37301 | 3038 | 691 × 727 | 18,801 | `f14b44a4d070` | Dynamic |
| Disable and re-enable | 37302 | 3039 | 692 × 728 | 19,652 | `9dd43488d009` | Dynamic |
| New selector, reordered menu | 37303 | 3040 | 693 × 729 | 19,113 | `91b5622736aa` | Dynamic |
| Roll back to revision 1 | 37304 | 3041 | 694 × 730 | 19,595 | `b66d9e4ac685` | Static, one live probe |

The fixture selected item 37308 and sent a valid URI for 37309. This mismatch, two competing items and two actionable Share controls produced no jobs or verified rules. The test driver established the expected image from the selected item before obtaining any link. The filename, dimensions and two identifying pixel colors matched the expected item for all five successful jobs. Each transfer had exactly one read by the downloader, two reads from other UIDs and one new file. All five files checked out again after removing the integration. The built-in source still worked. A malformed profile and unsupported schema, resolver and workflow were rejected. The 1,160-byte [Windows copy](../tests/fixtures/PrismGallery/alder-v1.json) matched the earlier Windows input. These first runs used the profile data with different formatting. The [direct Android round trip](#direct-android-profile-round-trip) below checks the original exported bytes.

### Local calibration after import

Android 15 imported the 1,160-byte Windows copy after removal. Items 37500 and 37501 used live discovery with zero coordinate probes. Item 37502 and the first press after restarting the process (37503) used one validated static probe without control discovery. The emulator then changed boot ID in 26.42 seconds. Item 37504 saved correctly with the same installation. Jobs 3042–3046 each completed once. All ten lifecycle and import files were decoded again after that restart.

The first post-boot Share used **dynamic** targeting on the same layout variant. [ControlTargeting](../src/com/codex/mediadownloader/ControlTargeting.java) compares costs after two successes per method. The [offline verifier](../tests/android/verify_evidence.py) recomputes the weighted local costs from the two live and two static observations, 8.148 and 34.999 ms respectively. That history favors live selection. The actual cold Share lookup cost 231.867 ms, including 79.820 ms for calibration and 69.580 ms for selection. A menu change cancelled the first Copy attempt before action. The second attempt issued one click. This single post-boot press missed the local resolution target. It is separate from the repeated process-cold samples.

The Android 10 emulator received the same 1,160-byte input with no transferred coordinates or prior Alder integration. Its x86 display was 720 × 1280 at 320 dpi with three-button navigation. The Android 15 x86_64 source had 1080 × 2400 at 420 dpi and gesture navigation. Both ran the APK listed at the top. The downloader process changed between 37102 and 37103. The emulator then changed boot ID in 17.92 seconds. The first request after reboot found 37104 correctly. The stored press counts and test-provider opens show one downloader read per image.

| Android 10 import phase | Item | Job | Share method | Pixels | SHA-256 prefix |
| --- | ---: | ---: | --- | --- | --- |
| Import and local verification | 37100 | 3201 | Dynamic, zero probes | 788 × 744 | `15fdeb182dd8` |
| Second independent item | 37101 | 3202 | Dynamic, zero probes | 640 × 745 | `e77c04003acc` |
| First use of local position | 37102 | 3203 | Static, one live probe | 641 × 746 | `4f7f0dde1d70` |
| Restart the app | 37103 | 3204 | Static, one live probe | 642 × 747 | `d862ff24f1ff` |
| Restart the emulator | 37104 | 3205 | Static, one live probe | 643 × 748 | `9d5bcf567bef` |

On the initial Android 10 boot, System UI stopped responding to the boot broadcast before the import screen. Android reported two timeouts in System UI. Its wallpaper thread occupied one virtual CPU. After the Wait option failed to clear the alert, the harness used the emulator's Close app option for System UI. Android restarted it. The downloader installation was unchanged. Setup then ran successfully and the later full reboot did not require this intervention. The earlier read-only launch also rejected a size override before starting. The configured data size worked without the override.

### Direct Android profile round trip

The original Windows test parsed the exported JSON and wrote it again. This changed line endings and escaped slashes. The earlier 1,160-byte input and the [1,119-byte Android export](../tests/fixtures/PrismGallery/alder-android-v1.json) parse to identical definitions. The new [export](../tests/android/acceptance.py) and [import](../tests/android/portable.py) checks compare the original file bytes at each endpoint. A clean Git archive had also changed line endings in four historical inputs. [Local Git attributes](../tests/fixtures/PrismGallery/.gitattributes) now preserve the recorded profile bytes.

A clean build matching the signed APK above ran on two fresh read-only emulator sessions. The source used Android 15 at 1080 × 2400, 420 dpi and gesture navigation. The recipient used Android 10 at 720 × 1280, 320 dpi and three-button navigation. The original file, host copy and imported document all had SHA-256 `2e1a96272e7a970e2dd46577aeddacd0faeffeb948d7db9754aca0aa1dfb9d18`. No learned position was transferred.

| Test | Android 15 item | Job | Android 10 item | Job | Android 10 Share |
| --- | ---: | ---: | ---: | ---: | --- |
| Register on source, import on recipient | 40500 | 3004 | 40600 | 3201 | Dynamic, zero probes |
| Restart source app, select new recipient item | 40501 | 3005 | 40601 | 3202 | Dynamic, zero probes |
| Re-enable source, test local calibration | 40502 | 3006 | 40602 | 3203 | Static, one live probe |
| Update source profile, restart recipient app | 40503 | 3007 | 40603 | 3204 | Static, one live probe |
| Roll back source profile, reboot recipient | 40504 | 3008 | 40604 | 3205 | Static, one live probe |

These columns show independent tests. Only the exported revision 1 document was transferred between devices. The source rejected a fresh 40509 link for 40508, two ambiguous selections and four invalid profiles. The built-in control worked before and after registration. The recipient required local verification and reused its own position after two different items. Its full restart took 20.41 seconds and changed the boot ID. The first download after reboot was a 716 × 760 PNG of 19,465 bytes, SHA-256 prefix `e28b23d3c9e9`. All ten new files had one downloader read each and passed a second read and decode. Both installations kept their identity throughout each run. Local job numbers can repeat across independent sessions. The [file records](verification/cr-013/menu/images.json) use distinct item numbers and file hashes.

### Story timing on the revised APK

Each series has 30 presses on the same synthetic Story tab. Values are median / nearest-rank p95 in milliseconds. Each press has independent source Share and Copy events. Warm series share a process. Cold presses start different downloader processes. The prime press is archived separately. A snapshot means the driver checked the fixture’s exposed text and stable overlay immediately before the press with UIAutomator. This can temporarily disconnect the overlay. The driver’s preparation is outside the measured press. The fixture itself verifies tab identity, action count and order in all series.

The app used dynamic targeting for moving menus. Total local Share and Copy costs include discarded attempts, discovery, obstruction checks and validation. Validation is shown separately to explain cost and is already included. Android action delivery and window waits contribute to wall time. Acquisition ends at the fresh validated payload. Capture ends at the terminal outcome. No row represents an internet transfer.

| API and setup | n | Feedback | Share | Copy | Validation | Action delivery | Acquisition | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 35 · Warm · opening · snapshot | 30 | 21.44 / 39.08 | 31.62 / 115.15 | 77.23 / 114.82 | 17.97 / 52.23 | 104.44 / 215.50 | 1228.0 / 1558.0 | 1254.5 / 1586.0 |
| API 35 · Cold · opening · snapshot | 30 | 17.71 / 39.45 | 20.18 / 100.31 | 42.39 / 139.81 | 11.65 / 40.08 | 35.67 / 188.04 | 1036.5 / 1370.0 | 1115.0 / 1542.0 |
| API 35 · Warm · opening | 30 | 14.86 / 37.78 | 16.20 / 30.15 | 39.60 / 79.79 | 9.11 / 20.27 | 44.04 / 77.64 | 1056.5 / 1200.0 | 1077.5 / 1215.0 |
| API 35 · Warm · ready | 30 | 11.12 / 35.05 | 13.53 / 51.68 | 17.55 / 87.58 | 8.75 / 22.10 | 33.94 / 63.34 | 838.0 / 1119.0 | 853.0 / 1122.0 |
| API 35 · Warm · ready · snapshot | 30 | 15.10 / 29.30 | 15.19 / 51.39 | 20.35 / 56.27 | 11.21 / 21.81 | 33.34 / 63.62 | 830.5 / 1096.0 | 855.5 / 1101.0 |
| API 29 · Warm · opening · snapshot | 30 | 13.38 / 21.95 | 9.78 / 32.35 | 21.82 / 72.20 | 6.66 / 21.56 | 24.99 / 75.04 | 877.0 / 1055.0 | 901.0 / 1085.0 |
| API 29 · Cold · opening · snapshot | 30 | 14.98 / 27.03 | 22.96 / 74.18 | 21.41 / 61.99 | 9.97 / 20.96 | 22.43 / 101.50 | 897.5 / 955.0 | 980.5 / 1030.0 |
| API 29 · Warm · opening | 30 | 11.75 / 24.60 | 8.00 / 27.66 | 15.05 / 32.61 | 6.13 / 19.27 | 28.84 / 47.35 | 804.5 / 910.0 | 837.5 / 945.0 |
| API 29 · Warm · ready | 30 | 15.14 / 29.92 | 13.64 / 37.66 | 5.97 / 19.25 | 4.46 / 16.39 | 23.88 / 48.79 | 587.0 / 689.0 | 611.5 / 714.0 |
| API 29 · Warm · ready · snapshot | 30 | 10.62 / 16.44 | 6.94 / 28.05 | 3.81 / 9.19 | 3.10 / 11.76 | 16.47 / 40.22 | 576.0 / 625.0 | 596.5 / 658.0 |

The 100 ms goal applies separately to feedback, local Share and local Copy. The next table counts individual presses over 100 ms. The final two columns time the individual Copy attempts. Every rejected attempt issued zero clicks. Percentiles of separate stages are not additive.

| API and setup | Over 100 ms · feedback / Share / Copy | Rejected attempts | Rejected lookup | Successful lookup |
| --- | ---: | ---: | ---: | ---: |
| API 35 · Warm · opening · snapshot | 0 / 3 / 5 | 30 | 23.08 / 63.50 | 46.86 / 85.42 |
| API 35 · Cold · opening · snapshot | 0 / 2 / 3 | 29 | 7.23 / 48.27 | 31.96 / 111.54 |
| API 35 · Warm · opening | 0 / 0 / 1 | 31 | 5.61 / 35.69 | 28.19 / 63.50 |
| API 35 · Warm · ready | 0 / 0 / 0 | 7 | 32.00 / 64.37 | 17.02 / 44.03 |
| API 35 · Warm · ready · snapshot | 0 / 0 / 0 | 6 | 23.62 / 32.66 | 14.82 / 50.52 |
| API 29 · Warm · opening · snapshot | 0 / 0 / 0 | 30 | 2.18 / 4.60 | 20.21 / 70.98 |
| API 29 · Cold · opening · snapshot | 0 / 0 / 0 | 30 | 3.37 / 6.49 | 17.56 / 59.04 |
| API 29 · Warm · opening | 0 / 0 / 0 | 30 | 4.97 / 12.16 | 11.60 / 20.06 |
| API 29 · Warm · ready | 0 / 0 / 0 | 0 | — | 5.97 / 19.25 |
| API 29 · Warm · ready · snapshot | 0 / 0 / 0 | 0 | — | 3.81 / 9.19 |

### Android 15 timing interpretation

All 150 presses acquired the intended fixture link exactly once. The prime and cold press acknowledgments referred to job 3000 on this installation. Each process restart interrupted that offline job. The other 120 presses returned an active duplicate. These timing outcomes do not count as file transfers. No timing request timed out.

**The moving menu with inspection missed the local target.** In 30 warm presses, discarded attempts added a median 23.08 ms of local work. Inspection is one influence on the result. With the same APK and moving menu without a per-press hierarchy dump, p95 Share/Copy were 30.15/79.79 ms. With the already positioned menu they were 51.68/87.58 ms without the inspection and 51.39/56.27 ms with it. The snapshots precede the measured press, but the accessibility connection and device load can vary. These sequential series do not establish a single cause. Android’s graphics counters at the end reported 213 slow frames out of 685 for the final fixture process and 602 out of 1,474 for the downloader process. Those counters cover different process lifetimes. The report retains all observations and the checks against covered targets.

### Android 10 timing interpretation

All 150 measured presses acquired the intended link with one Copy each. None timed out or exceeded 100 ms for feedback, local Share or local Copy. The opening menu required a second lookup on each of 90 presses, with zero clicks on the covered target. Both sets of 30 presses on the positioned menu needed just one lookup. The separate prime and each of the 30 cold runs used job 3000 on this emulator. The other 120 presses returned an active duplicate. These offline acknowledgments contribute no fresh files.

The final fixture process reported 50 slow frames out of 183. The downloader reported 749 out of 1,770. These lifetime counts include Android drawing work outside the timed operations. They cannot be attributed to individual presses.

### Scaling on the revised APK

The isolated RegistryBench test populated 0, 10 and 100 unrelated profiles alongside the active integration. Each condition measured 31 registry initializations after one warm-up. The registry test recorded startup, first recognition and detailed lookup in microseconds and repeated recognition in nanoseconds. The Android Activity launch is one cold observation per condition in milliseconds. CPU is downloader process time in milliseconds alongside elapsed seconds. PSS is in KiB before and after 33 fresh transfers. Active wall time includes the test driver and file verification.

| API | Extra | Launch | Registry µs | First µs | Details µs | Warm ns | Idle ms / s | Active ms / s | PSS KiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 35 | 0 | 540 | 88/444 | 195/1607 | 8/22 | 689/1208 | 20.0 / 8.12 | 5380.0 / 111.14 | 37885 → 36626 |
| 35 | 10 | 792 | 82/358 | 149/516 | 7/39 | 694/1073 | 0.0 / 8.28 | 5780.0 / 106.58 | 41106 → 37422 |
| 35 | 100 | 589 | 325/505 | 148/244 | 5/13 | 598/876 | 0.0 / 8.25 | 5720.0 / 101.06 | 42152 → 36175 |
| 29 | 0 | 589 | 75/214 | 322/2607 | 115/730 | 1736/20896 | 0.0 / 8.08 | 5230.0 / 79.52 | 31221 → 37782 |
| 29 | 10 | 618 | 116/250 | 247/549 | 177/753 | 1758/3920 | 0.0 / 8.12 | 5370.0 / 81.7 | 28911 → 35826 |
| 29 | 100 | 619 | 274/678 | 129/470 | 93/135 | 407/2509 | 10.0 / 8.11 | 5610.0 / 83.62 | 26138 → 34529 |

Each set starts with one cold Share lookup. The next 32 warm presses give median / p95 in ms. Share counts include the cold press. The table retains validation and any additional control attempts.

| API · extra | Share methods | Cold Share | Feedback | Profile | Share | Copy | Acquisition | Transfer |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 35 · 0 | 1 dynamic, 32 static | 24.375 | 15.34 / 53.28 | 0.04 / 0.14 | 26.31 / 110.50 | 19.01 / 157.56 | 875.50 / 1609.00 | 130.00 / 1006.00 |
| 35 · 10 | 33 dynamic | 29.827 | 19.47 / 39.67 | 0.05 / 0.24 | 33.83 / 115.69 | 19.12 / 138.99 | 877.00 / 1256.00 | 217.00 / 645.00 |
| 35 · 100 | 33 dynamic | 33.896 | 14.46 / 26.88 | 0.03 / 0.09 | 15.68 / 94.80 | 16.31 / 90.24 | 840.50 / 1082.00 | 217.00 / 518.00 |
| 29 · 0 | 33 static | 16.064 | 9.51 / 35.15 | 0.27 / 1.10 | 7.99 / 26.14 | 4.15 / 9.64 | 590.00 / 686.00 | 93.00 / 213.00 |
| 29 · 10 | 33 static | 19.817 | 11.31 / 33.59 | 0.33 / 0.65 | 8.84 / 26.14 | 3.32 / 9.29 | 597.50 / 643.00 | 92.00 / 172.00 |
| 29 · 100 | 33 static | 22.476 | 11.52 / 35.03 | 0.32 / 1.34 | 8.19 / 23.05 | 3.09 / 10.93 | 601.50 / 714.00 | 88.50 / 234.00 |

On Android 15, all 99 images matched their selected items. No set read an unrelated profile, performed an idle targeting action or loaded another detailed profile at press time. The method changed inside the initial group before adding ten profiles. The p95 target was missed for Share and Copy in the 0 and 10 extra-profile conditions. It was met for both in the 100-profile condition. These are sequential observations on one host. They do not show a monotonic increase in control latency with registry size.

The Android 15 control group used 33 more images after the extra profiles were removed and let each viewer sit for 750 ms before the press. One cold and 32 warm Share lookups used live selection. Warm median / p95 feedback was 13.27 / 28.90 ms, Share 23.25 / 85.57 ms, Copy 23.63 / 179.78 ms and total capture 995 / 1,497 ms. Three Copy observations exceeded 100 ms. Readiness of the viewer alone does not bound the cost of the next menu. Independent policy replay from the clean import through this test reproduced all 137 fixed-viewer selections, 34 static and 103 dynamic. The second read of all 142 Android 15 PNGs on the revised APK matched dimensions, identifying colors, bytes and SHA-256. The virtual device closed with its base disk size, timestamps and SHA-256 unchanged.

On Android 10, every one of the 99 selected images arrived through one downloader read. Each Share used one validated static probe. No press needed full discovery of the control or media. No unrelated profile was read and no targeting operation occurred in any of the three idle intervals. All 99 presses stayed within 100 ms on feedback, Share and Copy. The largest measured group, 100 extra profiles, took a median 274 µs to build the registry index. Both devices removed the extra entries after testing.

The corresponding 750 ms control group on Android 10 saved another 33 images. All 33 used a validated position. Warm median / p95 for 32 presses was 11.80 / 35.40 ms for feedback, 8.71 / 24.43 ms for Share, 3.64 / 12.86 ms for Copy and 649 / 730 ms for total capture. Replaying the cost and promotion rules reproduced all 137 decisions from import onward. Two requests used live discovery and 135 used one verified position. The difference from Android 15 arose with the same app and portable profile. Method history is local to each installation.

### Scrolling and changing layouts on Android 10

These runs used a second registered test gallery, Birch Gallery. Each press received a new source item with an independently predicted filename, dimensions and colors. All 135 items saved once, with no timeout. Only the **Scrolling feed** calibration was reset. The driver set the source layout and pressed the overlay. It supplied no Share coordinates.

- **Moving rows.** The first two items had different positions, IDs and request IDs. Both used live discovery with zero probes. The next 30 localized Share using the current parent and one verified offset each. Control discovery was skipped on all 30. Selecting the right media is separate. In 15 shifted cases the app walked 19 visible nodes to rule out another plausible owner. On the other 15 it used the ID lookup without that walk.
- **Missing anchor.** Removing the anchor ID on 32 further items caused one unclicked position check and live discovery on every press. The source received only the intended action. For the 30 anchored vs 32 recovered presses, local Share median / p95 was 9.08 / 19.64 vs 9.59 / 23.60 ms. Validation alone was 2.65 / 13.42 vs 2.95 / 17.82 ms. Both series retained independent item verification.
- **Mixed layouts.** All 36 presses selected the correct owner despite a toolbar Share and nearby posts. Four used live selection, 14 a verified fixed toolbar and 18 an anchor. Seven of those 18 found the correct second saved layout. This is counted as recovery. A toolbar click in a feed layout would have generated a separate fixture failure.
- **Layout changes.** All 35 presses chose the intended destination through reordered menus, a replacement ID, new bounds, Arabic labels and return to the original layout. Two independent requests verified the replacement before it first used a static check. Ten Shares used live selection and 25 used static checks. Copy used the current element on all 135 presses.

These 135 captures used one downloader process. First marks a calibration cache miss for that workflow and control. The two first observations each show the same single value in both columns of their pair. Recovery counts include matches on a second probe and reacquisition after a layout change. Each cell shows median / p95 milliseconds.

| Screen | n | Actual Share | Recovery | Feedback | Share | Copy | Acquisition | Transfer |
| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Alternating rows · first | 1 | 1 dynamic | 0 | 15.77 / 15.77 | 23.22 / 23.22 | 12.99 / 12.99 | 630.0 / 630.0 | 129.0 / 129.0 |
| Alternating rows · warm | 31 | 30 anchored, 1 dynamic | 0 | 12.55 / 36.85 | 9.13 / 30.84 | 4.07 / 7.51 | 591.0 / 658.0 | 96.0 / 272.0 |
| Missing anchor ID · warm | 32 | 32 dynamic | 32 | 10.72 / 35.88 | 9.59 / 23.60 | 3.51 / 8.32 | 588.5 / 625.0 | 123.0 / 184.0 |
| Mixed · first | 1 | 1 dynamic | 1 | 16.43 / 16.43 | 24.03 / 24.03 | 5.32 / 5.32 | 588.0 / 588.0 | 90.0 / 90.0 |
| Mixed · warm | 35 | 18 anchored, 3 dynamic, 14 static | 10 | 10.87 / 37.87 | 10.69 / 150.44 | 3.85 / 8.99 | 599.0 / 910.0 | 136.0 / 257.0 |
| Changed control and return · warm | 35 | 10 dynamic, 25 static | 21 | 10.31 / 18.45 | 7.87 / 20.84 | 3.37 / 8.40 | 582.0 / 705.0 | 164.0 / 281.0 |

Four Share calls exceeded 100 ms, all for the fixed toolbar with media at its top. Their local times were 126.05, 150.44, 175.11 and 100.18 ms. Validation accounted for 64.42, 85.77, 96.34 and 54.70 ms respectively. There were no other target misses in these 135 presses.

### Fixed toolbar during drawing

The test gallery contains a fixed Share above an Android scroll view. To isolate the four delays, the driver alternated between a top and shifted image. It gave the image an extra 750 or 2,000 ms on screen **before** pressing the overlay. Media Downloader adds no such wait. The [test driver](../tests/android/gallery_frames.py) collected Android frame counters after completing and checking each file.

Each row contains 32 independent images. The five timing columns show median / nearest-rank p95 milliseconds. Share includes validation. Dispatch is timed separately. **Near** counts presses with a fixture frame's intended vsync within 16.667 ms of the estimated start of lookup. **Both** is the number that were also over 100 ms for Share. Times across two processes are approximate. See [relative frame times](verification/cr-013/menu/frames.json).

| Offset and extra visible time | Actual Share | Feedback | Share | Validation | Dispatch | Copy | Share over 100 ms | Near | Both |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 750 ms · Shifted | 1 dynamic, 31 static | 11.91 / 19.98 | 8.70 / 18.27 | 2.36 / 10.83 | 12.68 / 38.90 | 3.97 / 6.19 | 0 | 0 | 0 |
| 750 ms · Top | 32 static | 14.81 / 29.36 | 116.86 / 207.15 | 52.41 / 121.10 | 30.63 / 92.30 | 4.74 / 8.82 | 20 | 26 | 20 |
| 2,000 ms · Shifted | 32 static | 12.58 / 21.43 | 7.33 / 14.31 | 1.78 / 4.08 | 11.17 / 39.77 | 4.12 / 7.02 | 0 | 0 | 0 |
| 2,000 ms · Top | 32 static | 10.80 / 16.69 | 7.96 / 21.89 | 2.45 / 10.22 | 15.19 / 31.99 | 4.11 / 10.44 | 0 | 0 | 0 |

All 128 images matched their selected posts. At 750 ms, all 20 Share lookups above 100 ms coincided with the source drawing at the start of lookup. At the longer delay no lookup exceeded 100 ms. No lookup in the shifted condition exceeded 100 ms at either delay. These series ran on the same APK, process and gallery. This observation alone does not identify the cause.

### Scrollbar comparison

A test-only [gallery change](../tests/fixtures/PrismGallery/src/MainActivity.java) isolated Android scrollbar fading without moving the toolbar or changing the source layout. The new fixture hash starts with `52c77cee`. Both settings ran on this one fixture build. The downloader and system settings were unchanged. Every block of four new images tried the default, disabled, disabled and default settings, in that order. The second set of 64 presses reduced the **driver's** extra delay by 250 ms. The definitions for the table above apply here.

| Extra visible time · gallery option | Actual Share | Feedback | Share | Validation | Dispatch | Copy | Share over 100 ms | Near | Both |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 750 ms at top · Default | 32 static | 16.64 / 30.07 | 12.58 / 127.26 | 3.01 / 45.02 | 14.95 / 64.22 | 5.50 / 12.40 | 3 | 8 | 3 |
| 750 ms at top · Fade off | 32 static | 11.77 / 30.11 | 8.82 / 19.63 | 3.00 / 6.78 | 13.80 / 38.47 | 4.72 / 11.15 | 0 | 0 | 0 |
| 500 ms at top · Default | 32 static | 15.08 / 44.17 | 10.99 / 219.59 | 3.03 / 120.65 | 16.61 / 95.19 | 4.75 / 41.18 | 8 | 10 | 8 |
| 500 ms at top · Fade off | 32 static | 12.63 / 38.16 | 7.17 / 18.44 | 1.88 / 6.27 | 12.51 / 43.91 | 4.42 / 13.35 | 0 | 0 | 0 |

All 128 static activations saved the intended image. **11 of 64** default-fade Share calls exceeded 100 ms. All 11 coincided with gallery drawing. **0 of 64** exceeded the goal with fading disabled. These results implicate the source's animation on this software-rendered emulator. They do not establish the cause of all slow calls or predict the cost on a physical phone.

The 500 ms group also recorded the time between the fixture logging its selection and the start of local Share lookup. This includes the driver's work before pressing the overlay. The median was 1,857 ms with default fading and 1,945 ms without. All eight slow calls in that group started 1,597–1,770 ms after selection. No delay, animation change or reduction in live validation was added to the downloader. The original timing misses count against the goal.

### Process restarts and the methods actually used

Each of 90 further presses began with a different downloader process on Android 10. The test harness restored the same emulator Accessibility service after a deliberate force-stop and checked the new PID. The saved user profiles remained in place. The source and downloader apps were unchanged. The test did not specify the method to execute. All 90 presses used a fresh file. Times are median / nearest-rank p95 in milliseconds, including failed position checks before live discovery.

| Cold source layout | n | Actual Share | Recovery | Feedback | Share | Copy | Acquisition | Transfer |
| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Alternating positions | 30 | 27 anchored, 3 dynamic | 3 | 12.83 / 23.04 | 18.09 / 54.15 | 5.16 / 10.79 | 587.0 / 693.0 | 304.0 / 708.0 |
| Missing anchor | 30 | 30 dynamic | 30 | 16.93 / 26.78 | 17.78 / 31.64 | 5.98 / 13.66 | 581.5 / 692.0 | 370.0 / 663.0 |
| Single item | 30 | 30 static | 1 | 14.34 / 21.85 | 15.98 / 44.79 | 6.41 / 12.86 | 592.5 / 708.0 | 298.5 / 889.0 |

The next table groups these 90 restarts and the 133 warm presses from the scrolling and layout runs by the method that actually activated Share. The two initial calibration cache misses above are separate. Discovery counts are control / media. Validation is the final Share validation. Dispatch includes both actions. Capture ends before file transfer. The last column counts presses over 100 ms for feedback / Share / Copy. Small groups are descriptive.

| Method used | n | Discovery | Share | Validation | Dispatch | Queue | Capture | Over 100 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Warm · static | 39 | 0 / 0 | 9.52 / 150.44 | 2.36 / 85.77 | 21.22 / 88.11 | 67.00 / 131.00 | 666.00 / 958.00 | 0 / 4 / 0 |
| Warm · anchored | 48 | 0 / 22 | 9.08 / 21.88 | 2.56 / 11.27 | 19.58 / 41.95 | 60.50 / 91.00 | 654.50 / 737.00 | 0 / 0 / 0 |
| Warm · dynamic | 46 | 46 / 18 | 9.39 / 23.60 | 2.52 / 9.83 | 22.32 / 45.15 | 64.50 / 106.00 | 661.50 / 717.00 | 0 / 0 / 0 |
| Cold · static | 30 | 0 / 0 | 15.98 / 44.79 | 3.02 / 11.12 | 15.16 / 32.95 | 143.00 / 376.00 | 747.00 / 1026.00 | 0 / 0 / 0 |
| Cold · anchored | 27 | 0 / 14 | 18.38 / 54.15 | 3.92 / 17.24 | 15.39 / 38.63 | 159.00 / 412.00 | 749.00 / 1005.00 | 0 / 0 / 0 |
| Cold · dynamic | 33 | 33 / 16 | 17.80 / 31.64 | 3.80 / 10.36 | 15.59 / 35.24 | 177.00 / 330.00 | 765.00 / 964.00 | 0 / 0 / 0 |

All 90 process-cold requests met the local Share, Copy and feedback goals. The moving layout provided 30 valid requests, including three dynamic recoveries. This left 27 actual cold anchored dispatches. The earlier APK's separate 32 cold anchored results are preserved below. There were no duplicate transfers or timeouts in these sets.

### Unsupported link on the current APK

As a separate negative control, the gallery displayed synthetic web item 39801. The gallery recorded exactly one Share and one Copy of that item. The app observed a fresh payload after 142 ms but had no suitable resolver for the test domain. It returned `resolver_required` after 704 ms, with no job, transfer, new file or learned rule. This explicitly tests the boundary between a valid link and accessible media.

### Earlier Alder registration on `153c97c5`

The Android 15 test registered **Alder Photos** through Settings on `153c97c5`. Before setup, the source had no profile, visible overlay or reserved files. During setup the gallery displayed 37008 and returned a fresh accessible URI for 37009. The request stopped as `media_changed`. Two competing items and two Share buttons also stopped. None produced an acquisition or learned rule. The downloader discovered the controls. The test driver chose the source and pressed the downloader, without supplying a Share or Copy coordinate.

| Phase | Selected item | Job | Saved PNG | Bytes | SHA-256 prefix | Share selection |
| --- | ---: | ---: | --- | ---: | --- | --- |
| Initial registration | 37000 | 3071 | 688 × 753 | 18,981 | `7455ffce1419` | Live |
| Process restart | 37001 | 3072 | 689 × 754 | 18,992 | `5e0d8098af71` | Live |
| Disable and re-enable | 37002 | 3073 | 690 × 755 | 20,167 | `2e5e01482d29` | Live |
| Updated selector and reordered menu | 37003 | 3074 | 691 × 756 | 18,135 | `944afde32e0e` | Live |
| Restore revision 1 | 37004 | 3075 | 692 × 757 | 19,586 | `6cbe9ab5bb07` | Static with one live probe |

All five saved on the first press. Each had one downloader read and one transfer. The test provider also reported two reads by other UIDs per image. These are recorded separately from downloads. The expected filename and two pixel colors came from the selected item. The five files passed verification again after removal of the integration. The built-in source acquired correctly before and after. A deliberate force-stop changed the process ID and the test harness restored the emulator’s earlier Accessibility setting. The installed APK hash, signer and both installation timestamps were unchanged.

[The Windows-serialized profile](../tests/fixtures/PrismGallery/alder-v1.json) has SHA-256 `5f2e5cb5f9fc18535176fb2cf550fc04bb8c55898345cc39186530852538fb0e`. It contains no coordinates, calibration statistics, personal URLs or device identifiers. Invalid JSON, an unknown schema, an unavailable resolver and an unsupported workflow each preserved the working revision.

### Process interruption and mixed media

An isolated test package built from the same source exercises the real persistence code. The test uses its own Android namespace and storage. The production APK stays installed unchanged. The API 29 and API 35 runs each passed 9 checks before an update and 10 after, including refusal to rely on a cached window when the returning root is absent. Immediate termination before the transaction and after commit but before acknowledgment recovered job 6700 on three replays with zero extra transfers, both with and without a package update. Interrupted profile writes recovered revision 1 active and revision 2 staged, one lazy read and successful removal. A PNG, a 128 × 96 H.264/AAC file and a source-silent 192 × 144 H.264 file passed. The retry case rejected a changed child. The sizes belong to controlled test media.

### Before the return correction · Cedar Gallery on `1cfa7abe`

The [Cedar Gallery profile](../tests/fixtures/PrismGallery/cedar-v1.json) was serialized by the Windows harness from the Android 15 run on `1cfa7abe`. Its SHA-256 is `1d8bcc263e9bb5953a81f9679d7d8f940cc121d5605915df11fb04ca2dea4d6d`. Before registration the launcher app had no integration, overlay or previous test files. The driver selected the source and pressed the downloader. The app found Share and Copy. The independent gallery supplied the image through a content grant and reported the requested item. A post selected as 35708 returned 35709 and was rejected. Two competing items and duplicate Share controls produced no acquisition or learned profile. Each of the five new files passed dimension, pixel, filename, byte count, hash and single-reader checks. Each of the five items saved on the first press on that build.

| Phase on API 35 | Selected item | Job | File bytes | Share method |
| --- | ---: | ---: | ---: | --- |
| A · first guided save | 35700 | 3026 | 19,631 | Live |
| B · changed process ID | 35701 | 3027 | 20,674 | Live |
| C · disable and re-enable | 35702 | 3028 | 20,751 | Live |
| D · revised selector and reordered menu | 35703 | 3029 | 19,830 | Live |
| E · restore original profile | 35704 | 3030 | 20,848 | Static, one validated probe |

All four invalid imports were rejected while the original verified revision remained available. The test driver restored the emulator’s prior Accessibility grant after the deliberate force-stop. Removing Cedar removed its overlay. All five files remained readable. The built-in test source worked before and after. The APK digest, signer, first install time and last update time stayed identical.

## Story Copy follow-up

This section records the first Story correction, `12fc9534`. It predates the [later menu and Reel changes](#current-apk).

**The first correction saved a live TikTok Story on the HMD.** Job 4404 made one Share and one Copy. The downloaded MP4 decoded to the end, with 11.45 seconds of HEVC video at 1080 × 1920 and AAC audio. Its 1,719,888 bytes matched the device file and logged transfer. The file contained one clean source link matching its media ID. The live run used the ordinary visible control. Controlled tests separately demonstrate the new wait for an obstructed tile.

[Follow-up evidence](verification/cr-013/followup/README.md) · [Request outcomes](verification/cr-013/followup/requests.csv) · [Control attempts](verification/cr-013/followup/controls.csv) · [Files on the HMD](verification/cr-013/followup/live-files.json) · [Reproduction](../tests/android/README.md)

| Identity | Value |
| --- | --- |
| Signed app | 2.1.0-dev (83), minimum API 29, target 35, 2,075,013 bytes |
| APK SHA-256 | `12fc9534038b23d18fe0241b6e6e757679b507d58513c97e2f161f08adf486ae` |
| DEX SHA-256 | `f88a87ccd6807396167085ac2f2bfbd21f9ab3c1e2160f60669893bfd8a944ad` |
| Certificate SHA-256 | `1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953` |
| Local source checkpoint | `7ea2b54d6e5ab36d3ccd2708681141b3645749fd` contains the production change. `368e792cf0c3459b39e9541a9874702bb0a27f0e` adds the first physical and Android 10 results. `726d50c96a516b2043bb1817abf3350d93cbdbf1` includes the physical reboot. |
| Distribution | Local only. No new release or remote branch. The published APK remains v2.0.0. |

### What failed and what changed

The phone selected Story Share and rejected Copy as ambiguous after 480 ms. The failed Copy attempt recorded zero action time. The settled menu exposed a clickable “Copy link” parent and a caption for the same button. No recording of the exact moving frame was available. An isolated Android 10 fixture reproduced the same rejection by moving an adjacent button over that structure as the sheet opened.

[`CaptureFlow.java`](../src/com/codex/mediadownloader/CaptureFlow.java) was the only changed production source between the initial report and the first correction. It recognizes both the directly named parent and the existing nested icon arrangement. This relationship allows up to two fresh observations before dispatch. The same window, one currently visible owner and a new live validation are required. A permanently covered or clipped action and separate competing actions stop with zero Copy clicks. The code never retries a dispatched click. No coordinates, new app-specific selector, screenshot, permission or resolver was added. The TikTok Story exception still accepts one fresh link and skips a second tab or motion comparison.

All 53 host groups passed from a clean source export of checkpoint `368e792c` without an APK or build tree. The signed rebuild matched the hash and signing certificate above. Java 8 target and dependency-annotation warnings remain. They did not prevent the build.

Of 177 production inputs compared with the initial source archive, only the capture file changed after normalizing line endings. The new source packages and labels were absent from the APK’s DEX, XML and resource table. The APK contained one DEX and no native binaries. None of the nine dependencies or their six nested archives contained a native library.

The [Story fixture](../tests/fixtures/TikTokPostChangeFixture/src/com/zhiliaoapp/musically/StoryActivity.java) and [built-in driver](../tests/android/builtins.py) distinguish a settled tile, expanding caption, opening row, permanent cover, clipping and a competing action. [Repeated presses](../tests/android/feed_timing.py) compare the intended tab to the fixture’s own click and settlement events. The [RedNote fixture](../tests/fixtures/RedNoteWindowFixture/src/MainActivity.java) and [return checks](../tests/android/notes.py) exercise delayed Copy and a briefly noninteractive source window. The [evidence checker](../tests/android/verify_evidence.py) joins controls, counts outcomes and verifies measurements from both APKs independently.

### Additional physical evidence

| APK and test | Result and limits |
| --- | --- |
| Initial · HMD process stop | Android marked Accessibility as malfunctioning after the deliberate stop. The user restored the service. A cold one-probe save of a new item, job 4395, showed the calibration survived. Automatic recovery after deliberate termination was not demonstrated. |
| Initial · TikTok photo album | Job 4396 saved 16 JPEGs in order, 3,271,218 bytes. All dimensions matched the listed values. A test-only comparison matched the visible slide to the corresponding image at each position. Slides 9 and 16 were identical in both sequences. A repeat during the transfer ended as an active duplicate with zero bytes. |
| Initial · landscape | Hidden controls gave zero dispatches. With controls visible the player stayed rotated, and job 4399 saved H.264 at 1024 × 576 with AAC, 44,141,763 bytes. Its entry link differed from the final playing item. A second run started with the known target, matched its identity and returned a saved duplicate with zero bytes. The initial frame was unavailable for independent pixel comparison. |
| Initial · Story | The original ambiguity stopped before Copy. Two separate later taps saved a 576 × 1024 H.264/AAC video and a 1080 × 1920 JPEG, jobs 4401–4402. The updated live test at the top verified a video. Its photo equivalent was not repeated after the change. |
| Updated · in-place install | Android 15 HMD Skyline, arm64, 1080 × 2400, 400 dpi. The signed update reconnected the service. At 23:17:43 local install time the previous setup remained usable. Job 4403 saved a new 696 × 734 image with one verified probe and no broad discovery. |
| Updated · [Birch Gallery](verification/cr-013/followup/phone-gallery.json) | Fresh registration in Settings, five new matched files 31000–31004, jobs 4405–4409. The second item followed an activity restart with the service still alive. Disable, re-enable, four invalid updates, a valid revision 2 and restoring revision 1 all passed. The first three negative checks, including a fresh B for visible A, produced zero admissions and no verified rule. |
| Updated · removal | After the HMD reconnected, removing Birch hid its overlay. All eight Birch images remained. Another registered test app, Meadow Frames, saved fresh item 30006 as job 4413. The update time and APK digest were unchanged. This physical follow-up used Meadow for comparison. The live built-in after-removal check belongs to the initial build. |
| Updated · full HMD restart | Verified different boot IDs and a bound service after the user unlocked Android. The original Meadow profile worked without setup. Job 4414 saved new item 30007, 698 × 736, 18,816 bytes with one provider read. First feedback was 31.696 ms, live Share 17.205 ms and live Copy 11.803 ms. The workflow reached acceptance in 797 ms and the transfer took 288 ms. This was a live lookup, so the test does not demonstrate post-boot coordinate reuse. |
| Updated · cleanup and history | Removed Meadow and verified no overlay on a new item. Removed both test gallery APKs, the observer and six matching synthetic documents. Downloads showed eight Birch and twelve Meadow entries, including five from the initial registration. Reread and decoded all 20 PNGs against their sizes, colors and SHA-256 values after removal. The installed app matched the original signed update and the service remained bound. No second physical manufacturer was available. |

### Repeating the acceptance test

[Build and file records](verification/cr-013/followup/verification.json) · [Emulator gallery files](verification/cr-013/followup/emulator-gallery.json) · [HMD gallery files](verification/cr-013/followup/phone-gallery.json)

- On Android 10, a previously unregistered source, Linden Frames, saved five fresh images 33100–33104 through the installed resolver, jobs 3023–3027. A process restart preceded B. C followed disable and re-enable. D used new resource and container IDs and a reordered menu. E followed rollback. Removing the integration disabled its behavior while preserving all five images. A controlled built-in source copied the right item before and after. The APK hash, certificate, version and update time matched. Four invalid imports preserved revision 1.
- The Android 15 run of Linden Frames used five different items, 34200–34204, jobs 3009–3013. The fresh wrong-item URL, two candidate items and two Share actions all stopped before admission and produced no verified rule. The same A–E sequence passed, including four rejected updates. Both built-in comparisons copied the correct fixture link. Removing the integration preserved all five images. Both the installed APK and update time stayed unchanged.
- The [Birch profile](../tests/fixtures/PrismGallery/birch-v1.json) exported on the HMD contains 1,126 bytes. Its SHA-256 is `b2fbdb6000d819cffab7bc8940070a205fd53916b2ad8732c4a23e669ab382fe`. It contains no coordinates, device identity, request receipts, statistics or private tokens.
- Android 10 received the profile with no prior registration. Items 33200 and 33201 used live selection, 33202 used a single locally verified probe, and 33203 reused it after process restart. After a full reboot 33204 also saved, job 3036. An extra assertion expecting another static hit failed. The variant matched. The smoothed live cost was 27.614 ms versus 38.740 ms for position verification. Live selection is consistent with the policy after two successful samples of each method. A preserved definition does not force permanent coordinate use.
- Android 15, 1080 × 2400 at 420 dpi, gestures and font 1.0, imported the same file on a separate test device. Items 33300–33304 became jobs 3004–3008. The first two selections were live, the third and process-restart selections used one verified probe, and the full reboot used live selection. All five files matched the intended image. None of the HMD’s coordinates were imported. The test runner selected the file from Downloads after Recent showed no items. On both emulators force-stop required restoration of the prior single test service. No service was toggled through ADB on the HMD.
- The Android 10 gallery saved an image after rotation, returning to portrait, switching to font scale 1.30, selecting 280 dpi, resizing to 800 × 1400 and restoring the display. Rotation while Share was awaiting a menu ended with `missing_menu_control` and no Copy or job. Both following orientations saved new images. A final independent read decoded all 147 gallery files, checking the expected two pixel colors, dimensions, filenames, byte counts and SHA-256.
- All nine Android 15 Story scenarios reached their expected result. The ordinary, background-tab, advancing, directly named, expanding and opening cases each copied tab one once. Permanent overlap, clipping and two competing tiles led to no Copy or submission. The opening case spent 449.897 ms locating and validating Copy. The first post-reboot Birch selection cost 431.080 ms for Share. These are individual software-rendered observations, separate from the timed samples below.
- In the complete Android 10 rerun, all 26 TikTok and Instagram fixture cases and all 41 RedNote cases met their expected outcomes. There were 5 admissions, 10 active matches and 11 protective stops in the first group. RedNote had 23 admissions and 18 protective stops. The two initial RedNote returns that ended with `unexpected_window` stayed in the record. Their first retries and both further repeat cases passed on fresh items. Delaying Copy by 1,400 ms or making the source temporarily noninteractive for 380 ms did not reproduce those two failures.
- On Android 15, an independent reread verified the five new Linden and five new Birch files. The new read-only instance started from a base image containing downloader version 1.80. The 199 names from the earlier Stage 7 run were absent in this session. Their original checks remain in the separate archive.
- The isolated Android 10 emulator started without its old test packages or Downloads after Android Emulator expanded its test disk from 1,200 MiB to 6,144 MiB. The original results and digests remain in the earlier archive. All follow-up emulator items use fresh ranges. No physical-device data was reset.

### Follow-up performance and reliability

Times below are median / nearest-rank p95 in milliseconds. Share and Copy include each recorded targeting attempt, including failed lookups, fallback and final validation. The menu can still be incomplete before an attempt starts. Those observations are counted under `menuWaits` and contribute to transition and total time. They have no separate lookup timer. First feedback is the first rendered frame. Total is the press through admission or the terminal result. Transfer follows admission. The [attempts](verification/cr-013/followup/controls.csv) separate dispatch time from lookup. None of these tests measures device-wide latency guarantees.

| Workload | n | Feedback | Share | Copy | Dispatch, all actions | Total |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| HMD · cold gallery, live | 30 | 9.90 / 12.65 | 15.15 / 18.15 | 15.89 / 18.92 | 41.42 / 47.04 | 717 / 860 |
| HMD · warm gallery, live | 30 | 11.25 / 27.98 | 16.35 / 21.40 | 15.83 / 20.30 | 39.42 / 46.02 | 715.5 / 843 |
| HMD · warm gallery, static | 30 | 10.27 / 12.36 | 15.43 / 24.49 | 14.04 / 22.20 | 34.97 / 45.55 | 702 / 845 |
| API 29 · opening Story, warm | 30 | 17.18 / 28.91 | 12.22 / 37.86 | 26.52 / 68.09 | 32.39 / 83.42 | 962 / 1,184 |
| API 29 · opening Story, cold | 30 | 14.28 / 33.44 | 20.07 / 50.21 | 22.81 / 47.38 | 32.76 / 70.86 | 980 / 1,150 |
| API 29 · TikTok and Instagram fixture rerun | 26 | 15.25 / 27.59 | 14.18 / 39.67 | 13.29 / 81.69 | 29.94 / 66.21 | 662.5 / 1,392 |
| API 35 · SwiftShader, opening Story, warm | 30 | 23.33 / 63.83 | 35.33 / 97.72 | 128.33 / **295.73** | 60.00 / 102.74 | 1,350.5 / 1,574 |
| API 35 · SwiftShader, opening Story, cold | 30 | 21.78 / 62.83 | 29.42 / **109.08** | 49.72 / **378.80** | 42.19 / 237.51 | 1,246.5 / 2,062 |
| API 35 · Iris Xe, opening Story, warm | 30 | 18.53 / 31.32 | 17.57 / 49.03 | 36.38 / **186.16** | 68.06 / 131.85 | 1,069.5 / 1,332 |
| API 35 · Iris Xe, opening Story, cold | 30 | 17.18 / 37.69 | 19.78 / 78.66 | 40.33 / 56.67 | 40.52 / 143.69 | 1,090.5 / 1,511 |
| API 35 · Iris Xe, direct Story tile, warm | 30 | 14.86 / 32.45 | 13.53 / 25.29 | 12.37 / 35.14 | 24.79 / 46.22 | 770.5 / 915 |
| API 35 · Iris Xe, direct Story tile, cold | 30 | 19.41 / 36.42 | 22.25 / 76.29 | 24.02 / **110.24** | 33.24 / 102.06 | 986.5 / 1,384 |
| API 29 · RedNote fixture rerun | 41 | 14.01 / 32.17 | 18.44 / 59.64 | 10.80 / 26.37 | 18.76 / 42.00 | 941 / 2,570 |
| API 29 · alternating scrolling rows | 32 | 15.38 / 26.12 | 22.55 / 54.43 | 17.45 / **142.94** | 40.85 / 110.85 | 783 / 1,204 |
| API 29 · alternating rows, 750 ms extra visibility before pressing | 32 | 9.61 / 20.19 | 9.31 / 30.19 | 5.64 / 14.12 | 15.74 / 38.39 | 646 / 705 |
| API 29 · alternating rows, normal timing repeated | 32 | 11.34 / 20.42 | 10.63 / 21.41 | 4.19 / 15.20 | 16.97 / 27.25 | 639 / 757 |

- The built-in fixture reruns include expected stops. Times cover the phases actually executed. TikTok and Instagram reached Copy in 22 requests. RedNote recorded Share or More in 33, Copy in 30 and at least one timed control in 40. The mixed populations include neither a fabricated zero for a skipped lookup nor a penalty for an action never attempted.
- HMD cold means **Reset this screen** on the disposable gallery before each press. The warm and cold live repeats of 31004 never promoted an unchanged screen. Fresh items 31005 and 31006 supplied independent evidence. Item 31007 and the 30 following static repeats used one validated probe with no full Share discovery. All 90 repeats found an existing file, with zero admissions and no image reads by the downloader. This workload isolates selection and duplicate detection.
- On Android 10, all 60 timed opening Story requests passed both 100 ms goals. Each rejected the obstructed Copy with zero action time, then rechecked once and activated the correct tile exactly once after it settled. Warm repeats found the active job. Cold means a fresh downloader process. All 30 cold presses reused interrupted offline job 3000. Acquisition median/p95 was 938 / 1,149 ms warm and 881.5 / 1,009 ms cold, including the menu transition. Synthetic queue checks do not establish a new video transfer.
- Android 15 with SwiftShader also made one correct Copy per request for all 60 timed Story presses. Twenty warm and nine cold Copy lookups exceeded 100 ms. Failed Copy attempts took a total per request of 114.24 / 239.79 ms warm and 15.87 / 247.90 ms cold, using zero overhead for a request with no discarded attempt. Validation across Copy attempts was 4.94 / 108.12 ms warm and 4.60 / 67.38 ms cold. Validation is part of lookup time. Acquisition was 1,301 / 1,485 ms warm and 1,168 / 1,782 ms cold.
- The same two-CPU Android 15 image with Intel Iris Xe host graphics completed all 60 opening Story presses with one correct Copy. First feedback and Share stayed under 100 ms at p95. Copy exceeded 100 ms twice warm and never cold. Acquisition was 1,051 / 1,306 ms warm and 1,041.5 / 1,230 ms cold. The slow warm cases were 229.608 and 186.161 ms. The first discarded two covered candidates with zero dispatch. The second found the tile changed before acting. Both ultimately copied the visible tile once. The executed method was live selection throughout.
- In the warm host-graphics series, discarded Copy attempts contributed 8.85 / 53.64 ms per request and Copy validation took 4.64 / 28.95 ms. In the cold series these figures were 7.37 / 23.72 and 5.12 / 18.38 ms. Android reported 737 slow frames out of 1,216 in the final SwiftShader fixture process and 470 out of 1,445 with Iris Xe. These process snapshots do not cover exactly the same intervals as the control timings. Graphics, IPC, frame scheduling and host load can affect sequential runs. No latency guarantee follows from switching renderers.
- Removing only the deliberate overlapping neighbor gave one correct Copy in each of 60 direct-tile comparisons. Warm acquisition was 766 / 912 ms and cold acquisition was 928 / 1,235 ms. No warm Copy lookup exceeded 100 ms. Two cold attempts did, including one without any fallback and one with a zero-action revalidation failure. The native dialog itself can still move. There were two changes before action in the warm series and eleven cold. The same two virtual CPUs, host renderer, screen, installed binaries and visible item were used.
- The Android 10 scrolling series saved 32 different images, with one anchor and 31 live selectors. The two slow Copy lookups measured 142.944 and 276.756 ms, including 38.333 and 23.374 ms of final validation. The log does not isolate all host scheduling, Android IPC and menu traversal time. Measured transfer median/p95 was 350 / 630 ms. Two more runs on distinct rows used live selection throughout. Transfer median/p95 was 105.5 / 246 ms with the extra test wait, and 88 / 188 ms without. Both follow-ups met both 100 ms goals. Host load varied. The earlier misses stand, and no general-purpose delay was added.
- Regressions for viewer and feed layouts included a stale clipboard timeout, missing Copy, duplicate controls, a dialog, a fresh mismatch and navigation away. All deliberate rejection cases had zero submissions. The first attempt to test a moving row before enabling the feed profile stopped with no action. After setup all 27 cases passed. Initial fixture-driving failures without capture records are listed in the [test notes](verification/cr-013/followup/README.md).

## Initial Stage 7 evidence

The results from here onward describe the initial APK `b3d7bbe2…` unless a follow-up or earlier revision is explicitly named. The Story update uses the same app version and has its own evidence above.

**Media Downloader now adds compatible installed apps from Settings and chooses each control independently.** One unchanged APK saved all five reserved items on the HMD Skyline and all five on the Android 10 emulator. It recognized the same phone-exported profile on two Android versions, recalibrated locally, and saved fresh items after both process and device restarts. Three built-in services produced nine new media files on the physical phone.

**Results at a glance.** All 53 host groups passed. The archived [972 captures](verification/cr-013/requests.csv) contain [1,980 individual attempts](verification/cr-013/controls.csv). There were 830 admissions, 76 active duplicates, four saved-file matches and 62 other outcomes, including deliberate rejections and one unexpected feed stop. Admissions include deliberate restarts of interrupted work and are not a count of unique new files. No capture produced a wrong-target marker or more than one job acceptance. All [620 timed and scaling images](verification/cr-013/images.csv) were independently decoded and matched the original selection. A full reread after later tests confirmed the digests of all 426 of those images on Android 10 and 194 on Android 15. The same test suite on Android 10 and Android 15 also checked process termination before persistence and before acknowledgement.

The new applications were independent controlled sources. A service that exposes an unfamiliar video or post format still needs a compatible media resolver. No second physical phone was available. The 100 ms targets held in the main Android 10 timing series and were exceeded in some other workloads. The sections below distinguish correctness, speed and coverage.

[Build and compatibility](#build-and-device-compatibility) · [Targeting inventory](#targeting-inventory) · [Android regressions](#android-regression-evidence) · [Test commands](#reproducing-the-verification) · [Performance](#measured-performance) · [Limits](#remaining-verification-limits)

## 25 · Capability assessment

The table records the initial acceptance evidence. On the current APK, [registration and five new files](#same-build-acceptance) repeat questions 1–3, 5 and manual restoration in 9 on Android 15. [Export, import and restart](#local-calibration-after-import) and the [direct transfer](#direct-android-profile-round-trip) repeat question 4 across Android 15 and 10. [Mixed layouts and fallback](#scrolling-and-changing-layouts-on-android-10) and [137 decisions per installation](#scaling-on-the-revised-apk) cover questions 6–8 and 10. [A fresh unsupported link](#unsupported-link-on-the-current-apk) repeats question 11 on the current APK. For question 12, see the [physical build history](#physical-phone-and-live-media), [controlled source matrix](#built-in-sources-on-the-revised-apk) and [remaining limits](#remaining-verification-limits).

| Question | Assessment and evidence |
| --- | --- |
| 1. Add a compatible application without source edits? | **Implemented and verified.** Two independently named source APKs were absent from the original registry and production package. Both reached real files through the existing granted-image resolver. Arbitrary new sites are outside this result. |
| 2. Add one without rebuilding? | **Implemented and verified.** The before and after hashes, certificate and update times in [the two registration journeys](verification/cr-013/verified.json) match. |
| 3. Add one directly on the phone? | **Implemented and verified.** The HMD Settings journey selected Meadow Frames, discovered Share and Copy and saved 2900 as job 4373. ADB drove ordinary controls. No selector or source coordinate was injected into the app. |
| 4. Import and export profiles? | **Implemented and verified.** Same bytes from the phone to API 29 and 35, independent device calibration and new files after restart. Four invalid inputs preserved the working revision. |
| 5. Update a profile independently? | **Implemented and verified.** Revision 2 changed the source selector and completed a fresh transfer. TikTok still worked. Each of four screens required its own test. |
| 6. Detect layout changes without a version change? | **Implemented and verified.** Cases 9203 and 9213 exercised relocation and same-bounds replacement. The replaced action was never dispatched. Unexposed changes with identical accessible evidence can be indistinguishable. |
| 7. Recover relocated controls? | **Implemented and verified.** Live fallback found the intended new action. Sixty-four timed reuse cases on the recovered layout used one validated probe each. Inaccessible replacements require help. |
| 8. Preserve several variants? | **Implemented and verified.** Original → moved → original on Android, plus `ControlTargetingTest.layout` for the six-variant limit and two-probe return. |
| 9. Restore a working configuration? | **Implemented and verified.** Manual revision 1 restore saved E. Automatic rollback saved 4581. Interrupted writes retained the previous active revision and isolated the candidate. |
| 10. Select a more reliable strategy? | **Implemented and verified.** Host tests exercise cost, failed-position suppression and re-entry. Android traces show alternate probes, dynamic fallback and verified reuse. No claim that one method is fastest everywhere. |
| 11. Identify the need for a new resolver? | **Implemented and verified.** Fresh unknown HTTPS item 9701 reached `resolver_required` without a job. A nonexistent resolver on import had its own message. New extraction algorithms require code. |
| 12. Have the capabilities been tested? | **Implemented and verified** for the listed host groups, isolated fixtures, two emulators and one physical phone. The two 100 ms targets were met together in some environments. The latency tables include misses. **Blocked** for a second physical manufacturer and live public Instagram Story extraction. **Implemented but not verified** for the specific remaining live variants listed below. |

### What remains outside the verified result

- **Unsupported** through configuration alone are arbitrary protocol handlers, scripts, arbitrary launches, unexposed canvas controls, untrusted or inaccessible content grants, and sites without a compatible installed media resolver. An unsupported action does not activate a new workflow.
- **Blocked** physical coverage is limited to one HMD. Even on a tested device, the product cannot guarantee media identity when the source never exposes a distinguishing value or returns the wrong payload with no comparable evidence. The TikTok Story exception continues to accept the one current copy.
- The 100 ms targets describe measured latency. The emulator and phone results below include misses and timeouts. A successful saved file and a passing latency threshold are separate claims.

## What changed

The starting point was Media Downloader 2.0.0 (82), commit `a50f151`. The original request is [CR-009.md](../CR-009.md). Its filename predates the open request number [CR-013](../CR-013-PLAN.md). CR-008 remains closed.

### Implementation and verification checkpoints

| Stage | Result | Local checkpoint |
| --- | --- | --- |
| 0 · Baseline | The release rebuilt to its original SHA-256. All 46 host groups passed. Eight timed taps recorded on the API 35 TikTok fixture. | `a50f151` |
| 1 · Targeting | 47 groups and a signed APK. Static, anchored and dynamic choices, isolated invalidation, negative selection and bounded variants. | Preserved with Stage 2 |
| 2 · Acquisition | 48 groups and a signed APK. An unregistered, in-memory definition ran before the built-in migrations. The fresh wrong URL and ambiguous cases produced no submission or promoted rule. The valid case submitted once. | `cdf1d07` |
| 3 · Built-ins | 49 groups, signed build and 15 initial source scenarios. Real RedNote job 4304 decoded as HEVC 1080×1440 with AAC. | `da94d7f` |
| 4 · Registry and profiles | 51 groups and a signed APK. Death during and after a profile write preserved the active revision and isolated the staged one. | `3ac5010` |
| 5 · Setup | 52 groups, signed build and Android 10 Settings journeys for registration, management, repair, removal and fresh-file verification. | `ebe98e4` |
| 6 · Integration | 53 groups on the initial Stage 7 APK. Both signed registration sequences, cold and warm timing, and the evidence below. | Code freeze `dedb880`, verification `9751316` |
| 7 · Evidence | Feature catalog, architecture, changelog, tracker, acceptance report and sanitized data. | `refs/checkpoints/cr-013/stage-7` |

The checkpoint names are local under `refs/checkpoints/cr-013/`. The [tracker](../DEVELOPMENT_GOAL.md) records prior failed runs and fixes. The normal Git branch was left at the existing release.

### Ownership

All Java class names below refer to [the application package](../src/com/codex/mediadownloader/). The implementation keeps source-specific media parsing, download history and existing preferences in their current owners.

| Files | Responsibility |
| --- | --- |
| `ControlTargeting`, `ControlCalibration`, `ControlWindow`, `LiveControl`, `ControlNames` | Per-control strategy, structural and display checks, device-local evidence, live ownership and bounds, one dispatch and measured cost. |
| `ControlRequest`, `ControlRoute`, `CaptureFlow`, `OverlayAccessibilityService` | Request generation, finite steps, deadlines, observed transitions, clipboard or chooser handling, and source-specific selection, identity and return. |
| `RegisteredPost`, `RedNotePhotoLayer`, `TikTokFeedPostIdentity`, `ShareControlPolicy`, `ShareControlProfiles`, `GenericShareDetector` | Scope controls to the actual item, distinguish image layers and avoid retained or unlabelled substitutes. |
| `OverlayGeometry`, `OverlayPane`, `OverlayPlacement` | Keep the floating button within the real target window, including split-screen and rotated panes. |
| `ApplicationProfile`, `ProfileJson`, `ProfileDocuments`, `ProfileHistory`, `ProfileStorage`, `ApplicationRegistry` | Strict import, portable definition, atomic storage, runtime indexing, provisional verification, independent screens and restoration. |
| `MainActivity`, `ApplicationsActivity`, `ApplicationList`, `SetupChecks`, `SetupStatus`, `CalibrationIntroActivity`, `ic_settings_apps.xml` | Settings entry, lazy launcher list, guidance, capability checks, repair and management. |
| `SourceControlCatalog`, `SocialControlCatalog`, `ControlScanActivity`, `ControlScanStore`, `AndroidManifest.xml`, `overlay_accessibility_service.xml` | Built-in defaults, explicit discovery, runtime package visibility, service eligibility and calibration reset. |
| `MediaLinks`, `SharedPostLink`, `ShareReceiverActivity`, `SharedImageAccess`, `DownloadIdentity`, `SavedMedia` | Resolver boundaries, strict single-link intake, owner-checked provider access, source identity and saved-file verification. |
| `DownloadIntake`, `DownloadStore`, `DownloadService`, `AlbumTransfer`, `TransferPool`, `NetworkWait` | Acknowledged durable job, duplicate handling, task scheduling, offline and granted-file paths, per-child progress and completion. |
| `DiagnosticsFormat`, `DiagnosticsStore` | Bounded operational evidence and failure records, distinct from text presented to the user. |
| [Host tests](../tests/com/codex/mediadownloader/), [test.ps1](../test.ps1), [Android drivers](../tests/android/), [isolated fixtures](../tests/fixtures/) | Strategy, state and parser tests, independent source providers, real Android UI actions, process boundaries, media checks and timings. |

## Build and device compatibility

**Media Downloader 2.1.0-dev (83)**, package `com.codex.mediadownloader`, minSdk 29, targetSdk 35. The APK is development-signed. It is a local verification build.

- APK SHA-256 `b3d7bbe2b2ae5e2b08f58f47ad0f38bbb593a7aa5dc5f8422f151405b1b0099d`
- Certificate SHA-256 `1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953`
- DEX SHA-256 `11b19a213ddbb496511a1ee4dba4d6578eda61ff5628369cc34e1927e7a38a73`
- Baseline 2.0.0 (82) SHA-256 `89d8d599694d0893c021fd3de62e2f49c08bddf05dcda546953030a18f255bc1`

A clean build from the Stage 6 source archive, with no packaged APK in the build directory, matched byte for byte. Windows used JDK 21.0.7 targeting Java 8, Android platform 35 and build tools 35.0.0, ADB 37.0.3 and Python 3.12.10 for the drivers. The APK and nine dependency archives, including nested library JARs, contained no native binaries. The project adds no architecture-specific library restriction. It uses framework media and accessibility APIs. Codec availability, manufacturer restrictions, launcher visibility and grants still depend on Android and the device. No new external dependency is required to use the feature. Android 9 and earlier are below the minimum.

| Environment | Android and executing ABI | Display, density, scale | Navigation and locale | Verification |
| --- | --- | --- | --- | --- |
| HMD Global Skyline, physical | 15 · API 35 · arm64-v8a | 1080×2400 · 20:9 · 400 dpi · 432 dp wide · font 1.0 | Gestures · en-US | Final portrait registration, profile export, existing sources and real files. Landscape on an earlier build. |
| Android SDK emulator | 10 · API 29 · x86 | 720×1280 · 16:9 · 320 dpi · 360 dp wide · font 1.0 and 1.30. Also 280 and 240 dpi and 800×1400 | Three buttons and gestures · en-US and ar-JO RTL | Portrait and landscape, split window, display cutout, keyboard, upgrade, profile import, full restart, longer timing and scaling tests. |
| Google Play emulator | 15 · API 35 · x86_64 | 1080×2400 · 20:9 · 420 dpi · 411 dp wide · font 1.0 | Gestures · en-US | Same-boot upgrade from 82 to 83 on a disposable copy, portrait, 136 px status bar, independent profile import, full restart and timings with both SwiftShader and Intel Iris Xe graphics. |

**Cross-device result.** The [export](../tests/fixtures/PrismGallery/meadow-v1.json) has 1,108 bytes and SHA-256 `11e270d1f58aa6f91292ded9b99fc18e2fb0cd40f8a5b5776ee748f23be10e01`. Both recipients used the same Meadow Frames source APK as the HMD. Neither had a Meadow Frames integration before import. Android 10 saved 6200–6203 (4569–4572) and Android 15 saved 6300–6303 (3004–3007). Both required verification, used dynamic discovery with zero coordinate probes for the first two different items and a single locally validated static probe on the third. After a process change on each, the fourth item also saved via one validated probe. After a full reboot Android 10 saved 6204 as job 4573 via one validated probe. Android 15 saved 6304 as job 3104 using a live selector after a full reboot with a different graphics renderer. All ten items had distinct hashes. The initial Android 15 attempt shortly after boot had no capture marker or file within the 15-second driver window. The test subsequently confirmed the source title, two matching overlay readings and no existing file before an explicit new press. The cause of the initial missed press is unverified. [Per-item evidence](verification/cr-013/portability.json) includes installed identities, methods and decoded files. The emulator harness restores the previously enabled single Accessibility service when Android clears it on an explicit force-stop.

The export contains definitions and semantic IDs. Device geometry, calibration, timing, request IDs, secrets and media data are excluded. The Windows harness initially inserted CR characters while transferring the document. The byte check caught this before any transfer. The driver now writes UTF-8 bytes and identifies Android 10 and 15 picker fields separately from file rows. Only the successful byte-identical journeys are counted.

**RTL and resizing.** Ten new Arabic and four English images passed while changing navigation and layout. Android retained the old 1,184 px source frame briefly after changing navigation. Relaunching the source exposed 1,248 px and triggered live rediscovery without a position probe. The next established geometry was reused only after verification. Original test language, scale and navigation were restored.

**Hardware coverage.** A second manufacturer's phone and a phone-to-phone import remain unverified. The [follow-up](#additional-physical-evidence) covers the HMD process stop with manual service recovery and a subsequent full physical reboot. Android 10 and 15 emulator results are separate from physical coverage. Other Android versions, 32-bit ARM and additional OEM accessibility implementations were not run.

## §23 · Add a new application without changing the installed APK

Both runs used the normal Settings UI and a separately installed, controlled Android application. ADB drove the UI and inspected the results. It did not tell the downloader where Share or Copy was. Media Downloader had no package name, label, selector or result specific to these applications in its production source, resources, manifest or DEX. The fixture build supplied the names and package IDs. The general image resolver was already in the tested APK. **No app-specific production edits were needed to register either package.** This proves extensibility for a compatible provider. It does not establish that any arbitrary third-party service can be downloaded.

| Property | HMD Skyline · physical | Android 10 · emulator |
| --- | --- | --- |
| Source package | `org.meadow.frames` · Meadow Frames | `org.stillframe.album` · Stillframe Album |
| Fixture v1 SHA-256 | `fd90537970c760552b756bee96cb9430168917a6afc692b23fb1d2b80486e243` | `3c89f74a7e2ad688be2250a8d823a6892fe814c7a7095d0e276fc0d74630b1ea` |
| Downloader first install · device time | 2026-11-19 00:50:01 | 2026-12-12 21:42:30 |
| Last update before and after | 2026-12-13 03:20:22 | 2026-12-13 02:18:10 |
| Existing integration before and after | TikTok jobs 4372 and 4378, existing file detected in both | Offline TikTok fixture, one active duplicate before and one acceptance after |
| Restart for B | New task, Accessibility process survived | New process, PID 13534 → 23309 |

The independent gallery sources at local checkpoint `dedb880` produced these two v1 fixtures. Later test-only additions to the gallery simulate intermediate menus and receiver-label collisions, so a rebuild of the expanded fixture may have a different digest. The production app did not change.

The installed version, hash, signing certificate, first install and update times matched before and after each sequence. [Verification records](verification/cr-013/verified.json) include full output hashes, sizes, dimensions and synthetic filenames. The apps began outside the registry, without an arrow or reserved files. **Settings → Applications → Add application** identified the launcher, guided a single-item test and exposed the arrow. The active viewer, one Share, a fresh Copy result, the source-owned granted image and a completed PNG were all required.

**Independent identity.** Before successful registration, the fixture selected A but served a fresh valid payload for B, then presented competing items and indistinguishable actions. Both devices stopped with `media_changed`, `ambiguous_target` and `missing_control` respectively. No job, file or usable position resulted. The host test also asserts zero learning. The negative control for the in-memory adapter uses an HTTPS link. The positive file tests use Android read grants. Each selected number comes from test input, independent of the shared URI. The verifier checks the expected name, absence before pressing, one provider read by the downloader UID, one acceptance, one new file and full PNG decode. Width, height and two distinct pixel values are derived from the original input. It also checks for leaked URI text. The fixture carries no audio.

| Step | Physical · item → job · pixels · bytes | Emulator · item → job · pixels · bytes |
| --- | --- | --- |
| A · guided setup | 2900 → 4373 · 709×770 · 18,725 | 6000 → 4135 · 680×709 · 18,424 |
| B · restart | 2901 → 4374 · 710×771 · 18,583 | 6001 → 4136 · 681×710 · 18,466 |
| C · disable, check absence, enable | 2902 → 4375 · 711×772 · 19,348 | 6002 → 4137 · 682×711 · 18,503 |
| D · verify revision 2 | 2903 → 4376 · 712×773 · 20,227 | 6003 → 4138 · 683×712 · 17,556 |
| E · restore revision 1 | 2904 → 4377 · 713×774 · 19,634 | 6004 → 4139 · 684×713 · 18,462 |

The HMD source methods were D, D, S, D, S. The API 29 sequence was D, D, D, D, S. Disabling removed the overlay and created no file. Both exported their verified revision and rejected malformed JSON, schema 99, an unavailable resolver and an invalid operation without losing the working profile. The valid staged update required its own new file. Removal stopped integration and preserved previous files. The phone also retained all five rows in Downloads search. The test source and temporary profile documents were removed from the phone. The five test images remain.

## Live sources on the HMD Skyline

Five real jobs produced [nine verified files](verification/cr-013/phone.json) totalling 29,303,025 bytes on the initial Stage 7 APK. Each was read again from the phone and matched the hash of its decoded copy. Each had a single source permalink, no query string and an ID consistent with the filename. For Instagram the shortcode was independently converted to its numeric ID. These are consistency checks. Only the controlled applications expose an independent expected item and pixel oracle. No real usernames, post URLs, screenshots, downloaded content or private reports are included in the evidence.

| Source and view | Job | Output checked | Bytes |
| --- | ---: | --- | ---: |
| Instagram · Reel | 4379 | H.264 720×1280, AAC, 27.42 s | 3,470,900 |
| Instagram · image in viewer | 4380 | JPEG 1080×1920 | 196,710 |
| TikTok · feed after scroll | 4383 | H.264 478×850, AAC, 17.08 s | 1,267,962 |
| RedNote · portrait | 4384 | HEVC 1080×1920, AAC, 14.96 s | 18,611,331 |
| RedNote · detail with partial image layer | 4385 | Five HEIFs in order, all equal to listed dimensions | 5,756,122 |

RedNote’s five measured dimensions were 2839×4962, 2781×4849, 2997×5003, 3176×3877 and 2906×5220. The path was `REDNOTE_POST` through a live More action. This does not by itself prove the full-screen photo path. The TikTok post used anchored → dynamic recovery. Four other live TikTok captures (4372, 4378, 4381 and 4382) recognized existing files after acceptance. They are excluded from the fresh transfer count. An Instagram placement offered no Copy action and produced no job. That sponsored case was previously removed from scope.

**Earlier development builds, same physical phone.** Instagram Home 4367 and Reel 4368 yielded decodable VP9 1080×1920 with AAC. The TikTok landscape playlist required the user-visible controls before Share could run. The verified file was HEVC 960×720 with AAC, job 4370. An earlier RedNote nine-item album, 4358, recovered only missing item seven. The same item was recognized again on 4359. Discovery on Reddit and Threads created no download jobs. These results add real-app coverage but do not certify a fresh run of each path on the final hash.

**Verification boundaries.** Actual decoded dimensions do not prove the maximum rendition available to every account. The later [physical follow-up](#additional-physical-evidence) verified a new TikTok album, Story video, Story photo and landscape transfer. Other live Story, rotation and obstruction variants remain unverified. TikTok Story keeps its one-copy rule. Exact logged-out Instagram Story media remains a separate existing [blocked item](../BLOCKED_ITEMS.md). No account sign-in or third-party resolver was added.

## Targeting inventory

**S** means a locally verified position relative to the target window. **A** means a verified offset in a newly located, complete moving container. Both use a narrow live selector and recheck the resulting position. **D** means current element discovery by identity, with no reliance on a past location. These describe lookup. Android accessibility click on the verified action or its current parent is preferred. Any gesture uses fresh bounds. A dash in the prior column means the path was added in this change.

**Rules shared by every row.** Use the correct package, workflow, step and active window. Check version, device scope, display, rotation, window bounds, density, text and display scales, locale and direction, insets, cutout and keyboard. Recheck visibility, current owner, semantics, obstruction and target bounds immediately before acting. A missing device scope, unavailable source version or input method prevents positional learning. On disagreement, test at most two compatible variants and resolve against the current owner. An uncertain owner, obscured action or uncertain dispatch stops automatic action. The user can share manually, reveal the controls or repair just that control. No blind repeat.

| App, screen and step | Previous approach | Current lookup and recovery | Verification |
| --- | --- | --- | --- |
| TikTok · For You, photos and playlists · Share | Live item and rail | D or A. Match the active pager item, motion epoch and available creator/caption. Reacquire the row after movement. | Feed replacement stopped. HMD used A before/after removal and after scrolling, then fell back A → D on 4383. No fresh TikTok photo file in the final run. |
| TikTok · Story · Share | Viewer hint, one copy | D with viewer and available account checked before Share. No Story position promotion from a copied link. | Stable, advancing and behind-sheet fixtures each copied once. See the [opening tile checks](#story-copy-follow-up) for the follow-up APK. |
| TikTok · rotated player · Share | Estimated player point and possible repeat tap | D with S eligibility only with evidence. Require the real player and a visible named Share. Hidden controls require the user to reveal them. | Moved player stopped. HMD landscape playlist, hidden controls then successful visible control on an earlier build. |
| Instagram · Home · reveal | Selected group and retained node | Live group and column, bounded to three reveals. Reacquire after scrolling and compare item clues. | Adjacent columns, missing action and moved left column exercised. Earlier real Home 4367 saved after reveal. |
| Instagram · Home · Send | Current media and action row | D within the chosen column. Match post, header/caption where exposed and album count. Never fall through to a neighbouring column. | Left selected, right untouched in columns, tray and nested tile tests. Replaced item rejected. |
| Instagram · Reel · Share | Viewer and rail hint | D or S. Require viewer context. Exclude retained Home actions from both selector and fallback. Compare motion and readable clues. | Five Reel scenarios on final APK. Zero wrong dispatches on replaced Share. Real 4379 and 4380. |
| Instagram · Story · Share | Visible account | D or S in the active viewer. Check the account again before the second action. | Stable and changed-tab fixtures. Exact live extraction remains externally constrained. |
| Instagram · Story · confirm | Two current links | D. Obtain a second fresh copy only for this confirmation. Require matching canonical account and Story ID. | Changed second link stopped, no acceptance. |
| Instagram · source sheet · dismiss | Conditional Back | Current window identity and unique Copy action. At most one dismissal of the owned sheet. Recheck the underlying item. | Both auto-closing and persistent sheets returned to the original ordinary Reel. |
| RedNote · portrait video · Share | Creator/caption and toolbar hint | D or S only for a verified fixed toolbar. Check feed type and movement. | Four dynamic Share actions including a changed post rejected before intake. Real video 4384. |
| RedNote · detail · More | Live detail control | S or D. Verify the More identity, visible detail and any readable title/account. An image layer may need separate handling. | Three static More actions in detail tests. Real 4385 resolved dynamically. |
| RedNote · detail · Share | Fallback Share hint | D or S for an identified Share on the same note. No unnamed substitute. | Direct Share passed. Replaced action had no click. |
| RedNote · rotated player · Share | Player-relative coordinate | D in the live landscape player. Movement or lost player invalidates the action. | Share at either side passed. Missing Share stopped. |
| RedNote · full-screen image · reveal | Image-center gesture | D on the current image or verified covering layer. Reveal once and wait for the correct transition. | Ready, hidden, delayed, covered, blocked and changed layers exercised. |
| RedNote · full-screen image · Share | Viewer selector | D on the visible Share. Require the current viewer and a clear action. | Two fixture Shares. A physical cover prevented activation. |
| RedNote · search image · View note | View-note selector | D, scoped to the selected photo. Stop on obstruction or missing detail transition. | Covered target blocked. Normal search detail reached More. |
| RedNote · search detail · More | Detail selector, delayed return | D or S in the opened detail. Validate before and after Copy. | Search with persistent sheet accepted. Changed detail rejected. |
| RedNote · return to image and dismiss | Timed navigation and post return | Recheck sheet, opened detail and media. One verified return or image restore. A viewer-only return cannot teach a position. | Verified search return and covering-layer restore. Captured a failed restore separately. |
| Added app · single item · Share | — | D initially, S after independent local evidence. Check the current media clue and container membership. | A–E on two packages. A and B were dynamic on HMD, C and restored E static. |
| Added app · scrolling feed · Share | — | D or A. Require the media under the arrow. Reacquire the actual row. A missing, resized or clipped anchor requires live discovery. | Multiple scrolling items, shifted rows and missing anchors. |
| Added app · fixed toolbar above scrolling content · Share | — | D or S. Validate the item independently while keeping still-valid toolbar evidence. | Mixed test used S, A and D. The toolbar had zero full Share lookups on static hits. |
| Added app · Story · Share | — | D or S in a single identified viewer with a Story marker. No built-in TikTok exception is inferred. | Slate Story, files 4588 and 4592 across process restart. |
| Added app · landscape player · Share | — | D or S. Require landscape window geometry and the intended single item. | Slate landscape, 4590 and 4594. Portrait viewer remained separate. |
| Added app · overflow · More | — | Verify the named action in the selected owner, then use the configured next step. | More → Copy, 4580. Missing action stopped twice before a verified rollback. |
| Added app · intermediate menu · Share | — | D within the new menu, separate from the original toolbar. | Both three-step routes rejected B and accepted A. One image saved, one synthetic link admitted. Missing Share stopped. |
| Added app · intermediate menu · Share via | — | D. Match the named action in the new menu and expect Copy or a destination. | 4584 saved an image. 4582 accepted the synthetic link. Wrong items rejected on both. |
| TikTok · post, album or playlist menu · Copy link | Search across windows, gesture fallback | D. Find the unique current action in the expected sheet. Require a fresh payload for the selected item. | Feed and replacement fixtures, physical album. The changed-post fixture produced no admission. |
| TikTok · rotated player menu · Copy link | Same menu search | D. Use the menu opened from the player, preserving orientation. | Stable and replaced player fixtures. The HMD stayed rotated during the [landscape test](#additional-physical-evidence). |
| TikTok · Story menu · Copy link | Same menu search | D. A named parent and caption can justify up to two new observations in the same window. Require a fully visible owner before a single dispatch. No subsequent Story ID or movement comparison. | [Opening and covered tiles](#story-copy-follow-up), advancing and background-tab fixtures, one live video on the updated APK. |
| Instagram · Home menu · Copy link | Same menu search | D. Resolve the current Copy owner after Send. Preserve the selected post and column on return. | Adjacent columns, moving owner, tray, tile and replaced-content fixtures. |
| Instagram · Reel menu · Copy link | Same menu search | D. Require a fresh link. Recheck available identity and dismiss only this sheet if it remains open. | Ordinary and sticky Reel fixtures, fresh B for A, changed and replaced controls. |
| Instagram · Story menu · Copy link | Two fresh links | D in each of two live menus. The confirmation must identify the same account and Story. | Stable and replaced-tab fixtures. Public media availability remains separate. |
| RedNote · portrait video menu · Copy link | Search across windows, gesture fallback | D after the current Share action. Preserve the source-return and identity checks even with delayed clipboard delivery. | Stable, changed and delayed fixtures. Two earlier unexpected returns are [retained](verification/cr-013/followup/README.md#exceptions-and-repeat-results). |
| RedNote · detail or opened note menu · Copy link | Same menu search | D after More or Share. Return to the correct detail and verify the original image if reached from search. | Detail, alternate Share, search and sticky-return fixtures. |
| RedNote · rotated player menu · Copy link | Same menu search | D after the verified player action. Do not infer a menu slot from portrait. | Ordinary and shifted wide fixtures. |
| RedNote · full-screen photo menu · Copy link | Same menu search | D after reveal or a visible Share. Associate the result with the selected photo. | Ready, zoomed, delayed, reordered and persistent sheets in fixtures. |
| Added app · Copy link after Share, More or Share via | — | D in the configured next menu. Identify a single actionable owner. Validate the new payload against the selected item and resolver. | Reordered and nested buttons, wrong fresh link, stale clipboard, navigation away and duplicate controls. |
| Reddit Home · discovery · Share | Footer and last slot | D in a reacquired footer. No activation justified solely by an unlabeled slot. | Real HMD scan remained discovery only. No media support inferred. |
| Threads · discovery · Share via | Accessible Share via | D by identity on an explicit scan. | HMD scan verified the transition and created no download. |
| Threads · chooser · Copy | System chooser check | D by verified chooser ownership and Copy identity. | Same scan. No Threads resolver was added. |
| Other discovery screens · Share | Explicit social scan | D scoped to current visible actions, prompts and return checks. | Earlier isolated mixed, changed and crashing source scans. Discovery alone enables no downloads. |
| Android Sharesheet · destination | User selection | D by unique installed receiver, current tile and source identity. Direct-share predictions and collisions require manual selection. | Three reordered destinations passed. Duplicate activity labels required manual choice. No automatic receiver or job on timeout. |
| Android direct share · receive | Text intent | Validate a single supported HTTPS link. Match the pending capture or create a separate request identity for manual delivery. | Automatic failure followed by accepted, replay and active for the same Android 10 job 4073. |

**TikTok Story exception.** One tap uses one fresh link for the current tab. It deliberately performs no second copy, link comparison or movement rejection after Share. A tab that advances during this interval can change the resulting link. This is the existing user decision.

**Limits of detection.** A renamed control or moved row can recover if semantics, ownership and live structure still identify a unique action. A changed label with no accessible equivalent, a hidden player control, a clipped chooser tile or an obstruction can require a user action. A canvas with no exposed target, a lookalike item with indistinguishable clues, or a source returning the wrong valid link without exposing a comparable identity cannot be resolved reliably by this method. No visual fallback runs silently.

## Android regression evidence

The 14 `matrix` runs on the signed API 29 emulator image cover **126 automatic captures**. Seventy-three reached acceptance, six detected an active job and four detected a saved file. The other 43 stopped with 15 missing controls, 11 changed media, nine ambiguous targets, three missing menu actions and one each for ambiguous payload, stale timeout, unexpected window, missing resolver and permission. Each capture has at most one acceptance. None logged the fixture's wrong-action marker. This counts capture outcomes. It includes deliberate file failure and retry, so it is not a count of new files.

| Evidence in the request log | Verified behavior |
| --- | --- |
| `s6r-variants` · 27 | Original → moved control and changed IDs → original. Restored compatible position. Expanded captions, mirrored labels, absent and clipped anchors, hidden, nested, same-bounds replacement, competing actions, double Copy, wrong item, popup, delayed menu, stale payload and navigation away. A later deliberate press detected the saved file. |
| `s6r-tiles` · 10 | Six valid actions on static, moving or growing action labels. Four distinct duplicated actions stopped. |
| `s6r-maintenance` · 5 | Verified single-item and feed workflows. Reset the viewer independently. The moving feed retained its valid anchor. A separate repair established a new selector and saved a fresh item. |
| `s6r-guards3` · 6 | Keyboard coverage was evaluated against actual live bounds. A valid HTTPS link without an installed extractor produced `resolver_required`. Job 4134 failed at zero bytes, then saved 17,894 bytes on the same row when the source returned. |
| `s6r-permission`, `s6r-rotation` · 5 | Access loss and a lost transition stopped. Subsequent deliberate captures succeeded after conditions recovered. |
| `s6r-display`, `s6r-cutout`, `s6r-split` · 13 | Portrait and landscape, font scale 1.30, 280 dpi, 800×1400, restored configuration, corner cutout and five two-pane configurations. All produced the selected file. |
| `s6r-interrupted`, `s6r-size` · 9 | Killed the transfer after 4,096 bytes. Job 4101 resumed on retry, restored the same 20,484 bytes twice after deletion and blocked existing copies. A different-size collision preserved the other file. |
| `s6r-direct` plus three manual deliveries | The automatic path stopped with the action missing. Android sharing then produced accepted, replay and active for one job, 4073. |
| `s6r-builtins` · 20 | TikTok and Instagram source fixtures. Includes both Story contracts, wrong item, post change, multiple columns, moved and missing controls, retained feed actions behind a Reel and auto-closing or sticky sheets. Six accepted, six active and eight intentional stops. |
| `s6r-notes` · 30 | RedNote portrait, landscape, detail, image, search and return cases. Sixteen accepted and fourteen stopped on missing, obstructed, ambiguous or changed targets. |

The social fixtures use synthetic links and the actual source package names only on an offline emulator. They verify targeting and intake. Live source downloads and decoded controlled media are counted separately. The timing CSV excludes transfer-only log fragments, repair marks and manual delivery-only traces.

### Same-version movement, source upgrades and rollback

- At the same source version, item 9202 was static. The relocated Share with a renamed ID and reordered menu on 9203 used live lookup. The changed layout became reusable and 9206 reused the original variant. A changed label at the old bounds did not authorize an action. The host tests also force bounded eviction, suppress a failing position, re-enter only after independent confirmation and compare validation-inclusive cost.
- On Android 10, source v2 retained the prior UI and forced live revalidation with zero probes. The two subsequent items could reuse the previously established layout. Source v3 changed ID, location and menu order. The first two were dynamic and the third was static. All six were different decoded files (4574–4579). Settings kept portable revision 1. Only the source APK changed.
- A separate change to **profile revision 2** switched Share to More and saved job 4580. Two subsequent missing actions dispatched nothing. The previous Share route saved and verified 6213 as job 4581 before revision 1 became active again. The manual restore in A–E is a distinct test.
- In a single Slate Photos profile each of **Single item**, **Story**, **Scrolling feed** and **Landscape player** continued to require its own verification. Four new PNGs matched the expected screens and pixels, then another four passed after process replacement (PID 2584 → 12329). The test removed its custom integration.

### Finite workflows in Android

| Data-driven steps | Positive evidence | Negative evidence |
| --- | --- | --- |
| Share → Copy | A–E and cross-device images | Competing items, reused positions, wrong or stale payload |
| More → Copy | 4580 · PNG | Absent action produced zero dispatches, then automatic rollback |
| More → Share → Copy | 4583 · PNG | Stopped on absent intermediate step and fresh wrong item |
| Share → Share via → Copy | 4584 · PNG | Both expected stops |
| Share → Share via → receive | 4582 · accepted | Fresh wrong item rejected |
| Share → receive | 4585 · accepted | Fresh wrong item rejected |
| More → Share → receive | 4586 · accepted | Absent intermediate step and wrong item rejected |

For each of the three Android receiver tests the harness used a reordered chooser at 240 dpi with another text receiver available, then restored the density. The missing intermediate actions stopped in 3,933–3,985 ms. Receiver tests used synthetic links on an offline emulator. No real file or activated profile is claimed for those links.
 One separate test gave two chooser activities the same visible label. The app requested manual selection and timed out after 11,964 ms with zero automatic receiver clicks and zero admissions.

## Reproducing the verification

Run in PowerShell from the project root with the SDK paths in [build.ps1](../build.ps1). The [Android test guide](../tests/android/README.md) describes how to build the independent providers, run A–E, change API and display configurations, exercise the process boundaries and record measurements. Use a disposable offline emulator for test packages that take the names of existing services.

```powershell
.\test.ps1
.\build.ps1
Get-FileHash -Algorithm SHA256 .\MediaDownloader.apk
```

- **Host and build.** 53 test groups passed. They cover strategy and independent calibration, workflow and callback ownership, layout and screen changes, registration, parser limits, receipts, history, diagnostics and existing source behavior. The isolated recovery run used a process-local hosts file. The ordinary run also passed, but a thread trace showed a synthetic parser case waiting on an external TLS connection in `StreamResolver.fromItem`. The final `test.ps1` supplies a localhost-only `jdk.net.hosts.file` for `PublicMediaWithoutDetailsTest` alone. All 53 groups passed again in 11.04 s. This test setting leaves Windows, the APK and other test JVMs unchanged. Android packaging, alignment and v3 signature verification passed. The JDK emitted 12 warnings about Java 8 source/target compatibility and Kotlin annotation metadata, plus a deprecated API note. A second clean archive of Stage 7 (`54df1e9`) passed all 53 groups with the final test script, reproduced the exact APK without a supplied binary, and verified its data with [verify_evidence.py](../tests/android/verify_evidence.py).
- **Early extensibility.** [ControlRequestTest](../tests/com/codex/mediadownloader/ControlRequestTest.java) exercised an unregistered application before built-in migration. It asserted that valid, fresh B could not replace independently selected A, that ambiguous actions could not dispatch, and that both negative cases left zero submissions and zero learned positions. It tested duplicate callbacks, late copies, unexpected request IDs, cancellation and wrong ownership. [ControlTargetingTest](../tests/com/codex/mediadownloader/ControlTargetingTest.java) checked mixed screens, repeated identical items, scope loss, rejected alternatives and independent re-entry after suppression.
- **Android test package.** On API 29 and API 35 the separate test copy passed 9/9 window checks before upgrade and 10/10 after. Both the same-version and across-upgrade runs passed the request and profile boundaries described below. In the first Android 15 run the fixture placed a selected tab at y=20–120 behind its 136 px status bar. Android reported it invisible and the test failed. The updated test places it relative to the actual inset and asserts visibility before checking the navigator. Production targeting remained unchanged. [Host group names and isolated instrumentation results](verification/cr-013/tests.json) include the two test package hashes.
- **Process loss.** [AcceptanceProbe](../tests/fixtures/PostWindowCheck/src/AcceptanceProbe.java) terminates its own isolated package before persistence and immediately after persistence before caller acknowledgement. The first leaves no row or receipt. The second leaves interrupted job 6700. Three redeliveries recovered 6700 with one row and zero new transfer admissions. A deliberate retry with a different request ID was accepted for the interrupted row and preserved both receipts. This test measures queue admission. The interrupted transfer and intentional duplicate tests in the signed app also exercise actual bytes.
- **Profile durability.** [ProfileProbe](../tests/fixtures/PostWindowCheck/src/ProfileProbe.java) interrupts a partial write, then a completed candidate write. Recovery found active revision 1, staged revision 2, one detail read and successful removal. A candidate cannot replace the previous working profile merely by being written.
- **Mixed media.** [MediaProbe](../tests/fixtures/PostWindowCheck/src/MediaProbe.java) read the 327×245 PNG, 128×96 AVC with AAC and 192×144 source-silent AVC. Only failed child 2 was retried. A changed child was rejected. These are test-only media, separate from the signed app’s live files.
- **User-visible recovery.** On Android 10, opening the notification highlighted job 4608. Redownload restored missing item 12316 with the same digest, 738×812 and 20,237 bytes. The source opened once and the measured transfer took 352 ms. Android supplied a numbered suffix for the restored file.
- **Diagnostic export.** Android 10 exported 587,556 bytes and 3,759 lines over two UTC dates. Among 810 targeting records, 189 predated the final frame and calibration metrics. All 401 on the latest date contained both. The check over 2,275 control, capture and profile lines found no tested raw URL or cookie markers. Daily limits truncated later logging. This is a bounded sample. The seven-day rolling rule and app-owned daily pruning were tested by the host suite, without waiting a week in real time.
- **Idle and visual work.** No scheduled detection scans occurred in the three idle windows. Code inspection found no screenshot, OCR, image matching or inference calls in the normal detection path or guided setup. The harness used Android UI trees for test assertions and decoded files after download. These are external checks. No runtime-wide instrumentation of every Android graphics call was attempted.

## Measured performance

The [request rows](verification/cr-013/requests.csv) report the executed source method. [Control attempts](verification/cr-013/controls.csv) include unsuccessful lookups, intermediate controls and Copy. Each number below is **median / nearest-rank p95**, in ms unless shown otherwise. Times overlap. Do not add percentiles.

### API 29 · 327 timed captures with independent image verification

These are the `timing` rows. The run names are test directory names. All use the same signed development APK, offline local provider, 720 × 1280 configuration and independently selected new files. The 128 cold runs restarted the process before each item. The 199 warm runs kept the process running, including one first-use control cache miss. A cold process may reuse persisted calibration. All 327 source and 327 Copy actions dispatched once and saved distinct files. A Windows ADB process exited with 3221225773 before a planned press for 10221. There was no capture or file for it. The same shifted row condition ran on fresh 10233 in the repeat directory.

Feedback measures the first committed pressed frame. Local time includes profile and owner lookup, geometry and fingerprint checks, calibration, bounded probes, fallback and live revalidation before action. Validation is shown as a component. Acquisition ends at a validated payload. Queue and transfer are recorded separately. These are software measurements. No external high-speed camera measured display scan-out.

| Process | Executed method | n | Feedback | Local Share | Local Copy | Validation | Acquisition | Queue | Transfer |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Cold | Static | 32 | 13.34/20.25 | 19.07/28.37 | 5.53/15.90 | 3.21/9.67 | 577/610 | 164.5/462 | 379/532 |
| Cold | Anchored | 32 | 13.24/37.97 | 22.65/53.36 | 5.20/18.88 | 4.00/13.52 | 606/698 | 179.5/629 | 413.5/870 |
| Cold | Dynamic | 64 | 14.05/33.18 | 21.00/52.52 | 6.43/23.89 | 4.00/12.75 | 608/799 | 192.5/481 | 335.5/960 |
| Cold | Any fallback¹ | 33 | 14.89/37.59 | 25.13/69.60 | 7.09/86.50 | 3.92/15.87 | 600/828 | 232/496 | 418/1209 |
| Cold | All | 128 | 13.67/32.50 | 20.26/49.12 | 5.73/21.69 | 3.66/12.63 | 598/766 | 178/495 | 368/896 |
| Warm | Static | 57 | 11.97/19.49 | 7.52/26.01 | 4.86/9.72 | 1.85/13.39 | 575/683 | 179/608 | 427/1105 |
| Warm | Anchored | 68 | 11.84/25.37 | 10.42/35.47 | 4.49/22.18 | 3.03/14.54 | 586.5/742 | 195.5/518 | 408.5/963 |
| Warm | Dynamic | 74 | 13.69/23.03 | 12.12/35.45 | 5.90/17.57 | 3.44/13.28 | 591/712 | 262.5/829 | 473.5/1561 |
| Warm | Any fallback¹ | 76 | 13.91/22.07 | 11.36/35.45 | 5.97/19.29 | 3.44/11.29 | 591/743 | 252/829 | 468.5/1618 |
| Warm | All | 199 | 12.48/21.85 | 9.59/34.81 | 5.00/19.21 | 2.48/13.39 | 584/718 | 208/708 | 445/1157 |

¹ Fallback is a subset, including alternate variants. The 100 ms targets were met at p95 here. Two individual cold, anchorless samples crossed 100 ms. Item 10210 took 141.456 ms to resolve Share and item 10216 took 102.308 ms to resolve Copy. No timed feedback exceeded 100 ms.

| Component | Cold · 128 | Warm · 199 |
| --- | ---: | ---: |
| Active profile on press | 0.34/1.36 | 0.32/1.51 |
| Owner selection | 1.66/5.96 | 0.96/6.81 |
| Source geometry | 1.25/5.66 | 0.48/2.10 |
| Local calibration | 2.10/9.83 | 0.01/0.02 |
| Control lookup, including accessibility queries | 1.61/10.75 | 0.94/10.23 |
| Share dispatch | 7.19/27.22 | 12.59/29.13 |
| Share to observed menu | 345/364 | 344/355 |
| Copy dispatch | 5.28/28.53 | 5.57/19.70 |
| All local control attempts per capture | 27.30/78.15 | 15.81/52.90 |
| Press to capture result | 785/1211 | 789/1371 |

**Lookup work.** All 89 static and 100 anchored hits avoided broad Share discovery. All static and 52 anchored hits also avoided broad media discovery. The other 48 anchored cases still had to establish the live owner. The 138 dynamic lookups include 66 abandoned anchors and 26 failed static matches. A second variant succeeded in seven static and eight anchored cases. No request used a stale tap to discover that a control moved. These are different workloads. The results do not imply that coordinates are always faster than a live selector.

**Recovery and scrolling.** The 49 mixed recovery requests had local median/p95 of 9.12/25.25 ms, using 29 dynamic and 20 static actions. The 32 cold and 32 warm requests in the recovered layout used static after two independent successes. Warm recovered lookup was 7.55/21.50 ms. The 48 scrolling requests used anchors at 12.03/39.95 ms. All 34 warm rows with an unavailable anchor fell back to dynamic at 21.00/43.53 ms. The 36 mixed-screen requests used five static, 20 anchored and 11 dynamic actions at 9.07/30.17 ms overall.

**Negative paths.** Of 126 separate API 29 regression captures, 43 stopped intentionally. Two first-lookup misses had local median/p95 8.81/12.40 ms and total 326.5/610 ms. The 32 with a warm first lookup had local 9.93/23.64 ms and total 448.5/3970 ms. Nine had no source lookup, total 388/3053 ms. Fifteen control attempts ended without dispatch. The one cold failure took 5.22 ms. The 14 warm failures took 8.14/23.54 ms. A stale clipboard timed out at 5,393 ms. Three absent Copy actions stopped at 3,944–3,970 ms. Waiting for a transition is separate from CPU time to locate a control.

**Physical phone.** The HMD’s 14 accepted captures, including repeated media and controlled transfers, split into five cold and nine warm control lookups. Cold feedback was 28.55/36.58 ms and local lookup 36.56/172.75 ms. Warm feedback was 10.86/23.02 ms and lookup 24.03/37.21 ms. The first real Instagram Reel exceeded 100 ms locally. With only five cold observations, this p95 is the maximum. The phone has no demonstrated 100 ms p95 guarantee. The three deliberate negative cases and one missing menu are recorded separately.

**Why the pressed state changed.** An earlier build missed the cold feedback target on the Android 10 emulator. Its 32-item cold series gave p95 feedback of 102.48 ms static, 139.93 ms anchored and 173.45 ms dynamic. Frame traces pointed to high renderer cost after issuing draw. An isolated experiment with five fresh processes per treatment measured 104.61/187.20 ms for scale plus whole-view alpha and 23.34/34.72 ms for scale alone. The final button keeps the 78% press scale, return animation and user opacity. Only the transient whole-view alpha change was removed.

### Before and after · API 35 TikTok fixture

The same x86_64 fixture device and first visible post were used for all eight-tap series. An additional eight taps repeated the old APK on the same boot of the isolated copy immediately before the upgrade. Each tap resulted in exactly one copied link. The new APK recorded one acceptance and seven active duplicates. These are repeated clicks on one synthetic item. There is no file claim.

| Boundary | n | First ms | Median ms | p95 ms |
| --- | ---: | ---: | ---: | ---: |
| 2.0.0 baseline · overlay tap → fresh link | 8 | 1432 | 1303.5 | 1794 |
| 2.0.0 same-boot repeat · tap → fresh link | 8 | 1425 | 1238 | 1425 |
| 2.1.0-dev · tap → fresh link | 8 | 583 | 803.5 | 1006 |
| 2.1.0-dev · tap → acquisition confirmation | 8 | 809 | 1121 | 1272 |

[Original paired measurements](verification/cr-013/comparison.csv) and [same-boot comparison](verification/cr-013/comparison-repeat.csv) use Android log timestamps from the same tap marker. That marker follows pressed feedback. The separate in-app acquisition metric starts earlier. The release did not expose comparable local, validation, confirmation and frame timings. The median time to a fresh link fell by 434.5 ms against the same-boot repeat. Eight observations are descriptive, with a p95 equal to the maximum. One PSS snapshot after the repeat was 19,346 KiB for the earlier build and 29,512 KiB for the integrated build. Load conditions and heap residency were uncontrolled.

The eight candidate runs had first-frame median/p95 21.69/34.01 ms and local Share 37.01/72.79 ms. Copy took 38.03/150.15 ms including every attempt, above the target. Three temporary candidates changed before activation. All three were discarded without a tap, and each corresponding request made exactly one actual Copy. The CSV includes those costs.

### API 35 emulator · additional workloads

Two virtual CPUs. These series used the software renderer. **Local Share and Copy include all discarded attempts before dispatch.** Each row is separate. A settled viewer gets two extra seconds before pressing. The confirmed feed series independently checks the expected fixture title and caption before every press. These preparations precede feedback timing.

| Workload | n | Source method | Feedback | Local Share | Local Copy | Acquisition | Total to result | Discarded Copy attempts |
| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Viewer warm | 32 | 32 static | 10.04/30.47 | 42.52/113.34 | 61.99/126.34 | 1085.5/1353 | 1242/1431 | 15 |
| Viewer cold | 32 | 32 static | 24.90/53.21 | 25.29/72.66 | 48.16/135.61 | 1025/1332 | 1230.5/1521 | 8 |
| Viewer settled | 32 | 28 static, 4 dynamic | 9.88/34.15 | 36.01/97.66 | 33.90/114.32 | 986/1207 | 1120/1308 | 6 |
| TikTok fixture warm | 32 | 32 dynamic | 28.83/57.70 | 53.59/117.03 | 45.76/123.38 | 1135/1478 | 1179.5/1506 | 11 |
| TikTok cold, initial | 3 | 3 dynamic | 17.24/34.83 | 17.61/20.94 | 22.38/116.48 | 1218.5/1522, n=2 | 1096/1696 | 1 |
| TikTok cold, confirmed | 32 | 32 dynamic | 17.76/32.89 | 39.94/57.43 | 28.39/58.36 | 978.5/1207 | 1109.5/1346 | 7 |

All 96 viewer items produced their expected new images. Median/p95 measured transfer was 154/349, 267.5/417 and 243/315 ms respectively. All 67 synthetic TikTok presses reached the intended Share and Copy exactly once. The warm series had one acceptance and 31 active duplicates. Restarting the process before each cold press interrupted the same offline work. Each accepted new request reused row 3000. There is no real TikTok transfer in these timings.

**One unexpected stop.** The third initial cold press lost the selected feed item during the post-copy check. The capture ended with `media_changed` at 985 ms and zero submissions. The original item was still present on later inspection. The system clipboard overlay appeared around that time, but that observation alone cannot establish causation. The initial driver stopped on the failure. All 32 independent, source-confirmed cold trials passed. Neither series injects a result into the app. The production path still stops on lost identity in this feed.

Each discarded Copy candidate had zero dispatch cost. The cost of checking it is included. In the source-confirmed feed run Android marked 570 of 1,170 rendered fixture frames as janky, with a 95th percentile of 85 ms. This is context for the emulator load. It does not establish a cause for any particular slow attempt.

### Android 15 graphics and method comparison

Rebooting the same offline image with two virtual CPUs and the Intel Iris Xe OpenGL renderer replaced SwiftShader. The signed APK, display, density, fixture and imported definition stayed unchanged. These were sequential trials. Load, process warm-up and the app’s adaptive choices can also affect costs.

| Workload | n | Executed Share methods | Feedback | Local Share | Local Copy | Acquisition | Total to result |
| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: |
| Viewer warm | 32 | 32 dynamic | 10.80/20.31 | 15.13/34.72 | 9.34/22.81 | 791/846 | 827.5/909 |
| Viewer after reset | 32 | 9 static, 23 dynamic | 10.95/21.95 | 18.03/33.45 | 9.18/35.77 | 794/940 | 837.5/986 |
| Viewer cold | 32 | 26 static, 6 dynamic | 20.39/35.03 | 25.20/52.75 | 9.87/31.21 | 766.5/832 | 867/937 |
| TikTok fixture warm | 32 | 32 dynamic | 12.17/21.91 | 17.69/51.02 | 6.76/24.45 | 790.5/902 | 806/921 |
| TikTok fixture cold | 32 | 32 dynamic | 12.69/28.08 | 19.27/26.87 | 10.87/22.09 | 784.5/860 | 871/984 |

The warm gallery series produced 32 new images. After **Reset this screen**, items 13300 and 13301 required live selection with zero probes. These two separate calibration saves are outside the table. Item 13302 then used one probe. The following 32 captures starting at 13302 saved 32 fresh items. The nine static hits needed one candidate and no broad control or media lookup each. Their local median/p95 was 19.98/63.17 ms including 2.99/18.59 ms validation. The 23 dynamic lookups were 17.04/32.50 ms including 5.02/13.36 ms validation. The choice returned to live selection on unchanged geometry. All three groups are descriptive. The first two viewer series had transfer medians/p95 of 103.5/142 and 101/160 ms.

All 32 process-cold viewer saves also passed, including 26 static hits with no broad control or owner lookup and six dynamic selections. Their local Share times were 25.20/52.75 and 25.97/49.81 ms respectively, with validation at 3.54/10.86 and 3.51/9.42 ms. Overall transfer was 108/241 ms. Android 15 produced 199 new gallery files across all the software and hardware graphics runs, including five portability items. Their 3,889,079 bytes were read again on the device and each digest matched.

Both TikTok series kept the same live strategy as on SwiftShader and verified each source click. The 32 warm presses had one acceptance and 31 active duplicates. All 32 cold presses used the original short preparation without the extra title check and reused interrupted row 3000. The warm comparison is the clearer view of renderer sensitivity because neither series changed strategy. It does not isolate the GPU as the only cause.

### Registry size, memory and CPU

The isolated [RegistryBench](../tests/fixtures/RegistryBench/src/ScaleProbe.java) instrumented the unchanged application. Extra packages had two verified screens each. Each row includes 31 measured registry constructions after warm-up, one Android cold activity launch and 33 normal source captures. A hundred cached recognitions per iteration were averaged for the hot-path sample. [Scaling data](verification/cr-013/scaling.json) preserve the raw totals.

| Additional profiles | Registry init µs | Uncached recognition µs | Active choice µs | Cached recognition ns | Launch ms | Press profile ms | Local Share ms |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 0 | 94/193 | 664/2010 | 211/858 | 2085/9382 | 1126 | 0.34/1.33 | 10.13/29.61 |
| 10 | 86/236 | 485/1131 | 247/682 | 2210/6303 | 813 | 0.29/1.62 | 12.31/32.33 |
| 100 | 1796/7044 | 1473/3598 | 1077/6663 | 2238/9873 | 2362 | 0.33/1.83 | 12.62/32.95 |

| Additional profiles | PSS before → after KiB | Idle CPU ms / wall s | Target scans during idle | Capture CPU ms / wall s | Mean CPU ms per item | Feedback ms |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 0 | 43,109 → 80,146 | 0 / 8.16 | 0 | 15,970 / 101.59 | 483.9 | 12.90/21.77 |
| 10 | 32,284 → 34,358 | 10 / 8.16 | 0 | 16,820 / 102.89 | 509.7 | 12.04/19.25 |
| 100 | 40,247 → 49,677 | 10 / 8.19 | 0 | 17,530 / 105.73 | 531.2 | 13.83/35.09 |

Process CPU comes from user and system ticks over the complete batch, including file transfer. PSS is a pair of samples. Cold initialization includes building the lightweight index, which cost more at 100. The three launches and memory snapshots do not establish a trend. Recognition loaded one active detail and zero other profiles. Subsequent presses made zero extra detail reads. All 99 used dynamic lookup for this layout and the shared-image resolver. Other source extraction paths are selected lazily in the code. There is no separate resolver allocation counter.

All 99 jobs produced different PNGs with the expected dimensions, colors and byte counts. In one case, 11008, the Android provider-open marker was absent. Job 4475 logged a single completed transfer and the file was independently re-read and decoded at 771×812, 19,798 bytes. The exact provider-open count remains unknown for that sample. Three additional fresh items under the same zero-extra-profile condition each had one read and one file. They are excluded from these timings.

## Remaining verification limits

The [tracker](../DEVELOPMENT_GOAL.md) records the completed CR-013 scope and recovery checkpoints. The sole CR-013 entry has been removed from the [pending list](../PENDING_CHANGES.md) after completing the staged work and recording the limits. CR-008 remains closed. Existing independent [blocked items](../BLOCKED_ITEMS.md) are unchanged.

- **Blocked by hardware.** A second physical manufacturer was unavailable. Export from the physical HMD to Android 10 and 15 emulators passed. No phone-to-phone result is claimed.
- **Implemented but not verified on every source screen.** See the inventory and HMD table. In particular, fixtures cannot prove every live Story, full-screen image, rotating playlist or returned sheet. The physical process-stop retest required manual Accessibility recovery. A separate full reboot passed on the HMD with the Story fix, and on both emulators. No real fourth service is certified by the controlled application test.
- **Observed reliability and timing limits.** The initial controlled captures had no wrong-target marker or duplicate admission. The later negative tests found an incorrect Reel submission and early or covered Copy activations. The [menu archive](verification/cr-013/menu/README.md) retains those failures and the corrected results. There was one unexpected feed stop after Copy, one post-boot driver tap without a capture record, one missing provider-read marker with a verified file and two deliberate timeout scenarios. Some p95 values exceeded 100 ms. The results do not prove a latency bound or detection guarantee on all devices.
- **Resolver boundary.** A valid link, a successful Share transition or a saved selector does not prove an accessible file. New media protocols or services with no installed resolver require a code change. The public Instagram Story extraction limitation remains separate from selecting the correct Story tab.
