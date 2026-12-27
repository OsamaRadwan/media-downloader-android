# CR-014 · Automatic profile verification

16 December 2026 · Local development build

**Current build.** The [physical follow-up](CR-014-PHONE.md) covers the real TikTok, Instagram, Facebook and RedNote apps, the Android destination picker correction, the RedNote photo fix and the signed APK installed on the HMD. It records which checks used new files and which deliberately reused saved items.

**Original verification.** The common Share lookup recovered moved and replaced controls in all four built-in test apps and an unfamiliar gallery. The HMD and both emulators used the same signed APK. Across 671 controlled gallery presses, 639 distinct new files matched the intended images. The other 32 presses had an expected refusal, timeout or existing file. There were no wrong gallery submissions in this set.

The [16 functional cases](#acceptance-results) passed within the original test conditions. The 100 ms p95 target was missed in several [timing tests](#timing-and-resource-use), including rapid Android 15 presses and the Android 10 Facebook feed and system destination list. The [HMD measurements](CR-014-PHONE.md#receiver-correction-and-timing) include the remaining destination latency on the new APK. A second physical device was unavailable. See the [verification data and offline checkers](verification/cr-014/README.md).

[Feature and migration notes](CR-014.md) · [Schema](application-profile-v2.schema.json) · [Android procedures](../tests/android/README.md)

## Build under test

| Property | Value |
| --- | --- |
| Base commit | `73997ef296943c47a424b336cfc1e6ff7103b7c0` plus the local placement preview, Facebook development work and this change |
| Application | `com.codex.mediadownloader` · 2.3.0-dev (87) · min API 29 · target API 35 |
| Original input digest | `a49f64c7b67824840dc30bc8143589adf6d14e8db1196cd0fa1d526c88524c98` |
| Original APK SHA-256 for P01–P16 | `b1a313614fa243097f59637a1ae1de36f135b16484347898faae09aac1a5690b` |
| Follow-up input digest | `b84ed428cb16b4a2dbc6021414ed4324df7c0f9c918870df1f928acc75dbcf3e` |
| HMD follow-up APK SHA-256 before the setup redesign | `261d075c5d4f090f56e39dcdaef9e830f52e7e4442d89f5923e7e505dfe0f7fa` |
| Signer certificate SHA-256 | `1e08a903aef9c3a721510b64ec764d01d3d094eb954161b62544ea8f187b5953` |

The source digest is SHA-256 over 180 files in `src/`, `res/`, `AndroidManifest.xml` and `build.ps1`, sorted by relative POSIX path. Each entry contributes the UTF-8 path, a zero byte and its 32-byte SHA-256 digest. Documentation and test-driver edits do not affect that identity. The APK passes signature verification and 4-byte alignment. Its signing certificate and permissions match the pre-change development build.

## What counts as evidence

- **Host** runs pure Java tests through `test.ps1`. The JSON Schema checks the document shape. Java checks the relationships among roles, routes, owners, packages, revisions and declared scope. The deliberately incomplete Complete example passes shape validation and fails on the missing route control in the app.
- **Gallery** uses Android's normal application picker or document picker, the floating button, intake and Downloads on an unchanged signed installation. The test records the intended item before pressing Download. It checks the source's action log, the downloader's own provider reads, one accepted job, completed byte count and a previously absent file. The driver decodes each PNG and checks dimensions and two independent colors derived from the original item. It reads the saved files again at the end and checks their SHA-256 digests. A pre-existing file cannot pass this check.
- **Source windows** are offline test APKs that expose controls under built-in package IDs on a dedicated emulator. These tests can establish which item was selected and whether intake accepted a link. A link, an active job and an existing file each fall short of verifying a new online download.
- **Companion** is a separate test APK built with the same production Java sources and isolated test hooks. It exercises interrupted persistence and controlled media data without adding test interfaces to the downloader. A UI observer in the companion reads Settings and Android document controls. It supplies no source targeting coordinates or selectors.

## Registration and configuration on the unchanged APK

These 167 presses and 135 new files form the acceptance subset. The [timing and scale results](#timing-and-resource-use) include these and a further 504 distinct files. Job numbers are local to each installation.

| Run | Presses | New files | Job numbers | Bytes | Other outcomes |
| --- | ---: | ---: | ---: | ---: | ---: |
| `arden29` | 57 | 32 | 3214–3245 | 610,482 | 1 saved, 8 missing control, 1 resolver required, 6 media changed, 3 excluded, 4 ambiguous target, 1 timeout, 1 ambiguous payload |
| `replacements-e29` | 15 | 13 | 3201–3213 | 252,078 | 2 missing control |
| `axis29` | 5 | 5 | 3279–3283 | 96,726 | — |
| `scope-c29` | 10 | 10 | 3284–3293 | 182,895 | — |
| `device-f35` | 24 | 20 | 4544–4563 | 390,962 | 1 media changed, 1 ambiguous target, 2 missing control |
| `rtl-c29` | 9 | 9 | 3775–3783 | 181,021 | — |
| `nav-change-c29` | 9 | 9 | 3784–3792 | 173,907 | — |
| `rtl-gesture-c29` | 9 | 9 | 3793–3801 | 176,245 | — |
| `en-gesture-c29` | 9 | 9 | 3802–3810 | 181,145 | — |
| `en-c29` | 9 | 9 | 3811–3819 | 187,950 | — |
| `arden35` | 11 | 10 | 3012–3021 | 206,196 | 1 media changed |

### Android 10

The 720 × 1280 x86 emulator used 320 dpi, font scale 1.0, English (United States) and three-button navigation. Android reported the original install on 13 December 2026 at 22:06:23 and the last update on 16 December at 09:10:25. Each gallery run compared the complete package record before and after its presses. Times here and on the other devices use each device’s Android clock.

The paged Applications inventory before registering Arden showed the four offline source windows and only one earlier gallery (Birch Gallery). Arden had no overlay or downloads. The inventory before the Axis import contained those five entries and Arden. The test searched source, manifest, resources and every DEX for the new package names and found none.

- **First-use proof.** Arden Photos, `org.arden.photos`, SHA-256 `a9ac680d11cc46dfd48932aea10001ae365ad04f8eef187088f27a70c1381988`. A Minimal registration produced a zero-screen export and recovered after process death. The first item (31000), restart (31001), re-enable (31002), updated definition (31024) and tested restoration (31025) each used a different item. Repeating 31000 produced only the existing-file result. The deliberately inert Copy case (31052) timed out after 4,033 ms. The driver observed no incorrect accepted job.
- **Replaced ID and position.** Alder Stills, `org.alder.stills`, SHA-256 `deaf56e9b3e7d562ab9a6586c6025a8d6af446a588ee772b92c6d86d0ceb834c`. The initial ID and position were usable on 31102. Archive at those bounds got no click on 31103. Items 31104–31106 established a different parent, a changed ID and a moved button. After a downloader process restart, 31107 used one static probe, one inspected node and zero discovery walks. A second Archive substitution at that new location got no click on 31108. Items 31109–31110 put Share inside a menu and then restored its primary role after a process restart. The app checked each intermediate action live. Three more direct presses established evidence on the new revision. After another restart, 31114 used one validated probe and no Share discovery. The exported revision 5 retained the alternate ID. All 13 new PNGs still matched after removal.
- **Complete regression.** An earlier build (`1e24fdac`) erroneously split an existing viewer into two workflows when resource IDs became available. That build's proof was discarded. The original verified APK uses a structural path independent of optional IDs and retains compatibility with the earlier path. The full example on Acorn Canvas used 31300–31309. It retained `home`, `detail`, `stories` and only added `PLAYER`. The original dynamic methods, declared scope and media kinds survived. `home` and `detail` repaired to revision 4. `stories` stayed on 3. IDs disappearing again did not create new workflows.
- **Profile before installation.** Axis Frames, `org.axis.frames`, SHA-256 `53250915948214127349073d687a8aeacf3056cb9ed15260ac50d49de4585449`. Name and package alone produced an unavailable profile. It stayed unavailable after restart. Installing the correct package made it visible to Detection. Re-imported the empty Minimal export and an incomplete Partial with only two screens. The two sets of JSON documents each remained byte-identical on round trip before any transfer. The Partial stayed Partial and acquired four working routes. Removal kept the files.
- **Observer correction.** On a previous run the test driver scrolled past a row under the Applications header. The driver now checks consecutive overlapping portions of the list and confirms the full inventory before registration. This change affected the observer alone.

### Device-specific setup and transfer

The four stable Android 10 configurations used the same Axis integration and new items for every press. Each condition covered a single-item viewer, a scrolling two-item feed and reordered actions. US English used left-to-right layout. Arabic (Jordan) used right-to-left layout. Gesture and three-button navigation were each tested in both languages. All 36 files matched. The console showed the same Android install times in Arabic numerals. The checker normalizes only the digits of the two timestamps, leaving the original records intact.

The first change to gestures reported mode 2 before the usable area changed from 1184 × 720 to 1248 × 720. That run failed the stable-configuration assertion. It remains in the archive as `nav-change-c29`, with the before and after values. The nine images matched on a second read. The next nine distinct items form the stable Arabic gesture run. The tests also changed density to 280 dpi, font scale to 130%, the display size to 800 × 1400 and the orientation, and checked a display cutout and five split-screen placements. During an open menu a rotation prevented the stale action and a later press in portrait succeeded.

The Android 15 Google x86_64 emulator used 1080 × 2400, 420 dpi, gesture navigation, US English and font scale 1.0. The emulator raised the requested 2,048 MiB to 2,560 MiB at startup. Both emulator images ran read-only with two virtual CPUs, software graphics and no active network. Android 15 reported installation on 30 November at 07:33:21 and the update from version 1.80 on 16 December at 11:32:18. Its initial Applications inventory listed Facebook, Instagram, RED and TikTok. Arden was absent. The same signed downloader remained installed throughout.

- Android 10 exported Arden's learned Minimal document. Android 15 imported the identical SHA-256 `343e89603b3e45cc82fda69ff0f9eb42b5c5b294990c718483504773736114b1`. The destination showed **Verification required**, **Needs observation** and **Awaiting test**. An early assertion matched “ready” inside a help sentence. The corrected observer checks the status rows and rejects a ready heading. No source press had occurred when the test resumed.
- Items 35000 and 35001 used fresh dynamic Share lookups with zero position probes after restart. Item 35002 used one validated static probe. After another restart, 35003 reported `layout_changed`. The old assertion expected a static lookup. The app made zero probes on that incompatible layout, located the live action and saved the right file. The log does not distinguish which window field changed.
- The next distinct item, 35010, used the retained layout with one static probe, one inspected node and no discovery. The revised test requires this extra evidence when the first post-restart layout differs. A dynamic lookup alone cannot pass. The feed then used two live lookups on different positions and one anchored check (35004–35006). The Story and player also saved their images. A deliberately unrelated payload returned no job.
- The raw-log checker rejected ten altered cross-device records. These included a foreign probe on first use, omitted layout-change evidence, an incorrectly marked cache state and missing reuse. It also rejected eleven modified file records, nine changed Share observations, fourteen invalid owner-check records and five altered profile results. The test mutations were in-memory copies.

### Physical phone

The HMD Global Skyline ran Android 15 on arm64-v8a at 1080 × 2400, 400 dpi, font scale 1.0 and gesture navigation. Its in-place update retained the first installation time of 19 November 2026 at 00:50:01. The phone reported 16 December at 08:20:40 as the last update throughout the run. Amber Mosaic (`org.amber.mosaic`, SHA-256 `58727da459fda8276b827aa10ad7000ba837afd66af0f9f9455394fc48a10d7d`) had a package name absent from the source and APK. The observer handled Settings and the app picker. Media Downloader located the source controls independently. The test never supplied a Share position or assigned a targeting method.

- Selecting Amber in the picker created a new Minimal profile. The unregistered app had no prior test files or overlay. Viewer items 33000–33002 used dynamic, dynamic and static Share. Feed items 33003–33005 used dynamic, dynamic and anchored Share with movement between the first two. Copy remained dynamic. Each positional lookup used a single probe and no discovery walk.
- The Arabic right-to-left Story (33006), full-screen player (33007) and ID-free viewer and feed (33008–33009) saved the intended images. Four individual screen definitions appeared in Settings. A wrong link (33010) stopped after Copy. A competing owner (33011) and a replaced control (33012) received no action.
- Changing the ID, position and parent caused a fallback on 33013. The replacement reached static reuse on 33016 with one live probe and no Share discovery. An Archive control at that new location caused a safe stop on 33017.
- Two changed menus at 33018–33019 dispatched More → Share → Copy and Share → Via → Copy. Each step used a dynamic check. Direct Share required new evidence on 33020–33022. Item 33023 returned to one static check, with no Share discovery. Each of the 20 accepted requests mapped to one fresh job (4544–4563). The 390,962 saved bytes were verified on the phone.
- Disabling Amber hid its arrow. Re-enabling restored it. Removing the integration hid it again. The 20 images retained their dimensions, content and hashes. Searching Downloads for the test package showed 20 matching entries across two pages. The observer masks editable text, so the search check used the visible count and matching result instead. Search was cleared. Both temporary APKs were hash-checked and removed. The phone returned to Home with the accessibility service bound and no transfer in progress. The 20 small images and history remained, along with 45 earlier test images excluded from this proof.
- No second physical model was available. The physical proof used controlled content. Forced process termination and portable profile revalidation were reserved for the isolated emulators.

### Share replacement on all sources

The [focused driver](../tests/android/share_buttons.py) used offline APKs under the four built-in package names. It measured live targeting and checked the selection before submission. All 39 cases ran offline.

| Fixture | Successful intakes | Deliberate stops | Observed behavior |
| --- | ---: | ---: | --- |
| TikTok paged post | 14 | 5 | One shared ID for Like and Share. Replaced ID and moved position, then position alone. Both recoveries became eligible for static lookup after restart. The app rejected a named destination, publication action, duplicate control, bare count and conflicting role. |
| Facebook Reel | 6 | 0 | The replacement had a new ID and action wording. Live discovery recovered it and the first request after process restart used the new static selector. |
| RedNote video | 6 | 0 | The existing shortcut worked before replacement. Changed ID and wording triggered discovery. A process restart retained the new verified shortcut. |
| Instagram Reels | 6 | 0 | A new ID and a new position replaced Share. Save inherited the previous ID and position. Only the current Reel action was used, including the first press after process death. |
| Instagram Home | 1 | 1 | With two visible columns the changed post action opened and copied only the independently selected left item. A generic Share with the same replacement ID did nothing. |

Local Share time in ms includes validation. The values show median and nearest-rank p95 for each method. This small set exercises replacement scenarios. The independent 30-sample runs below measure sustained performance.

| Case group | Static | Dynamic | Safe stops |
| --- | ---: | ---: | ---: |
| TikTok | 21.4 / 28.1 (6) | 20.1 / 27.4 (8) | 11.5 / 17.6 (5) |
| Facebook, RedNote and Instagram Home | 27.9 / 42.0 (6) | 31.6 / 46.9 (7) | 9.2 / 9.2 (1) |
| Instagram Reels | 11.1 / 15.7 (2) | 7.0 / 20.9 (4) | — |

All 39 focused Share attempts in the new run were below 100 ms. An ID can be shared by multiple controls. A position alone cannot identify Share. The live action and owner still have to agree. Apps can withhold these details and languages can change independently of the phone’s locale.

### Live-app follow-up

On an earlier build the HMD reproduced the TikTok problem in 45 ms with no action. TikTok 46.8.3 exposed a Share action with a spoken count and reused its ID for Like. The common role check rejected a valid label. On the first correction (`a66dcca7`), the same post needed one Share and one Copy. Job 4527 saved a 155,060-byte MP4, 360 × 480 for 10.1 seconds, with 303 AVC samples and 221 AAC samples. This confirms only the offered rendition on that build.

On 16 December the original APK produced 18 fresh files from the four real applications on the HMD. The current build recognized previously saved items on all four applications, saved three independent new gallery PNGs and passed 105 emulator cases. The current build also rejected 121 intentionally wrong items without a new job. The [phone record](CR-014-PHONE.md) separates these cohorts, latency misses and the RedNote layout limits. See the [remaining physical checks](../DEVELOPMENT_GOAL.md#physical-verification-status). The remaining tables in this report describe the original build unless identified otherwise.

### Interrupted run

Windows suspended the original read-only Android 10 emulator during timing tests. It had just completed ten verified cold starts. It closed before the next press. Its earlier same-APK session used the 07:15:37 update time, 2,048 MiB of guest RAM (1,536 MiB requested) and its own local calibration. That session included one 103.083 ms TikTok shortcut check during concurrent phone verification. The interrupted results are retained separately in the local test folder. None of those samples contributes to the tables or file totals here.

For the final proof I used a fresh read-only instance with 2,048 MiB of guest RAM (1,280 MiB requested) and the identical signed artifact. All four source fixtures, profile registrations, negative cases and timings were started again on that installation. The HMD data is from the physical run. Android installation times come from the devices' own clocks.

## Acceptance results

Source names below refer to the [application code](../src/com/codex/mediadownloader) and the [host tests](../tests/com/codex/mediadownloader). Item numbers are independent gallery inputs. The [Android procedures](../tests/android/README.md) identify each fixture.

| ID | Result | Implementation | Evidence and limits |
| --- | --- | --- | --- |
| P01 · Minimal registration and restart | Implemented and verified | ApplicationProfile, ApplicationRegistry, ProfileStorage, ApplicationsActivity, SetupChecks | The Android 10 picker saved Arden with zero screens. After restart it showed Needs observation. Axis was imported before installation, reloaded unavailable and then listed in Detection after installation. |
| P02 · Minimal first use | Implemented and verified | RegisteredPost, WorkflowDiscovery, LiveControl, CaptureFlow, DownloadIntake | Item 31000 entered intake once and became job 3214. Repeating the saved item created no transfer. Items 31001–31003 exercised restart, disable and re-enable. Each registration selected its own controls. |
| P03 · Partial definitions | Implemented and verified | ProfileSchema, ApplicationProfile.Flow, ProfileHistory, ApplicationRegistry | The supplied Share resource on `library` survived item 31021. Its missing Copy control and route were filled. The test compared the feed, Story, viewer and excluded definitions across exports. Axis grew from two incomplete definitions to four usable screens. |
| P04 · Complete validation | Implemented and verified | ProfileSchema.validateScope, WorkflowDiscovery, RegisteredPost, LiveControl | Missing Copy in the declared scope caused a clear import error with revision 1 still active. The valid revision 30 stayed provisional on a replacement action (31023). Item 31024 used semantic controls only, moved Share and reordered Copy. Restoration required a new file (31025). Items 31300–31309 also exercised the three-screen Complete example, changed resource visibility in both directions and discovered a fourth screen. |
| P05 · Coverage and exclusions | Implemented and verified | ProfileHistory, WorkflowProgress, ApplicationProfile.Flow.permits | Three excluded feed presses produced no Share or job. Distinct feed and Story definitions coexisted. Only photo was verified by the PNG fixture. An isolated transfer probe on API 29 retained earlier photo evidence after a verified video with audio on the same workflow. It checked that album remained unverified. |
| P06 · Missing resolver | Implemented and verified | ApplicationRegistry.confirmedPayload, WorkflowProgress, SetupStatus, ProfileDocuments | Item 31015 retained the second Story route, including payload evidence and a missing-provider status after restart. A fresh wrong link stopped (31016). Only 31017 produced a file. No new online provider was added. |
| P07 · Ownership and ambiguity | Implemented and verified | RegisteredPost, GenericControlResolver, ControlRequest, MediaLinks | The source selected A before Copy returned B. The wrong grant, ID-only mismatch, conflicting IDs, nested action, competing owners, rival Share, changed item after Copy and two recycled-item cases created zero jobs. Scrolled, shifted and reordered positive cases saved the intended image. The per-control tests also check that a rejected payload cannot promote a location. |
| P08 · Story, fullscreen and reveal | Implemented and verified | RegisteredNavigation, WorkflowDiscovery, SourceControlCatalog, CaptureFlow | Arden and Apricot separated viewer, feed, Story and player. Hidden controls required a verified reveal. Portrait, rotation, full-screen window changes and the current-tab exception were exercised in controlled windows. TikTok used a single current Story copy. Instagram retained its two-link confirmation before one intake. There was no traversal to another Story tab. |
| P09 · Menus and delayed events | Implemented and verified | ControlRoute, CaptureFlow, LiveControl, ShareReceiverActivity | Six ordered paths rejected wrong media and handled reordered actions. Each missing intermediate step stopped. Two 30-case receiver runs preserved exactly one dispatch per step. Two indistinguishable receivers stopped before choosing either. A stale payload timed out. Receiver latency exceeded the measurement target on Android 10. |
| P10 · Calibration | Implemented and verified | ControlTargeting, ControlCalibration, LiveControl | Independent requests and distinct items are required. Moving rows additionally need an observed anchor change. Host tests cover replay, device scope, anchor loss and geometry. Android 10 used static Share for item 31003 and anchored Share for item 31012. Copy stayed dynamic. Both returned their own items. |
| P11 · Same-version change | Implemented and verified | ShareButton, GenericSharePolicy, LiveControl, ProfileHistory.Slot.repair, ControlTargeting | Item 31004 substituted a different action at identical bounds. It received no tap. Items 31005–31008 verified revision 2 and progressed to static reuse. Item 31009 restored revision 1. A second Minimal profile learned a changed ID and position, reused them after process termination (31107) and rejected a replacement Archive action (31108). After a menu detour and two more restarts, the toolbar regained static eligibility on new evidence (31109–31114). The four source fixtures are described above. |
| P12 · Incomplete export/import | Implemented and verified | ProfileDocuments, ProfileSchema, ProfileHistory.portable | Axis's unavailable, exported and re-imported Minimal documents were byte-identical. Its two-screen Partial export also survived removal, re-import and restart before any file existed. Tests reject or filter private and device-only data. Files remained after removing the integration. |
| P13 · Migration and interruption | Implemented and verified | LegacyProfile, ProfileStorage, ProfileHistory, ProfileSchema | The Android 10 and 15 companions interrupted both migration writes on the same version and through a test upgrade. Each recovered the original record, active and previous definitions and staged candidate. The backup matched byte for byte. Invalid replacements left the working state intact. The production APK stayed unchanged. |
| P14 · Lifecycle and rollback | Implemented and verified | ProfileHistory.Slot, ApplicationRegistry, DownloadIntake, DownloadStore | Disable, re-enable, removal and rollback preserved saved files. Resetting one screen left another warm. Repair identified the action without tapping it. Four late deliveries could not change the new state. Interruptions on either side of acceptance retained one job. Redeliveries, a new active request and a saved-file match gave distinct outcomes. |
| P15 · Cross-device configuration | Implemented and verified | ProfileDocuments, ControlCalibration, ControlWindow, ControlTargeting | The same Arden document went from Android 10 to Android 15. Local calibration began anew after import and survived restart. Nine fresh items per Arabic and English navigation setting, plus display, rotation and split-screen checks, verified current bounds. The physical HMD had a separate test gallery. A second physical phone was unavailable. |
| P16 · Resources and regression | Implemented and verified | ApplicationRegistry, CaptureFlow, OverlayAccessibilityService, DownloadService, DownloadRetry | Both emulator registries avoided unrelated reads and idle targeting. The source and companion suites checked selection, duplicate handling, retry, metadata, audio and notification routing. Local timing misses are reported separately. Live checks and the subsequent APK are reported [separately](CR-014-PHONE.md). |

## Host and companion results

All 59 Java test invocations passed. Of these, 57 print a success line. `NetworkRouteTest` and `HttpDeadlineTest` return silently on success. The [version 2 schema](application-profile-v2.schema.json) accepted the 24 fixture and exported documents checked. It rejected 12 altered documents covering invalid or missing identity, type, version, scope, route, role and method fields, unsupported properties, private data and coordinates. The app also checks whether a Complete document can actually express its declared route.

On both emulators the [isolated companion](verification/cr-014/probes.json) passed nine window tests before its test upgrade and ten afterward. These included shared IDs, obstructed controls, two columns, a removed description, preview restrictions and invalidating an old scan. The tests interrupted writes at six points on the same version and repeated all six across the upgrade.

- **Migration and profile recovery.** The original backup remained byte-identical. The active definition, staged replacement, rollback and removal survived the interruptions. Four delayed results could not revive obsolete state.
- **Intake.** Stopping before the commit left the request retryable. Stopping after the commit but before acknowledgment preserved the job. Three replays recovered job 6700 with zero extra transfers. A new request for the same media still used the active-job and saved-file checks.
- **Transfers.** The offline provider changed its fields for video and photo. Single Stories, albums, three concurrent requests, metadata, silent notifications, a notification tap into Downloads, duplicate protection and restoring a missing album member passed. The media probe checked PNG, a 128 × 96 AVC video with AAC, a 192 × 144 source-silent AVC video, retry and rejection of a changed album member. These small controlled samples do not establish the highest available resolution on a live platform.

Android 15 initially reported `Missing notification 3000`. The test companion lacked the Android 13+ notification declaration. The rerun used a corrected test manifest and a grant to the companion on the isolated emulator. The two versions used on Android 10 and the corrected pair used on Android 15 all contained identical DEX bytes. The signed downloader already declared this permission and remained unchanged.

The [offline checker](../tests/android/verify_automatic.py) verified the APK hash against the six archived summaries. Twelve in-memory changes to installation, transfer, dispatch, registry or probe records were rejected. A targeted scan of 8,858 diagnostic lines across 1,121 test log files found no raw links, private file paths or sensitive field names from the scan list. This covers the selected events in these tests only. The archive excludes raw payloads, screenshots and log files.

## Timing and resource use

The [acceptance](verification/cr-014/acceptance.json), [timing](verification/cr-014/timing.json) and [scale](verification/cr-014/scale.json) records cover **671 presses, 639 distinct saved PNGs and 12,597,482 bytes** on three installations. Of the 32 presses without a new job, 12 lacked a control, eight changed media, five had ambiguous targets, three were excluded, one file already existed, one needed a resolver, one timed out and one had an ambiguous payload. The one timeout was the deliberately inert Copy control on Android 10. Source-window intakes, companion files, layout regressions and earlier builds are separate. The tally counts each item and file digest once.

The app timestamps its first feedback frame and each local control search, including validation. The targets are p95 within 100 ms for feedback and within 100 ms for an individual local lookup after the screen is ready. Capture elapsed time includes the wait for the source and other steps. File transfer has its own timer. Values are **median / nearest-rank p95 in ms** unless marked otherwise. D / S / A counts the dispatched Share methods, dynamic selector, validated static position and position relative to a current anchor. A press can stop before Share.

### Cold processes, warm viewers and scrolling feeds

| Group | Presses | D / S / A | Feedback | Share or More | Copy | Validation | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 · fresh · cold | 30 | 0 / 30 / 0 | 10.9 / 20.5 | 22.8 / 41.4 | 25.0 / 36.5 | 17.6 / 32.0 | 744.0 / 918.0 |
| API 29 · fresh · warm viewer | 30 | 0 / 30 / 0 | 13.5 / 20.2 | 10.2 / 24.7 | 18.5 / 28.6 | 11.4 / 24.2 | 749.0 / 864.0 |
| API 29 · fresh · warm feed | 30 | 0 / 0 / 30 | 13.2 / 19.2 | 10.1 / 29.5 | 18.1 / 27.5 | 12.5 / 24.4 | 744.5 / 847.0 |
| API 29 · adapted · cold | 30 | 30 / 0 / 0 | 14.8 / 24.1 | 26.9 / 55.2 | 22.2 / 32.7 | 17.6 / 31.9 | 748.0 / 895.0 |
| API 29 · adapted · warm viewer | 30 | 1 / 29 / 0 | 9.4 / 18.5 | 12.2 / 35.4 | 18.7 / 27.6 | 13.3 / 23.1 | 773.5 / 900.0 |
| API 29 · adapted · warm feed | 30 | 30 / 0 / 0 | 10.5 / 16.2 | 14.2 / 30.1 | 18.9 / 28.1 | 14.3 / 22.1 | 722.0 / 840.0 |
| API 35 · imported · cold | 30 | 12 / 18 / 0 | 19.1 / 34.7 | 41.0 / 78.4 | 39.3 / 117.4 | 19.2 / 48.0 | 1039.5 / 1354.0 |
| API 35 · imported · warm viewer | 30 | 0 / 30 / 0 | 15.0 / 29.7 | 34.8 / 54.0 | 22.6 / 35.8 | 18.0 / 29.2 | 1001.5 / 1094.0 |
| API 35 · imported · warm feed | 30 | 29 / 0 / 1 | 17.7 / 23.7 | 34.6 / 53.9 | 22.6 / 59.5 | 10.8 / 28.7 | 1027.0 / 1231.0 |

Each cold row used 30 distinct downloader processes. The same final process then handled 30 viewer items followed by 30 feed items with alternating positions. Each item was new. The observers delayed reading the log until 2.5 seconds after pressing to minimize contention. All 270 cases saved and rechecked their files. The highest cumulative phase p95 was 117.413 ms. Some requests needed multiple checks of a changing control. See the per-attempt results below. The other rows below include intentionally incomplete, small and failing cases. A passing series cannot establish a maximum time for a real social application.

Axis already had confirmed calibration at the first restart. Arden had just returned from a changing menu. Revision 33 needed fresh evidence. Thirty isolated starts could never combine two unconfirmed observations, because the request and item tokens stay in memory. The first warm press completed the pair with the last cold press. The next 29 viewer presses reused the verified position. Arden used current selectors throughout its feed sample.

The [cost replay](../tests/android/profile_evidence.py) used a separate six-press primer and the next 90 Axis requests. It matched every decision using only the preceding observations and their recorded local costs. The first two distinct live successes are required. Feed confirmation also needs a moved anchor. Subsequent comparisons include local validation and allow switching to a cheaper live selector.

| Screen | First case after change | Selected | Previous dynamic | Previous static | Previous anchored |
| --- | ---: | ---: | ---: | ---: | ---: |
| VIEWER | `item-33900-normal` | DYNAMIC | — | — | — |
| VIEWER | `item-33902-normal` | STATIC | 37.437 | — | — |
| FEED | `item-33903-feed` | DYNAMIC | — | — | — |
| FEED | `item-33905-feed` | ANCHORED | 24.169 | — | — |

The Android 15 feed offered a separate check of the cost rule. Two live selections took 29.360 and 42.150 ms. After the anchor moved, the first two anchored checks took 53.397 and 40.529 ms. At that point the weighted history was 32.557 ms for dynamic versus 50.180 ms for anchored. The dynamic lookup took over 10% less time. The next 29 items accordingly used the live selector. The [archive verifier](../tests/android/verify_automatic.py) matched all 33 decisions across registration and timing without supplying a preferred method to the downloader. Four modified records failed the check.

### Time per attempt

The table above adds the work of all attempts within each request phase. This table uses every individual lookup, including failed checks before a click. It counts only actual dispatches as sent. A menu that changed just before a click could require another lookup of the same action without sending two clicks.

| Group | Share attempts | Local Share | Over 100 ms | Copy attempts | Local Copy | Over 100 ms | No dispatch |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 · fresh · restart | 30 | 22.8 / 41.4 | 0 | 30 | 25.0 / 36.5 | 0 | — |
| API 29 · fresh · viewer | 30 | 10.2 / 24.7 | 0 | 30 | 18.5 / 28.6 | 0 | — |
| API 29 · fresh · feed | 30 | 10.1 / 29.5 | 0 | 30 | 18.1 / 27.5 | 0 | — |
| API 29 · adapted · restart | 30 | 26.9 / 55.2 | 0 | 30 | 22.2 / 32.7 | 0 | — |
| API 29 · adapted · viewer | 30 | 12.2 / 35.4 | 0 | 30 | 18.7 / 27.6 | 0 | — |
| API 29 · adapted · feed | 30 | 14.2 / 30.1 | 0 | 30 | 18.9 / 28.1 | 0 | — |
| API 35 · imported · restart | 30 | 41.0 / 78.4 | 0 | 35 | 35.0 / 89.5 | 1 | 5 changed before action |
| API 35 · imported · viewer | 30 | 34.8 / 54.0 | 0 | 31 | 22.6 / 35.7 | 0 | 1 changed before action |
| API 35 · imported · feed | 30 | 34.6 / 53.9 | 0 | 31 | 21.8 / 59.5 | 0 | 1 ambiguous target |

On Android 15 the 30 cold requests made 35 Copy attempts. Five checks returned `changed_before_action` and did not click. Local Copy p95 was 89.514 ms per attempt, 74.659 ms for the 30 dispatched Copy actions, and 117.413 ms per request including the additional work. The difference matters when comparing request time with control lookup time.

### Profile and configuration cases

| Group | Presses | D / S / A | Feedback | Share or More | Copy | Validation | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 · Arden | 57 | 37 / 3 / 2 | 13.4 / 24.7 | 17.7 / 57.9 | 26.1 / 80.8 | 12.0 / 34.8 | 734.0 / 1441.0 |
| API 29 · Alder | 15 | 10 / 3 / 0 | 14.5 / 22.5 | 24.0 / 69.3 | 16.3 / 33.3 | 14.1 / 24.3 | 757.0 / 1231.0 |
| API 29 · Axis | 5 | 5 / 0 / 0 | 12.2 / 15.8 | 19.7 / 27.9 | 34.9 / 41.1 | 17.3 / 18.6 | 732.0 / 802.0 |
| API 29 · Acorn | 10 | 10 / 0 / 0 | 11.3 / 21.1 | 19.1 / 29.2 | 28.9 / 160.9 | 14.3 / 85.3 | 794.0 / 993.0 |
| HMD · Amber | 24 | 16 / 4 / 1 | 16.3 / 30.2 | 27.7 / 38.2 | 34.5 / 44.7 | 19.7 / 25.4 | 938.0 / 1331.0 |
| API 29 · Arabic buttons | 9 | 4 / 3 / 2 | 15.0 / 24.5 | 11.9 / 35.4 | 20.4 / 39.7 | 13.2 / 24.6 | 821.0 / 901.0 |
| API 29 · navigation changed | 9 | 4 / 3 / 2 | 14.1 / 17.8 | 16.1 / 26.7 | 22.1 / 30.1 | 17.5 / 24.9 | 885.0 / 995.0 |
| API 29 · Arabic gestures | 9 | 2 / 5 / 2 | 13.9 / 22.3 | 11.8 / 26.6 | 18.0 / 33.9 | 14.1 / 28.5 | 748.0 / 1000.0 |
| API 29 · English gestures | 9 | 4 / 3 / 2 | 13.9 / 18.5 | 14.7 / 27.8 | 19.0 / 32.3 | 14.8 / 22.4 | 732.0 / 912.0 |
| API 29 · English buttons | 9 | 4 / 3 / 2 | 8.4 / 15.0 | 17.1 / 20.8 | 26.2 / 38.3 | 17.0 / 20.8 | 810.0 / 934.0 |
| API 35 · Arden | 11 | 8 / 2 / 1 | 14.3 / 20.8 | 38.8 / 69.8 | 21.0 / 68.4 | 10.5 / 37.7 | 1017.0 / 1114.0 |

Acorn's first semantic Copy (31300) took 160.862 ms. With only ten items that single slow check is also the group's nearest-rank p95.

### Work per control

| Step and method | Attempts | Sent | Discovery | Walks | Nodes | Controls | Lookup | Validate | Local | Over 100 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Copy · dynamic | 679 | 648 | 679 | 0 | 0.0 / 0.0 | 3.0 / 3.0 | 0.1 / 0.9 | 9.0 / 19.1 | 22.7 / 74.2 | 11 |
| Copy · none | 6 | 0 | 6 | 0 | 0.0 / 0.0 | 2.0 / 2.0 | 0.1 / 0.1 | 0.0 / 0.0 | 68.4 / 156.1 | 1 |
| More · dynamic | 3 | 3 | 3 | 3 | 11.0 / 11.0 | 21.0 / 21.0 | 0.2 / 0.3 | 6.0 / 8.3 | 24.0 / 34.5 | 0 |
| More · none | 3 | 0 | 3 | 3 | 11.0 / 11.0 | 9.0 / 9.0 | 1.6 / 2.5 | 0.0 / 0.0 | 12.9 / 19.8 | 0 |
| Reveal · dynamic | 3 | 3 | 3 | 12 | 44.0 / 44.0 | 19.0 / 19.0 | 0.2 / 0.2 | 2.9 / 4.3 | 3.6 / 5.2 | 0 |
| Reveal · none | 9 | 0 | 9 | 9 | 11.0 / 11.0 | 0.0 / 0.0 | 0.1 / 0.8 | 0.0 / 0.0 | 0.5 / 2.0 | 0 |
| Share · anchored | 46 | 46 | 0 | 16 | 0.0 / 15.0 | 9.0 / 9.0 | 0.7 / 2.3 | 3.0 / 10.9 | 13.4 / 31.3 | 0 |
| Share · dynamic | 213 | 213 | 213 | 96 | 0.0 / 22.0 | 21.0 / 23.0 | 1.1 / 8.6 | 4.6 / 17.5 | 23.5 / 57.1 | 2 |
| Share · none | 20 | 0 | 20 | 20 | 11.0 / 13.0 | 9.5 / 13.0 | 1.3 / 12.5 | 0.0 / 0.0 | 13.9 / 30.5 | 0 |
| Share · static | 392 | 392 | 0 | 0 | 0.0 / 0.0 | 13.0 / 13.0 | 1.3 / 18.5 | 6.2 / 39.1 | 23.3 / 105.1 | 24 |
| Via · dynamic | 3 | 3 | 3 | 3 | 12.0 / 12.0 | 14.0 / 14.0 | 0.4 / 1.1 | 4.7 / 5.7 | 15.5 / 27.4 | 0 |

The table includes failed lookups, so the number of attempts can exceed the number of dispatches. Each lookup and its validation are components of local time. The nodes and controls columns give median / p95 counts. Walks count traversals over the whole set for that method. 438 successful static or anchored Share lookups avoided full control discovery. 16 compact feed lookups still checked whether another media owner was present. This bounded check remains part of local time. The app reported 157 fallbacks after layout changes.

### Request intervals

| Interval | All | Cold control cache | Warm control cache | Without a new job |
| --- | ---: | ---: | ---: | ---: |
| Feedback | 671 · 13.75 / 24.07 | 150 · 14.46 / 27.53 | 515 · 13.66 / 23.25 | 32 · 13.26 / 23.79 |
| Identify profile | 671 · 0.24 / 1.57 | 150 · 0.35 / 1.47 | 515 · 0.20 / 1.63 | 32 · 0.27 / 2.92 |
| Select media | 671 · 2.90 / 28.49 | 150 · 3.82 / 22.19 | 515 · 2.59 / 32.31 | 32 · 2.76 / 9.06 |
| Share or More | 665 · 22.53 / 92.82 | 150 · 26.67 / 57.10 | 515 · 20.75 / 101.90 | 26 · 16.81 / 57.95 |
| Copy | 648 · 22.68 / 86.92 | 148 · 27.94 / 74.81 | 500 · 21.60 / 88.87 | 9 · 27.12 / 80.81 |
| Validation across steps | 665 · 15.97 / 48.02 | 150 · 16.77 / 38.45 | 515 · 15.73 / 49.92 | 26 · 0.46 / 34.77 |
| All local work | 665 · 46.53 / 162.26 | 150 · 55.08 / 131.74 | 515 · 42.79 / 177.56 | 26 · 21.18 / 72.42 |
| Menu detection | 665 · 8.43 / 39.65 | 150 · 8.53 / 37.05 | 515 · 8.42 / 40.78 | 26 · 0.00 / 31.13 |
| Dispatch | 665 · 36.29 / 80.30 | 150 · 31.20 / 72.24 | 515 · 38.47 / 83.30 | 26 · 1.71 / 86.90 |
| Transition waits | 648 · 503.00 / 941.00 | 148 · 497.00 / 750.00 | 500 · 504.00 / 1151.00 | 9 · 417.00 / 556.00 |
| Payload acquired | 640 · 763.00 / 1196.00 | 146 · 765.50 / 1108.00 | 494 · 759.50 / 1210.00 | 1 · 954.00 / 954.00 |
| Queue acceptance | 639 · 87.00 / 181.00 | 146 · 89.00 / 159.00 | 493 · 87.00 / 183.00 | — |
| Capture result | 671 · 851.00 / 1316.00 | 150 · 846.50 / 1231.00 | 515 · 855.00 / 1331.00 | 32 · 58.50 / 1136.00 |
| File transfer | 639 · 156.00 / 354.00 | 146 · 149.00 / 354.00 | 493 · 157.00 / 354.00 | — |

Each cell gives the measured sample count followed by median / p95. The cache columns use the first source control's in-memory policy state. 6 requests ended before that control was measured. A cold cache can load confirmed geometry. The final column includes all outcomes without a new job, including a saved-file duplicate. The app can look up Share and More from a common starting timestamp. Total local work counts that interval only once. Some intervals overlap.

### Registry growth

The isolated registry bench adds 0, 10 or 100 synthetic registrations to the installed profiles. Each row uses 31 iterations after warmup. Startup constructs a new registry, cold recognizes the active package, lookup loads its workflows and warm measures each of 100 repeat recognitions. The first table uses milliseconds, including warm times converted from nanoseconds. The second records Android launch time, idle and batch wall seconds, process CPU milliseconds and proportional memory before and after the batch. Each batch includes 33 actual saves. System activity and unrelated work in the same process can affect these numbers.

| Extra registrations | In index | Runs | Startup | Cold | Lookup | Warm | Unrelated reads |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 + 0 | 3 | 31 | 0.111 / 0.208 | 1.284 / 2.269 | 0.072 / 0.182 | 0.0277 / 0.0635 | 0 |
| API 29 + 10 | 13 | 31 | 0.156 / 0.256 | 1.405 / 2.536 | 0.242 / 0.691 | 0.1326 / 0.1512 | 0 |
| API 29 + 100 | 103 | 31 | 0.551 / 0.914 | 0.968 / 1.499 | 0.239 / 0.436 | 0.1281 / 0.1473 | 0 |
| API 35 + 0 | 1 | 31 | 0.101 / 0.874 | 1.151 / 2.216 | 0.016 / 0.038 | 0.0007 / 0.0022 | 0 |
| API 35 + 10 | 11 | 31 | 0.111 / 0.533 | 0.983 / 3.054 | 0.014 / 0.026 | 0.0007 / 0.0030 | 0 |
| API 35 + 100 | 101 | 31 | 0.286 / 0.882 | 0.817 / 2.724 | 0.015 / 0.035 | 0.0007 / 0.0017 | 0 |

| Extra registrations | Launch ms | Idle s | Idle CPU ms | Idle targets | Batch s | Batch CPU ms | PSS MiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 + 0 | 653 | 8.12 | 0 | 0 | 77.66 | 8710 | 23.6 → 36.5 |
| API 29 + 10 | 626 | 8.14 | 10 | 0 | 84.52 | 10170 | 28.5 → 39.9 |
| API 29 + 100 | 616 | 8.14 | 10 | 0 | 79.0 | 9370 | 31.5 → 46.5 |
| API 35 + 0 | 821 | 8.14 | 0 | 0 | 96.2 | 6170 | 36.7 → 42.3 |
| API 35 + 10 | 960 | 8.12 | 0 | 0 | 91.62 | 6080 | 40.1 → 43.5 |
| API 35 + 100 | 1185 | 8.19 | 0 | 0 | 96.06 | 7310 | 41.7 → 40.9 |

| Group | Presses | D / S / A | Feedback | Share or More | Copy | Validation | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| API 29 + 0 | 33 | 0 / 33 / 0 | 11.0 / 19.5 | 10.9 / 27.8 | 18.1 / 25.4 | 12.0 / 26.1 | 773.0 / 898.0 |
| API 29 + 10 | 33 | 0 / 33 / 0 | 12.7 / 22.0 | 17.8 / 44.9 | 18.5 / 30.4 | 17.0 / 28.8 | 834.0 / 1025.0 |
| API 29 + 100 | 33 | 0 / 33 / 0 | 10.9 / 20.3 | 15.1 / 35.8 | 18.2 / 30.3 | 15.6 / 26.6 | 798.0 / 906.0 |
| API 35 + 0 | 33 | 2 / 31 / 0 | 15.3 / 52.6 | 69.6 / 134.3 | 61.4 / 130.9 | 28.7 / 79.6 | 1176.0 / 1407.0 |
| API 35 + 10 | 33 | 1 / 32 / 0 | 14.1 / 35.2 | 79.1 / 137.0 | 36.6 / 127.1 | 30.6 / 71.2 | 1164.0 / 1468.0 |
| API 35 + 100 | 33 | 0 / 33 / 0 | 14.6 / 30.5 | 77.0 / 134.6 | 74.3 / 164.5 | 35.2 / 82.0 | 1282.0 / 1463.0 |

No unrelated profile files were read in the registry probe. All 198 transfers reported zero additional profile reads at press time after recognition. No idle target action appeared in any observed idle interval. These short emulator observations do not measure battery life. The bench restored zero synthetic registrations after each run.

#### Android 15 registry timing

The Android 15 batches missed the 100 ms Share p95 target at all three registry sizes. Copy exceeded 100 ms per attempt in the +10 and +100 groups. All three batches exceeded it when adding retries within a request. All three feedback p95s were below 100 ms. Slow Share lookups also occurred with zero extra registrations. These results cannot isolate a registry-size effect.

| Extra registrations | Presses | Share checks | Local Share | Over 100 ms | Copy checks | Local Copy | Over 100 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| +0 | 33 | 33 | 69.6 / 134.3 | 7 | 43 | 45.0 / 91.9 | 1 |
| +10 | 33 | 33 | 79.1 / 137.0 | 11 | 38 | 35.4 / 106.3 | 3 |
| +100 | 33 | 33 | 77.0 / 134.6 | 8 | 47 | 46.8 / 138.9 | 6 |
| +100 spaced | 30 | 30 | 33.8 / 55.5 | 0 | 31 | 23.8 / 42.5 | 0 |

For comparison, the same gallery on the same installation used 100 extra registrations and 30 fresh items (39100–39129). The test waited for Android's previous clipboard preview to close before presenting the next item. It also waited 2.5 seconds after each press before reading the log. That delay was outside the application. The app clock still measured the entire capture. All 30 produced the intended file with one Share dispatch and one Copy dispatch per item.

| Group | Presses | D / S / A | Feedback | Share or More | Copy | Validation | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| +100 spaced | 30 | 0 / 30 / 0 | 15.0 / 22.4 | 33.8 / 55.5 | 21.8 / 42.5 | 14.6 / 32.8 | 1032.0 / 1146.0 |

The two changes to the observer happened together. This comparison cannot assign a delay to the system preview or to log collection individually. The original unspaced results remain part of the totals.

## Additional Android regressions

### Built-in source windows

The [source records](verification/cr-014/sources.json) contain 269 controlled Android 10 presses, including the 39 focused replacement checks above. 171 reached the queue. The rest stopped before acceptance under their expected conditions. A separate check required the overlay to stay hidden on the Facebook publishing screen. Each group used the offline window's own click and copy records to check the intended item or the expected refusal. The Arabic feed measurements include both restarting the fixture and keeping it open.

| Fixture group | Presses | Queued | Feedback | Share or More | Copy | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `facebook` | 17 | 11 | 13.6 / 20.9 | 28.5 / 279.3 | 14.7 / 66.1 | 803.0 / 1401.0 |
| `social` | 26 | 6 | 12.9 / 18.4 | 15.3 / 29.2 | 24.5 / 47.8 | 759.5 / 1581.0 |
| `notes` | 41 | 23 | 8.9 / 20.8 | 19.3 / 35.7 | 16.9 / 44.7 | 1102.0 / 2533.0 |
| `story-tiles` | 13 | 0 | 16.7 / 22.2 | 15.1 / 20.5 | 21.6 / 77.6 | 789.0 / 1094.0 |
| `arabic-story` | 9 | 0 | 17.6 / 22.1 | 12.8 / 20.7 | 22.5 / 161.2 | 886.0 / 1122.0 |
| `panel-copy` | 4 | 0 | 14.2 / 14.9 | 13.7 / 15.8 | 28.0 / 36.6 | 967.5 / 1005.0 |
| `single-copy` | 3 | 0 | 12.2 / 12.4 | 13.2 / 15.4 | 41.9 / 47.2 | 960.0 / 983.0 |
| `scroll-column` | 3 | 1 | 12.8 / 14.8 | 15.6 / 17.4 | 11.0 / 20.1 | 718.0 / 813.0 |
| `reel-return` | 4 | 0 | 11.0 / 17.9 | 17.9 / 21.7 | 13.0 / 18.4 | 1437.0 / 2089.0 |
| `reel-identity` | 13 | 0 | 12.0 / 21.3 | 12.1 / 18.6 | 17.4 / 23.2 | 679.0 / 1105.0 |
| `facebook-targeting` | 7 | 7 | 10.5 / 19.1 | 21.7 / 35.1 | 17.5 / 28.8 | 787.0 / 817.0 |
| `pagedRecovery` | 19 | 14 | 10.9 / 26.8 | 18.5 / 28.1 | 23.4 / 38.2 | 696.0 / 750.0 |
| `crossSourceRecovery` | 14 | 13 | 15.0 / 20.1 | 29.3 / 46.9 | 27.8 / 45.3 | 754.5 / 2747.0 |
| `reelRecovery` | 6 | 6 | 10.0 / 14.7 | 7.5 / 20.9 | 22.1 / 29.9 | 723.5 / 794.0 |
| `arabicFeed` | 30 | 30 | 8.2 / 18.1 | 25.1 / 333.8 | 35.0 / 126.4 | 775.0 / 1167.0 |
| `arabicWarm` | 30 | 30 | 11.9 / 25.3 | 22.6 / 219.0 | 40.0 / 146.0 | 801.5 / 1084.0 |
| `arabicQuiet` | 30 | 30 | 14.1 / 19.4 | 28.7 / 309.4 | 22.3 / 90.8 | 775.0 / 1043.0 |

The 269 source presses included 31 requests for items that were already active, 27 expected media changes, 24 ambiguous targets and 16 missing controls. These outcomes produced no new job. The Instagram Story protocol takes two independent Copy results for one tab before a single intake. TikTok Stories retain their single-copy exception. The Instagram scrolling fixture acquired the first column's current item, then the following item and then the original one after scrolling back. Each fixture logged the selected source directly.

The original Android 10 Facebook Arabic feed case spent 279.283 ms on one anchored Share. The dedicated restarted-source and same-process samples each opened and copied the expected 30 distinct posts. Seven and four Share checks respectively exceeded 100 ms. A third series on 30 further posts kept the restarted-source setup and delayed the observer's first log read from 250 ms to 2.5 seconds after the tap. All 30 selected the intended post. Seven Share checks still exceeded 100 ms. The owner selection p95 alone was 233.977 ms with eight visited nodes per press. Delayed log collection did not eliminate the observed cost. These isolated test windows do not establish the corresponding latency on a physical phone.

The controlled Arabic TikTok Story that advanced while opening the menu spent 141.261 ms on a covered target. The next lookup took 19.949 ms and dispatched the only Copy. Both checks contribute to the 161.210 ms cumulative total. Instagram's shifted feed case also had one 115.928 ms Copy. The result tables retain the other cases in each group.

### Layouts, recovery and navigation

The [layout records](verification/cr-014/layouts.json) contain 181 observations. They include deliberately refused targets, one manual control identification, interrupted transfers and manual shares. This table counts control and intake outcomes. Only separately matched, distinct gallery files contribute to the file totals in this report.

| Run | Observations | Results | Feedback | Share or More | Copy |
| --- | ---: | ---: | ---: | ---: | ---: |
| `screens-c29` | 8 | 8 accepted | 16.1 / 18.1 | 21.8 / 33.8 | 29.6 / 43.3 |
| `routes-c29` | 16 | 4 missing menu control, 6 media changed, 6 accepted | 8.6 / 25.7 | 11.2 / 35.9 | 18.6 / 62.5 |
| `receiver-c29` | 2 | 1 media changed, 1 accepted | 10.3 / 11.3 | 14.2 / 20.3 | — |
| `collision-c29` | 1 | 1 timeout | 12.6 / 12.6 | 18.7 / 18.7 | — |
| `destination-c29` | 31 | 1 missing menu control, 29 media changed, 1 accepted | 13.4 / 28.4 | 27.0 / 54.6 | — |
| `destination-motion-c29` | 31 | 1 missing menu control, 29 media changed, 1 accepted | 10.7 / 21.3 | 25.4 / 35.0 | — |
| `final-c29-display` | 6 | 6 accepted | 11.8 / 19.3 | 14.8 / 23.0 | 18.9 / 30.7 |
| `final-c29-rotation` | 3 | 2 accepted, 1 missing menu control | 15.8 / 16.2 | 13.0 / 23.9 | 18.8 / 23.0 |
| `final-c29-cutout` | 2 | 2 accepted | 13.0 / 19.5 | 10.6 / 15.9 | 20.7 / 24.5 |
| `final-c29-split` | 5 | 5 accepted | 14.0 / 23.5 | 17.2 / 39.1 | 32.8 / 45.0 |
| `final-c29-guards` | 8 | 1 missing control, 1 resolver required, 4 accepted, 2 media changed | 6.3 / 19.8 | 16.7 / 28.5 | 23.2 / 52.6 |
| `final-c29-permission` | 2 | 1 accepted, 1 permission | 5.5 / 9.0 | 12.5 / 14.5 | 27.1 / 27.1 |
| `final-c29-interrupted` | 6 | 4 accepted, 2 saved | 14.1 / 19.7 | 17.5 / 25.7 | 28.5 / 41.1 |
| `final-c29-size` | 3 | 2 accepted, 1 saved | 7.9 / 10.6 | 13.7 / 14.3 | 17.1 / 23.9 |
| `final-c29-maintenance` | 6 | 5 accepted, 1 identified only | 11.6 / 18.3 | 14.3 / 24.4 | 15.9 / 21.4 |
| `final-c29-tiles` | 10 | 6 accepted, 4 ambiguous target | 11.2 / 17.3 | 11.6 / 20.4 | 13.9 / 33.1 |
| `extra-c29-direct` | 4 | 1 accepted, 1 replay, 1 active, 1 missing control | 13.7 / 13.7 | 13.1 / 13.1 | — |
| `extra-c29-resolver` | 1 | 1 resolver required | 8.0 / 8.0 | 24.7 / 24.7 | 8.8 / 8.8 |
| `extra-c29-variants` | 27 | 1 saved, 14 accepted, 4 missing control, 2 ambiguous target, 1 ambiguous payload, 1 media changed, 2 missing menu control, 1 timeout, 1 unexpected window | 11.5 / 19.4 | 13.7 / 27.7 | 20.6 / 60.8 |
| `final-c35-display` | 6 | 6 accepted | 15.5 / 23.0 | 55.9 / 72.7 | 86.6 / 219.5 |
| `final-c35-rotation` | 3 | 2 accepted, 1 missing menu control | 9.9 / 17.8 | 43.5 / 97.6 | 49.3 / 91.8 |

In these two tables, six groups exceeded 100 ms at p95 for cumulative local work in at least one phase. They include the Facebook samples, the Arabic Story and Android 15 display changes. On Android 15, Copy p95 was 219.5 ms across six display tests. Two checks, 207.640 ms after restoration and 111.625 ms after resizing, found that the target had changed before activation. Neither dispatched a click. The next live checks took 11.89 and 27.86 ms respectively and each sent one click. Use individual attempts for comparison with the per-control target.

### Android destination timing

Each row below covers the More → Share → Android receiver path. The repeated sets vary the fixture item and check a valid but different item ID on every attempt up to the last. Only the last should be accepted. The first uses the emulator's normal animation scales. The second disables the three animator scales temporarily and restores them. Wrong-identity trials remain in the timing distribution. Wait time for the system destination list is separate from the local check of that destination. Times show median / p95, including attempts rejected after receipt.

| Run | Presses | Rechecked | Most checks | Wait | Feedback | More | Share | Destination | Validation | Capture |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `routes-c29` | 2 | 2 | 2 | 600.0 / 735.0 | 19.9 / 25.7 | 7.7 / 9.8 | 21.4 / 30.2 | 49.8 / 72.5 | 21.6 / 29.2 | 1209.5 / 1274.0 |
| `destination-c29` | 30 | 23 | 1 | 468.0 / 516.0 | 13.4 / 28.4 | 11.4 / 30.1 | 15.7 / 39.0 | 44.1 / 104.7 | 15.7 / 54.0 | 999.0 / 1081.0 |
| `destination-motion-c29` | 30 | 19 | 2 | 459.0 / 551.0 | 11.7 / 21.3 | 12.9 / 21.4 | 12.6 / 17.6 | 43.3 / 133.0 | 10.8 / 72.1 | 1002.0 / 1106.0 |

The three groups returned 59 expected identity mismatches and three accepted jobs. The application used at most six bounded destination rechecks per request. No Copy dispatch or manual intake occurred in those cases. A separate duplicate-destination test required one source dispatch and no destination activation. The timeout was the intended result for that ambiguous screen.

**Destination timing missed the 100 ms target on Android 10.** With normal animation settings, 2 of 30 checks exceeded 100 ms and p95 was 104.682 ms. With animations off, 4 of 30 exceeded 100 ms and p95 was 133.024 ms. The 60 presses produced 58 expected mismatches and two correct intakes.

The six slow checks all came from the 18 cases that saw a destination on the first observation. Their median / p95 local time was 82.918 / 163.296 ms. The other 42 waited for at least one further observation and used 32.874 / 79.070 ms locally. Median time to the receiver was 387.5 versus 477.5 ms respectively. The app locates the current row, verifies its identity and checks the active window again before dispatch. In the slowest default case, validation accounted for 99.341 ms of 163.296 ms. The instrumentation does not isolate Android package-manager or accessibility service scheduling, so the cause of the remaining time is unresolved. No delay was inserted to move time out of the measured interval. The receiver still requires live checks.
