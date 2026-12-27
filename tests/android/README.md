# Android verification for CR-013 and CR-014

The [implementation report](../../docs/CR-013-REPORT.md) separates physical phone observations, UI journeys on the signed app, and test-only instrumentation. Run from the repository root in PowerShell. Use a dedicated offline Android 10 emulator, 720 × 1280 at 320 dpi with English labels, three buttons, a functional keyboard and DocumentsUI open to Downloads. Close any first-use dialogs. For portability, also use a clean Android 15 emulator. The test driver requires a named emulator and checks `ro.kernel.qemu`.

**Keep the built-in fixtures off personal devices.** The TikTok, Instagram, RedNote and Facebook fixtures use the original application IDs. A controlled gallery is a separate APK with its own ID. Some tests deliberately force-stop the downloader, replace test data, interrupt the test app, change emulator display settings or remove a file the test just created. Use new run names and fresh item numbers for repeat runs. Never use a previous result directory to infer that a later test passed.

## Scroll as soon as Copy finishes

Use a disposable offline emulator with the signed downloader and the fixtures described below. Use a fresh item range and run name for each pass. The first commands use synthetic links and check the selected action, original link and job count. The gallery command also verifies the saved images. With both scroll flags the fixture shows B after Share opens and C as soon as it copies. The original selection A is the only valid result. Omit either flag to isolate that part of the timing.

```powershell
python -B tests/android/public_sources.py $serial --mode viewer --scroll-before-copy --scroll-after-copy --first 330080001
python -B tests/android/public_sources.py $serial --mode feed --scroll-before-copy --scroll-after-copy --first 330090001
python -B tests/android/public_sources.py $serial --mode viewerWrong --scroll-before-copy --scroll-after-copy --first 330100001
python -B tests/android/public_sources.py $serial --mode feedWrong --scroll-before-copy --scroll-after-copy --first 330110001
python -B tests/android/public_sources.py $serial --only Kwai --mode copyChannel --scroll-before-copy --scroll-after-copy --first 330120001
python -B tests/android/public_sources.py $serial --only Kwai --mode copyChannelWrong --scroll-before-copy --scroll-after-copy --first 330130001
python -B tests/android/builtins.py $serial --run scroll-builtins
python -B tests/android/builtins.py $serial --reel-return --run scroll-reels
python -B tests/android/facebook.py $serial --run scroll-facebook --first 7559000
python -B tests/android/notes.py $serial --run scroll-notes --first 7579000
python -B -X utf8 tests/android/automatic_profiles.py $serial --first 41600 --run scroll-gallery --only scroll
```

Enable the optional Kwai draft in **Settings → Applications** on the emulator before running all twelve public windows. The offline fixtures share a label. Check the package `com.kwai.video` on its details page. For the gallery command, install the settings companion and a freshly named gallery and set `MD_FIXTURE_PACKAGE` and `MD_FIXTURE_LABEL` as described in the automatic profile setup. Reserve a new gallery package for each full registration test. The gallery replaces the selected image inside its Copy callback. The test decodes the original file and checks the independently chosen dimensions and pixels for eight items. Wrong links before or after Copy and a multi-item payload must produce no file or job.

## Calibration guide

Use an isolated Android 10 emulator in portrait with English labels and a fresh install of Media Downloader. Supply the number of installed, enabled download sources independently. With the four offline source fixtures installed, run `python -B tests/android/calibration_guide.py emulator-5554 --apps 4 --fresh`. Replace the serial with your emulator's ID. For an empty install use `--apps 0 --fresh`. On a replay from **Settings → Detection → View calibration guide** omit `--fresh`. Add `--enabled` if the service is already on. The script checks navigation, available actions, the app count, cancellation and the destination after exit. It never grants permission or starts a scan.

For the display check, verify that the step survives rotation, scroll to read the tips with large text, and check that both permission choices can be reached. In Detection, clear the selection, select one app, cancel its reset, re-open the page and verify the selection is retained. Before trying a real scan, make sure only controlled fixtures are selected.

## CR-014 automatic profiles

### Changed Share buttons

Build and install the four source window fixtures on an isolated, offline Android 10 emulator. Use a fresh test data set for the downloader. Run these commands from the project root. Each folder must be new.

```powershell
python -B tests/android/share_buttons.py $serial --first 17800 --run flex-final29
python -B tests/android/share_buttons.py $serial --first 7840000 --run flex-shared29 --other-sources
python -B tests/android/share_buttons.py $serial --first 7920000 --run flex-reel29 --reels
```

The first driver verifies 19 paged-feed cases. These include a Like control using the same ID, a relocated action, changing counts, an icon, an action label, a tooltip, an ambiguous control, a destination and a publishing action. The second driver uses Facebook and RedNote to replace an ID and force a restart. It checks the selected Instagram column independently before the press and rejects a generic action in that row. The third sequence moves the Instagram Reel button and changes its ID while Save inherits Share’s old ID and position. All three sequences check one intake or a deliberate stop. These fixtures expose synthetic URLs and cannot establish an online file transfer.

For the file check, install a separately named gallery that has no integration or prior downloads. Set `MD_FIXTURE_PACKAGE` and `MD_FIXTURE_LABEL` to that APK's package and display name. Run `python -B tests/android/automatic_profiles.py $serial --first 31100 --run cr014-replacements-e29 --only recovery`. The driver registers a Minimal profile, learns a fixed button, rejects an Archive substitution, learns a new ID at a new position, restarts the downloader and verifies static reuse without discovery. It rejects a second Archive substitution. The next steps exercise More → Share → Copy, a restart, Share → Via → Copy, a return to the direct toolbar and another restart. Check the exported primary role, method and ID. The driver removes the integration and checks all 13 PNGs again.

### Profile acceptance

Run `python -B tests/android/verify_automatic.py` to verify the [original archive](../../docs/verification/cr-014) offline. Its optional `--apk` argument requires the original `b1a31361` binary. Run `python -B tests/android/verify_phone.py` for the [HMD follow-up](../../docs/CR-014-PHONE.md). Only supply `--apk` and `--sources` with that follow-up binary and its matching source tree. Both checkers read saved records. They cannot repeat a device action or decode a file that is no longer present.

The installed update used the three Share suites above, the 48-case RedNote suite below and `automatic_profiles.py` with `--only receiver`, `--only recovery` and `--only collision`, 105 cases in total. Use separate fresh galleries for receiver and recovery because the receiver test deliberately leaves a file. Install the competing receiver only for the last check. A fresh wrong item must reach the correct destination exactly once with no accepted job. If the destination disappears before dispatch, compare the local time of every attempt, including ones that sent no click.

For live checks, record the expected item before pressing the overlay. Compare the visible selection after the action, the job and the downloaded content separately. For a duplicate, require no new file and zero transferred bytes. For a zoomed photo, compare the same slide and its bounds after the early return signal and after the UI settles. Keep identifiers, raw logs and screenshots out of the shareable report.

Use the offline emulator preparation below. The driver reads the emulator's clock just before each request and restricts logcat to events since that timestamp. This keeps the timing run independent of the volume of older test logs. It never clears device logs. Start with no registered profile and no output files for the new gallery package. Build the signed downloader **once**. Use the identical file on both emulators. The test companion contains a settings inspector for Media Downloader and Android DocumentsUI. It does not supply coordinates, media identity or controls to the application. The gallery is a separate APK. Its source item is chosen by the driver before Share. The expected dimensions and two pixel colors are derived independently in `gallery.py`.

