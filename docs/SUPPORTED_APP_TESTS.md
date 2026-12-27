# Supported apps and test results

**27 December 2026 · [Android v2.3.0 (88)](releases/v2.3.0.md)**

The [source registry](../src/com/codex/mediadownloader/SourceControlCatalog.java) and [public source definitions](../src/com/codex/mediadownloader/PublicSource.java) provide **15 enabled profiles and one draft**. The executable code and resources in v2.3.0 match the final 2.3.0-dev build tested on the HMD and Android 10 emulator. The [table by app](#at-a-glance) includes earlier builds, controlled tests and public links. A previous phone success can coexist with a failed transfer in the latest run.

## Redownload details

**27 December · HMD Skyline and Android 10 emulator.** [Six existing MP4s and two separate test clips](TIKTOK_PLAYBACK_SELECTION.md#redownload-quality-and-file-details) were checked in Media Downloader. All six decoded to the end with stereo audio. Five kept their recorded resolution and size. The sixth moved from 720p H.264 to a smaller 1080p H.265 file. The final APK updated the open cards on both test clips and rejected a lower-resolution replacement. The emulator restored the saved file details after an interruption. The history and display logic applies to single videos across sources. The phone checks covered TikTok.

## TikTok download modes and Download again

**27 December · HMD Skyline.** The [eight-post test record](TIKTOK_PLAYBACK_SELECTION.md#two-download-modes-on-the-hmd) covers real arrow taps across development builds. The final APK used both positions of the Settings switch on fresh posts, verified three full-resolution replacements in place and stopped a duplicate at zero transferred media bytes. Six final files reached 1080p, one reached 720p and one reached 576p. Each matched its highest listed playback resolution. All eight decoded with stereo AAC. No TikTok watermark was visible in sampled frames. The live replacement check covered TikTok only.

## Background browser fallback

**26 December · [Page completion and stream tracking](BACKGROUND_BROWSER_STREAMS.md).** All nine previously failed entries were checked. With Thunder connected, the normal TikTok path found an existing 576 × 1024 file with verified audio. The other eight remained unavailable. The original Instagram album exposed no images across two completed page loads. The HMD and Android 15 emulator both verified real response ends in offline WebView, the delayed three-photo album, matching 1080p audio and refusal of a smaller replacement.

**26 December · Follow-up on the same HMD.** The [fallback correction report](BACKGROUND_BROWSER_RETEST.md) covers the nine jobs left unresolved by the earlier run. None saved a file on retry. The original three-photo Instagram post still returned an error. Five controlled three-photo layouts saved their known originals on the HMD and the emulator. These tests use generated images. They cannot establish the dimensions of the live album.

**26 December · HMD Skyline.** The [physical test report](BACKGROUND_BROWSER_HMD.md) lists each retry and provider separately. Six of 15 failed jobs saved 25 files on the normal path. No live failed job completed through browser recovery. The original Instagram album remained at 0/3 on both tested builds. A separate real album exposed a creator-prefixed link issue. The corrected HTML reader recovered both matching child IDs when tested with a simulated lookup failure. The 46 controlled provider cases saved 57 verified files on each build.

The [controlled browser report](BACKGROUND_BROWSER_VERIFICATION.md) covers the built-in source definitions and the saved photo, video, album, Story and retry checks. These use local pages and known assets on Android. The provider tests force an initial listing gap. They measure the shared fallback and the existing save path. They do not establish that a live website currently exposes the same records. Kwai remains a disabled draft. See the report separately for physical-device and live-site results.

## Instagram connection comparison

**25 December 2026 · HMD Skyline · Android 15 · APK `f0c12f18…`.** Both runs used Retry on the same three-photo Instagram album (job 4902), the same Wi-Fi network and the same app process. Android confirmed Media Downloader used SuperVPN in the first run and direct Wi-Fi in the second. Instagram itself was outside the tunnel throughout.

| Connection | Public page and embed | Browser fallback | Saved | Elapsed |
| --- | --- | --- | --- | --- |
| SuperVPN US | Both HTTP 200, no originals | HTTP 302 to Instagram sign-in | 0/3, 0 bytes | 3.016 s |
| Direct Wi-Fi | Both HTTP 200, no originals | `IOException` without a recorded HTTP status | 0/3, 0 bytes | 1.790 s |

No matching file was found in Downloads, so the resolution of all three photos remains unverified. Disabling the VPN did not restore access. The Wi-Fi error alone cannot establish whether Instagram required sign-in on that route. After the test, SuperVPN showed US connected and Android confirmed a validated tunnel with the original app list and underlying Wi-Fi.

## Instagram album browser recovery

**25 December 2026 · HMD Skyline · Android 15 · local APK `f0c12f18…`.** The actual selected post is still **0/3**. Instagram’s browser response pointed to sign-in before a media document was available. The browser did not follow that redirect. The result does not establish whether the post was deleted or private. No source dimensions were available for these photos.

| Check | Observed result |
| --- | --- |
| Same post, live arrow | Share and Copy took 1,038 ms. The app reused job 4902 with three expected items. |
| Normal requests | Both page and embed returned HTTP 200 documents with no usable media. |
| Browser recovery | One attempt started, then the server returned HTTP 302 to Instagram sign-in. The job ended in 1,864 ms with zero transferred bytes. The connection and sign-in state remained unchanged. |
| Independent browser checks | The mobile document, captioned embed, desktop document and original share address all redirected to sign-in. Only the clean post address is used in the production fallback. |
| Download history and storage | The exact shortcode returned one album card. Its expanded error reported sign-in and three unavailable items. Retry and Open in Instagram were visible. No matching file existed in Downloads. |
| Automated checks | All 76 host commands, 216 browser checks and 59 Android groups passed. The browser tests cover current and legacy listings, the original count, malformed or partial items, signed-out redirects, eligibility and host validation. |

**Isolated Android transfer.** A separate test package without Internet permission ran the production DEX on the same HMD. Two simulated normal responses supplied no files. One browser response supplied three distinct photos with preview alternatives. The app transferred each original once. Before tagging, each file matched the fixture bytes. After tagging, Android decoded 1440 × 1800, 2048 × 1536 and 1080 × 1350 with the expected content. A deliberately smaller replacement for a listed original was rejected. These are fixture dimensions only. Test files remained in private storage and the runner was removed.

## Instagram three-photo retry

**25 December 2026 · HMD Skyline · Android 15 · local APK `e0f06b27…`.** The live result is **0 of 3**. The signed-in Instagram viewer showed photos 1, 2 and 3. Android's Share preview on the third item supplied the same post link with a different slide index and no image file. The public page contained one reference to the selected shortcode, in the error route, and no numeric media ID or ordered media listing. There was no source resolution to measure.

| Check | Result |
| --- | --- |
| Earlier behavior | The selected nested carousel lost its count. Job 4902 attempted single-video recovery and failed. |
| Final arrow test, same post | The original job received three expected items. Share and Copy took 1,038 ms. The direct lookup ended after 2,269 ms with zero bytes. No browser attempt or duplicate job appeared. |
| Public responses | Both the post and embed returned HTTP 200. The first document identified the selected error route. The second provided no usable media. Neither a private account nor deletion was established. |
| Independent first-party checks | The original link, clean link, indexed link, alternate permalink and captioned embed supplied no verified originals. The direct image address returned 404 and the media information request returned 401. These extra checks were diagnostic only. |
| Subsequent retry | The same job still expected three items and reached the same public album error in 1,856 ms. |
| Automated checks | All 76 host commands and all 59 offline Android groups passed. The separate host recovery suite passed 179 checks. Cases include a long setup block, a cover before a complete album, a truncated list, a valid embed after an exact error, an unrelated error, a later restriction, a rate limit and duplicate protection. |

**Controlled transfer only.** An isolated test package with the identical application DEX and no Internet permission supplied a local response with three distinct PNGs and smaller alternatives. One listing and three original transfers completed. The files in private test storage matched the source bytes before metadata. After metadata writing, Android decoded each image at its original dimensions and verified distinct content. A separate smaller file advertised as full size was rejected. The test package and private files were removed. These measurements apply only to the controlled files.

| Controlled item | Original and decoded size |
| --- | --- |
| 1 | 1440 × 1800 |
| 2 | 2048 × 1536 |
| 3 | 1080 × 1350 |

## Instagram direct downloads · 25 December 2026

### HMD Skyline · Android 15

Installed `2.3.0-dev (87)` in place and matched the installed APK to the [signed build](architecture.md#instagram-direct-public-downloads). On Instagram Home, the floating arrow ran Share and Copy once for each of three existing posts. The sheet closed on the same post. The other four checks used Retry on earlier failed Instagram jobs in Downloads. They tested the original links without repeating capture.

| Job | Started from | Saved and decoded | Bytes | Job time (ms) |
| ---: | --- | --- | ---: | ---: |
| 4899 | Home · photo | 1439 × 1387 | 391,876 | 2,533 |
| 4900 | Home · Reel | 720 × 1280, 272 frames and AAC audio | 2,292,088 | 4,029 |
| 4901 | Home · album, slide 2 | 5/5 photos in order, from 1568 × 2081 to 3084 × 4095 | 1,992,754 | 11,377 |
| 4895 | Retry · Swan Nebula album | 2/2 photos, both 1080 × 1080 | 2,162,465 | 4,999 |
| 4892 | Retry · photo | 1440 × 1440 | 342,770 | 2,071 |
| 4891 | Retry · Reel | 720 × 1280, 216 frames and AAC audio | 885,004 | 2,899 |
| 4890 | Retry · photo | 3024 × 4032 | 647,681 | 2,134 |

All seven jobs used the existing connection. Each logged one successful HTTP 200 post page and `instagram.resolved source=page`. No job used an embed or the browser fallback. Media requests were separate from the page lookup, including one header range check per photo. Times are the downloader’s elapsed job times.

The 12 published files totalled 8,714,638 bytes. All had distinct SHA-256 hashes and decoded fully with clean links matching the expected post IDs. Both MP4s contained H.264 video and AAC audio. All ten JPEGs matched the dimensions listed by Instagram. The fresh downloads also matched the visible feed content, including each slide of job 4901 in order (2835 × 3764, 3084 × 4095, 2342 × 3109, 1568 × 2081 and 3024 × 4015).

### Reel resolution and failed post checks

The HMD ran the signed build above on its existing connection. The test read public responses through Media Downloader’s own network settings and inspected MP4 headers. It did not use either browser recovery path, sign in, change an existing file or submit a duplicate download.

| Job | Direct Reel and post pages | Separate public embed check |
| ---: | --- | --- |
| 4900 | 720 × 1280 MP4 with audio. DASH video at 720 × 1280 and 360 × 640 with a separate audio option. | Listed 640 × 1136. The actual MP4 header measured 720 × 1280 with audio. |
| 4891 | 720 × 1280 MP4 with audio. DASH video at 720 × 1280 and 360 × 640 with a separate audio option. | Metadata reported 1290 × 2294. No video URL, MP4 or DASH manifest was present in that response. |

For each Reel, all three distinct stream sizes were verified by header reads. Both page types listed the same DASH sizes. Advertising the phone’s actual screen density, width and supported video codecs did not increase either listing. An earlier phone job (4769) had saved 1080 × 1920. Its public page now listed up to 720 × 1280, and the older direct request settings led to a sign-in redirect. The tests do not establish the original upload quality.

Two controlled in-memory listings on the HMD supplied 1080 × 1920 and 2160 × 3840 video with paired audio alongside 720p choices. The installed resolver and stream selection code chose the higher option in each test. These were selection tests only. Neither live Reel exposed such a stream. All 76 host test commands also passed.

**Separate failed Instagram post, job 4902.** The failed card’s Open in Instagram link opened a three-item carousel on the HMD. Instagram showed “Photo 1 of 3” on the selected post. The three attempts in the earlier report stopped before transfer. A fresh anonymous response returned HTTP 200 but identified the exact requested path as `httpErrorPage` with `failure_reason` and `restricted_age` both null. The generic embed notice did not establish deletion or a private account. The saved job recorded `expectedMediaCount=0`, so the public lookup failure led to single-video recovery. Its error on the download card was misleading. Opening the post in the signed-in app succeeded. The download remains failed.

The first test run briefly lost name resolution while the instrumented app was starting. A subsequent run allowed startup to finish before the checks. After removing the test runner, the identical APK was installed in place to reconnect the overlay service. Its SHA-256 matched the starting build and the service was confirmed bound.

### Emulator checks

Local APK `4f6d2a65…`. Two clean emulators ran the production downloader on Android 10 and Android 15. An Android test runner passed existing clean links from earlier HMD feed tests into the normal download queue. Each job used one public post page, zero embeds and zero browser calls. All files were new. Each set totalled 6,441,845 bytes.

| Existing post | Verified on both Android versions | Files per device |
| --- | --- | ---: |
| Reel `DgTAKv9BcHb` | 720 × 1280 H.264, 260 frames and AAC audio in one MP4 | 1 |
| Photo `DgIPu3wl3OR` | 1080 × 1350 JPEG | 1 |
| Two photos `DfkkknjD6vm` | 1975 × 1970 and 2389 × 2383 in order | 2 |
| Seven photos `DgStzFoEYif` | 1080 × 1350 followed by six 1630 × 2037 images | 7 |
| Mixed album `Cqvcf6BrGSC` | 1440 × 1800 image and 720 × 900 source-silent H.264 video with 209 frames | 2 |

Every file decoded. The saved post ID, query-free Instagram URL, order, dimensions, byte counts and 12-digit SHA-256 prefixes matched across the two runs. An additional wrong-crop test on Android 10 rejected a 750 × 750 thumbnail and recovered a 1080 × 1350 image. The listed resolution is the public response’s resolution. A signed-in player may receive a different rendition.

## Threads and Instagram retest

Earlier on 25 December the HMD Skyline ran the capture rollback with its existing network settings. The first row below used the intermediate Threads fix. The other rows used `cdd6be78…`, before the Instagram direct download change. A page read fetches post details. Each photo still needs its own file transfer.

| Test | Capture and first response | Verified files |
| --- | --- | --- |
| Threads 4888, previous failure | The old client got a 429. The same link returned 200 on one page read after the client change. | Eight photos, 17,155,762 bytes. |
| Threads 4887, previous failure | The saved post returned 200 on one page read. | Five photos, 4,003,067 bytes. |
| Threads 4894, fresh Home post | Share and Copy ran once each. The feed moved 75 ms after the fresh link was logged. One page read returned 200. | Eight photos, 5,091,652 bytes. |
| Threads 4893, fresh Home post | The saved link opened the intended album. The updated page and embed returned 200 without media. The public embed reported the post unavailable. | No file. |
| Threads, separate feed selection | The app could not verify the post’s Share button on a crowded feed. | No HTTP request or file. |
| Instagram 4895, NASA album | Share and Copy ran once. The sheet closed on the original post. Opening the saved link returned to the same two-slide Swan Nebula post. | No file on `cdd6be78…`. [Retry on the updated build](#instagram-direct-downloads--25-december-2026) saved both images. |

All 21 Threads photos decoded, carried the intended clean post link and had distinct hashes within each album. The first two photos of each album matched the selected post visually. No successful Threads job needed the browser or a second document. [Implementation and limits](architecture.md#threads-client-and-instagram-selection).

## Copy and scroll on the HMD · 25 December 2026

These earlier results cover the preceding APK, `bf94a9d2…`. The retest above supersedes its Threads and Instagram results.

The installed APK matched the local build before and after testing. These tests used existing feed posts and the phone's current connection. The swipe times start at the downloader's fresh-link log entry. All five immediate swipes began before the queue acknowledged the corresponding request.

| App | Immediate swipe | Original selection | New files |
| --- | --- | --- | --- |
| TikTok | 106 ms. The For You feed advanced. | The title, account, post ID and two decoded frames matched the selected video. | **Passed.** One new 720 × 1280 H.264 file with stereo AAC. All 1,784 frames and the audio decoded. |
| Threads | 109 and 69 ms. Both albums left the screen. | Both links returned to the original albums. The first two photos of each matched the feed. | **Failed.** Both jobs and their retries received HTTP 429. Neither saved a file. |
| Instagram | 70 and 142 ms. Both swipes moved the Share sheet. It also stayed open in a third test without a swipe. | All three links returned to the selected posts, two photos and a Reel. | **Failed.** Public requests redirected and the fallback could not verify the originals. No files were saved. |

The [test record](architecture.md#hmd-newsfeed-tests--25-december-2026) separates link identity, navigation and file checks. The [controlled tests](architecture.md#scrolling-after-copy--24-december-2026) cover all 16 profiles, including the optional Kwai draft, and a newly registered gallery. The earlier Reddit phone result was on a different build.

**How to read the tables**

| Evidence | What passed |
| --- | --- |
| Phone | A real post in the native app on the HMD Skyline, Android 15, produced the result stated. A capture alone is identified explicitly. |
| Phone link | Media Downloader saved media from a real link on the HMD. This does not establish that the native arrow works. |
| Emulator | A real public link or media file worked on a test Android device. |
| Controlled | Automated tests used known inputs, simulated windows or captured public responses. The live service may behave differently. |
| Limited | At least one live case failed, a required step remains unverified or a stated access condition applies. |
| — | Outside the implemented scope or no separate claim for that feature. |

A successful download means a file was saved. A working Share menu, a copied URL, an accepted job and a duplicate notification alone are insufficient. Dimensions identify measured samples. They cannot establish the maximum resolution of every upload.

## At a glance

| Profile | Native arrow on HMD | Video with sound | Single image | Multi-item post | Special media or main limitation |
| --- | --- | --- | --- | --- | --- |
| [TikTok](#tiktok) | Phone | Phone | Phone, Story | Phone | Playlist and rotated player passed. A classified video lacked a public stream. |
| [Instagram](#instagram) | Limited | Phone | Phone | Phone, mixed on emulator | Seven direct HMD saves passed, including four earlier failures. Five posts also passed on each emulator. Current Story save remains blocked. |
| [RedNote](#rednote) | Phone | Phone | Photo detail tested | Phone | Enlarged-photo return and rotated controls vary. |
| [Facebook](#facebook) | Phone | Phone | Phone | Phone, mixed controlled | Story link captured. Live Story needed sign-in. |
| [YouTube](#youtube) | Phone | Phone | Phone | Phone | 4K Shorts passed. Some public streams require viewer verification. |
| [Likee](#likee) | Controlled | Phone link | — | — | Native app unavailable during testing. |
| [Pinterest](#pinterest) | Controlled | Emulator | Phone link | — | Account selection blocked native feed testing. |
| [Threads](#threads) | Phone | Emulator | Phone link | Phone, mixed on emulator | Two rate-limited albums and a fresh Home post saved 21 photos. Another post was unavailable publicly. Some row selections remain ambiguous. |
| [X](#x) | Phone | Phone | Original photos in set | Emulator | MP4 animations passed. An account notice limited a later retest. |
| [Douyin](#douyin) | Controlled | Phone link | Limited | Limited | Photo records parsed. Live image transfers timed out. |
| [Weibo](#weibo) | Controlled | Emulator | Original photos in set | Phone link | Native app unavailable during testing. |
| [Bluesky](#bluesky) | Controlled | Emulator | Original photos in set | Phone link | Silent video passed. Only supported storage hosts. |
| [Reddit](#reddit) | Phone | Phone | Phone | Phone | Comment pictures and GIFs passed. Older posts can fail when the phone has never seen their ID. |
| [Snapchat Spotlight](#snapchat-spotlight) | Controlled | Phone link | — | — | Public Spotlight clips only. Native tab not tested. |
| [9GAG](#9gag) | Phone | Phone | Phone | — | Silent MP4 passed on emulator. |
| [Kwai](#kwai) | Failed to copy | Phone link | — | — | **Draft, disabled by default.** Two native attempts returned no fresh link. |

## Automated tests by app

The signed development build on the HMD matched the local APK, SHA-256 `48692c14b8131c070dcb1ffcb7bfc861daf107e3a509c4d3ea45375c48617391`. The compiled registry declared 36 workflows across the 16 profiles. Workflows describe the screens the app handles. One workflow can support several layouts.

The 31 source-specific test groups in the table passed on both the desktop and the HMD. Each row counts a group once even though it ran twice. Another 29 shared groups passed on both, and 18 more ran only on the desktop. A group contains multiple checks. These totals measure automated coverage. The [live transfer results](#feature-checks-by-app) distinguish actual downloads from controlled cases.

| Profile | Registered workflows | Desktop | HMD | What the source-specific groups checked |
| --- | --- | ---: | ---: | --- |
| [TikTok](#tiktok) | Post, player, Story | 2/2 | 2/2 | Feed movement and creator profile recognition |
| [Instagram](#instagram) | Feed, Reel, Story | 7/7 | 7/7 | Share ownership, post movement, current Story, album pages, explicit silence, DASH tracks and browser parsing |
| [RedNote](#rednote) | Note, photo, video, player | 3/3 | 3/3 | Public post data, video choice and movement |
| [Facebook](#facebook) | Story, photo, feed, player, Reel, video | 2/2 | 2/2 | Links, controls, public media and Story identity |
| [YouTube](#youtube) | Shorts, image post | 3/3 | 3/3 | Link parsing, media selection and transfer |
| [Likee](#likee) | Video | 1/1 | 1/1 | Public video resolution |
| [Pinterest](#pinterest) | Pin, feed | 1/1 | 1/1 | Image and video Pin resolution |
| [Threads](#threads) | Viewer, feed | 1/1 | 1/1 | First-request settings, post identity, ordered media, renditions and temporary limits |
| [X](#x) | Viewer, feed | 1/1 | 1/1 | Post identity, images, video and animation |
| [Douyin](#douyin) | Viewer | 1/1 | 1/1 | Player and photo records |
| [Weibo](#weibo) | Viewer, feed | 1/1 | 1/1 | Link identities, photos and video |
| [Bluesky](#bluesky) | Viewer, feed | 1/1 | 1/1 | Post identity, images and video |
| [Reddit](#reddit) | Viewer, feed | 4/4 | 4/4 | Post media, community lookup, prior IDs and exact comment attachments |
| [Snapchat Spotlight](#snapchat-spotlight) | Spotlight | 1/1 | 1/1 | Public clip and source identity |
| [9GAG](#9gag) | Viewer, feed | 1/1 | 1/1 | Picture and video resolution |
| [Kwai](#kwai) | Video, draft | 1/1 | 1/1 | Public link resolution only |

The source sections below name the relevant tests, including shared tests where useful. [Desktop test list](../test.ps1) · [Android test list](../tests/fixtures/YouTubeTrackCheck/build.ps1) · [Separate storage checks](../tests/fixtures/YouTubeTrackCheck/PublicAlbumProbe.java)

## Feature checks by app

### TikTok

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| [Prefer unmarked video](TIKTOK_PLAYBACK_SELECTION.md) | HMD Skyline, Android 10 and 15 emulators | The same-post HMD test saved 1080 × 1920 with continuous stereo audio on the first playback choice. No visible TikTok branding appeared. The app was foregrounded and the test history was isolated to allow a fresh transfer. Nine Android 15 and eight Android 10 controlled cases passed. |
| For You, Share and Copy | Phone | The selected post saved and the player stayed open. Later samples included 720 × 1280 HEVC and 1080 × 1920 video with audio. A temporary Save panel can cover Share. |
| Playlist and rotated player | Phone | Playlist video saved with audio. A 1024 × 576 landscape transfer stayed rotated. A second run matched the intended duplicate. The initial frame of the first run was unavailable for independent comparison. |
| Photos and album order | Phone | A 16-photo album matched all listed dimensions and the visible slide positions, including two identical images in separate positions. |
| Current Story photo and video | Phone | One tap, one link. A 1080 × 1920 JPEG and a 1080 × 1920 video with AAC were saved in separate runs. The last Copy fix was retested on video. No tab traversal. A tab advance during capture may change the copied link. |
| Public quality and audio | Limited | One classified playable post exposed no anonymous stream. A separate declared short sound was preserved and checked separately from ordinary continuous audio. |

[Phone transfer record](CR-013-REPORT.md#additional-physical-evidence) · [Timing](architecture.md#tiktok-share-and-copy-timing--16-december-2026) · [Access limits](../BLOCKED_ITEMS.md#tiktok) · `TikTokCreatorProfileTest`, `TikTokFeedMotionGuardTest`, `LandscapeShareTargetTest`

### Instagram

The [latest direct download results](#instagram-direct-downloads--25-december-2026) cover the HMD Skyline and both emulators. The earlier phone results below describe previous builds.

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Home selection and full-screen Reels | Phone | Selected the lower of two Home posts. Opened Reels saved in landscape and portrait. A later 1080 × 1920 VP9 Reel decoded with stereo AAC and matched the selected frame. |
| Selection before Copy | Phone, controlled | Home and Reels stop if the selected post visibly changes before Copy. The emulator confirmed scrolling after Copy is safe. The HMD closed the sheet and kept the intended NASA post, but the album transfer failed. |
| Single photos, carousels and return to the post | Phone | 1081 × 1081 single image. Two ordered 1080 × 1350 photos matched the displayed slides. Copy dismissed the matching sheet and left the carousel open. |
| Mixed and silent items | Emulator, controlled | A five-item public carousel saved four photos and a 960 × 720 video with audio. Tests cover silent-source recognition, separate track pairing, order and identity. |
| Current Story tab | Limited | Current emulator tests verify one Copy for the selected account and reject another account. The earlier phone checks captured photo and video links. Anonymous access did not yield the exact Story files. |
| Restricted Reels and rate limits | Limited | Some samples required sign-in or age verification. A confirmed age restriction saved zero bytes. Temporary failures can retry the exact post. |

[Phone](CR-014-PHONE.md) · [Later feed checks](architecture.md#phone-newsfeed-verification--20-december-2026) · [Blocked examples](../BLOCKED_ITEMS.md#instagram) · `InstagramFeedSharePolicyTest`, `InstagramReelViewTest`, `InstagramStoryCurrentTest`, `InstagramAlbumPageTest`, `InstagramSilentAlbumTest`, `InstagramDashManifestTest`, `InstagramBrowserMediaTest`

### RedNote

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Opened note, portrait and full-screen video | Phone | Two different posts after a swipe saved distinct videos with audio. Samples include 2688 × 1512 HEVC and 720 × 1280 with stereo AAC. The discovery grid intentionally hides the arrow. |
| Photos, ordered albums and quality | Phone | Three HEIC originals and a later four-photo HEIC/JPEG set matched their visible slides. The corrected four-photo job used four full transfers. |
| Enlarged photo and return | Limited | The correct four-photo album was recognized, including from slide four. Returning to the first photo sometimes lost its zoom. |
| Rotated player | Limited | Two wide videos saved with audio on supported layouts. An ambiguous player exposed three unlabeled buttons. The same post worked in portrait. |
| Short links | Phone, controlled | Later native transfers passed. Earlier short-host timeouts occurred. Automatic recovery preserves the same code and verified ID. |

[Phone and enlarged view](CR-014-PHONE.md#rednote-returns-and-limits) · [Album evidence](architecture.md#phone-newsfeed-verification--20-december-2026) · [Scope](../FEATURES.md#rednote-integration) · `RedNotePublicPageTest`, `RedNoteVideoPolicyTest`, `RedNotePostMotionGuardTest`, `PhotoStreamProbeTest`

### Facebook

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Feed, Reels, video with comments, landscape and Android Share | Phone | Six videos matched the independent video and audio packets, including vertical 1080 × 1920 and horizontal 2560 × 1440. Scrolling with two Share actions selected the intended row. |
| Single photo and ordered multi-photo post | Phone | Original pixels matched. Two-, three- and seven-photo posts passed. One post initially exposed five members, and retry recovered all seven. A duplicate transferred zero bytes. |
| Standalone albums, mixed albums and reshares | Controlled | Recorded public pages identified all 24 original photos in order. Android fixtures saved known mixed albums, reshares and silent video. Full live standalone and mixed transfers remain unverified. |
| Current Story | Limited | Live More → Share → Copy produced one job. Facebook required sign-in before providing media. Exact Story files passed in controlled tests. |
| Placement, recovery, concurrency and notifications | Controlled | Android 10 and 15 passed 18 window cases each plus reset checks. Service tests covered missing files, changed members, three concurrent jobs, duplicate replay and silent notifications opening Downloads. |

[Video, album and Story results](architecture.md#facebook-integration) · `FacebookLinksTest`, `FacebookMediaTest`

### YouTube

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Shorts viewer and Home | Phone | Fresh 1080 × 1920 H.264 and AV1 videos and a 2160 × 3840 AV1 Short decoded with AAC. Correct selection with multiple Share controls was tested. |
| Public Community photos and albums | Phone | One 640 × 427 PNG and albums of six, four and five items. All 16 images matched the original pixels. The largest tested image was 5568 × 3712. |
| Repeat taps, retry and metadata | Phone | Active and saved duplicate checks passed. Retry recovered a six-photo post. The same album was recognized from slide two. Source IDs and metadata matched. |
| Stream availability and playback | Limited | Some samples required viewer verification or returned HTTP 403. HMD codec checks passed. The Android 10 emulator failed separate VP9 and AV1 playback checks. |

[Shorts and photos](architecture.md#youtube-shorts-and-image-posts) · [4K and device checks](architecture.md#reddit-and-snapchat-spotlight) · `YouTubeLinksTest`, `YouTubeMediaTest`, `YouTubeTransferTest`

### Likee

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Short-video selection and audio | Phone link, emulator | A shared video saved at 1080 × 1920 H.264 with mono AAC. The 20.14 s file decoded. |
| Native viewer and replacement links | Controlled | Eleven window cases passed. The original browser permalink redirected away. A fresh matching short link can repair an identified job. The native app was absent on the HMD. |

[Transfers](architecture.md#evidence-from-public-transfers) · `LikeeResolverTest`, `DownloadRetryTest`

### Pinterest

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Original images and short links | Phone link, emulator | 1080 × 1920 PNG and 564 × 705 JPEG. The emulator pixel comparisons matched both originals. |
| Video Pin | Emulator | 640 × 1138 video with stereo AAC, 14.90 s. |
| Feed and opened Pin | Controlled | Twenty window cases passed. The native app stopped at account selection. No native download verified on the phone. |

[Transfers](architecture.md#evidence-from-public-transfers) · `PinterestResolverTest`

### Threads

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Home selection and photo carousels | Phone | Matched the current action row. Home saved six photos at 3072 × 4096 and another eight up to 3024 × 4032. A repeat reused the saved album. One initial press did not activate. |
| First page and immediate scrolling | Phone, controlled | [Retest](#threads-and-instagram-retest) saved all eight photos from a new Home post after the feed moved. The two earlier 429 jobs also completed with one page read each. |
| Viewer and feed controls | Controlled | 29/29 offline cases and two additional scroll tests passed. The original link was accepted once, and a different valid post was rejected. |
| Single photo and largest rendition | Phone link | The pixel hash matched the same photo from an independently downloaded album even though the share ID differed. |
| Video and mixed carousel | Emulator | 1280 × 720 stereo video and an ordered four-WebP plus 720 × 900 MP4 set. The quiet mixed clip matched its quiet source. |
| Rate limits, retries and unavailable posts | Limited | The ordinary worker ultimately saved 33 verified photo files across six jobs. Two earlier limited jobs succeeded with the browser disabled. A separate post produced no usable public media. Controlled HTTP 429 recovery saved seven ordered originals. |

[HMD job results](architecture.md#physical-phone-results) · [Earlier limits](architecture.md#phone-newsfeed-verification--20-december-2026) · [Emulator](architecture.md#evidence-from-public-transfers) · `ThreadsResolverTest`

### X

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Timeline selection and video | Phone | Two Share glyphs were visible. The selected 572 × 1280 H.264/AAC video matched the emulator byte for byte. An account notice later prevented a fresh native run. |
| Video quality and photo sets | Emulator | A 1920 × 1080 stereo video decoded for 133.35 s. A numbered photo link saved three original PNGs. |
| GIF-style animations, mixed posts and repair | Emulator | Silent MP4 animations preserved all 75 and 21 packets, frame hashes and timestamps. Partial retry wrote only the missing MP4. |

[Phone and emulator](architecture.md#reddit-and-snapchat-spotlight) · [Media comparisons](architecture.md#evidence-from-public-transfers) · `XResolverTest`

### Douyin

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Short links, player identity and video | Phone link, emulator | Retrieved 1080 × 1920 H.264 with AAC. The tested share page only offered 720 × 1280. The matching player provided the larger 59.13 s stream. |
| Single image and photo notes | Limited | Parsed records for one and six original photos. The image hosts timed out during live transfers. No completed photo claim. |
| Native viewer | Controlled | Twelve window cases passed. The native app was absent on the HMD. |

[Transfer and image-host limitation](architecture.md#evidence-from-public-transfers) · `DouyinResolverTest`

### Weibo

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Ordered photos | Phone link, emulator | The phone saved three photos up to 3000 × 4744. The emulator also saved nine 2160 × 1440 JPEGs. All 12 emulator pixel hashes matched. |
| Video and duplicate aliases | Emulator | 720 × 1280 with stereo AAC, 81.22 s. Numeric and player aliases did not create copies. |
| Feed and viewer | Controlled | Twenty-one window cases passed. The native app was absent on the HMD. |

[Transfers](architecture.md#evidence-from-public-transfers) · `WeiboResolverTest`

### Bluesky

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Image set and identity | Phone link, emulator | Two 4000 × 2668 originals. Handle and stable account ID aliases did not create duplicate downloads in emulator tests. |
| Video with audio and silent source | Emulator | 1920 × 1080 stereo video, 58.67 s, and 1080 × 1620 silent video, 15.40 s. Only supported storage hosts qualify. |
| Feed and viewer | Controlled | Twenty window cases passed. The native app was absent on the HMD. |

[Transfers](architecture.md#evidence-from-public-transfers) · `BlueskyResolverTest`

### Reddit

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Home, viewer and photo resolution | Phone | Live arrow jobs on the 20 December builds saved 1179 × 1171, 1260 × 1063 and 3740 × 3352 JPEGs. A later four-day-old photo saved at 1254 × 1237 and decoded with its own clean permalink. |
| Video and sound | Phone | 720 × 1280 and 720 × 880 H.264 videos matched the maximum dimensions in their respective manifests. Both decoded with 48 kHz stereo AAC. |
| Ordered galleries and repeats | Phone | A diagnostic build saved two original PNGs. The regular build recognized the same album, saved a different three-photo album at 1600 × 1200 and suppressed the duplicate from slide two. |
| Comment-specific pictures and GIFs | Phone | Selected reply PNG and JPEG saved at 161 × 84 and 2360 × 1640. The 480 × 266 reply GIF retained all 12 frames. A text-only reply offered no attachment arrow. The offline storage test selected the second reply’s 1359 × 1600 PNG. |
| Older photos still listed | Phone | The four-day-old photo above passed. Two- and three-day-old PNGs at 730 × 776 and 1194 × 1127 matched the RGB pixels of independent originals. Repeats from Home and the full-screen viewer produced no new file and transferred zero bytes. |
| Previous listing and download history | Controlled on HMD | A selected photo disappeared from the test listing. The app rechecked the earlier ID and saved the correct 1420 × 1030 PNG with clean metadata. With an empty cache, a completed record identified the same post and allowed repair of the missing file. No live disappearance was simulated in the installed app. |
| Age labels and conflicting evidence | Controlled | Week, month and year labels survive serialization. Duplicate or conflicting post IDs, wrong community, creator, publication time or media type and expired cache entries were rejected. |
| Unseen posts outside the community listing | Limited | Three-, five- and six-day-old examples were missing. Reddit refused the short links with HTTP 403 on the HMD. No unrelated file was saved. A full community permalink or original asset link can identify an unlisted post. |

[Older posts](architecture.md#older-reddit-posts) · [Feed tests](architecture.md#hmd-newsfeed-results) · [Comment results](architecture.md#reddit-comment-pictures) · [Repeat and recovery](architecture.md#physical-phone-results) · `RedditResolverTest`, `RedditCommunityTest`, `RedditPostIndexTest`, `RedditCommentTest`

### Snapchat Spotlight

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Public clips and audio | Phone link, emulator | 480 × 880 and 540 × 960 H.264/AAC. The second clip matched all 833,256 bytes on both devices. The source did not specify a maximum size. |
| Metadata, duplicates and missing files | Emulator | Repeat skipped the saved clip. Removing that test file allowed a fresh copy. The source ID remained and the missing-caption marker disappeared. |
| Native Spotlight tab | Controlled | Thirteen window cases passed. Snapchat was unavailable for a native phone check. Private Snaps, chat and Stories are outside this profile. |

[Phone and emulator](architecture.md#reddit-and-snapchat-spotlight) · `SpotlightResolverTest`

### 9GAG

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Feed, scrolling and opened pictures | Phone | 400 × 692, 447 × 447 and 640 × 640 JPEGs matched the originals. The viewer ignored the feed behind it. Covered controls did not trigger a tap. |
| Video with audio | Phone | 460 × 536, 60 fps, 100.33 s, stereo AAC. Encoded and decoded track hashes matched. |
| Silent animation and repeats | Emulator | 460 × 458 silent MP4, 460 × 816 stereo video and 700 × 933 JPEG matched their public sources. Reopening after restart returned saved jobs. |
| Ambiguous targets | Controlled | Twenty of twenty cases passed. Sixteen exact jobs were accepted. Two mismatches and two ambiguous screens produced no job. |

[Live and controlled tests](architecture.md#9gag) · `NineGagResolverTest`

### Kwai

| Feature | Evidence | Result and limit |
| --- | --- | --- |
| Direct short video and duplicate aliases | Phone link, emulator | 720 × 1280 H.264 with AAC. The emulator decoded 38.67 s with stereo audio and recognized an alias without the account handle. |
| Native Share and Copy | Limited | Two Home posts opened Share and reached Copy. Neither produced a fresh link. Stale clipboard data was rejected. Eleven controlled window cases passed. |
| Registration | Draft | Disabled by default by user choice. Existing preferences survive. A working public link does not make this native flow ready. |

[Live Copy attempts](architecture.md#phone-newsfeed-verification--20-december-2026) · `KwaiResolverTest`, `ShareActionChooserTest`

## Features shared by the profiles

These tests exercise common code once. They do not establish a separate live pass in every native source. [Feature catalog](../FEATURES.md) · [Desktop test runner](../test.ps1) · [Android fixtures](../tests/android/README.md)

| Shared feature | Passed checks | What this establishes |
| --- | --- | --- |
| Registration and screen coverage | `PublicSourcesTest`, `ShareControlPolicyTest` | Package, resolver, manifest and screen rules. The public-source suite also checks link separation, moving controls and rejection of unrelated actions. |
| Control labels and representative posts | `ControlNamesTest`, `RepresentativeVideoCardPolicyTest`, `CrashDialogAppMatcherTest` | Recognize supported controls and usable test cards, avoid ambiguous app names and unrelated controls. |
| Initial setup and calibration | `CalibrationIntroPolicyTest`, `SetupStatusTest`, `ShareScanTargetsTest`, `ShareControlProfileValueTest` | Setup states, target selection and profile settings. Live source layouts can change. |
| Automatic profiles and saved hints | `AutomaticProfileTest`, `ApplicationProfileTest`, `ProfileHistoryTest`, [CR-014](CR-014-REPORT.md) | Minimal profile discovery, retaining verified hints, updates and history. A new app still needs usable media or a supported link. |
| Moving feeds, fixed controls and safety | `ControlTargetingTest`, `VisiblePostSelectionTest`, `GenericSharePolicyTest`, `PromptObstructionPolicyTest`, `BoundedTreeWalkerTest` | Select the owner of the current action, check saved positions, bound the search and stop on ambiguous or covered actions. |
| Share, Copy and link intake | `ShareActionChooserTest`, `ShareActionHierarchyPolicyTest`, `ControlRequestTest`, `SharedPostLinkTest` | Menu identity, request validation and supported URLs. No test sends content to a social recipient. |
| Button settings and placement | `PlacementScreenTest`, `LandscapeShareTargetTest` | Per-view settings and landscape geometry. This does not retest every icon and screen ratio on each source. |
| Highest accessible quality and audio | `VideoQualityTest`, `VideoStreamProbeTest`, `PhotoRenditionTest`, `PhotoStreamProbeTest`, HMD decoding | Candidate ranking and content validation. The HMD decoded H.264, VP9 and AV1 with AAC. Quality remains bounded by the offered sources. |
| Album order and incomplete transfers | `AlbumMediaPlanTest`, Android storage probe | Ordered results, distinct members, wrong-size detection and repair. Some profiles support single videos only. |
| Parallel transfers, retries and duplicates | `TransferPoolTest`, `DownloadIdentityTest`, `MediaFileIdentityTest`, `DownloadRetryTest` | Concurrency, active and saved identity checks, alias handling and missing files. A duplicate is not counted as a new file. |
| File naming, captions and clean links | `DownloadFileNamesTest`, `Mp4SourceMetadataTest`, `PhotoSourceMetadataTest`, `HeicXmpMetadataTest`, `PublicMediaWithoutDetailsTest` | Names and embedded public metadata when available. Missing optional details do not prevent a download. Original GIFs keep the link in Downloads. |
| Downloads list, paging, search and actions | `DownloadHistoryQueryTest`, controlled service runs, recorded phone checks | Page queries and search, including source details. The common Downloads screen shows 15 rows per page, file actions and progress. No fresh per-source visual test of every button. |
| Notifications | [Android service checks](architecture.md#facebook-integration) | Controlled checks verified silent progress and opening the relevant Downloads entry. |
| Browser recovery | `BrowserFallbackTest`, 178 isolated assertions | Eligible cases and refusal handling. Successful Reddit feed checks in this review used the normal worker. |
| Requests and failure handling | `HttpDeadlineTest`, `MediaResponseLengthTest`, `NetworkRouteTest`, `MediaRequestCookiesTest` | Request deadlines, response lengths, connection selection and cookie scope. This does not establish availability of a particular post. |
| App and storage boundaries | `ArchitectureBoundaryTest` | Downloads state can be handled independently of the storage implementation. |
| Diagnostic storage | `DiagnosticsFormatTest`, `DiagnosticsRetentionTest`, `DiagnosticsFilePrunerTest`, `DiagnosticsDailyLogTest` | Redaction and seven-day rotation inside the app. This is separate from a live export on every device. |

## How current is the evidence?

- The [20 December verification](architecture.md#older-reddit-posts) covered 78 desktop test commands, 60 Android test groups on the HMD and a separate Android storage probe. The 178 browser checks were a separate run. These counts overlap in coverage and should not be added together.
- The 18 desktop-only groups were `ApplicationProfileTest`, `ArchitectureBoundaryTest`, `AutomaticProfileTest`, `CalibrationIntroPolicyTest`, `CrashDialogAppMatcherTest`, `DiagnosticsDailyLogTest`, `DiagnosticsFilePrunerTest`, `DiagnosticsRetentionTest`, `HeicXmpMetadataTest`, `LandscapeShareTargetTest`, `MediaRequestCookiesTest`, `NetworkRouteTest`, `PhotoStreamProbeTest`, `ProfileHistoryTest`, `PublicMediaWithoutDetailsTest`, `SetupStatusTest`, `TransferPoolTest` and `VideoStreamProbeTest`.
- Earlier [public transfer samples](architecture.md#evidence-from-public-transfers), [native controls](CR-014-PHONE.md) and [Android screen scenarios](architecture.md#reddit-and-snapchat-spotlight) used different development builds. A source with only emulator or link evidence still needs its own native feed check.
- [The changelog](../CHANGELOG.md) preserves test dates and [blocked items](../BLOCKED_ITEMS.md) record outstanding external limits. A blank pending list does not imply every source and post works.
