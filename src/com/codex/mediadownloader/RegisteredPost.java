package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ControlRequest.Step;
import static com.codex.mediadownloader.ControlWindow.*;

/** Scoped live evidence for a configurable source. The object and nodes are local
 * to one lookup. Only Evidence survives the action. */
final class RegisteredPost {
    static final class Evidence {
        final ApplicationRegistry.Choice choice;
        final String expected, clue, mediaId, ownerId;
        final ControlTargeting.Box bounds;
        Evidence(ApplicationRegistry.Choice choice, AccessibilityNodeInfo media, AccessibilityNodeInfo owner) {
            this.choice = choice;
            String description = string(media.getContentDescription()).trim();
            String text = string(media.getText()).trim();
            expected = MediaLinks.mergeKeys(MediaLinks.selectedKey(description), MediaLinks.selectedKey(text));
            clue = !expected.isEmpty() ? expected : !description.isEmpty() ? description : text;
            mediaId = resource(media);
            ownerId = resource(owner);
            bounds = box(media);
        }
        boolean same(Evidence other) {
            return other != null && bounds.same(other.bounds) && mediaId.equals(other.mediaId) &&
                ownerId.equals(other.ownerId) && clue.equals(other.clue) && expected.equals(other.expected);
        }
    }

    final Evidence evidence;
    final AccessibilityNodeInfo scope;
    private RegisteredPost(ApplicationRegistry.Choice choice, AccessibilityNodeInfo media,
                           AccessibilityNodeInfo owner) {
        this.scope = owner;
        this.evidence = new Evidence(choice, media, owner);
    }

    /** Shared by the compatible workflows during ONE synchronous decision.
     * Neither the tree nor these cached matches survive validation or dispatch. */
    static final class Inspection {
        final AccessibilityNodeInfo root;
        final Rect frame = new Rect();
        final Map<String, List<AccessibilityNodeInfo>> byId = new HashMap<>();
        final List<AccessibilityNodeInfo> discovered = new ArrayList<>();
        boolean scanned, complete, story;
        int visits;
        Inspection(AccessibilityNodeInfo root) {
            this.root = root;
            if (root != null) root.getBoundsInScreen(frame);
        }
        private void discover() {
            if (scanned) return;
            scanned = true;
            complete = VisibleNodeWalker.walk(root, node -> {
                visits++;
                if (media(node, root, frame)) discovered.add(node);
                String id = resource(node).toLowerCase(Locale.ROOT);
                if (id.contains("story_viewer") || id.contains("story_progress")) story = true;
            });
            if (!complete) discovered.clear();
        }
        boolean hasStoryMarker(Flow flow) {
            String prefix = root.getPackageName() + ":id/";
            if (flow.media.contains("story") && present(flow.media) ||
                present(prefix + "story_viewer") || present(prefix + "story_progress")) return true;
            discover();
            return complete && story;
        }
        private boolean present(String id) {
            List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
            if (matches != null) for (AccessibilityNodeInfo node : matches)
                if (visible(node, root)) return true;
            return false;
        }
        List<AccessibilityNodeInfo> items(String id) {
            if (scanned) return discovered;
            List<AccessibilityNodeInfo> found = byId.get(id);
            if (found != null) return found;
            if (!id.isEmpty()) {
                List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
                found = new ArrayList<>();
                if (matches != null) for (AccessibilityNodeInfo node : matches)
                    if (media(node, root, frame)) found.add(node);
                // A second, differently named media view can appear beside the
                // learned one on the same app version. Do not infer uniqueness
                // from an ID when another content-sized region could own it.
                if (!found.isEmpty() && (found.size() > 1 || !hasOtherRegion(found.get(0)))) {
                    byId.put(id, found);
                    return found;
                }
            }
            discover();
            return discovered;
        }
        private boolean hasOtherRegion(AccessibilityNodeInfo child) {
            for (int depth = 0; depth < 10 && !root.equals(child); depth++) {
                AccessibilityNodeInfo parent = child.getParent();
                if (parent == null || parent.getChildCount() > 24) return true;
                for (int i = 0; i < parent.getChildCount(); ++i) {
                    AccessibilityNodeInfo peer = parent.getChild(i);
                    if (peer == null || child.equals(peer) || !visible(peer, root)) continue;
                    ControlTargeting.Box area = box(peer);
                    if (area.w >= frame.width() / 4 && area.h >= frame.height() / 7) return true;
                }
                child = parent;
            }
            return !root.equals(child);
        }
    }

    static RegisteredPost select(Inspection inspection, View button, List<ApplicationRegistry.Choice> choices) {
        RegisteredPost viewer = null, specific = null;
        for (ApplicationRegistry.Choice choice : choices) {
            RegisteredPost post = select(inspection, button, choice);
            if (post == null) continue;
            if (choice.profile.flow().screen == Screen.VIEWER) viewer = post;
            else if (specific != null) return null;
            else specific = post;
        }
        if (viewer == null || specific == null) return viewer == null ? specific : viewer;
        // A landscape, story or feed can also be a single visible picture.
        // Prefer the narrower screen only when both refer to that same picture.
        return !specific.evidence.expected.isEmpty() &&
            specific.evidence.expected.equals(viewer.evidence.expected) &&
            specific.evidence.bounds.same(viewer.evidence.bounds) ? specific : null;
    }