Run these commands in the repository root after setting `$adb` and `$serial` for an isolated API 29 emulator. Check the device name and offline state before installing any test APK. Use Python 3.10+ with Pillow, assertions enabled and no optimizer. Keep DocumentsUI in Downloads. Use the same gallery build in the second environment.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.arden.photos'
$env:MD_FIXTURE_LABEL = 'Arden Photos'
.\tests\fixtures\PostWindowCheck\build.ps1
$companion = '.\tests\fixtures\PostWindowCheck\build\MediaDownloader.apk'
& $adb -s $serial install -t -r $companion
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
$gallery = '.\build\arden-proof.apk'
Copy-Item -LiteralPath .\tests\fixtures\PrismGallery\build\release\base-aligned-debugSigned.apk -Destination $gallery
& $adb -s $serial install $gallery
python -B -X utf8 tests/android/automatic_profiles.py $serial --first 31000 --run cr014-arden29
```

The driver checks package isolation, registration, process restarts, phase-specific failures, corrected and rolled-back layouts, signed install identity, supplied controls, semantic Complete imports, exclusions, changed media, ambiguous controls, delayed menus, supported navigation and independently verified files. It uses an ordinary button press for each item. It also reads back each exported JSON document, including Android's numbered filenames.

For a second gallery, run the following sequence **before** installing that gallery.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.axis.frames'
$env:MD_FIXTURE_LABEL = 'Axis Frames'
python -B -X utf8 tests/android/automatic_profiles.py $serial --first 31200 --run cr014-axis29 --only absent
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
& $adb -s $serial install .\tests\fixtures\PrismGallery\build\release\base-aligned-debugSigned.apk
python -B -X utf8 tests/android/automatic_profiles.py $serial --first 31200 --run cr014-axis29 --only roundtrips
```

This pair covers a missing package, its later installation, eligibility in Detection, two pre-download round trips, on-demand discovery of omitted screens and retention after removal.

Run the full semantic Complete example on a gallery with no active integration. The recorded run used Acorn Canvas with an unused range of items. Only the example's name and package are changed. The three declared workflows retain their media kinds and dynamic controls. A fourth screen is discovered, used again after a restart and exported outside the original scope.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.acorn.canvas'
$env:MD_FIXTURE_LABEL = 'Acorn Canvas'
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
& $adb -s $serial install -r .\tests\fixtures\PrismGallery\build\release\base-aligned-debugSigned.apk
python -B -X utf8 tests/android/automatic_profiles.py $serial --first 31300 --run cr014-scope-c29 --only complete
```

For Android 15, restore the **Arden** environment variables, set `$receiver` to the second emulator and prepare the same permissions on the unchanged downloader. Start without an existing integration for Arden.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.arden.photos'
$env:MD_FIXTURE_LABEL = 'Arden Photos'
& $adb -s $receiver install -t -r $companion
& $adb -s $receiver install $gallery
python -B -X utf8 tests/android/automatic_profiles.py $receiver --first 35000 --run cr014-arden35 --receive build/cr014-arden29/learned.json
python -B -X utf8 tests/android/profile_evidence.py cr014-arden29 cr014-axis29 cr014-scope-c29 cr014-arden35 --require-portability
```

For portable import, the observer checks the **Verification required**, **Needs observation** and pending revision rows independently of the instructional text. The two first local viewer items must use zero saved probes. A second process then has to reuse the newly confirmed position. If the first post-restart window reports a different layout, the driver requires a zero-probe live lookup there and one additional independently matched item at the original compatible position. Reserve item `first + 10` for that case. The data checker compares the process change, dispatch, observed reason, probes and actual reuse.

To repeat the delayed Android destination case on Android 10, use a separate installed gallery with no active integration. Set the gallery environment variables to its package and label. Run `python -B -X utf8 tests/android/routes.py $serial --run cr014-destination --first 41200 --only MORE_SHARE_RECEIVE --receiver-samples 12`. The route first checks a missing intermediate action. The eleven wrong IDs must never queue. Only the final correct item may reach intake. Every handoff must use the current destination once, with no Copy substitution. Device timing determines the actual number of rechecks. The host test separately verifies the finite bound and the manual fallback conditions.

The automatic profile driver supports `--only receiver` on a fresh Minimal integration. It verifies a wrong then a correct Android destination request. Run `--only collision` in a separate directory after adding the same-label test receiver described below. An ambiguous choice must retain manual selection and create no job. Both cases require the isolated Android 10 emulator.

The summary command checks identical APK hashes, before/after signer and installation records, one capture per press, the count and identity of each provider action, distinct accepted jobs, completed transfers, bytes, independently derived filenames and item-specific dimensions. It refuses orphan logs, missing captures, duplicated test items and reused file hashes. `--require-portability` also compares the exported and imported bytes, source package and Android versions. It checks that the recipient independently learned fixed and moving methods. The device driver separately decodes the files and verifies the pixels and hashes. Keep the raw emulator logs in the ignored build directory. Publish only the controlled fixture summary. See the [report](../../docs/CR-014-REPORT.md).

For the locale and navigation matrix, use an existing verified gallery on the offline Android 10 emulator. Start from US English and three-button navigation. Use Android Settings to make Arabic (Jordan) primary. Run `python -B -X utf8 tests/android/automatic_profiles.py $serial --run cr014-rtl-c29 --first 32800 --only configuration`. With the same integration and no reset, repeat for Arabic with gestures, English with gestures and English with three-button navigation. Use run names `cr014-rtl-gesture-c29`, `cr014-en-gesture-c29`, `cr014-en-c29` and starting items 32830, 32840 and 32860. Wait for both the navigation setting and the reported usable area to settle. At 720 × 1280 and 320 dpi the test image reported 1248 × 720 for gestures and 1184 × 720 for buttons. The archived `cr014-nav-change-c29` run (32820–32828) crossed the two areas and is kept separately. Check `am get-config` and `settings get secure navigation_mode` from each device record. The driver checks nine new items per configuration, including reordered controls and scrolled content, and compares device settings before and after each set. It restarts only the test gallery.

For timing, pass `--series 30` with a **new run directory and unused item range** to the automatic profile driver on an already verified gallery. It measures separate processes, warm viewer and alternate scrolling feed positions. Each timing press leaves the device alone for 2.5 seconds before polling the log. Timing comes from the app itself. This observation delay is inside the existing test deadline and leaves all app deadlines unchanged. Use `measurements.py` on the output directories for all individual steps including failed lookups. Setup, document picking, launcher interactions and manual device changes are outside the press timer. Menu detection and registry selection overlap the local targeting timer. Do not add them together.

In a compact feed the first picture may shrink below the minimum media height even though its row is large enough to hold another item. `verify_narrow_share` requires a successful selector probe and no Share discovery for every dispatched static or anchored step. Only a compact feed case with live evidence of two indexed pictures may also do one short recheck for a differently named media owner. The report counts these in `compactFeedOwnerRechecks` and retains the walk, validation and local times. A viewer or full-size row cannot use that exception.

To verify scaling as well as timing, install RegistryBench as described below. Set the fixture variables to a verified gallery on the emulator. Reserve 300 unused items and an empty run directory. Run `python -B -X utf8 tests/android/scaling.py $serial --proof --run cr014-scale-c29 --first 33400 --samples 33` followed by `python -B -X utf8 tests/android/profile_evidence.py cr014-scale-c29 --output scale-check.json`. This repeats the gallery isolation, signed APK and file checks around 0, 10 and 100 additional registrations. Each set has its own timing summary. Index size includes earlier integrations. The bench restores the registry to zero synthetic entries afterward.

For the separate Android 15 comparison at 100 extra registrations, use the same gallery as the preceding scaling run, with 30 unused items. This driver waits for the system preview to close before changing items. It delays the first log read by 2.5 seconds. Neither step alters download timing inside the app. The test companion and RegistryBench must still be installed.

```powershell
@'
import sys
sys.path.insert(0, 'tests/android')
from automatic_profiles import Profiles, checked, independent, config, record, identity
from scaling import instrument

d = Profiles(sys.argv[1], 'cr014-scale-paced-c35')
assert __debug__ and not (d.directory / 'results.jsonl').exists()
assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
independent()
record(d, 'before', identity(d))
record(d, 'device', config(d))
try:
    record(d, 'paced-registry', instrument(d, 100))
    for item in range(39100, 39130):
        log = d.case(item, 'normal', observe_after=2.5)
        assert 'reads=0' in log
finally:
    instrument(d, 0)
checked(d)
'@ | python -B -X utf8 - $serial
if ($LASTEXITCODE) { throw 'Check the spaced run before continuing' }
python -B -X utf8 tests/android/profile_evidence.py cr014-scale-paced-c35 --output spaced.json
```

