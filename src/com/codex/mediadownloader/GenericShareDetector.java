package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** One bounded read of a visible app window; it never clicks or captures pixels. */
final class GenericShareDetector {
    static final class Result {
        final String status;
        final int count;
        final String selectorKind;
        final String selector;
        final Rect sampleBounds;
        final List<Rect> candidateBounds;
        final List<AccessibilityNodeInfo> actionNodes;
        final List<String> postKeys;
        final List<String> selectorKeys;
        final boolean requiresPostKey;
        int unverifiedCount;
        boolean allActionsLabeled;

        Result(String status, int count, String selectorKind, String selector, Rect sampleBounds) {
            this(status, count, selectorKind, selector, sampleBounds,
                new ArrayList<>(), new ArrayList<>());
        }

        Result(String status, int count, String selectorKind, String selector,
               Rect sampleBounds, List<Rect> candidateBounds,
               List<AccessibilityNodeInfo> actionNodes) {
            this(status, count, selectorKind, selector, sampleBounds,
                candidateBounds, actionNodes, new ArrayList<>());
        }

        Result(String status, int count, String selectorKind, String selector,
               Rect sampleBounds, List<Rect> candidateBounds,
               List<AccessibilityNodeInfo> actionNodes, List<String> postKeys) {
            this(status, count, selectorKind, selector, sampleBounds,
                candidateBounds, actionNodes, postKeys, new ArrayList<>());
        }

        Result(String status, int count, String selectorKind, String selector,
               Rect sampleBounds, List<Rect> candidateBounds,
               List<AccessibilityNodeInfo> actionNodes, List<String> postKeys,
               List<String> selectorKeys) {
            this(status, count, selectorKind, selector, sampleBounds,
                candidateBounds, actionNodes, postKeys, selectorKeys, false);
        }

        Result(String status, int count, String selectorKind, String selector,
               Rect sampleBounds, List<Rect> candidateBounds,
               List<AccessibilityNodeInfo> actionNodes, List<String> postKeys,
               List<String> selectorKeys, boolean requiresPostKey) {
            this.status = status;
            this.count = count;
            this.selectorKind = selectorKind;
            this.selector = selector;
            this.sampleBounds = sampleBounds;
            this.candidateBounds = candidateBounds;
            this.actionNodes = actionNodes;
            this.postKeys = postKeys;
            this.selectorKeys = selectorKeys;
            this.requiresPostKey = requiresPostKey;
        }

        Result evidence() {
            Result snapshot = new Result(status, count, selectorKind, selector, new Rect(sampleBounds),
                new ArrayList<>(candidateBounds), new ArrayList<>(), new ArrayList<>(postKeys),
                new ArrayList<>(selectorKeys), requiresPostKey);
            snapshot.unverifiedCount = unverifiedCount;
            snapshot.allActionsLabeled = allActionsLabeled;
            return snapshot;
        }

        boolean missingRequiredPostKey() {
            return requiresPostKey &&
                !ShareScanTargets.completePostKeys(postKeys, count);
        }

        Rect currentPostSlot(Result current, int index) {
            if (!"footer_slot".equals(selectorKind) || current == null ||
                !"footer_slot".equals(current.selectorKind) ||
                index < 0 || index >= postKeys.size()) return null;
            String key = postKeys.get(index);
            if (key.isEmpty() || current.postKeys.size() != current.candidateBounds.size())
                return null;
            int match = current.postKeys.indexOf(key);
            return match < 0 || current.postKeys.lastIndexOf(key) != match ? null :
                current.candidateBounds.get(match);
        }

        AccessibilityNodeInfo actionAt(Rect bounds) {
            for (int i = 0; i < candidateBounds.size(); i++)
                if (candidateBounds.get(i).equals(bounds)) return actionNodes.get(i);
            return null;
        }

        AccessibilityNodeInfo actionForPost(Result original, int index) {
            if (original == null || index < 0 ||
                index >= original.postKeys.size() ||
                index >= original.selectorKeys.size() ||
                postKeys.size() != actionNodes.size() ||
                selectorKeys.size() != actionNodes.size()) return null;
            String post = original.postKeys.get(index);
            String selector = original.selectorKeys.get(index);
            if (post.isEmpty() || selector.isEmpty()) return null;
            AccessibilityNodeInfo match = null;
            for (int i = 0; i < actionNodes.size(); i++) {
                if (!post.equals(postKeys.get(i)) ||
                    !selector.equals(selectorKeys.get(i))) continue;
                if (match != null) return null;
                match = actionNodes.get(i);
            }
            return match;
        }

