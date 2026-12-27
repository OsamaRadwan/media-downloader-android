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
        final GenericControlResolver.Proof proof;

        Evidence(ApplicationRegistry.Choice choice, AccessibilityNodeInfo owner,
                 GenericControlResolver.Proof proof) {
            this.choice = choice;
            this.proof = proof;
            expected = proof.key;
            clue = proof.clue;
            mediaId = "";
            ownerId = resource(owner);
            bounds = box(owner);
        }
        Evidence(ApplicationRegistry.Choice choice, AccessibilityNodeInfo media, AccessibilityNodeInfo owner) {
            this.choice = choice;
            proof = null;
            String description = string(media.getContentDescription()).trim();
            String text = string(media.getText()).trim();
            expected = MediaLinks.mergeKeys(MediaLinks.observedKey(description), MediaLinks.observedKey(text));
            clue = !expected.isEmpty() ? expected : !description.isEmpty() ? description : text;
            mediaId = resource(media);
            ownerId = resource(owner);
            bounds = box(media);
        }
    }

    final Evidence evidence;
    final AccessibilityNodeInfo scope, selectedMedia;
    RegisteredPost(ApplicationRegistry.Choice choice, AccessibilityNodeInfo scope,
                   GenericControlResolver.Proof proof) {
        this.scope = scope;
        this.selectedMedia = null;
        this.evidence = new Evidence(choice, scope, proof);
    }
    private RegisteredPost(ApplicationRegistry.Choice choice, AccessibilityNodeInfo media,
                           AccessibilityNodeInfo owner) {
        this.scope = owner;
        this.selectedMedia = media;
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
        String storyId = "", issue = "";
        int visits, indexed, markerNodes, markerQueries;
        private final java.util.Set<String> markers = new java.util.HashSet<>();
        private final Map<String, Boolean> lookups = new HashMap<>();
        private boolean markersComplete, segmented, exitControl;
        Inspection(AccessibilityNodeInfo root) {
            this.root = root;
            if (root != null) root.getBoundsInScreen(frame);
        }
        private void discover() {
            if (scanned) return;
            scanned = true;
            markers.clear();
            segmented = story = exitControl = false;
            storyId = "";
            complete = VisibleNodeWalker.walk(root, node -> {
                visits++;
                if (media(node, root, frame)) discovered.add(node);
                if (visible(node, root)) marker(node);
            });
            markersComplete = complete;
            if (!complete) discovered.clear();
        }
        // Use nodes already inspected for media ownership. No node, display
        // text or timing samples are retained in the marker index.
        private void marker(AccessibilityNodeInfo node) {
            markerNodes++;
            String id = resource(node);
            if (!id.isEmpty()) {
                markers.add(id);
                if (id.endsWith("/story_viewer") || id.endsWith("/story_progress")) {
                    story = true;
                    storyId = id;
                }
            }
            if (!exitControl && RegisteredNavigation.playerToggle(node, true)) exitControl = true;
            if (!segmented && !node.isEditable() && !node.isPassword() && counter(node)) segmented = true;
        }
        String storyMarker() {
            if (markersComplete) return storyId;
            String prefix = root.getPackageName() + ":id/";
            for (String name : new String[]{"story_viewer", "story_progress"})
                if (present(prefix + name)) return prefix + name;
            return "";
        }
        /** A Story counter must belong to the segmented progress row. A caption
         * mentioning a story or a lone player progress bar is insufficient. */
        boolean timeline() {
            if (markersComplete) return segmented;
            for (String term : new String[]{"story ", "قصة", "القصة", "快拍"}) {
                markerQueries++;
                List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(term);
                if (found == null || found.size() > 16) continue;
                for (AccessibilityNodeInfo node : found)
                    if (visible(node, root) && counter(node)) return true;
            }
            return false;
        }
        private boolean counter(AccessibilityNodeInfo node) {
            CharSequence raw = node.getContentDescription();
            if (raw == null || raw.length() == 0) raw = node.getText();
            if (raw == null || raw.length() < 3 || raw.length() > 40 ||
                !WorkflowDiscovery.timeline(raw.toString())) return false;
            for (int i = 0; node != null && i < 2; ++i, node = node.getParent()) {
                ControlTargeting.Box strip = box(node);
                if (strip.y > frame.top + frame.height() / 4 || strip.h > frame.height() / 6 ||
                    node.getChildCount() < 2 || node.getChildCount() > 48) continue;
                int segments = 0, active = 0;
                for (int j = 0; j < node.getChildCount(); j++) {
                    AccessibilityNodeInfo part = node.getChild(j);
                    if (!visible(part, root)) continue;
                    AccessibilityNodeInfo.RangeInfo range = part.getRangeInfo();
                    if (range == null && !string(part.getClassName()).endsWith("ProgressBar")) continue;
                    segments++;
                    if (part.isSelected() || range != null && range.getCurrent() > range.getMin() &&
                        range.getCurrent() < range.getMax()) active++;
                }
                if (segments >= 2 && active == 1) return true;
            }
            return false;
        }
        boolean fullscreen(AccessibilityNodeInfo media, boolean video) {
            Rect area = new Rect();
            media.getBoundsInScreen(area);
            if (!area.intersect(frame) || area.width() * 4 < frame.width() * 3 ||
                area.height() * 2 < frame.height()) return false;
            String prefix = root.getPackageName() + ":id/";
            if (present(prefix + "fullscreen_player") || present(prefix + "exit_fullscreen")) return true;
            if (markersComplete && exitControl) return true;
            if (!markersComplete) for (String term : new String[]{"full", "collapse video", "ملء الشاشة", "退出全屏"}) {
                markerQueries++;
                List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(term);
                if (matches == null || matches.size() > 16) continue;
                for (AccessibilityNodeInfo node : matches)
                    if (visible(node, root) && RegisteredNavigation.playerToggle(node, true)) return true;
            }
            return frame.width() > frame.height() && (video ||
                string(media.getClassName()).endsWith("ImageView") || resource(media).endsWith("/player"));
        }
        boolean hasStoryMarker(Flow flow) {
            String prefix = root.getPackageName() + ":id/";
            if (flow.media.contains("story") && present(flow.media) ||
                present(prefix + "story_viewer") || present(prefix + "story_progress")) return true;
            if (!markersComplete) discover();
            return markersComplete && (story || timeline());
        }
        private boolean present(String id) {
            if (markersComplete) return markers.contains(id);
            Boolean known = lookups.get(id);
            if (known != null) return known;
            markerQueries++;
            List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
            boolean found = false;
            if (matches != null) for (AccessibilityNodeInfo node : matches) {
                indexed++;
                if (visible(node, root)) { found = true; break; }
            }
            lookups.put(id, found);
            return found;
        }
        List<AccessibilityNodeInfo> items(String id) {
            if (scanned) return discovered;
            List<AccessibilityNodeInfo> found = byId.get(id);
            if (found != null) return found;
            if (!id.isEmpty()) {
                List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
                found = new ArrayList<>();
                if (matches != null) for (AccessibilityNodeInfo node : matches) {
                    indexed++;
                    if (media(node, root, frame)) found.add(node);
                }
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
            // Inspect the selected media's ancestry and its immediate peers.
            // At most eight direct toolbar children can complete that proof.
            // A deeper branch falls back to the normal live marker queries.
            int left = 8;
            boolean covered = true;
            marker(child);
            for (int depth = 0; depth < 10 && !root.equals(child); depth++) {
                AccessibilityNodeInfo parent = child.getParent();
                if (parent == null || parent.getChildCount() > 24) return true;
                if (visible(parent, root)) marker(parent);
                boolean found = false;
                for (int i = 0; i < parent.getChildCount(); ++i) {
                    AccessibilityNodeInfo peer = parent.getChild(i);
                    if (peer == null) { covered = false; continue; }
                    if (child.equals(peer)) { found = true; continue; }
                    if (!visible(peer, root)) continue;
                    ControlTargeting.Box area = box(peer);
                    if (area.w >= frame.width() / 4 && area.h >= frame.height() / 7) return true;
                    if (!covered) continue;
                    marker(peer);
                    if (peer.getChildCount() > left) { covered = false; continue; }
                    for (int j = 0; j < peer.getChildCount(); j++) {
                        left--;
                        AccessibilityNodeInfo leaf = peer.getChild(j);
                        if (leaf == null || leaf.getChildCount() > 0) { covered = false; break; }
                        if (visible(leaf, root)) marker(leaf);
                    }
                }
                if (!found) return true;
                child = parent;
            }
            markersComplete = covered && root.equals(child);
            return !root.equals(child);
        }
    }

    /** A new package is inspected only for an explicit Download. Use a
     * previously learned media ID before considering bounded discovery. */
    static RegisteredPost encounter(Inspection inspection, View button, List<ApplicationRegistry.Choice> choices,
                                    ApplicationRegistry registry, String app) {
        if (SourceControlCatalog.supports(app) || registry.testScreen(app) != null)
            return select(inspection, button, choices);
        AccessibilityNodeInfo root = inspection.root;
        if (button == null || root == null || !app.equals(string(root.getPackageName()))) return null;
        String known = "";
        for (ApplicationRegistry.Choice configured : choices) {
            String id = configured.profile.flow().media;
            if (id.isEmpty()) continue;
            if (!known.isEmpty() && !known.equals(id)) { known = ""; break; }
            known = id;
        }
        List<AccessibilityNodeInfo> media = inspection.items(known);
        if (media.isEmpty() || media.size() > 48) return null;
        Rect arrow = overlayBounds(button);
        Rect frame = inspection.frame;
        AccessibilityNodeInfo selected = null;
        boolean multiple = media.size() > 1;
        for (AccessibilityNodeInfo item : media) {
            Rect area = new Rect();
            item.getBoundsInScreen(area);
            if (multiple && !inside(area, frame, arrow)) continue;
            if (selected != null) return null;
            selected = item;
        }
        if (selected == null) return null;
        AccessibilityNodeInfo row = row(selected, root, "");
        boolean collection = row != null && scrollingRow(row, root);
        if (multiple && (!collection || !independentRow(row, root, selected, media))) return null;
        if (collection) {
            Rect area = new Rect();
            selected.getBoundsInScreen(area);
            if (!inside(area, frame, arrow)) return null;
            for (AccessibilityNodeInfo item : media)
                if (!selected.equals(item) && contains(row, item)) return null;
        }
        AccessibilityNodeInfo owner = collection ? row : root;
        String mediaId = safeId(app, resource(selected));
        String ownerId = safeId(app, resource(owner));
        if (mediaId.equals(ownerId)) ownerId = "";
        String marker = inspection.storyMarker();
        if (!marker.isEmpty() && collection) return null;
        if (collection) marker = collectionMarker(app, owner, root, frame);
        String role = string(selected.getClassName());
        boolean video = role.endsWith("VideoView") || role.endsWith("PlayerView");
        String clue = MediaLinks.mergeKeys(MediaLinks.observedKey(selected.getText()),
            MediaLinks.observedKey(selected.getContentDescription()));
        if (MediaLinks.AMBIGUOUS.equals(clue)) return null;
        Kind hint = clue.startsWith("image:") ? Kind.PHOTO : video ? Kind.VIDEO : Kind.AUTO;
        boolean fullscreen = !collection && inspection.fullscreen(selected, video);
        boolean story = !collection && (!marker.isEmpty() || !fullscreen && inspection.timeline());
        ControlTargeting.Box area = box(selected);
        boolean viewer = area.w * 4 >= frame.width() * 3 && area.h * 2 >= frame.height() || selected.isSelected();
        Screen family = story ? Screen.STORY : collection ? Screen.FEED :
            fullscreen ? Screen.PLAYER : viewer ? Screen.VIEWER : Screen.UNKNOWN;
        Ownership ownership = collection ? Ownership.ROW : Ownership.VIEWER;
        java.util.Set<String> visible = new java.util.HashSet<>();
        // Disabled workflows participate in recognition only. Omitting them
        // here would let a generic feed swallow an explicitly excluded list.
        ProfileHistory state = registry.details(app);
        if (state == null) return null;
        Screen supplied = null;
        for (ProfileHistory.Slot slot : state.screens.values()) {
            Flow flow = slot.definition().flow();
            String requested = flow.marker;
            if (requested.isEmpty() || !inspection.present(requested)) continue;
            visible.add(requested);
            if (collection || !viewer || flow.screen == Screen.UNKNOWN ||
                flow.screen == Screen.FEED || flow.screen == Screen.VIEWER) continue;
            if (supplied != null && supplied != flow.screen) return null;
            supplied = flow.screen;
        }
        if (supplied != null) {
            if (family != Screen.VIEWER && family != supplied) return null;
            family = supplied;
        }
        WorkflowDiscovery.Structure shape = structure(selected, owner, family, app);
        if (!marker.isEmpty()) visible.add(marker);
        WorkflowDiscovery evidence = new WorkflowDiscovery(family, ownership, hint, mediaId,
            ownerId, marker, shape, visible);
        ApplicationRegistry.Choice choice = registry.encounter(app, evidence, choices);
        if (choice == null) { inspection.issue = evidence.issue; return null; }
        return new RegisteredPost(choice, selected, owner);
    }

    private static String collectionMarker(String app, AccessibilityNodeInfo owner,
                                           AccessibilityNodeInfo root, Rect frame) {
        String marker = "";
        AccessibilityNodeInfo parent = owner.getParent();
        for (int i = 0; i < 8 && parent != null; i++, parent = parent.getParent()) {
            String id = safeId(app, resource(parent));
            if (id.startsWith(app + ":id/") && !id.matches(".*[0-9]{4,}.*") &&
                box(parent).w * 4 >= frame.width() * 3 && box(parent).h * 2 >= frame.height() &&
                !id.equals(resource(owner))) marker = id;
            if (root.equals(parent)) break;
        }
        return marker;
    }

    private static boolean inside(Rect area, Rect frame, Rect arrow) {
        int x = arrow.centerX(), y = arrow.centerY();
        return area.contains(x, y) || area.width() >= frame.width() * 3 / 4 &&
            area.top <= y && area.bottom > y;
    }

    /** No titles, captions, positions, query arguments, or item IDs. */
    private static WorkflowDiscovery.Structure structure(AccessibilityNodeInfo media, AccessibilityNodeInfo owner,
                                                          Screen family, String app) {
        WorkflowDiscovery.Structure structure = new WorkflowDiscovery.Structure(family, app);
        AccessibilityNodeInfo n = media;
        for (int i = 0; n != null && i < 8; i++, n = n.getParent()) {
            structure.add(n.getClassName(), resource(n), n.isScrollable());
            if (owner.equals(n)) break;
        }
        return structure;
    }

    static RegisteredPost select(Inspection inspection, View button, List<ApplicationRegistry.Choice> choices) {
        if (!choices.isEmpty() && choices.get(0).controls != null)
            return GenericControlResolver.select(inspection, button, choices);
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
        return select(new Inspection(root), button, java.util.Collections.singletonList(choice));
    }
    private static RegisteredPost select(Inspection inspection, View button, ApplicationRegistry.Choice choice) {
        AccessibilityNodeInfo root = inspection.root;
        if (button == null || root == null || !choice.profile.app.equals(string(root.getPackageName())))
            return null;
        Flow profile = choice.profile.flow();
        Rect frame = inspection.frame;
        if (!profile.marker.isEmpty() && !inspection.present(profile.marker)) return null;
        if (profile.screen == Screen.STORY && profile.marker.isEmpty() && !inspection.hasStoryMarker(profile)) return null;
        List<AccessibilityNodeInfo> items = inspection.items(profile.media);
        if (items.isEmpty() || items.size() > 48) return null;
        Rect arrow = overlayBounds(button);
        int x = arrow.centerX(), y = arrow.centerY();
        boolean feed = profile.screen == Screen.FEED || profile.ownership == Ownership.ROW;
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
        if (profile.screen == Screen.PLAYER && profile.marker.isEmpty() && !inspection.fullscreen(chosen,
                string(chosen.getClassName()).endsWith("VideoView"))) return null;
        AccessibilityNodeInfo scope = feed ? row(chosen, root, profile.container) : root;
        if (scope == null || feed && items.size() > 1 &&
                !independentRow(scope, root, chosen, items)) return null;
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
            MediaLinks.observedKey(node.getContentDescription()).isEmpty()) return false;
        Rect area = new Rect();
        node.getBoundsInScreen(area);
        return area.intersect(frame) && area.width() >= frame.width() / 4 &&
            area.height() >= frame.height() / 7 && !LiveControl.named(node, Step.SHARE, false);
    }

    // Two equal panels are not a scrolling collection just because the
    // application has recycled the same resource ID. Require real collection
    // semantics, explicit selection, or a clearly dominant repeated row.
    private static boolean independentRow(AccessibilityNodeInfo row, AccessibilityNodeInfo root,
                                          AccessibilityNodeInfo selected, List<AccessibilityNodeInfo> items) {
        if (row == null || root.equals(row)) return false;
        for (int i = 0; i < 10 && row != null; ++i, row = row.getParent()) {
            if (row.isScrollable() || row.getCollectionInfo() != null || row.isSelected()) return true;
            if (root.equals(row)) break;
        }
        if (selected.isSelected()) return true;
        ControlTargeting.Box chosen = box(selected);
        long size = (long) chosen.w * chosen.h;
        for (AccessibilityNodeInfo other : items) if (!other.equals(selected)) {
            ControlTargeting.Box peer = box(other);
            if (other.isSelected() || size * 4 < 5L * peer.w * peer.h) return false;
        }
        return true;
    }

    private static boolean scrollingRow(AccessibilityNodeInfo scope, AccessibilityNodeInfo root) {
        for (int i = 0; i < 10 && scope != null && !scope.equals(root); i++, scope = scope.getParent()) {
            AccessibilityNodeInfo parent = scope.getParent();
            if (parent == null) break;
            if (parent.isScrollable() || parent.getCollectionInfo() != null) return true;
            String role = string(parent.getClassName());
            if (role.endsWith("RecyclerView") || role.endsWith("ListView")) return true;
            if (parent.getChildCount() > 32) continue;
            String id = resource(scope);
            for (int j = 0; j < parent.getChildCount(); ++j) {
                AccessibilityNodeInfo other = parent.getChild(j);
                if (other == null || other.equals(scope) || !visible(other, root)) continue;
                if (!id.isEmpty() && id.equals(resource(other))) return true;
                if (sameCardStructure(scope, other)) return true;
            }
        }
        return false;
    }

    /** Adjacent cards without IDs can expose the same image/action
     * structure. Check the smaller clipped card too, even when its picture
     * no longer meets the minimum area for selection. */
    private static boolean sameCardStructure(AccessibilityNodeInfo card, AccessibilityNodeInfo sibling) {
        if (card.getChildCount() < 2 || card.getChildCount() > 12 ||
            card.getChildCount() != sibling.getChildCount() ||
            !string(card.getClassName()).equals(string(sibling.getClassName())) ||
            box(card).intersects(box(sibling))) return false;
        boolean pictures = false, actions = false;
        for (int i = 0; i < card.getChildCount(); i++) {
            AccessibilityNodeInfo left = card.getChild(i), right = sibling.getChild(i);
            if (left == null || right == null || !visible(left, card) || !visible(right, sibling)) return false;
            String role = string(left.getClassName());
            if (!role.equals(string(right.getClassName()))) return false;
            if (role.endsWith("ImageView") || role.endsWith("VideoView") ||
                role.endsWith("PlayerView") || role.endsWith("TextureView") ||
                !MediaLinks.observedKey(left.getContentDescription()).isEmpty() &&
                !MediaLinks.observedKey(right.getContentDescription()).isEmpty()) pictures = true;
            else if (left.getChildCount() > 0 && right.getChildCount() > 0 ||
                left.isClickable() && right.isClickable()) actions = true;
        }
        return pictures && actions;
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

    /** Following an intentional reveal, the post can be displaced relative
     * to the button. Only an independent current-media key can follow it. */
    static RegisteredPost reacquire(AccessibilityNodeInfo root, Evidence original, boolean feed) {
        if (root == null || original.expected.isEmpty() ||
                !original.choice.profile.app.equals(string(root.getPackageName()))) return null;
        Inspection inspection = new Inspection(root);
        List<AccessibilityNodeInfo> items = inspection.items("");
        if (!inspection.complete || !feed && items.size() != 1 || items.size() > 48) return null;
        RegisteredPost result = null;
        for (AccessibilityNodeInfo media : items) {
            String key = MediaLinks.mergeKeys(MediaLinks.observedKey(media.getContentDescription()),
                MediaLinks.observedKey(media.getText()));
            if (!original.expected.equals(key)) continue;
            AccessibilityNodeInfo owner = feed ? row(media, root, original.choice.profile.flow().container) : root;
            if (owner == null || result != null || feed && !scrollingRow(owner, root)) return null;
            for (AccessibilityNodeInfo other : items)
                if (!other.equals(media) && contains(owner, other)) return null;
            result = new RegisteredPost(original.choice, media, owner);
        }
        return result;
    }

    private AccessibilityNodeInfo footer(Step role) {
        ControlProfile profile = evidence.choice.controls;
        if (role != Step.SHARE || profile == null || profile.terms(ControlProfile.Mark.ROW_FOOTER).isEmpty() ||
            evidence.choice.profile.flow().screen != Screen.FEED || evidence.clue.isEmpty()) return null;
        Rect bounds = new Rect();
        scope.getBoundsInScreen(bounds);
        return RedditFooterSharePolicy.action(profile, scope, bounds);
    }

    boolean dispatchable(AccessibilityNodeInfo node, Step role) {
        return LiveControl.owner(node) != null || node != null && node.equals(footer(role));
    }

    boolean matches(AccessibilityNodeInfo node, Step role) {
        // Portable IDs can narrow a search, never authorize an unrelated action.
        return GenericControlResolver.matches(evidence.choice, role, node, false, false) ||
            node != null && node.getChildCount() == 0 && node.getText() == null &&
            node.getContentDescription() == null && node.equals(footer(role));
    }
    /** Fast ownership proof for a flat action bar. Inspect each branch
     * between the target and its current owner, including sibling toolbars.
     * A nested sibling requires scoped semantic disambiguation. */
    private boolean singlePath(AccessibilityNodeInfo node, Step role) {
        if (node == null || node.getChildCount() != 0 || LiveControl.owner(node) == null) return false;
        int remaining = 40;
        for (int depth = 0; depth < 12 && !node.equals(scope); depth++) {
            AccessibilityNodeInfo parent = node.getParent();
            if (parent == null || (remaining -= parent.getChildCount()) < 0) return false;
            if (matches(parent, role)) return false;
            boolean found = false;
            for (int i = 0; i < parent.getChildCount(); i++) {
                AccessibilityNodeInfo peer = parent.getChild(i);
                if (peer == null) return false;
                if (peer.equals(node)) { found = true; continue; }
                if (visible(peer, scope) && (peer.getChildCount() > 0 || matches(peer, role))) return false;
            }
            if (!found) return false;
            node = parent;
        }
        return node.equals(scope);
    }
    boolean uniqueAction(AccessibilityNodeInfo node, Step role) {
        if (!matches(node, role) || !contains(scope, node)) return false;
        if (node.equals(footer(role))) return node.equals(find(role));
        if (singlePath(node, role)) return true;
        LiveControl.Identity action = n -> matches(n, role);
        AccessibilityNodeInfo match = LiveControl.unique(scope, action);
        if (match == null) return false;
        AccessibilityNodeInfo owner = LiveControl.actionGroup(match, action);
        return owner != null && owner.equals(LiveControl.actionGroup(node, action));
    }
    boolean lacks(Step role) {
        boolean[] present = {false};
        return VisibleNodeWalker.walk(scope, node -> {
            if (visible(node, scope) && matches(node, role))
                present[0] = true;
        }) && !present[0];
    }
    AccessibilityNodeInfo find(Step role) {
        Flow flow = evidence.choice.profile.flow();
        Selector rule = flow.selector(role);
        for (String id : rule.ids()) {
            List<AccessibilityNodeInfo> matches = scope.findAccessibilityNodeInfosByViewId(id);
            if (matches != null && matches.size() == 1) {
                AccessibilityNodeInfo candidate = matches.get(0);
                if (visible(candidate, scope) && matches(candidate, role) &&
                    !rule.parent.isEmpty() && rule.parent.equals(resource(candidate.getParent()))) {
                    if (singlePath(candidate, role)) return candidate;
                }
            }
        }
        AccessibilityNodeInfo glyph = footer(role);
        if (glyph != null) {
            boolean[] named = {false};
            if (!VisibleNodeWalker.walk(scope, n -> {
                if (visible(n, scope) && GenericControlResolver.matches(evidence.choice, role, n, false, false))
                    named[0] = true;
            })) return null;
            if (!named[0]) return glyph;
        }
        return LiveControl.unique(scope, n -> matches(n, role));
    }
}
