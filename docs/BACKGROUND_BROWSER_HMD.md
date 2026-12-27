# Background browser fallback on the HMD Skyline

26 December 2026 · Android 15 · WebView 159.0.8154.107 · Media Downloader 2.3.0-dev (87)

**The requested Instagram post is still at 0 of 3 photos on both builds.** Instagram supplied an error page. None of its photo dimensions were available. The phone did save all three known originals from the separate controlled album.

Six of 15 distinct failed jobs saved files through ordinary resolution. Five reached HTML recovery, including three that also opened the private browser. Four stopped before fallback. No real failed job in this sample completed through either fallback. The additional retry of the selected album on the corrected build reused its existing record.

| Installed build | APK SHA-256 verified on the phone | Scope |
| --- | --- | --- |
| First | `9ec78825d0e9e2e34ea55f3c3f2441df26c4ffedbd15a7bd14c7190141ccfa85` | 15 retries, public comparisons and recovery tests |
| Corrected | `1a88f37c9c57e1bd66ef5058194f161770e4b7a289429cfc7a11c13aa110d8ef` | Original job again, a real public album comparison, and Android regression tests |

Both were installed in place. The normal download code, configuration, network route, permissions and sign-in settings stayed unchanged. No new release was published.

## The original Instagram album

- Job 4902 still had the same clean post link and expected three items. There was exactly one matching record and no saved file references after Retry.
- The post and embed both returned HTTP 200. The app detected Instagram's error page for the selected album. The exact page contained no matching numeric media ID, carousel record, image rendition list, original photo link or post article in the fields checked. HTTP 200 only establishes that a document arrived.
- The browser reused the document. It made 12 observed requests including the document, found no verified item or slide, performed zero carousel moves and released its temporary profile. Its 26,148 ms included cleanup. The first job ended in 27,772 ms with the original error and zero bytes. On the corrected APK the same job took 27,746 ms, including 26,154 ms in browser recovery. Again there were 12 requests, zero moves, zero items, zero bytes and successful cleanup.
- Separate read-only sampling saw no usable media during 9.7 seconds of page execution. Another Instagram album on the same phone returned its two expected items normally. The evidence does not establish why Instagram served the error page or whether the post is private, removed or temporarily unavailable.
- The controlled three-photo case below uses generated pictures. Its dimensions do not describe this post.

## Retry on the regular app

On the first build each row used **Retry download** on an existing failed job, one at a time in Media Downloader. This checks what happens after the original link has been captured. No source-app Share action, login, post creation or new link submission was needed. The seven sources below were the only ones with failed jobs in this history. This sample does not measure the success rate across all posts.

| App and job | What happened on the phone | Recovery used | Job time |
| --- | --- | --- | ---: |
| Instagram 4902 | Three-photo album. No items or bytes | HTML then browser | 27.772 s |
| Threads 4893 | Page and embed responded. Post unavailable publicly | None | 0.908 s |
| Threads 4699 | Earlier rate limit. Saved one 1264 × 1685 photo | None | 2.232 s |
| Reddit 4878 | Verified the listing and saved 20 photos | None | 7.099 s |
| Reddit 4827 | Followed the verified redirect and saved a 1080 × 1350 photo | None | 2.048 s |
| RedNote 4694 | Saved 720 × 1280 AVC video with AAC | None | 16.494 s |
| RedNote 3588 | No usable public post | HTML only | 6.850 s |
| TikTok 4623 | Request timed out before a usable page arrived | None | 40.215 s |
| YouTube 4691 | Full stream returned HTTP 403. No replacement | HTML stream retry | 3.021 s |
| YouTube 4659 | Saved 1080 × 1920 AVC video with AAC | None | 3.593 s |
| Instagram 4874 | Page and embed responded. No usable media | HTML then browser | 27.333 s |
| Facebook 4484 | Story still required sign-in | None | 0.766 s |
| Instagram 4705 | Earlier rate limit. Now a Reel, post and embed response with no usable media | HTML then browser | 28.042 s |
| Instagram 3056 | Saved 720 × 1280 AVC video with no audio track | None | 3.932 s |
| Reddit 4805 | Post identity mismatch. Saved nothing | None | 2.139 s |

