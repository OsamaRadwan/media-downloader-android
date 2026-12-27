package com.codex.mediadownloader;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import static com.codex.mediadownloader.ControlRequest.Step;
import static com.codex.mediadownloader.ControlWindow.string;

/** One short-lived request. All work, including timers and replies, is bound to
 * this instance and its current generation. No activity or window node is stored. */
final class CaptureFlow {
    final ControlRequest request;
    final String workflow;
    ControlRoute route;
    final List<Step> observed = new ArrayList<>();
    // Dispatched actions alone do not establish UI support.
    final java.util.EnumSet<Step> confirmed = java.util.EnumSet.noneOf(Step.class);
    final EnumMap<Step, String> selectors = new EnumMap<>(Step.class);
    final EnumMap<Step, String> parents = new EnumMap<>(Step.class);
    private final OverlayAccessibilityService host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<LiveControl.Sample> attempts = new ArrayList<>();
    private final ShareReceiverActivity.Destination destination = this::receive;
    private final View overlay;
    private final ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener changed = this::clipboardChanged;
    private ControlRoute.CopyWindow openingCopy;
    private ControlRoute.CopyChannel copyChannel;
    private boolean channelVia;
    private int channelSheetWindow = -1;
    private int channelReads;
    private String clipboardState = "pending";
    private int earlyChecks;
    private boolean earlyClick;
    private String earlyResult = "none";
    private long earlyMs, sourceCheckUs, clipboardMs, copyMs, shareMs;
    private final Runnable check = this::inspect;
    private boolean finished, focused;
    private int checks, destinationMisses, sheetWindow = -1;
    private int missingReceiverWindow = -1;
    private int menuLookups;
    private long menuNanos, menuVisits, menuChecks;
    private int pendingTile = -1, tileChecks;
    private String pendingCopyKey = "";
    private long earliest, nextCheck, waitingFrom;
    private boolean copied, dismissed;
    int revision;
    ApplicationRegistry.Choice pin;
    boolean story, rotatingMenu, allowShareVia;
    private ControlTargeting.Box previousTile;
    private int rotatingWindow = -1, rotationChecks;
    int album;
    RedditSelection redditSelection;
    String evidence = "";

    CaptureFlow(OverlayAccessibilityService host, View button, ControlRequest request,
                ControlRoute route, int revision) {
        this.host = host;
        this.overlay = button;
        this.request = request;
        this.route = route;
        this.revision = revision;
        workflow = request.source.screen + "|" + revision + "|" +
            (revision == 0 ? route.name() : "PROFILE");
        clipboard = host.getSystemService(ClipboardManager.class);
    }

    static long now() { return SystemClock.elapsedRealtime(); }
    boolean current(int token) { return !finished && request.isCurrent(token); }
    int generation() { return request.generation(); }

    void after(long delay, Runnable task) {
        int token = generation();
        handler.postDelayed(() -> {
            if (!current(token)) return;
            if (request.expired(now())) { fail("timeout"); return; }
            try { task.run(); }
            catch (RuntimeException error) { fail("window_unavailable"); }
        }, delay);
    }

    void armDeadline() {
        int token = generation();
        handler.postDelayed(() -> {
            if (current(token)) fail("timeout");
        }, Math.max(1, request.deadline() - now() + 1));
    }

    boolean dispatch(LiveControl control, Step role) {
        return dispatch(control, role, false);
    }

    private boolean dispatch(LiveControl control, Step role, boolean early) {
        if (finished || !request.active()) {
            if (!finished) fail(request.failure());
            return false;
        }
        if (role == Step.RECEIVE) {
            missingReceiverWindow = -1;
            ShareReceiverActivity.expect(destination);
        }
        LiveControl.Sample sample = control.dispatch(role == Step.COPY ? 5000 : 4000, early);
        if (sample == null) {
            if (early && request.step() == Step.SHARE && "changed_before_action".equals(control.failure())) {
                // The first view was transient. This step has not been armed.
                wake(0);
                return false;
            }
            if (role == Step.RECEIVE) ShareReceiverActivity.clear(destination);
            if (role == Step.RECEIVE && missingReceiverWindow >= 0 && request.step() != role &&
                "media_changed".equals(control.failure())) {
                // The list briefly had no clickable destination. This attempt
                // never armed a click. Use the same budget as an empty preview.
                if (!awaitDestination(Step.RECEIVE, "not_visible")) manualDestination(request.step());
                return false;
            }
            if ("changed_before_action".equals(control.failure()) && checks < 3 &&
                request.step() != role && (request.step() == Step.SHARE ||
                request.step() == Step.MORE || request.step() == Step.VIA)) {
                // Validation aborted before dispatch. Reacquire the menu action
                // from scratch when the window settles. Never repeat a click.
                waitForTransition();
            } else fail(control.failure());
            return false;
        }
        attempts.add(sample);
        selectors.put(role, control.selector());
        parents.put(role, control.parentSelector());
        if (role != Step.REVEAL) observed.add(role);
        armDeadline();
        waitingFrom = now();
        openingCopy = route.copyWindow(role, revision, story, rotatingMenu, request.originWindow, waitingFrom);
        if (early) {
            earlyClick = true;
            earlyResult = "clicked";
        }
        if (role == Step.SHARE) shareMs = waitingFrom - request.started;
        if (role == Step.COPY) copyMs = waitingFrom - request.started;
        if (role == Step.RECEIVE || role == Step.REVEAL) return true;
        checks = 0;
        handler.removeCallbacks(check);
        nextCheck = 0;
        if (role == Step.COPY) {
            boolean combined = ControlNames.copyChannelId(selectors.get(role)) ||
                ControlNames.copyChannelId(parents.get(role));
            if (combined) {
                copyChannel = new ControlRoute.CopyChannel();
                earliest = waitingFrom + copyChannel.next(0);
            } else focusClipboard();
        } else {
            // Wait for Android's application-window list to include an opening dialog.
            // Source menus animate into place. Reading mid-animation can
            // produce two different bounds for the very same Copy action.
            // Some source apps rotate to their portrait Share sheet first.
            // Let Android finish that transition before resolving the menu.
            earliest = waitingFrom + ControlRoute.CopyWindow.NORMAL_MS + rotationDelay();
        }
        wake(0);
        return true;
    }

