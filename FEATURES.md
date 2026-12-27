# Media Downloader feature catalog

See the [per-app feature and test table](docs/SUPPORTED_APP_TESTS.md) for native phone results, link-only transfers, emulator coverage and known limits.

This catalog describes [**v2.3.0 (build 88)**](docs/releases/v2.3.0.md) for Android 10 and later. Of the **16 built-in profiles**, 15 are enabled by default. These cover TikTok, Instagram, RedNote, Facebook, YouTube Shorts and image posts, Likee, Pinterest, Threads, X, Douyin, Weibo, Bluesky, Reddit, Snapchat Spotlight and 9GAG. Kwai is a draft. See the [source registry](src/com/codex/mediadownloader/SourceControlCatalog.java) and [device verification record](docs/architecture.md) for coverage and remaining limits. Added apps can also use automatic discovery.

[Use the arrow](#floating-download-control) · [Setup and calibration](#setup-and-calibration) · [Share and Copy link](#share-and-copy-link) · [Button settings](#button-appearance-and-settings) · [Media quality](#capturing-and-downloading-media) · [Albums](#photo-album-downloads) · [Stories](#story-downloads) · [File names](#file-names-and-embedded-metadata) · [Downloads](#downloads-page-and-notifications) · [Add an app](#adding-another-source-application) · [Diagnostics](#diagnostics-and-export)

| Source | Supported views and limits |
| --- | --- |
| [TikTok](#tiktok-integration) | Feed, playlists, photos, albums, rotated player and the current Story tab. A Story tap uses one fresh link. |
| [Instagram](#instagram-integration) | Home, opened Reels, photos, carousels and mixed albums. Story capture checks one fresh link against the selected account. Saving the tab depends on access to that exact media. |
| [RedNote](#rednote-integration) | Opened photos, videos, albums and full-screen photos. Rotated video needs an identifiable Share action. The arrow stays hidden on the Explore grid. |
| [Facebook](#facebook-integration) | Feed and post detail, Reels, photos, albums, video detail, rotated player and the current Story tab. The tested live Story required sign-in after link capture. |
| [YouTube](#youtube-integration) | Shorts and public image posts, including ordered albums. The [test record](docs/architecture.md#youtube-shorts-and-image-posts) separates phone and desktop results. |
| [Kwai](#kwai-integration) | **Draft**, disabled by default. Native short-video downloads remain unverified. |
| [Likee](#likee-integration) | Public short videos. |
| [Pinterest](#pinterest-integration) | Original Pin images and video Pins. |
| [Threads](#threads-integration) | Public photos, videos and ordered carousels. |
| [X](#x-integration) | Videos, GIF animations and photo sets. |
| [Douyin](#douyin-integration) | Public short videos and photo posts. |
| [Weibo](#weibo-integration) | Public videos and photo albums. |
| [Bluesky](#bluesky-integration) | Public videos and image posts. |
| [Reddit](#reddit-integration) | Public Reddit-hosted videos, single images, animated GIFs, ordered galleries and pictures attached to individual comments. |
| [Snapchat Spotlight](#snapchat-spotlight-integration) | A single public Spotlight video. |
| [9GAG](#9gag-integration) | Public picture posts, MP4 videos and animations. |
| [Added applications](#adding-another-source-application) | Choose an installed app or import its name and package. The arrow learns compatible screens on demand. The source must supply a supported link or grant access to one image. |
| [Detection only](#setup-and-calibration) | A scan can verify Share in another social app. Downloads require a configured integration and a supported way to retrieve the media. |

The app selects the best accessible media it can verify. An item can play in a signed-in app while its public link returns a smaller rendition or no media. See the [physical phone checks](docs/CR-014-PHONE.md), [controlled tests](docs/CR-014-REPORT.md), [pending work](PENDING_CHANGES.md) and [blocked items](BLOCKED_ITEMS.md).

## Floating download control

- **Tap the arrow** over the intended post. It briefly shrinks to 78% to acknowledge the press. **As soon as the link is copied, you can scroll.** The background download stays with the item you chose. The app ignores another tap while it is still handing off that request. Once the handoff finishes you can start another download while the first file transfers.
- The ten sources added after YouTube share one detection policy. The arrow can appear for a recognized icon-only Share button or a command labeled **Open share menu**. The app checks the current action and favors a direct **Copy link** command, then a clearly labeled **Share via** route to Copy. It stops on conflicting controls or a different identifiable post. It never selects a recipient.
- In a scrolling feed, a tall photo alone does not make a post a fixed viewer. The app checks whether the Share action scrolls with the post and finds the visible post again after a scroll. A separate fixed toolbar can reuse a verified position after live validation.
- **Press and hold** to open **Downloads** without starting a transfer. A notification or the download card shows whether a transfer actually finished.
- **Share a link manually** through Android’s **Share → Download with Media Downloader**. Send plain text containing one supported HTTPS post link. Messages longer than 16,384 characters are rejected. The receiver rejects two different supported links and closes after handling the request. This route works with Accessibility off. The Android share target accepts text. [Sharing an image from an added app](#profiles-coverage-and-recovery) uses a separate read grant.
- **Settings → App access** shows the Accessibility, display-over-other-apps and notification settings. The floating arrow needs the first two. Android 13 and later can prompt for notifications after the setup guide. The launcher uses the Media Downloader name and an adaptive icon with a themed monochrome variant. The Android package is `com.codex.mediadownloader`.
- The arrow appears on eligible source screens or during a setup test. It hides on unrelated apps, inside Media Downloader and for disabled or removed integrations. In split screen it uses the source app’s pane and checks the bounds again before acting. It stays below the system volume panel and remains attached when Android permits.
- The service uses window events to hide the arrow when another app takes over. It avoids reading the content of unrelated apps for this visibility check. Android grants Accessibility at the device level. Normal targeting uses bounded Accessibility lookups during a request, without screenshots, OCR, AI inference or continuous background searches.

### Setup and calibration

| When | What Media Downloader checks | What it saves |
| --- | --- | --- |
| **First launch** | The optional guide explains the arrow and lists installed, enabled download sources. Start calibration checks those sources only. | Dismissing the guide records that choice. A scan can save verified Share controls without downloading any posts. |
| **Settings → Detection** | Check one app or a selection, including eligible social apps that have no downloader integration. The scan opens the app, looks for Share and Copy link, dismisses the menu and verifies the return. | Local scan results and eligible Share selectors for the device and source version. This does not verify a saved file. |
| **An ordinary download** | The app checks the current post and its controls. An added app can learn a new screen on the first tap without a prior scan. | Confirmed controls and media types can be learned separately. A working download on an added screen requires a fresh verified file. Other apps are left alone. |

**First launch.** The three illustrated steps appear on a fresh install with no prior scan, before Downloads. **Next**, **Back** and the progress indicator guide you through setup. **Later** at any step or system Back at the first step skips the scan. Upgrades and detection resets do not replay the guide. Use **Settings → Detection → View calibration guide** to reopen it. The guide keeps its step on rotation and accommodates large text and short screens.

The final step shows **Done** if there are no eligible apps. With Accessibility off, choose **Review access → Open settings**. Returning from this guide handoff with access enabled starts the supported-app scan. Cancelling or returning without access stays on the last step. If access is already on, choose **Start calibration**. The notification prompt follows the guide or the return from calibration.

**Detection settings.** Each card shows support, scan status and selection. Supported sources appear first. **Select all apps** and **Deselect all apps** change the batch. Use **Recalibrate** on one card, **Recalibrate selected apps** or **Recalibrate all apps**. With no selection the batch action is disabled. The screen shows the current app and offers **Stop scan**.

| Action | Effect on saved data |
| --- | --- |
| Recalibrate | After the access check, clears the selected apps’ previous scan results and local control positions before opening the apps. Share IDs learned from successful downloads are kept separately. Stopping a batch cancels the remaining queue. |
| Reset on one card | Clears that app’s scan result, saved Share hints and local control positions after confirmation. |
| Reset all detection data | Clears results, Share hints and local positions for all apps and restores the default selection after confirmation. |
| Settings → Applications → app → screen → Reset this screen | Clears calibration and setup checks for that screen. Other screens remain available. |

These actions preserve downloaded files and their history. Use [Applications](#adding-another-source-application) to test an actual download or repair a specific control.

### Share and Copy link

1. **Identify the item.** The arrow selects a post in the active app window. The app checks the owner of each action and uses independent media identifiers when exposed. A conflicting known ID, a covered control or an ambiguous choice stops the automatic step. The [TikTok Story exception](#story-downloads) uses one fresh copy even if playback advances after Share opens.
2. **Open the menu.** On a direct built-in **Share → Copy link** route, a new Share window from the same app can trigger one early check. The app combines repeated window events, then looks for a unique, fully visible Copy link button with a native click action. It checks the target again immediately before clicking. A missing or moving button can fall back to the regular lookup without repeating a dispatched click.
3. **Read the fresh result.** A clipboard change can wake the reader as soon as the overlay has focus. The clipboard must contain one item dated at or after the current Copy action. An old clipboard value, mixed text and URI, an embedded intent or competing links cannot satisfy the request. After reading the result the app releases focus.
4. **Continue browsing.** After Copy, the downloader keeps the original selection and available album details. You can scroll immediately in any supported app. Instagram Home and Reels still verify the selected item before Copy. Other sources retain their existing selection without that check. The app validates the fresh link against the source, workflow and any independent media ID captured at the tap. A stale, ambiguous or conflicting link still fails. Closing the original menu is separate from the transfer. A swipe cancels delayed navigation.
5. **Queue once.** The service saves the request receipt and its job together. Replaying a delivered request returns the original job, including after a restart. A later intentional tap has a new request ID and runs the [active and saved file checks](#downloads-page-and-notifications). Queue acceptance confirms receipt. The download card shows the file result.

The early menu check waits at least 144 ms after Share and 48 ms after the first eligible window event, provided both fit before the regular check. The regular check stays scheduled for 340 ms after Share if needed. There is no timer for a post to return after Copy. Stories, rotating menus, multi-step routes, Android’s chooser and added profiles keep their own menu handling. The 22-second overall capture limit applies to controls and handoff only. File transfers have separate timeouts.

On one TikTok portrait post on the HMD Skyline, median tap-to-Copy time fell from **449 to 323 ms** and median time to queue acceptance fell from **1,800 to 1,611 ms**. Three baseline and five updated taps each dispatched Share and Copy once. The [timing record](docs/architecture.md#tiktok-share-and-copy-timing--16-december-2026) compares two development builds on the same phone and excludes transfer time.

### How the app finds controls

The app chooses a method for each action. A stable toolbar, a scrolling post and a changing menu can use different methods on the same screen. A saved position always requires a live check of the app, window, intended item, control identity, visibility and obstructions.

| Control | How it is found |
| --- | --- |
| Fixed button | Reuse a position relative to the window after independent successes on at least two distinct requests and items in a compatible layout. Repeated observations of one unchanged post do not qualify. A settled full-page post can qualify separately from rows in the same feed. |
| Button attached to a moving post | Find the current post first. A relative offset can be reused only after its complete container has moved and the action kept a consistent position inside it. Otherwise look up the button live. |
| Reordered or changing action | Look for the action by its current resource ID, accessible description, text or context. Resolve Copy link and Android destinations by identity on every use, even when the order changes. |

- A verified button or its clickable parent receives the action directly when possible. If a normal step permits a gesture, the point comes from the freshly verified bounds. A child caption and its enclosing button can represent one action. Two independent matches remain ambiguous even when their rectangles coincide.
- If a built-in or added app changes its Share ID or location, a live action label, tooltip, description or recognizable Share ID can identify a replacement on the same item. A count alone is insufficient. An explicit Like, Save or publish action vetoes a stale Share hint. Localized Android labels and known translations help, but coverage depends on the source and language.
- Up to six layouts are retained per control. A changed app version, device, window, rotation, density, font or display scale, language, direction, cutout, keyboard or obstruction can invalidate a shortcut. It tries up to two compatible saved positions before a live search. With the keyboard visible, it uses the live screen and skips position learning. Two consecutive position failures suspend that shortcut. Reliability and measured cost, including validation, help choose between methods.
- Complete calibration survives app restarts. Unconfirmed position evidence is held in memory. A successful recovery can save a replacement ID and layout on that device. An incomplete or covered view cannot train a position. If the action remains unclear, uncover it, share manually or repair the control.

### Share lookup by view

| Source and view | Current Share lookup |
| --- | --- |
| TikTok For You and playlist feed | Find the pager item under the arrow. A settled full-page Share can qualify for a fixed shortcut. A moving row needs a live anchor or lookup. Verify the current post before activating the controls. |
| TikTok current Story tab | Check the current viewer and available account before Share. Wait for a moving Copy tile to settle. Copy once and submit at most one job. |
| TikTok rotated full-screen video | Use the current player’s identified Share action. If it is hidden, show the controls first. The action can run in landscape. |
| Instagram scrolling Home feed | Match the media under the arrow, its column and adjacent Send row. Reacquire the original group through at most three short reveals. |
| Instagram opened Reel and current Story tab | Match the viewer’s own action and ignore retained Home rows. For Stories, validate one fresh Story link against the account selected at Share. |
| RedNote opened photo or video post | Select Share or More from the current toolbar, note or feed. Use the original post clues through Copy, then let the user move on. |
| RedNote rotated video and full-screen photo | Require an identifiable player action. For photos, reveal the controls or use View Notes and check the underlying detail before returning. |
| Facebook scrolling feed and posts | Match the live post containing the arrow. Locate that row’s Share or More control and validate the action. |
| Facebook Reels, videos and rotated player | Recognize the current viewer and verify a unique, unobstructed Share button, including one that announces a changing count. |
| Facebook photo viewer | Distinguish the opened photo and toolbar from a feed row. Check the copied link against the selected workflow and available photo ID. |
| Facebook current Story tab | Require a Story viewer and fresh link for one tab. The Stories tray alone cannot select a tab. |
| YouTube Shorts viewer | Check the visible player or full-frame image and its Share action. Use the shared viewer calibration and confirm a fresh video or image-post link. |
| YouTube photo posts | Locate Share in the selected post and require a post permalink. Reacquire it when the row moves. |
| Kwai short videos | Check the visible video’s Share control and copy a fresh Kwai link. Reuse a verified position only in the matching player. |
| Likee short videos | Match the visible video and its Share action. Check the Likee destination before accepting the link. |
| Pinterest Pin viewer | Use the opened Pin’s verified Share action. Confirm a fresh link to that Pin. |
| Pinterest scrolling Pins | Find Share inside the selected card and reacquire it after scrolling. Skip an ambiguous grid. |
| Threads media viewer | Validate the viewer’s Share control and accept only a fresh Threads post link. |
| Threads feed | Find the selected row’s Share control again on each tap. Skip unrelated replies. |
| X media viewer | Validate the viewer Share control and identify the exact status, including links ending in photo or video numbers. |
| X timeline | Reacquire the active post’s Share control after scrolling. Require an X or Twitter post link. |
| Douyin post viewer | Validate the visible post’s Share action. Confirm a Douyin post link, including video and photo links. |
| Weibo media viewer | Validate Share in the current media viewer. Accept only a Weibo post or video object link. |
| Weibo feed | Reacquire Share on the selected post as the feed scrolls. Exclude other cards and comments. |
| Bluesky media viewer | Use the visible Share action on the open media. Confirm the exact Bluesky post. |
| Bluesky feed | Reacquire Share within the selected feed post. Resolve the author and record key together. |
| Reddit media viewer | Recheck the visible toolbar when Reddit shows the controls again. Use only its single Share action and ignore the feed underneath. |
| Reddit feed | Identify the visible post and look up its current Share control after scrolling. |
| Snapchat Spotlight | Require the selected Spotlight tab and an unambiguous Share action. Exclude Send, recipient rows and other tabs. |
| 9GAG media viewer | Use the verified Share action for the opened media. |
| 9GAG feed | Locate the Share action on the selected post again after a scroll. |
| Each future source and new view | Identify the media and workflow separately. Test fixed, moving and ambiguous controls, replacement at the same location and profile recovery before claiming support. |

### Menu changes and covered buttons

- A Copy link tile can expose its own ID twice, once on the button and again on a nested icon. During a menu animation, the downloader can wait for up to two fresh checks of the same window. It must still find a single live action. Separate Copy buttons, an interactive wrapper or a permanently clipped icon cannot authorize a tap.

A Share menu can label both the Copy button and its caption. When both belong to the same tile, the app checks the clickable owner. During opening, duplicate labels on one action or a brief overlap can trigger up to two fresh observations. A rotating menu must settle before activation. It looks for the same button ID or, if there is none, an exact Copy label within the same identified, non-scrolling parent. A competing control, clipped button or two distinct Copy actions can stop the step without a click or a saved position.

If Instagram temporarily hides an identified Reel while its menu closes, the app gives the Reel time to reappear. If RedNote leaves a recognized Share sheet open, the app closes it once and checks the active post again. A different identifiable item or an unrelated window stops the request. For [Android sharing destinations](#sharing-routes-and-repair), the app follows the named destination within the current chooser.

### What a Detection result means

A verified result means the scanner found a labeled Share action, saw Copy link in its menu and matched the same action and post after dismissal. It does not press Copy to start a download. A changed device, missing device identity or changed or unknown app version makes the result unsuitable for reuse. The regular arrow can still try a live lookup.

- **Scope.** Detection lists enabled download sources first. It can also list eligible launchable social apps by category, known package, package name or label. The general list excludes private messengers and browsers. A newly registered download source can participate regardless of its social category.
- **Selection.** The scanner waits for window geometry to settle and rechecks after a scroll or resize. It can handle several visible Share buttons with different IDs or labels. Each needs its own identifiable context. Replacing a candidate, adding a control or changing a post restarts the check within the same 30-second verification budget. A small layout shift is acceptable if the same item and action remain uniquely identifiable.
- **Saved data.** Local results include the source version, device identifier, selectors and sample bounds. A stored ID can narrow a later search. A scan by itself cannot establish that a control is stationary. The sample rectangle alone never authorizes a click. Visible creator and caption clues used to check a post are temporary.
- **Partial or uncertain results.** Finding a possible action, seeing an unlabeled icon open Copy, encountering identical post clues paired with the same selector or reaching a timeout can leave the screen unverified. A normal download can still use a source’s own live rules. The card explains whether to open a single post, close a menu, uncover a button or recalibrate.
- **Prompts and interruptions.** A brief empty or covered screen can be checked again. Detection leaves consent and sign-in choices to you. It may dismiss an Android crash dialog that unambiguously names an app in the scan queue. A crash, an unreadable window and an app that cannot be launched are reported separately.

| App | Navigation allowed during an explicit check |
| --- | --- |
| TikTok | On the selected English For You tab with one full-size post in its pager, advance up to twice past a LIVE preview or a Share action without an identifiable post. Normal taps do not use this scan navigation. |
| Instagram | In Home, make up to six short scrolls to reveal Share or find a post with readable context. A clipped previous post or an embedded recommendation cannot stand in for the selected post. |
| RedNote | From Explore, open one fully visible card and return. If the app resumes on a recognized Share sheet, close it once to check the post. Photo details need a visible account and title or body to verify a scan. A video toolbar with a unique labeled Share can verify without a caption. |
| Facebook | Look for two nearby text clues in the post containing Share. Make up to four scrolls within the current list. Verify identifiable actions and separately report any clipped, unverified rows. |
| YouTube | Use the existing automatic Share and Copy link workflow. A verified viewer control can be remembered. Scrolling photo posts use the live row. |
| Kwai | Check the visible video’s Share control and copy a fresh Kwai link. Reuse a verified position only in the matching player. |
| Likee | Match the visible video and its Share action. Check the Likee destination before accepting the link. |
| Pinterest | Use the opened Pin’s verified Share action. Confirm a fresh link to that Pin. |
| Threads | Validate the viewer’s Share control and accept only a fresh Threads post link. |
| X | Validate the viewer Share control and identify the exact status, including links ending in photo or video numbers. |
| Douyin | Validate the visible post’s Share action. Confirm a Douyin post link, including video and photo links. |
| Weibo | Validate Share in the current media viewer. Accept only a Weibo post or video object link. |
| Bluesky | Use the visible Share action on the open media. Confirm the exact Bluesky post. |
| Reddit | Check the current post's Share action and the returned link. A moving footer is never a saved tap position. |
| Snapchat Spotlight | Use the Share control of the active public Spotlight. A video or generic Share label alone is insufficient. |
| 9GAG | Use the selected feed row or open viewer and check that the copied address belongs to 9GAG. |
| Other eligible apps | Where supported, open one unambiguous video card with a video description, title and creator. Detection can follow Share via to Android’s Copy action. A bilibili Share label can include a localized numeric count. These examples do not register a media provider. |

The [earlier control verification report](docs/CR-013-REPORT.md) separates phone results, simulated layouts and remaining limits. All new sources must preserve the [per-view targeting and verification rules](#requirements-for-future-built-in-sources).

## Button appearance and settings

- **Settings** loads one category at a time. The menu includes Button placement, Button appearance, Background, App access, Applications, Detection, Download network, In-app VPN, Diagnostics and Reset appearance.
- **Button placement** gives each of the 33 choices its own side, vertical position (10–90%) and distance from the border (0–120 dp). The table lists the defaults. The percentage sets the center height within the available area. Added apps share the TikTok portrait settings.
- **Live preview.** The border arrow shows the selected placement and the centered icon shows its style. Button appearance and Background retain the last layout you visited. Edits save immediately. Rotation preserves the preview even if you opened Downloads from a notification. Version 2.3.0 fixes a preview mismatch in v2.1.0 without resetting saved values.

| Button placement menu | Position used for | Side | Height | Gap |
| --- | --- | --- | ---: | ---: |
| TikTok | Portrait, including Stories, and the shared position for added apps | Right | 50% | 0 dp |
| TikTok full-screen landscape | Rotated TikTok player | Right | 50% | 6 dp |
| Instagram feed posts | Home and non-Reel views, including Stories | Left | 44% | 6 dp |
| Instagram Reels | Opened Instagram Reels | Left | 39% | 6 dp |
| RedNote photo posts | Photo details and full-screen photos | Right | 49% | 6 dp |
| RedNote videos | Portrait video | Right | 49% | 6 dp |
| RedNote full-screen landscape | Rotated video player | Right | 50% | 6 dp |
| Facebook feed posts | Scrolling feed and opened posts, including multi-photo posts | Left | 46% | 6 dp |
| Facebook Reels | Opened Reel | Left | 41% | 6 dp |
| Facebook photos | Opened photo | Right | 47% | 6 dp |
| Facebook videos | Video detail with player and comments | Left | 37% | 6 dp |
| Facebook full-screen landscape | Rotated video player | Left | 50% | 6 dp |
| Facebook Stories | Current Story tab | Left | 43% | 6 dp |
| YouTube Shorts | Videos and image posts in the viewer | Left | 41% | 6 dp |
| YouTube photo posts | Scrolling channel posts and albums | Left | 46% | 6 dp |
| Kwai short videos | Public short videos | Left | 42% | 6 dp |
| Likee short videos | Public short videos | Left | 43% | 6 dp |
| Pinterest Pin viewer | Original Pin images and video Pins | Left | 43% | 6 dp |
| Pinterest scrolling Pins | Original Pin images and video Pins | Left | 48% | 6 dp |
| Threads media viewer | Public photos, videos and ordered carousels | Left | 42% | 6 dp |
| Threads feed | Public photos, videos and ordered carousels | Left | 48% | 6 dp |
| X media viewer | Videos, GIF animations and photo sets | Left | 42% | 6 dp |
| X timeline | Videos, GIF animations and photo sets | Left | 47% | 6 dp |
| Douyin post viewer | Public short videos and photo posts | Left | 42% | 6 dp |
| Weibo media viewer | Public videos and photo albums | Left | 42% | 6 dp |
| Weibo feed | Public videos and photo albums | Left | 48% | 6 dp |
| Bluesky media viewer | Public videos and image posts | Left | 42% | 6 dp |
| Bluesky feed | Public videos and image posts | Left | 48% | 6 dp |
| Reddit media viewer | Open video or photo | Left | 42% | 6 dp |
| Reddit feed | Scrolling public posts | Left | 48% | 6 dp |
| Snapchat Spotlight | Public Spotlight viewer | Left | 42% | 6 dp |
| 9GAG media viewer | Opened media | Left | 42% | 6 dp |
| 9GAG feed | Scrolling posts | Left | 48% | 6 dp |

The preview uses the current Settings window. During playback the app can adjust the arrow to fit the video bounds, available pane and visible controls.

- TikTok playlists keep the arrow clear of the right-hand controls. Opening a playlist sheet moves the arrow above it. Closing the sheet or returning from landscape restores portrait placement. Video bounds, available margins and the saved side, gap and height all affect the displayed position.
- **Button appearance** defaults to a white solid arrow at 100% opacity, 48 dp across with 8 dp padding. Adjust the size from 40–96 dp, padding from 0–24 dp and opacity from 20–100%. Padding is capped so the icon has at least 20 dp of space. **Solid**, **Outline**, **Simple** and **Tray** have transparent backgrounds and use the selected arrow color.
- **Background** defaults to **None**. **Circle** and **Rounded** use a selectable color and 0–100% opacity, initially 85%. The built-in arrow and background color pickers offer six presets and accept a custom `#RRGGBB` value.
- **Add icon image** accepts up to 30 custom icons in private storage. An input must be at most 4 MiB, 16–4096 pixels per side and have a transparent or partly transparent pixel. The app saves a scaled PNG copy. Custom images keep their colors and use the opacity setting. You can select or remove them. If the selected image cannot be loaded, the solid arrow is shown.
- **Reset appearance → Restore default appearance** restores all placement and style defaults and clears the custom icon selection. The imported icon files, calibration and download history stay on the phone.

## Capturing and downloading media

### What happens during a download

- **File selection.** The downloader reads the chosen post’s accessible media independently of the source app’s Save action. Several candidate URLs may produce several small range requests. For a single video URL, the downloader goes straight to the transfer. When several versions exist, it checks headers where possible, skips a known audio-less video that requires sound and has no paired track, then ranks the candidates. A failed probe can leave the source’s listing available for comparison.
- **Final quality.** A complete candidate must pass media checks. TikTok prefers a verified wide version and RedNote prefers a valid original upload. Otherwise more actual pixels win, with byte size as the tie-breaker. Another full transfer may be needed if the selected file fails, is smaller than expected or a remaining candidate can improve it. Instagram and Facebook can combine compatible audio and video tracks into one MP4 when the source supplies them separately.
- **Concurrency.** The foreground service allows three active transfers in total. A job waiting for connectivity releases its slot so a granted local image can still be read before the permission expires. Returning jobs wait for an available slot. Losing connectivity does not create a second download card.
- **Publication.** The app writes to Android’s public Downloads collection with the item marked pending. It publishes a file after writing and checking it, removes unsuccessful outputs and cleans up temporary transfer files. No broad storage permission is required to save or open its own files.

- A video with source audio is saved as **one MP4 containing video and audio**. The app checks both tracks have samples and, for videos at least two seconds long, checks that audio starts within the first 20%, reaches the last 20%, and has no gap longer than 20% of the video. A TikTok post that explicitly declares a subsecond original sound can instead keep that short sound when its MP4 audio samples match the declared duration. The same check runs after metadata is added, before publishing the final MP4. Instagram and Facebook can save a video-only file when the source explicitly identifies it as silent and supplies no required audio track. The app records actual dimensions and codecs.
- When a media server declares its response length, the transfer checks that every byte arrived before accepting a candidate. If either an HTTP 200 or 206 response includes `Content-Range`, it must prove coverage of the whole file from byte zero. An incomplete or unverifiable range falls through to the next candidate.
- The transfer records progress, downloaded and total bytes when known, speed, stage, and estimated remaining time when calculable. Failed jobs remain visible with their error reason.
- An active download waits on its existing Downloads card when the connection drops and resumes automatically when a usable network returns. A video can continue from its last byte when the server provides a safe validator and byte range. Otherwise its incomplete stream restarts. Phone tests covered a RedNote video interrupted after its first 6.7 MB and a nine-photo RedNote album interrupted between photos 8 and 9. Both completed on their original cards after connectivity returned, without duplicating previously saved files.

### Where the media comes from

- A built-in integration identifies the current post and retrieves its account/profile name, account ID, video ID, publication time, caption, hashtags, thumbnail, and available playback URLs when those fields are supplied.
- **Download with incomplete public post details.** The built-in sources save available media tied to the exact requested post even when creator, caption, or publication details are incomplete or absent. Unknown fields stay empty. An optional Instagram owner lookup failure and an unusable publication date derived from an otherwise exact legacy Instagram post ID do not block its photo or video. If the source exposes no usable media, the app reports that separately. Synthetic checks and isolated phone transfers covered partial and missing metadata for TikTok, Instagram and RedNote. Facebook parser tests cover an exact public video with missing metadata. An unrelated video or a poster alone cannot satisfy that request. Controlled real-response files retained decoded image or video/audio payloads. A naturally captionless Instagram mixed post saved without invented caption metadata. Naturally absent creator/date cases and natural sparse cases in TikTok and RedNote remain unobserved. No metadata retry or later backfill was added.
- For public media, resolution uses a fresh anonymous web session separate from the source app's signed-in account. When several URLs represent one video or photo, the app checks bounded byte ranges for dimensions and a video audio track, then normally fetches only the selected complete rendition. The saved file is still decoded and validated. A failed or undersized selection may require another complete transfer. A public, full-resolution candidate with valid media completes without sending visitor cookies. An access rejection, or a page returned in place of MP4, may retry that candidate with the resolver's own anonymous visitor cookies. Rate limits do not trigger that retry. For TikTok albums, public photo renditions are probed before a visitor retry is considered when the best decoded size is below the source-listed size. This limits account-linked traffic but cannot guarantee that a platform will not rate-limit or block requests.
- TikTok page lookup has a wall-clock deadline, including connection and TLS setup, so a stalled request eventually reports a failure. A transient transport failure can retry the exact post or Story identity once. HTTP rejections such as 403 and 429 are not automatically retried. The deadline does not make an unreachable source available.

### Public browser fallback

- Tap the same arrow once. After the app captures the link, you can scroll, keep watching or switch apps. The same Downloads entry, progress display, notification and retry controls stay in use. Recovery can add time to the existing lookup stage.
- The normal resolver runs first. A complete result goes straight to the downloader even when optional text is missing. The fallback checks the same public page and any verified embed for the selected post. A complete HTML result needs no JavaScript. The app can distinguish missing Threads layout information from an explicit refusal. A first lookup that reached the app’s own time limit while still connected can try one bounded public lookup.
- If a public page still has only a player, thumbnail or incomplete list, one off-screen, muted Android WebView can run the page scripts. It uses separate temporary storage and follows the current Android connection. It never imports a signed-in session. Devices that cannot provide isolation and verified mute, and app-specific proxies the browser cannot honor, skip this step.
- The browser reuses usable HTML. When the initial request returned an empty shell or a post-specific error with no usable media, it can load the verified post directly once. It checks the post, active item and media sources together. It recognizes ordered photo strips without numbered buttons, links attached to the post itself and media that appear after the page runs. It follows only the verified carousel's controls, reconstructs order even from the middle and waits for full versions. Similar-looking photos keep separate positions. Recommendations, ads, unrelated tracks and playback fragments cannot establish a match.
- **Media that appears late.** The background browser waits for the document to finish loading, then watches for changing media and completed resource requests within the same time limit. It can retain a higher-resolution source when the same player switches quality. If a video transfer failed before saving any bytes, the browser keeps watching for a fresh file at least as large as the failed version. It drops unrelated page resources and checks the selected item and timeline before pairing audio. A generic error shell can still populate during the remaining wait. Explicit refusals and cancellations stop immediately. The diagnostic log records counts and timing without stream addresses. See the [phone and emulator results](docs/BACKGROUND_BROWSER_STREAMS.md).
- The regular downloader verifies and saves the best usable photo or video sources. Paired tracks must belong to the same asset and timeline. Source-silent video retains the source's existing rules. A temporary player address alone cannot be saved.
- Supported Stories use only the shared Story item. The browser never advances a Story. Granted local images and Reddit comment pictures keep their dedicated paths. For a partially saved album, the retry checks the item list and keeps files already saved.
- The Instagram stream/audio retry and Reddit public-page reader share the same single browser allowance. If all candidate addresses for a video expire or fail before any bytes are saved, the fallback first checks the fresh public listing. If the browser allowance remains, it can inspect the player for an untried direct file from the same post that meets the original quality requirement. An interrupted transfer keeps its normal resume behavior. The short wait for an eligible public page retry is capped at five seconds. A page refusal, login, private page, challenge, rate limit or uncertain identity cannot start scripted recovery.
- An unsuccessful attempt preserves the underlying error. Stopping a job ends its browser work and prevents late writes. Diagnostics record source, timing, counts and outcome without page contents or signed media URLs. Browser recovery and finding a Share control are separate operations.
- Instagram albums can list a creator name before the post code in their social preview link. The fallback accepts that form only when the ordinary canonical address, embedded owner, post ID and complete album agree. The preview link is never used for navigation.
- See the [background browser verification](docs/BACKGROUND_BROWSER_VERIFICATION.md) and [HMD phone results](docs/BACKGROUND_BROWSER_HMD.md) for provider coverage, saved files and live-site limits.

### Changes to public post data

The parsers look for the selected post inside public page data. They can handle certain renamed scripts, wrappers and fields within bounded searches. Matching the post identity and validating the media are still required. A different post, a source rejection, an inaccessible page or a new authentication requirement can still stop the download.

| Source | How it handles a changed response |
| --- | --- |
| TikTok | Read the numeric post ID after a redirect. Look for the exact post in other scripts if the familiar one has no usable media. Ignore recommendations and respect explicit source denials. |
| Instagram | Match the shortcode and numeric ID. Check for restrictions on that exact post and accept only one unambiguous set of children for a declared album. |
| RedNote | Check later scripts if the first state is stale. Validate original asset paths and look for identified clean streams belonging to the note. |
| YouTube | Match the exact video or post ID. Choose the largest supported public video with audio or the original images in post order. |
| Facebook | Inspect the selected item’s nested photo data, video descriptions and DASH manifests. Exclude comments, neighboring posts, recommendations and thumbnails offered as substitutes. |

The search limits nesting and total work. Discovered candidate URLs exclude private and local hosts.

- **Opaque public media fields.** TikTok also checks bounded direct post branches whose names contain neither `video` nor `playback` when they carry video dimensions and a usable stream. A branch declaring another post ID is excluded. RedNote accepts a clean-stream or original-upload branch even when its direct field name is opaque and its page script is renamed. Instagram already discovers media inside an exact shortcode and numeric-ID product without relying on the enclosing wrapper name. These adaptations retain source-specific identity and stream checks. An inaccessible or unidentifiable source still fails.
- **Encoded public page data.** The shared page extractor can read bounded object or array data passed as a literal string to `JSON.parse`, including escaped characters. TikTok, Instagram, and RedNote still require the requested post identity before accepting media. An explicit TikTok public-source rejection remains a failure.
- **RedNote renamed video asset paths.** An exact note's opaque video branch can supply a clean stream type alongside a URL under a new CDN path. The resolver pairs that declaration with the URL, rejects stamped types and conflicting stamped paths, and skips nested branches carrying a different note ID. Original-upload discovery also skips unrelated and foreign-note branches. The saved candidate still goes through the normal media quality and clean-stream checks.
- **TikTok renamed photo asset paths.** Current photo-path IDs retain their stored value for Retry compatibility. A new safe CDN path with a sufficiently unique asset token can use that token for an opaque per-photo ID, even if mirror hosts or parent path names differ. Conflicting tokens produce no durable ID. The exact post, item position, decoded photo quality, and existing retry checks still apply. Controlled renamed-path tests pass. The live phone album tested so far used TikTok's current path shape.
- **TikTok renamed album fields.** For an exact photo post, a bounded fallback can find one ordered array of photo records even when the public page script, album container, and row field names change. It excludes related, foreign-post, and ambiguous arrays before download. The normal quality probe, file metadata, duplicate prevention, and missing-photo Retry still apply. Controlled renamed-field checks pass. Two live albums with the current field names saved all photos on the installed build.
- **Instagram renamed album fields.** For an exact post that declares an album, an empty or absent legacy child field does not hide a single valid ordered list under renamed nested fields. The bounded scan rejects related posts, foreign post IDs, changed child owners, and ambiguous lists. The standard photo resolution, video audio, metadata, and duplicate checks remain in place. Controlled changed-field cases pass. A live nine-photo album on the installed build saved all nine current-schema photos.

### Connection settings

- Network settings can use Android's current network/VPN or an app-specific HTTP or SOCKS proxy. The saved host and port apply to public page requests, video and photo transfers, and thumbnails. Existing connections finish on their prior route. A connection test checks generic HTTPS and TikTok separately. Proxy authentication is not yet supported.
- On Android 11 or later with IPsec tunnel support, the app can configure an Android-managed IKEv2 VPN profile using a user-supplied server, identity, and pre-shared key or username/password. A provider CA certificate can be imported or removed when needed, and Settings shows the profile's connection state. Android asks for VPN consent. The app does not store the secret in its own preferences. Connecting replaces the phone's currently active VPN. The configuration UI has been exercised. A live connection remains [unverified](BLOCKED_ITEMS.md), and the VPN cannot guarantee that a source will provide media.

## File names and embedded metadata

When the source supplies a publication time, filenames use the phone’s local time in `yyyy-MM-dd_hh-mm` format. The date follows the media ID and precedes any album item label. The hour uses a 12-hour clock. The app omits unavailable profile, account or date fields. It never substitutes the download time for a missing publication time or renames earlier files.

| Saved item | Example with profile, account and publication time |
| --- | --- |
| Video | `example_profile_123_VideoID_456_2026-12-14_09-30.mp4` |
| Story video | `example_profile_123_StoryID_456_2026-12-14_09-30.mp4` |
| Photo in an album | `example_profile_123_PostID_456_2026-12-14_09-30_photo_002-of-005.jpg` |
| Video in a mixed album | `example_profile_123_PostID_456_2026-12-14_09-30_video_003-of-005.mp4` |
| Story photo | `example_profile_123_StoryID_456_2026-12-14_09-30_photo_001-of-001.jpg` |

Album indices and totals have at least three digits. Shared images from added applications use a [separate name](#profiles-coverage-and-recovery). When present, the source publication instant is written in UTC to MP4 `©day` or photo XMP `dc:date`. Phone checks covered dated filenames for a TikTok video, six TikTok Story segments, RedNote HEICs and an Instagram JPEG.

- Public post links retain only the supported path and required media identifiers. YouTube watch links retain only the video ID in `v`. Facebook watch, photo and album URLs can keep `v`, `fbid` or `set`. Tracking fields, personal tokens, fragments and temporary media addresses are excluded. A TikTok link uses the creator handle when available and the exact `@_` path otherwise. Malformed or unsupported public links are rejected.
- A new MP4 stores the clean source link in Comment, creator in Artist, title in Title, full caption in Description and hashtags in Keywords when available. It drops a punctuation-only title and removes a competing source `mdta` comment. Existing files are left unchanged.
- The app checks the video and any required audio again after writing metadata and before publishing the file.
- **JPEG, PNG and WebP from public posts** include the sanitized link and available post details in XMP. EXIF Comment holds the clean link. Simple ASCII creator and description values can also go in EXIF. XML character references preserve non-Latin text. The writer merges parseable XMP, reads back the result and checks the image before publishing.
- **HEIC originals** can update or create primary-image XMP without re-encoding on supported layouts. When the container cannot be updated, the details remain on the download record. A real RedNote HEIC with existing XMP and a controlled file without XMP passed readback. Naturally occurring files without XMP remain unverified.
- **Granted images from added apps** are read from the source’s Android content provider. There is no public post link to add to these files.

## Downloads page and notifications

- Downloads and Settings use a midnight blue dark theme with blue highlights, dark Android dialogs and controls, and light status bar icons. The download button's appearance remains separately configurable in Settings.
- The Downloads page lists active, completed, and failed jobs with counts, a progress bar, thumbnail, account/profile, filename, bytes transferred, file size, speed, and error or stage text as applicable.
- Expandable details show available video and account IDs, publication time, resolution, duration, video and audio codecs, start and finish times, and save location.
- A job thumbnail can come from a public post cover, a frame of its saved video, or a decoded saved photo. Album items have their own small previews. When a saved album photo is relinked, the app can regenerate its preview from that file.
- A card opens a validated public post URL in its source app where possible, with Android’s URL handler as a fallback. Tracking fields and fragments are removed. Facebook links can keep a required media identifier. The original share URL can remain in private history for a retry. A directly granted image has no public post link.
- For a complete single video, **Open video** and the thumbnail open the local file. In a photo album the thumbnail opens the first available item. Each saved photo or video also has its own Open action.
- Progress and result notifications are silent. Tapping a job notification opens Media Downloader on the Downloads page and focuses that job and its details. The summary notification opens the Downloads page. Completion and failure remain visible in the list after the transfer ends.
- Download records and appearance settings are stored locally. Custom icon images are stored in app-private files. The Downloads list can show its saved records without network access.

### Finding and restoring files

- Downloads lists the 15 newest matching jobs on each page. **Newer** and **Older** appear above and below the cards with the result range. A notification can open the page containing its job and expand the details. The history index updates in the background. Only the current page checks files. The list attaches visible cards on demand, with two thumbnail workers and an 8 MiB cache.
- **Search** runs offline across history. Every space-separated term must match the same record, ignoring case. Terms can match different fields. Try `instagram 1080x1920` or a profile name and a hashtag. Indexed fields include provider name, profile and account, post ID, filenames, links, title, caption, hashtags, media type, state, stage, error text, codecs, resolution, downloaded bytes and creation or publication date. Album items contribute filenames, kinds, formats, dimensions, codecs and errors.
- Pasting a recognized post URL searches for its clean identifier or lookup path. The query omits per-share tracking codes for all built-in sources, including Instagram, TikTok, Facebook and RedNote. X and Twitter status aliases share a post ID. A Weibo compact code maps to its numeric status ID. Bluesky identity includes the author as well as the record key.
- **Paste** is immediately left of the far-right **X** that clears the query. The result count and paging follow the filter. Search can find a shared image by its recorded package or filename. The provider label for links comes from the supported media service. The index does not store a separate launcher name for added apps. When there is no recognized post link, the current provider label defaults to TikTok, so use the package or filename for a granted image.
- An expanded album shows up to 15 ordered items at a time. **Show next** loads the next batch. Collapsing the card releases its item views. **Open video** targets the first saved video and stays visible when collapsed, even if the main thumbnail opens a photo.
- The app checks the recorded file first, then looks for an accessible match by filename and byte count. If Android cannot read a restored file, choose **Find saved video** on its card, or **Find saved photo** or **Find saved video** on the expanded album item. Android’s document picker lets you grant read access. A matching file can be linked across restarts without a new transfer.

### Retry and duplicate protection

- **Download again** appears beside **Open video** on a completed single video with a matching saved file and a known post. Confirm the filename to fetch it again in the background. Cancel leaves it alone. The app checks the original source, post ID, media type, file owner, name and byte count before replacing that exact Downloads file. Its filename, Android file ID and history card stay the same. The normal download arrow still blocks duplicates.
- **File details after Download again.** The card shows the saved dimensions, video codec and size even when collapsed. Expand it for exact bytes and the last successful save time. New replacements show the actual start time and the previous file’s specifications, or say when resolution, codec and size stayed the same. Older records show only what was recorded. A lower byte count can accompany a larger picture when the encoding changes. See the [six-file check](docs/TIKTOK_PLAYBACK_SELECTION.md#redownload-quality-and-file-details).
- While a replacement is running, the card separates the saved file from the incoming resolution. When it succeeds, the app refreshes the preview from the verified video if Android can read a frame. A refused attempt keeps the saved details and shows the reason. Progress, saved cards and notifications use decimal file sizes (1 MB = 1,000,000 bytes).
- A replacement cannot reduce the pixel count, drop existing audio or overwrite a saved TikTok video with a possible watermarked export. A private safety copy protects the write until the saved bytes and history have been verified. If the replacement fails, the card explains why the original was kept. After an interrupted write the app attempts recovery at startup. Read-only files and files owned by another app cannot be overwritten.
- **Retry download** is available for a failed or interrupted video when there is a retry source and no matching saved video. A completed card whose video has gone missing offers **Redownload video**. These actions stay visible when details are collapsed.
- The retry source is a saved post link, a share link or, for a recognized numeric TikTok ID, a reconstructed video link. RedNote can reuse its short share link. Without a retry source, the card has no Retry action. For an image shared through temporary read access, share the original image again if access has expired.
- **Retry missing photos** keeps the files already present. Mixed albums offer **Retry missing items**. A failed, interrupted, partial or completed album with known items is eligible when at least one is missing. A failed, interrupted or completed album with no item list can request it again. Completed albums show **Redownload missing photos** or **Redownload missing items** as appropriate.
- Retry reuses its history card and checks any previously known post ID and media type. If the earlier attempt stopped before a short link revealed the post ID, the app checks again when the ID becomes available. A matching active transfer or intact saved file blocks a second transfer. If the same post was saved through its regular link, the app keeps that download and removes the unfinished duplicate card. Missing or incorrectly sized files remain eligible for repair.
- If a retry fails after a previously saved file reappears, the app checks that file's exact name and byte size before restoring the card to Complete. A partially available album keeps its saved-item count and stays retryable. A failed missing-video retry retains the original file identity so a later restored copy can still be checked.
- The app blocks another copy while the same post is downloading or all its recorded files are present. Links with different tracking text can still identify the same post. A saved file must match its recorded name and actual byte size. A deliberate retry can restore its own missing file even when a second card has a complete copy of that post.
- When Android terminates the app mid-transfer, the next start marks the job as interrupted. Eligible jobs can be retried from the same card.
- Album retry retains each missing photo's recorded byte size so a failed network lookup does not prevent later relinking. New TikTok photo records also retain a hash of a recognizable photo-mode asset path, excluding the signed URL, mirror host, and rendition template. A retry rejects a different asset at that position. Posts without such a path and older records retain the index/type check. For JPEG records affected by an older retry that erased the byte size, picker relinking can recover it only when the filename, decoded dimensions, and embedded public post link match the saved record. Later checks use the recovered byte size. When all album photos are present after relinking, the card returns to Complete.
- On its first run, the app scans public Downloads for MP4s owned by this Android package that are not already in its history. It adds a completed card for each, reads any available video dimensions, codecs, and duration, and makes a frame thumbnail. Files owned by the earlier prototype package are outside this importer. MP4s already recorded as album children are not added again.

## Diagnostics and export

- **Settings → Diagnostics → Export diagnostic report** opens Android’s document picker. Choose where to save the text report, even if the saved failure count is zero. You decide whether to share it. The app excludes Android’s system log and does not upload the report automatically.
- Failures from downloads, albums, the overlay, thumbnails, history storage, icon import and unexpected crashes are stored privately. Separate operation traces record the stage and sanitized HTTP results. Control traces distinguish the requested and actual lookup methods, validation, fallbacks and error reasons. Capture records can include the early Copy check, its outcome and elapsed time.
- The app identifies a DNS lookup failure even if the request timer expires during lookup. The message omits the server name and URL.
- The report includes the downloader version, dedicated version fields for TikTok and Instagram, Android build, device, display, locale, network, storage, permissions and button settings. It includes up to 20 recent active, failed, partial or interrupted jobs, newest first. For an album, up to 10 item details are included with errors first.
- Event details redact web URLs, content URIs, local paths, long numeric IDs and common secrets. Job summaries can include cleaned public post links from the built-in sources. Facebook links may retain the identifiers needed to open the post. Review the report before sharing it.
- Logs cover the current UTC date and the previous six dates. On day eight the oldest date expires. The app checks on startup, at the UTC date change while running, and when logs are written, counted or exported. The daily limits are 512 KiB for failures and 256 KiB for operations. A marker records omitted events at the limit. Cleanup runs inside the app without a scheduled Android alarm.

## Photo album downloads

- **One tap, one ordered job.** The resolver requests the accessible list for the selected post, including photos you have not swiped to. For each photo it compares distinct available renditions, using bounded header probes where possible. It checks decoded dimensions and prefers more pixels, then a larger file at equal dimensions. A smaller public rendition can be the largest accessible one.
- If an Instagram public carousel response explicitly reports a total different from the supplied item count or says another page exists, the app rejects that incomplete album instead of saving the visible subset as a complete post. A response that supplies neither signal still requires source and device verification to establish completeness.
- **Instagram, RedNote and Facebook** reject a photo with fewer pixels than the listed size or an aspect ratio outside a 3% tolerance. A 90° rotation is eligible. If the source supplies no dimensions the downloader compares available pixels. **TikTok** can keep the largest accessible rendition when it falls below the listed size. The album card shows the comparison.
- Photo candidates with a declared response length are rejected if the received byte count differs, before their dimensions are compared or the file is saved. A complete HTTP 206 response is eligible only when its `Content-Range` proves it covers the whole photo from byte zero.
- New photos follow the [dated naming and metadata rules](#file-names-and-embedded-metadata). The record keeps the clean permalink when available, title, caption, hashtags, item order, filenames and file details. Eligible photos receive the available details in the file itself. A granted local image has no public source to embed.
- One album job displays the saved photo count, bytes, speed while transferring, and one ordered row per photo with a thumbnail, actual dimensions, source-listed resolution comparison, filename, error, and Open photo action when available. The displayed match check accepts an equivalent image shape stored at 90 degrees and at least the listed total pixels. It flags a smaller image or different crop. Silent progress and result notifications focus the album card. A partial failure retains saved photos. Retry missing photos resolves fresh image URLs and skips photos already saved in that job.
- **Mixed albums** retain the post order. Each video has its own checked MP4, codecs and duration. Each item keeps a filename, size, dimensions, error and Open action. Retry skips present files whose names and sizes still match.
- **Instagram carousels** can contain silent videos. The exact child must declare `has_audio=false` and expose no audio in its DASH listing. The card labels the video **Source silent**. Other videos require audio. A retry compares recorded child IDs at each position. Older records without IDs use item position and media type.
- On the HMD Skyline, a 20-item carousel saved 15 photos and five silent videos. A seven-item carousel saved four photos, two videos with audio and one silent video. A five-item carousel saved four photos and one video with audio. Each post had one download card.

## TikTok integration

- **Feed and playlists.** On a vertically paged screen the app selects the sufficiently visible post under the arrow. It excludes a preloaded neighbor and stops if two large items overlap the arrow during selection. After Share opens, it follows the menu even if the pager moves.
- **Current post.** Visible identifiers are read at selection. A missing caption alone cannot prevent capture. Identical captions from the same creator cannot establish an independent media ID. A covered Share action, including one covered by a temporary Save panel, can require a new tap after the panel closes.
- **Story.** The viewer and available account are checked immediately before Share. The one-copy rule applies after that point. See [Story downloads](#story-downloads).
- In TikTok's opened photo post, the arrow accepts the visible bottom-right Share action even when TikTok labels it simply “Share.” The control must be in the lower-right post action area, so a share action elsewhere in TikTok is not used as the current post.
- In TikTok's rotated full-screen view, the arrow remains visible and tappable. A tap opens the player’s Share menu, copies a fresh link and starts the background transfer while the player remains in landscape. Pager movement does not cancel Copy. If no independent media ID is visible, the app relies on the link the selected Share menu supplies.
- In landscape, the arrow follows the displayed video's bounds as its aspect ratio changes. It sits in the side gutter beside the video when there is enough room, or just inside the video border when it fills that side. Its selected side, gap, and vertical percentage remain saved independently from portrait placement.
- The arrow is shown as soon as TikTok's rotated player window appears. Rapid content updates are coalesced so they cannot keep postponing its appearance.
- Returning from TikTok's rotated full-screen player restores the saved portrait button position. The overlay uses the active TikTok window bounds during rotation, so a delayed service configuration cannot shift the arrow.

### TikTok media and quality

- **Prefer playback without the TikTok watermark.** For new video downloads the app keeps export links and sources labeled as watermarked in reserve. It tries the selected post’s playback versions first, even if the export is larger. It checks the video and required audio before accepting a file. If a playback link fails, other playback versions get priority over the export. Only an export may be available on some posts.
- This priority also applies to TikTok video sources found by the browser fallback. The app saves playback without cropping, blurring or re-encoding. A creator’s own logo or an unlabelled watermark can still appear. Changing modes leaves existing files alone. Use **Download again** to replace a specific saved video.
- **Settings → TikTok full resolution** is off by default. **Original mode** uses the existing transfer code for new downloads and ordinary retries. It selects a working video with sound already included. The switch is saved on this device. Each request keeps the mode it started with.
- With the switch on, a separate TikTok transfer can combine a larger picture-only stream with the verified audio from the same post. It checks the picture size, aspect ratio, duration and audio timing, then verifies the finished MP4. This can use extra data and temporary storage. If no compatible higher-resolution picture works, the complete playback version remains available. The switch does not affect albums or other apps.

- TikTok accepts direct video and photo post links as well as short shared links that redirect to an identifiable post. It validates the numeric post ID in the returned public data before collecting the creator, publication time, caption, hashtags, cover, and media candidates. An explicit public-source rejection or a different post ID fails without substituting another video or album.
- If TikTok's exact public post data omits a creator ID but still exposes media, the resolver keeps the account ID empty and can retain the creator handle from the final exact HTTPS post URL. If an exact public post has no playable video URL or its photo post has no image entries, the resolver checks the exact anonymous `@_` desktop page, then mobile and wide exact-post page variants before reporting unavailable media. It accepts media only when the returned numeric ID matches the requested post. It also adds distinct video renditions from exact-post variants to the bounded quality comparison, retaining at most two new mirrors per listed variant, size, and bitrate. The app does not invent a creator ID, publish time, or stream.
- The resolver compares distinct media renditions exposed to anonymous desktop, wide desktop, and mobile page profiles. For videos it prioritizes a verified wide rendition when one is available, then checks actual dimensions and the audio samples in the chosen MP4. A post whose public data explicitly declares a subsecond original sound can retain that short sound. Ordinary videos still need audio spanning the video. The same identity and quality checks apply to the rotated player and playlist view.
- On a TikTok photo route the app retains the redirected creator and post ID. If the public record is missing it can look for the same photo post on desktop, mobile and wide layouts. Resolution comparisons remain on that post. The HMD saved two nine-photo albums after the desktop response omitted details. The source controls which sizes are available.

## Instagram integration

- **Selecting a post.** On Home the media under the arrow and its adjacent Share row must belong to the same column. A small margin allows a border placement next to a nearly full-width post. A distant column, small tile or two overlapping candidates cannot replace the selected media. A header or caption from a neighboring column cannot identify the post. Parallel columns have controlled test coverage. The live phone feed showed one column.
- **Identifying the selected post.** When available, the check combines the selected post’s header and own footer caption. If the header scrolls away, the footer can provide the clue. A partially visible post can still be located after scrolling past a call-to-action row. The search reacquires the original media group and checks its description when available. A different intervening post stops the step. A failed reveal without a sheet does not send Android Back.
- **Carousels.** The app reads the slide total from the post that owns the selected Share action. An inner photo or video group within a carousel belongs to that carousel, even if both have identical bounds. Separate posts remain distinct. The count survives retries. A new tap can restore a missing count on an unresolved failure for that same post without creating a duplicate. A matching count alone cannot prove identical ad content.
- **Opened Reels.** A viewer title or Reel pager can distinguish the player from Home. The app reads the caption’s visible text and accessibility description at selection. An explicit media link can identify a Reel even with a hidden author. Conflicting IDs stop the action.
- **Scrolling during capture.** Instagram Home and Reels check the chosen post again before Copy when visible. A change to the selected post or movement of its feed or player stops the action while Share is opening. After Copy you can scroll immediately. A link that conflicts with an ID from the original selection still fails.
- In Home, automatic Share reveal runs only when the first lookup found no Share row for the post under the button. A covered or disappearing Share control does not trigger a speculative scroll. The reveal uses the original post group to locate the intended button.
- **Separate controls.** An opened Reel uses the current viewer’s Share action and ignores retained Home rows. A Home post ignores the Reel rail. An avatar on Home cannot select a Story without its viewer and Share action. Competing matches stop capture.
- When a tall Instagram Home post has its Share row below the viewport, the button can make up to three short reveal gestures. After each, it reacquires the original media group and checks any available media clue before accepting a Share row adjacent to that post. It continues only while that media remains near the bottom of the screen. A two-gesture case was verified on the HMD. The preceding ad's visible Share was ignored.

### Instagram media and quality

- After copying a link, Media Downloader can dismiss the original Share sheet once if the feed is unchanged. The download uses the copied link in the background.
- The first request reads the clean public post or Reel with Android’s normal HTTP settings and the app’s selected connection. It sends no Instagram sign-in, personal sharing parameters or source-app cookies. The returned shortcode and numeric post ID must match. A complete page needs no other post lookup.
- For a known carousel, the reader searches past covers and partial listings for the complete set of ordered children. It checks the exact post’s public embed if necessary. A cover or standalone video cannot stand in for an album.
- **Album recovery.** If the public page returns an album error and the embed supplies no files, the same job can make one browser request. It reads modern carousel and older sidecar listings, checks the post, owner, item count, ordered IDs and media hosts, and keeps the normal original-size and file checks. A redirect to sign-in stops without opening a login page. Downloads explains the redirect and shows the expected item count. A post may still open inside Instagram.
- If Instagram returns a blank page or a sign-in redirect, the app can check the same post’s public embed. It never follows the sign-in address. A Reel with missing media or an incomplete size listing can also use its corresponding post page. Redirects must stay on HTTPS Instagram pages and retain the shortcode. The app checks the account when known and the order, IDs and media types of album children before combining listings.
- An explicit restriction on the selected post stops the public lookup. A rate limit without a usable server delay stops further post requests. When the server permits a short wait, the app can read a single same-post embed after that wait. Optional profile and browser lookups stop during cooldown. A known album cannot be replaced by one video.
- For a single-photo embed without structured media, the responsive image list must match the selected post’s cache key. Owner ID and caption from public oEmbed require a matching owner and media ID. A public profile can supply a missing owner ID. Missing descriptive information does not block a verified file.
- Photo downloads try the largest explicitly listed original first. If Instagram lists the original dimensions but gives only URLs for the sizes, Media Downloader reads image headers until it finds a full-size match. It verifies the downloaded file’s actual dimensions and crop, keeping other candidates for a failed attempt. Missing dimensions and mixed crops retain the broader comparison. A reported carousel count must agree with the returned items.
- For a video, the app looks through the public response for usable media belonging to the selected post. It can read a renamed field inside that exact record. Direct MP4s and paired DASH streams are compared by measured quality. Standalone videos and album videos can use a matching video and audio pair to produce a single checked MP4. Explicitly silent videos retain their original silence.
- Browser recovery remains available for eligible failures. A usable direct Reel skips the browser quality comparison. The largest rendition available anonymously can be smaller than the upload or the rendition available to a signed-in viewer.
- A tap from the middle of a photo carousel saves the whole album in slide order. On 25 December the [HMD Home feed checks](docs/SUPPORTED_APP_TESTS.md#instagram-direct-downloads--25-december-2026) verified all five photos from a tap on slide two, a single photo and a Reel with audio. Four earlier failures also passed on retry. All seven jobs used the first public page response without browser recovery.
- If an Instagram video has no usable static media or all listed streams fail the audio check, the app also tries an anonymous app-owned browser for the exact post. It accepts bounded video and audio tracks from one signed media asset only when the page still shows the requested shortcode and exactly one video. A changed post or ambiguous media fails. The source-app account session is not imported. One isolated phone test saved a fully decoded 1080×1920 VP9/HE-AAC Reel through this fallback. Other playable posts may expose different public media.
- An Instagram video child shared by its own exact Reel link can save without audio only when the exact public modern record explicitly says `has_audio=false` and lists no DASH audio. The app keeps the normal audio requirement when the status is missing. The installed phone saved such a child at 720×900, and its encoded video matched the same child already saved within its parent carousel.
- When an exact Instagram Reel's public response identifies that post but explicitly marks its media age restricted for logged-out visitors, the failed download card and diagnostic log state that source reason. The app does not treat an unrelated post's restriction as evidence and does not save a substitute stream. This does not make age-restricted media available anonymously.
- Photo albums use the shared per-photo quality comparison and save each photo that matches Instagram's listed resolution. On the HMD Skyline, a public four-photo carousel saved four 1080×1440 JPEGs, a two-photo carousel saved 3024×4032 and 1320×1760 JPEGs, and a seven-photo feed carousel saved one 1080×1350 and six 1630×2037 JPEGs. All matched their source-listed dimensions. Video downloads use the shared muxed MP4 and embedded-source checks. Download cards link back to Instagram, including failed jobs with a valid post link.
- A newer NASA single-photo post was captured from its visible Instagram feed post and saved as the largest rendition exposed by that anonymous embed, 719×744. The pulled JPEG decoded and contained the query-free post link, creator, and caption in XMP. That public rendition does not establish the upload's original resolution.
- Availability depends on the public response and network route. Two tested single-photo posts saved the largest publicly listed responsive images, 1439×1455 and 1440×1440. Matching oEmbed text is recorded when exposed. Missing text is not invented. One Reel exposed only a video-only file and failed visibly. A publicly listed rendition does not establish the original upload resolution.

## RedNote integration

- If a short-link host does not respond, try the same case-sensitive share code once on the other supported RedNote host. Omit forwarding parameters. Require an explicit post destination and keep its ID across redirects. A previously resolved download can also reuse its verified ID. A refusal or a rate limit ends the lookup.

- RedNote reads any available creator and caption when choosing the item. The Share menu can supply a fresh link even if the view or title changes before Copy. The downloader can close the original sheet using its own Close control. A swipe suppresses deferred navigation and leaves the download running.

- On an opened RedNote detail, calibration requires a visible account plus a title or post body as a temporary return-check key before it clicks Share or saves a verified selector. If the account or both content clues are missing, that detail scan stays discovered. The normal download button still uses its live Share control lookup. This does not turn the text clue into an exact post ID.

- On a RedNote full-screen video view, calibration can verify the single visible, labeled `navBarShareBtn` even when the caption is inaccessible. It still confirms the Copy link sheet and checks the live control again after dismissal. Multiple or unlabeled controls remain unverified without a post clue. A captionless video passed this scan on HMD Skyline with `verified candidates=1 keyed=0`. A separate captioned video passed with `verified candidates=1 keyed=1`. Two normal button taps separated by a feed swipe saved different current videos with audio. Other layouts and same-text replacements remain unverified.

- While copying a link from an opened RedNote video, a nonzero video-feed scroll event stops the pending download if the visible video changes. Swiping photos within an album or scrolling comments does not trigger this video-feed guard. The event path was observed on HMD Skyline. Other layouts and missing events remain unverified.

- The floating button appears in RedNote's rotated full-screen player with separate saved placement controls and a live Settings preview. When Share can be identified it captures the link without closing the player. Earlier tests saved two wide videos with audio. On RedNote 9.44.0 one player exposed only three indistinguishable buttons. The app left those buttons alone. The same video downloaded in portrait.
- In an enlarged photo opened from a post, the app can briefly show the underlying post, copy its link and reopen the photo. It recognizes an empty sticker layer. It waits only for an accessible control, without waiting for the title to return. A control covering the image blocks the action. Reopening is optional and requires the original detail to be safe to restore. The [HMD checks](docs/CR-014-PHONE.md#rednote-returns-and-limits) confirmed the right four-photo album. The first image sometimes returned to normal size.
- In the image-search full-screen viewer, the button uses View Notes to open the exact post, copy its public link, start the download and return to the viewer. A reachable single-photo result completed this path on the phone. An unavailable public post page can still prevent the download.
- The button uses separate video and photo placements and stays hidden on the Explore grid. In a post it looks for a uniquely identifiable Share or More action. A visible viewer without a stable media clue may support a live capture but cannot establish a verified position. If a dialog or another control covers the target, the app stops before activation.
- An anonymous mobile share page supplies the exact note ID, creator, publish time, title, caption, tags, and available video streams or ordered images. The resolver validates the note ID against a direct link and never imports RedNote's signed-in app session. Video streams are ranked by listed pixels and bitrate and must pass the shared muxed video and audio check.
- RedNote videos try the public original-upload asset first, without a post Referer, so platform branding and the account label are absent from the encoded picture when that asset is available. The downloader rejects known stamped `259` and `309` playback streams and uses only original assets or identified clean stream types. If RedNote exposes no accessible clean stream with both video and audio, the job fails visibly instead of saving a stamped video. This does not remove text that a creator put into the original upload.
- For albums, the resolver checks the public original-image CDN asset identified by each image's file ID along with the page's web renditions. It accepts bounded alphanumeric asset IDs and safe one-to-three-segment namespace paths supplied by the exact post, rejecting traversal, URL syntax, and other unsafe shapes. A new namespace within those bounds does not require an app update. New records retain valid per-photo file IDs so a retry rejects a changed photo at the same position. An item without a valid file ID and older records retain the index/type check. The transfer selects the largest actual decoded dimensions and rejects a photo below RedNote's listed dimensions.
- Original assets may be HEIC, JPEG, or PNG. The app preserves the format and embeds available source metadata. Phone tests saved ten full-size HEIC originals from one album and, after a failed-card retry, one HEIC plus six JPEG originals from another. A seven-photo `spectrum/` album saved five JPEG and two PNG originals at all seven listed dimensions. A separate image-search result saved a 947×768 PNG. A full-screen viewer retry restored a missing `note_pre_post_uhdr` original at 3024×4032, completing its two-photo album. Earlier phone tests saved two 4284×5712 HEIC originals and one 1080×1440 JPEG in a three-photo album. Two videos saved at 720×1214 and 720×1280 with H.264/AAC.
- RedNote capture and retries accept validated `xhslink.cn` and `xhslink.com` short share links because a canonical public permalink can redirect to an unavailable page. The same exact-host and post-path validation applies to capture, resolution, history identity, shared links, diagnostics, and retries. Lookalike hosts and unrelated paths are rejected. A fresh floating-button tap can replace an older failed record's link after the resolver confirms the same note ID and media type. The saved file metadata and Open in RedNote action still use the sanitized canonical permalink.
- When a tiled HEIC header gives several possible sizes, try a verified full-size file first. If none is confirmed, try the uncertain original before transferring known undersized previews. Check the final file against the listed size. The [phone test](docs/architecture.md#phone-newsfeed-verification--20-december-2026) saved four full photos with four complete transfers.
- The Downloads page links each job to its RedNote post and retains per-photo progress, thumbnails, dimensions, failures, and retry. Public availability and quality can differ by post. The listed source dimensions alone do not establish the upload's original dimensions.

## Facebook integration

- The built-in profile targets Facebook for Android (`com.facebook.katana`). The floating button and Android’s **Download with Media Downloader** share target use the same background queue and duplicate checks.
- Direct post, video, Reel, photo, album, Story, `fb.watch` and supported Facebook Share links are validated. The app resolves short links before writing metadata. Only the identifying parameters of a watch, photo or album URL survive. Personal referral and tracking fields are removed.
- The app requests public page data without the Facebook account. A retry can use a short-lived anonymous visitor session. Video options come from that item’s public page or embedded player. The app verifies the result and saves one MP4, combining compatible DASH tracks when needed. A video-only stream requires explicit evidence that the original is silent. If the source declares audio, missing audio fails verification.
- **Selection.** Align the arrow with the post you want. The app finds that post’s Share control once. If the selected post exposes a permalink, a conflicting copied media ID stops the request. When no independent ID is visible, the app relies on the selected row’s own menu. It does not return to the feed to identify the post a second time.
- **Player and controls.** The app checks that a general post link contains the kind of media shown in the viewer. A video with a separate comments panel, a Reel, an opened photo, the rotated player and the Story viewer have independent placements. The button avoids actions that publish or send. If Facebook rotates the Share sheet, the app waits for the named Copy link tile to settle. Facebook can return the same tabbed player in portrait.
- **Media listed in separate parts of a post.** The resolver can match full-size media to the photo or video IDs declared by the post, album or selected Story tab. A later declaration that the video is silent can make a video-only stream eligible. Unconfirmed streams cannot displace a playable option. The resolver ignores recommendations and unrelated tabs.
- **Reshared posts.** When Facebook explicitly links one original post, the resolver reads that post’s attachments and uses its album ID for any remaining photos. Saved files link back to the post you opened. When the preview and original post ID arrive separately, the app checks that both belong to the same post before fetching more photos. Conflicting IDs or an ambiguous order stop the download. On the HMD, retrying a real Facebook reshare saved six 2048 × 1152 photos from five previews. The decoded pixels of all six matched the source photos in order.
- **Photos and albums.** The resolver checks individual photo pages for larger versions. If Facebook exposes just the first part of a photo post, the app follows the post’s own set up to its declared count. Without a total it requires a confirmed end or a return to the first photo. It checks the parent, order and members before starting the transfer. Mixed albums preserve the order of photos and videos. A missing member, unrelated gallery, changed order or conflicting count stops automatic saving. The maximum is 100 items.
- **Standalone albums.** Facebook may send the album total and the photo grid separately. The app matches their album IDs and follows the selected album’s viewer from the last preview. It checks the previous photo at each step, rejects loops and keeps other galleries out of the result. Albums over 100 items stop before the app requests individual photos when the total is available.
- **Downloads.** Search by Facebook, post ID, account, filename or metadata. Open the cleaned source link in Facebook, open saved media, retry a failed job or restore missing files. Concurrent transfers, silent notifications, progress and file-aware duplicate checks use the shared download service.
- **Verified on the HMD Skyline.** The saved 1920 × 1080, 1080 × 1920 and 2560 × 1440 videos matched independent video and audio streams. Single photos and two-, three- and seven-photo posts matched their public source pixels in order. The seven-photo post exposed five in the feed. Retrying the same record recovered all seven at 1080 × 1350. In the 17 December checks, a 2000 × 1414 photo matched the original pixels, and all video and audio packets in a fresh 1080 × 1920 Reel matched the highest-resolution public player option.
- **Coverage and limits.** Android 10 and 15 tests used known files for mixed albums, silent video, single Story tabs, missing-file recovery, three concurrent requests, silent notifications and opening the selected download. For a public 24-photo album, the resolver selected the largest listed image for each photo from the recorded public pages. Android file tests used a controlled album. Image sizes and video quality depend on Facebook’s public responses. Facebook Lite and active live streams are outside this integration. See [verification details](docs/architecture.md#facebook-integration).

## Story downloads

- **TikTok Stories use one copied link per tap.** A short tap in TikTok's visible Story viewer opens its live Share control and copies one fresh link. It starts at most one background job with the Story flag for the exact post identified by that link. TikTok stays foreground. The app does not count progress bars, advance or reverse through tabs, or queue an account-wide batch. It does not compare a second link or reject a Story pager move while Copy link is opening. If playback moves during capture, the copied link may represent a different tab from the one visible at the initial button tap. The [phone checks](docs/CR-013-REPORT.md#physical-phone-and-live-media) cover this one-copy path. CR-008 is closed.
- The copied TikTok Story link resolves through the existing exact-post video or photo path. A successful video keeps its audio and uses a `StoryID` filename. A Story photo uses the largest verified accessible image rendition and a `StoryID` filename. Duplicate prevention, clean source metadata, progress notifications, and Retry remain in the normal download pipeline. Public media withheld for an exact Story still ends the request without substituting another post.
- **HMD Skyline check on 1 December 2026.** One tap on the first tab of a two-tab Story copied a fresh link for exact video post `7713987214362938646` and saved a 720×1280 HEVC/AAC MP4. A tap on the second tab copied a fresh link for exact photo post `7714026705970613526` and saved one 1080×1920 JPEG. A separate public Story lookup returned status 10204 and saved no substituted tab. Earlier account-wide tests are historical and recorded in `CHANGELOG.md`. That scan code has been removed.
- **Instagram Stories capture the current tab only.** One tap opens the selected tab’s Share control and copies one link. The app checks the account against the one visible at Share and queues the exact ID from the sanitized `/stories/<account>/<story-id>/` URL. It never opens Share a second time to check a later tab. A different account, a Reel URL or an invalid Story ID fails. The app does not step through other tabs or start an account-wide batch.
- The resolver looks for that exact Instagram Story ID in anonymously available Story data, compares photo renditions or video variants, and uses the usual save, metadata, progress, notification, and Downloads-page flows. Saved Story filenames use `StoryID` and the Downloads card identifies a Story. A missing current Share control, header, or matching link stops capture without using an earlier tab. If the UI exposes only the account, the copied link supplies the tab ID. A later tab from that same account cannot be distinguished by account name alone. Exact Story media access remains separately blocked.
- **Facebook Stories capture one tab.** The button can follow More options → Share this story → Copy link. It checks the Story position and rejects a post, multiple attachments or another tab in place of the requested Story. The HMD captured the current tab and closed the menus. Facebook required sign-in for the tested link, so the public request saved no file. Offline Android tests saved one photo or one video from a set of four tabs. Separate screen tests rejected a tab change and a link to a regular post. A live Story file remains unverified.
- Story availability is time limited and source controlled. On tested visible NASA and National Geographic Stories, Instagram's anonymous Story endpoint returned no media even though each Story was visible in the installed app. A later offline probe found public owner IDs but empty Story lists for five accounts. It did not confirm any active Story at that moment. These cases fail with an explicit source-response reason. This integration does not access Instagram's signed-in session or claim full-resolution support for Stories whose media is withheld from anonymous requests.
- **Instagram live file verification is [blocked](BLOCKED_ITEMS.md).** Exact photo and video links returned empty public media lists, so saved resolution and audio could not be checked. The app reports that result without substituting a feed item, Reel or another Story tab.
- **RedNote** has no separate built-in Story workflow. For an added app, choosing Story describes the screen. Saving still depends on the link or image the app actually supplies.

## YouTube integration

- The built-in YouTube profile uses the shared targeting and capture engine. The resolver accepts Shorts, short video links, watch links and single-post Community links. Short links and watch links for the same ID share duplicate checks. Case is significant.
- YouTube can show [photos and carousels in Shorts](https://support.google.com/youtube/blog/446107479/new-ways-to-connect-with-your-audience-using-image-posts?hl=en). The viewer accepts a video or a photo-post link. A channel’s selected Posts tab uses the Share control in the current row and requires a post link.
- Public playback data supplies the exact video ID, available video dimensions and audio tracks. The resolver selects the largest directly offered dimensions and prioritizes original audio. It combines compatible video and AAC tracks into one MP4 without resizing or transcoding, then checks the dimensions, duration and audio. VP9 in a WebM track is eligible at full resolution. At equal dimensions and frame rate, the existing MP4 source is preferred.
- When Android reads only the audio from a newly combined VP9 MP4, Media Downloader uses Media3 to verify the video keyframe, dimensions and timing before and after tagging. The audio must still pass the usual checks. On older Android devices, opening a saved VP9 or AV1 file may require a player that supports its codec and container.
- A public listing can advertise a stream that the server refuses to finish. For long or large tracks the app checks a final range first and tries a different format at the same resolution when available. A refusal, incompatible maximum resolution or missing audio is reported if no usable full-size choice remains.
- Image posts use only the selected post’s attachments. Each image is requested without a thumbnail crop or scaling, then decoded to establish the saved dimensions. Missing attachments and contradictory photo identities stop resolution. A matching cover as the only optional metadata image leaves the full attachment list intact.
- The app looks up public data without using the YouTube account. A [legacy HTTP photo-post link](https://support.google.com/youtube/thread/313256732/my-six-videos-has-been-deleted-by-my-mistake-please-available-my-videos-back?hl=en) is converted locally to its trusted HTTPS permalink. Only HTTPS is requested. Saved links omit referral data and temporary media addresses. Publication dates are included when an exact timestamp is available.
- In Downloads, pasting a single supported YouTube link searches by item ID. It strips the sharing parameters before showing the query. The same video can be found using its watch, Shorts or short link.
- On the HMD Skyline, one Short downloaded at 1080 × 1920, 60 fps with original stereo audio. A single photo and three albums saved 16 images in total, matching the source pixels up to 5568 × 3712. Retry and active and saved duplicate checks passed. For a zoomed image without a Share control, return to its post to download.
- Later anonymous video requests required viewer verification. One long 4K Short returned HTTP 403. The HMD processed and decoded controlled 4K AV1 and VP9 samples. A desktop test verified a live 4K transfer. The full-screen Shorts feed did not surface a photo post during testing. See [test results and limits](docs/architecture.md#youtube-shorts-and-image-posts).

## Kwai integration

**Draft · Work deferred.** The built-in profile remains in Settings → Applications. Automatic detection and the arrow are off by default. Saved enable or disable choices take precedence. The following describes the draft behavior.

- When a verified combined copy tile and an unambiguous Share via control are both available, prefer Android’s own Copy button. No recipient or external app is selected. Otherwise give the combined copy tile time to prepare a link, briefly check for a new clipboard value and restore focus between checks. Ordinary Copy buttons retain their fast path.

- The shared detector can find an icon-only Share layout by its exact Android resource ID, including `ll_share`. A changing count is allowed. A Like, comment, recipient action or conflicting label is rejected.
- For a Copy tile with a nested label, require a matching tile ID and its live caption. If the app never supplies a fresh link, leave the previous clipboard link unused. On timeout, close only the same separate dialog after rechecking its Copy control. The [HMD checks](docs/architecture.md#phone-newsfeed-verification--20-december-2026) confirmed the menu closed on the original video. Neither Home post supplied a fresh link.
- Match the exact video ID, preferring the unrounded text ID in the public player. Compare the largest listed renditions and check the saved resolution and audio.
- Save the clean video link and available creator, date and caption. Do not substitute another item from the same page.

## Likee integration

- Read the public mobile share page once and check its video ID against the canonical permalink. Use the creator fields for file details. Ignore the fields identifying the person who shared it.
- Save the largest offered public recording with audio. If the full link redirects to Likee’s home page, the app asks you to use **Share → Copy link** inside Likee. Keep the working short link for retries and the clean full permalink for file metadata. Sharing a fresh Likee short link for the same recorded video can replace an expired link on retry. The resolved video ID and media type are rechecked.

## Pinterest integration

- Expand Pin links through the Pinterest shortener and identify the exact Pin in its public data. A page may contain suggestions or link to a different repin. Those cannot replace the requested item.
- Check the selected Pin’s video details and individual content blocks before choosing an image. For repeated video URLs, keep the strongest available resolution and bitrate information across fragments. Save the largest offered MP4 with audio when present, or the original Pin image. A video cover cannot stand in for a missing video.

## Threads integration

- The normal downloader selects Android’s request settings for both the Threads post and its matching embed. When the first page contains the media, the app goes straight to the files. It keeps the selected connection and needs no account session.
- A 429 without a usable `Retry-After` ends the attempt immediately, skips browser recovery and starts a shared 30-second pause for Threads post requests while the app is running. A valid server delay takes precedence. Only a wait within the existing five-second budget can be handled automatically. **Retry** remains available. Other sources and transfers already in progress continue normally.

- On the scrolling Home feed, combine the matching header, media and action rows using their current positions. Recheck which post contains the arrow after a scroll. A neighboring post’s controls cannot establish the selected post’s identity.

- Match the Threads code and numeric ID in public post data. Use the selected post’s public embed if the data is absent and verify its permalink. Both threads.net and threads.com links are accepted.
- The normal downloader and browser recovery both choose the largest trusted photo when original dimensions are incomplete. A square thumbnail appearing first cannot exclude a larger portrait or landscape original. Respect declared dimensions and reject incomplete carousels.
- Save the full assets offered for that post, including mixed photo and video carousels in display order. Exclude avatars, reply parents, link cards and quoted posts. A private, text-only or unavailable post cannot produce a download.

## X integration

- On a timeline that exposes only a nested Share glyph, the app locates its clickable parent inside a marked post and checks that the post contains the arrow. The action moves with the feed.

- X and Twitter status links select the full post. A link to an individual numbered photo or video still selects the ordered set. A quoted post’s attachments never replace the selected post’s media.
- Choose the largest offered MP4 and original-size photos. X serves GIF animations as silent looping MP4 files. Keep that video without converting it, adding sound or saving its thumbnail. Loop playback depends on the player.
- The lookup uses the public embedded post. It needs no personal X account. Missing, private and restricted attachments fail without substituting other content.

## Douyin integration

- Handle short links, video links and photo notes. Match the exact content ID before reading playback and original-image records. Only the requested post supplies media.
- Check the public playback options for the listed video size and verify the saved dimensions and audio. For photo notes, keep the listed original photos in order and skip the generated slideshow recording.
- **Verification limit.** Public video saved at 1080 × 1920 on Android 10. Photo notes exposed their original image lists, but the image servers timed out. Controlled Android tests verified photo saving, quality checks, order and retry. Live photo delivery still needs confirmation.

## Weibo integration

- Treat desktop, mobile and compact Weibo status links as the same post. Resolve direct video links to their owning post using the public player.
- Read only the selected post’s ordered photo records and request the original image size. Exclude avatars, comments, recommended posts, previews and incomplete galleries.
- Match the video object, post and author in the player response. Prefer the highest listed public MP4 and check the downloaded tracks.

## Bluesky integration

- Accept post links with a handle or a stable account identifier. Resolve public handles and require the exact author and post key before downloading.
- Request the original file referenced by the post for videos and each attached image. Ignore quoted attachments and external preview images. Keep ordered image sets.
- Validate the original bytes against the post’s content identifier before adding the clean link and captions. A verified original with no audio track is valid. Video files with audio still undergo track checks.
- The resolver accepts the Bluesky-hosted storage paths it can validate. Independently hosted servers outside those paths are unsupported.

## Reddit integration

- To save a reply picture or GIF directly, open the comment’s **⋯** menu and tap the download arrow beside its heading. The arrow appears there only when Reddit identifies one original attachment in the selected comment. The app checks that same comment menu again on tap. It does not need to copy a short link, choose a share destination or open the parent post. A second tap checks for an existing download.
- If the opened GIF supplies only an external preview, the app directs you to the comment menu for the original animation. Text-only or ambiguous replies have no attachment button.

- For an animated reply, use that comment's **Share → Share via → Download with Media Downloader**. If the menu identifies one GIPHY attachment, the app requests its original animated GIF. It keeps the exact ID and animation. An external preview without the attachment ID cannot identify the original. A cancelled menu cannot donate its GIF to the next comment.

- Use **Share** on the comment itself and choose **Download with Media Downloader**. A public comment with a picture saves one full-resolution attachment. The app checks the post ID and comment ID together, including for nested replies and supported short-link redirects. The feed arrow still selects a post.
- With Accessibility active, the app can identify a picture in the selected comment's menu when Reddit exposes a single image ID in its “Comment by” summary. Choose **Share → Share via → Download with Media Downloader**. If the Android link preview is still loading, wait for the visible link in that same Share window. Only delivery of that exact Reddit short link lets the app request the selected original directly. The match works once and expires within a minute. A different link, a different window or an ambiguous picture cannot reuse it.
- If the menu gives no usable picture ID and Reddit blocks the short link, open the comment picture itself, show the toolbar and tap the floating arrow or share the opened picture. The app converts a sized Reddit preview to the original on `i.redd.it`. Both picture-only routes share the same duplicate check and save the verified original image link. Author and reply details can be absent.
- Prefer the comment's original image. A full-size display copy is eligible only when the original fails and the copy satisfies the listed size. Ignore inline thumbnails, avatars, other replies and the post's media. Missing, removed or ambiguous pictures and inaccessible comments never trigger a parent-post download.
- A full comment link has its own download identity. The filename includes the post and comment IDs. Downloads, retries and supported image metadata link to the clean comment permalink without tracking parameters.
- Accept Reddit post, gallery and short share links, direct `i.redd.it` originals and `v.redd.it` video links. Post and gallery aliases share a post identity. Direct media have a separate asset identity when the post is unknown.
- Require the selected Reddit post ID. Read gallery originals in the order declared by the post. Reject incomplete or mismatched galleries and external link previews. Preserve animated GIF frames. GIF files keep the source link in Downloads because the EXIF writer cannot edit GIFs.
- Read the video manifest, select the largest compatible listed picture and the highest bitrate audio from the same clip, then save one MP4. Preserve a source without sound when the manifest or explicit post information establishes that it is silent.
- In Home, use the current visible post. When Android exposes a footer without labels, check the post summary, footer shape, action bounds and ownership again before using it. A named action such as Comment cannot stand in for Share.
- On Home, scroll until the arrow is over the photo, video or carousel you want. A compact card needs one fully visible wide picture or carousel and its own verified Share action. The app skips overlapping candidates, compact text rows and clipped pictures.
- In the full-screen viewer, tap the media to reveal hidden controls. The arrow hides when a menu covers the controls and rechecks the active toolbar when it returns. Tapping on another slide of a saved album checks for the same download.
- **For an earlier failed download, tap the arrow again on the post.** A fresh tap can identify the post even when Reddit shares only a short link. Older failed entries and pasted short links may lack the on-screen details needed for this lookup.
- Media Downloader checks one public listing for the same community, complete title and supporting evidence. The viewer provides the creator. Home provides the post age and vote count. When votes have changed, a fully visible photo’s proportions can confirm the match. Identical titles in the listing are ambiguous. The app verifies the exact post ID, creator, time and media type on the linked post before downloading.
- Only Media Downloader fetches and saves the originals, using its configured connection. For a gallery, it uses the ordered slide identities to request original files even when Reddit lists just one preview size per slide. It rejects incomplete sets and images below the verified width. Reddit’s own Download command is never invoked.
- Older posts can be identified after they leave the community listing. A tap remembers public post IDs and dates from the listing it already read. The private app cache uses fingerprints for the community, title and creator. It keeps up to 192 entries per community across 32 communities, expires entries after 14 days without a sighting and can be cleared by Android. The 14 days refer to when the app saw a post, regardless of its publication date.
- On a listing miss the app can also use a completed download with matching community and post links, even after cache eviction. It checks the selected title, creator or age and current post details with Reddit before requesting media. Conflicting candidates cannot authorize a transfer. Normal duplicate and missing-file checks still apply. English Home labels support minutes, hours, days, weeks, months and years.
- The ordinary short-link lookup remains available if the app cannot identify a unique match. A post that has left the public listing before the app saw it can still fail when Reddit refuses the short link. In that case share a full `reddit.com/r/<community>/comments/<post-id>/` link or a direct original media link. The app keeps a verified community path without tracking parameters for retries and the clean post ID for matching and file metadata. No registration, third-party index, background feed scan or change to the connection is required.
- When the public listing is unavailable, the app can read the exact post on Reddit’s public page. The page reader is disabled for an app-configured proxy. A verification page or access restriction can still prevent the transfer. A direct original media link can still work.

## Snapchat Spotlight integration

- Accept public Spotlight links with or without the creator handle. Short shares must resolve to Spotlight. Exclude private Snaps, chat, lenses, Stories and profile links.
- Match the clip ID inside the public embedded player or page. Keep available creator, caption, publish time and thumbnail details. Ignore recommendations, unrelated videos and tracking parameters.
- Choose the largest compatible stream offered for that clip and check its actual dimensions and audio. A single public stream may be smaller than the creator’s upload. Preserve an explicitly silent original. Missing captions stay blank, including when the embedded player sends an internal placeholder.

## 9GAG integration

- On scrolling feeds the arrow checks the current post's action bar for Share, including controls missing from Android's text search. When a media viewer covers the feed, only the viewer's own actions are eligible. If the controls are hidden, tap the picture to show them.
- Use the floating button or send a public post link through Android Share. Keep the case-sensitive post ID and remove referral parameters from history and embedded links.
- Match the selected ID against the post and its own media. Prefer the largest compatible listed version. Preserve sound in MP4 files and allow genuine silent animations. Keep available creator, caption and date information.
- If the page requires browser verification, check the public file associated with that exact ID. A failed video request never counts as proof of a photo. When the page supplies no size information, the app can verify the downloaded dimensions but cannot establish the size of an unpublished original.

## Adding another source application

These steps describe **v2.3.0**. If you still use [v2.1.0](docs/releases/v2.1.0.md), choose a screen manually or import a [schema-1 profile](tests/fixtures/PrismGallery/meadow-v1.json) with at least one screen.

1. Open **Settings → Applications → Add application** and select an installed launcher app. This saves a **Minimal** profile using the app name and Android package. The app is also listed in Detection. Allow Accessibility and display over other apps if needed.
2. Tap **Open app**, open the intended photo, post, player or Story and press the arrow. On a feed, position it over the intended post. The downloader looks for a unique owner, verifies each sharing action and checks the link or image. A successful first test saves a real file to Downloads. Use a different item if the file is already saved or a transfer is in progress.
3. Open other screens as needed. A feed, a second feed, a viewer, a Story and a fullscreen player can learn separately. The downloader looks for controls during a request or an explicit test. It does not explore other tabs on its own. It stops when two posts or actions are equally plausible, a control is covered or an independent identity conflicts with the shared item. Only TikTok’s built-in Story workflow has the one-copy exception.
4. Reopen **Applications**, choose the app and select a screen to see the status and confirmed media kinds. On an added screen you can see whether it has a saved layout or locates the controls live. A proposed revision can await a test while the last working setup stays available.
5. Use **View checks** to locate an unfinished step. **Test download** rechecks a working screen with a new item. **Reset this screen** clears that screen’s calibration. Use the [repair options](#sharing-routes-and-repair) if the controls have changed.

An explicit test for an added screen lasts up to five minutes. **Later** keeps the draft and **Resume setup** returns to it. An ordinary tap can start discovery without a setup session.

### Sharing routes and repair

For an added app, choose **Set up another screen** to configure **Single item**, **Scrolling feed**, **Story** or **Full-screen player**. **Change sharing route → Find automatically** lets the app select a compatible sequence. You can also choose one of the seven explicit routes.

| Final action | Available routes |
| --- | --- |
| Copy link | Share → Copy link, More → Copy link, More → Share → Copy link, Share → Share via → Copy link |
| Android sharing | Share → Android sharing, Share → Share via → Android sharing, More → Share → Android sharing |

In the Android chooser the app looks for **Download with Media Downloader** by role, label and owner. If its tile appears late or moves before activation, it can check the same chooser again within the original deadline. It sends at most one click. A competing, obscured or uncertain destination needs manual selection. An explicit destination route never substitutes the system Copy tile.

- **Built-in source.** Choose **Repair a control → Share** or **Copy link**. This clears the selected control’s calibration and opens the source for a new test.
- **Added app.** Choose **Share**, **More**, **Copy link** or **Share via** under **Repair a control**. Open the app, show the requested button and tap the arrow once to identify it. Return to the item and tap the arrow again to test a real download.
- **View checks** separates **Confirmed** from **Still to verify**. It covers installation and access, screen recognition, the selected item, Share or More, menu, link or image, validation, the media resolver, extraction and a saved file. A successful menu check can survive a transfer problem.

| Screen status | What to do |
| --- | --- |
| Needs observation or Discovering | Show a single item with Share visible and tap the arrow. |
| Verification required | Use a fresh item on this device and let the file finish saving. An active or already saved copy cannot verify a new setup. |
| Partially supported | Check the verified media kinds or test the proposed revision. A photo alone does not establish album or video support. |
| Ready | This screen has verified file evidence on the current device and source version. Each tap still checks the live control. |
| Repair required | Expose the missing control, review the route or repair the affected step. |
| Media resolver required or Unsupported workflow | Check the provider, media kind and route. Adding a screen cannot supply a missing media extractor. |
| Temporarily unavailable or Disabled | Check installation, integration status, access, obstructions and the reported transfer problem. |

### Profiles, coverage and recovery

| Starting profile | What to supply | What happens next |
| --- | --- | --- |
| [Minimal](tests/fixtures/AutomaticProfiles/minimal.json) | App name and exact package ID. Zero screens are valid. | The app discovers compatible workflows as you use them. Learned screens keep the original profile type. |
| [Partial](tests/fixtures/AutomaticProfiles/partial.json) | App identity and optional screen or sharing hints. | The app checks supplied controls and fills missing steps. Explicitly excluded workflows stay excluded. |
| [Complete](tests/fixtures/AutomaticProfiles/complete.json) | A declared scope with ownership, media kinds, routes and semantic controls. | Every action is checked live. Moving controls and semantic labels without resource IDs are supported. The declared scope does not limit later discoveries. |

- **Import profile** accepts UTF-8 JSON up to 64 KiB. A profile for a missing package remains unavailable until the matching app is installed and enabled. Names alone cannot select an app. [Schema 2](docs/application-profile-v2.schema.json) supports up to 24 workflow IDs. Existing schema-1 profiles still load. See [migration and validation](docs/CR-014.md).
- **Export profile** works before any successful download. It includes portable definitions, even incomplete ones, and keeps credentials, raw links, clipboard data, device positions, job IDs, measurements and local verification off the exported file. A receiving phone tests its own controls and needs a fresh file to verify each capability.
- **Import update** stages changed workflows. Additive updates retain omitted information. An explicit replacement applies to the listed definitions. Deletion requires an explicit removal or the remove action. Invalid documents leave the current definition untouched. An unavailable media handler leaves verified sharing information available for another attempt.
- The app relearns a moved or replaced action with live evidence. Reusable positions require separate successful requests on distinct items, matching local conditions and a final live check. Post controls follow their current owner. Changing menu order cannot select a destination by its former position.
- If Share moves inside a menu, the app finds it each time the menu opens. When it returns as the main action in the same layout, an automatic repair can recover the previous targeting preference. The app verifies the new button and rebuilds its local calibration before using a shortcut.
- **Restore revision** lets you test a previous compatible version before returning to it. Two qualifying control failures can stage a trial of a compatible prior revision if no other edit is pending. Missing media, duplicate files and network failures do not trigger control rollback. A failed trial preserves the current working setup.
- **Disable integration** hides the arrow and retains the configuration. **Enable integration** restores it. **Remove integration** clears a custom setup and its calibration while preserving history and downloads. Built-in integrations can be disabled, tested, repaired or reset. Profile import, export and removal apply only to added apps.
- The app accepts a validated HTTPS post link for any installed resolver in the [source catalog](#media-downloader-feature-catalog), or a single readable Android image URI granted by its source. Copying a link does not prove the media is retrievable. **Media resolver required** means the installed app cannot extract that payload. A new service format or a nonstandard control may require new code.
- An added app can supply a single readable image through a fresh clipboard item containing a granted Android content URI. The provider must belong to that app. The downloader rechecks permission when opening the image, limits the read to 128 MiB and checks that the device can decode PNG, JPEG, WebP, HEIF or HEIC. The filename uses the package and a generated image ID, keeping the provider path private. Share the original image again if Android revokes the grant.
- Profiles describe controls and routes. They do not install executable code, add a new media service or grant account access. Downloads made through an added app still use the validated media provider or the local image grant.
- Android can switch the Accessibility service off after a deliberate force-stop. Enable it again if the button is missing. Files from an earlier package remain in Downloads. This package does not automatically import those history records.
- Discovery-only apps can be scanned for controls. They gain no download capability through a scan alone. The [automatic-profile report](docs/CR-014-REPORT.md) and [earlier compatibility report](docs/CR-013-REPORT.md) distinguish real services from test applications.

### Requirements for future built-in sources

- Recognize the foreground package and each supported view, including feeds, playlists, albums, Stories and rotated players where applicable. Associate every control with the current item. Obtain a fresh ID or link in the background and explain what the user can do if the item or action is unavailable.
- Validate and clean public links, support reopening the post and request public media without visitor cookies first. Isolated anonymous visitor cookies are reserved for supported retries. Never import a source app’s signed-in cookies or credentials for public media.
- Retain the account, profile ID, post ID, publication time, text, hashtags, thumbnail and source link when available. Missing optional metadata must not prevent a valid transfer. Rank playable streams with audio, including wide variants. For albums, enumerate all items in source order and select the best accessible rendition of each.
- Document supported views, control lookup, resolver, media and quality limits, and transfer recovery. Verify the saved item, including source identity, audio, resolution and album order where applicable. Available renditions depend on what the source exposes. No guaranteed original-upload resolution is implied.
