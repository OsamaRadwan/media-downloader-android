package com.codex.mediadownloader;

import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import static com.codex.mediadownloader.ControlProfile.Mark;
import static com.codex.mediadownloader.ControlProfile.Mark.*;
import static com.codex.mediadownloader.ControlRequest.Step;
import static com.codex.mediadownloader.ControlWindow.string;
import static com.codex.mediadownloader.ControlWindow.visible;
import static com.codex.mediadownloader.ApplicationProfile.Screen;

/**
 * A single synchronous screen/owner inspection for declarative source profiles.
 * Select the item scope, not a button. LiveControl locates the action in that
 * scope, using the same calibrated strategies as on user-registered screens.
 */
final class GenericControlResolver implements ControlProfile.Signals {
    static final class Proof {
        final ControlProfile.LayoutRule layout;
        final ControlRoute route;
        final String clue, key;
        final int count;

        Proof(ControlProfile.LayoutRule layout, ControlRoute route, String clue, String key,
              int count) {
            this.layout = layout;
            this.route = route;
            this.clue = clue;
            this.key = key;
            this.count = count;
        }
    }

    private final ControlProfile profile;
    private final AccessibilityNodeInfo root;
    private final Rect frame;
    private final EnumMap<Mark, Boolean> observed = new EnumMap<>(Mark.class);
    private final List<AccessibilityNodeInfo> rowActions = new ArrayList<>();
    private final List<AccessibilityNodeInfo> rowMenus = new ArrayList<>();
    private final List<AccessibilityNodeInfo> visibleActions = new ArrayList<>();
    private AccessibilityNodeInfo lower, viewer, obstruction;
    private boolean readActions, discoverMissing;

    private GenericControlResolver(AccessibilityNodeInfo root, ControlProfile profile) {
        this.profile = profile;
        this.root = root;
        this.frame = rect(root);
    }

    static ControlProfile.LayoutRule screen(AccessibilityNodeInfo root, ControlProfile profile) {
        return screen(root, profile, null);
    }

    // Pass a foreground sheet to the source while its window is live. Reuse the
    // same bounded container walk and never retain a node between UI events.
    static ControlProfile.LayoutRule screen(AccessibilityNodeInfo root, ControlProfile profile,
            java.util.function.Consumer<AccessibilityNodeInfo> inspectSheet) {
        if (!belongs(root, profile)) return null;
        GenericControlResolver instance = new GenericControlResolver(root, profile);
        ControlProfile.LayoutRule layout = instance.frame.isEmpty() ? null : profile.choose(instance);
        if (inspectSheet != null) inspectSheet.accept(instance.obstruction);
        return layout;
    }

    private static boolean belongs(AccessibilityNodeInfo root, ControlProfile profile) {
        return root != null && profile != null && profile.app.equals(string(root.getPackageName()));
    }

    static RegisteredPost select(RegisteredPost.Inspection inspection, View arrow,
                                 List<ApplicationRegistry.Choice> choices) {
        ControlProfile profile = choices.get(0).controls;
        if (!belongs(inspection.root, profile) || inspection.frame.isEmpty() || arrow == null) return null;
        GenericControlResolver window = new GenericControlResolver(inspection.root, profile);
        window.discoverMissing = true;
        ControlProfile.LayoutRule layout = profile.choose(window);
        if (layout == null) return null;
        for (ApplicationRegistry.Choice choice : choices) {
            if (choice.controls == profile && choice.layout == layout) return window.item(inspection, arrow, choice);
        }
        return null;
    }

    private static String label(AccessibilityNodeInfo node) {
        String v = string(node.getContentDescription()).trim();
        return v.isEmpty() ? string(node.getText()).trim() : v;
    }

