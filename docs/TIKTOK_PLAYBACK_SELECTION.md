# TikTok playback and watermark handling

**27 December 2026 · Local Android build 2.3.0-dev (87)**

For new TikTok video downloads, the app prefers a working playback version over an export with a possible TikTok watermark. If TikTok supplies only a marked copy or every playback option fails, the app can still save the export. This also applies when the browser fallback supplies the video.

## Redownload quality and file details

**27 December 2026 · HMD Skyline.** Eight confirmed attempts on six previously saved videos produced seven successful writes and one refusal. For each row the original details come from the first completed transfer in the diagnostic report. The last successful write was matched to an app-owned MP4 by byte count and modification time. The embedded post ID matched the filename, and the encoded dimensions matched Android's index and the highest playback dimensions reported for that successful request.

| Download | First saved | Current MP4 | Decoded frames | Result |
| --- | --- | --- | ---: | --- |
| 4925 | 720 × 1280 H.264, 2,121,129 B | 720 × 1280 H.264, 2,121,129 B | 301 | 720p was the largest listed |
| 4927 | 720 × 1280 H.264, 9,463,800 B | 1080 × 1920 H.265, 8,320,875 B | 5,185 | Higher resolution saved, later 720p attempt refused |
| 4934 | 1080 × 1920 H.265, 3,688,940 B | 1080 × 1920 H.265, 3,688,940 B | 1,445 | Same dimensions, codec and size |
| 4935 | 1080 × 1920 H.264, 47,229,764 B | 1080 × 1920 H.264, 47,229,764 B | 3,969 | Same dimensions, codec and size |
| 4938 | 1080 × 1920 H.265, 2,962,798 B | 1080 × 1920 H.265, 2,962,798 B | 510 | Same dimensions, codec and size |
| 4947 | 1080 × 1920 H.265, 1,097,143 B | 1080 × 1920 H.265, 1,097,143 B | 271 | Two replacements, same measurements |

All 11,681 video frames and the six stereo AAC tracks decoded to the end. Audio started at zero with no timestamp gap greater than one sample at 44.1 kHz. Each track contained sound. The inspection was read-only on the phone. No copies of the six MP4s were kept on the PC.

For 4927, the app joined the 1080p video-only stream with the same post’s audio from 720p playback. The new video uses H.265 at about 288 kb/s. The file is 12.08% smaller and contains 2.25 times as many pixels per frame. Resolution alone cannot establish perceived sharpness. The earlier file was no longer available for a direct visual comparison. Equal measurements on other jobs also cannot prove byte-for-byte identity with their old files.

### Downloads card verification

- The original cards matched the saved dimensions when reopened. The stale fields were the start time and preview. The card used the original history creation time and the replacement path skipped preview generation. The image cache also used a reusable filename. An older “Original video kept” message could refer to the already upgraded copy.
- On separate test clip 4955, the initial card showed 05:57–06:52 for a 20.689-second replacement. Installed build `77085726` in place, checked all six cards, then kept Downloads open for the same test clip. The card updated to 06:58:47–06:59:08, 576 × 1024 H.264, 2,094,019 bytes, AAC, with an explicit same-specification comparison. The measured transfer was 20.684 seconds. No test helper was installed.
- The progress display still used binary units. The revised build uses decimal units across progress, notifications and results. It also keeps an earlier successful comparison out of a later refusal and distinguishes reused preview paths while a new transfer is running.
- Signed local APK SHA-256 `91cffd664cb98bd248237acb8fe6c51586063f0c79f4fdd8635260ddfad6c817`. All 81 host test commands passed, including 33 display assertions. Separate checks against the compiled app passed 20 history serialization assertions and 429 assertions using in-memory Android preferences and simulated file availability. These covered 32 jobs, 50 additional replacements, receipt replay, a fresh repository, search, paging and a rejected downgrade. The original TikTok transfer and selection code matched the earlier checkpoint.

### Final APK on the HMD and Android 10

The HMD received the signed APK in place. The previous 4955 start, finish, picture, exact byte count and comparison survived the update. Tests used the real **Download again** control in Media Downloader. No social feed or helper application was needed.