For an independent check of method selection, begin with an empty Minimal integration. Record three distinct viewer items, then three distinct feed items, moving the second row. Keep the original file hashes and package identity. In a second directory run the timing series on that integration without a reset or an intervening press. Pass both run names to `profile_evidence.py`, followed by `--replay-policy PRIMER SERIES` using those names. The optional replay is limited to this controlled pair with one consistent layout per screen and no failed probes. It checks each decision against the preceding measured costs, starting with two independent live observations. It records method changes and the cost history that informed them.

## Offline evidence check

Run `python -B tests/android/evidence_selftest.py` for a negative control on the [menu archive](../../docs/verification/cr-013/menu/README.md). It first validates unmodified records, alters one value at a time in memory and requires the verifier to reject it. It checks the original records again at the end. The cases include wrong media selection, extra Copy actions, impossible learning, job acceptance, process reuse, read counts, interrupted timings and mismatched image properties.

Run `python -B tests/android/verify_evidence.py --apk MediaDownloader.apk` against the signed [v2.1.0 release](../../docs/releases/v2.1.0.md) or any of the ten recorded 2.1.0-dev builds. The release and final development APK contain the same executable code. Only the latter was used in the full emulator series. The hash selects the matching APK label. The checker validates the [initial](../../docs/verification/cr-013/README.md), [first Story](../../docs/verification/cr-013/followup/README.md) and [menu and Reel](../../docs/verification/cr-013/menu/README.md) evidence separately. Omit the optional APK to check the recorded evidence independently of a later build. This checks the joined request and control records, validation-inclusive costs, timing populations, A–E and portable image identities and the physical file inventory. It requires only the Python standard library. Reproducing UI behavior or decoding media again requires the Android tests below.

### Verify an unsupported source link

With the test gallery's Single item screen registered and a free test item, use the `resolver` case to check a valid web link outside the active resolver. The gallery must show one Share and one Copy for the requested item. The payload must be fresh and the app must report `resolver_required` without a job or a file.

```powershell
python -B -u -X utf8 tests/android/regressions.py $serial resolver --run unsupported-link --first 39801
```

### Reread saved gallery files

Run [reread_gallery.py](reread_gallery.py) **before closing the offline emulator**. Supply a run containing the current installation's `before.json`, then the gallery package and run labels with saved PNGs. You can repeat `--gallery` for a second package. Choose runs with unique items. This call reads the files and prints the counts and digest. It does not operate the overlay or start transfers.

```powershell
python -B -X utf8 tests/android/reread_gallery.py $serial delivery-import29 `
    --gallery org.alder.photobook delivery-import29 delivery-scale29 delivery-settled29 `
    --gallery org.birch.collection delivery-anchor29 delivery-dynamic29 delivery-mixed29 delivery-recovery29
```

Substitute the actual run labels. The driver regenerates each expected name from the test source and item, compares the PNG size and two known colors against the independent item, then compares filename, dimensions, bytes and SHA-256 with the first read. `contentSHA256` covers those values in ascending item order. Testing an older set after an in-place update uses the **current** installation record and the **older** run labels. The archived checks use separate digests for the previous and revised APK sets.

## Build and prepare

Use the JDK, SDK 35, Android build tools and signer configured in [build.ps1](../../build.ps1). The automated Java suite uses JDK 21 for these checks. `test.ps1` isolates DNS for the synthetic `PublicMediaWithoutDetailsTest` JVM through a test-only hosts file in the generated class directory. Other groups retain their normal loopback servers. The UI tests also need Python 3 and Pillow. The scripts accept Pillow from a virtual environment or `build/fixture-tools`. Install it there with `python -m pip install --target build/fixture-tools Pillow` if needed. Substitute the actual emulator serial.

```powershell
$adb = 'D:\Random\AndroidSdk\platform-tools\adb.exe'
$serial = 'emulator-5566'
& $adb -s $serial shell getprop ro.kernel.qemu
.\test.ps1
.\build.ps1
Get-FileHash .\MediaDownloader.apk -Algorithm SHA256
& $adb -s $serial install -r .\MediaDownloader.apk
```

Open Media Downloader once. Choose **Later** on a fresh installation and enable the overlay and Accessibility service. Allow notifications. For tests that force-stop the app, Media Downloader must be the only enabled service in this emulator. Android may withdraw that permission on force-stop. The restart helper restores only the saved single-service setting. The gallery and the downloader must be allowed to show their launcher activities.

```powershell
foreach ($fixture in 'TikTokPostChangeFixture','InstagramColumnsFixture','RedNoteWindowFixture') {
    & ".\tests\fixtures\$fixture\build.ps1"
    & $adb -s $serial install -t -r ".\tests\fixtures\$fixture\build\release\base-aligned-debugSigned.apk"
}
python -X utf8 tests/android/builtins.py $serial --run social
python -X utf8 tests/android/builtins.py $serial --story-tiles --arabic-story --run story-rtl
python -X utf8 tests/android/builtins.py $serial --story-tiles --run story-english
python -X utf8 tests/android/builtins.py $serial --single-copy --run single-copy
python -X utf8 tests/android/builtins.py $serial --single-copy --arabic-story --run single-copy-rtl
python -X utf8 tests/android/builtins.py $serial --panel-copy --run panel-copy
python -X utf8 tests/android/builtins.py $serial --panel-copy --arabic-story --run panel-copy-rtl
python -X utf8 tests/android/builtins.py $serial --reel-identity --run reel-identity
python -X utf8 tests/android/builtins.py $serial --reel-return --run reel-return
python -X utf8 tests/android/builtins.py $serial --scroll-column --run home-scroll
python -X utf8 tests/android/notes.py $serial --run notes --first 1400
```

The Arabic run changes the **test application** to show a right-to-left menu with Arabic Share and Copy labels. Share appears at the left and Copy at the right. The source records where the Share control was clicked and flags an incorrectly mirrored Copy tile. The English repeat restores the original arrangement. Neither command changes the system language. The system-wide Arabic and navigation checks are separate.

Each 13-case Story run includes a direct tile with its own caption, a caption as the only label, an expanding caption, a briefly overlapping neighbor, a permanent cover, partial covers, clipping and two matching buttons. The driver waits for any previous system clipboard preview to leave before triggering the next mirrored case. The fixture records click order independently of the downloader. A moving tile must settle before Copy. Unsafe cases must produce zero Copy activations. The separate single-label cases use a directly named clickable control with a resource ID. They compare a temporary overlap with persistent full and partial covers. The panel cases remove the action’s resource ID and retain only its parent’s ID. These four cases also include competing Copy actions.

The RedNote transition cases require acquisition before the fixture's Close event and before its source becomes interactive again. Check feed and detail with immediate, delayed and changed-post copies. A fresh clipboard result can take longer than 1,100 ms. Each retained sheet must close once. Search cases wait for any prior clipboard preview to disappear before the tap.

The older evidence checker uses the original 41 ordered cases in `CR013_VIEWS`. The HMD follow-up checker uses the 48 in `CR014_VIEWS`. Preserve the order and expected outcomes of each archived set because the fixture derives item numbers from that order.

The 51 current RedNote cases include `zoom_sticker`, where an empty sticker slot leaves the photo reachable, and its `action`, `badge`, `label` and `inset` variants. Each obstructed variant must stop after one reveal. `zoom_late` temporarily removes the title during collapse. A changing title in `zoom_changed` or `zoom_late_changed` must not block the original link or reopen a changed view. `wide` and `wide_shift` need identifiable Share actions in different positions. `wide_missing` must cause no action. The three `*_scroll_after_copy` cases send a scroll event while the same title and account remain visible. Require the original acquisition and no automatic Back or zoom restoration on the newly scrolled screen.