        boolean sameTargets(Result other) {
            if (other == null || !"discovered".equals(other.status) ||
                count != other.count || !selectorKind.equals(other.selectorKind) ||
                !selector.equals(other.selector) ||
                unverifiedCount != other.unverifiedCount ||
                allActionsLabeled != other.allActionsLabeled ||
                requiresPostKey != other.requiresPostKey ||
                candidateBounds.size() != other.candidateBounds.size()) return false;
            if (missingRequiredPostKey() || other.missingRequiredPostKey()) return false;
            if (("id".equals(selectorKind) &&
                "feed_post_ufi_share_button".equals(selector)) ||
                requiresPostKey ||
                hasPostKey(postKeys) || hasPostKey(other.postKeys)) {
                ArrayList<ShareScanTargets.Box> before = new ArrayList<>();
                ArrayList<ShareScanTargets.Box> after = new ArrayList<>();
                for (Rect bounds : candidateBounds)
                    before.add(new ShareScanTargets.Box(bounds.left, bounds.top,
                        bounds.right, bounds.bottom));
                for (Rect bounds : other.candidateBounds)
                    after.add(new ShareScanTargets.Box(bounds.left, bounds.top,
                        bounds.right, bounds.bottom));
                return ShareScanTargets.samePostActions(before, selectorKeys, postKeys,
                    after, other.selectorKeys, other.postKeys);
            }
            if (!selectorKeys.isEmpty() || !other.selectorKeys.isEmpty()) {
                ArrayList<String> before = new ArrayList<>();
                ArrayList<String> after = new ArrayList<>();
                for (Rect bounds : candidateBounds) before.add(bounds.toShortString());
                for (Rect bounds : other.candidateBounds) after.add(bounds.toShortString());
                return ShareScanTargets.same(before, selectorKeys, after,
                    other.selectorKeys);
            }
            for (Rect bounds : candidateBounds)
                if (!other.candidateBounds.contains(bounds)) return false;
            return true;
        }

        private static boolean hasPostKey(List<String> keys) {
            for (String key : keys) if (key != null && !key.isEmpty()) return true;
            return false;
        }
    }

    private static final class Candidate {
        final String id, description, text;
        final Rect bounds;
        final AccessibilityNodeInfo actionNode;
        String postKey;
        Candidate(AccessibilityNodeInfo node, Rect bounds,
                  AccessibilityNodeInfo actionNode, String postKey) {
            id = string(node.getViewIdResourceName());
            description = string(node.getContentDescription());
            text = string(node.getText());
            this.bounds = new Rect(bounds);
            this.actionNode = actionNode;
            this.postKey = postKey;
        }
    }

    private final ArrayList<Candidate> candidates = new ArrayList<>();
    private final ArrayList<Rect> redditFooterSlots = new ArrayList<>();
    private final ArrayList<String> redditPostKeys = new ArrayList<>();
    private final ArrayList<Rect> instagramMedia = new ArrayList<>();
    private final ArrayList<Rect> promptContainers = new ArrayList<>();
    private final ArrayList<Rect> promptActions = new ArrayList<>();
    private final ArrayList<Rect> promptText = new ArrayList<>();
    private final HashSet<AccessibilityNodeInfo> seenActions = new HashSet<>();
    private final HashSet<AccessibilityNodeInfo> labeledActions = new HashSet<>();
    private boolean modalObscuresContent;
    private boolean accessibleContent;
    private boolean instagramHome;
    private boolean instagramReel;
    private boolean tikTokFeed;
    private boolean redNoteDetail;
    private boolean redNoteVideoFeed;

    Result scan(AccessibilityNodeInfo root) {
        try { return inspect(root); }
        finally {
            candidates.clear();
            seenActions.clear();
            labeledActions.clear();
        }
    }

