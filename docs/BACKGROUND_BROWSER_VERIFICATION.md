# Background browser recovery verification

25 December 2026 · Media Downloader 2.3.0-dev (87) · Internal build

**26 December follow-up.** The [HMD Skyline test report](BACKGROUND_BROWSER_HMD.md) covers physical installation, isolation, 15 live retries, the Instagram album metadata correction and the repeated provider checks. The device limitations below describe the first day's run.

## Scope

A complete normal result returns immediately. If the initial listing is missing or incomplete, the existing public HTML reader can use the already fetched response. Only a remaining eligible gap can start one private WebView. The existing Instagram stream/audio retry and Reddit public-page path use that same allowance. A manual retry is a new attempt on the original job. The browser cannot start a second download.

The normal controls, request receipt, media selection, application permission checks, duplicate protection, file naming, metadata, muxing, progress, notifications and saved-file checks remain in effect. See the [implementation boundaries](architecture.md#public-browser-fallback) and the [test procedure](../tests/fixtures/PageRecoveryCheck/README.md).

## Build and baseline

| Evidence | Result |
| --- | --- |
| Pre-change APK | `f0c12f18243f257771a107bf65663e1dc51d5a43b2aa0dae0a1075da8ea91087` |
| Tested APK | `9ec78825d0e9e2e34ea55f3c3f2441df26c4ffedbd15a7bd14c7190141ccfa85` |
| Baseline DEX | `db32eb996e3a4d7383c4ff5974e0d2ef09d6c3fe7b1cc21bc51daa5a2b14c1c4` |
| Tested DEX | `b8ff64ca4f8acf2cc2f26052fde8af96f4fa93282f4dd521a7de3c9d7bfcee64` |
| Development signing certificate | `1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953`. APK signature verification passed. No public release or version change. |
| Packaging | Same permission list, resource table and resource files. One new inspection asset and a private service. One production DEX. No test hooks, test VPN, offline publisher or generated media in the app. |
| Compiled code comparison | 366 original classes matched byte for byte. These include the activity, intake, Share receiver, link mapping, application registry, album transfer, video and photo probes, muxer, local shared images and route selection. |
| Integration | 16 existing Java files differ. Six public-response readers each have a one-line observation hook. Other changes are confined to the existing fallback implementations, the lookup and cancellation boundary, the shared Interrupted transition, private-process startup and redirect protection for recovered addresses. |
| PC suite | `build.ps1` and `test.ps1` succeeded. The latter runs 77 Java invocations, including 217 assertions in `PageSequenceTest`. Compiler warnings remained, including Java 8 compatibility warnings. |

## What the Android tests actually run

- The controlled package uses the regular APK's unmodified DEX and assets, a separate test DEX, an offline manifest without Internet permission and generated test data. Android runs a real WebView on the emulator. A local URL handler replaces network responses. A test service drives the regular intake and service methods. Tests reopen actual saved files. No fixture data is compiled into the production APK.
- The provider matrix substitutes a failed first lookup with a known public page. It invokes the real recovery and uses the service's existing result handoff to check the files. Direct Instagram and Reddit cases separately exercise their ordinary resolver paths. A matched URL, returned candidate or queued request alone never counts as a saved-file pass.
- For photos the test checks decoded width, height and a distinct pixel. For video it decodes a frame, checks size and colour, selects tracks with Android MediaExtractor and compares SHA-256 digests of the encoded samples with the independent fixture inputs. The 1080p paired sample uses a 661 Hz test tone. A 917 Hz track and a 4K neighboring video must not be selected. Source-silent video must have no audio track.
- One test page contains no initial media URL or media element. JavaScript constructs the URLs and players after the real document loads. Other cases exercise live structured records, explicit request metadata, source sets, inline manifests and conflicting evidence. A separate process-start counter protects the tests against the app's existing daily log cap.
- All times below are observed elapsed milliseconds, including scheduling and the test transfer where applicable. They are examples from this machine. They are not production speed guarantees. The 26,000 ms browser deadline includes queue time. The entire job also includes normal resolution, teardown, storage and test polling.

## Ordered transfers on Android 15

Android 15, API 35, WebView 158.0.8127.94, 720 × 1600 at 300 dpi. The ordinary, passive and dynamic rows each read the primary post once. Some sources also request their separate public embed as part of their normal lookup. The renderer reuses the primary response.

| Controlled case | Browser starts | Job ms | Evidence after saving |
| --- | ---: | ---: | --- |
| Ordinary photo | 0 | 1,766 | 4000 × 3000, no embed |
| Ordinary three-photo album | 0 | 820 | 4000 × 3000, 1600 × 1200, 2048 × 1536 in order |
| Ordinary video | 0 | 820 | 960 × 540 and the exact audio |
| Passive HTML result | 0 | 509 | 4000 × 3000, one post read and one embed |
| Dynamic photo | 1 | 4,405 | A 320 × 240 preview was replaced by the 4000 × 3000 original. No optional caption required. |
| Busy photo | 1 | 4,417 | A 2.1 s delayed original replaced the preview. Saved 4000 × 3000. |
| Structured item | 1 | 2,716 | 4000 × 3000. An unbound record and a different child were ignored. |
| Dynamic video | 1 | 5,571 | 720p appeared first. Saved 1920 × 1080 with matching audio. No transfer of the lower stream or the unrelated 4K player. |
| Temporary player with inline DASH | 1 | 2,439 | 1920 × 1080 with matching audio |
| Temporary player with observed full-file requests | 1 | 2,149 | 1920 × 1080 with matching audio. Discarded range, other asset and wrong timeline. |
| Existing Instagram stream/audio retry | 1 | 4,833 | The first stream was missing required audio. Reused the page and saved the verified 1080p pair. |
| Source-silent video | 1 | 3,660 | 1920 × 1080 without added audio |
| Lazy photos | 1 | 5,419 | 4000 × 3000, 1600 × 1200, 2048 × 1536 |
| Lazy videos | 1 | 6,185 | 1920 × 1080, 960 × 540, 1920 × 1080 with each expected audio track |
| Mixed album opened on slide two | 1 | 8,151 | 4000 × 3000 photo, 1920 × 1080 video and matching audio, 2048 × 1536 photo |
| Numbered slide label starting in the middle | 1 | 4,447 | Three photos in source order without position attributes |
| Unknown count | 1 | 4,595 | Contiguous photos and a verified end |
| Same picture at three distinct child IDs | 1 | 6,012 | Three distinct saved positions at 4000 × 3000 |
| Receipt, double tap and interrupted album | 2 over 2 attempts | 12,017 | Same job after replay and double tap. First saved URI retained. One transfer per original across retry. Existing-file duplicate protected. |

## Access, interrupted jobs and cleanup

The offline Android checks run the same selection, error and cancellation paths. Here a deliberate rejection counts as a pass only with the expected state and zero unrelated files. The caller records a job duration, which can include cleanup after the browser deadline.

| Condition | Browser starts | Job ms | Result |
| --- | --- | --- | --- |
| Offline, timed-out connection, interrupted connection, TLS failure, storage, duplicate, wrong post, challenge, private and interrupted thread | 0 | — | All ten exceptions retained by identity. No document request. |
| Sign-in page, sign-in redirect, explicit denial, conflicting canonical post | 0 | 1,728 / 170 / 178 / 168 | Original failures with no file |
| Rate limit | 0 | 2,149 | Original short passive retry, two reads in total. No escalation. |
| Login appeared in script | 1 | 1,022 | Stopped, zero files |
| Different owner, changed location, conflicting count | 1 each | 1,164 / 1,455 / 1,175 | Stopped before writing |
| Stalled slide, loop, missing end | 1 each | 5,119 / 3,279 / 6,664 | No partial album reported as complete |
| Temporary URL without transferable source, shell without media | 1 each | 26,196 / 26,184 | Both exhausted the bounded attempt with zero files |
| Renderer terminated | 1 | 1,193 | No result appeared after termination. A new photo job acquired the slot and saved successfully. |
| Service stopped | 1 | — | Interrupted, zero transfers, no late event and a released session. Checked separately on the recorded path. |
| Reddit JavaScript gallery, different owner | 1 each | 2,449 / 1,030 | Correct three photos in order for the valid gallery. Rejected the other post. |
| Reddit denial, long rate limit, short wait | 0 | 179 / 184 / 2,300 | The first two made no later page read. The short wait allowed one passive read. |
| Existing partial listing | 1 | 3,208 | Retained the exact available first child and saved 4000 × 3000 then 1600 × 1200. |
| Story negatives | — | — | Eight rejected, including another Story and a feed post with the same ID. No substitution or tab traversal. |
| Local Android image grant | 0 | — | Original 4000 × 3000 image was preserved. |

The existing HTML regression suite passed 216 host checks and all 15 Android cases. It removed all 18 generated outputs. It covers passive recovery, exhausted streams, stale links, an interrupted album, seven ordered photos, short-link redirects and preserving the selected Reddit comment. The old fixture's `browser` counter counts an HTML request with browser headers. It does **not** count a WebView. A native response consisting only of empty HTML tags has no document content to replay, so the old reader can still request its HTML representation. A script-only, metadata-only or sign-in response stays available for verification without refetching it.

## Compatibility on Android 10

API 29, WebView 74.0.3729.185, 720 × 1280 at 320 dpi. The ordinary photo, album and video took 3,158, 3,623 and 2,074 ms. The passive photo took 1,254 ms. Their dimensions, order and audio matched the ordinary cases above. All four used zero WebViews. The original local image also passed. The old WebView lacks the required audio mute feature. Two attempts started the isolated process but refused to open a page. They retained the original failure and left no files or sessions. The normal APK installed, matched its source hash and launched successfully.

## Provider matrix on Android 15

Each number is the elapsed time in milliseconds for **one** scripted recovery with the expected saved output. A dash means the profile did not declare that test kind. These are local, controlled pages with matching host and identity rules. The matrix uses **46 jobs and 57 verified files**, including 13 individual photos, 16 individual videos, 11 two-photo albums and six individual Story items. Fifteen providers are enabled. Kwai stays a draft and is exercised only in the fixture.

The individual and Story photos decoded at 4000 × 3000. Individual and Story videos decoded at 960 × 540 with the matching audio. Every two-photo album decoded at 4000 × 3000 followed by 1600 × 1200. The separate 1080p, mixed and video-album tests above use larger or different inputs.

| Profile | Photo | Video | Album | Story photo | Story video |
| --- | ---: | ---: | ---: | ---: | ---: |
| TikTok | 1,579 | 2,905 | 2,032 | 1,276 | 1,588 |
| Instagram | 1,428 | 1,473 | 1,720 | 1,485 | 1,946 |
| RedNote | 1,207 | 1,514 | 1,732 | — | — |
| Facebook | 1,576 | 1,865 | 2,196 | 1,285 | 1,502 |
| YouTube Shorts and posts | 1,447 | 1,957 | 2,121 | — | — |
| Likee | — | 1,511 | — | — | — |
| Pinterest | 1,393 | 1,561 | — | — | — |
| Threads | 1,749 | 1,419 | 1,804 | — | — |
| X | 1,542 | 2,327 | 3,494 | — | — |
| Douyin | 3,128 | 3,075 | 3,565 | — | — |
| Weibo | 2,098 | 1,530 | 1,956 | — | — |
| Bluesky | 1,225 | 1,423 | 1,696 | — | — |
| Reddit | 1,372 | 1,349 | 1,926 | — | — |
| Snapchat Spotlight | — | 1,513 | — | — | — |
| 9GAG | 1,443 | 1,765 | — | — | — |
| Kwai (draft, fixture only) | — | 1,421 | — | — | — |

An extra unregistered profile declared its URL pattern, approved hosts, selectors and `data-master-file` original attribute. It returned two ordered candidates in one session through the shared engine. That is a configuration test only and does not contribute to the saved-file count. Only the controlled Instagram flow used the overlay. The matrix does not establish that the live sites currently serve the same markup, permit public access or expose a transferable original.

## Storage, network and lifecycle

Android 15 ran two clean sessions in succession. The first check used a document large enough for shared memory and took 4,898 ms, including a competing request which left the queue at 4,003 ms. The second took 941 ms. Both sessions began with no cookies or local storage at the test origin. The seeded default cookie remained unchanged. The viewport had nonzero dimensions, no window and no focus. Its audio mute state was verified. No active session or temporary WebView data or cache directory remained after teardown.

The offline test package ran under an Android VPN interface scoped only to itself. The active transport stayed the same and the test found no process binding. The full-size photo finished in 3,520 ms and the mixed album finished in 4,569 ms, each with one browser session and the same verified output. The interface handled no public packets. This verifies Android's selected transport and storage isolation. It leaves a live public transfer over the physical phone's connection unverified.

## Additional Threads regression

The previous Threads PAGE fixture intentionally returns an empty HTML wrapper to the normal client. The existing browser-header request then returns usable metadata and the original video is saved. An earlier candidate incorrectly reused the empty wrapper. The corrected APK passes this test and the converse scenario. With an executable Threads document and an empty separate embed, the real resolver and service read the post once, read its embed once, opened one private session and saved the 4000 × 3000 original in 4,158 ms. No second page read or lower-resolution transfer occurred. The following Instagram job saved 4000 × 3000 in 3,011 ms.

## Screen and notification comparison

Ten recordings on the same API 35 emulator compare the pre-change and current compiled application code. The test packages add an offline response handler and a controlled Instagram-style feed. They have the same production resources, portrait geometry and notification settings. Each case used one floating-button tap, one Share, one Copy and one accepted job. The matched 118 × 148 pixel arrow region was identical in all ten feed screenshots. The comparator also located the recorded screen states in the videos and checked Android's notification labels and activity destinations. Screen recordings are silent. Playback checks use the test player's advancing position, audio focus and window focus events.

| Recording | Job | Transfer timer | Evidence |
| --- | ---: | ---: | --- |
| before-normal | 3006 | 10,520 ms | Ordinary three-photo completion. The silent result opened Downloads. |
| before-retry | 3010 | 3,032 ms then 7,638 ms | Original failure, then the usual Retry saved all three. |
| active-before | 3022 | 17,216 ms | Delayed ordinary success. Tapping progress opened Downloads. |
| active-normal | 3030 | 18,025 ms | Current ordinary success with the same progress action. |
| active-recovery | 3031 | 20,298 ms | Same active notification and destination during recovery. |
| verified-normal | 3032 | 7,165 ms | All three photos, normal path. |
| verified-recovery | 3033 | 11,184 ms | All three photos, forced recovery. |
| verified-slow | 3034 | 20,135 ms | Scrolled to a second post, played its video, then went Home. No playback focus loss or unrequested foreground transition. Three correct original photos. |
| verified-retry | 3035 | 26,807 ms then 6,493 ms | Same incomplete-album wording as the baseline. Retry reused the row and saved three originals without another Share. |
| verified-stop | 3036 | 5,134 ms | Service stopped during recovery, persisted Interrupted and logged Interrupted. Zero files and zero bytes. Rechecked after 14 seconds. |

Every successful recorded album had the same three verified image sizes in order and 81,173 bytes in total. Android's notification grouping and capture timing differ. Some frames show the existing service summary beside the ongoing job. The job uses the existing silent channel, icon, indeterminate progress, no new actions and the same tap destination. The existing Downloads page can be at different vertical offsets or show a different number of previous test rows. No new visible step, browser status, audio request, permission or error message appeared. The original error was “Instagram did not make all 3 album items available through the public link.”

A separate compiled comparison matched the eight methods for file transfer, candidate inspection, notification construction and opening Downloads. The only changed non-generated methods within `DownloadService` are `runAttempt`, `runDownload` and `resolveWhenConnected`. They connect the existing worker to the recovery lease, the optional lookup and the interruption path.

## Live and physical limits on 25 December

- The ordinary signed APK was installed on both disposable emulators. Android returned the same SHA-256 shown above and opened MainActivity on both. The normal APK had no test instrumentation and did not start a browser on launch.
- **Original Instagram album, job 4902.** Automatic approval review rejected the attempted Android Share handoff on the emulator with “blocked by policy”. The command did not run. There was no live request or new download to assess. The earlier [phone comparison](SUPPORTED_APP_TESTS.md#instagram-connection-comparison) belongs to the pre-change APK. This change cannot establish access to a post that Instagram withholds behind sign-in.
- **HMD Skyline.** The phone ran Android 15 with WebView 159.0.8154.107. Only the earlier isolation prototype ran there. It was muted and detached but Android refused to remove its named browser profile. That approach was replaced by the private-process implementation tested on the emulators. The HMD disconnected and the user marked it unavailable. The regular phone app remains on the original build. When the phone is available, remove the offline test package `com.codex.mediadownloader.pagecheck`, verify the final isolation path and the live three-photo result on the existing connection. Confirm one job, original content, dimensions and cleanup. No live site or physical-device result is counted as passed for the new APK.
- Other providers were tested with controlled pages only. The tests do not establish the behavior of live login gates, protected posts, different markup, regional access or routes on other devices. A poster, opaque blob, unbound track, ambiguous article or unproven album end cannot be used to invent a successful download.

## Acceptance status

| Item | Evidence and limit |
| --- | --- |
| 01 Ordinary success | Passed on controlled direct and passive inputs with zero WebViews. Instagram stream/audio retry used one session. |
| 02 Photo | Passed, decoded 4000 × 3000 after a 320 × 240 preview. |
| 03 Video | Passed, decoded 1080p and matched audio samples. The unrelated 4K player was excluded. |
| 04 Albums | Passed for controlled photos, videos, mixed order, duplicate-looking children, middle entry and unknown count. |
| 05 Identity and completeness | Passed the wrong, missing, looping, changed, incomplete and Story cases. |
| 06 Duplicate and resume | Passed receipt replay, duplicate tap, interrupted album and previously saved post. |
| 07 Privacy and routing | Controlled isolation and per-app transport passed. Live tunneled transfer and final physical-device isolation remain open. |
| 08 Failure and cleanup | Passed the controlled failure, queue, timeout, renderer, cancellation, next job and clean-directory checks. |
| 09 Provider coverage | Controlled saves for every declared profile kind plus local grant. The extra data-only profile was verified through ordered candidates. Live coverage remains open. |
| 10 Visible flow | Passed the recorded emulator comparison on one controlled feed layout. Other native social apps were not re-recorded. |
| 11 Uninterrupted use | Passed playback, scrolling, Home and original-item verification in the controlled slow case. |
| 12 Failure and retry | Passed baseline error comparison, same-job retry and deliberate service interruption. |

This was an internal build. The [next day's phone checks](BACKGROUND_BROWSER_HMD.md) supersede the installation and cleanup status above. No release was published.