The three live browser attempts each used one worker. The two additional Instagram jobs reported 26,168 ms and 26,163 ms in recovery. Each observed 12 requests, zero verified items and zero moves. All three reported cleanup. A missing complete album was never accepted as one image.

## Saved-file checks

The six completions yielded **25 distinct files totaling 22,068,912 bytes**. A test-only reader opened the actual Android media references. The sum of the file sizes agreed with the job's byte counter for each completion. The 22 photos decoded in full and their dimensions agreed with the dimensions stored by Media Downloader. Some Reddit feeds listed only a width or no dimensions. These checks establish the saved sizes without claiming access to larger unpublished renditions.

| Job | File bytes | Checks on the saved file or album |
| --- | ---: | --- |
| Threads 4699 | 162,214 | 1264 × 1685 |
| Reddit 4878 | 2,777,393 | All 20 positions decoded. Largest by area was 1365 × 2048 |
| Reddit 4827 | 100,239 | 1080 × 1350 |
| RedNote 4694 | 14,465,723 | Decoded 720 × 1280 frame. Read 2,159 video and 1,553 audio samples |
| YouTube 4659 | 1,764,169 | Decoded 1080 × 1920 frame. Read 1,062 video and 1,528 audio samples |
| Instagram 3056 | 2,799,174 | Decoded 720 × 1280 frame. Read 468 video samples, no audio track |

The Instagram file is silent. The [Instagram reader](../src/com/codex/mediadownloader/InstagramResolver.java) allows a silent candidate when the provider explicitly indicates no audio and its manifest has no audio. The [file check](../src/com/codex/mediadownloader/MediaMux.java) normally rejects a missing audio track. The file check confirms a silent save. It provides no evidence of recovered audio.

## Comparison with previous successful posts

The signed diagnostic ran public lookups against existing clean links and compared the returned media ID and item count with the corresponding completed record. It did not submit a request to Downloads or transfer another copy. Seven of eleven matched. These checks include every enabled provider with no failed job available for Retry. They test link processing even where the native social app was absent.

| App | Previous job | Current public lookup |
| --- | ---: | --- |
| Instagram | 4895 | Two items matched |
| Facebook | 4697 | One item matched |
| 9GAG | 4739 | One item matched through ordinary resolution despite intermediate 403 and 404 responses |
| X | 4683 | HTTP 403 |
| Pinterest | 4670 | One item matched |
| Likee | 4673 | HTTP 307. Redirect validation failed |
| Douyin | 4674 | One item matched |
| Weibo | 4675 | Three items matched |
| Bluesky | 4671 | Two items matched |
| Snapchat Spotlight | 4688 | HTTP 403 |
| TikTok | 4862 | Existing four-photo link timed out in 40.016 s |

Kwai is a disabled draft and was left disabled. Likee, Douyin, Weibo, Bluesky and Snapchat were absent as native apps. Their links were tested on the HMD inside the downloader.

## Testing public pages after a simulated failure

These tests used transient in-memory records on the phone. They checked candidate identities and did not create Downloads entries. **Only the first lookup result was withheld in the test harness.** A successful ordinary lookup in the actual app still returns immediately. The harness never forces recovery into a running user job.

| Source | No initial document available, first APK | Retain the verified initial document, first APK |
| --- | --- | --- |
| Instagram 4895 | Browser found no verified items | The owner-prefixed social link conflicted with the canonical link. Corrected below |
| Threads 4699 | Browser found no verified items | HTML recovered the exact post and its one matching child |
| Pinterest 4670 | Browser found no verified item | Browser found no verified item |
| Facebook 4697 | HTTP 400. No browser | Not repeated |
| Bluesky 4671 | No verified HTML replacement | Ordinary lookup matched two items, no exact HTML to replay |
| Douyin 4674 | Session did not reach a usable sample. Final check found no retained profile | Not repeated |
| Weibo 4675 | No verified HTML replacement | Browser found no verified item |
| RedNote 4694 | No verified HTML replacement | Public page read failed before the simulated gap |