The Home scroll test swipes only the scrollable column of the offline fixture. It checks which media bounds contain the downloader before each press and compares the fixture's own Share and Copy events on the first, second and first posts.

The four `--reel-return` cases hide the selected Reel behind a retained sheet. All require one click, one copy and one dismissal. A copied link for A must be acquired before the sheet closes whether A returns, B replaces it, or the viewer stays hidden. Copying B when A was selected must fail even when A returns. The driver checks the order of events logged independently by the fixture and the downloader. The release APK has no test-only event hooks.

The `--reel-identity` cases check the visible fixture caption before pressing the overlay. They include two independently identifiable media items, a hidden creator, a creator below the status bar, an unrelated description, conflicting text and description, a replacement action and a sheet that stays open. The two identity fields must agree when both carry media IDs. A reused or active download result can establish correct acquisition only. It cannot establish a fresh transfer.

On Android 15 the RedNote fixture applies the system bar and cutout insets to the source content. To reproduce the obstructed variant, start its MainActivity with `--es mode feed --ei post 1730 --ez raw_window true` on the 1080 × 2400 API 35 fixture. Check that the Share center is behind the status bar before testing rejection. The RedNote fixture includes a 1.4-second clipboard delay and a return where the original window is noninteractive for 380 ms. In all these tests the app under test must select every source action itself.

These fixtures expose test identities, record action selection and copy synthetic links. Successful capture and queue acceptance do not prove remote media availability. For discovery-only coverage, install the corresponding isolated MixedShareFixture, ChangingShareFixture and CrashScanFixture packages in turn, then use **Detection** on the test device. Check that discovery never enables downloads.

## Public source windows

Use a disposable emulator with no signed-in accounts. Start with the signed local APK, Accessibility enabled for Media Downloader and the setup guide dismissed. Keep this test separate from live links. Twelve permission-free fixtures exercise the eleven public-source profiles and YouTube. They use the source package names, so pick a system image without those apps. The script checks the emulator flag, offline state, package marker and Android test-only flag. Do not install these windows on a phone or replace a real application with a test package.

Use `--only 9GAG` for the 20 viewer and feed checks. Include the same option on cleanup. For Reddit comment photos, separately send a public picture reply through Android Share on an online test device. Compare the saved file's dimensions, decoded pixels and clean comment link against the original. Repeat with a text-only reply under a media post and check that no file is saved.

Run the following in PowerShell from the repository root on a dedicated **offline** Android 10 AVD with English system labels. Set `$serial` to its emulator serial. The first pass used a 720 × 1280 display at 320 dpi. Use a different nine-digit start value for each run.

```powershell
$serial = 'emulator-5574'
& .\test.ps1
& .\build.ps1
$windows = & .\tests\fixtures\PublicSourceWindow\build.ps1
$release = ($windows | Where-Object { $_ -like 'Fixture directory *' } | Select-Object -Last 1).Substring(18)
& python -B .\tests\android\public_sources.py $serial --release $release --first 130000001
& python -B .\tests\android\public_sources.py $serial --cleanup
```

The test assumes the current APK is installed. Use `--only Threads` or `--mode feedMixed` to narrow a repeat. The full run includes **Open share menu** in the viewer and feed, selected and unselected Spotlight tabs, and Shorts and Posts on YouTube. The driver opens controlled posts, scrolls where required and taps the downloader arrow. The app discovers Share and Copy on its own. The fixture logs the actual item opened and copied. The driver checks the selected screen, commands, job count and expected rejections. The cases cover fresh items, changed IDs and locations, multiple controls, mixed text and icon rows, tall photos, extra menu steps, the Android chooser, Arabic and Chinese labels, incomplete context and deliberately incorrect URLs. The Threads `feedSplit` cases separate header, media and actions into sibling rows. The X `feedMarker` cases expose a Share glyph beneath a clickable parent inside a marked post. The Reddit `feedFooter` cases include an unlabeled glyph and a negative check with an incompatible action. Use `--only Threads Reddit YouTube X Spotlight` for the five-source subset. Results are under `build/public-source-results` unless `--out` is supplied. Synthetic URLs enter the offline queue. Discard the test session before reconnecting to a network.

The Reddit modes `pager`, `pagerHidden` and `pagerAmbiguous` exercise the full-screen toolbar with a long decoration branch. On Android 10 and Android 15, `replyMenu`, `replyGif`, `replyCancelled` and `replyText` open the system chooser. The fixture's instrumentation keeps Accessibility active and selects only the verified Media Downloader tile for its own test link. The picture and GIF cases should log `source=reddit_comment_picture`. A second delivery of the independent expected link must return the same active job. A cancelled selection and a text reply must never inherit an attachment. The driver waits for both receipts because the background receiver can finish without drawing a frame. Shell UI dumps can suppress the service and invalidate a handoff. Keep these tests on a disposable offline emulator and discard the session before enabling networking.

Threads `feedSplitIcon` exposes one Copy action with a nested icon during opening. Check one Copy and the intended job. `feedSplitIconStuck` keeps the icon clipped through the two permitted live rechecks. `feedSplitIconDuplicate` exposes two separate actions. Neither negative case may click Copy or create a job.

### Offline browser recovery

Build Media Downloader first. Use a disposable offline emulator with a fresh test package. The companion runs the standalone Java tests during its build, verifies the production DEX against the APK and includes a separate test DEX. It has no Internet permission. The fixture returns controlled responses to the real download service and checks the saved MediaStore files and request counts. FFmpeg or Python with `imageio_ffmpeg` is required on the host.

```powershell
# Use the same signer jar as the app build. Set $signer if yours is in a different location.
if (!$signer) { $signer = 'C:\apktool\uber-apk-signer.jar' }
$buildLog = & .\tests\fixtures\BrowserFallbackCheck\build.ps1 -Signer $signer
$buildLog
$fixture = ($buildLog | Where-Object { $_ -like 'Browser probe *' } | Select-Object -Last 1).Replace('Browser probe ', '')
$adb = Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe'
if ($serial -notmatch '^emulator-[0-9]+$' -or (& $adb -s $serial shell getprop ro.kernel.qemu) -ne '1') {
    throw 'Expected a disposable emulator'
}
if (!(& $adb -s $serial shell dumpsys connectivity | Select-String -SimpleMatch 'Active default network: none')) {
    throw 'Disconnect the test emulator first'
}
$package = 'com.codex.mediadownloader.browsercheck'
if (& $adb -s $serial shell pm list packages $package) { throw 'Choose a clean test emulator' }
& $adb -s $serial install -t $fixture
if ($LASTEXITCODE) { throw 'Test package installation failed' }
try {
    $report = & $adb -s $serial shell am instrument -w "$package/com.codex.mediadownloader.BrowserFallbackProbe"
    $report
    if ($LASTEXITCODE -or $report -notcontains 'INSTRUMENTATION_RESULT: failures=0' -or
        $report -notcontains 'INSTRUMENTATION_RESULT: removed=18' -or
        $report -notcontains 'INSTRUMENTATION_CODE: -1') { throw 'Check browser scenario results' }
} finally {
    & $adb -s $serial uninstall $package
}
```

`NORMAL`, `PARTIAL` and `LIMITED` must make zero browser requests. `PAGE`, `EXHAUSTED`, `PHOTOS`, `WAIT`, `CAROUSEL` and `RENEW` must each make one and recover the intended files. `MISMATCH` and `UNAVAILABLE` must finish without saving a file or looping. Check the one-second waits for `WAIT` and `CAROUSEL`. The latter uses seven generated photos with distinct sizes and colors.

All four Reddit tests require zero browser calls. `REDIRECT` verifies that one normal GET leads to the selected post in the public listing. `COMMUNITY` verifies that a redirect with an explicit subreddit uses a single query-free post embed and retains its address for retries. `DENIED` stops on the first refused request. `COMMENT` checks only the selected reply and never asks for its parent’s media. The helper compares encoded video and audio samples and validates photo dimensions, colors, order, metadata and duplicate request handling. These tests cannot establish which streams a live website exposes.

