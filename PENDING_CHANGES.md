# Pending changes

Only requested, actionable behavior that is still incomplete or unverified belongs here. Blocked work is tracked in `BLOCKED_ITEMS.md`. Test runs and source investigations are recorded in `CHANGELOG.md` and `docs/architecture.md`. Add no new work unless the user asks for it. Leave this file empty when no requested changes remain.

The current signed APK was installed and checked on the connected HMD phone. Work on existing items resumed at the user's request of 2026-12-01.

## Shared app behavior

- [ ] After the requested feature bundle is ready, run the relevant app matrix, publish one consolidated release with its APK and notes, and verify the release download page. Current development changes are local and unreleased.

## Instagram Story current tab

- [ ] Download the exact current Instagram Story video with audio or photo at the highest accessible resolution. One-tap capture of only the visible tab is installed on the HMD phone; it opens the current Share control, validates one fresh exact-account Story link, queues one job, and does not navigate to other tabs. Photo and video Story taps, including a fresh NatGeo video on 2026-12-05, returned no public Story items from Instagram's anonymous lookup, so no file was saved or substituted. The Story resolver now reports this exact-media error instead of invoking the post-only browser fallback. Verify fresh video and photo files when exact public media is available.
