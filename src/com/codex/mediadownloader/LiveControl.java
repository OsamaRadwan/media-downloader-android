package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;
import static com.codex.mediadownloader.ControlRequest.Step;
import static com.codex.mediadownloader.ControlTargeting.*;
import static com.codex.mediadownloader.ControlWindow.*;

/** One synchronous lookup and activation. No nodes escape into a delayed callback. */
final class LiveControl implements Lookup {
    private static final int MAX_PEERS = 16;
    interface Discovery { AccessibilityNodeInfo find(); }
    interface Verify { boolean matches(AccessibilityNodeInfo currentRoot, AccessibilityNodeInfo node); }
    interface Identity { boolean matches(AccessibilityNodeInfo node); }

    /** Only immutable samples survive until acceptance. */
    static final class Sample {
        final ControlCalibration calibration;
        final Decision decision;
        final long micros;
        final Step role;
        Sample(ControlCalibration calibration, Decision decision, long micros, Step role) {
            this.calibration = calibration;
            this.decision = decision;
            this.micros = micros;
            this.role = role;
        }
        void finish(ControlRequest request, String item, boolean verified) {
            calibration.record(decision, request, item, verified, micros);
        }
    }

    private final AccessibilityService service;
    private final View overlay;
    private final ControlRequest request;
    private final AccessibilityNodeInfo root, scope;
    private final Step role;
    private final boolean fixed, anchored;
    private final ControlWindow initial;
    private final ControlCalibration calibration;
    private final Discovery discovery;
    private final Identity identity;
    private final Verify verification;
    private final long started, frameMicros, calibrationMicros;
    private AccessibilityNodeInfo label, action;
    private boolean discovered;
    private String failure = "";
    private Decision choice;
    private int narrowVisits;

    LiveControl(AccessibilityService service, View overlay, ControlRequest request,
                AccessibilityNodeInfo root, AccessibilityNodeInfo scope, Step role,
                String workflow, boolean fixed, boolean anchored, long started,
                Discovery discovery, Identity identity, Verify verification) {
        this.service = service;
        this.overlay = overlay;
        this.request = request;
        this.root = root;
        this.scope = scope;
        this.role = role;
        this.fixed = fixed;
        this.anchored = anchored;
        this.started = started;
        this.discovery = discovery;
        this.identity = identity;
        this.verification = verification;
        long frameStart = System.nanoTime();
        initial = new ControlWindow(service, overlay, root, fixed, anchored);
        long profileStart = System.nanoTime();
        frameMicros = (profileStart - frameStart) / 1000L;
        calibration = new ControlCalibration(service, request.source.app, workflow, role.name());
        calibrationMicros = (System.nanoTime() - profileStart) / 1000L;
    }

    String failure() { return failure; }
    String selector() { return resource(label); }
    String parentSelector() { return label == null ? "" : resource(label.getParent()); }

    static boolean named(AccessibilityNodeInfo node, Step role, boolean chooser) {
        return node != null && ControlNames.matches(role, resource(node),
            string(node.getContentDescription()), string(node.getText()), chooser);
    }

