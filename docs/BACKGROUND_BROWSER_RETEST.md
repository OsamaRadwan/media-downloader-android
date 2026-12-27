# Background browser recovery on the HMD Skyline

26 December 2026 · Local build 2.3.0-dev (87) · Android 15

**The requested Instagram album saved 0 of 3 photos.** No original photo was available to measure. The nine previously unresolved downloads all remained failed. The changes were confined to the fallback and its tests. On both Android devices, the controlled cases saved all three known originals in order.

## Changes

| Failure | Change in the fallback | Limit kept |
| --- | --- | --- |
| A structural lookup failure could prevent recovery from starting. | A specific missing-container result from Threads and a first lookup that exceeded the app deadline on a validated connection can enter one bounded public lookup. A short link must resolve to the exact post before a browser can run. | Login, explicit page denial, rate limits, loss of connectivity, conflicting identities, cancellation and interrupted transfers keep their existing behavior. |
| The browser could reproduce an unusable native response or miss a carousel without numbered controls. | Inspect verified same-post embed data. Reuse usable HTML. For an empty native response that qualifies, load the exact post directly once. Check delayed media, links within neighboring posts, horizontal strips and ordered full-size versions. Allow time for the page to replace an initial error with real data. | No speculative navigation, scraping adjacent posts, unverified album cover or partial album success. A public error page cannot establish why a post is unavailable. |
| Expired file addresses could exhaust the existing HTML checks without examining the live player. | Keep the fresh public lookup for expired files. Before any bytes are saved, the remaining browser allowance can inspect the public player for an untried direct stream belonging to the selected video. | No second browser session, reuse of a failed address, lower-resolution replacement or change to the transfer code. |

[Recovery decisions](../src/com/codex/mediadownloader/PageRecovery.java) · [Page inspection](../assets/recovery.js) · [Eligibility](../src/com/codex/mediadownloader/PageOutcome.java) · [Offline case definitions](../tests/fixtures/PageRecoveryCheck/PageLayouts.java)

## Actual phone retries

The [previous HMD run](BACKGROUND_BROWSER_HMD.md) had six ordinary completions among 15 old failures. This run used **Retry download** on the other nine existing entries, one at a time, in Media Downloader. It did not submit a new link, change the phone's connection or use a personal session. The history check found no saved file reference or downloaded bytes for any of the nine.

The table gives the most recent retry of each job. The initial nine ran on `a46b463d…`. Targeted reruns on `28a43929…` covered YouTube, Threads and RedNote. The final APK `54517af4…` repeated Threads, RedNote and the original Instagram album. The six other jobs were not all repeated on the last binary. A dash means no rendering session started.

| Job | App | APK prefix | Browser time | Total | Last result |
| --- | --- | --- | ---: | ---: | --- |
| 4902 | Instagram album | `54517af4` | 10.381 s | 12.612 s | The selected post returned an error page. The embed and browser exposed no originals. |
| 4874 | Instagram post | `a46b463d` | 9.419 s | 10.269 s | No verified media on the page, embed or fresh browser load. |
| 4705 | Instagram Reel | `a46b463d` | 9.525 s | 10.766 s | The Reel, post and embed returned documents. No video was identified. |
| 4893 | Threads | `54517af4` | 26.036 s | 27.174 s | The corrected path reached the browser. No verifiable post container appeared in 115 observations. |
| 3588 | RedNote | `54517af4` | — | 9.611 s | The redirect chain ended at an error destination without the selected ID. |
| 4623 | TikTok | `a46b463d` | — | 52.138 s | The original deadline expired. The bounded public short-link request also failed before reaching an exact post. |
| 4691 | YouTube | `28a43929` | 2.798 s | 6.967 s | The full stream returned HTTP 403. The player matched the video, but its one usable direct option listed 230,400 pixels against the required 2,073,600. No downgrade was saved. |
| 4484 | Facebook Story | `a46b463d` | — | 0.716 s | Sign-in required. Recovery stopped. |
| 4805 | Reddit | `a46b463d` | — | 1.384 s | The returned post identity conflicted with the saved target. Recovery stopped. |

### The requested three photos

The phone had exactly one entry matching the original clean link, job 4902, with an expected count of three. Both the initial page and embed returned HTTP 200. That status described the document request. Instagram identified an error route for the selected post and supplied no matching album record. The last regular retry used one fresh browser session, 38 observations, 47 page and resource requests, zero slides, zero moves and zero bytes. The previous APK took 27.746 seconds for the same outcome.

