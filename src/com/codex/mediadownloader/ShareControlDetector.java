package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/** Bounded, screenshot-free lookup of the control on the current source screen. */
final class ShareControlDetector {
    static final class Match {
        final AccessibilityNodeInfo node;
        final String viewId;
        final ShareControlPolicy.Screen screen;

        Match(AccessibilityNodeInfo node, String viewId, ShareControlPolicy.Screen screen) {
            this.node = node;
            this.viewId = viewId;
            this.screen = screen;
        }
    }

    private final ShareControlProfiles profiles;
    private final ControlScanStore scanStore;
    private final ShareActionChooser actionChooser = new ShareActionChooser();
    private int visited;
    private int bestScore;
    private AccessibilityNodeInfo best;
    private String bestId;
    private Rect bestBounds;
    private boolean ambiguous;
    private String lastDecision = "not_run";

    ShareControlDetector(ShareControlProfiles profiles, ControlScanStore scanStore) {
        this.profiles = profiles;
        this.scanStore = scanStore;
    }

    Match find(AccessibilityNodeInfo root, String sourcePackage,
               ShareControlPolicy.Screen screen) {
        return scan(root, sourcePackage, screen, true);
    }

    Match findFixed(AccessibilityNodeInfo root, String sourcePackage,
                    ShareControlPolicy.Screen screen) {
        if (!ShareControlPolicy.hasFixedSharePosition(screen))
            return find(root, sourcePackage, screen);
        String preferredId = profiles.preferredId(sourcePackage, screen);
        if (!preferredId.isEmpty()) {
            Match direct = findById(root, sourcePackage, screen, preferredId);
            if (direct != null) return direct;
            if (lastDecision.startsWith("fixed_hint_competing") ||
                lastDecision.startsWith("fixed_hint_incomplete")) return null;
        }
        // A failed or missing per-screen hint gets one semantic scan. Do not use a
        // scan hint from another screen to rank this fixed post's Share control.
        return scan(root, sourcePackage, screen, false);
    }

