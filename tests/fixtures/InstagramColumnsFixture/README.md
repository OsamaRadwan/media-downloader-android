# Instagram two-column control fixture

This test-only APK uses the Instagram package name so the installed Media Downloader runs its real Instagram Home Share lookup against two side-by-side media groups and Share rows. Install it only in a disposable emulator without the real Instagram APK. It does not test Instagram's own responsive layout or media delivery.

Launch with both posts using `adb shell am start -n com.instagram.android/.MainActivity`. With the default left-border button, only `clicked=left` may be activated. Force-stop the fixture, then launch with `--ez omit_left true` to leave only the right media group and Share row; a button still at the left border must not activate `clicked=right`. Fixture log entries use the `InstagramColumnsFixture` tag. The sheet's Copy link action supplies a synthetic public-shaped URL, so a resolver failure after capture is expected.

For moving-content coverage, force-stop and launch with `--ez scroll_left true`. The left column has two posts in its own scroll view while the right column stays fixed. The button first selects `left1`; scroll only the left column until `left2` is under the button, then tap again. The second selection must log `clicked=left2`, never `left1` or `right`.

To test the time of the change, launch with `--ez scroll_left true --ez move_after_share true --ez expose_change true`. A left Share click moves the column while the changed selection is still observable. The fixture waits 300 ms before displaying its sheet. Media Downloader must accept the original link despite the exposed change. A link with a conflicting ID must still be rejected. Launch with `--ez scroll_left true --ez scroll_after_copy true` to move as the clipboard is written. Only the original post may be submitted. `ReelActivity` uses the same change flags without `scroll_left`.

`StoryActivity` exposes two Story tabs with the same account. One Share and one Copy must queue at most one exact Story link for that account, even when `--ez move_behind_sheet true` or `--ez scroll_after_copy true` advances the visible tab. `--ez wrong_account true` must reject the link. Synthetic Story media is intentionally unavailable.