    static AccessibilityNodeInfo owner(AccessibilityNodeInfo node) {
        if (node == null) return null;
        Box child = box(node);
        for (int depth = 0; node != null && depth < 5; depth++, node = node.getParent()) {
            if (!node.isEnabled() || !node.isVisibleToUser()) break;
            if (!node.isClickable() && !node.getActionList().contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)) continue;
            Box parent = box(node);
            if (parent.contains(child) && parent.h <= Math.max(160, child.h * 5) &&
                parent.w <= Math.max(320, child.w * 10)) return node;
        }
        return null;
    }

    /** A compact menu tile may expose both an icon button and its own
     * clickable tile. Compare by enclosing tile while dispatching the inner
     * named control. Never coalesce actions from different tiles. */
    static AccessibilityNodeInfo actionGroup(AccessibilityNodeInfo label, Identity accepts) {
        AccessibilityNodeInfo direct = owner(label);
        if (direct == null && label != null && label.getChildCount() == 1) {
            // A non-clickable accessibility label can wrap its one clickable
            // tile. Use only that child and only when their bounds coincide.
            AccessibilityNodeInfo child = label.getChild(0);
            if (visible(child, label) && child.isClickable() && box(label).same(box(child)) &&
                (accepts.matches(child) || string(child.getContentDescription()).isEmpty() &&
                    string(child.getText()).isEmpty())) direct = child;
        }
        if (direct == null) return null;
        Box child = box(direct);
        AccessibilityNodeInfo outer = direct.getParent();
        for (int i = 0; outer != null && i < 3; i++, outer = outer.getParent()) {
            if (!outer.isVisibleToUser() || !outer.isEnabled() || outer.isScrollable()) break;
            if (!outer.isClickable()) continue;
            Box box = box(outer);
            if (!ShareActionHierarchyPolicy.useParent(child.x, child.y, child.x + child.w,
                    child.y + child.h, box.x, box.y, box.x + box.w, box.y + box.h, 1) ||
                outer.getChildCount() > 4) break;
            int labels = 0;
            for (int j = 0; j < outer.getChildCount(); j++) {
                AccessibilityNodeInfo other = outer.getChild(j);
                if (other == null || other.isClickable()) return direct;
                if (!other.equals(label) && accepts.matches(other)) labels++;
            }
            if (labels == 1) return outer;
            break;
        }
        return direct;
    }

    /** Resolve a label and its own clickable parent as one action. */
    static AccessibilityNodeInfo unique(AccessibilityNodeInfo scope, Identity accepts) {
        if (scope == null) return null;
        ShareActionChooser choices = new ShareActionChooser();
        AccessibilityNodeInfo[] result = {null};
        boolean complete = VisibleNodeWalker.walk(scope, node -> {
            if (!visible(node, scope) || !accepts.matches(node)) return;
            AccessibilityNodeInfo owner = actionGroup(node, accepts);
            if (owner == null) return;
            choices.offer(owner);
            if (result[0] == null || resource(result[0]).isEmpty()) result[0] = node;
        });
        return complete && choices.usable() ? result[0] : null;
    }

    @Override public Live narrow(Probe probe) {
        if (scope == null || probe.selector.isEmpty()) return null;
        List<AccessibilityNodeInfo> candidates = scope.findAccessibilityNodeInfosByViewId(probe.selector);
        if (candidates == null || candidates.isEmpty() || candidates.size() > 24) return null;
        AccessibilityNodeInfo selected = null;
        for (AccessibilityNodeInfo node : candidates) {
            narrowVisits++;
            if (!visible(node, scope) || !identity.matches(node)) continue;
            if (selected != null) return null;
            selected = node;
        }
        if (selected == null) return null;
        AccessibilityNodeInfo parent = selected.getParent();
        if (parent == null || parent.getChildCount() > MAX_PEERS) return null;
        if (probe.method == Method.ANCHORED && !resource(parent).equals(probe.anchorId)) return null;
        // The independently recognised owner must contain one action, even if a
        // competing sibling has a different resource name from the learned ID.
        for (int i = 0; i < parent.getChildCount(); ++i) {
            AccessibilityNodeInfo other = parent.getChild(i);
            if (other == null) return null;
            if (other.equals(selected) || !other.isVisibleToUser()) continue;
            narrowVisits++;
            // A container may hold a second, differently named Share. Leave
            // nested ownership to the scoped semantic lookup.
            if (identity.matches(other) || other.getChildCount() != 0) return null;
        }
        return inspect(selected, initial, true);
    }

    @Override public Live discover() {
        discovered = true;
        AccessibilityNodeInfo candidate = discovery.find();
        return candidate == null ? null : inspect(candidate, initial, true);
    }

    private boolean blockedByPeer(AccessibilityNodeInfo target, Box bounds,
                                  AccessibilityNodeInfo peer, boolean inAppCopy) {
        if (peer.equals(target) || !peer.isClickable()) return false;
        Box surface = box(peer);
        if (!(inAppCopy ? surface.intersects(bounds) : surface.contains(bounds))) return false;
        // A larger clickable background is safe only for a directly clickable
        // control with proven draw order. Never relax the point-gesture check.
        boolean direct = target.equals(action) && target.isClickable() &&
            !peer.isScrollable() && !identity.matches(peer);
        return !bounds.aboveBackground(surface, target.getDrawingOrder(), peer.getDrawingOrder(), direct);
    }

    // A caption can be the only labelled view. Its siblings are inside the
    // tile, while a cover can be a sibling of the actual click owner.
    private boolean clearCopyOwner(AccessibilityNodeInfo owner, Box bounds) {
        AccessibilityNodeInfo row = owner.getParent();
        if (row == null || row.getChildCount() > MAX_PEERS) return false;
        for (int i = 0; i < row.getChildCount(); i++) {
            AccessibilityNodeInfo peer = row.getChild(i);
            if (peer == null || peer.isVisibleToUser() && blockedByPeer(owner, bounds, peer, true))
                return false;
        }
        return true;
    }

    private Live inspect(AccessibilityNodeInfo node, ControlWindow window, boolean sameItem) {
        label = node;
        action = role == Step.COPY ? actionGroup(node, identity) :
            role == Step.RECEIVE ? ShareReceiverActivity.tile(node) : owner(node);
        // Only a positively identified visible control with no click action may
        // use a point gesture. There is no second dispatch after a rejected click.
        Box bounds = box(node);
        boolean valid = visible(node, root) && identity.matches(node) &&
            (action != null || role == Step.REVEAL || role == Step.RESTORE ||
                role == Step.SHARE || role == Step.COPY);
        if (role == Step.RESTORE && action != null && !node.equals(action)) valid = false;
        boolean inAppCopy = role == Step.COPY && !ControlWindow.chooser(root);
        if (action != null) {
            Box owner = box(action);
            if (!visible(action, root) || !owner.contains(bounds)) valid = false;
            if (!action.equals(node) && (!window.clear(owner) ||
                    inAppCopy && !clearCopyOwner(action, owner))) valid = false;
        }
        AccessibilityNodeInfo parent = node.getParent();
        Box anchor = box(parent);
        String parentId = resource(parent);
        StringBuilder structure = new StringBuilder(role.name()).append('/')
            .append(node.getClassName()).append('/').append(parentId);
        boolean complete = parent != null && visible(parent, root) &&
            parent.getChildCount() <= MAX_PEERS && !parent.isScrollable() &&
            !parentId.isEmpty() && !window.frame.window.same(anchor);
        if (parent != null) {
            structure.append('/').append(parent.getClassName()).append('/').append(parent.getChildCount());
            if (inAppCopy && parent.getChildCount() > MAX_PEERS) valid = false;
            for (int i = 0; i < Math.min(MAX_PEERS, parent.getChildCount()); ++i) {
                AccessibilityNodeInfo sibling = parent.getChild(i);
                if (sibling == null && inAppCopy) valid = false;
                if (sibling == null || !sibling.isVisibleToUser()) { complete = false; continue; }
                structure.append('/').append(resource(sibling)).append('@').append(sibling.getClassName());
                if (complete && !anchor.contains(box(sibling))) complete = false;
                if (blockedByPeer(node, bounds, sibling, inAppCopy)) valid = false;
            }
        }
        String shape = Integer.toHexString(structure.toString().hashCode());
        return new Live(window.frame, shape, resource(node), bounds, parentId, anchor, complete,
            valid, sameItem, window.clear(bounds));
    }

    boolean locate() {
        choice = calibration.policy.locate(initial.frame, this);
        if (choice.allowed()) return true;
        failure = choice.reason;
        record(false, failure, 0, 0);
        return false;
    }

    Sample dispatch(long budget) {
        if (choice == null || !choice.allowed()) return null;
        long validating = System.nanoTime();
        AccessibilityNodeInfo active = service.getRootInActiveWindow();
        boolean same = active != null && active.getWindowId() == initial.id &&
            initial.app.equals(string(active.getPackageName())) && label.refresh() &&
            verification.matches(active, label);
        Live fresh = same ? inspect(label, new ControlWindow(service, overlay, active, fixed, anchored), true) : null;
        long validated = System.nanoTime();
        long check = (validated - validating) / 1000L;
        long now = SystemClock.elapsedRealtime();
        boolean armed = choice.stillValid(fresh) && (role == Step.RESTORE ?
            request.restoreOnce(initial.id, now) :
            request.arm(role, now, budget, System.currentTimeMillis()) &&
                request.dispatchOnce(request.generation(), now));
        if (!armed) {
            if (fresh != null) Log.d("MediaDownloader", "Validation change role=" + role +
                " structure=" + !choice.live.structure.equals(fresh.structure) +
                " geometry=" + !choice.live.target.same(fresh.target) +
                " frame=" + !choice.live.frame.matches(fresh.frame) +
                " clear=" + fresh.clear + " identified=" + fresh.identified);
            failure = !same ? "media_changed" : request.expired(now) ? "timeout" : "changed_before_action";
            record(false, failure, check, 0);
            return null;
        }
        boolean sent;
        long dispatch = System.nanoTime();
        if (action != null) sent = action.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        else {
            Path path = new Path();
            path.moveTo(fresh.target.centerX(), fresh.target.centerY());
            sent = service.dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null);
        }
        long actionMicros = (System.nanoTime() - dispatch) / 1000L;
        if (!sent) failure = "action_failed";
        return record(sent, sent ? "dispatched" : failure, check, actionMicros);
    }

    private Sample record(boolean ok, String result, long validation, long dispatch) {
        long micros = Math.max(1L, (System.nanoTime() - started) / 1000L - dispatch);
        Sample sample = new Sample(calibration, choice, micros, role);
        if (!ok) sample.finish(request, "", false);
        String event = "source=" + request.source.app + " screen=" + request.source.screen +
            " role=" + role + " cold=" + calibration.cold + " attempted=" + choice.attempted +
            " method=" + (choice.allowed() ? choice.method : "NONE") +
            " variant=" + (choice.live == null ? "absent" : choice.live.structure) +
            " probes=" + choice.probes + " inspected=" + narrowVisits + " discovery=" + discovered +
            " fallback=" + choice.recovered + " reason=" + choice.reason + " result=" + result +
            " frameUs=" + frameMicros + " calibrationUs=" + calibrationMicros +
            " lookupUs=" + choice.lookupMicros + " validationUs=" + validation +
            " localUs=" + micros + " actionUs=" + dispatch;
        Log.i("MediaDownloader", "Target " + event);
        DiagnosticsStore.trace(service, "control.target", event);
        return ok ? sample : null;
    }
}
