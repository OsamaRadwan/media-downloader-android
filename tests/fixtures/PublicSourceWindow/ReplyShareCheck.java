package org.example.sourcefixture;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Offline test only. Shell UI dumps suppress the very service this flow exercises. */
public final class ReplyShareCheck extends Instrumentation {
    private Bundle parameters;
    private UiAutomation ui;
    private final String source = "com.reddit.frontpage";

    @Override public void onCreate(Bundle args) { parameters = args; start(); }

    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            String mode = parameters.getString("mode");
            int item = Integer.parseInt(parameters.getString("item"));
            if (!source.equals(getTargetContext().getPackageName()) || !mode.startsWith("reply") ||
                !android.os.Build.HARDWARE.matches("ranchu|goldfish")) throw new AssertionError("Test emulator only");
            ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            ui.setServiceInfo(info);
            startActivitySync(new Intent(getTargetContext(), PublicWindow.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("item", item).putExtra("mode", mode)
                .putExtra("urls", new String[]{"", "", ""}));
            SystemClock.sleep(800);
            clickFixture("Share reply");
            if (mode.equals("replyCancelled")) {
                SystemClock.sleep(1000);
                clickFixture("Different post");
            }
            SystemClock.sleep(600);
            clickFixture("Share via");
            chooseDownloader("https://www.reddit.com/r/fixture/s/alias" + item);
            SystemClock.sleep(800);
            out.putString("selected", "downloader");
            finish(Activity.RESULT_OK, out);
        } catch (Throwable problem) {
            out.putString("error", problem.toString());
            finish(Activity.RESULT_CANCELED, out);
        }
    }

    private void clickFixture(String label) {
        AccessibilityNodeInfo root = ui.getRootInActiveWindow();
        if (root == null || !source.contentEquals(root.getPackageName())) throw new AssertionError("Fixture missing");
        List<AccessibilityNodeInfo> rows = root.findAccessibilityNodeInfosByText(label);
        if (rows.size() != 1) throw new AssertionError(label + " matches=" + rows.size());
        AccessibilityNodeInfo control = rows.get(0);
        if (!label.contentEquals(control.getContentDescription()) || !control.isClickable() ||
            !control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) throw new AssertionError(label + " click");
    }

    private void chooseDownloader(String link) {
        // The cold resolver process can draw its first frame before the
        // chooser is active or before its matching link is accessible.
        long until = SystemClock.uptimeMillis() + 5000;
        long previewAt = 0;
        int window = -1;
        boolean expanded = false;
        while (SystemClock.uptimeMillis() < until) {
            SystemClock.sleep(90);
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            String owner = root == null ? "" : String.valueOf(root.getPackageName());
            if (root == null || source.equals(owner) && window == -1) continue;
            if (!("com.android.intentresolver".equals(owner) || "com.google.android.intentresolver".equals(owner) ||
                "android".equals(owner) && android.os.Build.VERSION.SDK_INT < 33))
                throw new AssertionError("Unexpected foreground app");
            if (window != -1 && window != root.getWindowId()) throw new AssertionError("Chooser changed");
            List<AccessibilityNodeInfo> lines = root.findAccessibilityNodeInfosByViewId("android:id/content_preview_text");
            if (lines.isEmpty()) continue;
            if (lines.size() != 1) throw new AssertionError("Ambiguous link preview");
            AccessibilityNodeInfo preview = lines.get(0);
            if (!preview.isVisibleToUser() || !preview.isEnabled() || preview.getText() == null ||
                preview.getText().length() == 0) continue;
            if (preview.getWindowId() != root.getWindowId() || !link.contentEquals(preview.getText()))
                throw new AssertionError("Wrong test link");
            window = root.getWindowId();
            if (previewAt == 0) previewAt = SystemClock.uptimeMillis();
            List<AccessibilityNodeInfo> rows = new java.util.ArrayList<>();
            for (AccessibilityNodeInfo line : root.findAccessibilityNodeInfosByViewId("android:id/text2")) {
                if (line.isVisibleToUser() && "Download with Media Downloader".contentEquals(line.getText()))
                    rows.add(line);
            }
            if (rows.isEmpty()) {
                if (!expanded && SystemClock.uptimeMillis() - previewAt >= 850) {
                    expand(preview);
                    expanded = true;
                }
                continue;
            }
            if (rows.size() != 1) throw new AssertionError("Visible downloader tiles=" + rows.size());
            AccessibilityNodeInfo tile = rows.get(0).getParent();
            if (tile == null || !tile.isVisibleToUser() || !tile.isClickable() ||
                tile.getWindowId() != root.getWindowId() || tile.getChildCount() > 6)
                throw new AssertionError("Invalid receiver tile");
            int matches = 0;
            for (int i = 0; i < tile.getChildCount(); i++) {
                AccessibilityNodeInfo child = tile.getChild(i);
                if (child != null && "android:id/text1".equals(child.getViewIdResourceName()) &&
                    "Media Downloader".contentEquals(child.getText())) ++matches;
            }
            if (matches != 1 || !tile.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                throw new AssertionError("Unexpected destination");
            return;
        }
        throw new AssertionError(window == -1 ? "System preview timeout" : "Missing destination");
    }

    private void expand(AccessibilityNodeInfo preview) {
        Rect box = new Rect();
        preview.getBoundsInScreen(box);
        long start = SystemClock.uptimeMillis();
        for (int i = 0; i <= 16; i++) {
            MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(),
                i == 0 ? MotionEvent.ACTION_DOWN : i == 16 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE,
                box.centerX(), box.centerY() * (24 - i) / 24f, 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { ui.injectInputEvent(event, true); } finally { event.recycle(); }
            SystemClock.sleep(16);
        }
        SystemClock.sleep(650);
    }
}