    private Result inspect(AccessibilityNodeInfo root) {
        if (root == null) return new Result("unavailable", 0, "", "", new Rect());
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        candidates.clear();
        redditFooterSlots.clear();
        redditPostKeys.clear();
        instagramMedia.clear();
        promptContainers.clear();
        promptActions.clear();
        promptText.clear();
        seenActions.clear();
        labeledActions.clear();
        modalObscuresContent = false;
        accessibleContent = false;
        instagramHome = false;
        instagramReel = false;
        tikTokFeed = false;
        redNoteDetail = false;
        redNoteVideoFeed = false;
        boolean complete = VisibleNodeWalker.walk(root, node -> visit(node, window));
        if (!complete) return new Result("too_complex", 0, "", "", new Rect());
        // A recommendation between Home posts can expose a generic Share that
        // opens another app. Require the real post row even without a title bar.
        if (!instagramReel && !instagramMedia.isEmpty()) instagramHome = true;
        if (instagramHome) candidates.removeIf(candidate -> {
            for (Rect media : instagramMedia)
                if (InstagramFeedSharePolicy.matchesMediaColumn(InstagramFeedSharePolicy.postAction(
                        candidate.id, candidate.description, candidate.text),
                    candidate.bounds.centerX(), candidate.bounds.top,
                    window.top, window.bottom, media.left, media.top,
                    media.right, media.bottom)) return false;
            return true;
        });
        if (instagramHome) for (Candidate candidate : candidates)
            if ("com.instagram.android".equals(
                    string(candidate.actionNode.getPackageName())))
                candidate.postKey = InstagramFeedPostIdentity.visiblePostKey(
                    root, candidate.actionNode);
        if (instagramReel) {
            String postKey = InstagramReelPostIdentity.read(root).clue();
            for (Candidate candidate : candidates)
                if ("com.instagram.android".equals(
                        string(candidate.actionNode.getPackageName())) &&
                    string(candidate.actionNode.getViewIdResourceName()).endsWith(
                        ":id/direct_share_button"))
                    candidate.postKey = postKey;
        }
        if (redNoteDetail) {
            String postKey = RedNotePostIdentity.visibleTitleAndAccount(root);
            for (Candidate candidate : candidates)
                if (SourceControlCatalog.REDNOTE.equals(
                        string(candidate.actionNode.getPackageName())))
                    candidate.postKey = postKey;
        } else if (redNoteVideoFeed) {
            String postKey = RedNotePostIdentity.visibleVideoCreatorCaption(root);
            for (Candidate candidate : candidates)
                if (SourceControlCatalog.REDNOTE.equals(
                        string(candidate.actionNode.getPackageName())) &&
                    candidate.id.endsWith(":id/navBarShareBtn"))
                    candidate.postKey = postKey;
        }
        HashSet<String> actionBounds = new HashSet<>();
        for (Candidate candidate : candidates)
            if (!actionBounds.add(candidate.bounds.toShortString()))
                return new Result("ambiguous", candidates.size(), "", "", candidate.bounds);
        if (candidates.isEmpty()) {
            if (!redditFooterSlots.isEmpty()) {
                ArrayList<AccessibilityNodeInfo> actions = new ArrayList<>();
                ArrayList<String> selectors = new ArrayList<>();
                for (int i = 0; i < redditFooterSlots.size(); i++) {
                    actions.add(null);
                    selectors.add("footer_slot:post_footer:last");
                }
                if (ShareScanTargets.hasDuplicatePostAction(redditPostKeys, selectors))
                    return new Result("ambiguous", redditFooterSlots.size(), "", "",
                        redditFooterSlots.get(0));
                return new Result("discovered", redditFooterSlots.size(), "footer_slot",
                    "post_footer:last", redditFooterSlots.get(0),
                    new ArrayList<>(redditFooterSlots), actions,
                    new ArrayList<>(redditPostKeys), selectors);
            }
            return new Result(modalObscuresContent || centeredPrompt(window) ?
                "obscured" : accessibleContent ? "not_found" : "not_visible",
                0, "", "", new Rect());
        }
        int unverifiedCount = 0;
        if (SourceControlCatalog.feedScanLimit(string(root.getPackageName())) > 0) {
            int keyed = 0;
            for (Candidate candidate : candidates)
                if (!candidate.postKey.isEmpty()) keyed++;
            if (keyed > 0 && keyed < candidates.size()) {
                // A clipped post can expose Share without its identifying text.
                // Check only the complete posts and report the skipped actions.
                unverifiedCount = candidates.size() - keyed;
                candidates.removeIf(candidate -> candidate.postKey.isEmpty());
            }
        }
        String commonId = candidates.get(0).id;
        String commonLabel = label(candidates.get(0));
        for (Candidate candidate : candidates) {
            if (!commonId.equals(candidate.id)) commonId = "";
            if (!commonLabel.equals(label(candidate))) commonLabel = "";
        }
        Candidate first = candidates.get(0);
        ArrayList<Rect> bounds = new ArrayList<>();
        ArrayList<AccessibilityNodeInfo> actions = new ArrayList<>();
        ArrayList<String> posts = new ArrayList<>();
        ArrayList<String> selectors = new ArrayList<>();
        for (Candidate candidate : candidates) {
            bounds.add(candidate.bounds);
            actions.add(candidate.actionNode);
            posts.add(candidate.postKey);
            String key = ShareScanTargets.key(candidate.id, label(candidate));
            if (key.isEmpty()) return new Result("ambiguous", candidates.size(),
                "", "", first.bounds);
            selectors.add(key);
        }
        if (ShareScanTargets.hasDuplicatePostAction(posts, selectors))
            return new Result("ambiguous", candidates.size(), "", "", first.bounds);
        boolean fixedRedNoteVideoShare = redNoteVideoFeed &&
            ShareScanTargets.singleRedNoteVideoToolbar(candidates.size(),
                first.id, label(first));
        boolean requiresPostKey = instagramHome || instagramReel ||
            tikTokFeed || redNoteDetail ||
            (redNoteVideoFeed && !fixedRedNoteVideoShare) ||
            SourceControlCatalog.feedScanLimit(string(root.getPackageName())) > 0 ||
            "com.instagram.barcelona".equals(string(root.getPackageName()));
        if (!commonId.isEmpty())
            return withUnverifiedCount(new Result("discovered", candidates.size(), "id", commonId,
                first.bounds, bounds, actions, posts, selectors, requiresPostKey), unverifiedCount);
        if (!commonLabel.isEmpty())
            return withUnverifiedCount(new Result("discovered", candidates.size(), "label", commonLabel,
                first.bounds, bounds, actions, posts, selectors, requiresPostKey), unverifiedCount);
        return withUnverifiedCount(new Result("discovered", candidates.size(), "mixed", "",
            first.bounds, bounds, actions, posts, selectors, requiresPostKey), unverifiedCount);
    }