    private int rotationDelay() {
        return rotatingMenu ? Math.min(700,
            host.getResources().getInteger(android.R.integer.config_mediumAnimTime)) : 0;
    }

    private void focusClipboard() {
        if (focused) return;
        clipboard.addPrimaryClipChangedListener(changed);
        focused = true;
        host.clipboardFocus(true);
        earliest = now() + 35;
    }

    private void clipboardChanged() {
        // A real change can preempt the fallback timer. read() still requires
        // focus, one fresh item and a valid source before it can be submitted.
        if (finished || !focused || copied || request.step() != Step.COPY) return;
        if (overlay.hasWindowFocus()) earliest = now();
        wake(0);
    }

    private void wake(long delay) {
        if (finished || !request.active() || request.step() == Step.SUBMIT ||
            request.step() == Step.SELECT ||
            request.step() == Step.REVEAL || request.step() == Step.RECEIVE) return;
        long when = Math.max(earliest, now() + delay);
        if (nextCheck != 0 && nextCheck <= when) return;
        handler.removeCallbacks(check);
        nextCheck = when;
        handler.postDelayed(check, Math.max(0, when - now()));
    }

    void event(int type, String pkg, int window) {
        if (finished || request.step() == Step.SUBMIT) return;
        boolean own = host.getPackageName().equals(pkg);
        boolean source = request.source.app.equals(pkg);
        if (!source && !own && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            AccessibilityNodeInfo root = host.getRootInActiveWindow();
            if (root != null) {
                String active = string(root.getPackageName());
                if (!request.allowsWindow(active, ControlWindow.chooser(root),
                    host.getPackageName().equals(active), "com.android.systemui".equals(active))) {
                    fail("unexpected_window");
                    return;
                }
            }
        }
        if (source && openingCopy != null && request.step() == Step.SHARE &&
                (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                 type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)) {
            long first = openingCopy.signal(window, now());
            if (first > 0) {
                earliest = first;
                wake(0);
                return;
            }
        }
        if (source || own || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) wake(45);
    }

    private void inspect() {
        nextCheck = 0;
        if (finished || !request.active() || request.step() == Step.SUBMIT) return;
        if (request.expired(now())) { fail("timeout"); return; }
        try {
            if (request.needsLiveInstagramSelection() && host.instagramMoved()) {
                fail("media_changed");
                return;
            }
            if (!host.captureAllowed(request)) { fail("unavailable"); return; }
            if (request.step() == Step.COPY) read();
            else menu();
        } catch (SecurityException denied) {
            fail("permission");
        } catch (RuntimeException error) {
            Log.w("MediaDownloader", "Capture exception " + error.getClass().getSimpleName());
            fail("window_unavailable");
        }
    }

    private MenuItems inspectMenu(AccessibilityNodeInfo root, boolean chooser, Step role, Step previous) {
        return inspectMenu(root, chooser, role, previous, false);
    }

    private MenuItems inspectMenu(AccessibilityNodeInfo root, boolean chooser, Step role, Step previous,
                                  boolean indexedOnly) {
        long start = System.nanoTime();
        VisibleNodeWalker.Meter meter = VisibleNodeWalker.meter();
        long visits = meter.visited, checked = meter.semanticChecks;
        try {
            return new MenuItems(root, chooser, role, previous, indexedOnly);
        } finally {
            menuLookups++;
            menuNanos += System.nanoTime() - start;
            menuVisits += meter.visited - visits;
            menuChecks += meter.semanticChecks - checked;
        }
    }

