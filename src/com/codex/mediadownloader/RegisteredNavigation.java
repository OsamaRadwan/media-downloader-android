package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;
import static com.codex.mediadownloader.ControlWindow.*;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Limited navigation for a known media owner. No generic Back key or tap by position. */
final class RegisteredNavigation {
    static final int MAX_SCROLLS = 2;
    private RegisteredNavigation() { }

    static boolean playerToggle(AccessibilityNodeInfo n, boolean exit) {
        if (n == null || !n.isEnabled() || n.isEditable() || n.isPassword()) return false;
        String label = string(n.getContentDescription()).trim();
        if (label.isEmpty()) label = string(n.getText()).trim();
        if (label.isEmpty() || label.length() > 48) return false;
        label = label.toLowerCase(Locale.ROOT).replace("full-screen", "fullscreen")
            .replace("full screen", "fullscreen");
        boolean matches = exit ?
            label.equals("exit fullscreen") || label.equals("collapse video") ||
            label.equals("exit fullscreen mode") || label.equals("back to post") ||
            label.equals("الخروج من وضع ملء الشاشة") || label.equals("退出全屏") :
            label.equals("enter fullscreen") || label.equals("open fullscreen") ||
            label.equals("view fullscreen") || label.equals("عرض بملء الشاشة") || label.equals("全屏播放");
        return matches && LiveControl.owner(n) != null;
    }

    /** One small swipe along the selected, unobstructed, clipped row, only
     * in a scrollable ancestor with a declared forward action. */
    static boolean scroll(AccessibilityService service, View overlay, AccessibilityNodeInfo root,
                          RegisteredPost post, CaptureFlow capture, Handler handler, Runnable verifiedReturn) {
        if (post.evidence.expected.isEmpty() || post.selectedMedia == null ||
            root.getWindowId() != capture.request.originWindow) return false;
        AccessibilityNodeInfo scroller = post.scope.getParent();
        for (int i = 0; i < 10 && scroller != null && !scroller.isScrollable(); i++)
            scroller = scroller.getParent();
        if (scroller == null || !scroller.isScrollable() || !visible(scroller, root) ||
            !scroller.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD))
            return false;
        Rect viewport = rect(scroller), row = rect(post.scope), area = rect(post.selectedMedia);
        if (!viewport.intersect(rect(root)) || row.bottom < viewport.bottom - 2 ||
            !area.intersect(viewport) || area.height() < viewport.height() / 3) return false;
        int x = area.centerX(), start = area.top + area.height() * 3 / 4;
        int distance = Math.min(viewport.height() / 6, area.height() / 2);
        ControlWindow window = new ControlWindow(service, overlay, root, false, false);
        for (int offset = 0; offset <= distance; offset += Math.max(1, distance / 5))
            if (!window.clear(new ControlTargeting.Box(x, start - offset, 1, 1))) return false;
        Path path = new Path();
        path.moveTo(x, start);
        path.lineTo(x, start - distance);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 420)).build();
        // Keep the reveal gesture on the original row without scanning the feed again.
        AccessibilityNodeInfo active = service.getRootInActiveWindow();
        if (active == null || active.getWindowId() != capture.request.originWindow ||
            !capture.request.source.app.equals(string(active.getPackageName())) ||
            !post.scope.refresh() || !row.equals(rect(post.scope)) ||
            !post.lacks(Step.SHARE) || !post.lacks(Step.MORE)) return false;
        if (!capture.request.arm(Step.REVEAL, CaptureFlow.now(), 3000, 0)) return false;
        int token = capture.generation();
        if (!capture.request.dispatchOnce(token, CaptureFlow.now())) return false;
        capture.armDeadline();
        if (!service.dispatchGesture(gesture, new AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(GestureDescription ignored) {
                if (capture.current(token)) capture.after(330, verifiedReturn);
            }
            @Override public void onCancelled(GestureDescription ignored) {
                if (capture.current(token)) capture.fail("cancelled");
            }
        }, handler)) capture.fail("action_failed");
        return true;
    }

    private static Rect rect(AccessibilityNodeInfo n) {
        Rect bounds = new Rect();
        n.getBoundsInScreen(bounds);
        return bounds;
    }
}
