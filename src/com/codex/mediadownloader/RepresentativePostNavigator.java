package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Bounded navigation from an explicit scan to one labeled visible media post. */
final class RepresentativePostNavigator {
    private RepresentativePostNavigator() { }

    /** Explicit calibration may skip a LIVE preview or a single unidentifiable For You post. */
    static AccessibilityNodeInfo tikTokFeedToAdvance(AccessibilityNodeInfo root, String pkg,
                                                      GenericShareDetector.Result result) {
        if (!SourceControlCatalog.TIKTOK.equals(pkg) || root == null ||
            !pkg.equals(String.valueOf(root.getPackageName()))) return null;
        AccessibilityNodeInfo post = uniqueVisible(root, pkg + ":id/view_rootview");
        if (post == null) return null;
        AccessibilityNodeInfo pager = post.getParent();
        if (pager == null || !pager.isVisibleToUser() || !pager.isScrollable() ||
            !(pkg + ":id/viewpager").equals(pager.getViewIdResourceName())) return null;
        Rect window = new Rect(), bounds = new Rect(), page = new Rect();
        root.getBoundsInScreen(window);
        pager.getBoundsInScreen(bounds);
        post.getBoundsInScreen(page);
        if (window.isEmpty() || !bounds.equals(page) || !window.contains(page) ||
            page.width() < window.width() * 3 / 4 ||
            page.height() < window.height() * 3 / 4) return null;
        if ("not_found".equals(result.status)) {
            AccessibilityNodeInfo tip = uniqueVisible(post, pkg + ":id/tv_live_tips");
            AccessibilityNodeInfo live = uniqueVisible(post, pkg + ":id/long_press_layout");
            if (tip == null || tip.getText() == null || tip.getText().length() == 0 ||
                live == null || !"LIVE".equals(String.valueOf(live.getContentDescription())))
                return null;
        } else {
            if (!"discovered".equals(result.status) || !result.missingRequiredPostKey() ||
                result.count != 1 || result.actionNodes.size() != 1 ||
                !page.contains(result.sampleBounds)) return null;
            AccessibilityNodeInfo action = result.actionNodes.get(0);
            for (int i = 0; i < 24 && action != null && !post.equals(action); i++)
                action = action.getParent();
            if (!post.equals(action)) return null;
        }
        List<AccessibilityNodeInfo> tabs = root.findAccessibilityNodeInfosByViewId("android:id/text1");
        if (tabs != null) for (AccessibilityNodeInfo tab : tabs) {
            if (tab != null && tab.isVisibleToUser() && tab.isSelected() &&
                "For You".equals(String.valueOf(tab.getText()))) return pager;
        }
        return null;
    }

    private static AccessibilityNodeInfo uniqueVisible(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
        AccessibilityNodeInfo found = null;
        if (matches != null) for (AccessibilityNodeInfo node : matches) {
            if (node == null || !node.isVisibleToUser()) continue;
            if (found != null) return null;
            found = node;
        }
        return found;
    }

    /** A previously open RedNote Share sheet can hide the post being scanned. */
    static AccessibilityNodeInfo redNoteShareClose(AccessibilityNodeInfo root,
                                                    String packageName) {
        if (root == null || !SourceControlCatalog.REDNOTE.equals(packageName) ||
            root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        List<AccessibilityNodeInfo> titles = root.findAccessibilityNodeInfosByViewId(
            packageName + ":id/shareTitle");
        List<AccessibilityNodeInfo> closes = root.findAccessibilityNodeInfosByViewId(
            packageName + ":id/cancel");
        if (titles == null || closes == null) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        for (AccessibilityNodeInfo title : titles) {
            if (title == null || !title.isVisibleToUser()) continue;
            Rect heading = new Rect();
            title.getBoundsInScreen(heading);
            if (heading.isEmpty() || !Rect.intersects(window, heading)) continue;
            for (AccessibilityNodeInfo close : closes) {
                if (close == null || !close.isVisibleToUser() ||
                    !close.isClickable()) continue;
                Rect button = new Rect();
                close.getBoundsInScreen(button);
                if (!button.isEmpty() && button.top <= heading.bottom &&
                    button.bottom >= heading.top && button.right <= window.right &&
                    button.left >= window.left) return close;
            }
        }
        return null;
    }

    /** Reddit can reopen on a profile or inbox instead of its post feed. */
    static AccessibilityNodeInfo redditHomeTab(AccessibilityNodeInfo root,
                                                String packageName) {
        if (root == null || !"com.reddit.frontpage".equals(packageName) ||
            root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        AccessibilityNodeInfo[] home = new AccessibilityNodeInfo[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (home[0] != null || !node.isVisibleToUser() ||
                node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName()) ||
                !"bottom_nav_button_label".equals(node.getViewIdResourceName()) ||
                node.getText() == null || !"Home".contentEquals(node.getText())) return;
            AccessibilityNodeInfo button = node.getParent();
            AccessibilityNodeInfo nav = button == null ? null : button.getParent();
            if (button == null || nav == null ||
                !"bottom_nav_button".equals(button.getViewIdResourceName()) ||
                !"bottom_nav".equals(nav.getViewIdResourceName()) ||
                !button.isVisibleToUser() || !button.isClickable()) return;
            Rect bounds = new Rect();
            button.getBoundsInScreen(bounds);
            if (!bounds.isEmpty() && bounds.left >= window.left &&
                bounds.right <= window.right && bounds.top >=
                    window.top + window.height() * 3 / 4 &&
                bounds.bottom <= window.bottom) home[0] = button;
        });
        return complete ? home[0] : null;
    }