    private Result withUnverifiedCount(Result result, int count) {
        result.unverifiedCount = count;
        result.allActionsLabeled = result.count > 0 &&
            result.actionNodes.size() == result.count && labeledActions.containsAll(result.actionNodes);
        return result;
    }

    /** The calibration scan and the live request use the same role definition. */
    static boolean accepts(ControlProfile profile, AccessibilityNodeInfo node) {
        return profile != null && node != null && !node.isEditable() && !node.isPassword() &&
            profile.app.equals(string(node.getPackageName())) &&
            profile.share(ShareButton.description(node), string(node.getText()), string(node.getViewIdResourceName()));
    }

    private void visit(AccessibilityNodeInfo node, Rect window) {
        if (redditFooterSlots.size() < 5 &&
            "com.reddit.frontpage".equals(string(node.getPackageName())) &&
            "post_footer".equals(string(node.getViewIdResourceName()))) {
            Rect slot = RedditFooterSharePolicy.liveShareSlot(node, window);
            String postKey = slot == null ? "" : RedditFooterSharePolicy.postKey(node);
            if (slot != null && !postKey.isEmpty()) {
                redditFooterSlots.add(slot);
                redditPostKeys.add(postKey);
            }
        }
        if ("android:id/parentPanel".equals(string(node.getViewIdResourceName())) ||
            "android:id/alertTitle".equals(string(node.getViewIdResourceName())))
            modalObscuresContent = true;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (node.isVisibleToUser() && !bounds.isEmpty()) {
            if (!string(node.getText()).isEmpty() ||
                !string(node.getContentDescription()).isEmpty() ||
                node.isClickable() || node.isScrollable() ||
                node.getActionList().contains(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK))
                accessibleContent = true;
            if (!node.isClickable() && node.getChildCount() >= 2)
                promptContainers.add(new Rect(bounds));
            if (node.isClickable()) promptActions.add(new Rect(bounds));
            if (!string(node.getText()).isEmpty()) promptText.add(new Rect(bounds));
        }
        if ("com.instagram.android".equals(string(node.getPackageName())) &&
            node.isVisibleToUser()) {
            String id = string(node.getViewIdResourceName());
            if (InstagramFeedSharePolicy.isHomeListId(id) ||
                "com.instagram.android:id/action_bar_title_view".equals(id) ||
                "com.instagram.android:id/row_feed_button_share".equals(id))
                instagramHome = true;
            if (InstagramReelView.isAnchorId(id))
                instagramReel = true;
            if (InstagramFeedSharePolicy.isHomeMediaGroupId(id))
                instagramMedia.add(new Rect(bounds));
        }
        if (SourceControlCatalog.REDNOTE.equals(string(node.getPackageName())) &&
            "com.xingin.xhs:id/noteDetailRoot".equals(
                string(node.getViewIdResourceName())) && node.isVisibleToUser())
            redNoteDetail = true;
        if (SourceControlCatalog.REDNOTE.equals(string(node.getPackageName())) &&
            "com.xingin.xhs:id/matrix_video_feed_note_detail_list".equals(
                string(node.getViewIdResourceName())) && node.isVisibleToUser())
            redNoteVideoFeed = true;
        if (SourceControlCatalog.TIKTOK.equals(string(node.getPackageName())) &&
            string(node.getViewIdResourceName()).endsWith(":id/viewpager") &&
            node.isVisibleToUser())
            tikTokFeed = true;
        String id = string(node.getViewIdResourceName());
        String description = ShareButton.description(node);
        String text = string(node.getText());
        int score = GenericSharePolicy.score(description,
            text, id,
            bounds.left, bounds.top, bounds.right, bounds.bottom,
            window.left, window.top, window.right, window.bottom);
        ControlProfile rules = SourceControlCatalog.profile(string(node.getPackageName()));
        if (rules != null) {
            // The profile supplies the label vocabulary. Retain the common
            // geometry checks even for labels absent from the default vocabulary.
            score = accepts(rules, node) && GenericSharePolicy.validBounds(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                window.left, window.top, window.right, window.bottom) ? 50 : 0;
        }
        if (score == 0 && SourceControlCatalog.REDNOTE.equals(
                string(node.getPackageName())) &&
            id.endsWith(":id/moreOperateIV")) {
            // RedNote's current post Share glyph is unlabeled. Reuse its live
            // source rule; the scan still requires a Copy link sheet to verify it.
            ShareControlPolicy.Candidate postControl =
                new ShareControlPolicy.Candidate(description, text, id,
                    string(node.getClassName()), bounds.left, bounds.top,
                    bounds.right, bounds.bottom, node.isVisibleToUser(),
                    node.isClickable());
            score = ShareControlPolicy.score(ShareControlPolicy.Screen.REDNOTE_POST,
                postControl, window.left, window.top, window.right, window.bottom, "");
        }
        AccessibilityNodeInfo action = score > 0 ? localClickAction(node, bounds, window) : null;
        if (action != null) {
            // A nested label can appear after its clickable parent in traversal order.
            if (rules != null || GenericSharePolicy.labelScore(description) > 0 ||
                GenericSharePolicy.labelScore(text) > 0) labeledActions.add(action);
            Rect actionBounds = new Rect();
            action.getBoundsInScreen(actionBounds);
            if (seenActions.add(action)) {
                // Keep a child's label when its clickable parent is unlabeled,
                // but identify the target by the control that will be clicked.
                AccessibilityNodeInfo selectorNode = semanticScore(action, actionBounds,
                    window) > 0 ? action : node;
                String postKey = threadsPostKey(node, actionBounds);
                if (postKey.isEmpty() && SourceControlCatalog.TIKTOK.equals(
                        string(action.getPackageName())))
                    postKey = TikTokFeedPostIdentity.visibleCreatorCaption(action);
                if (postKey.isEmpty() && rules != null && !rules.feedId.isEmpty() &&
                    rules.app.equals(string(action.getPackageName())))
                    postKey = FeedPostIdentity.visiblePostKey(action);
                candidates.add(new Candidate(selectorNode, actionBounds, action, postKey));
            }
        }
    }