| Test | Observed behavior |
| --- | --- |
| 4952, Original | Received 1024 × 576 H.264. The 4,795,341-byte candidate was larger than the saved 4,267,018-byte 1920 × 1080 H.265 MP4. The app refused it. The saved hash and timestamps were unchanged. The card reported both resolutions and retained 05:55:58 as the last successful save. |
| 4952, full resolution | The card kept the saved 1920 × 1080 details visible while 1024 × 576 playback supplied the audio. It then showed the 1920 × 1080 picture and a completed save at 07:19:17. The resulting MP4 decoded through the end. Its 8,604,643 decoded stereo samples matched the earlier audio hash exactly. The container hash changed after the successful write. |
| 4955, Original | Progress showed the 2,080,242-byte stream before adding metadata. The final file contained 2,094,019 bytes and matched the earlier file hash. The open card showed the actual 07:20:00–07:20:18 interval and the same-specification message. |
| API 29, offline | The identical APK imported two synthetic MP4s using normal Android storage. The 720p H.264 and 1080p H.265 cards showed distinct previews and correct decimal sizes. Stopping the app while the second replacement waited for a connection and launching it again restored its preview, 10,424-byte size, AAC track, last save and interruption reason. Both file hashes matched the input fixtures. |

Both successful HMD writes generated a new preview, retained their Android file IDs and names, and advanced their modification times. The six inspected user files matched their pre-test SHA-256 hashes, names, IDs, creation times and modification times. The phone was returned to Home with the original switch position restored. The two temporary exports were removed. The final live writes used clips already at their highest listed resolution. The 720p-to-1080p comparison used the earlier 4927 transfer record and controlled history tests.

## Two download modes on the HMD

**27 December 2026 · 2.3.0-dev (87)**. The final local APK and the installed copy both had SHA-256 `b07f9f9f6cde63f4c0dc3042fcd0678a95c4796797dd778585321b1ce3589ce9`. The earlier single-post check below used a different build.

Eight distinct, existing TikTok feed posts were selected with Media Downloader’s actual floating arrow on the HMD Skyline. No test helper was used in this series. Thunder was connected for both apps. TikTok stayed in front through Share and Copy. Transfers continued in the background. The first six posts were collected during development. The final APK repeated both earlier joins, ran the final two fresh captures and upgraded the last post after the first transfer.

| Post | First saved picture | Final picture | Duration | Final check |
| --- | --- | --- | --- | --- |
| 4948 · Water pump animation | 720 × 1280 | 1080 × 1920 | 229.204 s | Joined and verified again on final APK |
| 4949 · Food science | 1080 × 1920 | 1080 × 1920 | 103.403 s | Same-size replacement matched the original bytes |
| 4950 · Cat | 720 × 1280 | 720 × 1280 | 53.080 s | Highest listed playback, same bytes on replacement |
| 4951 · Cooking | 1080 × 1920 | 1080 × 1920 | 15.906 s | Direct playback with audio |
| 4952 · Wide animation | 1024 × 576 | 1920 × 1080 | 195.117 s | Joined and verified again on final APK |
| 4954 · Computer hardware | 1080 × 1920 | 1080 × 1920 | 66.518 s | Direct playback with audio |
| 4955 · Steam commentary | 576 × 1024 | 576 × 1024 | 14.734 s | Switch on, highest listed playback already had audio |
| 4957 · Laptop tutorial | 720 × 1280 | 1080 × 1920 | 215.108 s | Original arrow, then Download again with switch on |

The eight final MP4s matched the highest playback resolutions observed by the downloader. The files decoded with 44.1 kHz stereo AAC. The audio started at zero, ended within 60 ms of the Android duration, and had no timestamp discontinuity beyond one audio sample. Each file's embedded TikTok post ID matched its filename. Visual samples taken throughout each saved video showed no TikTok watermark. The videos retain creator captions, logos and end cards. Sampling cannot exclude a mark between checks or establish what TikTok makes available in other sessions.

### Saved-file and switch checks