The offline Reddit screen cases `feedFooterCompact`, `feedFooterCompactText` and `feedFooterCompactWrong` place a short card between other posts. Only the identified photo may proceed. The text-only card must dispatch nothing, and copying a different item’s link must create no job.

### Android resolver and album tests

The test-only APK has no network permission. Its first DEX is extracted from the signed downloader and checked against the build output. A separate DEX contains instrumentation and tests. No fake response handler is installed in the downloader. The build needs FFmpeg on the host.

```powershell
$checks = & .\tests\fixtures\YouTubeTrackCheck\build.ps1
$fixture = ($checks | Where-Object { $_ -like 'Test-only package *' } | Select-Object -Last 1).Substring(18)
$adb = Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe'
if ($serial -notmatch '^emulator-[0-9]+$' -or (& $adb -s $serial shell getprop ro.kernel.qemu) -ne '1') {
    throw 'Expected an isolated Android emulator'
}
$package = 'com.codex.mediadownloader.trackcheck'
if (& $adb -s $serial shell pm path $package) { throw 'Use an emulator without the test package' }
& $adb -s $serial install -t $fixture
if ($LASTEXITCODE) { throw 'Test package installation failed' }
try {
    & $adb -s $serial shell am instrument -w "$package/com.codex.mediadownloader.PublicAlbumProbe"
    & $adb -s $serial shell am instrument -w -e exportSamples 1 "$package/com.codex.mediadownloader.YouTubeTrackProbe"
    $samples = Join-Path $PWD ('build\tracks-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $samples | Out-Null
    foreach ($clip in @('stripe.mp4','orbit.mp4','grid.webm')) {
        $name = "verified-$clip.mp4"
        & $adb -s $serial pull "/sdcard/Android/media/$package/$name" (Join-Path $samples $name)
        if ($LASTEXITCODE) { throw "Missing sample $name" }
    }
    & python -B .\tests\android\verify_tracks.py $fixture $samples
    if ($LASTEXITCODE) { throw 'Media verification failed' }
} finally {
    & $adb -s $serial uninstall $package
}
```

`PublicAlbumProbe` supplies a controlled three-photo Douyin response, makes the second asset too small, then repairs that asset for a retry. It also serves a Reddit gallery with an animated GIF and a PNG. It verifies the GIF bytes and Android animation decoder, the PNG dimensions and clean source link, album order and removal of only its own MediaStore rows. The `aliasRetry` check runs the service's duplicate lookup against that saved gallery, changes the expected byte count for one item, and then verifies the recorded identity of a fresh retry.

The `redditReply` result follows a second selected reply through a loading preview and a simulated Android delivery. The JPEG header request returns 404. The PNG request then identifies the real file type for the same image. The saved file must contain the second reply's color, 1359 × 1600 pixels and its clean image URL, with only one full transfer. Use the separate `replyMenu` window test for the real system chooser.

The `threads` result covers a controlled 429, a one-second wait and recovery via the embed. The probe saves seven distinguishable photos using a real feed sample's dimensions. It checks order, file size, dimensions, clean XMP source links and the number of full transfers. Check that all 13 controlled rows across the three sources were removed. `YouTubeTrackProbe` reports the 58 app groups separately from the hardware and system codec probes. Inspect `failures` and each `_failure` field. A successful ADB command alone says nothing about those results. See the [verification record](../../docs/architecture.md#threads-and-reddit-follow-up--20-december-2026) for measured outcomes.

The optional `exportSamples` argument writes only the three synthetic outputs inside the test package's media export directory. The desktop [track checker](verify_tracks.py) reads the input streams from that same signed test APK, decodes the outputs to the end and compares SHA-256 hashes of both encoded tracks. It accepts FFmpeg on PATH, a local `imageio-ffmpeg` installation or an explicit `--ffmpeg` path. A desktop pass confirms intact files. Keep any native Android reader or decoder failures in the report.

## Facebook verification on an isolated Android 10 emulator

After the standard run, reset only the offline Facebook test row in Detection. Run `python -B tests/android/facebook.py $serial --first 7789000 --run chooser-final-settle87-87 --targeting` for the seven cold, anchored, fixed and moved controls. For the next two runs, use `feedArabic` as the positional case and `--samples 30`. Use `--first 7791000 --run chooser-final-arabic-resample-87` for restarted source processes and `--first 7797000 --run chooser-final-warm-arabic-87 --keep-process` for one source process.

The additional `arabicQuiet` series was a diagnostic variation of the restarted-source run. It used `--first 7803000` and a test-only `Device.capture` override that waited 2.5 seconds after issuing the tap before its first log read. All subsequent checks, the input sequence (base plus 11 per item), app clocks and timeouts stayed the same. The ordinary test driver starts reading after 250 ms. Keep these two observer settings separate when reporting timing.

Use an offline disposable Android 10 or Android 15 emulator with Accessibility and overlay access enabled for the signed downloader from the build steps above. Check the serial before installation. The test windows declare the standard Facebook package name. The fixture has no permissions, opens synthetic controls only and never posts or sends content. Installation must fail if another app already occupies that package.

```powershell
if ($serial -notmatch '^emulator-\d+$' -or (& $adb -s $serial shell getprop ro.kernel.qemu) -ne '1') { throw 'Expected an emulator' }
if ((& $adb -s $serial shell getprop ro.build.version.sdk) -notin '29','35') { throw 'Expected Android 10 or 15' }
if (-not ((& $adb -s $serial shell dumpsys connectivity) -match 'Active default network: none')) { throw 'Take the emulator offline' }
if ((& $adb -s $serial shell pm list packages com.facebook.katana) -contains 'package:com.facebook.katana') { throw 'Use a clean emulator' }
.\tests\fixtures\FacebookWindowFixture\build.ps1
$windows = Get-ChildItem -Path '.\tests\fixtures\FacebookWindowFixture\build\release\*.apk'
if (@($windows).Count -ne 1) { throw 'Expected exactly one test APK' }
& $adb -s $serial install -t $windows.FullName
python -B -u -X utf8 tests/android/facebook.py $serial --first 8800000 --run facebook-1

# FacebookProbe uses this gallery's package version for the provider-change test.
if (-not ((& $adb -s $serial shell pm list packages com.codex.sharefixture) -contains 'package:com.codex.sharefixture')) {
    .\tests\fixtures\MixedShareFixture\build.ps1
    & $adb -s $serial install -t .\tests\fixtures\MixedShareFixture\build\release\base-aligned-debugSigned.apk
}
.\tests\fixtures\PostWindowCheck\build.ps1
& $adb -s $serial install -t -r .\tests\fixtures\PostWindowCheck\build\MediaDownloader.apk
# In the isolated test environment, let the companion display its completion notification on API 33+.
if ([int](& $adb -s $serial shell getprop ro.build.version.sdk) -ge 33) {
    & $adb -s $serial shell pm grant com.codex.postcheck android.permission.POST_NOTIFICATIONS
}
& $adb -s $serial shell am instrument -w com.codex.postcheck/com.codex.mediadownloader.FacebookProbe
& $adb -s $serial shell am instrument -w com.codex.postcheck/com.codex.mediadownloader.MediaProbe
```

