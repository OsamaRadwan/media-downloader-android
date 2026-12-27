# CR-014 · HMD Skyline follow-up

16 December 2026 · Android 15 (API 35) · 1080 × 2400 · 400 dpi · 2.3.0-dev (87)

The installed APK (`261d075c`, before the setup redesign) captured the selected post in all **seven final repeat checks** across TikTok, Instagram, Facebook and RedNote. Those posts were already saved. No repeat transferred another file. Three new images from a separate unregistered gallery verified new file creation on this build.

The initial run produced **18 new real files** from 15 jobs on the earlier signed build. All 18 still matched the phone at handoff. Two RedNote first-slide checks returned to normal size after the app reported zoom restored. Automatic Share in one rotated layout and Android destination latency remain limited.

[Original functional and performance report](CR-014-REPORT.md) · [Redacted measurements](verification/cr-014/phone.json) · [Offline verifier](../tests/android/verify_phone.py)

## Builds and method

| Evidence | APK SHA-256 | Scope |
| --- | --- | --- |
| Original | `b1a313614fa243097f59637a1ae1de36f135b16484347898faae09aac1a5690b` | Six original archives, then 21 real presses on this HMD, the initial receiver failure and a gallery save |
| Installed | `261d075c5d4f090f56e39dcdaef9e830f52e7e4442d89f5923e7e505dfe0f7fa` | Seven real repeat presses, three new gallery images, 121 controlled negative requests and 105 Android 10 cases |
| Intermediate | `d1db09ed`, `17132b6f`, `4638f360` | Four RedNote follow-ups and controlled receiver or Copy checks during diagnosis |
| Timing probes | `79f21e06`, `29222e81` | Temporary builds to distinguish lookup, validation and early stops. Neither is installed now. |

Only six production classes changed between the first two rows. The signed update kept the installed data, calibration and Accessibility service. The tests selected the post first, recorded visible evidence and pressed the downloader arrow. The app had to locate and activate the controls itself. The driver did not teach coordinates, select a destination, or operate the source Share button.

The file checks required a new path, unique digest, matching byte count, matching device SHA-256, a full decode and comparison with the intended content. FFmpeg decoded every video and its AAC track. All 11 had non-silent audio. All seven JPEGs decoded. A separate metadata check found one distinct source link matching the ID in each filename and no query, fragment or known sharing token in the inspected first and last MiB. These are verified output dimensions. The tests cannot establish whether a provider kept larger renditions private.

## Live sources

| Source and version | New files on the original build | Repeat on the installed build |
| --- | --- | --- |
| TikTok 46.8.3 | Four MP4s, two 720 × 960 and two 1080 × 1920. Three fresh posts had a count on Share and reused the Like ID. | Reopened the same post. Title and caption matched. The live Share selector took 59.407 ms, Copy 27.748 ms. One duplicate result, zero bytes. |
| Instagram 450.0.0.50.77 | A 1081 × 1081 photo from the lower of two Home rows and three Reels at 1276 × 718, 1080 × 1920 and 720 × 1280. | Reopened the first Reel. Share had moved by 30 px. The old position failed validation. Live Share took 84.268 ms, Copy 59.852 ms. The app recognized the saved Reel before creating a job. |
| Facebook 553.0.0.56.58 | Two 512 × 640 feed photos and three AV1 Reels, two 1080 × 1920 and one 2560 × 1440. | Reopened the same Reel with seven matching visible signatures. The Share action and caption had moved up by 147 px. Live Share took 90.270 ms, Copy 34.228 ms. Zero bytes transferred. |
| RedNote 9.44.0 | One 2688 × 1512 HEVC video from portrait and four 3072 × 4096 photos from one album. | Four enlarged-photo checks, including the fourth slide. Each acquired the same album via Reveal, More and Copy, with one restore action and no new file. See the return checks below. |

**Accounting.** The original 21 presses produced 15 completed jobs, one zero-byte duplicate, one saved result before intake and four stops. The intermediate four produced three duplicates and a stop. The last seven produced six duplicates and one saved result before intake. Across all 32 presses, no press created multiple jobs. The 18 new files totaled **152,447,707 bytes**. After cleanup the 18 SHA-256 values were recomputed on the device and matched again.

**Target selection.** One initial TikTok capture reported `media_changed` after Share and Copy. The sampled title and caption matched before and after. No job was created and the same post succeeded on the next press. The cause of that first stop is unresolved. A warm repeat revalidated Copy once before dispatch. The observed counted actions used live selectors, including after reopening. There is no claim of a saved-position hit for those TikTok posts.

On Instagram Home the visible Share rows were at y=303 and y=1915. The lower item was selected. For the first two Reels, the previous static hint had a changed layout or invalid position. On the third Reel a validated static probe succeeded in 68.201 ms without discovery. Facebook feed actions were at y=2141 and y=1900 on successive posts, with local times of 67.805 and 77.521 ms. The Reel used a separate layout history. The observed Facebook Reel actions had no resource ID.

## RedNote returns and limits