The first exercise returned zero matches on eight public links. In the second, four usable public documents reached the simulated gap and one returned a verified result. These are different inputs from the offline known-media tests. They show why provider coverage in a test package cannot guarantee live recovery. A denial or absence of a verified document is not evidence of a selector bug.

### Instagram metadata correction

One real two-photo album had a canonical link of the form `/p/{code}/` and an Open Graph link of the form `/{creator}/p/{code}/`. Both named the selected post. Its embedded owner agreed with the second URL. The previous fallback rejected this page as a conflict. The normal downloader already handled the album.

The fallback now permits the passive HTML reader to check that exact combination. It requires an independently verified canonical link, a same-host HTTPS metadata link with the same path and post ID after the handle, and a complete identity-checked album with a matching owner. The additional URL cannot become a navigation destination. It cannot authorize a redirect, single photo, Story, scripted lookup or a different account. The fix adds no extra request.

On the HMD the first build rejected the real document. Substituting just the equivalent metadata link in a separate in-memory diagnostic copy returned both items. With the corrected APK the **unaltered public document** returned the correct post and both child IDs in order through HTML, without opening a browser. The comparison used the previous saved record for identity. It made no new transfer. This result concerns job 4895 only.

The text `httpErrorPage` can also appear in shared page code on a working post. It is insufficient by itself to classify a post as unavailable. For job 4902 the ordinary reader associated the error route with the selected post and could find no corresponding product. The metadata correction cannot supply missing originals.

## Controlled Android checks on the corrected APK

The separate offline test package contains the same production DEX and inspection asset as the installed build. It has no Internet permission. It supplies controlled documents with generated original images, previews, videos and audio. Each profile case starts with a missing primary listing and must save verified files using the existing download service. Photos are checked by size and content. Videos are checked by decoding a frame and comparing encoded samples. Test outputs are removed by the fixture.

The matrix passed twice, once per build. The corrected run saved **57 files in 46 cases**. Each number below is one measured job in milliseconds on the HMD. A dash means this profile has no corresponding test case. Single photos and Story photos were 4000 × 3000. The two-photo albums preserved 4000 × 3000 followed by 1600 × 1200. Videos and Story videos were 960 × 540 with matching audio. The extra unregistered profile returned two ordered candidates and is excluded from the file count.

| Provider | Photo | Video | Album | Story photo | Story video |
| --- | ---: | ---: | ---: | ---: | ---: |
| Instagram | 1722 | 2134 | 2321 | 1709 | 1942 |
| TikTok | 1525 | 1739 | 2185 | 1630 | 1891 |
| RedNote | 1661 | 2114 | 2320 | — | — |
| Threads | 1749 | 2066 | 2256 | — | — |
| Reddit | 1662 | 1782 | 2265 | — | — |
| Facebook | 1705 | 2068 | 2358 | 1722 | 2010 |
| YouTube Shorts and posts | 1798 | 1853 | 2146 | — | — |
| Pinterest | 1551 | 2040 | — | — | — |
| 9GAG | 1743 | 1846 | — | — | — |
| X | 1721 | 1986 | 2190 | — | — |
| Likee | — | 1234 | — | — | — |
| Douyin | 1649 | 1926 | 2274 | — | — |
| Weibo | 1652 | 1679 | 2236 | — | — |
| Bluesky | 1680 | 1987 | 2337 | — | — |
| Snapchat Spotlight | — | 2074 | — | — | — |
| Kwai (disabled draft) | — | 1228 | — | — | — |

### Additional cases outside the provider matrix