    private boolean sameAction(AccessibilityNodeInfo active, AccessibilityNodeInfo node, Step role,
                               Step previous, boolean chooser, boolean preferVia) {
        MenuItems now = inspectMenu(active, chooser, preferVia ? Step.COPY : role, previous);
        if (preferVia && !now.channelViaChoice) return false;
        if (chooser && role == Step.RECEIVE && now.complete && now.chosen == null &&
            now.selected == null && !now.ambiguous()) {
            missingReceiverWindow = active.getWindowId();
            return false;
        }
        if (!now.complete || now.ambiguous() || now.chosen != role || now.selected == null) return false;
        if (node.equals(now.selected)) return true;
        if (chooser && role == Step.RECEIVE) {
            // A two-line receiver can expose a different caption during layout.
            // Match the same clickable tile used for selection and dispatch.
            AccessibilityNodeInfo tile = ShareReceiverActivity.tile(node);
            return tile != null && tile.equals(ShareReceiverActivity.tile(now.selected));
        }
        LiveControl.Identity id = n -> host.matchesMenuControl(n, role, chooser);
        AccessibilityNodeInfo a = LiveControl.actionGroup(node, id);
        return a != null && a.equals(LiveControl.actionGroup(now.selected, id));
    }

    private void waitForTransition() {
        if (finished) return;
        // Events wake the request sooner. These finite observations also cover
        // delayed or absent accessibility and clipboard notifications.
        earliest = Math.max(earliest, now() + (pendingTile >= 0 ? 100 : 70));
        if (++checks <= 6) wake(Math.min(700, 90L << Math.min(checks, 3)));
        else if (now() < request.deadline() - 130) wake(request.deadline() - now() - 100);
    }

    private boolean awaitDestination(Step required, String reason) {
        long time = now();
        long delay = ControlRoute.destinationDelay(required, reason, destinationMisses,
            request.deadline() - time);
        if (delay <= 0) return false;
        // Throttle bursts of events. Only a fresh, fully checked target can
        // dispatch. Never keep a tile or its bounds between observations.
        destinationMisses++;
        earliest = time + delay;
        wake(0);
        return true;
    }

    private static boolean menuOwner(AccessibilityNodeInfo node) {
        for (int depth = 0; node != null && depth < 8; depth++, node = node.getParent()) {
            String id = ControlWindow.resource(node).toLowerCase(java.util.Locale.ROOT);
            String role = string(node.getClassName());
            if (id.contains("menu") || id.contains("sheet") || id.contains("popup") ||
                role.endsWith("Dialog") || role.endsWith("PopupWindow")) return true;
        }
        return false;
    }

