# Background browser stream observation

**26 December 2026 · Media Downloader 2.3.0-dev (87) · Local build**

The selected Instagram album still saved **0 of 3**. Two real runs reached document completion. Neither produced a single eligible image request or matching carousel item. Across nine previous failures there were **zero new files through browser recovery**. With Thunder VPN connected, the normal TikTok lookup identified an existing saved video. The duplicate check correctly kept one copy.

## What changed

The [page monitor](../src/com/codex/mediadownloader/PageLoad.java) combines Android's request callbacks with completed entries reported by the [page script](../assets/recovery.js). It waits for Android to finish the selected main page, the document to report completion and late media to settle. The navigation timing field can be missing. The exact post, selected slide, asset and audio timeline still have to agree. A [failed stream replacement](../src/com/codex/mediadownloader/BrowserReplacements.java) keeps observing the same page if only a smaller or previously tried file is offered. The queue, page load, observation and slide changes share the original deadline.

A request start can fail. A response ending can still describe the wrong item. A matching player record can point at a file that the server refuses. Only the regular downloader can validate and save a file. The diagnostic events count these stages separately and retain no stream addresses. The browser remains off screen and muted, with a disposable profile. It does not force playback, read the source app's session or record the screen.

## HMD Skyline live retries

Android 15, WebView 159.0.8154.107. Each test used **Retry download** on an existing entry in Media Downloader. The first eight retries ran before the requested Thunder connection. Android confirmed an active, validated Thunder connection covering TikTok and Media Downloader before, during and after the TikTok check. Three targeted follow-ups used that active connection. The build and connection both changed between the groups, so these observations cannot isolate the cause of a site response.

`d3ed0397` was the first stream-monitor build. `751e65c2` also handles missing navigation timing and watches for replacement quality. Each row with a browser time ran one session. Requests count page and resource callbacks. Samples are local inspections of that same page. A dash means no browser opened. Times are seconds.

| Job | Source | Build | Load | Browser | Total | Requests / samples | Outcome |
| --- | --- | --- | ---: | ---: | ---: | ---: | --- |
| 4902 | Instagram album | `d3ed0397` | 1.376 | 25.772 | 27.309 | 49 / 106 | Error route, no photos |
| 4874 | Instagram post | `d3ed0397` | 1.351 | 25.954 | 27.225 | 43 / 113 | No verified item |
| 4705 | Instagram Reel | `d3ed0397` | 1.670 | 25.990 | 27.820 | 43 / 103 | No video source |
| 4893 | Threads | `d3ed0397` | Unknown | 26.066 | 27.639 | 26 / 106 | Completion timing missing |
| 4691 | YouTube | `d3ed0397` | 1.682 | 4.355 | 7.848 | 63 / 13 | Failed transfer. Player listed 230,400 pixels against 2,073,600 required. No downgrade saved |
| 3588 | RedNote | `d3ed0397` | — | — | 9.163 | — | Redirect did not establish the selected post |
| 4484 | Facebook Story | `d3ed0397` | — | — | 0.745 | — | Sign-in required |
| 4805 | Reddit | `d3ed0397` | — | — | 1.344 | — | Post identity mismatch |
| 4623 | TikTok | `d3ed0397` | — | — | 8.071 | — | Normal lookup found saved job 4614 |
| 4902 | Instagram album | `751e65c2` | 3.886 | 25.781 | 29.809 | 49 / 92 | Complete document, error route, zero slides |
| 4893 | Threads | `751e65c2` | 4.410 | 26.059 | 28.356 | 27 / 100 | Document complete with no timing value. No selected post appeared |
| 4691 | YouTube | `751e65c2` | 2.383 | 5.209 | 9.470 | 63 / 13 | Lookup recovered a player record. One player, no loaded track. File denied |

The phone had one matching entry for Instagram post `Dg-7o37AK76` with an expected count of three. The public page and embed both returned HTTP 200. Neither provided the photo records. The last check found no saved item references, no saved bytes and no dimensions to compare. Across the eight rendering sessions there were zero qualifying media request addresses and zero eligible response ends. Each session reported cleanup. On YouTube the second run entered recovery during lookup, so the failed-transfer quality wait is verified separately below.

TikTok previously timed out in [52.138 seconds](BACKGROUND_BROWSER_RETEST.md). This retry resolved without starting a WebView. The phone retained the existing 377,331-byte video. A file read verified a decodable 576 × 1024 frame, 271 video samples and 199 audio samples. This is evidence of the existing recording and duplicate handling only. It does not certify the highest available resolution or absence of branding.

## Controlled checks

