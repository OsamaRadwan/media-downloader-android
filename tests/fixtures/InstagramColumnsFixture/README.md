# Instagram two-column control fixture

This test-only APK uses the Instagram package name so the installed Media Downloader runs its real Instagram Home Share lookup against two side-by-side media groups and Share rows. Install it only in a disposable emulator without the real Instagram APK. It does not test Instagram's own responsive layout or media delivery.

Launch with both posts using `adb shell am start -n com.instagram.android/.MainActivity`. With the default left-border button, only `clicked=left` may be activated. Force-stop the fixture, then launch with `--ez omit_left true` to leave only the right media group and Share row; a button still at the left border must not activate `clicked=right`. Fixture log entries use the `InstagramColumnsFixture` tag. The sheet's Copy link action supplies a synthetic public-shaped URL, so a resolver failure after capture is expected.

For moving-content coverage, force-stop and launch with `--ez scroll_left true`. The left column has two posts in its own scroll view while the right column stays fixed. The button first selects `left1`; scroll only the left column until `left2` is under the button, then tap again. The second selection must log `clicked=left2`, never `left1` or `right`.

To force a change during capture, force-stop and launch with `--ez scroll_left true --ez move_after_share true`. A left Share click scrolls that column 200 ms later while the Copy link sheet is open. Media Downloader may copy the synthetic link, but must reject it as a moved Home post before queuing a download.

`StoryActivity` is a separate portrait two-tab Story fixture in the same test APK. Both tabs expose the same account description. Without extras, the downloader should copy the same exact Story ID twice and queue at most one job. With `--ez move_behind_sheet true`, the first sheet copies tab one's ID after the visible tab changes; a second Share copies tab two's ID, so the downloader must reject the mismatch before queuing. The synthetic Story media is intentionally unavailable.
