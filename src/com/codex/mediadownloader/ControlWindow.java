package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import static com.codex.mediadownloader.ControlTargeting.*;

/** Short-lived snapshot of the target window, never a saved display coordinate. */
final class ControlWindow {
    final Frame frame;
    final int id;
    final String app;
    private final List<AccessibilityWindowInfo> windows;
    private final Rect button = new Rect();
    final boolean keyboard;

    ControlWindow(AccessibilityService service, View overlay, AccessibilityNodeInfo root,
                  boolean fixed, boolean anchored) {
        app = string(root.getPackageName());
        id = root.getWindowId();
        Configuration c = service.getResources().getConfiguration();
        long version = -1;
        try {
            version = service.getPackageManager().getPackageInfo(app, 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException ignored) { }
        String device = ControlCalibration.deviceScope(service);
        StringBuilder state = new StringBuilder(device)
            .append('/').append(c.orientation).append('/').append(c.densityDpi)
            .append('/').append(c.screenWidthDp).append('x').append(c.screenHeightDp)
            .append('/').append(c.fontScale).append('/').append(c.getLayoutDirection())
            .append('/').append(c.getLocales().toLanguageTags()).append('/').append(c.uiMode);
        if (overlay != null) {
            button.set(overlayBounds(overlay));
            if (overlay.getDisplay() != null) state.append('/').append(overlay.getDisplay().getDisplayId())
                .append('/').append(overlay.getDisplay().getRotation());
            WindowInsets insets = overlay.getRootWindowInsets();
            if (insets != null) state.append('/').append(insets.getSystemWindowInsets())
                .append('/').append(insets.getSystemGestureInsets()).append('/')
                .append(insets.getDisplayCutout() == null ? "-" : insets.getDisplayCutout().getBoundingRects());
        }
        windows = service.getWindows();
        boolean inputMethod = false;
        for (AccessibilityWindowInfo w : windows) {
            if (w.getId() == id) {
                Rect bounds = new Rect();
                w.getBoundsInScreen(bounds);
                state.append('/').append(bounds.toShortString()).append('/').append(w.getType());
                if (Build.VERSION.SDK_INT >= 33) state.append('/').append(w.getDisplayId());
            }
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                state.append("/keyboard");
                inputMethod = true;
            }
        }
        keyboard = inputMethod;
        boolean transientWindow = device.isEmpty() || version < 0 || keyboard;
        frame = new Frame(state.toString(), version, box(root),
            fixed && !transientWindow, anchored && !transientWindow, !transientWindow);
    }

    boolean clear(Box target) {
        if (!frame.window.contains(target) || button.contains(target.centerX(), target.centerY()))
            return false;
        Rect area = new Rect();
        int layer = Integer.MIN_VALUE;
        for (AccessibilityWindowInfo w : windows) if (w.getId() == id) {
            layer = w.getLayer();
            break;
        }
        if (layer == Integer.MIN_VALUE) return false;
        for (AccessibilityWindowInfo w : windows) {
            if (w.getLayer() <= layer || w.getId() == id) continue;
            w.getBoundsInScreen(area);
            if (area.contains(target.centerX(), target.centerY())) return false;
        }
        return true;
    }

    /** The pressed icon scales around its pivot, but WindowManager keeps
     * the touchable window at its original size. Screen locations include
     * the view transform on Android, so undo its offset before hit testing. */
    static Rect overlayBounds(View overlay) {
        int[] origin = new int[2];
        overlay.getLocationOnScreen(origin);
        int left = origin[0] - Math.round(overlay.getPivotX() * (1f - overlay.getScaleX()));
        int top = origin[1] - Math.round(overlay.getPivotY() * (1f - overlay.getScaleY()));
        return new Rect(left, top, left + overlay.getWidth(), top + overlay.getHeight());
    }

    static String string(CharSequence v) { return v == null ? "" : v.toString(); }
    static String resource(AccessibilityNodeInfo node) {
        return node == null ? "" : string(node.getViewIdResourceName());
    }
    static Box box(AccessibilityNodeInfo node) {
        if (node == null) return null;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return new Box(r.left, r.top, r.width(), r.height());
    }
    static boolean visible(AccessibilityNodeInfo node, AccessibilityNodeInfo root) {
        return node != null && node.isEnabled() && node.isVisibleToUser() &&
            node.getWindowId() == root.getWindowId() &&
            string(root.getPackageName()).equals(string(node.getPackageName()));
    }
    private static final String[] CHOOSER_MARKERS = {
        "resolver_list", "chooser_list", "chooser_header", "chooser_grid", "resolver_drawer",
        "chooser_action_row", "chooser_copy_button"
    };

    static boolean resolverPackage(String pkg) {
        return "android".equals(pkg) || "com.android.intentresolver".equals(pkg) ||
            "com.google.android.intentresolver".equals(pkg);
    }

    static boolean chooser(AccessibilityNodeInfo root) {
        if (root == null) return false;
        String pkg = string(root.getPackageName());
        if (!resolverPackage(pkg)) return false;
        // A modular Android resolver can inflate framework-owned views. Check
        // both namespaces only inside the system windows allowed above.
        for (String id : CHOOSER_MARKERS) {
            if (hasView(root, "android:id/" + id) ||
                !"android".equals(pkg) && hasView(root, pkg + ":id/" + id)) return true;
        }
        return false;
    }

    private static boolean hasView(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByViewId(id);
        return found != null && !found.isEmpty();
    }
}