These use generated files. The service tests run the production code with an offline test transport in a separate package. The [replay instructions](../tests/fixtures/PageRecoveryCheck/README.md) describe the test groups. The elapsed times below include saved-file verification where applicable.

| Scenario | HMD Android 15 | Emulator Android 15 | Verified result |
| --- | ---: | ---: | --- |
| Error page populated after 9.8 s | 12.556 s | 11.989 s | Three distinct originals in order, 4000 × 3000, 1600 × 1200, 2048 × 1536 |
| Original visible for 900 ms | 4.501 s | 4.014 s | Kept the 4000 × 3000 original |
| 175 extra page resources, late video and audio | 5.568 s | 5.089 s | One 1920 × 1080 video and its matching soundtrack. No full transfer of the smaller video or neighboring media |
| Changed post before handoff | 2.868 s | 2.468 s | No file |
| Lower option first, fresh full option after 3.8 s | 6.645 s | 5.546 s | One session, saved 960 × 540 with matching audio |
| 360p only after 1080p failed, 7.5 s test budget | 7.672 s | 7.569 s | One session, no downgrade, cleanup verified |
| Completed responses without native request hints | Passed | Passed | The page received 28,400 video bytes, 33,936 unrelated audio bytes and 33,951 matching audio bytes. Three response ends, correct pair, wrong timeline rejected |

The [completed-response test](../tests/fixtures/PageRecoveryCheck/PageCompletion.java) uses an offline WebView with known response bodies and an empty native request list. It checks real browser resource completion, player metadata, byte counts and candidate identity. A separate end-to-end test verifies the saved 1080p file and audio. Neither test establishes live website access.

### Other checks on the same build

The Android 15 emulator used WebView 158.0.8127.94. Both Android 15 devices passed these service tests. USB disconnected during the HMD's first attempt at the transfer group. After reconnection the group ran again in full.

| Checks | HMD | Emulator |
| --- | --- | --- |
| Ordinary video, photo and album | 0 browser sessions per job | 0 browser sessions per job |
| Mixed album in one browser session | 9.597 s | 7.972 s |
| Album resume across two attempts | 15.499 s | 13.961 s |
| Failed video replaced with 1080p and audio | 4.336 s | 3.490 s |
| Timeout including teardown, zero files | 26.492 s | 26.110 s |
| Cancellation, no late transfer | Passed | Passed |
| Two isolated, muted, unfocused browser sessions, default storage unchanged | Passed | Passed |

The mixed album contained 4000 × 3000, 1920 × 1080 with the matching audio and 2048 × 1536 in that order. Repeated-looking photos kept all three positions. Source-silent video remained silent. Renderer loss, wrong posts, mismatched Story items, missing slides, loops, bare blobs, sign-in and rate limits did not produce files. A later job could acquire a fresh browser slot.

## Build evidence

- Each Android 15 device completed 46 controlled provider cases with 57 verified files. They cover 15 enabled definitions plus the disabled Kwai draft. A separate custom profile returned two ordered candidates. One browser session ran per provider case. The generated outputs were removed. This checks profiles and media handling without contacting each live site.
- Both emulators passed all 15 additional HTML-only fixture cases and each removed 18 generated files. The separate HTML suite explicitly requires an emulator and refused to run on the HMD. The physical device passed the service suite's HTML path. No result from the emulator-only runner counts as a phone pass.
- Android reported zero files owned by either offline test package on the HMD. All temporary packages were removed. At this checkpoint the phone was on Home with Media Downloader's Accessibility service bound, no browser worker running and the requested Thunder connection active.

- The starting APK was `54517af4bc93eea46452112a088265bd77b9bd7748751b4d4eaf6e7eaa8ad290`. The HMD installation matched `751e65c204f04c1d00e1e3b178f7ed6ee49764721e3274165729ce404dbc19f9`.
- Compared with the starting compiled archive, 399 class files matched. All 15 new or different class files belonged to ten fallback components. Only the DEX and inspection script changed in the APK payload. The manifest, normal downloader, provider resolvers, interface and notification code were unchanged for this checkpoint.
- `build.ps1`, signature verification, JavaScript syntax and 77 `test.ps1` invocations passed. Focused runs passed 296 page assertions and 254 HTML fallback checks. The Android offline package contained the same production DEX and inspection script as the APK.
- Android 10, API 29, WebView 74.0.3729.185 passed direct video, photo, album, HTML and local-image checks. Its WebView lacked audio mute support. The app correctly refused two attempts and preserved the original error without a retained session.
- This is a development checkpoint. There was no public release or new screen-recording comparison.