- The first install with the switch showed Original. Turning it on survived an in-place APK update. For 4957 the switch was turned off about nine seconds into the replacement, before picture selection. The job still joined the verified 1080p picture. The phone was returned to Home with Original selected, the Accessibility service bound and no temporary test package.
- Cancel kept the old file. Confirmed replacements used the same history job, Android file ID, creation time and filename with a fresh write. On the first switch build, attempting to replace the upgraded 4952 in Original mode kept the 1920 × 1080 file and its hash and timestamps because only 1024 × 576 had audio. The final build explains this decision with both resolutions. That message was checked by the host tests.
- Repeat taps 4953 and 4956 resolved to already saved posts and stopped with zero media bytes. The latter used the final APK with the switch off. Eight public MP4 files remained for the eight distinct posts.
- The three joins matched the audio-bearing versions packet for packet, including presentation timestamps and decoded stereo samples. The first prototype failed to recognize mixed MP4 container layouts. A second prototype lost 161 ms of audio trim. Independent container selection and preservation of the source audio edit corrected both issues.

| Job | Matching AAC packets | Matching decoded stereo sample pairs | Picture comparisons at 30 fps | Mean frame similarity (SSIM) |
| --- | ---: | ---: | ---: | ---: |
| 4948 | 4,939 | 10,107,876 | 6,876 | 0.997280 |
| 4952 | 4,205 | 8,604,643 | 5,853 | 0.973394 |
| 4957 | 4,636 | 9,486,263 | 6,453 | 0.995303 |

Frame comparisons used aligned, downscaled grayscale images from the two renditions. For 4948 and 4952 the final files' video packets and timestamps matched the earlier verified upgrades. Audio comparisons were repeated on all three final files. These checks establish matching content and timing for these examples.

All 80 host commands passed. Focused reruns against the compiled app passed the HTTP range suite, 52 TikTok policy assertions, 258 browser checks and 296 page-sequence assertions. File-swap tests simulated changed originals, interrupted and corrupt writes, restart recovery and replacements of different lengths. The original transfer method matched the pre-change snapshot after line-ending normalization. Eight supporting source files matched byte for byte. Forced interruption was simulated locally. The live tests used the regular APK on one HMD.

## HMD Skyline file verification

On 27 December the phone saved a new **1080 × 1920** HEVC video with stereo AAC audio. This was the highest resolution TikTok exposed for this post through the app. The first playback choice succeeded. Both export candidates stayed in reserve and browser recovery was unused.

| Check | Previous download | New download |
| --- | --- | --- |
| Download number | 4614 | 4947 |
| Video | 576 × 1024 | 1080 × 1920 |
| Duration | 9.059 s | 9.059 s |
| File size | 377,331 bytes | 1,097,143 bytes |
| Saved file | Original bytes preserved | Separate MP4 in Downloads, name ends in `(1).mp4` |

- **Same post.** The selected ID, resolved ID and both filenames agree. All 271 decoded frames matched the earlier clip after scaling the new copy to the earlier dimensions for comparison. Mean structural similarity was 0.969. The two audio encodings differ, with a mean waveform correlation of 0.979 across 4,096-sample windows.
- **Picture.** Reviewed all 271 frames as thumbnails, 36 larger views across the clip and native-size upper and lower borders from five frames including the first and last. No visible TikTok logo, account handle or branded ending appeared. This is a visual finding for this file.
- **Audio.** The 44.1 kHz stereo track decoded to 399,360 samples per channel from 0 to 9.056 s with no gaps. The last video frame started at 9.025 s. Mean level was −15.1 dBFS and peak level was −3.9 dBFS.
- **File and app.** Android indexed the new MP4 as a completed download. The independently read file matched the phone's SHA-256, `0277da381a74b209fb600da8d4bf07253e34d87489d9b438563b2d0412800d69`. After the app restarted, its Downloads page showed the new entry at 100% with the expected resolution and **Open video**.

### Scope of the phone test

Thunder was already connected. Android confirmed coverage of both TikTok and Media Downloader before installation and during verification. The first background test process could not resolve hostnames. With Media Downloader in the foreground, the same connection resolved the site and the transfer succeeded. No connection or DNS settings changed.

The existing file would normally trigger duplicate protection. A temporary signed test helper called the installed app's public-post resolver and download service with isolated test history, then saved the completed result to the normal history. The normal TikTok arrow and background-only startup were outside this check. The APK was installed again in place after instrumentation so Android rebound the Accessibility service. The helper was removed, the installed APK hash was checked again and the HMD was returned to Home with Thunder active.

## Why it happened

The TikTok resolver collected additional URLs from the selected video's public record. The previous collector lost the field that had supplied each URL. An opaque `downloadAddr` could enter the same quality comparison as `playAddr`. A larger frame, a wide rendition or more bytes at the same dimensions could then favor the export. The passive HTML reader could also discard a smaller playback version before the service saw it.