    private void menu() {
        long started = System.nanoTime();
        AccessibilityNodeInfo root = host.getRootInActiveWindow();
        long time = now();
        boolean early = openingCopy != null && time < openingCopy.normalAt();
        if (early) {
            // Always restore the ordinary deadline before examining the new
            // window. A miss gets exactly the original, complete menu search.
            earliest = openingCopy.normalAt();
            if (!openingCopy.take(root == null ? -1 : root.getWindowId(), time) ||
                    !request.source.app.equals(string(root.getPackageName()))) {
                wake(0);
                return;
            }
            earlyChecks++;
            earlyMs = time - waitingFrom;
            earlyResult = "unsettled";
        }
        if (root == null) { waitForTransition(); return; }
        String pkg = string(root.getPackageName());
        Step previous = request.step();
        // A visible, named receiver already belongs to a concrete system list.
        // On a miss still recognize the preview and wait for Android as before.
        MenuItems receiver = revision > 0 && ControlWindow.resolverPackage(pkg) &&
            route.onSharesheet(previous) == Step.RECEIVE ?
            inspectMenu(root, true, Step.RECEIVE, previous) : null;
        boolean chooser = receiver != null && ShareReceiverActivity.inResolverList(root, receiver.selected) ||
            ControlWindow.chooser(root);
        if (missingReceiverWindow >= 0 && (!chooser || root.getWindowId() != missingReceiverWindow)) {
            fail("unexpected_window");
            return;
        }
        if (!request.source.app.equals(pkg) && !chooser) {
            if (host.getPackageName().equals(pkg) && host.isCaptureOverlay(root)) {
                waitForTransition();
                return;
            }
            fail("unexpected_window");
            return;
        }
        Step required = route.next(previous);
        if (required == null && route != ControlRoute.AUTO) { fail("unsupported_workflow"); return; }
        if (required == Step.RECEIVE && !chooser) { waitForTransition(); return; }
        if (channelVia && previous == Step.VIA && !chooser) { waitForTransition(); return; }
        if (revision > 0 && chooser) required = route.onSharesheet(previous);
        if (chooser && required != null && required != Step.COPY && required != Step.RECEIVE) {
            fail("unexpected_window");
            return;
        }
        MenuItems items = receiver != null && chooser && required == Step.RECEIVE ? receiver :
            inspectMenu(root, chooser, required, previous, early);
        if (early) {
            if (!items.complete || items.chosen != Step.COPY || items.ambiguous() ||
                    allowShareVia && channelTile(items.selected) ||
                    LiveControl.owner(items.selected) == null) {
                earlyResult = !items.complete ? "not_ready" : items.ambiguous() ? "ambiguous" : "no_owner";
                wake(0);
                return;
            }
            earlyResult = "candidate";
        }
        if (revision > 0 && !chooser && required != null && items.complete && !items.ambiguous() && items.chosen == null) {
            // A previous menu may have been rearranged. Inspect the other
            // allowed roles only on a miss, before dispatching any action.
            MenuItems fallback = inspectMenu(root, chooser, null, previous);
            if (fallback.chosen != null && ControlRoute.allows(observed, fallback.chosen)) {
                items = fallback;
                required = null;
                route = ControlRoute.AUTO;
            }
        }
        if (chooser && (required == Step.RECEIVE || required == null && items.chosen != Step.COPY)) {
            String reason = !items.complete ? "incomplete" : items.ambiguous() ? "competing" :
                request.expectedKey.isEmpty() ? "identity_unavailable" : items.selected == null ? "not_visible" :
                ShareReceiverActivity.unambiguous(host, root, items.selected) ? "" : "unverified";
            if (!reason.isEmpty()) {
                if (awaitDestination(required, reason)) return;
                String event = "screen=" + request.source.screen + " manual=" + reason;
                Log.i("MediaDownloader", "Chooser " + event);
                DiagnosticsStore.trace(host, "control.chooser", event);
                manualDestination(previous);
                return;
            }
        }
        boolean incomplete = !items.complete || items.ambiguous();
        if (pendingTile >= 0 || incomplete) {
            // Reacquire by role and window. A single named button must retain
            // its own selector. A nested pair must still describe one tile.
            boolean pair = items.complete && !chooser && items.nestedCopyTile();
            boolean same = pendingTile < 0 || root.getWindowId() == pendingTile;
            boolean matches = pendingCopyKey.isEmpty() ? pair :
                !chooser && !incomplete && pendingCopyKey.equals(items.singleCopyKey());
            boolean recheck = incomplete && matches && same && canRecheckTile();
            String result = recheck ? "settling" : !incomplete && matches && same ? "settled" : "rejected";
            String event = "screen=" + request.source.screen + " labels=" + items.copyLabels +
                " pair=" + pair + " sameWindow=" + same + " complete=" + items.complete +
                " rechecks=" + tileChecks + " result=" + result;
            DiagnosticsStore.trace(host, "control.menu", event);
            Log.i("MediaDownloader", "Menu " + event);
            if (recheck) {
                recheckTile(root.getWindowId());
                return;
            }
            if (incomplete || !matches || !same) { fail("ambiguous_target"); return; }
        }
        Step target = items.chosen;
        if (target == null) {
            if (now() >= request.deadline() - 140) fail("missing_menu_control");
            else waitForTransition();
            return;
        }
        if (revision > 0 && !ControlRoute.allows(observed, target)) { fail("unsupported_workflow"); return; }
        int window = root.getWindowId();
        if ((revision > 0 || target == Step.VIA && allowShareVia) && !chooser && window == request.originWindow &&
            !items.separateMenu && !menuOwner(items.selected)) {
            // A pre-existing Copy action on the original post is not a
            // transition. Wait for the declared sheet instead of probing it.
            waitForTransition();
            return;
        }
        if (window == request.originWindow && previous == Step.MORE &&
            target == Step.SHARE && !items.separateMenu) {
            waitForTransition();
            return;
        }
        if (rotatingMenu && target == Step.COPY && !chooser) {
            // The app may change orientation halfway through opening the sheet.
            // Reacquire the named tile twice in one stable window. Geometry
            // only gates stability and never supplies an activation point.
            ControlTargeting.Box current = ControlWindow.box(items.selected);
            if (current == null || rotatingWindow != window || !current.same(previousTile)) {
                if (++rotationChecks > 4) { fail("changed_before_action"); return; }
                rotatingWindow = window;
                previousTile = current;
                earliest = now() + 165;
                wake(0);
                return;
            }
        }
        sheetWindow = window;
        dismissed = false;
        AccessibilityNodeInfo candidate = items.selected;
        boolean preferVia = items.channelViaChoice;
        if (channelVia && target == Step.COPY &&
                (!chooser || !ControlNames.systemCopyId(ControlWindow.resource(candidate)))) {
            waitForTransition();
            return;
        }
        LiveControl control = new LiveControl(host, overlay, request, root, root, target,
            workflow, false, false, started, () -> candidate,
            node -> host.matchesMenuControl(node, target, chooser),
            (active, node) -> active.getWindowId() == window &&
                (!request.needsLiveInstagramSelection() || !host.instagramMoved()) && host.captureAllowed(request) &&
                (revision == 0 && !preferVia || sameAction(active, node, target, previous, chooser, preferVia)) &&
                (!channelVia || target != Step.COPY || ControlNames.systemCopyId(ControlWindow.resource(node))) &&
                (target == Step.RECEIVE ? chooser && ShareReceiverActivity.unambiguous(host, active, node) :
                    request.source.app.equals(string(active.getPackageName())) ||
                    chooser && ControlWindow.chooser(active)));
        if (!control.locate()) {
            if (early) {
                earlyResult = control.failure();
                wake(0);
                return;
            }
            if (chooser && target == Step.RECEIVE && "target_obscured".equals(control.failure())) {
                // A collapsed Sharesheet can leave the caption under the navigation
                // bar. Keep the request alive for a manual choice, without a tap.
                manualDestination(previous);
            } else if (!chooser && target == Step.COPY && "ambiguous_target".equals(control.failure()) &&
                    canRecheckTile() && (items.nestedCopyTile() || !items.singleCopyKey().isEmpty())) {
                // A neighbouring action can still overlap the named button on
                // the opening frame. No Copy was dispatched. Retain no node or
                // position and do not relax either validation on the next pass.
                pendingCopyKey = items.singleCopyKey();
                recheckTile(window);
            } else if ("target_obscured".equals(control.failure()) && checks < 3) waitForTransition();
            else fail(control.failure());
            return;
        }
        if ((target == Step.COPY || target == Step.RECEIVE) && request.needsLiveInstagramSelection()) {
            long startedCheck = System.nanoTime();
            boolean unchanged = host.instagramBeforeCopy(this, root);
            sourceCheckUs += (System.nanoTime() - startedCheck) / 1000L;
            if (!unchanged) { fail("media_changed"); return; }
        }
        transition(previous, target.name());
        if (dispatch(control, target, early)) {
            if (preferVia) {
                channelVia = true;
                channelSheetWindow = window;
            }
            if (allowShareVia && target == Step.VIA && route == ControlRoute.SHARE_COPY)
                route = ControlRoute.SHARE_VIA_COPY;
            pendingTile = -1;
            pendingCopyKey = "";
            tileChecks = 0;
        }
    }