    static boolean matches(ApplicationRegistry.Choice choice, Step role, AccessibilityNodeInfo node,
                           boolean menu, boolean chooser) {
        if (node == null || node.isEditable() || node.isPassword()) return false;
        ControlProfile rules = choice.controls;
        if (rules == null || !menu || role == Step.SHARE) VisibleNodeWalker.meter().semanticChecks++;
        if (rules == null && menu && role == Step.COPY && ControlNames.copyChannelId(ControlWindow.resource(node)))
            return !chooser && LiveControl.copyChannel(node);
        if (rules == null) return ControlNames.consistent(role, ControlWindow.resource(node),
            role == Step.SHARE ? ShareButton.description(node) : string(node.getContentDescription()),
            string(node.getText()), chooser);
        if (menu) {
            if (role != Step.SHARE) return LiveControl.named(node, role, chooser);
            return !chooser && rules.matches(SHARE_IN_MENU, label(node));
        }
        if (!rules.app.equals(string(node.getPackageName()))) return false;
        String text = label(node);
        boolean row = choice.layout.flow.screen == Screen.FEED;
        if (role == Step.MORE) return row ? rules.matches(ROW_MENU, text) :
            rules.matches(MENU, text) || rules.matches(NESTED_MENU, text);
        return role == Step.SHARE && (!row || rules.sharedRowRole || rules.matches(ROW_SHARE, text)) &&
            GenericShareDetector.accepts(rules, node);
    }

