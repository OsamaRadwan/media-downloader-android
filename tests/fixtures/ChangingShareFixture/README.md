# Changing Share fixture

This test-only social app exposes one Share button and adds a second after a configurable number of Accessibility node reads. Both open a **Copy link** sheet. It reproduces a screen that changes while Media Downloader calibrates it.

Build with `build.ps1` in this folder, install `build/release/base-aligned-debugSigned.apk`, then use Media Downloader → Settings → Detection → Changing Share Fixture → Recalibrate. Set the query threshold before scanning with:

```powershell
adb shell am start -n com.codex.changingfixture/.MainActivity --ei switch_after 11
adb shell am force-stop com.codex.changingfixture
```

On the HMD Skyline, threshold 11 or 10 added the second action while the first Share sheet was active; the fixed downloader restarted and verified two actions. Threshold 100 left one action and verified one. Add `--ez synchronous true` to insert the second button within the selected Accessibility node read when checking tighter timing. Synchronous thresholds 8–10 also exercised the post-dismissal restart; they did not hit the separate pre-click branch. Query timing may differ by device or Android version. Reset the fixture's Detection result and selection, then uninstall the fixture after testing.

For a same-count replacement check, start the fixture with `--ei switch_after 100 --ez replace_after_share true`, then force-stop it before tapping its **Recalibrate** row in Media Downloader. The first Share click replaces that button with a different resource ID at the same position while Copy link opens. Detection must log a changed screen with one action before and after, rescan, confirm the replacement's Copy link sheet, and only then report verified. Clear this mode with `--ez replace_after_share false` for the original timing checks.