    private static String threadsPostKey(AccessibilityNodeInfo share, Rect shareBounds) {
        if (!"com.instagram.barcelona".equals(string(share.getPackageName())) ||
            !"feed_post_ufi_share_button".equals(
                string(share.getViewIdResourceName()))) return "";
        AccessibilityNodeInfo footer = share.getParent();
        AccessibilityNodeInfo list = footer == null ? null : footer.getParent();
        if (footer == null || list == null ||
            !"FeedPostRow".equals(string(footer.getViewIdResourceName())) ||
            !"IgLazyColumn".equals(string(list.getViewIdResourceName()))) return "";
        int closestBottom = -1;
        String key = "";
        for (int i = 0; i < list.getChildCount(); i++) {
            AccessibilityNodeInfo row = list.getChild(i);
            if (row == null || !row.isVisibleToUser() ||
                !"FeedPostRow".equals(string(row.getViewIdResourceName()))) continue;
            Rect bounds = new Rect();
            row.getBoundsInScreen(bounds);
            if (bounds.bottom > shareBounds.top || bounds.bottom <= closestBottom)
                continue;
            String[] parts = new String[2];
            boolean complete = VisibleNodeWalker.walk(row, node -> {
                String description = string(node.getContentDescription());
                if (description.endsWith(" posted") && description.length() > 7)
                    parts[0] = description;
                if (description.matches("[0-9]{1,4}[smhdw]"))
                    parts[1] = description;
            });
            if (complete && parts[0] != null && parts[1] != null) {
                closestBottom = bounds.bottom;
                key = parts[0] + "|" + parts[1];
            }
        }
        return key;
    }

