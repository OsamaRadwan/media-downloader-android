# CR-013 · Hybrid control targeting, layout recovery and adding apps on Android

**Goal** — One press of Download saves the selected item once. If another app moves Share, Media Downloader should find it again on that item. If a user adds a compatible app in Settings, they should be able to save a real file using the APK already installed on the phone.

**Status as of 13 December 2026** — Implemented on 2.1.0-dev (83). The [Stage 7 report](docs/CR-013-REPORT.md) records the 12 capability assessments, timing misses and compatibility limits. [Verification data](docs/verification/cr-013/README.md) and [test instructions](tests/android/README.md) accompany the report. The plan and its initial baseline below preserve the original delivery order.

[Original request](CR-009.md) · [Tracker](DEVELOPMENT_GOAL.md) · [Pending work](PENDING_CHANGES.md) · [Control inventory](#control-inventory) · [Phone acceptance test](#phone-acceptance-test) · [Final report](#final-report)

The original filename is `CR-009.md`. The tracker already assigns CR-009 to the completed Detection settings screen. CR-013 covers all 25 sections of the new request as one change.

## Approved refinements · 12 December 2026

- Before Stage 3, exercise a previously unregistered in-memory definition through the real targeting and acquisition policy. Supply a selected identity independently of the result. A fresh link for B while A is selected and an ambiguous selection must each yield zero submissions and zero learned rules. Preserve the TikTok Story exception.
- Treat two as a configurable initial threshold. Require different confirmed requests and meaningful changes of item or scroll context in the same eligible layout. Repeated reads or presses on unchanged content give no extra evidence of stationarity.
- Persist request and accepted job together. Interrupt immediately before the write and immediately after it, before acknowledgement. Replaying the accepted request must return the existing job. An intentional new request still uses the normal file and active-job protections.
- Freeze the Stage 6 APK. Reserve distinct independently verifiable items A for registration, B for restart, C for re-enable, D for profile update and E for rollback. Use additional items for repetitions, cross-device transfer and retries. Confirm absence before transfer and compare real file contents with the selected media.
- Prefer different physical manufacturers and supplement with emulators, including API 29, display, font, navigation and Arabic RTL variations. Export a portable profile to another device. Prove local recalibration, restart and fresh download. Record unavailable physical coverage under CR-013.
- Log the actual attempted and executed strategies, bounded discovery counts and validation-inclusive costs, including failed lookups and fallbacks. Separate cold, warm, timeout and failure observations.

## What the user should experience

- **Download a post.** The arrow responds immediately. Media Downloader identifies the post under the arrow or the current full-screen item, verifies the relevant Share action, and submits one fresh link. Downloads shows the accepted job, followed by transfer progress and the saved file.
- **Recover from a layout change.** If Share moves, the app rechecks the current post and looks for the same action. When it can establish both identities, it finishes the request and learns the new layout. If the evidence is ambiguous, it offers a single-step repair or Android sharing.
- **Add an application.** Open **Settings → Applications → Add application**, select an installed app, open a representative item and run a test. The guide asks for help only where automatic discovery fails. A successful download enables that workflow. Other screens can be configured later.

A compatible app offers a workflow the installed engine can perform and a payload an installed resolver can process. For example, another client that shares a supported Instagram post URL may reuse the Instagram resolver. A new site with its own media format needs matching extraction code. The app should explain which step needs work.

## Delivery order

Work through each row in order. Keep the existing path usable until its replacement passes the row’s checks. Run the focused tests, `.\test.ps1` and `.\build.ps1` for each code stage. Record the exact build and test environment with each result.

| Stage | Requirement sections | Deliverable | Evidence required to move on |
| --- | --- | --- | --- |
| 0 · Baseline | §1 | Map live paths and record the release behavior | **Recorded** below, including measurement limits |
| 1 · Targeting | §§2–4, 6, 20 | Select and validate each control independently | Mixed-screen tests pass, including replacement at identical bounds |
| 2 · Acquisition | §§5, 8, 21–22 | Bind each action, payload and job to one request | Delayed events, cancellation, duplicate delivery and unrelated windows produce zero wrong submissions |
| 3 · Built-in sources | §§3–10 | Apply the shared path to the built-in controls in the inventory | Each migrated path passes its fixture and available source checks, with gaps recorded |
| 4 · Profiles | §§9, 13–14, 17–20, 24 | Runtime registry, resolver selection, versioned storage and rollback | A newly registered package reaches the intended resolver. Invalid updates and interruptions preserve the working profile. |
| 5 · Phone setup | §§7, 15–19 | Add, test, repair and manage applications on the phone | A user can complete setup, recover from a failed step and manage a profile without entering technical details |
| 6 · Acceptance | §§10–11, 23–24 | Prove one-APK registration, regression coverage and measured performance | Trace the selected item to a saved file and verify the installed build before and after the entire sequence |
| 7 · Evidence | §§12, 25 | Update project records and answer all twelve verification questions | Each conclusion has a result, environment and evidence or a specific outstanding check |

## Baseline

| Observed on v2.0.0 | Evidence and interpretation |
| --- | --- |
| Release | Commit `a50f151`, package `com.codex.mediadownloader`, version code 82. Clean rebuild matched APK SHA-256 `89d8d599694d0893c021fd3de62e2f49c08bddf05dcda546953030a18f255bc1`. All 46 existing test groups passed. |
| Device | Android 15 test emulator, x86_64, 1080 × 2400, 420 dpi. Installed over v1.80. The release APK contained no native `.so` files. The manifest specifies minimum API 29 and target API 35. |
| Timing | Eight TikTok fixture presses yielded eight fresh clipboard links. Click log to fresh-link log in ms, in order — 1432, 1280, 1246, 1327, 1463, 1794, 1201, 1169. Median 1,303.5 ms. Nearest-rank p95 1,794 ms. |
| Limits | The fixture used a synthetic post ID. This measured link acquisition including the source menu and waits. First visible feedback, local lookup cost, queue uniqueness, successful extraction and saved files need independent evidence. |
| Earlier work | CR-008 closed with v2.0.0. The HMD Skyline check covered three Reddit Home footers before and after a scroll. Reddit remains a discovery-only case in the release. See the [changelog](CHANGELOG.md). |

### First implementation task

This was the starting state before Stage 1. The implemented decision runs before discovery. See [the control inventory and evidence](docs/CR-013-REPORT.md#targeting-inventory).

Start with [ControlTargeting.java](src/com/codex/mediadownloader/ControlTargeting.java). The draft accepts a fully located target as input, so its method decision currently comes **after** discovery. The Android service has no caller for it. The release build and 46 tests above predate this draft.

1. Add `tests/com/codex/mediadownloader/ControlTargetingTest.java` to `test.ps1`. Supply a fake window with a pinned toolbar, a scrolling post row and a reorderable menu. Count lookups, dispatches, transitions and accepted jobs independently.
2. Separate choosing a search method from validating its result. Give each method a bounded way to look up its own evidence. Prove a verified fixed control can take a narrow path without first searching the entire visible tree.
3. Exercise a replacement at the original point, an intervening scroll, an obscured target and a recycled container. Require zero speculative actions. Re-run the suite and signed build before connecting the policy to the service.

## Stage 1 · Choose the method for each control

Keep Java, platform Views, the existing Android services and PowerShell build. Preserve the current settings keys, history records, saved-file identity, retry logic, concurrent transfers and notification destinations. Use the [architecture standard](docs/Android_Architecture_Standard_for_Codex.md) and [existing architecture record](docs/architecture.md) for incremental integration.

| Method | When eligible | Evidence required immediately before activation | If evidence fails |
| --- | --- | --- | --- |
| **Static** | A control stays fixed within a particular window or content region across independently verified requests | Match the reference space, current window and configuration. Verify an unobstructed point inside the saved bounds and live evidence of the same action at that point. Verify the selected media separately. | Drop this point for the request. Try a compatible variant or scoped live selector. |
| **Anchored** | A control moves with a complete, recognizable player, toolbar or post action row | Reacquire the anchor for the selected item. Check dimensions, internal order, clipping, expansion and the verified offset. Calculate a new point relative to this anchor and confirm the action there. | Discard the relationship when the anchor is clipped, recycled, resized or reflowed. Search within the selected item. |
| **Dynamic** | Content moves independently, several posts are present, a menu reorders, or a selector is the best verified option | Use scoped resource IDs, localized labels, roles, hierarchy and relationships. Collapse a child label and its own clickable parent into a single action. Require one distinct owner and action. | Recheck the relevant state once it settles. Offer repair or manual sharing if ambiguity persists. |

After locating the action, prefer a click on its current accessible node or verified parent. If a gesture is necessary, refresh the window, selected item and bounds immediately before dispatch. A stale node, a guessed slot or the nearest button provides insufficient evidence.

**Example test.** Open post A under a pinned toolbar. Scroll until post B is under the arrow, then press Download. The toolbar stays eligible if its own evidence still matches. The post anchor must now belong to B. Move Copy Link from the first menu slot to the fourth. The expected trace contains Share for B, Copy Link in the fourth slot and one accepted job for B. Repeat with A replacing B after lookup but before dispatch. The expected trace ends before the Share click.

### Recognizing layouts and learning from outcomes

1. **Separate layout from content.** Key a rule by app, workflow, screen, variant, step and control. Match the stable window role, relevant IDs, action order and local parent relationships. Keep creator, caption, counters, playback position and transient item clues out of the fingerprint.
2. **Scope geometry to this device.** Record the source version, coordinate space, target and anchor geometry, density, rotation, window bounds, insets, display and font scaling, locale and layout direction. Recheck split-screen, cutouts, keyboard, dialogs and overlapping windows. A feed scroll invalidates its moving rows while a verified pinned toolbar can remain usable.
3. **Recover automatically.** Check obstruction and transition state, then another compatible variant, then bounded live lookup on the same item. On an app update revalidate affected rules. Detect same-version changes using live structure. Preserve layout A when learning B so A can be reused on return.
4. **Promote only confirmed evidence.** Keep a candidate provisional until its action, expected transition and intended payload agree. The draft proposes two independent successful requests before coordinate reuse and six variants per control. Test these limits, including eviction of the least recently verified variant. Two callbacks or two Story confirmations within one request count once. Exclude menus in motion, temporary overlays and weak viewer-only matches from position learning.
5. **Choose by reliability, then cost.** Track bounded success, failure, unexpected transition, recovery and validation-inclusive latency per method and variant. Retain a reliable selector when it wins on total cost. Suppress a repeatedly failing method for that variant. Test reinstatement after relevant revalidation and resistance to alternating timing noise. Never issue a speculative tap to collect a measurement.

## Stage 2 · Own the request from press to queue

Move request state out of unrelated flags and delayed callbacks in `OverlayAccessibilityService`. Use one short-lived capture record with a unique ID, source package and window, workflow, selected-media evidence, step, expected transition, monotonic deadline and attempt budget. Keep live nodes within the immediate lookup and dispatch.

| State | Required action | Advance only when |
| --- | --- | --- |
| Pressed | Render feedback immediately and reject overlap with the active capture | The selected source, screen and media context are eligible |
| Target selected | Pick one method per action. Revalidate the item and control. Arm the expected transition **before** dispatch | One verified action has been dispatched |
| Waiting for menu | Observe source events and inspect the expected window on a bounded deadline check | The correct overflow, Share sheet, Android chooser or expected payload appears |
| Waiting for link | Find Copy Link or the downloader destination by identity. Establish freshness and the expected origin. | One fresh supported payload belongs to this request and passes the source-specific check |
| Submitting | Correlate the request with `DownloadService`, including direct shares. Apply active-job and saved-file duplicate checks. | The service confirms acceptance of a persisted job. Only then show **Queued** |
| Finished or stopped | Release clipboard focus, callbacks, deadlines and transient references. Dismiss only a confirmed sheet owned by this request. | Late events cannot mutate the next request |

**Queue contract.** `ShareReceiverActivity` currently shows success after starting the service. `DownloadStore.save` currently logs commit failure without returning a result. Add an explicit acceptance result tied to the request and job ID. Distinguish accepted, already active, already saved and rejected. Persist enough correlation to handle lifecycle replay. A second intentional request goes through normal duplicate and missing-file checks. A fresh Android share outside an active capture still works.

**Timeouts and cancellation.** Filter events by active step and origin. For delayed or missing events, inspect the actual screen and payload before considering another action. Retry only with positive evidence of non-completion and a freshly verified target. Stop on uncertain completion, lost permission, cancellation, changed media or unrelated navigation. Enforce finite per-step deadlines and an overall deadline. Keep inactive detection free of periodic scans.

**Initial limits to test.** Start with the existing four-second menu and five-second clipboard windows. Keep the existing three-reveal limit for Instagram Home. Use the existing 2,000-node traversal ceiling as a last resort, scope ordinary lookups to the relevant subtree and reject incomplete searches that might hide a competing action. Allow at most one redispatch per step, subject to the non-completion rule above. Tune the limits from the measurements in Stage 6.

**Pass conditions.** Test fast repeated presses, duplicate accessibility events and intents, callback delivery after cancellation, stale or multiple links, unrelated windows with a Copy button, rotation during dispatch, menu dismissal without a payload, interrupted persistence and a valid manual share after failure. Assert the exact job count and selected identifier for every case.

## Stage 3 · Integrate the existing workflows

Reuse `ShareControlDetector`, `ShareControlPolicy`, `VisiblePostSelection`, the post identity helpers and motion guards. Keep each app’s selectors and expected transitions with its definition. The shared controller should handle search, validation, dispatch, waiting and recovery. Migrate one source at a time.

### Control inventory

In the release, the fixed lookup reuses a device- and version-scoped **selector ID**. A saved position still needs Stage 1 verification. Each row below is a planned migration check. Record a result against each row in the implementation report.

| Screen and step | Release behavior | Planned choice and conditions | Test or recovery |
| --- | --- | --- | --- |
| TikTok feed, photos and playlists · Share | Live pager item, creator/caption clue and rail position | Dynamic within the active item. Allow anchored lookup for a stable, complete action row. | Swap in another post at identical bounds. Reject the old action. Check playlist placement. |
| TikTok Story · Share | Viewer, account and Share hint, one fresh copy | Dynamic selector or verified static viewer control. Preserve one tap for one visible tab. | Verify one copy and at most one job. Record any uncertainty if the tab advances. |
| TikTok rotated video · Share | Player-relative estimated point, up to two taps | Require visible Share identity. Prefer the selector, or a proven static or anchored action in that player. | Move Share, hide controls, rotate back. Ask to reveal controls if identity is unavailable. Keep the player open. |
| Instagram Home · select and reveal | Media group under arrow, up to three reveal gestures, retained node | Capture transient media clues and album count. Reacquire the original group after each scroll. | Reject a recycled group or ambiguous column. Stop at the reveal limit. |
| Instagram Home · Share | Live Send row matched to media and column | Dynamic within the matched row. Permit anchored lookup only for a complete unchanged row. | Scroll one column while the adjacent one stays fixed. Verify only the selected post’s Share opens. |
| Instagram Reel · Share | Viewer detection, rail hint and visible Reel clues | Prefer a verified selector or static rail. Recheck the current Reel independently. | Reject a stale Home action or a changed Reel. |
| Instagram Story · Share and confirm | Account check and two fresh copies of the current Story link | Reacquire Share for confirmation. Require the same exact Story link. | Reject mismatched tabs. Report capture and media access separately. |
| Instagram · close source sheet | Active Share-window check before Back | Inspect only the expected active sheet. Dismiss once if still open. | Auto-dismissal must leave the current post open. |
| RedNote portrait video · Share | Video feed identity and toolbar Share hint | Verify the live feed item and named toolbar action. Allow verified static reuse. | Change the creator or caption, then exercise a viewer with missing text. |
| RedNote note detail · Share or More | Detail root, title/account and semantic action or `moreOperateIV` | Resolve the named action within the current detail and verify its resulting sheet. | Replace More at the same bounds. Fall back to an identified Share only. |
| RedNote landscape · Share | Player-relative estimated gesture with retry | Reacquire Share in the current player. Use an anchor only with a verified relationship. | Resize or clip the player. Offer manual Share if controls cannot be identified. |
| RedNote full-screen photo · reveal | Image-center taps when Share is hidden | One verified reveal on the current image, then wait for controls. | Suppress another tap if the action outcome is unclear. |
| RedNote full-screen photo · Share | `section_share` in the viewer | Dynamic lookup in the same viewer, with proven fixed reuse if eligible. | Verify the expected Copy sheet before continuing. |
| RedNote search photo · View note | `tv_view_note` opens the linked detail | Dynamic action on the selected photo. Require the expected detail transition. | Stop on an unrelated detail or app switch. |
| RedNote search detail · More and return | `moreOperateIV` and delayed return | Verify More in the opened detail. Return only from that same detail after copying. | Verify the original viewer remains open. |
| RedNote · close source sheet | `RedNotePostReturn` checks top window, viewer and available clue | Dismiss the known sheet once, then recheck the viewer and media evidence. | A viewer-only return cannot train a verified position. |
| User-added screen · Share | Registration and automatic capture are new in this request | Begin with a scoped selector learned during setup. Reuse a fixed or anchored relationship only after independent confirmation. | Test a unique action, a moving post row and a screen with two indistinguishable actions. |
| User-added screen · optional overflow | New profile-driven step | Verify the named overflow action in the selected item, then locate Share or Copy Link in the resulting menu. | Reorder menu entries and remove Share. Stop at the missing step and offer repair. |
| All source menus · Copy Link | Searches the active root and other windows, with gesture fallback | Dynamic localized action in the expected active menu. Derive any gesture from refreshed bounds. | Reorder actions and expose a decoy Copy in another window. Require one fresh link. |
| Reddit Home · discovery | Visible footer, current post summary and last icon slot | Reacquire each footer. Require live evidence identifying Share before automatic activation. | Scroll and replace the icon. An unlabeled slot stays unresolved. |
| Threads · discovery | Share via button and Android chooser Copy check | Resolve Share via and chooser Copy separately by identity. | Reorder destinations and verify chooser ownership. |
| Other discovery screens · Share | Bounded social scan, representative posts and prompt checks | Keep discovery scoped to explicit scans. Revalidate any identified post and action before testing. | Confirm the transition. Discovery alone grants no download capability. |
| Android Sharesheet · destination | Manual text sharing and limited chooser discovery | Dynamic choice of Media Downloader by verified destination identity. Ask the user to pick it if identity is unavailable. | Reorder destinations and introduce a similar display name. Never choose a slot by position. |
| Android direct share · receive | `ACTION_SEND` with `text/plain` through `ShareReceiverActivity` | Validate a single supported HTTPS link, then use the same acceptance contract as the overlay. | Check duplicate delivery, manual sharing, a new intentional share and an unsupported URL. |

**Story behavior.** Keep the [existing TikTok Story decision](DEVELOPMENT_GOAL.md) to copy one fresh link without a second comparison or movement-based rejection. Verify the viewer and account immediately before Share. If a tab advances during capture, document the resulting identity limit. For Instagram, existing exact Story media access remains a [separately tracked issue](BLOCKED_ITEMS.md).

## Stage 4 · Register apps and store profiles

### Registry and resolver boundaries

| Existing owner | Required change | Verification |
| --- | --- | --- |
| `SourceControlCatalog` and `SocialControlCatalog` | Combine compiled definitions with a lightweight index of enabled runtime profiles. Keep launcher selection separate from the automatic social scan filter. | A user can select a compatible launcher app absent from the social scan list. Recognizing one package loads only its relevant definition. |
| `AndroidManifest.xml` and Accessibility configuration | Audit launcher visibility, event scope, service capabilities and share intent filters. Check runtime availability and permissions. | A newly registered package needs no package-specific manifest entry. Explain any unavailable app or OS capability. |
| `OverlayAccessibilityService` and `ControlScanActivity` | Use the registry for event eligibility, visibility, button press, scan and setup state. Route built-in and added screens through the same controller. | Disabled or removed apps receive no overlay or automation. Explicit setup may show a temporary test control on its selected app. |
| `SharedPostLink`, `DownloadIdentity` and `DownloadService` | Separate the source app package from the URL provider. Use an explicit resolver match for both clipboard and Android shares. Eliminate the implicit TikTok fallback for unknown providers. | Two clients can share a resolver. Unsupported URLs, missing resolvers, extraction failures and transfer failures produce distinct results. |
| `ShareControlProfiles` and `ControlScanStore` | Read valid legacy hints as selector evidence. Keep scan outcomes separate from verified downloads. Invalidate only affected controls on reset. | Upgrade with existing hints and settings, then repair one screen without losing other profiles or downloads. |

**Testing the registry.** Preserve the existing `ShareControlPolicyTest` assertions for compiled sources, including manifest visibility and feature documentation. Add a separate runtime case using a package absent from the manifest’s named packages and from the compiled catalog. Exercise registration, enablement, resolution and removal through the same APIs the service calls.

### Profile format and lifecycle

Use a versioned, declarative JSON definition. Keep APK version, source-app version, schema version and profile revision independent. The proposed storage contract has three parts.

| Data | Contents | Lifetime |
| --- | --- | --- |
| Portable definition | Profile ID, schema, revision, package and name, compatible versions, screens, workflows, allowed controls and semantic selectors, anchor relationships, layout rules, preferred and fallback methods, transitions, payload types, URL validation, resolver ID and required capabilities | Import/export only approved fields. Exclude device geometry, screen content, captured links, tokens, cookies and credentials. |
| Device calibration | Device scope, observed app version, structural variants, bounds, coordinate references, insets, offsets, verification state and timestamp | Persist locally across restarts. Revalidate after device, app or layout changes. Imported definitions begin with local verification pending. |
| Runtime measurements | Per-method counts, validation and lookup time, failures, recoveries, last verified use, detected changes and current preference | Bound the counters, history and cache. Batch writes outside event handling. Keep profile exports independent of measurements. |

**Allowed operations.** Identify app, screen and media → locate and activate a verified Share or overflow action → wait for its declared transition → select Copy Link or receive a share → validate the payload → resolve media → submit once. The controller owns timeouts, repeat limits, cancellation and the final handoff. Profiles can combine supported actions only.

**Import and update checks**

1. Read a bounded document through Android’s document picker. Validate schema, types, package, control scope, unique IDs, reference integrity and revision. Reject malformed, oversized, ambiguous or contradictory input.
2. Validate a finite sequence with a reachable completion state. Reject cycles, unknown operations, arbitrary external actions, scripts, executable content and unsupported capabilities. Identify an unavailable resolver separately.
3. Treat a matching ID and package as a candidate update. Reject conflicting ownership and protect compiled source definitions. Keep a compatible active revision available while testing the candidate.
4. Stage the candidate atomically. Verify its affected controls, transitions, selected payload and file. Promote the tested workflow only. Cap history and retain a last-known-working revision.
5. On repeated failure, try the previous compatible revision after live validation. If none matches, request step repair. Test process termination before and after the write, profile migration, incompatible restore and a failure in one app while another is active.

## Stage 5 · Guide setup and repair on the phone

Add **Applications** to the existing Settings menu in `MainActivity`. Load the selected app’s details on demand. Preserve **Detection** for individual and batch calibration.

1. **Choose an app.** Show installed launcher apps with recognizable names and icons. Check package availability, Accessibility, overlay permission and whether a profile already exists.
2. **Choose the screen.** Open a representative post, full-screen item or other supported view. Let the user start or resume the test when the intended item is visible. Bind the setup session to that app and workflow.
3. **Discover the controls.** Try compatible built-in rules and live selectors first. Detect optional overflow, Share, Copy Link and Android sharing separately. When a step is unresolved, prompt the user to show or select that specific control. Capture a reusable semantic selector and parent relationship where available. A marked point alone cannot activate a rule.
4. **Test the workflow.** Show that the test will save a file. Verify each expected transition, a fresh link and a compatible resolver. Correlate the accepted job with its final saved item. A duplicate or an existing file requires another representative item to prove a fresh transfer.
5. **Save the result.** Activate only the verified screen and media type. Save progress when the user chooses Later or cancels. Let other verified workflows continue while the user repairs one step.
6. **Manage the app.** Provide test, calibrate, repair a control, reset a screen, enable, disable, import, export, restore and remove custom integration actions. Show which workflow is affected. Removing a profile preserves downloaded media and history.

Assess app recognition and availability, Accessibility data, overlay access, screen and item recognition, Share discovery, menu navigation, link capture, URL validation, resolver availability, extraction and saving independently. Show the first actionable problem in plain language.

| Status | What the user can do |
| --- | --- |
| Fully supported | Use the verified workflow to download another item. |
| Partially supported | Use the working screens and finish setup for another screen or media type. |
| Setup required / Verification required | Resume an unfinished step or test an imported or updated profile locally. |
| Repair required | Identify the affected control or share manually. |
| Temporarily unavailable | Restore access, return to the expected screen or retry after a transient failure. |
| Media resolver required | See that link acquisition worked and the installed app lacks a matching extractor. |
| Unsupported workflow | See which required operation or payload the engine cannot handle. |
| Disabled | Re-enable the saved integration and revalidate its current layout. |

## Stage 6 · Verify the integrated build

### Phone acceptance test

Run this sequence on **one unchanged downloader APK**. Prefer an independent real app. If none is available, build a separate test app before the run. Give it its own package, visible item identities, at least five different accessible items plus spares and a normal Share workflow. Include neither its package nor special handling for it in Media Downloader.

| Step | Procedure | Required evidence |
| --- | --- | --- |
| 1 · Freeze the build | Build and install once. Record source revision, version, signer, installed APK SHA-256, install/update time, device configuration and registry contents. | The new package has no integration. Record a working built-in control case for comparison. |
| 2 · Register | Use Settings → Applications on the phone. Select the new app, open item A and start setup. | Correct package and screen recognized, test arrow visible only where expected, correct Share action selected. |
| 3 · Save A | Run the guided test. Capture the fresh link and let the normal resolver and download service finish. | Match item A to the resolver result, one accepted job and its new readable media file. Check name, size, decoded dimensions and metadata, plus audio when applicable. |
| 4 · Restart | Restart Media Downloader and open item B in the same app. Repeat after device restart where available. | Profile and calibration reload. Item B saves once without repeating registration. A previous file cannot satisfy this check. |
| 5 · Disable and enable | Disable the integration and reopen the source. Re-enable it, return to item C and download. | While disabled there is no overlay, automatic action or new job from that source. After re-enabling, only C is saved. |
| 6 · Update and restore | Export the verified definition. Test malformed JSON, an incompatible schema, a missing resolver and an invalid operation. Import a valid revision, save D, then restore the previous revision and save E. | Each failure is classified, the verified revision survives, a valid update works without rebuilding, and restore rechecks current conditions. Inspect the export for private data. |
| 7 · Remove and compare | Remove the custom integration, reopen its app, repeat the original built-in check and read the installed build identity again. | Custom behavior is gone, existing sources still work, history and files remain accessible, and APK hash, signer and update time match step 1. |

If a fix changes the APK during this run, restart the sequence from step 1. Report the source kind and environment independently. A synthetic fixture link can prove capture. A file saved through a fixture can prove the complete test workflow. A real third-party integration claim requires a real app and a verified saved item.

### Regression matrix

| Scenario | Exercise | Pass condition |
| --- | --- | --- |
| Mixed screen | Fixed toolbar, moving post anchor, dynamic menu and multiple visible Share actions | Scrolling invalidates only the affected positions. Every action stays with the chosen item. |
| Content replacement | Same bounds, recycled nodes, changed media while revealing Share, competing or nested controls | One correct action for an unambiguous owner. Zero speculative actions or wrong jobs. |
| Layout recovery | Move controls, change IDs or labels, reorder menus, replace Share in place, alternate A → B → A, update app with and without UI changes | Recheck identity, reuse compatible layouts, recover a moved action, and preserve the last valid variant if recovery fails. |
| Geometry | Rotate, resize, split-screen, change density or font scale, clip anchors, expand captions, show keyboard, cutout, dialog or temporary overlay | Invalidate only affected geometry. No learned position from a transient state. |
| Localization | English and Arabic RTL layouts, mirrored controls and localized action labels | Identify by meaning and current layout. Reordered actions select the intended destination. |
| Lifecycle | Missing or delayed events, cancellation, revoked permission, unexpected navigation, duplicate share intents, service recreation and later intentional retry | Exactly one accepted job per valid request. Zero submissions from stale callbacks or ambiguous requests. |
| Existing sources | Use `TikTokPostChangeFixture`, `InstagramColumnsFixture`, `MixedShareFixture`, `ChangingShareFixture`, `CrashScanFixture` and `PostWindowCheck` as applicable. Repeat on available live source apps. | Record per-screen outcomes. Keep fixtures that reuse third-party package names on an isolated emulator. Verify existing direct share, notification routing, retry, duplicate and missing-file behavior. |
| Saved media | Check multiple accessible videos, albums and photos. Include source-silent media, a missing item and an interrupted transfer. | Verify source identity, actual dimensions, video/audio coverage, album order and item count, clean metadata, per-file size and recovery of only missing items. |

### Measurements and diagnostics

- **Compare like with like.** Repeat the eight-run release scenario for context. For p95, aim for at least 30 valid repetitions per measured path on the same device, build conditions and source state. Separate cold and warm runs. Report sample count, median, nearest-rank p95, failures and unavailable measurements. Treat small samples as descriptive.
- **Time each boundary.** Measure press to first rendered feedback and ready screen to verified control separately. The target for each is p95 within 100 ms. Include profile read, layout checks, lookup, fallback and final validation in local resolution. Also record per-method latency, accessibility dispatch, source rendering, complete link acquisition, queue acceptance and file transfer separately.
- **Measure scaling.** Compare 0, 10 and 100 additional registered profiles with the same active workflow. Record cold startup, recognition, detailed profile reads, target resolution, process memory, CPU during capture and idle CPU over equal intervals. Check that a press reads only the active definition and initializes only its resolver.
- **Check compatibility.** Use the identical APK on at least two available configurations. Record manufacturer or emulator, Android API, ABI, screen dimensions and ratio, density, font/display scale, navigation mode, orientation and language. Recheck dependencies and native binaries. Compare imported profiles after device changes. Report physical-device and simulated coverage separately.
- **Keep diagnostics bounded.** Use `DiagnosticsStore` for package, workflow, screen, variant, control, chosen method, fallback, expected and observed transition, failure category, recovery outcome and timings. Exclude clipboard text, personal content, raw URLs and secrets. Test export and existing log retention.
- **Count hard failures.** Require zero wrong-target activations, duplicate job acceptances, scheduled idle detection scans and visual recognition calls during startup, idle and normal downloads. Guided setup must also work without screenshots, OCR or machine learning.

## Stage 7 · Document the results

### Final report

At Stage 7, update [FEATURES.md](FEATURES.md) for supported behavior and setup, [docs/architecture.md](docs/architecture.md) for the actual data contracts, profile format, migration and test evidence, [CHANGELOG.md](CHANGELOG.md) for completed work, and [PENDING_CHANGES.md](PENDING_CHANGES.md) for outstanding CR-013 checks. Preserve unrelated entries and remove the CR-013 item only when its acceptance conditions are satisfied or the user changes its scope.

Report the build identity, changed files and responsibilities, control inventory with actual results, test commands, device matrix, before/after measurements, unsupported cases and outstanding work. For each question below, use **Implemented and verified**, **Implemented but not verified**, **Partially implemented**, **Blocked**, **Unsupported** or **Pending**. Cite the corresponding test result and its limits.

| §25 question | Evidence to attach |
| --- | --- |
| 1. Can a compatible app be added without source edits? | Unregistered package before setup, same source revision and no package-specific exception |
| 2. Can it be added without rebuilding the APK? | Installed APK hash and update time before and after the run |
| 3. Can a user add it directly from the phone? | Guided setup through the first verified saved file |
| 4. Can profiles be imported and exported? | A portable round trip, private-field check and invalid input results |
| 5. Can a profile be updated independently? | Revision change with other apps and installed build intact |
| 6. Can a layout change be detected at the same app version? | Moved and replaced controls with the same version code |
| 7. Can the app recover a relocated control? | Verified fallback, resulting payload and successful reuse on a later request |
| 8. Can it retain several variants? | A → B → A reuse and bounded eviction test |
| 9. Can it restore a working configuration? | Interrupted update, automatic rollback and user-initiated restore |
| 10. Can it select a more reliable method? | Per-method outcomes, validation costs, suppression and re-entry |
| 11. Can it identify a missing resolver? | A validly captured link with a distinct resolver-required result |
| 12. Which claims have been tested? | Results for Java tests, controlled fixtures, emulator runs and physical devices, each labeled by environment |
