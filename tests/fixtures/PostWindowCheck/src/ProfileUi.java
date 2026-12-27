package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import org.json.JSONArray;

/** Emulator settings driver. Never select source actions, inspect the source
 * gallery or suppress its Accessibility service while reading setup screens. */
public final class ProfileUi extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }
    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            if (!getTargetContext().getPackageName().equals("com.codex.postcheck"))
                throw new IllegalStateException("Test APK only");
            UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            String pkg = root == null ? "" : clean(root.getPackageName());
            JSONArray rows = new JSONArray();
            if ("com.codex.mediadownloader".equals(pkg) || "com.android.documentsui".equals(pkg) ||
                "com.google.android.documentsui".equals(pkg)) append(root, pkg, rows, 0);
            out.putString("stream", "\nPROFILE_UI=" + rows.toString() + "\n");
            finish(Activity.RESULT_OK, out);
        } catch (Exception problem) {
            out.putString("error", problem.getClass().getSimpleName());
            finish(Activity.RESULT_CANCELED, out);
        }
    }
    private static String clean(CharSequence text) {
        return text == null ? "" : text.subSequence(0, Math.min(160, text.length())).toString();
    }
    private static void append(AccessibilityNodeInfo n, String pkg, JSONArray rows, int depth) throws Exception {
        if (n == null || !pkg.contentEquals(n.getPackageName()) || n.isPassword() || !n.isVisibleToUser() ||
            depth > 36 || rows.length() >= 400) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        rows.put(new JSONArray().put(pkg).put(clean(n.getClassName())).put(clean(n.getViewIdResourceName()))
            .put(n.isEditable() ? "" : clean(n.getText())).put(clean(n.getContentDescription()))
            .put(n.isClickable()).put(n.isFocused()).put(n.isEnabled()).put(r.left).put(r.top)
            .put(r.right).put(r.bottom));
        for (int i = 0; i < n.getChildCount() && i < 128; i++) append(n.getChild(i), pkg, rows, depth + 1);
    }
}