    private boolean centeredPrompt(Rect window) {
        for (Rect panel : promptContainers) {
            int inside = 0;
            int outside = 0;
            int nearBottom = 0;
            for (Rect action : promptActions) {
                if (panel.contains(action)) {
                    inside++;
                    if (action.centerY() >= panel.top + panel.height() * 2 / 3)
                        nearBottom++;
                } else outside++;
            }
            int text = 0;
            for (Rect label : promptText)
                if (panel.contains(label)) text++;
            if (PromptObstructionPolicy.isPrompt(window.left, window.top,
                    window.right, window.bottom, panel.left, panel.top,
                    panel.right, panel.bottom, inside, outside, text, nearBottom))
                return true;
        }
        return false;
    }

    private static AccessibilityNodeInfo localClickAction(AccessibilityNodeInfo node,
                                                          Rect bounds, Rect window) {
        String sourcePackage = string(node.getPackageName());
        AccessibilityNodeInfo ancestor = node;
        AccessibilityNodeInfo chosen = null;
        Rect chosenBounds = new Rect();
        for (int depth = 0; ancestor != null && depth < 6; depth++) {
            if (!sourcePackage.equals(string(ancestor.getPackageName())) ||
                !ancestor.isVisibleToUser()) break;
            if (ancestor.isClickable()) {
                Rect actionBounds = new Rect();
                ancestor.getBoundsInScreen(actionBounds);
                if (GenericSharePolicy.actionContainsCandidate(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    actionBounds.left, actionBounds.top, actionBounds.right,
                    actionBounds.bottom, window.width(), window.height())) {
                    if (chosen == null) {
                        chosen = ancestor;
                        chosenBounds.set(actionBounds);
                    } else if (ShareActionHierarchyPolicy.useParent(
                        chosenBounds.left, chosenBounds.top, chosenBounds.right,
                        chosenBounds.bottom, actionBounds.left, actionBounds.top,
                        actionBounds.right, actionBounds.bottom,
                        semanticScore(ancestor, actionBounds, window))) {
                        chosen = ancestor;
                        chosenBounds.set(actionBounds);
                    }
                }
            }
            ancestor = ancestor.getParent();
        }
        return chosen;
    }

    private static int semanticScore(AccessibilityNodeInfo node, Rect bounds, Rect window) {
        return GenericSharePolicy.score(ShareButton.description(node),
            string(node.getText()), string(node.getViewIdResourceName()),
            bounds.left, bounds.top, bounds.right, bounds.bottom,
            window.left, window.top, window.right, window.bottom);
    }

    private static String label(Candidate candidate) {
        if (GenericSharePolicy.labelScore(candidate.description) > 0) return candidate.description;
        if (GenericSharePolicy.labelScore(candidate.text) > 0) return candidate.text;
        return "";
    }

    private static String string(CharSequence value) {
        return value == null ? "" : value.toString();
    }
}