    private Match findById(AccessibilityNodeInfo root, String sourcePackage,
                           ShareControlPolicy.Screen screen, String preferredId) {
        lastDecision = "fixed_hint_not_found";
        if (root == null || root.getPackageName() == null ||
            !sourcePackage.contentEquals(root.getPackageName())) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        if (window.isEmpty()) return null;
        java.util.List<AccessibilityNodeInfo> nodes =
            root.findAccessibilityNodeInfosByViewId(preferredId);
        if (nodes == null || nodes.isEmpty()) return null;
        AccessibilityNodeInfo chosen = null;
        AccessibilityNodeInfo chosenAction = null;
        for (AccessibilityNodeInfo node : nodes) {
            if (node == null || !node.isVisibleToUser() || node.getPackageName() == null ||
                !sourcePackage.contentEquals(node.getPackageName())) continue;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            ShareControlPolicy.Candidate candidate = new ShareControlPolicy.Candidate(
                screen == ShareControlPolicy.Screen.COPY_LINK ? string(node.getContentDescription()) :
                    ShareButton.description(node), string(node.getText()),
                node.getViewIdResourceName(), string(node.getClassName()),
                bounds.left, bounds.top, bounds.right, bounds.bottom, true,
                node.isClickable() || node.getActionList().contains(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
            if (ShareControlPolicy.score(screen, candidate, window.left, window.top,
                    window.right, window.bottom, preferredId) == 0) continue;
            AccessibilityNodeInfo action = actionableNode(node, bounds, window, screen);
            if (action == null) continue;
            if (chosenAction != null && !chosenAction.equals(action)) {
                lastDecision = "fixed_hint_ambiguous";
                return null;
            }
            chosen = node;
            chosenAction = action;
        }
        if (chosen == null) return null;
        // The ID lookup identifies a likely control quickly, but a different live
        // Share action may use another ID. Check the complete visible tree before
        // trusting the hint; a partial tree cannot prove that it is the only one.
        ShareActionChooser liveActions = new ShareActionChooser();
        liveActions.offer(chosenAction);
        final int[] inspected = {0};
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            inspected[0]++;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            ShareControlPolicy.Candidate candidate = new ShareControlPolicy.Candidate(
                screen == ShareControlPolicy.Screen.COPY_LINK ? string(node.getContentDescription()) :
                    ShareButton.description(node), string(node.getText()),
                node.getViewIdResourceName(), string(node.getClassName()),
                bounds.left, bounds.top, bounds.right, bounds.bottom, true,
                node.isClickable() || node.getActionList().contains(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
            if (ShareControlPolicy.score(screen, candidate, window.left, window.top,
                    window.right, window.bottom, "") == 0) return;
            AccessibilityNodeInfo action = actionableNode(node, bounds, window, screen);
            liveActions.offer(action);
        });
        if (!complete) {
            lastDecision = "fixed_hint_incomplete visited=" + inspected[0];
            return null;
        }
        if (!liveActions.usable()) {
            lastDecision = "fixed_hint_competing visited=" + inspected[0];
            return null;
        }
        lastDecision = "fixed_hint id=" + preferredId + " visited=" + inspected[0];
        return new Match(chosen, preferredId, screen);
    }

    private Match scan(AccessibilityNodeInfo root, String sourcePackage,
                       ShareControlPolicy.Screen screen, boolean allowScanHint) {
        if (root == null || root.getPackageName() == null ||
            !sourcePackage.contentEquals(root.getPackageName())) {
            lastDecision = "wrong_window";
            return null;
        }
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        if (window.isEmpty()) {
            lastDecision = "empty_window";
            return null;
        }
        String profileId = profiles.preferredId(sourcePackage, screen);
        final java.util.List<String> preferredIds = !profileId.isEmpty() ?
            java.util.Collections.singletonList(profileId) : allowScanHint ?
            scanStore.verifiedViewIds(sourcePackage) : java.util.Collections.emptyList();
        String hintSource = !profileId.isEmpty() ? "capture" :
            preferredIds.isEmpty() ? "none" : "scan";
        visited = 0;
        bestScore = 0;
        best = null;
        bestId = "";
        bestBounds = null;
        ambiguous = false;
        actionChooser.reset();
        boolean complete = VisibleNodeWalker.walk(root,
            node -> visit(node, screen, window, preferredIds));
        lastDecision = "hint=" + hintSource + " visited=" + visited + " score=" + bestScore +
            " ambiguous=" + (ambiguous || actionChooser.competing()) +
            " rootVisible=" + root.isVisibleToUser() +
            " complete=" + complete + " window=" + window.toShortString();
        // A partial tree can omit a competing Share control. Never act on it.
        if (!complete || ambiguous || best == null ||
            screen != ShareControlPolicy.Screen.COPY_LINK && !actionChooser.usable()) return null;
        return new Match(best, bestId, screen);
    }

    String lastDecision() { return lastDecision; }

    private void visit(AccessibilityNodeInfo node, ShareControlPolicy.Screen screen,
                       Rect window, java.util.List<String> preferredIds) {
        visited++;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        ShareControlPolicy.Candidate candidate = new ShareControlPolicy.Candidate(
            screen == ShareControlPolicy.Screen.COPY_LINK ? string(node.getContentDescription()) :
                    ShareButton.description(node), string(node.getText()),
            node.getViewIdResourceName(), string(node.getClassName()),
            bounds.left, bounds.top, bounds.right, bounds.bottom, true,
            node.isClickable() || node.getActionList().contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
        int score = ShareControlPolicy.score(screen, candidate, window.left, window.top,
            window.right, window.bottom,
            preferredIds.contains(candidate.viewId) ? candidate.viewId : "");
        if (score == 0) return;
        Rect targetBounds = bounds;
        if (screen != ShareControlPolicy.Screen.COPY_LINK) {
            AccessibilityNodeInfo action = actionableNode(node, bounds, window, screen);
            if (action == null) return;
            targetBounds = new Rect();
            action.getBoundsInScreen(targetBounds);
            actionChooser.offer(action);
        }
        if (score > bestScore) {
            best = node;
            bestId = candidate.viewId;
            bestBounds = new Rect(targetBounds);
            bestScore = score;
            ambiguous = false;
        } else if (score > 0 && score == bestScore && bestBounds != null &&
                   !bestBounds.equals(targetBounds)) {
            ambiguous = true;
        }
    }

    private static AccessibilityNodeInfo actionableNode(AccessibilityNodeInfo node,
                                         Rect candidate, Rect window,
                                         ShareControlPolicy.Screen screen) {
        String sourcePackage = string(node.getPackageName());
        AccessibilityNodeInfo chosen = null;
        Rect chosenBounds = null;
        for (int depth = 0; node != null && depth < 5; depth++, node = node.getParent()) {
            if (!sourcePackage.equals(string(node.getPackageName())) ||
                !node.isVisibleToUser()) return chosen;
            if (!node.isClickable() && !node.getActionList().contains(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)) continue;
            Rect action = new Rect();
            node.getBoundsInScreen(action);
            if (!GenericSharePolicy.actionContainsCandidate(
                candidate.left, candidate.top, candidate.right, candidate.bottom,
                action.left, action.top, action.right, action.bottom,
                window.width(), window.height())) continue;
            if (chosen == null) {
                chosen = node;
                chosenBounds = action;
                continue;
            }
            ShareControlPolicy.Candidate parent = new ShareControlPolicy.Candidate(
                screen == ShareControlPolicy.Screen.COPY_LINK ? string(node.getContentDescription()) :
                    ShareButton.description(node), string(node.getText()),
                string(node.getViewIdResourceName()), string(node.getClassName()),
                action.left, action.top, action.right, action.bottom, true, true);
            int parentScore = ShareControlPolicy.score(screen, parent, window.left,
                window.top, window.right, window.bottom, "");
            if (ShareActionHierarchyPolicy.useParent(chosenBounds.left, chosenBounds.top,
                chosenBounds.right, chosenBounds.bottom, action.left, action.top,
                action.right, action.bottom, parentScore)) {
                chosen = node;
                chosenBounds = action;
            }
        }
        return chosen;
    }

    private static String string(CharSequence value) {
        return value == null ? "" : value.toString();
    }

}