    private void manualDestination(Step previous) {
        if (revision > 0 && !ControlRoute.allows(observed, Step.RECEIVE)) {
            fail("unsupported_workflow");
            return;
        }
        if (!request.arm(Step.RECEIVE, now(), 11000, 0) ||
            !request.dispatchOnce(request.generation(), now())) { fail("timeout"); return; }
        transition(previous, "manual_destination");
        observed.add(Step.RECEIVE);
        ShareReceiverActivity.expect(destination);
        armDeadline();
        android.widget.Toast.makeText(host, "Select Download with Media Downloader",
            android.widget.Toast.LENGTH_LONG).show();
    }

    private boolean canRecheckTile() {
        return tileChecks < 2 && now() + 180 < request.deadline();
    }

    private void recheckTile(int window) {
        pendingTile = window;
        tileChecks++;
        waitForTransition();
    }

    private static boolean channelTile(AccessibilityNodeInfo node) {
        if (node == null) return false;
        boolean own = ControlNames.copyChannelId(ControlWindow.resource(node));
        if (!own && node.isClickable()) return false;
        AccessibilityNodeInfo tile = own ? node : node.getParent();
        return tile != null && LiveControl.copyChannel(tile);
    }

    private final class MenuItems {
        final EnumMap<Step, AccessibilityNodeInfo> nodes = new EnumMap<>(Step.class);
        final EnumMap<Step, ShareActionChooser> actions = new EnumMap<>(Step.class);
        boolean complete, separateMenu, channelViaChoice;
        Step chosen;
        AccessibilityNodeInfo selected, firstCopy, secondCopy;
        int copyLabels;
        private void copyLabel(AccessibilityNodeInfo label) {
            if (++copyLabels == 1) firstCopy = label;
            else if (copyLabels == 2) secondCopy = label;
        }
        // A text query and a bounded traversal can encounter the same two
        // labels in either order. Prefer the directly named action even if
        // only its non-clickable caption has a resource ID.
        private AccessibilityNodeInfo copyCandidate(AccessibilityNodeInfo current, AccessibilityNodeInfo next) {
            return current != null && current.isClickable() ? current : next;
        }
        private String singleCopyKey() {
            if (chosen != Step.COPY || copyLabels != 1 || !firstCopy.isClickable() ||
                !firstCopy.isEnabled()) return "";
            String id = ControlWindow.resource(firstCopy);
            if (!id.isEmpty()) return id;
            AccessibilityNodeInfo group = firstCopy.getParent();
            if (group == null || group.isClickable() || group.isScrollable() ||
                group.getChildCount() > 16) return "";
            return ControlNames.copyInGroup(ControlWindow.resource(group),
                string(firstCopy.getContentDescription()), string(firstCopy.getText()));
        }
        private boolean nestedCopyTile() {
            if (chosen != Step.COPY || copyLabels != 2 ||
                firstCopy.isClickable() == secondCopy.isClickable()) return false;
            AccessibilityNodeInfo icon = firstCopy.isClickable() ? firstCopy : secondCopy;
            AccessibilityNodeInfo caption = firstCopy.isClickable() ? secondCopy : firstCopy;
            // A caption entering from below can be clipped or smaller than the
            // minimum click guard. Do not use its geometry to authorize a wait.
            AccessibilityNodeInfo tile = caption.getParent();
            if (tile != null && !tile.isClickable()) {
                // A Share sheet can repeat the Copy tile ID on an inset icon.
                // While opening, the icon can be too small to resolve its owner.
                // Wait only for the same named ancestor, never for sibling tiles.
                String id = ControlWindow.resource(icon);
                for (int depth = 0; tile != null && !tile.isClickable() && depth < 2; depth++) {
                    boolean interactive = tile.isScrollable() || tile.isEditable() || tile.isPassword() ||
                        tile.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                    if (!ControlWindow.visible(tile, icon) ||
                        !ShareActionHierarchyPolicy.canRecheckCopyIcon(id, ControlWindow.resource(caption),
                            tile.getChildCount(), interactive)) return false;
                    tile = tile.getParent();
                }
                if (!icon.equals(tile)) return false;
            }
            if (tile == null || !tile.isClickable() || tile.isScrollable() ||
                tile.getChildCount() > 4) return false;
            // The tile itself may carry the action name as well as its caption.
            if (icon.equals(tile)) return true;
            AccessibilityNodeInfo parent = icon.getParent();
            for (int i = 0; parent != null && i < 3; i++, parent = parent.getParent()) {
                if (parent.equals(tile)) return true;
                if (parent.isClickable() || parent.isScrollable() || parent.getChildCount() != 1)
                    return false;
            }
            return false;
        }
        MenuItems(AccessibilityNodeInfo root, boolean chooser, Step required, Step previous,
                  boolean indexedOnly) {
            // Keep the fast indexed Copy path. Opted-in profiles can find Share via in
            // the same bounded menu pass when the post exposes no direct Copy action.
            boolean tryVia = allowShareVia && route == ControlRoute.SHARE_COPY && previous == Step.SHARE &&
                required == Step.COPY && !chooser && !indexedOnly;
            Step[] roles = tryVia ? new Step[]{Step.COPY, Step.VIA} : required != null ? new Step[]{required} :
                chooser ? new Step[]{Step.COPY, Step.RECEIVE} :
                previous == Step.MORE ? new Step[]{Step.COPY, Step.SHARE} :
                previous == Step.VIA ? new Step[]{Step.COPY} : new Step[]{Step.COPY, Step.VIA};
            if (required == Step.RECEIVE && chooser) {
                // No need to traverse the preview, contacts or other share targets.
                List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText("Media Downloader");
                if (found == null || found.size() > 16) return;
                ShareActionChooser choices = new ShareActionChooser();
                for (AccessibilityNodeInfo node : found) {
                    if (!ControlWindow.visible(node, root) ||
                        !host.matchesMenuControl(node, Step.RECEIVE, true)) continue;
                    AccessibilityNodeInfo owner = ShareReceiverActivity.tile(node);
                    if (owner == null) continue;
                    choices.offer(owner);
                    if (selected == null || ControlWindow.resource(node).endsWith(":id/text2"))
                        selected = node;
                }
                if (selected != null) {
                    actions.put(Step.RECEIVE, choices);
                    chosen = Step.RECEIVE;
                }
                complete = true;
                return;
            }
            if (required == Step.COPY && !chooser) {
                // A scoped text query avoids materialising the whole contact list
                // in common menus. Inspect every matching action, in any order.
                // A single sheet can contain translated and untranslated
                // controls. Group the same tile across indexes before deciding.
                java.util.Set<AccessibilityNodeInfo> found = new java.util.LinkedHashSet<>();
                for (String word : new String[]{"Copy", "نسخ", "复制"}) {
                    List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(word);
                    if (hits == null) continue;
                    if (hits.size() > 24) return;
                    found.addAll(hits);
                    if (found.size() > 24) return;
                }
                if (!found.isEmpty()) {
                    ShareActionChooser choices = new ShareActionChooser();
                    for (AccessibilityNodeInfo node : found) {
                        if (!ControlWindow.visible(node, root) ||
                            !host.matchesMenuControl(node, Step.COPY, false)) continue;
                        copyLabel(node);
                        AccessibilityNodeInfo owner = LiveControl.actionGroup(node,
                            n -> host.matchesMenuControl(n, Step.COPY, false));
                        choices.offer(owner == null ? node : owner);
                        selected = copyCandidate(selected, node);
                    }
                    if (selected != null && tryVia && channelTile(selected)) {
                        // The indexed results cannot tell whether a system share action is also present.
                        selected = firstCopy = secondCopy = null;
                        copyLabels = 0;
                    }
                    if (selected != null) {
                        actions.put(Step.COPY, choices);
                        chosen = Step.COPY;
                        complete = true;
                        return;
                    }
                }
            }
            if (indexedOnly) return;
            complete = VisibleNodeWalker.walk(root, node -> {
                if (!ControlWindow.visible(node, root)) return;
                String id = ControlWindow.resource(node);
                if (id.contains("menu") || id.contains("sheet") || id.contains("popup"))
                    separateMenu = true;
                for (Step role : roles) {
                    if (channelVia && role == Step.COPY && (!chooser || !ControlNames.systemCopyId(id))) continue;
                    if (!host.matchesMenuControl(node, role, chooser)) continue;
                    if (role == Step.COPY) copyLabel(node);
                    AccessibilityNodeInfo owner = role == Step.RECEIVE ? ShareReceiverActivity.tile(node) :
                        LiveControl.actionGroup(node, n -> host.matchesMenuControl(n, role, chooser));
                    if (owner == null && role != Step.COPY) continue;
                    ShareActionChooser candidates = actions.get(role);
                    if (candidates == null) actions.put(role, candidates = new ShareActionChooser());
                    candidates.offer(owner == null ? node : owner);
                    AccessibilityNodeInfo prior = nodes.get(role);
                    if (role == Step.COPY && !chooser) nodes.put(role, copyCandidate(prior, node));
                    else if (prior == null || ControlWindow.resource(prior).isEmpty()) nodes.put(role, node);
                }
            });
            if (complete && tryVia && nodes.containsKey(Step.COPY) && nodes.containsKey(Step.VIA) &&
                    ControlRoute.CopyChannel.preferSystem(allowShareVia, channelTile(nodes.get(Step.COPY)),
                        actions.get(Step.COPY).usable(), actions.get(Step.VIA).usable())) {
                channelViaChoice = true;
                chosen = Step.VIA;
                selected = nodes.get(Step.VIA);
                return;
            }
            for (Step role : roles) if (nodes.containsKey(role)) {
                chosen = role;
                selected = nodes.get(role);
                break;
            }
        }
        boolean ambiguous() { return chosen != null && !actions.get(chosen).usable(); }
    }