- With player controls hidden and again after revealing them, the real rotated video offered no distinguishable Share action. Three unlabelled buttons had the same accessible shape and no usable ID. No speculative tap or job occurred. The same video worked in portrait. On the emulator, two labelled rotated controls in different positions worked, and an unavailable one stopped.
- The four photos matched the four visible slides in order. The mean pixel errors for the correct pairings were 0.43–0.51 on a 0–255 scale. The closest incorrect pairing scored 78.56. The full matrix is in `rn04`.
- In `rn05` an empty sticker container was treated as a cover. The fix recognizes the exact empty, same-size, noninteractive slot above the image. A visible label, child, action or different bounds still blocks the path. In `rn07` the title was briefly missing during collapse. The app now waits within the existing reveal limit and stops on conflicting content or a different window.
- On the installed build `rn10` and `rn12` logged an early successful return but the first photo was later at its embedded position (y=210). The pixel check for `rn10` confirmed the correct photo there. In `rn11` the fourth photo matched at y=480 through 19 seconds. In `rn13` the first photo matched in zoom at five independent samples from 4.62 to 14.09 seconds. That run sampled pixels before inspecting the UI again. The evidence does not establish why the layouts differed. The app checks once after restoration and never sends a second speculative tap.

## Receiver correction and timing

The original HMD path returned `unexpected_window`. The system resolver used framework view IDs in a modular Android package. The app now accepts those IDs only in recognized system resolver windows. It checks the receiver's own list ancestry, matching labels on one clickable tile, competing targets, package identity and active window. A tile that disappears before activation can be located again in the same window within the original six-check budget. A collision requires a manual choice. A different returned item is rejected before submission.

The test gallery selected one item while presenting another valid item on purpose. All **121 final negative requests** reached the intended step once and rejected the wrong item without creating a job. The four 30-press groups used repeated items to measure timing. They are separate from the independent new items used for calibration. The Story screen below belongs to the fixture.

All entries are median / nearest-rank p95 in milliseconds. Local time includes validation and any failed pre-dispatch attempt. Dispatch and Android transition times are recorded separately. Display, transition and capture intervals can overlap and should not be added.

| Installed build, 30 presses each | Share | Copy or receiver | Validation within the second step | Second step over 100 ms | Whole capture |
| --- | --- | --- | --- | --- | --- |
| Viewer, successive, Copy | 26.594 / 35.276 | 26.825 / 30.442 | 9.518 / 11.958 | 0 | 797 / 851 |
| Viewer, spaced, Copy | 25.651 / 29.450 | 28.956 / 32.572 | 10.399 / 13.576 | 0 | 808 / 853 |
| Viewer, Android receiver | 24.145 / 26.445 | 120.584 / 162.758 | 39.974 / 69.711 | 26 | 542 / 582 |
| Story, Android receiver | 22.929 / 29.884 | 137.014 / 172.371 | 43.627 / 59.088 | 30 | 557.5 / 579 |

- All 60 viewer Copy tests were warm. Share used one validated static probe inspecting one candidate without a discovery pass. Copy remained dynamic. The three new gallery saves used live Share twice and validated static Share once. The third took 23.865 ms, including 8.677 ms of validation.
- For the two Android receiver groups, Share and the receiver used dynamic lookup. The first cold Share / receiver measurements were 25.156 / 134.473 ms and 29.884 / 154.582 ms. In the remaining 29 warm cases per layout, receiver median / p95 was 120.248 / 162.758 ms and 136.659 / 172.371 ms. Android separately reported display times of 101.5 / 114 ms and 109 / 124 ms. **The receiver missed the 100 ms p95 target.**
- In `storypick20` the tile disappeared during validation. The 141.944 ms first check issued no action. One new check took 30.427 ms and dispatched once. The 172.371 ms total stays in the table. In a separate 121st request the viewer's learned Copy route encountered the system sheet. The first Copy check failed before dispatch. A fresh check succeeded. Combined local time was 218.289 ms. This route explicitly requested Copy.
- The final real zoomed-photo checks included a 104.808 ms Copy lookup in `rn13`. The timing table covers controlled requests only. The [data](verification/cr-014/phone.json) also retains all 155 earlier controlled requests, including the initial failure, three pre-dispatch stops on intermediate builds, measurement builds and slower attempts.

## Regression and handoff

The signed APK passed alignment, signature and all 59 host groups. The Android 10 emulator ran the same APK at 720 × 1280 and 320 dpi, with a temporary 240 dpi layout for destination tests. Its 105 cases produced 72 accepted requests, 19 missing controls, 10 identity changes, three ambiguous selections and one expected timeout for competing receivers. The fixtures for real app packages tested acquisition only. Thirteen new independently checked PNGs came from a separate gallery. The original 41 RedNote cases retained their exact order. The new checker also verifies all seven new outcomes. The earlier CR-013 evidence checker passed on its own saved records. Changed IDs and moved controls were rediscovered, then reused after restart. A same-label destination collision activated neither destination.

The temporary HMD gallery, its integration, observation helper and four generated PNGs were removed after checking their identities. Download history was left intact, so test rows can remain. The phone was on Home with the service active and the original display configuration. The emulator was closed. The original proof used two emulator versions and one physical model. A second physical model was unavailable. The original 639-file matrix was verified against its own archived APK and was not rerun on the follow-up build.
