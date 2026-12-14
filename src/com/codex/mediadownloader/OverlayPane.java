package com.codex.mediadownloader;

import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** WindowManager positions an application overlay in the available display,
 * even when the source is in just one pane. Work in that same space. */
final class OverlayPane {
    private OverlayPane() { }

    static Rect split(List<AccessibilityWindowInfo> windows, AccessibilityWindowInfo active) {
        if (active.isInPictureInPictureMode()) return new Rect();
        Rect pane = new Rect();
        active.getBoundsInScreen(pane);
        Rect other = new Rect();
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) return pane;
            if (window.getId() == active.getId() ||
                window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION ||
                window.isInPictureInPictureMode()) continue;
            window.getBoundsInScreen(other);
            if (!other.isEmpty() && !Rect.intersects(pane, other)) return pane;
        }
        return null;
    }

    static boolean place(WindowManager manager, WindowManager.LayoutParams params,
                         Rect bounds, int percent, List<AccessibilityWindowInfo> windows) {
        Rect area = new Rect();
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics display = manager.getCurrentWindowMetrics();
            area.set(display.getBounds());
            Insets bars = display.getWindowInsets().getInsets(WindowInsets.Type.systemBars() |
                WindowInsets.Type.displayCutout());
            area.inset(bars.left, bars.top, bars.right, bars.bottom);
        } else {
            Point size = new Point();
            manager.getDefaultDisplay().getRealSize(size);
            area.set(0, 0, size.x, size.y);
            Rect bar = new Rect();
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                window.getBoundsInScreen(bar);
                if (bar.width() == size.x && bar.height() < size.y / 5) {
                    if (bar.top == 0) area.top = Math.max(area.top, bar.bottom);
                    if (bar.bottom == size.y) area.bottom = Math.min(area.bottom, bar.top);
                } else if (bar.height() == size.y && bar.width() < size.x / 5) {
                    if (bar.left == 0) area.left = Math.max(area.left, bar.right);
                    if (bar.right == size.x) area.right = Math.min(area.right, bar.left);
                }
            }
        }
        Rect pane = new Rect(bounds);
        if (!pane.intersect(area) || pane.width() < params.width || pane.height() < params.height)
            return false;
        pane.offset(-area.left, -area.top);
        boolean right = (params.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT;
        params.x = OverlayGeometry.paneX(pane.left, pane.right, params.width, params.x, right);
        params.y = OverlayGeometry.paneY(pane.top, pane.bottom, params.height, percent);
        params.gravity = Gravity.LEFT | Gravity.TOP;
        return true;
    }
}