    private void read() {
        if (copyChannel != null && !focused) {
            AccessibilityNodeInfo root = host.getRootInActiveWindow();
            // The system clipboard preview can take focus right after a successful copy.
            // Do not read while it is in front. Wait only within the existing request.
            if (root == null || host.isCaptureOverlay(root) ||
                    "com.android.systemui".equals(string(root.getPackageName()))) {
                waitForTransition();
                return;
            }
            // A swipe can replace the viewer before the delayed clipboard read.
            // Keep the source package check and validate the link against the pinned selection.
            if (!request.source.app.equals(string(root.getPackageName()))) {
                fail("unexpected_window");
                return;
            }
            focusClipboard();
            wake(0);
            return;
        }
        if (!overlay.hasWindowFocus()) { clipboardState = "no_focus"; waitForTransition(); return; }
        android.content.ClipDescription description = clipboard.getPrimaryClipDescription();
        if (description == null || !request.fresh(description.getTimestamp())) {
            clipboardState = description == null ? "absent" : "unchanged";
            if (copyChannel != null) {
                channelReads++;
                long next = copyChannel.next(now() - waitingFrom);
                if (next > 0 && waitingFrom + next + 90 < request.deadline()) {
                    releaseFocus();
                    earliest = waitingFrom + next;
                    wake(0);
                    return;
                }
            }
            waitForTransition();
            return;
        }
        clipboardState = "fresh";
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() != 1 ||
            !request.fresh(clip.getDescription().getTimestamp())) { fail("ambiguous_payload"); return; }
        long copyTime = clip.getDescription().getTimestamp();
        ClipData.Item item = clip.getItemAt(0);
        if (item.getIntent() != null || item.getText() != null && item.getUri() != null) {
            fail("ambiguous_payload");
            return;
        }
        String payload;
        if (item.getUri() != null) {
            Uri uri = item.getUri();
            if ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                payload = SharedPostLink.singleHttps(uri.toString());
            else if (SharedImageAccess.allowed(host, request.source.app, uri)) payload = uri.toString();
            else { fail("permission"); return; }
        } else payload = SharedPostLink.singleHttps(string(item.getText()));
        if (payload == null) { fail("ambiguous_payload"); return; }
        // The user's next scroll may already be on screen. Finish in this callback
        // with only this clipboard item and the evidence captured at selection.
        copied = true;
        clipboardMs = now() - request.started;
        releaseFocus();
        Log.i("MediaDownloader", "Fresh post link copied at " + copyTime);
        transition(Step.COPY, "fresh_payload");
        submit(payload, copyTime);
    }

    private void receive(String link) {
        if (finished || request.step() != Step.RECEIVE) return;
        if (link == null) { fail("ambiguous_payload"); return; }
        transition(Step.RECEIVE, "received_payload");
        submit(link, 0);
    }

    private void submit(String payload, long timestamp) {
        if (!host.captureAllowed(request)) { fail("unavailable"); return; }
        String link = host.validatePayload(this, payload);
        if (link == null || link.isEmpty()) {
            if (!finished) fail("media_changed");
            return;
        }
        if (!request.submit(link, timestamp, now())) {
            if ("resolver_required".equals(request.failure())) host.unresolvedPayload(this);
            fail(request.failure().isEmpty() ? "ambiguous_payload" : request.failure());
            return;
        }
        enqueue(link);
    }

    void submitAttachment(String link, int window) {
        if (finished || !host.captureAllowed(request) ||
            !request.submitAttachment(link, window, now())) { fail("media_changed"); return; }
        enqueue(link);
    }

    private void enqueue(String link) {
        if (!host.validateAcquisition(this, link)) { fail("media_changed"); return; }
        if (redditSelection != null) {
            PublicLink selected = PublicLink.parse(link);
            if (selected != null && selected.needsRedirect() && !RedditSelection.community(link).isEmpty() &&
                !redditSelection.applies(selected)) { fail("media_changed"); return; }
        }
        armDeadline();
        int token = generation();
        long submitted = now();
        Log.i("MediaDownloader", "Acquired screen=" + request.source.screen +
            " elapsedMs=" + (submitted - request.started) + " resolver=" + MediaLinks.resolver(link));
        try {
            DownloadIntake.fromCapture(host, request, link, revision, story, album, redditSelection, (status, job) -> {
                    if (!current(token)) return;
                    boolean accepted = status == DownloadIntake.ACCEPTED || status == DownloadIntake.REPLAY;
                    if (accepted && request.accepted(request.id, job)) {
                        Log.i("MediaDownloader", "Accepted job=" + job + " queueMs=" + (now() - submitted));
                        close(true, "accepted");
                    } else if (status == DownloadIntake.ACTIVE || status == DownloadIntake.PRESENT)
                        fail(status == DownloadIntake.ACTIVE ? "active" : "saved");
                    else fail("queue_failed");
                });
        } catch (RuntimeException error) { fail("queue_failed"); }
    }

    private void transition(Step from, String to) {
        if (from != Step.COPY && from != Step.RECEIVE && confirmed.add(from))
            host.transitioned(this);
        String summary = "screen=" + request.source.screen + " expected=" +
            (from == Step.COPY || from == Step.RECEIVE ? "payload" :
             route.next(from) == null ? "menu" : route.next(from)) +
            " observed=" + to + " from=" + from + " waitMs=" + (now() - waitingFrom);
        Log.i("MediaDownloader", "Transition " + summary);
        DiagnosticsStore.trace(host, "control.transition", summary);
    }

    boolean dismissOwnedSheet() {
        if (dismissed || sheetWindow < 0) return false;
        AccessibilityNodeInfo active = host.getRootInActiveWindow();
        int ownedWindow = channelVia ? channelSheetWindow : sheetWindow;
        if (active == null || active.getWindowId() != ownedWindow ||
            !request.source.app.equals(string(active.getPackageName()))) return false;
        if (SourceControlCatalog.REDNOTE.equals(request.source.app)) {
            AccessibilityNodeInfo close = RepresentativePostNavigator.redNoteShareClose(active, request.source.app);
            if (close == null) return false;
            dismissed = true;
            return close.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        if (copyChannel != null && missingChannelLink() &&
                !ControlRoute.CopyChannel.ownDialog(request.originWindow, sheetWindow, active.getWindowId()))
            return false;
        AccessibilityNodeInfo copy = LiveControl.unique(active, n -> LiveControl.named(n, Step.COPY, false));
        if (copy == null || (channelVia || copyChannel != null) && !channelTile(copy)) return false;
        dismissed = true;
        return host.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
    }

    boolean missingChannelLink() {
        return (channelVia || copyChannel != null) && !copied && request.acceptedJob() == 0;
    }

    boolean nativeCopyTimedOut(String reason) {
        return "timeout".equals(reason) && copyChannel != null && channelReads > 0 && missingChannelLink();
    }

    private void releaseFocus() {
        if (focused) {
            focused = false;
            clipboard.removePrimaryClipChangedListener(changed);
            host.clipboardFocus(false);
        }
    }

    void fail(String category) {
        if (finished) return;
        request.stop(category);
        close(false, category);
    }

    /** Detached from the accessibility service. Waiting for a file must never
     * keep an activity, overlay, live UI nodes or clipboard text alive. */
    static final class Calibration {
        final List<LiveControl.Sample> samples;
        final ControlRequest request;
        final String item;
        final ApplicationRegistry.Choice pin;
        final boolean sameRevision;
        Calibration(CaptureFlow flow) {
            this(flow.pin, flow.request, flow.workflow, flow.evidence, flow.attempts);
        }
        Calibration(ApplicationRegistry.Choice pin, ControlRequest request, String workflow,
                    String evidence, List<LiveControl.Sample> samples) {
            this.pin = pin;
            this.request = request;
            this.samples = new ArrayList<>(samples);
            sameRevision = workflow.startsWith(pin.workflow() + "|" + pin.revision() + "|");
            item = evidence;
        }
        void apply() {
            if (sameRevision && !item.isEmpty())
                for (LiveControl.Sample sample : samples) sample.finish(request, item, true);
        }
    }

    private void close(boolean accepted, String reason) {
        finished = true;
        handler.removeCallbacksAndMessages(null);
        ShareReceiverActivity.clear(destination);
        releaseFocus();
        String event = "source=" + request.source.app + " screen=" + request.source.screen +
            " result=" + reason + " elapsedMs=" + (now() - request.started) +
            " actions=" + observed.size() + " checks=" + checks + " revision=" + revision +
            " menuLookups=" + menuLookups + " menuVisits=" + menuVisits + " menuControls=" + menuChecks +
            " menuUs=" + menuNanos / 1000 + " destinationRechecks=" + destinationMisses +
            " earlyChecks=" + earlyChecks + " earlyClick=" + earlyClick +
            " earlyMs=" + earlyMs + " earlyResult=" + earlyResult + " shareMs=" + shareMs +
            " copyMs=" + copyMs + " clipboardMs=" + clipboardMs +
            (sourceCheckUs == 0 ? "" : " sourceCheckUs=" + sourceCheckUs) +
            " clipboard=" + clipboardState + " channel=" + (channelVia ? "system" : copyChannel != null ?
                "native" : "none") + " channelReads=" + channelReads;
        Log.i("MediaDownloader", "Capture " + event);
        if (accepted) DiagnosticsStore.trace(host, "capture.complete", event);
        else DiagnosticsStore.record(host, "capture.stop", event);
        boolean current = pin != null && ApplicationRegistry.get(host).current(pin);
        boolean trusted = current && accepted && revision == 0 && !evidence.isEmpty();
        for (LiveControl.Sample sample : attempts) {
            if (trusted || current && !accepted && ProfileHistory.Slot.isControlFailure(reason))
                sample.finish(request, evidence, trusted);
        }
        host.captureEnded(this, accepted, reason);
    }
}