    private static List<AccessibilityNodeInfo> find(AccessibilityNodeInfo root, String term) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(term);
        return nodes == null ? java.util.Collections.emptyList() : nodes;
    }

    private static Rect rect(AccessibilityNodeInfo node) {
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return r;
    }

    private boolean usable(AccessibilityNodeInfo node) {
        return node != null && node.isVisibleToUser() && !node.isPassword() && !node.isEditable() &&
            profile.app.equals(string(node.getPackageName()));
    }

    private void readActions() {
        if (readActions) return;
        readActions = true;
        if (profile.defines(VIEWER_ROOT) && foregroundViewer()) return;
        if (profile.defines(VIEWER_PAGER)) {
            // A virtual pager and its feed share one shallow container lookup.
            // Avoid the text and ID queries when the foreground page is known.
            readFeedRows();
            if (observed.containsKey(BLOCKED)) return;
            if (viewer != null) { inspectViewerActions(); return; }
        }
        for (String word : profile.terms(SHARE))
            for (AccessibilityNodeInfo node : find(root, word)) consider(node);
        if (profile.defines(ROW_ACTIONS) && (visibleActions.isEmpty() || discoverMissing))
            readActionBars();
        // An icon-only action must also let the user open the overlay. Look up
        // exact role IDs on a text miss. During capture include mixed rows
        // where one post is labeled but its neighbor only has an icon.
        if (profile.sharedRowRole && (visibleActions.isEmpty() || discoverMissing)) {
            for (String id : GenericSharePolicy.SHARE_IDS) {
                List<AccessibilityNodeInfo> byId = root.findAccessibilityNodeInfosByViewId(profile.app + ":id/" + id);
                if (byId != null) for (AccessibilityNodeInfo node : byId) consider(node);
                if (!discoverMissing && !visibleActions.isEmpty()) break;
            }
        }
        if (!profile.defines(VIEWER_PAGER) && profile.defines(ROW_LIST) &&
                (profile.defines(ROW_FOOTER) || visibleActions.isEmpty() || discoverMissing)) readFeedRows();
        // Text indexes miss icon-only click actions and newly localized labels.
        // Only an active request may run this bounded fallback. Idle screen
        // classification and verified direct hits stay on the indexed path.
        if (discoverMissing && visibleActions.isEmpty() && !observed.containsKey(BLOCKED) &&
            !VisibleNodeWalker.walk(root, this::consider)) observed.put(BLOCKED, true);
        observed.put(SHARE, !visibleActions.isEmpty());
        observed.put(ROW_SHARE, !rowActions.isEmpty());
        observed.put(BOTTOM_SHARE, lower != null);
    }

    // Opening media may leave the feed in the same window, with its buttons
    // still marked visible. Even when the viewer hides its toolbar, the feed
    // underneath must not supply the selected item or a fallback action.
    private boolean foregroundViewer() {
        for (String id : profile.terms(VIEWER_ROOT)) {
            List<AccessibilityNodeInfo> layers = root.findAccessibilityNodeInfosByViewId(id);
            if (layers == null) continue;
            for (AccessibilityNodeInfo layer : layers) {
                if (!usable(layer) || !profile.matches(VIEWER_ROOT, layer.getViewIdResourceName()) ||
                    !Rect.intersects(frame, rect(layer))) continue;
                if (viewer != null || !visible(layer, root) || layer.getChildCount() > 12) {
                    observed.put(BLOCKED, true);
                    return true;
                }
                viewer = layer;
            }
        }
        if (viewer == null) return false;
        inspectViewerActions();
        return true;
    }

    private void inspectViewerActions() {
        AccessibilityNodeInfo bar = null;
        for (int i = 0; i < viewer.getChildCount(); i++) {
            AccessibilityNodeInfo child = viewer.getChild(i);
            if (!usable(child) || !profile.matches(VIEWER_ACTIONS, child.getViewIdResourceName()) ||
                !visible(child, root) || !Rect.intersects(frame, rect(child))) continue;
            if (bar != null) { observed.put(BLOCKED, true); return; }
            bar = child;
        }
        // Vote counters can add dozens of decoration nodes. Inspect the live
        // button owners first. A caption-only toolbar retains bounded discovery.
        if (bar != null && profile.defines(VIEWER_PAGER) && bar.getChildCount() <= 12) {
            for (int i = 0; i < bar.getChildCount(); i++) {
                AccessibilityNodeInfo control = bar.getChild(i);
                if (visible(control, bar) && control.isClickable()) consider(control);
            }
        }
        if (bar == null || (rowActions.isEmpty() && !VisibleNodeWalker.walk(bar, 48, this::consider)) ||
                rowActions.size() != 1) {
            observed.put(BLOCKED, true);
            return;
        }
        observed.put(PLAYER, true);
        observed.put(SHARE, true);
        observed.put(ROW_SHARE, false);
        observed.put(SCROLLING_SHARE, false);
    }

    // Some Compose hosts expose the row and its footer to Android's ID index,
    // but no searchable virtual children. Stay in visible, verified footers.
    // The footer only narrows the search. A real Share action is still required.
    private void readActionBars() {
        int remaining = 6;
        for (String id : profile.terms(ROW_ACTIONS)) {
            List<AccessibilityNodeInfo> bars = root.findAccessibilityNodeInfosByViewId(id);
            if (bars == null) continue;
            for (AccessibilityNodeInfo bar : bars) {
                if (!usable(bar) || !profile.matches(ROW_ACTIONS, bar.getViewIdResourceName()) ||
                    !visible(bar, root) || bar.isScrollable()) continue;
                AccessibilityNodeInfo post = bar.getParent();
                if (!usable(post) || !profile.matches(ROW_CONTAINER, post.getViewIdResourceName())) continue;
                if (--remaining < 0 || !VisibleNodeWalker.walk(bar, 48, this::consider)) {
                    observed.put(BLOCKED, true);
                    return;
                }
            }
        }
    }

    private void readFeedRows() {
        Set<AccessibilityNodeInfo> rows = new LinkedHashSet<>();
        boolean inspected = profile.defines(VIEWER_PAGER);
        if (inspected) {
            findRowList(root, 0, new int[]{48}, rows);
            if (viewer != null || observed.containsKey(BLOCKED)) return;
        }
        if (rows.isEmpty()) for (String tag : profile.terms(ROW_FOOTER)) {
            List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(tag);
            if (matches != null) for (AccessibilityNodeInfo footer : matches)
                if (usable(footer)) rows.add(footer.getParent());
        }
        // Some virtual Compose tags are visible in the node tree but have no Android resource index.
        if (rows.isEmpty()) for (String term : profile.terms(ROW_SUMMARY)) {
            for (AccessibilityNodeInfo label : find(root, term)) {
                if (!usable(label)) continue;
                AccessibilityNodeInfo parent = label.getParent();
                if (parent != null && profile.matches(ROW_CONTAINER, parent.getViewIdResourceName())) rows.add(parent);
            }
            if (!rows.isEmpty()) break;
        }
        // When Android exposes neither text nor resource indexes for virtual nodes,
        // follow visible container branches only. Do not walk individual posts.
        if (rows.isEmpty() && !inspected) findRowList(root, 0, new int[]{48}, rows);
        if (rows.size() > 24) { observed.put(BLOCKED, true); return; }
        int actionBudget = 96;
        for (AccessibilityNodeInfo post : rows) {
            if (profile.defines(ROW_MARKER)) {
                // A Share icon may be under a clickable parent. Only inspect the
                // small action branches of a confirmed post, never arbitrary text.
                for (int i = 0; i < post.getChildCount(); i++) {
                    AccessibilityNodeInfo action = post.getChild(i);
                    if (!usable(action) || !action.isClickable() || !action.isEnabled() ||
                        rect(action).height() > frame.height() / 5 || action.getChildCount() > 3) continue;
                    if (--actionBudget < 0) { observed.put(BLOCKED, true); return; }
                    consider(action);
                    for (int j = 0; j < action.getChildCount(); j++) {
                        if (--actionBudget < 0) { observed.put(BLOCKED, true); return; }
                        consider(action.getChild(j));
                    }
                }
                continue;
            }
            if (profile.defines(ROW_HEADER)) {
                if (post != null && post.getChildCount() <= 16)
                    for (int i = 0; i < post.getChildCount(); i++) consider(post.getChild(i));
                continue;
            }
            AccessibilityNodeInfo action = RedditFooterSharePolicy.action(profile, post, frame);
            if (action == null || rowActions.contains(action)) continue;
            rowActions.add(action);
        }
    }

    private void markedRows(AccessibilityNodeInfo list, int depth, int[] budget,
                            Set<AccessibilityNodeInfo> rows) {
        if (depth > 3 || list.getChildCount() > 16) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            if (--budget[0] < 0) { observed.put(BLOCKED, true); return; }
            AccessibilityNodeInfo child = list.getChild(i);
            if (!usable(child)) continue;
            if (child.isScrollable()) {
                markedRows(child, depth + 1, budget, rows);
                continue;
            }
            Rect b = rect(child);
            if (depth == 0 || child.getChildCount() > 28 || !VisiblePostSelection.largeEnough(
                    frame.width(), frame.height(), b.width(), b.height())) continue;
            for (int j = 0; j < child.getChildCount(); j++) {
                if (--budget[0] < 0) { observed.put(BLOCKED, true); return; }
                AccessibilityNodeInfo marker = child.getChild(j);
                if (usable(marker) && profile.matches(ROW_MARKER, marker.getViewIdResourceName())) {
                    rows.add(child);
                    break;
                }
            }
        }
    }

    // Compose can expose names in a visible page while indexing neither the
    // names nor the Share caption. Do not search other pages or list items.
    private boolean singleViewer(AccessibilityNodeInfo node, int depth, int[] budget) {
        if (node == null || depth > 8 || --budget[0] < 0) return false;
        if (!node.isVisibleToUser()) return true;
        if (!usable(node) || node.isScrollable() || node.getChildCount() > 12 ||
                profile.matches(OBSTRUCTING_LAYER, node.getViewIdResourceName())) return false;
        if (profile.matches(VIEWER_ROOT, node.getViewIdResourceName())) {
            if (viewer != null || !visible(node, root) || !Rect.intersects(frame, rect(node))) return false;
            viewer = node;
            return true;
        }
        for (int i = 0; i < node.getChildCount(); i++)
            if (!singleViewer(node.getChild(i), depth + 1, budget)) return false;
        return true;
    }

    private boolean findRowList(AccessibilityNodeInfo branch, int depth, int[] budget,
                                Set<AccessibilityNodeInfo> rows) {
        if (branch == null || depth > 32 || --budget[0] < 0 || !usable(branch)) return false;
        int children = branch.getChildCount();
        if (profile.matches(OBSTRUCTING_LAYER, branch.getViewIdResourceName())) {
            obstruction = branch;
            observed.put(BLOCKED, true);
            return true;
        }
        if (profile.matches(VIEWER_PAGER, branch.getViewIdResourceName())) {
            if (children != 1 || !singleViewer(branch.getChild(0), 0, budget) || viewer == null)
                observed.put(BLOCKED, true);
            return true;
        }
        if (profile.matches(ROW_LIST, branch.getViewIdResourceName())) {
            if (profile.defines(ROW_MARKER)) {
                markedRows(branch, 0, new int[]{72}, rows);
                return true;
            }
            if (children > 32) return true;
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo post = branch.getChild(i);
                if (usable(post) && profile.matches(ROW_CONTAINER, post.getViewIdResourceName())) rows.add(post);
            }
            return true;
        }
        // A pager can host a single visible feed. Never descend into a scrolling
        // collection of individual items while searching for the actual list.
        if (children > 12 || (branch.isScrollable() && children != 1) ||
            profile.matches(ROW_CONTAINER, branch.getViewIdResourceName())) return false;
        for (int i = 0; i < children && budget[0] > 0; i++)
            if (findRowList(branch.getChild(i), depth + 1, budget, rows)) return true;
        return false;
    }

    private void consider(AccessibilityNodeInfo node) {
        if (!usable(node)) return;
        String name = label(node);
        if (profile.matches(BLOCKED, name)) observed.put(BLOCKED, true);
        if (!GenericShareDetector.accepts(profile, node)) return;
        if (!visibleActions.contains(node)) visibleActions.add(node);
        if (profile.sharedRowRole || profile.matches(ROW_SHARE, name)) {
            addOwner(rowActions, node);
            return;
        }
        if (profile.matches(COUNTED_SHARE, name)) observed.put(COUNTED_SHARE, true);
        if (rect(node).centerY() > frame.top + frame.height() * 3 / 4) lower = node;
    }

    @Override public boolean has(Mark mark) {
        readActions();
        Boolean known = observed.get(mark);
        if (known != null) return known;
        boolean match;
        switch (mark) {
            case BLOCKED: case COUNTED_SHARE: match = false; break;
            case WIDE: match = frame.width() > frame.height(); break;
            case SCROLLING_SHARE: match = scrollingShare(); break;
            case TABS: match = indexed(mark) || lower != null && adjacentToolbar(lower, frame); break;
            default: match = indexed(mark);
        }
        observed.put(mark, match);
        return match;
    }

    // A tall photo in a feed can fill the viewport. Check the action's own
    // ancestors, so a separate fixed toolbar is unaffected by a scrolling image.
    private boolean scrollingShare() {
        if (rowActions.size() > 1) return true;
        if (rowActions.isEmpty()) return false;
        AccessibilityNodeInfo parent = rowActions.get(0).getParent();
        for (int depth = 0; parent != null && depth < 8; depth++, parent = parent.getParent()) {
            String name = string(parent.getClassName());
            if (name.endsWith("HorizontalScrollView") || name.endsWith("ViewPager")) continue;
            if (parent.isScrollable() || name.endsWith("ListView") || name.endsWith("RecyclerView"))
                return true;
        }
        return false;
    }

    private boolean indexed(Mark mark) {
        boolean found = false;
        for (String term : profile.terms(mark)) {
            for (AccessibilityNodeInfo n : find(root, term)) {
                if (!usable(n)) continue;
                String name = label(n);
                if (!profile.matches(mark, name) && !(mark == STORY && profile.matches(POSITION, name))) continue;
                if (mark == ACTIVE_TAB && !n.isSelected()) continue;
                if (mark == FULL_MEDIA) {
                    Rect r = rect(n);
                    if (r.width() * 4 < frame.width() * 3 || r.height() * 3 < frame.height() * 2) continue;
                }
                if (mark != ROW_MENU) return true;
                addOwner(rowMenus, n);
                found = true;
            }
        }
        return found;
    }

    // Some apps expose toolbar tabs only as virtual children outside the text index.
    private boolean adjacentToolbar(AccessibilityNodeInfo action, Rect bounds) {
        Rect button = rect(action);
        if (button.centerY() <= bounds.top + bounds.height() * 3 / 4) return false;
        AccessibilityNodeInfo bar = action;
        for (int i = 0; i < 5 && bar != null; i++, bar = bar.getParent()) {
            Rect r = rect(bar);
            if (r.width() * 2 < bounds.width() || r.height() * 4 > bounds.height()) continue;
            AccessibilityNodeInfo parent = bar.getParent();
            if (parent == null || parent.getChildCount() > 8) continue;
            for (int j = 0; j < parent.getChildCount(); j++) {
                AccessibilityNodeInfo sibling = parent.getChild(j);
                if (sibling == null || !sibling.isVisibleToUser()) continue;
                Rect other = rect(sibling);
                if (other.top < button.bottom || other.height() * 4 > bounds.height()) continue;
                if (videoTab(sibling, 0, new int[]{24})) return true;
            }
        }
        return false;
    }

    private boolean videoTab(AccessibilityNodeInfo node, int depth, int[] remaining) {
        if (node == null || --remaining[0] < 0 || !node.isVisibleToUser()) return false;
        String name = label(node);
        if (profile.matches(TABS, name)) return true;
        if (depth < 4) for (int i = 0; remaining[0] > 0 && i < node.getChildCount(); i++)
            if (videoTab(node.getChild(i), depth + 1, remaining)) return true;
        return false;
    }

    private AccessibilityNodeInfo post(AccessibilityNodeInfo action, Rect window, boolean menu) {
        Rect control = rect(action);
        AccessibilityNodeInfo parent = action.getParent();
        for (int i = 0; parent != null && i < 5; i++, parent = parent.getParent()) {
            if (parent.isScrollable() || !parent.isVisibleToUser()) break;
            Rect r = rect(parent);
            // Keep a named footer's own card for the stricter photo check in row().
            // Do not walk past a compact card and accidentally claim the enclosing list.
            boolean namedPost = !menu && profile.defines(ROW_FOOTER) &&
                profile.matches(ROW_CONTAINER, parent.getViewIdResourceName());
            if (!r.intersect(window) || (!namedPost && !VisiblePostSelection.largeEnough(
                    window.width(), window.height(), r.width(), r.height())) ||
                r.height() < control.height() * 2 || parent.getChildCount() < 2) continue;
            if (menu ? r.bottom > control.bottom : r.top < control.top) return parent;
        }
        return null;
    }


    private static void addOwner(List<AccessibilityNodeInfo> list, AccessibilityNodeInfo node) {
        AccessibilityNodeInfo action = LiveControl.owner(node);
        if (action != null && !list.contains(action)) list.add(action);
    }

    private static final class Row {
        final AccessibilityNodeInfo scope;
        final boolean menu;
        final List<AccessibilityNodeInfo> body = new ArrayList<>();
        final Rect bounds;
        Row(AccessibilityNodeInfo scope, boolean menu) {
            this.scope = scope;
            this.menu = menu;
            bounds = rect(scope);
        }
    }

    // Keep action lookup local to the footer. Use only its associated header and body
    // to decide which visible post owns it, including after a scroll or menu reflow.
    private Row splitRow(AccessibilityNodeInfo anchor) {
        if (!profile.defines(ROW_HEADER)) return null;
        AccessibilityNodeInfo footer = anchor.getParent();
        if (!usable(footer) || !profile.matches(ROW_CONTAINER, footer.getViewIdResourceName())) return null;
        AccessibilityNodeInfo list = footer.getParent();
        if (!usable(list) || !profile.matches(ROW_LIST, list.getViewIdResourceName()) ||
            list.getChildCount() > 32) return null;
        Row row = new Row(footer, false);
        for (int i = 0; i < list.getChildCount(); i++) {
            AccessibilityNodeInfo part = list.getChild(i);
            if (!usable(part) || !profile.matches(ROW_CONTAINER, part.getViewIdResourceName())) continue;
            Rect b = rect(part);
            if (b.bottom <= row.bounds.top && b.height() > 0) row.body.add(part);
        }
        row.body.sort((a, b) -> Integer.compare(rect(b).bottom, rect(a).bottom));
        boolean header = false;
        for (int i = 0; i < row.body.size(); i++) {
            AccessibilityNodeInfo part = row.body.get(i);
            Rect bounds = rect(part);
            if (i >= 8 || part.getChildCount() > 16 || bounds.bottom > row.bounds.top ||
                row.bounds.top - bounds.bottom > row.bounds.height() / 2) return null;
            for (int j = 0; j < part.getChildCount(); j++) {
                AccessibilityNodeInfo child = part.getChild(j);
                if (!usable(child)) continue;
                if (GenericShareDetector.accepts(profile, child)) return null;
                if (profile.matches(ROW_HEADER, child.getViewIdResourceName())) header = true;
            }
            row.bounds.union(bounds);
            if (header) {
                row.body.subList(i + 1, row.body.size()).clear();
                java.util.Collections.reverse(row.body);
                return row;
            }
        }
        return null;
    }

    private Row row(View arrow, boolean canUseMenu) {
        if (canUseMenu) has(ROW_MENU);
        List<Row> rows = new ArrayList<>();
        List<int[]> boxes = new ArrayList<>();
        for (int pass = 0; pass < (canUseMenu ? 2 : 1); pass++) {
            List<AccessibilityNodeInfo> anchors = pass == 0 ? rowActions : rowMenus;
            if (anchors.size() > 48) return null;
            List<int[]> centers = null;
            if (anchors.size() > 1) {
                centers = new ArrayList<>(anchors.size());
                for (AccessibilityNodeInfo node : anchors) {
                    if (!visible(node, root)) continue;
                    Rect bounds = rect(node);
                    centers.add(new int[]{bounds.centerX(), bounds.centerY()});
                }
            }
            for (AccessibilityNodeInfo anchor : anchors) {
                if (!visible(anchor, root)) continue;
                Row group = pass == 0 ? splitRow(anchor) : null;
                AccessibilityNodeInfo owner = group == null ? post(anchor, frame, pass == 1) : group.scope;
                if (owner == null) continue;
                if (group == null) group = new Row(owner, pass == 1);
                // Multiple labels may describe the same row. The actual action
                // must still be unique when LiveControl asks for it in this row.
                boolean known = false;
                for (Row row : rows) if (row.scope.equals(owner)) { known = true; break; }
                if (known) continue;
                Rect bounds = group.bounds;
                if (centers != null && !VisiblePostSelection.ownsOneAction(bounds.left, bounds.top,
                        bounds.right, bounds.bottom, centers)) continue;
                rows.add(group);
                boxes.add(new int[]{bounds.left, bounds.top, bounds.right, bounds.bottom});
            }
        }
        Rect button = ControlWindow.overlayBounds(arrow);
        int index = VisiblePostSelection.choose(frame.left, frame.top, frame.right, frame.bottom,
            button.centerX(), button.centerY(), boxes, i -> profile.defines(ROW_FOOTER) &&
                !rows.get(i).menu && RedditFooterSharePolicy.photoUnderButton(
                    profile, rows.get(i).scope, frame, button));
        return index < 0 ? null : rows.get(index);
    }

    private RegisteredPost item(RegisteredPost.Inspection inspection, View arrow,
                                ApplicationRegistry.Choice choice) {
        ControlProfile.LayoutRule layout = choice.layout;
        boolean feed = layout.flow.screen == Screen.FEED;
        Row row = feed ? row(arrow, layout.allowMenu) : new Row(viewer == null ? root : viewer, false);
        if (row == null) return null;
        EvidenceReader reader = new EvidenceReader(row.scope, choice);
        for (AccessibilityNodeInfo part : row.body) {
            if (!reader.readPart(inspection, part, true)) return null;
        }
        if (!reader.read(inspection) || reader.count < 0 || MediaLinks.AMBIGUOUS.equals(reader.key))
            return null;
        if (feed && profile.defines(ROW_FOOTER) && profile.matches(ROW_CONTAINER, row.scope.getViewIdResourceName())) {
            AccessibilityNodeInfo action = RedditFooterSharePolicy.action(profile, row.scope, frame);
            if (action != null) reader.clues.add(ControlProfile.normalize(
                RedditFooterSharePolicy.postKey(action.getParent())));
        }
        String clues = String.join("\n", reader.clues);
        String clue = fingerprint(reader.key.isEmpty() ? clues : reader.key + "\n" + clues);
        ControlRoute route = layout.flow.route;
        if (row.menu || !feed && layout.allowMenu && !reader.share) {
            if (clue.isEmpty()) return null;
            route = reader.nested ? ControlRoute.MORE_SHARE_COPY : ControlRoute.MORE_COPY;
        }
        Proof proof = new Proof(layout, route, clue, reader.key, reader.count);
        return new RegisteredPost(choice, row.scope, proof);
    }

    /** Gather only immutable evidence. A named video or photo permalink can
     * establish viewer identity without inspecting the comments or all nodes.
     * Observations of the same unchanged item cannot promote a position. */
    private final class EvidenceReader {
        final AccessibilityNodeInfo scope;
        final ApplicationRegistry.Choice choice;
        final Set<String> clues = new LinkedHashSet<>();
        String key = "";
        int count;
        boolean share, nested;

        EvidenceReader(AccessibilityNodeInfo scope, ApplicationRegistry.Choice choice) {
            this.scope = scope;
            this.choice = choice;
        }

        boolean read(RegisteredPost.Inspection inspection) {
            ControlProfile.LayoutRule layout = choice.layout;
            if (layout.flow.screen != Screen.FEED && !layout.allowMenu) {
                // Use only explicitly named identifiers. URLs in captions or
                // comments cannot be used to identify the selected item.
                for (AccessibilityNodeInfo node : find(scope, "https://"))
                    if (usable(node) && visible(node, scope)) collectKey(node);
                if (!key.isEmpty()) {
                    if (visibleActions.size() > 1) return false;
                    return true;
                }
            }
            return readPart(inspection, scope, false);
        }

        boolean readPart(RegisteredPost.Inspection inspection, AccessibilityNodeInfo part, boolean sibling) {
            ControlProfile.LayoutRule layout = choice.layout;
            inspection.scanned = true;
            return VisibleNodeWalker.walk(part, n -> {
                inspection.visits++;
                if (!usable(n)) return;
                collectKey(n);
                String raw = label(n);
                if (raw.isEmpty()) return;
                if (sibling && raw.length() >= 3 && raw.length() <= 180 && clues.size() < 3 &&
                    !n.isClickable() && !profile.matches(EXCLUDE, raw) && !GenericShareDetector.accepts(profile, n))
                    clues.add(ControlProfile.normalize(raw));
                if (layout.flow.screen == Screen.FEED) {
                    int total = profile.albumCount(raw);
                    if (total > 0) count = count == 0 || count == total ? total : -1;
                }
                if (layout.allowMenu) {
                    share |= matches(choice, Step.SHARE, n, false, false);
                    nested |= profile.matches(NESTED_MENU, raw);
                }
                if (!layout.textClues) return;
                if (viewer != null && clues.size() < 3 && profile.matches(ITEM_LABEL, raw)) {
                    clues.add(ControlProfile.normalize(raw));
                    return;
                }
                if (layout.flow.screen == Screen.STORY && profile.matches(POSITION, raw)) {
                    clues.add(ControlProfile.normalize(raw));
                    return;
                }
                if (clues.size() >= 3 || raw.length() < 9 || raw.length() > 2000) return;
                if (profile.matches(OWNER, raw) ||
                    (string(n.getText()).length() >= 15 && !n.isClickable() &&
                     !GenericShareDetector.accepts(profile, n) && !profile.matches(EXCLUDE, raw))) {
                    String lower = ControlProfile.normalize(raw);
                    clues.add(lower.substring(0, Math.min(180, lower.length())));
                }
            });
        }

        private void collectKey(AccessibilityNodeInfo n) {
            key = MediaLinks.mergeKeys(key, profile.selectionKey(string(n.getViewIdResourceName()),
                string(n.getContentDescription()), string(n.getText())));
        }
    }

    private static String fingerprint(String text) {
        if (text.isEmpty()) return "";
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12; i++) hex.append(Integer.toHexString((hash[i] & 255) + 256).substring(1));
            return "item:" + hex;
        } catch (Exception missing) { return ""; }
    }
}