    static RegisteredPost select(AccessibilityNodeInfo root, View button, ApplicationRegistry.Choice choice) {
        return select(new Inspection(root), button, choice);
    }
    private static RegisteredPost select(Inspection inspection, View button, ApplicationRegistry.Choice choice) {
        AccessibilityNodeInfo root = inspection.root;
        if (button == null || root == null || !choice.profile.app.equals(string(root.getPackageName())))
            return null;
        Flow profile = choice.profile.flow();
        Rect frame = inspection.frame;
        boolean landscape = frame.width() > frame.height();
        if (profile.screen == Screen.PLAYER && !landscape) return null;
        if (profile.screen == Screen.STORY && !inspection.hasStoryMarker(profile)) return null;
        List<AccessibilityNodeInfo> items = inspection.items(profile.media);
        if (items.isEmpty() || items.size() > 48) return null;
        Rect arrow = overlayBounds(button);
        int x = arrow.centerX(), y = arrow.centerY();
        boolean feed = profile.screen == Screen.FEED;
        if (!feed && items.size() != 1) return null;
        AccessibilityNodeInfo chosen = null;
        for (AccessibilityNodeInfo item : items) {
            Rect area = new Rect();
            item.getBoundsInScreen(area);
            if (feed && !area.contains(x, y) && !(area.width() >= frame.width() * 3 / 4 &&
                area.top <= y && area.bottom > y)) continue;
            if (chosen != null) return null;
            chosen = item;
        }
        if (chosen == null) return null;
        AccessibilityNodeInfo scope = feed ? row(chosen, root, profile.container) : root;
        if (scope == null || feed && items.size() > 1 && scope.equals(root)) return null;
        if (feed && items.size() == 1 && !scrollingRow(scope, root)) return null;
        for (AccessibilityNodeInfo item : items)
            if (!chosen.equals(item) && contains(scope, item)) return null;
        RegisteredPost selected = new RegisteredPost(choice, chosen, scope);
        return MediaLinks.AMBIGUOUS.equals(selected.evidence.expected) ? null : selected;
    }

    private static boolean media(AccessibilityNodeInfo node, AccessibilityNodeInfo root, Rect frame) {
        if (node == null || !visible(node, root) || node.isEditable() || node.isPassword()) return false;
        String id = resource(node).toLowerCase(Locale.ROOT);
        String role = string(node.getClassName());
        boolean picture = role.endsWith("ImageView") || role.endsWith("VideoView") ||
            role.endsWith("TextureView") || role.endsWith("SurfaceView") || role.endsWith("PlayerView");
        if (!picture && !id.endsWith("/media") && !id.endsWith("/photo") && !id.endsWith("/video") &&
            !id.endsWith("/player") && !id.endsWith("/post_image") &&
            MediaLinks.selectedKey(node.getContentDescription()).isEmpty()) return false;
        Rect area = new Rect();
        node.getBoundsInScreen(area);
        return area.intersect(frame) && area.width() >= frame.width() / 4 &&
            area.height() >= frame.height() / 7 && !LiveControl.named(node, Step.SHARE, false);
    }

    private static boolean scrollingRow(AccessibilityNodeInfo scope, AccessibilityNodeInfo root) {
        for (int i = 0; i < 10 && scope != null && !scope.equals(root); i++, scope = scope.getParent()) {
            AccessibilityNodeInfo parent = scope.getParent();
            if (parent == null) break;
            if (parent.isScrollable()) return true;
            String role = string(parent.getClassName());
            if (role.endsWith("RecyclerView") || role.endsWith("ListView")) return true;
            if (resource(scope).isEmpty() || parent.getChildCount() > 32) continue;
            for (int j = 0; j < parent.getChildCount(); ++j) {
                AccessibilityNodeInfo other = parent.getChild(j);
                if (other != null && !other.equals(scope) &&
                    resource(scope).equals(resource(other))) return true;
            }
        }
        return false;
    }

    private static AccessibilityNodeInfo row(AccessibilityNodeInfo media, AccessibilityNodeInfo root, String id) {
        AccessibilityNodeInfo nearest = null;
        for (int i = 0; i < 10 && media != null; ++i) {
            media = media.getParent();
            if (media == null || media.equals(root) || media.isScrollable()) break;
            if (!id.isEmpty() && resource(media).equals(id)) return media;
            if (nearest == null && media.getChildCount() > 1) nearest = media;
        }
        return nearest;
    }
    static boolean contains(AccessibilityNodeInfo parent, AccessibilityNodeInfo node) {
        for (int depth = 0; node != null && depth < 32; depth++, node = node.getParent())
            if (node.equals(parent)) return true;
        return false;
    }

    static boolean matches(Flow flow, AccessibilityNodeInfo node, Step role, boolean chooser) {
        // Portable IDs can narrow a search, never authorize an unrelated action.
        return LiveControl.named(node, role, chooser);
    }
    boolean lacksShare() {
        boolean[] present = {false};
        return VisibleNodeWalker.walk(scope, node -> {
            if (visible(node, scope) && matches(evidence.choice.profile.flow(), node, Step.SHARE, false))
                present[0] = true;
        }) && !present[0];
    }
    AccessibilityNodeInfo find(Step role) {
        Flow flow = evidence.choice.profile.flow();
        Selector rule = flow.selector(role);
        if (!rule.id.isEmpty()) {
            List<AccessibilityNodeInfo> matches = scope.findAccessibilityNodeInfosByViewId(rule.id);
            if (matches != null && matches.size() == 1) {
                AccessibilityNodeInfo candidate = matches.get(0);
                if (visible(candidate, scope) && matches(flow, candidate, role, false) &&
                    !rule.parent.isEmpty() && rule.parent.equals(resource(candidate.getParent()))) {
                    AccessibilityNodeInfo parent = candidate.getParent();
                    if (parent != null && contains(scope, parent)) {
                        AccessibilityNodeInfo action = LiveControl.unique(parent, n -> matches(flow, n, role, false));
                        if (action != null && action.equals(candidate)) return action;
                    }
                }
            }
        }
        return LiveControl.unique(scope, n -> matches(flow, n, role, false));
    }
}
