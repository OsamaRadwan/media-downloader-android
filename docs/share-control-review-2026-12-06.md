# Share-control review — 2026-12-06

Scope: floating-button Share selection and Detection settings for TikTok, Instagram, and RedNote. Preserve download history, appearance, placement, and network settings.

## Paths inspected

| Path | Current selection |
| --- | --- |
| TikTok portrait post and photo | `ShareControlDetector` with `TIKTOK_POST` |
| TikTok Story | Story-view ID check, then `ShareControlDetector` with `TIKTOK_STORY` |
| TikTok full-screen landscape | `player_view` check, then a computed screen tap |
| Instagram Reel | `ShareControlDetector` with `INSTAGRAM_REEL`, then legacy `findShare` |
| Instagram feed post | Legacy `findShare` and optional guarded scroll to its media group |
| Instagram Story | `ShareControlDetector` with `INSTAGRAM_STORY` and account header check |
| RedNote post | `ShareControlDetector` with `REDNOTE_POST`; accepts its labeled Share control or an observed clickable Share resource ID |
| RedNote full-screen video/photo | Player checks and source-specific share actions/taps |
| Copy link | `ShareControlDetector` with `COPY_LINK` across accessible windows |
| Settings recalibration | `GenericShareDetector` on each app's opening screen; a verified resource ID can now rank a matching live control after source-specific checks |

## Review findings before verification

1. TikTok's false “Open a post first” was introduced by the 24-level traversal cap in the new detector. The cap was raised to 48 in the previous fix, but the generic recalibration scanner still capped at 24. Both now use a shared iterative, visible-node traversal with a 2000-node bound and no fixed depth limit.
2. `ShareControlProfiles` contains only previously verified view IDs. Its hints must not be required for a fresh detection. Clearing it is safe; clearing all app data would erase unrelated settings and history.
3. Recalibration reports a candidate from an app's launch screen. It does not prove a post's Share action. A subsequently verified scan ID can assist the supported-source tap flow only when the live control also passes its source-specific checks.
4. Full-screen TikTok and RedNote contain fallback tap geometry or source-specific IDs. TikTok's current landscape player has no accessible Share node, so its current gesture fallback worked on this HMD but is not a cross-device Share-detection guarantee.
5. Instagram feed may show multiple post controls. The selected Share must belong to the media under the overlay, and an ambiguous match must fail instead of downloading a neighboring post.
6. RedNote's photo detail uses a clickable `moreOperateIV` control for Share, while its video detail exposes a labeled `navBarShareBtn`. The new semantic-only rule hid the button on photos. The rule now accepts either observed source control and still rejects an arbitrary unlabeled icon.
7. Instagram supplied an unrelated cover for one correctly downloaded Reel. The completed video's thumbnail now replaces a page cover with a frame from the verified stream.

## Verification matrix

| App/view | Fresh detection | Share and exact link | Download result | Notes |
| --- | --- | --- | --- | --- |
| TikTok portrait video | Passed | Fresh link from visible `meow_therapy01` post | Saved 720×1280 HEVC/AAC MP4; full FFmpeg decode | No learned hints |
| TikTok photo post | Passed | Fresh link for visible nine-photo `fanartposter12343` post | Existing nine-file album retained, no duplicate card or files | Public detail had no extra rendition scope |
| TikTok Story | Not sampled | Not sampled | Not sampled | Following tray showed Live accounts; no accessible Story was available in this check |
| TikTok full-screen landscape | Passed on HMD | Share sheet copied a fresh link, video stayed landscape | Already saved post, so no new transfer | Custom-drawn control requires geometry fallback on this device |
| Instagram feed post | Passed | NASA photo's own link copied; Share closed | Saved one 1439×1554 JPEG | Earlier feed video also copied its own link and stayed in feed |
| Instagram Reel | Passed | `apluxo_o` and `hereisdiving` Reels copied their own links; Share closed and each Reel stayed visible | Both saved 1080×1920 VP9/AAC MP4; first fully decoded and matched its on-screen frames | New `hereisdiving` card preview matches its saved pool video after thumbnail fix |
| Instagram Story | Passed capture | Visible `heykrls` Story link copied | Exact public Story media not available | Source limitation is already in `BLOCKED_ITEMS.md`; no substitute saved |
| RedNote video post | Passed | Fresh link from visible `番薯薯` video | Saved 2160×3840 HEVC/AAC MP4; full FFmpeg decode | No learned hints |
| RedNote photo post | Passed after fix | Fresh link from visible eight-photo `番薯薯` post | All eight saved at source-listed dimensions | Button was initially missing, then fixed and retested |
| RedNote full-screen photo | Passed | Fresh link copied from the opened first image; full-screen view remained visible | Existing eight-photo album was retained without a duplicate | Full-screen video was not sampled |

