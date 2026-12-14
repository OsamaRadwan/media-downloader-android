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
import android.view.accessibility.AccessibilityWindowInfo;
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
    final ControlRoute route;
    final List<Step> observed = new ArrayList<>();
    final EnumMap<Step, String> selectors = new EnumMap<>(Step.class);
    final EnumMap<Step, String> parents = new EnumMap<>(Step.class);
    private final OverlayAccessibilityService host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<LiveControl.Sample> attempts = new ArrayList<>();
    private final ShareReceiverActivity.Destination destination = this::receive;
    private final View overlay;
    private final ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener changed = () -> wake(16);
    private final Runnable check = this::inspect;
    private boolean finished, focused;
    private int checks, sheetWindow = -1;
    private int pendingTile = -1, tileChecks;
    private String pendingCopyKey = "";
    private long earliest, nextCheck, copyTime, waitingFrom, returnUntil;
    private String payload;
    private boolean dismissed;
    int revision;
    boolean story;
    int album;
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
        if (finished || !request.active()) {
            if (!finished) fail(request.failure());
            return false;
        }
        if (role == Step.RECEIVE) ShareReceiverActivity.expect(destination);
        LiveControl.Sample sample = control.dispatch(role == Step.COPY ? 5000 : 4000);
        if (sample == null) {
            if (role == Step.RECEIVE) ShareReceiverActivity.clear(destination);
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
        if (role == Step.RECEIVE || role == Step.REVEAL) return true;
        checks = 0;
        handler.removeCallbacks(check);
        nextCheck = 0;
        if (role == Step.COPY) {
            clipboard.addPrimaryClipChangedListener(changed);
            host.clipboardFocus(true);
            focused = true;
            earliest = now() + 35;
        } else {
            // Wait for Android's application-window list to include an opening dialog.
            // Source menus animate into place. Reading mid-animation can
            // produce two different bounds for the very same Copy action.
            earliest = now() + 340;
        }
        wake(0);
        return true;
    }

    private void wake(long delay) {
        if (finished || !request.active() || request.step() == Step.SUBMIT ||
            request.step() == Step.CONFIRM || request.step() == Step.SELECT ||
            request.step() == Step.REVEAL || request.step() == Step.RECEIVE) return;
        long when = Math.max(earliest, now() + delay);
        if (nextCheck != 0 && nextCheck <= when) return;
        handler.removeCallbacks(check);
        nextCheck = when;
        handler.postDelayed(check, Math.max(0, when - now()));
    }

    void event(int type, String pkg) {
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
        if (source || own || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) wake(45);
    }

    private void inspect() {
        nextCheck = 0;
        if (finished || !request.active()) return;
        if (request.expired(now())) { fail("timeout"); return; }
        try {
            if (host.captureMoved()) { fail("media_changed"); return; }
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

    boolean awaitingSourceReturn() {
        return request.step() == Step.COPY && payload != null && now() < returnUntil;
    }

    void sourceSheetClosing() {
        // A closing sheet may expose the old, focused tree before Android
        // delivers the new window state. Give only this explicit dismissal
        // the system transition interval. It never authorizes an action.
        int duration = host.getResources().getInteger(android.R.integer.config_mediumAnimTime);
        earliest = Math.max(earliest, now() + Math.min(700, duration));
    }

    private void waitForTransition() {
        if (finished) return;
        // Events wake the request sooner. These finite observations also cover
        // delayed or absent accessibility and clipboard notifications.
        earliest = Math.max(earliest, now() + (pendingTile >= 0 ? 100 : 70));
        if (++checks <= 6) wake(Math.min(700, 90L << Math.min(checks, 3)));
        else if (now() < request.deadline() - 130) wake(request.deadline() - now() - 100);
    }

    private void menu() {
        long started = System.nanoTime();
        AccessibilityNodeInfo root = host.getRootInActiveWindow();
        if (root == null) { waitForTransition(); return; }
        String pkg = string(root.getPackageName());
        boolean chooser = ControlWindow.chooser(root);
        if (!request.source.app.equals(pkg) && !chooser) {
            if (host.getPackageName().equals(pkg) && host.isCaptureOverlay(root)) {
                waitForTransition();
                return;
            }
            fail("unexpected_window");
            return;
        }
        Step previous = request.step();
        Step required = route.next(previous);
        if (required == null && route != ControlRoute.AUTO) { fail("unsupported_workflow"); return; }
        if (required == Step.RECEIVE && !chooser) { waitForTransition(); return; }
        if (chooser && required != null && required != Step.COPY && required != Step.RECEIVE) {
            fail("unexpected_window");
            return;
        }
        MenuItems items = new MenuItems(root, chooser, required, previous);
        if (chooser && (required == Step.RECEIVE || route == ControlRoute.AUTO && items.chosen != Step.COPY)) {
            String reason = !items.complete ? "incomplete" : items.ambiguous() ? "competing" :
                request.expectedKey.isEmpty() ? "identity_unavailable" : items.selected == null ? "not_visible" :
                ShareReceiverActivity.unambiguous(host, items.selected) ? "" : "unverified";
            if (!reason.isEmpty()) {
                // Android can expose the preview before populating the destination tiles.
                // Recheck only an absent tile. Never click through a collision.
                if (required == Step.RECEIVE && "not_visible".equals(reason) && checks < 2) {
                    waitForTransition();
                    return;
                }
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
        int window = root.getWindowId();
        if (window == request.originWindow && previous == Step.MORE &&
            target == Step.SHARE && !items.separateMenu) {
            waitForTransition();
            return;
        }
        sheetWindow = window;
        dismissed = false;
        LiveControl control = new LiveControl(host, overlay, request, root, root, target,
            workflow, false, false, started, () -> items.selected,
            node -> host.matchesMenuControl(node, target, chooser),
            (active, node) -> active.getWindowId() == window && !host.captureMoved() &&
                (target != Step.RECEIVE || ShareReceiverActivity.unambiguous(host, node)) &&
                (request.source.app.equals(string(active.getPackageName())) ||
                    chooser && ControlWindow.chooser(active)));
        if (!control.locate()) {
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
        transition(previous, target.name());
        if (dispatch(control, target)) {
            pendingTile = -1;
            pendingCopyKey = "";
            tileChecks = 0;
        }
    }

    private void manualDestination(Step previous) {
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

    private final class MenuItems {
        final EnumMap<Step, AccessibilityNodeInfo> nodes = new EnumMap<>(Step.class);
        final EnumMap<Step, ShareActionChooser> actions = new EnumMap<>(Step.class);
        boolean complete, separateMenu;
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
        MenuItems(AccessibilityNodeInfo root, boolean chooser, Step required, Step previous) {
            Step[] roles = required != null ? new Step[]{required} :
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
                String locale = host.getResources().getConfiguration().getLocales().get(0).getLanguage();
                String word = "ar".equals(locale) ? "نسخ" : "zh".equals(locale) ? "复制" : "Copy";
                List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(word);
                if (found != null && found.size() <= 24) {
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
                    if (selected != null) {
                        actions.put(Step.COPY, choices);
                        chosen = Step.COPY;
                        complete = true;
                        return;
                    }
                }
            }
            complete = VisibleNodeWalker.walk(root, node -> {
                if (!ControlWindow.visible(node, root)) return;
                String id = ControlWindow.resource(node);
                if (id.contains("menu") || id.contains("sheet") || id.contains("popup"))
                    separateMenu = true;
                for (Step role : roles) {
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
            for (Step role : roles) if (nodes.containsKey(role)) {
                chosen = role;
                selected = nodes.get(role);
                break;
            }
        }
        boolean ambiguous() { return chosen != null && !actions.get(chosen).usable(); }
    }

    private boolean sourcePresent() {
        for (AccessibilityWindowInfo window : host.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) continue;
            if (host.isCaptureOverlay(root) || ControlWindow.chooser(root)) continue;
            return request.source.app.equals(string(root.getPackageName()));
        }
        return false;
    }

    private void read() {
        if (payload == null) {
            if (!overlay.hasWindowFocus()) { waitForTransition(); return; }
            android.content.ClipDescription description = clipboard.getPrimaryClipDescription();
            if (description == null || !request.fresh(description.getTimestamp())) {
                waitForTransition();
                return;
            }
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() != 1 ||
                !request.fresh(clip.getDescription().getTimestamp())) { fail("ambiguous_payload"); return; }
            copyTime = clip.getDescription().getTimestamp();
            ClipData.Item item = clip.getItemAt(0);
            if (item.getIntent() != null || item.getText() != null && item.getUri() != null) {
                fail("ambiguous_payload");
                return;
            }
            if (item.getUri() != null) {
                Uri uri = item.getUri();
                if ("https".equalsIgnoreCase(uri.getScheme())) payload = SharedPostLink.singleHttps(uri.toString());
                else if (SharedImageAccess.allowed(host, request.source.app, uri)) payload = uri.toString();
                else { fail("permission"); return; }
            } else payload = SharedPostLink.singleHttps(string(item.getText()));
            if (payload == null) { fail("ambiguous_payload"); return; }
            releaseFocus();
            Log.i("MediaDownloader", "Fresh post link copied at " + copyTime);
            transition(Step.COPY, "fresh_payload");
            // A slow clipboard must not consume the observation budget for
            // the returning source. Arm once, within the original Copy deadline.
            long received = now();
            returnUntil = Math.min(request.deadline(), received + 1100);
            checks = 0;
            earliest = received + 130;
            wake(0);
            return;
        }
        // Losing clipboard focus and dismissing a dialog are asynchronous. The
        // actual active window must return before inspecting the selected post.
        if (!sourcePresent()) {
            if (awaitingSourceReturn()) waitForTransition();
            else fail("unexpected_window");
            return;
        }
        try {
            String checked = host.confirmPayload(payload);
            if (checked == null) {
                if (request.step() == Step.COPY) waitForTransition();
                return;
            }
            submit(checked, copyTime);
        } catch (Exception error) {
            fail("media_changed");
        }
    }

    void confirm(Runnable next) {
        if (!request.arm(Step.CONFIRM, now(), 4000, 0)) { fail("timeout"); return; }
        payload = null;
        armDeadline();
        after(210, next);
    }

    private void receive(String link) {
        if (finished || request.step() != Step.RECEIVE) return;
        if (link == null) { fail("ambiguous_payload"); return; }
        if (host.captureMoved() || !host.captureAllowed(request)) { fail("media_changed"); return; }
        transition(Step.RECEIVE, "received_payload");
        submit(link, 0);
    }

    private void submit(String link, long timestamp) {
        if (!request.submit(link, timestamp, now())) {
            fail(request.failure().isEmpty() ? "ambiguous_payload" : request.failure());
            return;
        }
        if (!host.validateAcquisition(this, link)) { fail("media_changed"); return; }
        armDeadline();
        int token = generation();
        long submitted = now();
        Log.i("MediaDownloader", "Acquired screen=" + request.source.screen +
            " elapsedMs=" + (submitted - request.started) + " resolver=" + MediaLinks.resolver(link));
        try {
            DownloadIntake.start(host, request.id, link, request.source.app, request.source.screen,
                revision, story, album, (status, job) -> {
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
        if (active == null || active.getWindowId() != sheetWindow ||
            !request.source.app.equals(string(active.getPackageName())) ||
            LiveControl.unique(active, n -> LiveControl.named(n, Step.COPY, false)) == null) return false;
        dismissed = true;
        return host.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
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
        Calibration(CaptureFlow flow) {
            samples = new ArrayList<>(flow.attempts);
            request = flow.request;
            item = flow.evidence;
        }
        long sourceVersion() {
            if (samples.isEmpty()) return -1;
            LiveControl.Sample first = samples.get(0);
            return first.decision.live == null ? -1 : first.decision.live.frame.version;
        }
        void apply() {
            if (!item.isEmpty())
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
            " actions=" + observed.size() + " checks=" + checks;
        Log.i("MediaDownloader", "Capture " + event);
        if (accepted) DiagnosticsStore.trace(host, "capture.complete", event);
        else DiagnosticsStore.record(host, "capture.stop", event);
        boolean trusted = accepted && revision == 0 && !evidence.isEmpty();
        for (LiveControl.Sample sample : attempts) {
            if (trusted || !accepted && !reason.equals("active") && !reason.equals("saved"))
                sample.finish(request, evidence, trusted);
        }
        host.captureEnded(this, accepted, reason);
    }
}