    static AccessibilityNodeInfo find(AccessibilityNodeInfo root, String packageName) {
        if (root == null || root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        if (!SourceControlCatalog.REDNOTE.equals(packageName))
            return SourceControlCatalog.supports(packageName) ? null :
                labeledVideoCard(root, packageName);
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        AccessibilityNodeInfo[] home = new AccessibilityNodeInfo[1];
        AccessibilityNodeInfo[] card = new AccessibilityNodeInfo[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (!node.isVisibleToUser() || node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName())) return;
            String id = node.getViewIdResourceName();
            if ((packageName + ":id/index_home").equals(id)) home[0] = node;
            if (card[0] != null || !(packageName + ":id/card_view").equals(id) ||
                !node.isClickable()) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() > window.width() / 4 &&
                bounds.height() > window.height() / 6 &&
                bounds.left >= window.left && bounds.right <= window.right &&
                bounds.top >= window.top && bounds.bottom <= window.bottom)
                card[0] = node;
        });
        return complete && home[0] != null ? card[0] : null;
    }

    private static AccessibilityNodeInfo labeledVideoCard(AccessibilityNodeInfo root,
                                                           String packageName) {
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        AccessibilityNodeInfo[] first = new AccessibilityNodeInfo[1];
        int[] top = {Integer.MAX_VALUE};
        boolean[] ambiguous = new boolean[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName())) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (!RepresentativeVideoCardPolicy.eligible(
                node.getContentDescription() == null ? "" :
                    node.getContentDescription().toString(), node.isVisibleToUser(),
                node.isClickable(), bounds.left, bounds.top, bounds.right,
                bounds.bottom, window.left, window.top, window.right,
                window.bottom)) return;
            if (bounds.top < top[0]) {
                first[0] = node;
                top[0] = bounds.top;
                ambiguous[0] = false;
            } else if (bounds.top == top[0] && !node.equals(first[0])) {
                ambiguous[0] = true;
            }
        });
        return complete && !ambiguous[0] ? first[0] : null;
    }

    /** Reveal a row only in the feed explicitly declared by its profile. */
    static Rect profileFeedToReveal(AccessibilityNodeInfo root, String packageName) {
        ControlProfile rules = SourceControlCatalog.profile(packageName);
        if (root == null || rules == null || rules.feedId.isEmpty() ||
            root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        Rect[] feed = new Rect[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (feed[0] != null || !node.isVisibleToUser() ||
                node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName()) ||
                !rules.feedId.equals(node.getViewIdResourceName()) ||
                !node.isScrollable()) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() >= window.width() * 3 / 4 &&
                bounds.height() >= window.height() / 2 &&
                Rect.intersects(window, bounds)) feed[0] = bounds;
        });
        return complete ? feed[0] : null;
    }

    /** Threads' visible Home feed can reveal a fully keyed post after a partial row. */
    static Rect threadsFeedToReveal(AccessibilityNodeInfo root, String packageName) {
        if (root == null || !"com.instagram.barcelona".equals(packageName) ||
            root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        Rect[] feed = new Rect[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (feed[0] != null || !node.isVisibleToUser() ||
                node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName()) ||
                !"IgLazyColumn".equals(node.getViewIdResourceName()) ||
                !node.isScrollable()) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() >= window.width() * 3 / 4 &&
                bounds.height() >= window.height() / 2 &&
                Rect.intersects(window, bounds)) feed[0] = bounds;
        });
        return complete ? feed[0] : null;
    }

    /** A tall Instagram Home post may place its Share row below the viewport. */
    static Rect instagramFeedToReveal(AccessibilityNodeInfo root, String packageName) {
        if (root == null || !SourceControlCatalog.INSTAGRAM.equals(packageName) ||
            root.getPackageName() == null ||
            !packageName.contentEquals(root.getPackageName())) return null;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        boolean[] homeAnchor = { false };
        boolean[] homeList = { false };
        Rect[] media = new Rect[1];
        Rect[] feedList = new Rect[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (!node.isVisibleToUser() || node.getPackageName() == null ||
                !packageName.contentEquals(node.getPackageName())) return;
            String id = node.getViewIdResourceName();
            if ((packageName + ":id/action_bar_title_view").equals(id)) homeAnchor[0] = true;
            if (InstagramFeedSharePolicy.isHomeListId(id)) homeList[0] = true;
            if ("android:id/list".equals(id) && node.isScrollable()) {
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                if (bounds.width() >= window.width() * 3 / 4 &&
                    bounds.height() >= window.height() / 2) feedList[0] = bounds;
            }
            if (media[0] != null ||
                !InstagramFeedSharePolicy.isHomeMediaGroupId(id)) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() >= window.width() * 3 / 4 &&
                bounds.height() >= window.height() / 3 &&
                Rect.intersects(window, bounds)) media[0] = bounds;
        });
        boolean homeFeed = homeAnchor[0] ||
            (feedList[0] != null && (homeList[0] || media[0] != null));
        return complete && homeFeed ?
            (media[0] != null ? media[0] : feedList[0]) : null;
    }
}
