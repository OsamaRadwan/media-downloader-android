# TikTok current-post change fixture

This test-only APK uses TikTok's package name and a small accessible feed with one Share action. Install it only on a disposable emulator without TikTok. It supplies a synthetic post-shaped URL; media retrieval is outside this control test.

Launch normally to check an unchanged post. Use `--ez move_after_share true --ez expose_change true` to change the creator and caption before Copy. The fixture keeps the changed view accessible for 300 ms before opening the sheet. The downloader must copy once from that open menu and submit the link to the selected first post. Use `--ez scroll_after_copy true` instead to advance as soon as the clipboard is written. That case must submit the original link once.

`LandscapeActivity` repeats these checks in a rotated player using the live Share geometry and horizontal pager. It accepts the same flags. The 300 ms delay belongs to the test fixture only.

`StoryActivity` is a portrait two-tab Story fixture. Both tabs retain the same account title. With `--ez move_after_share true`, its Story collection emits a horizontal scroll event after Share and before the sheet opens; Copy link returns the first tab. With `--ez move_behind_sheet true`, the tab moves while the sheet covers the source. The current TikTok Story behavior copies one link and queues at most one job without rejecting either movement or comparing a second ID. Use this fixture to observe that behavior, not to assert that the queued link identifies the tab visible at the button tap. The synthetic Story media is intentionally unavailable.