- The window runner requires the offline test package and a new run directory. Change `--run` and reserve at least 200 unused item IDs starting at `--first` for each repeat. It operates the production overlay and checks independent selected IDs, scroll, Arabic actions, reordered Copy actions, rotation, Story menus, duplicate controls, publish decoys and rejections. An accepted request here proves intake only. Keep the emulator offline and discard its session after testing.
- On Android 15 the test gallery places controls inside the system bars and display cutout insets. For a diagnostic of the original obscured Story layout only, start the test window with `--es mode story --ez raw_window true`. On the tested display this put the position indicator under the status bar and the menu in the navigation area.
- For `--targeting`, reset the Facebook row before the first request. All Copy lookups must use live discovery. The sheet may move, overlap or obscure the control. Discarded lookups must record zero action time. Exactly one dynamic Copy dispatch, one matching copied ID and one accepted job are required for each step.
- To check calibration, open **Settings → Detection**. On the isolated emulator, use the **Facebook** row. Check the package version is `offline-window-fixture` first. Recalibrate, reset that row, then recalibrate again. Expect a confirmed Share action, then a cleared scan, then confirmation again. This sequence should never copy a link or create a job.
- The separate `com.codex.postcheck` test APK has no Internet permission. Only its build substitutes an in-memory HTTP transport. `FacebookProbe` downloads known files from split Story records, a mixed album with delayed audio information, a standalone album with a partial grid and a separate total, and a short share URL pointing to a reshare with both an opaque permalink and a numeric post ID. A separate six-photo reshare starts with five previews and receives the original post number later. The test checks every saved image in order and requires one transfer per member. Sending the clean permalink after the short link must reuse the same completed job without another transfer. It checks decoded pixels, track types, saved order, clean source links, the completion notification, duplicates and repair of one missing member. It removes its own test files. Both instrumentation runs should return `result=passed` and `INSTRUMENTATION_CODE: -1`.
- For regression coverage, run the ordinary `builtins.py` and `notes.py` suites below with new run names. Live Facebook availability is a separate phone check. See the [integration evidence](../../docs/architecture.md#facebook-integration).

## One unchanged downloader APK

Build the gallery **after** freezing Media Downloader. Choose a package that has never been registered. The Java fixture generates many unique PNGs from the requested item number. Its own provider records which UID opened each one. The oracle in [gallery.py](gallery.py) computes the expected filename, dimensions and contrasting pixels from the original selection. The press must have a single capture, one job, one provider read by the downloader and exactly one new file. The test decodes and hashes that file. Wrong payload and ambiguous cases require zero submissions.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.stillframe.album'
$env:MD_FIXTURE_LABEL = 'Stillframe Album'
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
$gallery = '.\tests\fixtures\PrismGallery\build\release\base-aligned-debugSigned.apk'
& $adb -s $serial install $gallery
python -u -X utf8 tests/android/acceptance.py $serial --run single --first 6000
```

The driver checks absence, runs a built-in baseline, opens guided setup, sends a valid B while A is selected and tests competing items and duplicate controls. Items 6000–6004 cover registration, changed process ID, disable and re-enable, revision 2 and rollback. It checks four rejected imports, removes the integration, reads all five files again and repeats the baseline. Compare `before.json` and `after.json` including the installed signer, APK hash and update time. If the downloader changes, repeat the sequence with new items.

## Portable profile and recovery

For a direct transfer, [acceptance.py](acceptance.py) saves the original Android bytes to `build/<run>/portable.json` and compares the Android and host hashes in `export-digest.json`. Use that file on a different, unregistered test emulator with the same source APK. The [import check](portable.py) compares device and host hashes in `import-digest.json`. Keep the original bytes. Reformatting JSON changes the digest.

After the `single` run above, set `$other` to the recipient emulator serial and leave the two fixture variables unchanged. Use new item numbers and a new run name on a repeat.

```powershell
$doc = 'build/single/portable.json'
$sha = (Get-Content -Raw -LiteralPath 'build/single/export-digest.json' | ConvertFrom-Json).android
if ((Get-FileHash -LiteralPath $doc).Hash -ne $sha) { throw 'Export changed' }
& $adb -s $other install $gallery
if ($LASTEXITCODE) { throw 'Check recipient gallery installation' }
python -u -X utf8 tests/android/portable.py $other $doc $sha --run direct-import --first 6300
```

The [direct Android export](../fixtures/PrismGallery/alder-android-v1.json) is from `org.alder.photobook`, label `Arcadia Photos`. The Android 15 and Android 10 run used SHA-256 `2e1a96272e7a970e2dd46577aeddacd0faeffeb948d7db9754aca0aa1dfb9d18`. The [historical Windows input](../fixtures/PrismGallery/alder-v1.json) has the same fields and different line endings and slash escapes. For both recorded runs and their restart results, see the [report](../../docs/CR-013-REPORT.md#direct-android-profile-round-trip).

The [Cedar Gallery profile](../fixtures/PrismGallery/cedar-v1.json) is the Windows copy from an earlier Android 15 run. Use package `org.cedar.gallery`, label `Cedar Gallery`, SHA-256 `1d8bcc263e9bb5953a81f9679d7d8f940cc121d5605915df11fb04ca2dea4d6d` and a new range on the recipient. The verification run used 35700–35704 for initial registration on API 35. Use the exported bytes from your own run when testing a new application. The earlier [Linden](../fixtures/PrismGallery/linden-v1.json) and [River](../fixtures/PrismGallery/river-v1.json) definitions belong to different intermediate runs.

The [Story follow-up export](../fixtures/PrismGallery/birch-v1.json) belongs to `org.birch.collection` (Birch Gallery). Set both fixture variables accordingly and substitute its SHA-256 `b2fbdb6000d819cffab7bc8940070a205fd53916b2ad8732c4a23e669ab382fe` and file path in the following procedure. Use disjoint items on each device. A successful device restart can use live selection when the measured cost of a position exceeds that of the selector. Verify the resulting file separately from the chosen method.

The [initial HMD export](../fixtures/PrismGallery/meadow-v1.json) belongs to `org.meadow.frames` (Meadow Frames). Its SHA-256 is `11e270d1f58aa6f91292ded9b99fc18e2fb0cd40f8a5b5776ee748f23be10e01`. The [earlier example](../fixtures/PrismGallery/asterfold-v1.json) belongs to a different source. A portable file contains no device coordinates, verification flags or request history. For a new physical-device test, export a verified single-item definition through the picker, copy the original bytes from Downloads, and use that document, package and installed label on a second device. For a replay of this run with an unregistered recipient, use the following steps.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.meadow.frames'
$env:MD_FIXTURE_LABEL = 'Meadow Frames'
$other = 'emulator-5566'
$doc = 'tests/fixtures/PrismGallery/meadow-v1.json'
$sha = (Get-FileHash $doc).Hash.ToLowerInvariant()
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
& $adb -s $other install $gallery
python -u -X utf8 tests/android/portable.py $other $doc $sha --run imported --first 6200
```

The import must require verification. Look for two live Share selections, then a locally verified position and a cold hit after restart. Reboot the test emulator and use another distinct item for the device-restart check. Reuse the package and profile below. On API 29 the two source updates should each require a new live check. Only the source APK changes. The chooser case needs another text receiver and a visible, unique **Download with Media Downloader** destination. The synthetic HTTPS source is offline. Check queue admission separately from extraction.

```powershell
foreach ($v in 2,3) {
    .\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL -Version $v
    & $adb -s $other install -r $gallery
    $case = if ($v -eq 2) { 'same' } else { 'moved' }
    python -u -X utf8 tests/android/recovery.py $other $case $doc --run "update-$v" --first (6240 + $v * 10)
    if ($LASTEXITCODE -ne 0) { throw $case }
}
python -u -X utf8 tests/android/recovery.py $other rollback $doc --run recovery --first 6210
python -u -X utf8 tests/android/recovery.py $other chooser $doc --run chooser --first 6220
```

## Additional control routes and screens

Use a separate, unregistered gallery package on API 29. Each route starts from a portable profile. The route suite covers More → Copy, More → Share → Copy, Share → Share via → Copy, Share → receiver, Share → Share via → receiver and More → Share → receiver. The screen suite covers direct Share → Copy. Copy routes must save a new file. Each receiver route must reject a fresh but mismatched ID before admitting the correct request. The four-screen test activates one screen at a time, then restarts the downloader and uses different items. Both tests remove only their own test integration. Use a fresh number range for every rerun.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.slate.photos'
$env:MD_FIXTURE_LABEL = 'Slate Photos'
.\tests\fixtures\PrismGallery\build.ps1 -Package $env:MD_FIXTURE_PACKAGE -Label $env:MD_FIXTURE_LABEL
& $adb -s $serial install $gallery
python -u -X utf8 tests/android/routes.py $serial --run routes --first 12100
python -u -X utf8 tests/android/screens.py $serial --run screens --first 12200
```

## Destination ambiguity and system configuration

After the finite routes, use the separate Slate package again. Install a second fixture with a distinct package and the same activity label. Use only the isolated emulator.

```powershell
.\tests\fixtures\PrismGallery\build.ps1 -Package org.slate.otherreceiver -Label 'Other Receiver' -ReceiverLabel 'Download with Media Downloader'
& $adb -s $serial install $gallery
```

Import the same `SHARE_RECEIVE` definition produced by the route test for the unregistered Slate source. Choose **Resume setup**, use 240 dpi and launch a new test item in `dest+prepend` mode. Tap the downloader arrow once and leave the chooser alone. Expect `manual=competing`, a `manual_destination` transition, timeout, no receiver dispatch and no job. Restore the previous density, remove only the test draft and uninstall just `org.slate.otherreceiver`.

For the Arabic matrix, use Android's Languages page to make Arabic (Jordan) primary. Confirm `ar-rJO` and `ldrtl` with `am get-config`. Run new items in `normal`, `rtl+arabic+reorder` and `scroll+shift+rtl+arabic+reorder` modes. Repeat after switching from three-button to gesture navigation. Relaunch the test source and read the live window again. The API 29 source may keep its old height until it restarts. Return to English, repeat with new items under both modes and restore the emulator's previous settings.

## Repeated built-in measurements on Android 10 and 15

The test device must be offline with the test-only TikTok package and no personal account. Start with Media Downloader running, the service enabled, the fixture's default first post visible and no pending sheet. The test checks actual fixture clicks, fresh acquisition, validation and the single dispatch of each action. The same media can be reported as active. The test stops if it cannot establish a correct transition.

```powershell
$other = 'emulator-5564'
python -u -X utf8 tests/android/feed_timing.py $other --run feed-warm --samples 32
python -u -X utf8 tests/android/feed_timing.py $other --run feed-cold --samples 32 --cold
python -u -X utf8 tests/android/feed_timing.py $other --run feed-ready-cold --samples 32 --cold --confirm-visible
python -X utf8 tests/android/measurements.py feed-warm feed-cold feed-ready-cold --output feed.csv
```

The Story follow-up uses the same runner on a fresh, offline emulator with the Story fixture. The first run initializes the workflow. The next two groups measure warm controls and cold controls after a real process change. Preserve separate directories for interrupted attempts.

```powershell
python -u -X utf8 tests/android/feed_timing.py $serial --opening-story --confirm-visible --run story-prime --samples 1
python -u -X utf8 tests/android/feed_timing.py $serial --opening-story --confirm-visible --run story-warm --samples 30
python -u -X utf8 tests/android/feed_timing.py $serial --opening-story --confirm-visible --run story-cold --samples 30 --cold
```

To compare the animation with the same clickable parent and caption already in place, repeat the three commands with `--direct-story` instead of `--opening-story` and new run names. The fixture uses the same item and Copy handler, with no moving sibling. Do not pool these results. For comparisons across renderers, use two separate read-only launches of the same offline virtual device. Keep the same APK digests, two virtual CPUs, resolution, density, navigation and font scale. Check the actual renderer in `dumpsys SurfaceFlinger` and record failed observations with their local cost. Force-stop is limited to the test emulator. It must never be used by this runner on a physical phone.

The source-ready variant independently checks the original visible title and caption before pressing. It does not read the Share button, send a selector or select the menu action. If a run stops, preserve the failing log. Verify the current fixture and why it stopped before starting a separate run. Include the failed samples and timeouts in the analysis.

Use separate fresh items on the imported Meadow Frames gallery to verify the downloaded bytes and local calibration. Point the two fixture environment variables to Meadow Frames first. The viewer script uses the active method chosen by the APK.

```powershell
$env:MD_FIXTURE_PACKAGE = 'org.meadow.frames'
$env:MD_FIXTURE_LABEL = 'Meadow Frames'
python -u -X utf8 tests/android/targeting.py $other viewer --run viewer-warm --first 13000 --samples 32
python -u -X utf8 tests/android/targeting.py $other viewer --run viewer-cold --first 13040 --samples 32 --cold
python -u -X utf8 tests/android/targeting.py $other viewer --run viewer-settled --first 13080 --samples 32 --settle-ms 2000
```

To isolate the cost of the independent UI snapshot, keep the downloader process running after the last cold press. Run each of these three sets separately on the offline fixture. Compare them with the inspected warm opening series. The fixture records the actual target and the exact number and order of Share and Copy clicks in all four sets. The extra sets are sensitivity checks. Never replace a slow or failed confirm-visible run with a faster series.

```powershell
python -B -u -X utf8 tests/android/feed_timing.py $serial --opening-story --run opening-no-dump --samples 30
python -B -u -X utf8 tests/android/feed_timing.py $serial --direct-story --run direct-no-dump --samples 30
python -B -u -X utf8 tests/android/feed_timing.py $serial --direct-story --confirm-visible --run direct-snapshot --samples 30
```

When using `--confirm-visible`, UIAutomator checks the source identity. Its temporary connection can interrupt the overlay. The test driver waits for a stable overlay before pressing. These readiness checks happen before the press. They do not reduce or replace the downloader's measured feedback, validation, window waits, or activation times.

## Layout, lifecycle and timing

To test learning from the beginning on the **offline test emulator**, use the registered test gallery with an active Scrolling feed profile. `--fresh-feed` opens its details and resets just that screen in the app. The test driver supplies no target-selector or point for Share. The first two distinct items must use live discovery at different row heights. The third must resolve the row anchor without full control discovery. Later samples are free to use either method based on measurement. Choose unused numbers for each run.

```powershell
python -B -u -X utf8 tests/android/targeting.py $serial scroll --fresh-feed --run fresh-row --first 36400 --samples 32 --settle-ms 750
python -B -u -X utf8 tests/android/targeting.py $serial dynamic --run missing-row --first 36500 --samples 32 --settle-ms 750
python -B -u -X utf8 tests/android/targeting.py $serial mixed --run changing-row --first 36600 --samples 36 --settle-ms 750
python -B -u -X utf8 tests/android/targeting.py $serial recovery --run recover-viewer --first 36700 --samples 35 --settle-ms 750
```

To investigate slow toolbar calls, use the same gallery on the Android 10 offline emulator. Keep the Share toolbar fixed and alternate the scroll offset underneath it. The two runs vary only the fresh item range, run label and extra visible time before the press. Both collect frame data **after** checking each file. The source setup still needs the Single item profile.

```powershell
python -B -u -X utf8 tests/android/targeting.py $serial toolbar --run toolbar --first 39500 --samples 64 --settle-ms 750 --frames
python -B -u -X utf8 tests/android/targeting.py $serial toolbar --run toolbar-later --first 39600 --samples 64 --settle-ms 2000 --frames
```

[gallery_frames.py](gallery_frames.py) compares Android gallery frame times with the monotonic Share dispatch log. It subtracts the measured action and local duration to estimate the start of lookup. `frames.jsonl` records intended vsync and frame completion relative to that estimate in microseconds. The offsets span two processes, so frame overlaps are approximate. A frame coinciding with a slow lookup cannot establish which operation caused the delay. This optional test requires Android frame statistics and monotonic log timestamps.

To separate scrollbar animation from the two scroll positions, build [the gallery](../fixtures/PrismGallery/src/MainActivity.java) with the `steady` test mode. Install this source fixture under the same test package, label and version on the offline emulator. Confirm the downloader APK hash is unchanged. Run the comparison on that single fixture build at the top of the content. The harness tests default fading, disabled fading, disabled fading, default fading in each block of four. The gallery changes only the Android scrollbar fading flag. Each press uses a new image.

```powershell
python -B -u -X utf8 tests/android/targeting.py $serial barfade --run compare-fade --first 39700 --samples 64 --settle-ms 750 --frames
python -B -u -X utf8 tests/android/targeting.py $serial barfade --run compare-earlier --first 39900 --samples 64 --settle-ms 500 --frames
```

The second group presses 250 ms earlier to sample frames during fading. If the fixture's selection event is present in Android logs, `selectionToLookupUs` includes app launch, the driver's pre-press checks and the extra delay. It is a separate observation from the time spent resolving the control. No device permission or timing setting is changed by this comparison.

For the process-cold comparison on the **isolated emulator**, keep the same registered gallery and its calibration. Check that the only enabled service is Media Downloader. The harness deliberately stops and restarts the app before every press, checks that the PID changed and restores the original emulator service setting if Android cleared it. This is a cold process with stored experience. The test does not prescribe the method to execute. Compare the recorded Share method, validation, probe count and discovery flag on the same layout. A missing anchor can cause fallback.

```powershell
python -B -u -X utf8 tests/android/targeting.py $serial scroll --cold --run cold-moving --first 37550 --samples 30 --settle-ms 750
python -B -u -X utf8 tests/android/targeting.py $serial dynamic --cold --run cold-no-anchor --first 37600 --samples 30 --settle-ms 750
python -B -u -X utf8 tests/android/targeting.py $serial viewer --cold --run cold-viewer --first 37700 --samples 30 --settle-ms 750
```

Use a separate gallery package, updating both environment variables before building it. In **Applications**, verify **Single item** with a new normal image and **Set up another screen → Scrolling feed** with a fresh moving row. Use the gallery's test-only command below to switch the visible item before tapping the arrow. Register only those two screens for the matrix. Use disjoint ranges for each test.

```powershell
& $adb -s $serial shell am start -n "$env:MD_FIXTURE_PACKAGE/.MainActivity" --ei item 4101 --es mode scroll
$n = 4600
foreach ($suite in 'variants','tiles','permission','interrupted','size','display','cutout','split','direct','guards','rotation','maintenance') {
    python -u -X utf8 tests/android/regressions.py $serial $suite --first $n --run "check-$suite"
    if ($LASTEXITCODE -ne 0) { throw $suite }
    $n += 40
}
.\tests\fixtures\RegistryBench\build.ps1
& $adb -s $serial install -t -r .\tests\fixtures\RegistryBench\build\release\base-aligned-debugSigned.apk
python -u -X utf8 tests/android/scaling.py $serial --run scale --first 8000 --samples 33
python -u -X utf8 tests/android/targeting.py $serial scroll --run moving --first 8500 --samples 48
python -u -X utf8 tests/android/targeting.py $serial mixed --run mixed --first 8560 --samples 36
# Story follow-up comparison, with separate item ranges for three runs.
python -u -X utf8 tests/android/targeting.py $serial scroll --run moving-first --first 33700 --samples 32
python -u -X utf8 tests/android/targeting.py $serial scroll --run moving-settled --first 33900 --samples 32 --settle-ms 750
python -u -X utf8 tests/android/targeting.py $serial scroll --run moving-repeat --first 34100 --samples 32
python -u -X utf8 tests/android/targeting.py $serial recovery --run changes --first 8610 --samples 49
python -u -X utf8 tests/android/targeting.py $serial viewer --run cold --first 8800 --samples 32 --cold
python -u -X utf8 tests/android/targeting.py $serial scroll --run cold-row --first 8850 --samples 32 --cold
python -u -X utf8 tests/android/targeting.py $serial dynamic --run live --first 8700 --samples 34
python -u -X utf8 tests/android/targeting.py $serial dynamic --run cold-live --first 8900 --samples 32 --cold
python -u -X utf8 tests/android/targeting.py $serial relocated --run relocated-cold --first 9100 --samples 32 --cold
python -u -X utf8 tests/android/targeting.py $serial relocated --run relocated-warm --first 9200 --samples 32
python -X utf8 tests/android/measurements.py scale moving mixed changes cold cold-row live cold-live relocated-cold relocated-warm --output timings.csv
python -X utf8 tests/android/measurements.py social notes check-variants --pattern '*.txt' --pattern '*.log' --output attempts.csv
```

The two CSVs per analysis include the individual control attempts and the request rollup. Use one capture per input file. Start-up, idle ticks, PSS and registry read counts are in the scaling JSON. Measure at rest without competing workload. The `cold` field means a control cache miss. The `--cold` series also restarts the process before each item. A cold lookup can use locally persisted geometry. Keep timeouts and negative cases separate from successful paths. For the release comparison, capture eight taps on TikTokPostChangeFixture per APK with `logcat -v epoch`. Use `python tests/android/compare.py build/baseline.log build/after.log build/comparison.csv` to check one fresh link per tap and the additional validation boundary.

## CR-014 interrupted migration

Use the isolated PostWindowCheck application and the offline emulator prepared above. Install the first version of the companion, then run the following phases in order. Only the companion changes version. Keep the downloader installation unchanged.

```powershell
$probe = 'com.codex.postcheck/com.codex.mediadownloader.MigrationProbe'
& $adb -s $serial shell am instrument -w -e phase prepare $probe
.\tests\fixtures\PostWindowCheck\build.ps1 -Upgrade
& $adb -s $serial install -t -r .\tests\fixtures\PostWindowCheck\build\MediaDownloader.apk
& $adb -s $serial shell am instrument -w -e phase committed $probe
& $adb -s $serial shell am instrument -w -e phase check $probe
```

The first two phases deliberately terminate the companion. Require `boundary=profile_migration` from each. The last phase must return `result=passed` and instrumentation code `-1`. It checks the exact schema-1 backup, disabled state, working revision, proposed revision and rollback, then removes the temporary profile. The fixture uses its own application storage. For same-version testing leave out the build and install between phases.

## Android process boundaries

PostWindowCheck is an isolated test-only copy of the application classes with fixture namespaces. Its upgrade pair tests compatibility separately from the unchanged production APK. Begin with a fresh test package. Repeat on each supported test API. The preview test positions its For You tab below the current status bar and asserts both visibility and selection. A hidden test tab would invalidate the test setup.

```powershell
$probe = 'com.codex.postcheck/com.codex.mediadownloader.'
.\tests\fixtures\MixedShareFixture\build.ps1
& $adb -s $serial install -r .\tests\fixtures\MixedShareFixture\build\release\base-aligned-debugSigned.apk
.\tests\fixtures\PostWindowCheck\build.ps1
& $adb -s $serial install -t .\tests\fixtures\PostWindowCheck\build\MediaDownloader.apk
& $adb -s $serial shell am instrument -w ($probe + 'PostWindowTest')
.\tests\fixtures\PostWindowCheck\test-acceptance.ps1 -Serial $serial -PhaseSet Prepare
.\tests\fixtures\PostWindowCheck\test-profiles.ps1 -Serial $serial -PhaseSet Prepare
.\tests\fixtures\PostWindowCheck\build.ps1 -Upgrade
& $adb -s $serial install -t -r .\tests\fixtures\PostWindowCheck\build\MediaDownloader.apk
& $adb -s $serial shell am instrument -w ($probe + 'PostWindowTest')
.\tests\fixtures\PostWindowCheck\test-acceptance.ps1 -Serial $serial -PhaseSet Recover
.\tests\fixtures\PostWindowCheck\test-profiles.ps1 -Serial $serial -PhaseSet Recover
& $adb -s $serial shell am instrument -w ($probe + 'MediaProbe')
.\tests\fixtures\PostWindowCheck\test-acceptance.ps1 -Serial $serial
.\tests\fixtures\PostWindowCheck\test-profiles.ps1 -Serial $serial
```

The two optional phase sets split the intentional termination and recovery across the test APK upgrade. Calling each script without a phase set also tests the complete same-version sequence. A passing probe requires the expected result markers as well as normal instrumentation completion on the verification invocation. The first two fault injections terminate on purpose. The final acceptance probe must recover job 6700 three times with zero additional transfers. Profile recovery must retain active revision 1 and staged revision 2. No instrumentation runs inside the user's personal apps.