The final signed APK was installed, Detection data was reset a second time after the last code change, and one fresh Share tap was repeated in TikTok's photo view, Instagram's Reel view, and RedNote's full-screen photo view. Each produced a new clipboard link for the visible post without preexisting learned hints. Existing matching downloads were retained.

## Fresh scan after actionable-candidate filter

The settings scanner previously saved a semantic Share label even when neither it nor a nearby parent could be tapped. It now requires a visible clickable control in the same app and rejects full-screen clickable containers. The full host suite, signed build, and phone install passed. After resetting all Detection data, the unattended 13-app scan reported one candidate each on TikTok and Instagram opening screens, no accessible control on RedNote's opening screen, and an obscuring dialog in 9GAG and bilibili. Discovery-only Reddit and Threads each reported one candidate; the scan did not establish whether Reddit's candidate was its previously observed unlabeled post icon. X showed a stale/version-unavailable result after the scan. These are candidate results, not verified actions.

Fresh overlay taps then copied a link from TikTok's visible nine-photo post (`7712633256256048397`), Instagram's visible `hereisdiving` Reel, and RedNote's visible seven-photo post (`6afa76c900000000180398e7`). Instagram closed its Share sheet and retained the same Reel. RedNote saved all seven original-size JPEG/HEIC photos; the Downloads page showed 7 of 7 files on phone, 24.5 MB, with the correct first-photo thumbnail. TikTok and Instagram reused existing matching downloads. No learned hint was needed to find these post controls.

Update each row with observed results and exact blockers. Do not treat an app-launch screen scan as a successful download test.

## Action verification follow-up

The scanner now tests one candidate when its visible node or nearby parent is clickable. It reports verification only after the action reveals Copy link. The first Instagram phone run returned to Media Downloader before Android had dismissed the Share sheet; reopening Instagram showed the sheet still present. A bounded dismissal check fixed that race. On the final HMD build, a fresh all-app reset and scan confirmed actions on TikTok, Instagram, and one Reddit screen. Reopening Instagram and Reddit showed their previous content with no Share sheet. A normal Instagram Reel button tap then copied a fresh link, closed Share, and left the same Reel visible.

The final scan left RedNote's opening screen without a candidate, Threads with two unresolved candidates, and 9GAG/bilibili behind app dialogs. It did not inspect every post type, rotation, or future app version. A later change made verified scan IDs available as live ranking hints under source-specific checks; CR-008 remains pending for the unresolved cases.

## Verified scan hint in live download lookup

`ControlScanStore` supplies a verified resource ID only for a one-to-four-candidate result on the current device and source-app version. `ShareControlDetector` uses it only when no successful-capture ID exists; a matching ID cannot turn an unlabeled or misplaced control into a valid Share action. After an all-app Detection reset and scan on HMD Skyline, the live Instagram Reel and TikTok photo-post lookup logged `hint=scan` and copied fresh links. Resetting Instagram alone showed `Not scanned`; its next Reel tap logged `hint=none` and still copied a fresh link. A focused Instagram scan then restored `verified`. RedNote's photo-post tap logged `hint=none` and copied its link. Existing media was already present, so this test does not revalidate transfer quality. Host tests, signed build, and on-device install passed.

## Multiple-control scan

The scanner now retains each matching visible Share control's bounds during a scan and verifies up to four in sequence. After each sheet is dismissed, it confirms the active source package, common selector, candidate count, and every original bounds before proceeding. A clickable resource ID containing a precise copy-link action can confirm a share sheet whose label is only “Link”; the scanner never clicks Copy link or starts a download. A 13-app HMD scan verified two Threads feed Share controls, each on a different visible post; reopening Threads showed the same feed and no share sheet. This proves that one layout, not every Threads screen. Mismatched selectors or more than four visible candidates remain unverified.

## Post-return validation and fresh-state retest

The scanner could previously report `verified` as soon as Copy link disappeared after Back, even if Back left the original post. It now requires the same package, candidate count, selector, and bounds after dismissal; stale click actions are caught. The host suite, signed build, and HMD install passed. A reset from Detection settings cleared scan results and learned hints while preserving downloads. In the subsequent 13-app opening-screen scan, TikTok and Instagram were verified; RedNote reported no candidate; Reddit and Threads were discovered but unverified; 9GAG, bilibili, and X were obscured; Facebook, LinkedIn, NGL, Slowly, and Upscrolled had no candidate. These are screen-specific observations, not universal detection guarantees.

With hints still cleared, the floating button copied a fresh link from TikTok's visible nine-photo album, Instagram's `hereisdiving` Reel, and RedNote's visible `白皮辣妹阿土` photo post. Screenshots showed each remained on that post. Previously saved media was retained without a new transfer in this check. The exact media bytes and resolution were not revalidated in this retest.