A separate test-only check rendered the official same-ID embed at its own address. It found no media tags, source sets, album record or matching numeric media ID. Both observed image requests were website resources. All four file-like references in the markup pointed to static resources, with zero photo URLs for the post. The Threads embed also supplied no media tags or verified assets. These read-only checks made no transfer and added no history entry. The evidence does not distinguish deletion, privacy settings or a temporary site response.

## Controlled Android checks

The offline test package uses the production DEX and browser script. Its test pages and files are generated locally. It has no Internet permission. Both Android 15 runs passed all five groups, including the expected refusals.

| Test | HMD Skyline · WebView 159.0.8154.107 | Emulator · WebView 158.0.8127.94 |
| --- | ---: | ---: |
| Complete same-post embed, zero browser sessions | 0.679 s | 0.432 s |
| Album record added by script after an initial error | 4.245 s | 3.886 s |
| Unnumbered strip starting on slide two | 6.604 s | 6.043 s |
| Exact link among neighboring posts | 6.992 s | 5.662 s |
| Missing Threads container, followed by recoverable content | 6.695 s | 5.723 s |
| Replacement file from the player, 960 × 540 with matching audio | 2.921 s | 2.283 s |
| Mixed photo, 1920 × 1080 video with matching audio, photo | 5.752 s | 4.235 s |
| Interruption followed by resume, each file fetched once | 8.493 s | 6.829 s |
| Provider matrix, 46 cases and 57 verified files per device | 1.648–2.509 s each | 0.979–1.923 s each |

The first five rows reopened and checked the distinct three photos at **4000 × 3000, 1600 × 1200 and 2048 × 1536** in that order. Those dimensions belong to the test images only. The four scripted album cases used one browser session each. The matching full-size image, video and audio checks use known content, so a different recommendation or an earlier file cannot satisfy the test.

- The provider matrix used one session per case. Photo, video and album coverage included Instagram, Facebook, TikTok, RedNote, Threads, Reddit, YouTube, X, Douyin, Weibo and Bluesky. The first three also exercised exact photo and video Stories. Pinterest and 9GAG covered photos and videos. Likee, Snapchat and the disabled Kwai draft covered video. A separate configuration-only provider returned two ordered candidates. The draft stayed disabled in the app.
- Direct successes and complete HTML skipped rendering. The suite rejected four ambiguous or incomplete strips, eight wrong-Story cases and ten ineligible outcomes. It exercised a local image grant, mixed media, silent video, matching 1080p audio, unknown counts, repeated pictures, cancellation, timeouts, renderer loss and subsequent recovery. Two isolated sessions left the default profile intact. The queue wait was 4.002 seconds on both devices.
- The separate emulator HTML suite exposed an expired-file regression during development. Restoring the fresh listing lookup fixed it. The last run passed 15 cases, reported zero failures and removed 18 generated files.
- These were fallback checks after capture. No native feed navigation, changes to the account or connection, or full screen-recording release comparison were performed in this run. [Reproduction steps](../tests/fixtures/PageRecoveryCheck/README.md).

## Build integrity and cleanup

- The baseline APK was `1a88f37c9c57e1bd66ef5058194f161770e4b7a289429cfc7a11c13aa110d8ef`. The installed [local APK](../MediaDownloader.apk) is `54517af4bc93eea46452112a088265bd77b9bd7748751b4d4eaf6e7eaa8ad290`. The APK verifier confirmed alignment and the existing development signature.
- Compared with the immediate pre-change snapshot, 387 compiled classes were identical. All 24 changed or added class entries came from 17 fallback components. The only changed APK payloads outside signing metadata were `classes.dex` and `assets/recovery.js`. The manifest, normal resolvers, service, targeting, transfers, file naming, storage and notifications were unchanged. The offline fixture and the installed APK had the same production DEX and script bytes.
- All 77 host test commands passed, including 264 page-sequence assertions. A separate run passed 254 HTML fallback checks. The Android test versions and actual installed package hash were verified.
- Both temporary packages were removed from the HMD. After reinstalling the same verified build in place, the phone showed the accessibility service enabled, bound and running, no pending bind or crash, notifications granted and no browser worker. The phone was returned to Home. The test emulator was cleaned up and stopped.
- The local evidence directory is `build/fallback-recovery-20261226`. No release was published.