This is a reproducible selection error. The original HMD sample was 576 × 1024 with audio, and the older resolver listed two additional unnamed files at that size. The old record did not retain the field for each URL. This evidence alone cannot establish which field supplied a particular branded file.

## New selection order

1. The [TikTok policy](../src/com/codex/mediadownloader/TikTokVideoPolicy.java) keeps the source field, rendition flags and known watermark indications from the path and query. It treats an ordinary export address as a backup even if the address itself is opaque. Duplicate references cannot turn a labeled copy into a second ordinary candidate. No signed URL is rewritten.
2. The [stream planner](../src/com/codex/mediadownloader/VideoStreamProbe.java) ranks playback versions using the existing wide-view, resolution and audio rules. When playback works, no extra header check or transfer is made to the export to compare its size.
3. A rejected link or a file without required audio leaves the remaining options available. A verified playback file retires all export options. The app will only try them when no playback version succeeds.
4. HTML, structured listings and rendered player sources keep the same priority. The recovery path uses the best listed playback resolution when comparing replacement files, so a larger export cannot disqualify a valid playback replacement.

The app does not alter frames or remove credits from metadata. Existing downloads and duplicate checks stay in place. A watermark in the uploaded picture itself, or one in a stream with no distinguishing information, can remain.

## Saved-file checks

[Android test procedure](../tests/fixtures/PageRecoveryCheck/README.md). The test app has no network permission. It replays generated videos through the production download service. The smaller playback file and the larger export have distinct pictures and audio. The checks decode a frame from the saved file and compare both tracks' compressed samples against the expected source. Request logs separately record range reads, full transfers and the order of the files. These are controlled checks, not live TikTok posts.

| Scenario | Expected and observed file | Android 15 | Android 10 |
| --- | --- | --- | --- |
| Opaque export listed before usable playback | Playback, 960 × 540 with audio | Pass | Pass |
| First playback link expired, second works | Playback, 960 × 540 with audio | Pass | Pass |
| Watermark signaled in the browser URL | Playback, 960 × 540 with audio | Pass | Pass |
| HTML repeats the export URL with a watermark flag | Playback, 960 × 540 with audio | Pass | Pass |
| Structured listing labels the larger file | Playback, 960 × 540 with audio | Pass | Pass |
| Rendered player labels the larger file | Playback, 960 × 540 with audio | Pass | WebView 74 cannot guarantee mute |
| Only playback link returns 404 | Export, 1280 × 720 with audio | Pass | Pass |
| Playback file lacks required audio | Export, 1280 × 720 with audio | Pass | Pass |
| Only the export exists | Export, 1280 × 720 with audio | Pass | Pass |

All successful playback cases made **zero requests to the export**. With a silent playback file, the test server supplied two complete bodies because the first file failed the audio check. Only the verified backup was saved. The mirror test used one full transfer after the earlier candidate and header checks.

## Verification record

- The host test script completed all 78 invocations. The focused runs passed 52 TikTok policy assertions, 258 browser checks, 296 page sequence assertions and the HTTP range tests with real MP4s. All 120 orderings of two playback options, an explicitly marked link and a duplicate export URL kept the export in reserve. One reference to that export deliberately lacked its label.
- The Android 15 emulator also saved the expected TikTok feed video, Story video, Story photo, photo and album. Both Android versions passed 15 passive browser cases, with all 18 generated outputs removed on each.
- The checked APK has SHA-256 `7a113526ced9a990fd022a95bc1078bbf9251bfef68d4a075dc326eee502febf`. Its program bytes match both Android test packages and the page inspection asset matches the WebView tests. The shared service, file store, connection selection, video quality comparator and Android manifest match the earlier `751e65c2` build.
- The same APK installed in place, matched its local hash and opened successfully on Android 10 and Android 15. The final Android 15 regression run verified 57 files across 46 controlled source cases covering 15 enabled profiles and the Kwai draft. Wrong identities, sign-in requirements, rate limits and timeouts saved no files. Android 15 reported zero remaining media files for the two test packages. Both test emulators were closed.
- The [previous build's live results](BACKGROUND_BROWSER_STREAMS.md) recorded the duplicate that made an isolated same-post test necessary.