| Case | Browser sessions | Job time | Saved result |
| --- | ---: | ---: | --- |
| Normal three-photo album | 0 | 620 ms | 4000 × 3000, 1600 × 1200, 2048 × 1536 |
| HTML photo | 0 | 495 ms | 4000 × 3000 |
| Creator-prefixed three-photo album with a simulated initial failure | 0 | 948 ms | Same three original sizes, positions and child IDs |
| Dynamic three-photo album | 1 | 4,254 ms | Same three original sizes in order |
| Mixed album | 1 | 5,518 ms | 4000 × 3000, 1920 × 1080 with matching audio, 2048 × 1536 |
| Earlier stream without required audio | 1 | 3,355 ms | 1920 × 1080 with matching audio |
| Source-silent video | 1 | 2,785 ms | 1920 × 1080 without audio |
| Interrupted album and retry | 1 per attempt | 8,337 ms combined | Each of the three files transferred once |
| Cancellation | 1 | — | No transfer or late result |

Two isolated browser sessions passed with mute enabled, no attached window, no focus and no retained temporary profile. The test measured a 4,002 ms wait for the occupied session. Ten ineligible cases preserved their original failure with no document read or session. Eight off-target Story cases were rejected.

The corrected build also passed 19 deliberate failure cases. Login, sign-in, access denial, rate limit, invalid initial identity and ineligible Reddit lookups skipped the renderer. Scripted login, renderer loss, changing or contradictory identities, a wrong Reddit card, a stalled or looping album, an unconfirmed ending, an unbound player and a timeout all saved zero files. A fresh photo succeeded after failure. A separate Threads recovery saved the original 4000 × 3000 photo in 2,911 ms. An Android content grant preserved the original without any browser session.

### Build and reproducibility

The 77 host commands passed, including 227 page-sequence assertions. The separate HTML suite passed 236 checks. Before the change a test with both Instagram links failed at `BrowserDocument.verify`. The corrected tests cover both metadata orders, inconsistent authors and hosts, changed post IDs, missing canonical links, login gates, duplicate children and untrusted links.

The compiled comparison found 403 identical class files. The five changed class files came from [BrowserPost](../src/com/codex/mediadownloader/BrowserPost.java), [BrowserDocument](../src/com/codex/mediadownloader/BrowserDocument.java), [PageOutcome](../src/com/codex/mediadownloader/PageOutcome.java) and [PageRecovery](../src/com/codex/mediadownloader/PageRecovery.java). Only `classes.dex` changed among APK entries excluding signing metadata. The test package used that same DEX. The normal service, app UI, permissions, targeting, routing, assets, file naming and transfer code were unchanged.

For the controlled procedure see the [test instructions](../tests/fixtures/PageRecoveryCheck/README.md) and [earlier emulator report](BACKGROUND_BROWSER_VERIFICATION.md). The physical checks exercised the downloader and its test packages. This run did not repeat native feed navigation for each source. All real public requests used the phone's existing connection. No personal session or third-party lookup was used.

### Separate emulator check and cleanup

The legacy HTML test package requires an emulator. Its hardware guard stopped it on the phone before running any case. The Android 15 test emulator with WebView 158.0.8127.94 then passed all 15 cases, including a seven-item recovery, interrupted and renewed transfers, blocked responses, identity checks and Reddit comment handling. It removed all 18 generated files. That older suite counts an HTML lookup as a browser request. It does not measure WebView starts.

On the same emulator, the new creator-prefixed three-photo fixture saved all three expected files in 1,039 ms without opening a browser. The normal, partial, scripted and mixed album cases also passed. The temporary packages were removed and the test emulator was shut down.

Android stopped the target process during diagnostic instrumentation. After restoring the same signed APK, Android reported the Accessibility service enabled and bound, with no crash or pending bind. The overlay service was running, notifications were granted and no browser worker remained. No test helper was left installed on the HMD. The phone was returned to Home with its existing data and the successful retry files intact. Temporary screenshots were removed. The local evidence archive excludes account details, post URLs, screenshots, original media and credentials.
