package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import static com.codex.mediadownloader.ControlRequest.Step;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Path;
import android.os.Handler;
import android.os.Build;
import android.os.Looper;
import android.util.Log;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;
import android.widget.Toast;
import java.util.List;

public class OverlayAccessibilityService extends AccessibilityService implements View.OnClickListener {
    private static final long MAX_SCAN_VERIFICATION_MS = 30000;
    private static final long MAX_SCAN_INITIAL_OBSCURED_MS = 4000;
    private static final String TIKTOK = SourceControlCatalog.TIKTOK;
    private static final String INSTAGRAM = SourceControlCatalog.INSTAGRAM;
    private static final String REDNOTE = SourceControlCatalog.REDNOTE;
    private static final String THREADS = "com.instagram.barcelona";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Pattern INSTAGRAM_STORY_HEADER = Pattern.compile(
        "^([A-Za-z0-9._]{1,40})'s story(?:,|$)", Pattern.CASE_INSENSITIVE);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private android.app.AppOpsManager operations;
    private final android.app.AppOpsManager.OnOpChangedListener overlayAccess =
        (operation, app) -> handler.post(this::accessChanged);

    private void accessChanged() {
        if (operations == null) return;
        if (!android.provider.Settings.canDrawOverlays(this)) {
            if (capture != null) capture.fail("permission");
            hideOverlay();
        } else scheduleVisibilityCheck(0);
    }
    private WindowManager.LayoutParams overlayParams;
    private Rect activePane, placedPane;
    private int paneWindow = -1;
    private ImageView overlay;
    private OverlayPreferences settings;
    private CustomIconStore customIcons;
    private ShareControlProfiles controlProfiles;
    private ShareControlDetector controlDetector;
    private ApplicationRegistry applications;
    private final Runnable updateApplications = this::applicationsChanged;
    private void applicationsChanged() {
        if (capture != null && !isSourcePackage(sourceApp)) capture.fail("cancelled");
        scheduleVisibilityCheck(0);
    }
    private CaptureFlow capture;
    private long captureGeneration;
    private boolean pressPending;
    private Selection selected;
    private static final class Selection {
        ShareControlPolicy.Screen screen;
        String clue = "", account, firstStory;
        boolean pager, reel, redClosed, searchPhoto, zoomPhoto;
        long epoch = -1;
        int detailWindow = -1;
        RedNotePostReturn.Target red;
        RegisteredPost.Evidence registered;
    }
    private ControlScanStore controlScanStore;
    private GenericShareDetector genericShareDetector;
    private SharedPreferences.OnSharedPreferenceChangeListener controlScanListener;
    private boolean controlScanQueued;
    private String verifyingControlPackage = "";
    private String scanOpenedPostPackage = "";
    private String scanDismissedPriorSharePackage = "";
    private int scanFeedScrolls;
    private String scanGeometryPackage = "";
    private final Rect scanWindowBounds = new Rect();
    private long scanGeometrySince;
    private static final long SCAN_GEOMETRY_SETTLE_MS = 650;
    private static final int MAX_TIKTOK_SCAN_FEED_SCROLLS = 2;
    private static final int MAX_INSTAGRAM_SCAN_FEED_SCROLLS = 6;
    private static final int MAX_FACEBOOK_SCAN_FEED_SCROLLS = 4;
    private static final int MAX_THREADS_SCAN_FEED_SCROLLS = 2;
    private GenericShareDetector.Result scanSettlingCandidate;
    private long scanSettlingAt;
    private boolean scanThreadsShareViaOpened;
    private final Runnable controlScan = () -> {
        controlScanQueued = false;
        scanPendingControl();
    };
    private boolean collecting;
    private String sourceApp = TIKTOK;
    private OverlayPlacement placement = OverlayPlacement.TIKTOK;
    private Rect tiktokVideoBounds;
    private Rect tiktokScreenBounds;
    private Rect tiktokRightControlBounds;
    private Rect lastTikTokPortraitControlBounds;
    private int lastTikTokPortraitInset;
    private int lastTikTokPortraitScreenWidth;
    private int lastTikTokPortraitScreenHeight;
    private long tikTokPortraitRestoreUntil;
    private boolean visibilityCheckQueued;
    private boolean visibilityCheckImmediate;
    private final TikTokFeedMotionGuard tiktokFeedMotion = new TikTokFeedMotionGuard();
    private final InstagramPostMotionGuard instagramPostMotion = new InstagramPostMotionGuard();
    private final RedNotePostMotionGuard redNotePostMotion = new RedNotePostMotionGuard();
    private final Runnable visibilityCheck = () -> {
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
        syncVisibility();
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        applications = ApplicationRegistry.get(this);
        operations = getSystemService(android.app.AppOpsManager.class);
        try {
            operations.startWatchingMode(android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                getPackageName(), overlayAccess);
        } catch (RuntimeException unsupported) {
            // Some device builds only allow checking access on demand.
            operations = null;
        }
        applications.observe(updateApplications);
        applicationsChanged();
        settings = new SharedPreferencesOverlayPreferences(this);
        customIcons = new CustomIconStore(this);
        controlProfiles = new ShareControlProfiles(this);
        controlScanStore = new ControlScanStore(this);
        controlDetector = new ShareControlDetector(controlProfiles, controlScanStore);
        genericShareDetector = new GenericShareDetector();
        controlScanListener = (preferences, key) -> {
            if ("pending".equals(key) && !controlScanStore.pending().isEmpty())
                handler.post(() -> scheduleControlScan(700));
        };
        controlScanStore.preferences().registerOnSharedPreferenceChangeListener(controlScanListener);
        if (!controlScanStore.pending().isEmpty()) scheduleControlScan(700);
        settings.startObserving(() -> handler.post(this::refreshOverlay));
        scheduleVisibilityCheck(0);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && type != AccessibilityEvent.TYPE_VIEW_SCROLLED) return;
        if (event.getPackageName() == null) {
            if (!collecting) scheduleVisibilityCheck(0);
            return;
        }
        String eventPackage = String.valueOf(event.getPackageName());
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && TIKTOK.equals(eventPackage)) {
            AccessibilityNodeInfo scrolled = event.getSource();
            String sourceId = scrolled == null ? null : scrolled.getViewIdResourceName();
            if (collecting) Log.d("MediaDownloader", "TikTok capture scroll source=" +
                sourceId + " deltaX=" + event.getScrollDeltaX() +
                " deltaY=" + event.getScrollDeltaY());
            tiktokFeedMotion.observe(eventPackage,
                sourceId,
                event.getScrollDeltaX(),
                event.getScrollDeltaY());
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && INSTAGRAM.equals(eventPackage)) {
            AccessibilityNodeInfo scrolled = event.getSource();
            if (collecting) Log.d("MediaDownloader", "Instagram capture scroll source=" +
                (scrolled == null ? "null" : scrolled.getViewIdResourceName()) +
                " deltaY=" + event.getScrollDeltaY() + " scrollY=" + event.getScrollY());
            instagramPostMotion.observe(eventPackage,
                scrolled == null ? null : scrolled.getViewIdResourceName(),
                event.getScrollDeltaY());
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && REDNOTE.equals(eventPackage)) {
            AccessibilityNodeInfo scrolled = event.getSource();
            redNotePostMotion.observe(eventPackage,
                scrolled == null ? null : scrolled.getViewIdResourceName(),
                event.getScrollDeltaY());
        }
        if (capture != null) {
            capture.event(type, eventPackage);
            return;
        }
        if (controlScanStore != null && eventPackage.equals(controlScanStore.pending()) &&
            (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
             type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
             type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
            scheduleControlScan(450);
        if (!isSourcePackage(eventPackage) && !getPackageName().equals(eventPackage)) {
            if (!SYSTEM_UI.equals(eventPackage) && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                handler.removeCallbacks(visibilityCheck);
                visibilityCheckQueued = false;
                visibilityCheckImmediate = false;
                hideOverlay();
            }
            return;
        }
        if (collecting) return;
        scheduleVisibilityCheck(type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ? 0 : 50);
    }

    /** The user shows one named action and taps our arrow. Inspect the live
     * source before its menu can replace it. Marking never dispatches an action. */
    private void markOneControl(AccessibilityNodeInfo root, Step step) {
        AccessibilityNodeInfo scope = root;
        List<ApplicationRegistry.Choice> choices = applications.choices(sourceApp);
        if (choices.size() != 1 || !choices.get(0).test) {
            message("Resume this screen in Applications.");
            return;
        }
        ApplicationProfile.Flow flow = choices.get(0).profile.flow();
        if (step == Step.MORE || step == Step.SHARE && flow.route.first() != Step.MORE) {
            RegisteredPost post = RegisteredPost.select(root, overlay, choices.get(0));
            if (post == null) { message("Show one item and its sharing button."); return; }
            scope = post.scope;
        }
        AccessibilityNodeInfo label = LiveControl.unique(scope, n -> LiveControl.named(n, step, false));
        boolean marked = label != null && applications.marked(sourceApp, step,
            ControlWindow.resource(label), ControlWindow.resource(label.getParent()));
        String event = "source=" + sourceApp + " screen=" + flow.screen + " role=" + step +
            " identified=" + marked;
        Log.i("MediaDownloader", "Repair " + event);
        DiagnosticsStore.trace(this, "profile.mark", event);
        message(marked ? "Button identified. Return to the item and tap the arrow again to test." :
            "Show one labeled sharing button or use Android sharing.");
    }

    private boolean isSourcePackage(String name) {
        return applications != null && applications.recognizes(name);
    }

    @Override public void onInterrupt() { if (capture != null) capture.fail("cancelled"); }
    @Override public void onDestroy() {
        if (capture != null) capture.fail("destroyed");
        captureGeneration++;
        handler.removeCallbacks(visibilityCheck);
        handler.removeCallbacks(controlScan);
        verifyingControlPackage = "";
        if (controlScanStore != null && controlScanListener != null)
            controlScanStore.preferences().unregisterOnSharedPreferenceChangeListener(controlScanListener);
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
        if (applications != null) applications.removeObserver(updateApplications);
        if (operations != null) {
            operations.stopWatchingMode(overlayAccess);
            operations = null;
        }
        if (settings != null) settings.stopObserving();
        hideOverlay();
        super.onDestroy();
    }

    private void scheduleControlScan(long delayMs) {
        if (controlScanStore == null || controlScanStore.pending().isEmpty()) return;
        if (controlScanQueued) return;
        controlScanQueued = true;
        handler.postDelayed(controlScan, delayMs);
    }

    private void scanPendingControl() {
        String pkg = controlScanStore == null ? "" : controlScanStore.pending();
        if (pkg.isEmpty()) {
            scanOpenedPostPackage = "";
            scanDismissedPriorSharePackage = "";
            scanFeedScrolls = 0;
            scanSettlingCandidate = null;
            scanSettlingAt = 0;
            scanThreadsShareViaOpened = false;
            scanGeometryPackage = "";
            scanWindowBounds.setEmpty();
            scanGeometrySince = 0;
            return;
        }
        if (applications.registered(pkg) && !applications.enabled(pkg)) {
            finishControlScan(pkg, "disabled", null);
            return;
        }
        if (pkg.equals(verifyingControlPackage)) return;
        long elapsed = System.currentTimeMillis() - controlScanStore.startedAt();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String foreground = root == null || root.getPackageName() == null ? "" :
            root.getPackageName().toString();
        String crashed = dismissCrashedScanApp(root);
        if (!crashed.isEmpty()) {
            // A delayed crash dialog from a previously scanned app can cover the
            // next app. Close only a uniquely named member of this scan queue.
            if (pkg.equals(crashed)) handler.postDelayed(() -> {
                if (pkg.equals(controlScanStore.pending()))
                    finishControlScan(pkg, "app_crashed", null);
            }, 350);
            else scheduleControlScan(350);
            return;
        }
        if (pkg.equals(foreground) && !collecting) {
            Rect currentWindow = new Rect();
            root.getBoundsInScreen(currentWindow);
            if (!currentWindow.isEmpty()) {
                long now = System.currentTimeMillis();
                if (!pkg.equals(scanGeometryPackage) ||
                    !scanWindowBounds.equals(currentWindow)) {
                    Log.d("MediaDownloader", "Control scan geometry settling package=" +
                        pkg + " window=" + currentWindow.toShortString());
                    scanGeometryPackage = pkg;
                    scanWindowBounds.set(currentWindow);
                    scanGeometrySince = now;
                    scheduleControlScan(SCAN_GEOMETRY_SETTLE_MS);
                    return;
                }
                if (now - scanGeometrySince < SCAN_GEOMETRY_SETTLE_MS) {
                    scheduleControlScan(SCAN_GEOMETRY_SETTLE_MS - (now - scanGeometrySince));
                    return;
                }
            }
            AccessibilityNodeInfo redditHome =
                RepresentativePostNavigator.redditHomeTab(root, pkg);
            if (clickControl(redditHome)) {
                Log.d("MediaDownloader", "Control scan opened Reddit Home");
                scheduleControlScan(650);
                return;
            }
            GenericShareDetector.Result result = genericShareDetector.scan(root);
            if (REDNOTE.equals(pkg) &&
                ("obscured".equals(result.status) ||
                 "not_found".equals(result.status)) &&
                !pkg.equals(scanDismissedPriorSharePackage)) {
                boolean copyVisible = findScanCopyInWindow(root) != null;
                AccessibilityNodeInfo close =
                    RepresentativePostNavigator.redNoteShareClose(root, pkg);
                Log.d("MediaDownloader", "Control scan RedNote obstruction copy=" +
                    copyVisible + " shareClose=" + (close != null));
                if (copyVisible && clickControl(close)) {
                    scanDismissedPriorSharePackage = pkg;
                    Log.d("MediaDownloader", "Control scan closed prior RedNote Share sheet");
                    scheduleControlScan(650);
                    return;
                }
            }
            if (("obscured".equals(result.status) ||
                 "not_visible".equals(result.status)) &&
                elapsed < MAX_SCAN_INITIAL_OBSCURED_MS) {
                // A freshly launched app can briefly expose a loading layer
                // or an empty Accessibility tree. Recheck without touching it.
                scheduleControlScan(650);
                return;
            }
            if ("not_found".equals(result.status)) {
                if (advanceTikTokScan(root, pkg, result, elapsed)) return;
                if (scanFeedScrolls < MAX_INSTAGRAM_SCAN_FEED_SCROLLS) {
                    Rect feed = RepresentativePostNavigator.instagramFeedToReveal(root, pkg);
                    if (feed != null && revealFeedShareForScan(pkg, feed)) return;
                }
                if (scanFeedScrolls < MAX_FACEBOOK_SCAN_FEED_SCROLLS) {
                    Rect feed = RepresentativePostNavigator.facebookFeedToReveal(root, pkg);
                    if (feed != null && revealFeedShareForScan(pkg, feed)) return;
                }
                if (scanFeedScrolls < MAX_THREADS_SCAN_FEED_SCROLLS) {
                    Rect feed = RepresentativePostNavigator.threadsFeedToReveal(root, pkg);
                    if (feed != null && revealFeedShareForScan(pkg, feed)) return;
                }
                if (!pkg.equals(scanOpenedPostPackage)) {
                    AccessibilityNodeInfo post = RepresentativePostNavigator.find(root, pkg);
                    if (clickControl(post)) {
                        scanOpenedPostPackage = pkg;
                        scheduleControlScan(650);
                        return;
                    }
                }
                Rect visibleWindow = new Rect();
                root.getBoundsInScreen(visibleWindow);
                int screenHeight = getResources().getDisplayMetrics().heightPixels;
                if (visibleWindow.height() > 0 && screenHeight > 0 &&
                    visibleWindow.height() < screenHeight * 3 / 5)
                    result = new GenericShareDetector.Result("obscured", 0, "", "", new Rect());
            }
            if (!"not_found".equals(result.status) ||
                elapsed >= (INSTAGRAM.equals(pkg) ? 12000 : 4000)) {
                if ("discovered".equals(result.status) && result.count > 0 &&
                    findScanCopyInWindow(root) == null) {
                    if (result.missingRequiredPostKey()) {
                        if (elapsed < 4000) {
                            scheduleControlScan(450);
                            return;
                        }
                        if (advanceTikTokScan(root, pkg, result, elapsed)) return;
                        // A clipped Home post can expose Share without its own
                        // header or caption. Search a few more feed positions, but
                        // never click or verify that unkeyed Share candidate.
                        if ((INSTAGRAM.equals(pkg) ||
                             "com.facebook.katana".equals(pkg) ||
                             THREADS.equals(pkg)) &&
                            scanFeedScrolls < (INSTAGRAM.equals(pkg) ?
                                MAX_INSTAGRAM_SCAN_FEED_SCROLLS :
                                THREADS.equals(pkg) ? MAX_THREADS_SCAN_FEED_SCROLLS :
                                MAX_FACEBOOK_SCAN_FEED_SCROLLS) &&
                            elapsed < MAX_SCAN_VERIFICATION_MS - 1500) {
                            Rect feed = INSTAGRAM.equals(pkg) ?
                                RepresentativePostNavigator.instagramFeedToReveal(root, pkg) :
                                THREADS.equals(pkg) ?
                                RepresentativePostNavigator.threadsFeedToReveal(root, pkg) :
                                RepresentativePostNavigator.facebookFeedToReveal(root, pkg);
                            if (feed != null && revealFeedShareForScan(pkg, feed)) return;
                        }
                        finishControlScan(pkg, "discovered", result);
                        return;
                    }
                    if (elapsed >= MAX_SCAN_VERIFICATION_MS) {
                        Log.d("MediaDownloader", "Control scan settle timeout package=" + pkg +
                            " candidates=" + result.count + " keyed=" +
                            result.postKeys.stream().filter(key -> !key.isEmpty()).count());
                        finishControlScan(pkg, "verification_timeout", result);
                        return;
                    }
                    long settleMs = INSTAGRAM.equals(pkg) && scanFeedScrolls > 0 ?
                        650 : 450;
                    if (scanSettlingCandidate == null ||
                        !scanSettlingCandidate.sameTargets(result)) {
                        if (scanSettlingCandidate != null &&
                            "com.instagram.barcelona".equals(pkg))
                            Log.d("MediaDownloader", "Control scan settle changed package=" +
                                pkg + " before=" + scanSettlingCandidate.candidateBounds +
                                " after=" + result.candidateBounds + " keyedBefore=" +
                                scanSettlingCandidate.postKeys.stream()
                                    .filter(key -> !key.isEmpty()).count() +
                                " keyedAfter=" + result.postKeys.stream()
                                    .filter(key -> !key.isEmpty()).count());
                        scanSettlingCandidate = result.evidence();
                        scanSettlingAt = System.currentTimeMillis();
                        scheduleControlScan(settleMs);
                        return;
                    }
                    long unsettledFor = System.currentTimeMillis() - scanSettlingAt;
                    if (unsettledFor < settleMs) {
                        scheduleControlScan(settleMs - unsettledFor);
                        return;
                    }
                    if (elapsed >= MAX_SCAN_VERIFICATION_MS) {
                        finishControlScan(pkg, "verification_timeout", result);
                        return;
                    }
                    verifyingControlPackage = pkg;
                    GenericShareDetector.Result candidate = result.evidence();
                    if (beginScanShareAction(pkg, candidate, 0)) return;
                    verifyingControlPackage = "";
                    if (resettleChangedControl(pkg, candidate)) return;
                }
                finishControlScan(pkg, result.status, result);
                return;
            }
        } else if (elapsed >= 8000) {
            finishControlScan(pkg, "not_visible", null);
            return;
        }
        scheduleControlScan(650);
    }

    private String dismissCrashedScanApp(AccessibilityNodeInfo root) {
        if (root == null || root.getPackageName() == null ||
            !"android".contentEquals(root.getPackageName())) return "";
        java.util.List<AccessibilityNodeInfo> titles = root
            .findAccessibilityNodeInfosByViewId("android:id/alertTitle");
        java.util.List<AccessibilityNodeInfo> closeButtons = root
            .findAccessibilityNodeInfosByViewId("android:id/aerr_close");
        if (titles == null || closeButtons == null || closeButtons.isEmpty()) return "";
        String crashed = "";
        for (AccessibilityNodeInfo title : titles) {
            if (title == null || !title.isVisibleToUser() || title.getText() == null) continue;
            String named = controlScanStore.queuedAppNamedIn(title.getText().toString());
            if (named.isEmpty()) continue;
            if (!crashed.isEmpty() && !crashed.equals(named)) return "";
            crashed = named;
        }
        if (crashed.isEmpty()) return "";
        for (AccessibilityNodeInfo close : closeButtons) {
            if (close != null && close.isVisibleToUser() && clickControl(close)) {
                Log.d("MediaDownloader", "Control scan closed crash dialog package=" + crashed);
                return crashed;
            }
        }
        return "";
    }

    private void verifyControlShare(String pkg, GenericShareDetector.Result candidate,
                                    int index, long deadline) {
        if (controlScanStore == null || !pkg.equals(controlScanStore.pending())) {
            verifyingControlPackage = "";
            return;
        }
        if (scanVerificationExpired()) {
            verifyingControlPackage = "";
            finishControlScan(pkg, "verification_timeout", candidate);
            return;
        }
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (scanCopyVisible(pkg, active)) {
            Log.d("MediaDownloader", "Control scan Share sheet confirmed package=" + pkg);
            // An opened video can expose Copy before its sheet becomes the active window.
            // Let that transition finish before reading the window again for dismissal.
            if (pkg.equals(scanOpenedPostPackage))
                handler.postDelayed(() -> dismissVerifiedControlShare(pkg, candidate, index, 0), 650);
            else dismissVerifiedControlShare(pkg, candidate, index, 0);
            return;
        }
        if (THREADS.equals(pkg) && !scanThreadsShareViaOpened) {
            AccessibilityNodeInfo more = ThreadsShareVia.findMore(active);
            if (clickControl(more)) {
                scanThreadsShareViaOpened = true;
                Log.d("MediaDownloader", "Control scan opened Threads Share via chooser");
                handler.postDelayed(() -> verifyControlShare(pkg, candidate, index,
                    System.currentTimeMillis() + 3500), 500);
                return;
            }
        }
        if (System.currentTimeMillis() < deadline) {
            handler.postDelayed(() -> verifyControlShare(pkg, candidate, index, deadline), 250);
            return;
        }
        // An unchanged screen alone cannot prove the previous click was ignored.
        verifyingControlPackage = "";
        Log.d("MediaDownloader", "Control scan Share check timed out package=" + pkg);
        finishControlScan(pkg, "discovered", candidate);
    }

    private boolean scanCopyVisible(String pkg, AccessibilityNodeInfo active) {
        if (active == null || active.getPackageName() == null) return false;
        if (pkg.contentEquals(active.getPackageName())) return findScanCopyInWindow(active) != null;
        return ThreadsShareVia.chooserHasCopy(active) &&
            (!THREADS.equals(pkg) || scanThreadsShareViaOpened);
    }

    private void dismissVerifiedControlShare(String pkg,
                                             GenericShareDetector.Result candidate,
                                             int index, int backAttempts) {
        if (controlScanStore == null || !pkg.equals(controlScanStore.pending())) {
            verifyingControlPackage = "";
            return;
        }
        if (scanVerificationExpired()) {
            verifyingControlPackage = "";
            finishControlScan(pkg, "verification_timeout", candidate);
            return;
        }
        AccessibilityNodeInfo active = getRootInActiveWindow();
        boolean copyVisible = scanCopyVisible(pkg, active);
        if (!copyVisible && THREADS.equals(pkg) && scanThreadsShareViaOpened &&
            ThreadsShareVia.findMore(active) != null && backAttempts < 3) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            handler.postDelayed(() -> dismissVerifiedControlShare(pkg, candidate,
                index, backAttempts + 1), 650);
            return;
        }
        if (!copyVisible) {
            if (candidate.count == 1) {
                // The Copy link sheet proves the clicked action, but the app
                // may have moved to another post while the sheet was open.
                // Retain the selector only after the same live target returns.
                AccessibilityNodeInfo source = getRootInActiveWindow();
                if (source == null || source.getPackageName() == null ||
                    !pkg.contentEquals(source.getPackageName())) {
                    if (backAttempts < 3) {
                        handler.postDelayed(() -> dismissVerifiedControlShare(pkg,
                            candidate, index, backAttempts + 1), 250);
                        return;
                    }
                    verifyingControlPackage = "";
                    finishControlScan(pkg, "discovered", candidate);
                    return;
                }
                GenericShareDetector.Result current = genericShareDetector.scan(source);
                if (!candidate.sameTargets(current)) {
                    verifyingControlPackage = "";
                    if (resettleChangedControl(pkg, candidate)) return;
                    finishControlScan(pkg, "discovered", current);
                    return;
                }
                verifyingControlPackage = "";
                finishControlScan(pkg, "verified", candidate);
                return;
            }
            // Back can dismiss the sheet, navigate away, or expose a different post.
            // Re-read every control before testing another visible post.
            GenericShareDetector.Result now = "com.reddit.frontpage".equals(pkg) ?
                currentRedditPostScreen(pkg, candidate, index) :
                sameControlScreen(pkg, candidate);
            if (now == null) Log.d("MediaDownloader",
                "Control scan post changed after Share package=" + pkg);
            if (now != null && index + 1 < candidate.count) {
                if (beginScanShareAction(pkg, candidate, index + 1)) return;
            }
            verifyingControlPackage = "";
            finishControlScan(pkg, now == null || index + 1 < candidate.count ?
                "discovered" : "verified", candidate);
            return;
        }
        if (backAttempts >= 3) {
            verifyingControlPackage = "";
            finishControlScan(pkg, "share_open", candidate);
            return;
        }
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> dismissVerifiedControlShare(pkg, candidate,
            index, backAttempts + 1), 650);
    }

    private static boolean clickControl(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try { return node.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
        catch (RuntimeException ignored) { return false; }
    }

    private boolean scanVerificationExpired() {
        long started = controlScanStore == null ? 0 : controlScanStore.startedAt();
        return started <= 0 ||
            System.currentTimeMillis() - started >= MAX_SCAN_VERIFICATION_MS;
    }

    private boolean advanceTikTokScan(AccessibilityNodeInfo root, String pkg,
                                      GenericShareDetector.Result result, long elapsed) {
        if (!TIKTOK.equals(pkg) || scanFeedScrolls >= MAX_TIKTOK_SCAN_FEED_SCROLLS ||
            elapsed >= MAX_SCAN_VERIFICATION_MS - 1500) return false;
        AccessibilityNodeInfo pager =
            RepresentativePostNavigator.tikTokFeedToAdvance(root, pkg, result);
        if (pager == null) return false;
        if (!pager.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
            scanFeedScrolls = MAX_TIKTOK_SCAN_FEED_SCROLLS;
            return false;
        }
        scanFeedScrolls++;
        Log.d("MediaDownloader", "Control scan TikTok feed advance step=" + scanFeedScrolls +
            " reason=" + (result.count == 0 ? "live_preview" : "missing_post_key"));
        scanSettlingCandidate = null;
        scanSettlingAt = 0;
        scheduleControlScan(1000);
        return true;
    }

    private boolean revealFeedShareForScan(String pkg, Rect media) {
        Rect window = new Rect();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null ||
            !pkg.contentEquals(root.getPackageName())) return false;
        root.getBoundsInScreen(window);
        int x = Math.max(window.left + 1, Math.min(window.centerX(), window.right - 1));
        int startY = Math.min(media.bottom - 40,
            window.top + window.height() * 4 / 5);
        int endY = Math.max(window.top + window.height() / 4,
            startY - window.height() / 4);
        if (startY - endY < window.height() / 4) return false;
        final int dragMs = 700;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(
                    path, 0, dragMs)).build();
        scanFeedScrolls++;
        Log.d("MediaDownloader", "Control scan feed reveal package=" + pkg +
            " step=" + scanFeedScrolls + " media=" + media.toShortString() +
            " drag=" + (startY - endY));
        scanSettlingCandidate = null;
        scanSettlingAt = 0;
        if (!dispatchGesture(gesture, null, null)) return false;
        // Reserve the next read now. Otherwise content events can queue a scan
        // during the drag, ahead of the gesture completion callback.
        scheduleControlScan(dragMs + 1000);
        return true;
    }

    private boolean beginScanShareAction(String pkg, GenericShareDetector.Result candidate,
                                         int index) {
        if ("footer_slot".equals(candidate.selectorKind)) return false;
        scanThreadsShareViaOpened = false;
        GenericShareDetector.Result current = "com.reddit.frontpage".equals(pkg) ?
            currentRedditPostScreen(pkg, candidate, index) :
            sameControlScreen(pkg, candidate);
        if (current == null) {
            Log.d("MediaDownloader", "Control scan target moved before action package=" + pkg);
            return false;
        }
        Runnable verify = () -> handler.postDelayed(() -> verifyControlShare(pkg, candidate,
            index, System.currentTimeMillis() + 3500), 600);
        // Click the node from the just-validated window. A feed can recycle the
        // original AccessibilityNodeInfo while preserving its on-screen bounds.
        AccessibilityNodeInfo action = current.actionAt(candidate.candidateBounds.get(index));
        if (action == null && "com.instagram.barcelona".equals(pkg))
            action = current.actionForPost(candidate, index);
        if (action != null) {
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active == null || !action.refresh() || !ControlWindow.visible(action, active) ||
                !new ControlWindow(this, overlay, active, false, false).clear(ControlWindow.box(action)))
                return false;
            if (!clickControl(action)) {
                Log.d("MediaDownloader", "Control scan click rejected package=" + pkg);
                return false;
            }
            verify.run();
            return true;
        }
        return false;
    }

    private boolean resettleChangedControl(String pkg,
            GenericShareDetector.Result candidate) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null ||
            !pkg.contentEquals(root.getPackageName())) return false;
        GenericShareDetector.Result current = genericShareDetector.scan(root);
        if (candidate.sameTargets(current)) return false;
        if (scanVerificationExpired()) {
            finishControlScan(pkg, "verification_timeout", current);
            return true;
        }
        // A feed may add another visible post between settling and the click.
        // Re-evaluate the whole screen instead of verifying a stale subset.
        scanSettlingCandidate = null;
        scanSettlingAt = 0;
        Log.d("MediaDownloader", "Control scan restarting changed screen package=" + pkg +
            " before=" + candidate.count + " after=" + current.count);
        scheduleControlScan(250);
        return true;
    }

    private GenericShareDetector.Result sameControlScreen(
            String pkg, GenericShareDetector.Result original) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null ||
            !pkg.contentEquals(root.getPackageName())) return null;
        GenericShareDetector.Result now = genericShareDetector.scan(root);
        if (!original.sameTargets(now))
            Log.d("MediaDownloader", "Control scan return target package=" + pkg + " " +
                "before=" + original.status + "/" + original.count + "/" +
                original.selectorKind + "/" + original.candidateBounds + "/" +
                original.selectorKeys +
                " after=" + now.status + "/" + now.count + "/" +
                now.selectorKind + "/" + now.candidateBounds + "/" +
                now.selectorKeys);
        return original.sameTargets(now) ? now : null;
    }

    private GenericShareDetector.Result currentRedditPostScreen(String pkg,
            GenericShareDetector.Result original, int index) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null ||
            !pkg.contentEquals(root.getPackageName())) return null;
        GenericShareDetector.Result now = genericShareDetector.scan(root);
        return original.currentPostSlot(now, index) == null ? null : now;
    }

    private AccessibilityNodeInfo findScanCopyInWindow(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo labeled = findCopyInWindow(root);
        if (labeled != null || root == null || root.getPackageName() == null) return labeled;
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        String pkg = root.getPackageName().toString();
        AccessibilityNodeInfo[] match = new AccessibilityNodeInfo[1];
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (match[0] != null ||
                node.getPackageName() == null ||
                !pkg.contentEquals(node.getPackageName())) return;
            String description = node.getContentDescription() == null ? "" :
                node.getContentDescription().toString();
            String text = node.getText() == null ? "" : node.getText().toString();
            boolean namedCopy = "Copy link".equalsIgnoreCase(description) ||
                "Copy link".equalsIgnoreCase(text) ||
                "复制链接".equals(description) || "复制链接".equals(text) ||
                "نسخ الرابط".equals(description) || "نسخ الرابط".equals(text);
            if (!namedCopy && (!node.isClickable() ||
                !GenericSharePolicy.isCopyLinkId(node.getViewIdResourceName()))) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (Rect.intersects(window, bounds)) match[0] = node;
        });
        return complete ? match[0] : null;
    }

    private void finishControlScan(String pkg, String status, GenericShareDetector.Result result) {
        long version = -1;
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(pkg, 0);
            version = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception ignored) { }
        status = controlScanStore.complete(pkg, status, result, version);
        Log.d("MediaDownloader", "Control scan package=" + pkg + " status=" + status +
            " candidates=" + (result == null ? 0 : result.count) + " keyed=" +
            (result == null ? 0 : result.postKeys.stream()
                .filter(key -> !key.isEmpty()).count()) + " unverified=" +
            (result == null ? 0 : result.unverifiedCount));
        boolean returnFromPost = pkg.equals(scanOpenedPostPackage);
        scanOpenedPostPackage = "";
        scanDismissedPriorSharePackage = "";
        scanFeedScrolls = 0;
        scanSettlingCandidate = null;
        scanSettlingAt = 0;
        scanThreadsShareViaOpened = false;
        scanGeometryPackage = "";
        scanWindowBounds.setEmpty();
        scanGeometrySince = 0;
        if (returnFromPost && !"share_open".equals(status)) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && pkg.contentEquals(root.getPackageName()) &&
                findScanCopyInWindow(root) == null) performGlobalAction(GLOBAL_ACTION_BACK);
        }
        Intent returnIntent = new Intent(this, ControlScanActivity.class);
        returnIntent.putExtra(ControlScanActivity.EXTRA_COMPLETED, pkg);
        returnIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP |
            Intent.FLAG_ACTIVITY_SINGLE_TOP);
        handler.postDelayed(() -> {
            try { startActivity(returnIntent); }
            catch (Exception error) {
                DiagnosticsStore.record(this, "control_scan.return", error);
            }
        }, returnFromPost ? 450 : 0);
    }

    private void scheduleVisibilityCheck() {
        scheduleVisibilityCheck(0);
    }

    private void scheduleVisibilityCheck(long delayMs) {
        if (visibilityCheckQueued) {
            if (delayMs != 0 || visibilityCheckImmediate) return;
            handler.removeCallbacks(visibilityCheck);
        }
        visibilityCheckQueued = true;
        visibilityCheckImmediate = delayMs == 0;
        handler.postDelayed(visibilityCheck, delayMs);
    }

    private void syncVisibility() {
        if (collecting) return;
        if (overlay == null && !android.provider.Settings.canDrawOverlays(this)) return;
        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        if (activeRoot == null || activeRoot.getPackageName() == null) return;
        String activePackage = activeRoot.getPackageName().toString();
        if (SYSTEM_UI.equals(activePackage)) return;
        if (!isSourcePackage(activePackage) && !getPackageName().equals(activePackage)) {
            hideOverlay();
            return;
        }
        if (activeRoot != null && activeRoot.getPackageName() != null &&
            getPackageName().contentEquals(activeRoot.getPackageName()) && !isOverlayWindow(activeRoot)) {
            hideOverlay();
            return;
        }
        List<AccessibilityWindowInfo> windows = getWindows();
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            // Do not choose the first visible app when multiple panes are visible.
            if (isSourcePackage(activePackage) && window.getId() != activeRoot.getWindowId()) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String topApp = root.getPackageName().toString();
            // Android can report the floating button as an application window.
            if (getPackageName().equals(topApp)) {
                if (isOverlayWindow(root)) continue;
                hideOverlay();
                return;
            }
            if (!isSourcePackage(topApp)) {
                hideOverlay();
                return;
            }
            activePane = OverlayPane.split(windows, window);
            paneWindow = activePane == null ? -1 : window.getId();
            if (activePane != null && activePane.isEmpty()) {
                hideOverlay();
                return;
            }
            if (TIKTOK.equals(topApp)) {
                boolean landscape = isLandscape(root);
                Rect screen = new Rect();
                root.getBoundsInScreen(screen);
                Rect video = landscape ? findTikTokVideoBounds(root) :
                    findTikTokPortraitVideoBounds(windows, screen);
                Rect rightControl = landscape ? null : findTikTokBounds(root, screen, false);
                showOverlay(TIKTOK, landscape ? OverlayPlacement.TIKTOK_LANDSCAPE : OverlayPlacement.TIKTOK,
                    video, screen, rightControl);
            } else if (INSTAGRAM.equals(topApp)) {
                OverlayPlacement instagramPlacement = isInstagramReelViewer(root) ?
                    OverlayPlacement.INSTAGRAM_REEL : OverlayPlacement.INSTAGRAM_FEED;
                showOverlay(INSTAGRAM, instagramPlacement);
            } else if (REDNOTE.equals(topApp)) {
                if (isRedNoteLandscapePlayer(root)) {
                    Rect screen = new Rect();
                    root.getBoundsInScreen(screen);
                    showOverlay(REDNOTE, OverlayPlacement.REDNOTE_LANDSCAPE,
                        findRedNoteLandscapeVideoBounds(root), screen, null);
                } else if (isRedNoteFullScreenPhoto(root) || RedNotePhotoLayer.covering(root)) {
                    showOverlay(REDNOTE, OverlayPlacement.REDNOTE_PHOTO);
                } else if (find(root, "Say something") == null || findRedNoteShare(root) == null) hideOverlay();
                else showOverlay(REDNOTE, find(root, "Picture, No.") == null ?
                    OverlayPlacement.REDNOTE_VIDEO : OverlayPlacement.REDNOTE_PHOTO);
            } else showOverlay(topApp, OverlayPlacement.REGISTERED);
            return;
        }
    }

    private boolean isOverlayWindow(AccessibilityNodeInfo root) {
        if (root == null) return false;
        CharSequence description = root.getContentDescription();
        if (description != null && description.toString().startsWith("Download current post")) return true;
        for (int i = 0; i < root.getChildCount(); i++) {
            if (isOverlayWindow(root.getChild(i))) return true;
        }
        return false;
    }

    private void showOverlay(String app, OverlayPlacement newPlacement) {
        showOverlay(app, newPlacement, null, null, null);
    }

    private void showOverlay(String app, OverlayPlacement newPlacement, Rect videoBounds,
                             Rect screenBounds, Rect rightControlBounds) {
        // A display rotation can leave the old overlay surface visible to WindowManager
        // but empty on screen. Give portrait and landscape their own fresh view surface.
        if (overlay != null && app.equals(sourceApp) && newPlacement != placement &&
            ((TIKTOK.equals(app) && (newPlacement == OverlayPlacement.TIKTOK ||
                newPlacement == OverlayPlacement.TIKTOK_LANDSCAPE)) ||
             (REDNOTE.equals(app) && (newPlacement == OverlayPlacement.REDNOTE_VIDEO ||
                newPlacement == OverlayPlacement.REDNOTE_LANDSCAPE)))) {
            if (TIKTOK.equals(app)) tikTokPortraitRestoreUntil = newPlacement == OverlayPlacement.TIKTOK ?
                android.os.SystemClock.uptimeMillis() + 2000 : 0;
            hideOverlay();
        }
        if (overlay != null) {
            if (!app.equals(sourceApp) || newPlacement != placement ||
                !java.util.Objects.equals(activePane, placedPane) ||
                !java.util.Objects.equals(tiktokVideoBounds, videoBounds) ||
                !java.util.Objects.equals(tiktokScreenBounds, screenBounds) ||
                !java.util.Objects.equals(tiktokRightControlBounds, rightControlBounds)) {
                sourceApp = app;
                placement = newPlacement;
                tiktokVideoBounds = videoBounds == null ? null : new Rect(videoBounds);
                tiktokScreenBounds = screenBounds == null ? null : new Rect(screenBounds);
                tiktokRightControlBounds = rightControlBounds == null ? null : new Rect(rightControlBounds);
                refreshOverlay();
            }
            return;
        }
        sourceApp = app;
        placement = newPlacement;
        tiktokVideoBounds = videoBounds == null ? null : new Rect(videoBounds);
        tiktokScreenBounds = screenBounds == null ? null : new Rect(screenBounds);
        tiktokRightControlBounds = rightControlBounds == null ? null : new Rect(rightControlBounds);
        // Use the application context so the window gets its own overlay token,
        // rather than inheriting this accessibility service's overlay token.
        windowManager = (WindowManager) getApplicationContext().getSystemService(WINDOW_SERVICE);
        ImageView icon = new ImageView(this);
        OverlaySettings.style(icon, this, settings, customIcons);
        icon.setContentDescription("Download current post. Long press to open Media Downloader");
        icon.setOnTouchListener((button, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                long now = System.nanoTime();
                if (button.isHardwareAccelerated()) button.getViewTreeObserver().registerFrameCommitCallback(() ->
                    Log.i("MediaDownloader", "Feedback frameUs=" + ((System.nanoTime() - now) / 1000L)));
                // Shrink immediately. Changing the whole view's alpha on its
                // first press can stall the initial frame on slower renderers.
                button.animate().cancel();
                button.setScaleX(0.78f);
                button.setScaleY(0.78f);
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                       event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                button.animate().scaleX(1f).scaleY(1f).setDuration(300).start();
            }
            return false;
        });
        icon.setOnClickListener(this);
        icon.setOnLongClickListener(view -> {
            Intent open = new Intent(this, MainActivity.class);
            open.putExtra(MainActivity.EXTRA_PAGE, MainActivity.DOWNLOADS_PAGE);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(open);
            return true;
        });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(0, 0,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        if (!placeOverlay(params)) return;
        try {
            windowManager.addView(icon, params);
        } catch (RuntimeException error) {
            DiagnosticsStore.record(this, "overlay.add_view", error);
            Log.e("MediaDownloader", "Could not add overlay", error);
            return;
        }
        overlay = icon;
        overlayParams = params;
    }

    private void refreshOverlay() {
        if (overlay == null || overlayParams == null || settings == null) return;
        OverlaySettings.style(overlay, this, settings, customIcons);
        if (!placeOverlay(overlayParams)) {
            hideOverlay();
            return;
        }
        windowManager.updateViewLayout(overlay, overlayParams);
    }

    private boolean placeOverlay(WindowManager.LayoutParams params) {
        placedPane = activePane == null ? null : new Rect(activePane);
        if (placedPane != null) {
            OverlaySettings.place(params, this, settings, placement);
            return OverlayPane.place(windowManager, params, placedPane,
                settings.get(placement.height), getWindows());
        }
        if ((placement == OverlayPlacement.TIKTOK_LANDSCAPE ||
            placement == OverlayPlacement.REDNOTE_LANDSCAPE) && tiktokScreenBounds != null &&
            !tiktokScreenBounds.isEmpty())
            OverlaySettings.placeLandscapeVideo(params, this, settings, placement, tiktokVideoBounds,
                tiktokScreenBounds.width(), tiktokScreenBounds.height());
        else if (placement == OverlayPlacement.TIKTOK && tiktokScreenBounds != null &&
            !tiktokScreenBounds.isEmpty()) {
            int topInset = Build.VERSION.SDK_INT >= 30 ?
                windowManager.getCurrentWindowMetrics().getWindowInsets()
                    .getInsets(WindowInsets.Type.statusBars()).top : 0;
            Rect rightControl = tiktokRightControlBounds;
            if (topInset > 0 && rightControl != null) {
                lastTikTokPortraitControlBounds = new Rect(rightControl);
                lastTikTokPortraitInset = topInset;
                lastTikTokPortraitScreenWidth = tiktokScreenBounds.width();
                lastTikTokPortraitScreenHeight = tiktokScreenBounds.height();
                tikTokPortraitRestoreUntil = 0;
            } else if (android.os.SystemClock.uptimeMillis() < tikTokPortraitRestoreUntil &&
                lastTikTokPortraitControlBounds != null &&
                lastTikTokPortraitScreenWidth == tiktokScreenBounds.width() &&
                lastTikTokPortraitScreenHeight == tiktokScreenBounds.height()) {
                // Window metrics and child bounds can still describe the rotated player
                // during the first portrait frame. Keep the last safe control anchor.
                rightControl = lastTikTokPortraitControlBounds;
                topInset = lastTikTokPortraitInset;
            }
            OverlaySettings.placeTikTokPortrait(params, this, settings, tiktokScreenBounds.height(),
                tiktokVideoBounds == null ? 0 :
                    tiktokVideoBounds.bottom - tiktokScreenBounds.top - topInset,
                rightControl == null ? 0 :
                    rightControl.top - tiktokScreenBounds.top - topInset);
        }
        else OverlaySettings.place(params, this, settings, placement);
        return true;
    }

    private void hideOverlay() {
        pressPending = false;
        if (overlay == null) return;
        windowManager.removeView(overlay);
        overlay = null;
        overlayParams = null;
        tiktokVideoBounds = null;
        tiktokScreenBounds = null;
        tiktokRightControlBounds = null;
    }

    private Rect findTikTokVideoBounds(AccessibilityNodeInfo root) {
        if (root == null) return null;
        Rect screenBounds = new Rect();
        root.getBoundsInScreen(screenBounds);
        List<AccessibilityNodeInfo> players = root.findAccessibilityNodeInfosByViewId(
            "com.zhiliaoapp.musically:id/player_view");
        if (players == null) return null;
        AccessibilityNodeInfo player = null;
        Rect playerBounds = new Rect();
        for (AccessibilityNodeInfo candidate : players) {
            Rect bounds = new Rect();
            candidate.getBoundsInScreen(bounds);
            if (!candidate.isVisibleToUser() || bounds.isEmpty() ||
                !screenBounds.contains(bounds)) continue;
            if (player != null) return null;
            player = candidate;
            playerBounds.set(bounds);
        }
        if (player == null) return null;
        Rect best = null;
        long bestArea = Long.MAX_VALUE;
        for (int i = 0; i < player.getChildCount(); i++) {
            AccessibilityNodeInfo child = player.getChild(i);
            if (child == null) continue;
            Rect bounds = new Rect();
            child.getBoundsInScreen(bounds);
            long area = (long) bounds.width() * bounds.height();
            if (bounds.width() >= playerBounds.width() / 4 &&
                bounds.height() >= playerBounds.height() / 3 && area < bestArea &&
                playerBounds.contains(bounds)) {
                best = bounds;
                bestArea = area;
            }
        }
        return best == null ? playerBounds : best;
    }

    private AccessibilityNodeInfo findTikTokCurrentFeedItem(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo pager = findNodeById(root, ":id/viewpager");
        if (pager == null) return root;
        if (overlay == null) return null;
        java.util.ArrayList<AccessibilityNodeInfo> posts = new java.util.ArrayList<>();
        collectVisibleNodesById(pager, ":id/view_rootview", posts);
        java.util.ArrayList<int[]> bounds = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo post : posts) {
            Rect rect = new Rect();
            post.getBoundsInScreen(rect);
            bounds.add(new int[] { rect.left, rect.top, rect.right, rect.bottom });
        }
        Rect window = new Rect();
        root.getBoundsInScreen(window);
        int[] button = new int[2];
        overlay.getLocationOnScreen(button);
        int selected = VisiblePostSelection.choose(window.left, window.top,
            window.right, window.bottom, button[0] + overlay.getWidth() / 2,
            button[1] + overlay.getHeight() / 2, bounds);
        Log.d("MediaDownloader", "TikTok active feed item=" + selected +
            " visibleItems=" + posts.size());
        return selected < 0 ? null : posts.get(selected);
    }

    private String tikTokStoryVisibleAccount(AccessibilityNodeInfo story) {
        if (story == null) return "";
        Rect viewer = new Rect();
        story.getBoundsInScreen(viewer);
        java.util.ArrayList<AccessibilityNodeInfo> titles = new java.util.ArrayList<>();
        collectVisibleNodesById(story, ":id/title", titles);
        String account = "";
        for (AccessibilityNodeInfo title : titles) {
            Rect bounds = new Rect();
            title.getBoundsInScreen(bounds);
            if (bounds.isEmpty() || bounds.top > viewer.top + viewer.height() / 4 ||
                title.getText() == null) continue;
            String candidate = title.getText().toString().trim();
            if (candidate.isEmpty()) continue;
            if (!account.isEmpty() && !account.equals(candidate)) return "";
            account = candidate;
        }
        return account;
    }

    private boolean isRedNoteLandscapePlayer(AccessibilityNodeInfo root) {
        return isLandscape(root) && findNodeById(root, ":id/landscapeViewPager") != null &&
            findNodeById(root, ":id/videoViewV2Wrapper") != null;
    }

    private boolean isRedNoteFullScreenPhoto(AccessibilityNodeInfo root) {
        return !isLandscape(root) && findNodeById(root, ":id/section_image") != null &&
            findNodeById(root, ":id/iv_large_image") != null;
    }

    private Rect findRedNoteLandscapeVideoBounds(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo player = findNodeById(root, ":id/videoViewV2Wrapper");
        Rect bounds = new Rect();
        if (player == null) return bounds;
        player.getBoundsInScreen(bounds);
        Rect content = findRedNoteVideoContent(player, bounds);
        return content == null ? bounds : content;
    }

    private Rect findRedNoteVideoContent(AccessibilityNodeInfo node, Rect player) {
        if (node == null) return null;
        Rect best = null;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            Rect candidate = new Rect();
            child.getBoundsInScreen(candidate);
            if ("android.view.View".contentEquals(child.getClassName()) &&
                player.contains(candidate) && candidate.width() >= player.width() / 2 &&
                candidate.width() < player.width() && candidate.height() >= player.height() / 2)
                if (best == null || candidate.width() * (long) candidate.height() >
                    best.width() * (long) best.height()) best = candidate;
            Rect nested = findRedNoteVideoContent(child, player);
            if (nested != null && (best == null || nested.width() * (long) nested.height() >
                best.width() * (long) best.height())) best = nested;
        }
        return best;
    }

    private Rect findTikTokPortraitVideoBounds(List<AccessibilityWindowInfo> windows, Rect screen) {
        Rect sheet = findTikTokBounds(windows, screen, true);
        return sheet == null ? null : new Rect(screen.left, screen.top, screen.right, sheet.top);
    }

    private Rect findTikTokBounds(List<AccessibilityWindowInfo> windows, Rect screen, boolean sheet) {
        Rect best = null;
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !TIKTOK.equals(String.valueOf(root.getPackageName()))) continue;
            Rect candidate = findTikTokBounds(root, screen, sheet);
            if (candidate != null && (best == null || candidate.top < best.top)) best = candidate;
        }
        return best;
    }

    private Rect findTikTokBounds(AccessibilityNodeInfo node, Rect screen, boolean sheet) {
        if (node == null) return null;
        CharSequence description = node.getContentDescription();
        String id = node.getViewIdResourceName();
        boolean target = sheet ? description != null && "Bottom sheet".contentEquals(description) :
            id != null && id.endsWith(":id/user_avatar") ||
                description != null && description.toString().startsWith("Like video.");
        // A visible overlay can occlude the avatar in Accessibility's visibility test.
        // Its bounded screen position still marks a control that our button must avoid.
        if (target && (!sheet || node.isVisibleToUser())) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            boolean eligible = sheet ?
                bounds.width() >= screen.width() * 3 / 4 &&
                    bounds.left >= screen.left && bounds.right <= screen.right &&
                    bounds.bottom <= screen.bottom &&
                    bounds.top > screen.top + screen.height() / 8 &&
                    bounds.top < screen.bottom - screen.height() / 8 :
                bounds.left >= screen.left + screen.width() * 3 / 4 &&
                    bounds.right <= screen.right && bounds.bottom <= screen.bottom &&
                    bounds.top > screen.top + screen.height() / 4 &&
                    bounds.top < screen.bottom - screen.height() / 8;
            if (eligible) return bounds;
        }
        Rect best = null;
        for (int i = 0; i < node.getChildCount(); i++) {
            Rect candidate = findTikTokBounds(node.getChild(i), screen, sheet);
            if (candidate != null && (best == null || candidate.top < best.top)) best = candidate;
        }
        return best;
    }

    private AccessibilityNodeInfo findNodeById(AccessibilityNodeInfo root, String suffix) {
        if (root == null) return null;
        String pkg = ControlWindow.string(root.getPackageName());
        if (ControlWindow.resource(root).endsWith(suffix)) return root;
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(pkg + suffix);
        if (matches != null) for (AccessibilityNodeInfo node : matches)
            if (node != null && node.isVisibleToUser()) return node;
        return null;
    }

    private boolean isInstagramReelViewer(AccessibilityNodeInfo root) {
        if (root == null || !root.isVisibleToUser()) return false;
        if (InstagramReelView.isAnchorId(root.getViewIdResourceName())) return true;
        for (int i = 0; i < root.getChildCount(); i++)
            if (isInstagramReelViewer(root.getChild(i))) return true;
        return false;
    }


    @Override public void onClick(View view) {
        if (collecting || pressPending || view != overlay) return;
        // Let the button commit its pressed frame before any Accessibility IPC.
        long pressed = CaptureFlow.now();
        pressPending = true;
        view.postOnAnimation(() -> handler.post(() -> {
            pressPending = false;
            if (!collecting && view == overlay && CaptureFlow.now() - pressed < 500)
                startCapture(pressed);
        }));
    }

    private void startCapture(long pressed) {
        long started = System.nanoTime();
        captureGeneration++;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !sourceApp.equals(ControlWindow.string(root.getPackageName())) ||
            !isSourcePackage(sourceApp) || !android.provider.Settings.canDrawOverlays(this)) {
            hideOverlay();
            return;
        }
        if (placedPane != null) {
            Rect current = new Rect();
            root.getBoundsInScreen(current);
            Rect button = ControlWindow.overlayBounds(overlay);
            if (paneWindow != root.getWindowId() || !placedPane.contains(button) ||
                !current.contains(button.centerX(), button.centerY())) {
                Log.i("MediaDownloader", "Capture source=" + sourceApp +
                    " screen=UNKNOWN result=window_changed elapsedMs=" + (CaptureFlow.now() - pressed) +
                    " actions=0 checks=0");
                scheduleVisibilityCheck(0);
                return;
            }
        }
        Log.d("MediaDownloader", "Overlay tapped; source=" + sourceApp);
        try {
            if (TIKTOK.equals(sourceApp)) openTikTok(root, started, pressed);
            else if (INSTAGRAM.equals(sourceApp)) openInstagram(root, started, pressed);
            else if (REDNOTE.equals(sourceApp)) openRedNote(root, started, pressed);
            else openRegistered(root, started, pressed);
        } catch (RuntimeException error) {
            Log.w("MediaDownloader", "Source unavailable " + error.getClass().getSimpleName());
            if (capture != null) capture.fail("window_unavailable");
            else message("Show the post and try again");
        }
    }

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void begin(AccessibilityNodeInfo root, String screen, MediaLinks.Resolver resolver,
                       ControlRoute route, String key, String evidence, long pressed, int revision) {
        collecting = true;
        selected = new Selection();
        ControlRequest.Definition definition = new ControlRequest.Definition(sourceApp, screen, resolver,
            route.destination());
        ControlRequest request = new ControlRequest(definition, key, root.getWindowId(), pressed);
        capture = new CaptureFlow(this, overlay, request, route, revision);
        capture.evidence = evidence;
    }

    private void openTikTok(AccessibilityNodeInfo root, long started, long pressed) {
        boolean landscape = isLandscape(root);
        AccessibilityNodeInfo story = !landscape ? findTikTokStoryViewer(root) : null;
        AccessibilityNodeInfo scope = landscape || story != null ? root : findTikTokCurrentFeedItem(root);
        if (scope == null || landscape && findTikTokVideoBounds(root) == null) {
            message("Show one video or photo under the button");
            return;
        }
        String clue = story != null ? tikTokStoryVisibleAccount(story) :
            landscape ? TikTokFeedPostIdentity.playerClue(findNodeById(root, ":id/player_view")) :
            TikTokFeedPostIdentity.visibleCreatorCaption(scope);
        ShareControlPolicy.Screen screen = story != null ? ShareControlPolicy.Screen.TIKTOK_STORY :
            ShareControlPolicy.Screen.TIKTOK_POST;
        // A Story tab can advance naturally. Check its viewer only before Share,
        // then accept one fresh link without a second copy or a movement check.
        begin(root, landscape ? "TIKTOK_PLAYER" : screen.name(), MediaLinks.Resolver.TIKTOK,
            ControlRoute.SHARE_COPY, story != null ? "" : MediaLinks.selectedKey(clue),
            story != null ? "" : clue, pressed, 0);
        capture.story = story != null;
        selected.screen = screen;
        selected.clue = clue;
        selected.pager = findNodeById(root, ":id/viewpager") != null;
        if (!capture.story && (selected.pager || landscape)) selected.epoch = tiktokFeedMotion.checkpoint();
        LiveControl control = target(root, scope, Step.SHARE, landscape || capture.story,
            !landscape && !capture.story, started,
            () -> landscape ? LiveControl.unique(root, n -> named(n, Step.SHARE)) :
                semantic(scope, screen),
            (current, node) -> {
                if (landscape) return isLandscape(current) && findTikTokVideoBounds(current) != null &&
                    (clue.isEmpty() || clue.equals(TikTokFeedPostIdentity.playerClue(
                        findNodeById(current, ":id/player_view")))) && !captureMoved();
                AccessibilityNodeInfo viewer = findTikTokStoryViewer(current);
                if (capture.story) return viewer != null &&
                    (clue.isEmpty() || clue.equals(tikTokStoryVisibleAccount(viewer)));
                if (viewer != null || selected.pager != (findNodeById(current, ":id/viewpager") != null))
                    return false;
                AccessibilityNodeInfo live = findTikTokCurrentFeedItem(current);
                return live != null && containsNode(live, node) && !captureMoved() &&
                    (clue.isEmpty() || clue.equals(TikTokFeedPostIdentity.visibleCreatorCaption(live)));
            });
        activate(control, Step.SHARE);
    }

    private void openInstagram(AccessibilityNodeInfo root, long started, long pressed) {
        boolean reel = isInstagramReelViewer(root);
        boolean feed = !reel && (findNodeById(root, ":id/reels_tray_container") != null ||
            findNodeById(root, ":id/row_feed_profile_header") != null);
        String account = reel || feed ? null : instagramStoryAccount(findInstagramStoryHeader(root));
        ShareControlPolicy.Screen screen = account != null ? ShareControlPolicy.Screen.INSTAGRAM_STORY :
            reel ? ShareControlPolicy.Screen.INSTAGRAM_REEL : ShareControlPolicy.Screen.INSTAGRAM_FEED;
        InstagramReelView.Evidence item = reel ? InstagramReelPostIdentity.read(root) : null;
        String clue = item == null ? "" : item.clue();
        begin(root, screen.name(), MediaLinks.Resolver.INSTAGRAM, ControlRoute.SHARE_COPY,
            item == null ? "" : item.key(), clue, pressed, 0);
        if (!capture.request.active()) { capture.fail(capture.request.failure()); return; }
        selected.screen = screen;
        selected.account = account;
        selected.clue = clue;
        selected.reel = reel;
        if (account == null) selected.epoch = reel ?
            instagramPostMotion.reelCheckpoint() : instagramPostMotion.homeCheckpoint();
        instagramShare(root, started, "");
    }

    private void instagramShare(AccessibilityNodeInfo root, long started, String revealed) {
        instagramShare(root, started, revealed, null);
    }

    private void instagramShare(AccessibilityNodeInfo root, long started, String revealed,
                                AccessibilityNodeInfo currentAction) {
        boolean feed = selected.screen == ShareControlPolicy.Screen.INSTAGRAM_FEED;
        LiveControl control = target(root, root, Step.SHARE, !feed, false, started, () -> {
            if (feed) {
                // The revealed group was just inspected on this stack. Never keep
                // its node across callbacks. Dispatch independently reacquires it.
                AccessibilityNodeInfo share = revealed.isEmpty() ? findShare(root, false) : currentAction;
                if (share != null) {
                    selected.clue = InstagramFeedPostIdentity.visiblePostKey(root, share);
                    capture.evidence = !revealed.isEmpty() ? revealed : selected.clue;
                    if (revealed.isEmpty()) capture.album = visibleInstagramAlbumItemsAtButton(root);
                }
                return share;
            }
            AccessibilityNodeInfo share = semantic(root, selected.screen);
            return share == null && selected.reel ? findShare(root, true) : share;
        }, (current, node) -> {
            if (selected.account != null) return selected.account.equals(
                instagramStoryAccount(findInstagramStoryHeader(current)));
            if (selected.reel != isInstagramReelViewer(current) || captureMoved()) return false;
            if (selected.reel) return InstagramReelPostIdentity.read(current).matches(selected.clue);
            AccessibilityNodeInfo liveShare = revealed.isEmpty() ? findShare(current, false) :
                findRevealedInstagramShare(current, revealedGroup(current, revealed));
            return node.equals(liveShare) && (selected.clue.isEmpty() ||
                selected.clue.equals(InstagramFeedPostIdentity.visiblePostKey(current, liveShare)));
        });
        if (control.locate()) capture.dispatch(control, Step.SHARE);
        else if (!feed || !revealed.isEmpty() || !"missing_control".equals(control.failure()) ||
            captureMoved() || !scrollInstagramFeedForShare(root)) capture.fail(control.failure());
    }

    private void openRedNote(AccessibilityNodeInfo root, long started, long pressed) {
        boolean landscape = isRedNoteLandscapePlayer(root);
        boolean zoom = !landscape && RedNotePhotoLayer.covering(root);
        boolean photo = zoom || isRedNoteFullScreenPhoto(root);
        boolean detail = findNodeById(root, ":id/noteDetailRoot") != null;
        boolean feed = !detail && findNodeById(root, ":id/matrix_video_feed_note_detail_list") != null;
        String clue = detail ? RedNotePostIdentity.visibleTitleAndAccount(root) :
            feed ? RedNotePostIdentity.visibleVideoCreatorCaption(root) : "";
        String screen = landscape ? "REDNOTE_PLAYER" : photo ? "REDNOTE_PHOTO" :
            feed ? "REDNOTE_VIDEO" : "REDNOTE_POST";
        if (landscape && findRedNoteLandscapeVideoBounds(root).isEmpty() ||
            !landscape && !photo && !detail && !feed && find(root, "Say something") == null) {
            message("Open the photo or video first");
            return;
        }
        boolean overflow = !landscape && !photo && named(findNodeById(root, ":id/moreOperateIV"), Step.MORE);
        begin(root, screen, MediaLinks.Resolver.REDNOTE,
            photo ? ControlRoute.AUTO : overflow ? ControlRoute.MORE_COPY : ControlRoute.SHARE_COPY,
            MediaLinks.selectedKey(clue), clue, pressed, 0);
        selected.screen = ShareControlPolicy.Screen.REDNOTE_POST;
        selected.epoch = redNotePostMotion.checkpoint();
        selected.clue = clue;
        if (detail || feed) selected.red = new RedNotePostReturn.Target(feed, clue);
        if (zoom) {
            selected.zoomPhoto = true;
            selected.detailWindow = root.getWindowId();
            if (!detail || clue.isEmpty()) { capture.fail("ambiguous_target"); return; }
            LiveControl collapse = new LiveControl(this, overlay, capture.request, root, root, Step.REVEAL,
                capture.workflow, false, false, started, () -> RedNotePhotoLayer.zoom(root),
                RedNotePhotoLayer::zoomButton, (current, node) -> !captureMoved() &&
                    RedNotePhotoLayer.sameDetail(current, clue) && node.equals(RedNotePhotoLayer.zoom(current)));
            if (!collapse.locate()) { capture.fail(collapse.failure()); return; }
            if (capture.dispatch(collapse, Step.REVEAL)) capture.after(280, () -> awaitRedNoteReveal(0));
            return;
        }
        if (photo) { redNotePhoto(root, started); return; }
        redNoteAction(root, started, landscape);
    }

    private void redNoteAction(AccessibilityNodeInfo root, long started, boolean player) {
        AccessibilityNodeInfo more = player ? null : findNodeById(root, ":id/moreOperateIV");
        boolean useMore = more != null && more.isVisibleToUser() && named(more, Step.MORE);
        Step role = useMore ? Step.MORE : Step.SHARE;
        LiveControl control = target(root, root, role, true, false, started,
            () -> useMore || player ? LiveControl.unique(root, n -> named(n, role)) :
                semantic(root, ShareControlPolicy.Screen.REDNOTE_POST),
            (current, node) -> {
                if (player) return isRedNoteLandscapePlayer(current) && !captureMoved();
                if (captureMoved() || RedNotePhotoLayer.covering(current)) return false;
                if (selected.zoomPhoto && (current.getWindowId() != selected.detailWindow ||
                    RedNotePhotoLayer.embedded(current) == null)) return false;
                if (selected.red == null) return find(current, "Say something") != null;
                if (selected.red.videoFeed !=
                    (findNodeById(current, ":id/matrix_video_feed_note_detail_list") != null))
                    return false;
                String live = selected.red.videoFeed ? RedNotePostIdentity.visibleVideoCreatorCaption(current)
                    : RedNotePostIdentity.visibleTitleAndAccount(current);
                return selected.clue.isEmpty() || selected.clue.equals(live);
            });
        activate(control, role);
    }

    private void redNotePhoto(AccessibilityNodeInfo root, long started) {
        AccessibilityNodeInfo viewNote = findNodeById(root, ":id/tv_view_note");
        selected.searchPhoto = viewNote != null && viewNote.isVisibleToUser();
        if (!selected.searchPhoto && findNodeById(root, ":id/section_share") != null) {
            redNotePhotoShare(root, started);
            return;
        }
        String id = selected.searchPhoto ? ":id/tv_view_note" : ":id/iv_large_image";
        LiveControl reveal = new LiveControl(this, overlay, capture.request, root, root, Step.REVEAL,
            capture.workflow, false, false, started, () -> findNodeById(root, id),
            n -> ControlWindow.resource(n).equals(REDNOTE + id),
            (current, node) -> isRedNoteFullScreenPhoto(current) && !captureMoved() &&
                node.equals(findNodeById(current, id)));
        if (!reveal.locate()) { capture.fail(reveal.failure()); return; }
        if (capture.dispatch(reveal, Step.REVEAL)) capture.after(280, () -> awaitRedNoteReveal(0));
    }

    private void awaitRedNoteReveal(int attempt) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !REDNOTE.equals(ControlWindow.string(root.getPackageName())) || captureMoved()) {
            capture.fail("media_changed");
            return;
        }
        long started = System.nanoTime();
        if (selected.zoomPhoto) {
            if (root.getWindowId() != selected.detailWindow ||
                !RedNotePhotoLayer.sameDetail(root, selected.clue)) {
                capture.fail("media_changed");
                return;
            }
            if (RedNotePhotoLayer.embedded(root) != null) {
                redNoteAction(root, started, false);
                return;
            }
            if (attempt < 3) capture.after(240, () -> awaitRedNoteReveal(attempt + 1));
            else capture.fail("missing_control");
            return;
        }
        if (selected.searchPhoto && findNodeById(root, ":id/tv_view_note") == null &&
            findNodeById(root, ":id/noteDetailRoot") != null && find(root, "Say something") != null) {
            selected.clue = RedNotePostIdentity.visibleTitleAndAccount(root);
            selected.red = new RedNotePostReturn.Target(false, selected.clue);
            selected.detailWindow = root.getWindowId();
            redNoteAction(root, started, false);
            return;
        }
        if (!selected.searchPhoto && isRedNoteFullScreenPhoto(root) &&
            findNodeById(root, ":id/section_share") != null) {
            redNotePhotoShare(root, started);
            return;
        }
        if (attempt < 6) capture.after(440, () -> awaitRedNoteReveal(attempt + 1));
        else capture.fail("missing_control");
    }

    private void redNotePhotoShare(AccessibilityNodeInfo root, long started) {
        LiveControl control = target(root, root, Step.SHARE, true, false, started,
            () -> LiveControl.unique(root, n -> named(n, Step.SHARE)),
            (active, node) -> isRedNoteFullScreenPhoto(active) && !captureMoved());
        activate(control, Step.SHARE);
    }

    private void openRegistered(AccessibilityNodeInfo root, long started, long pressed) {
        Step mark = applications.marking(sourceApp);
        if (mark != null) {
            markOneControl(root, mark);
            return;
        }
        int previousReads = applications.reads();
        long lookup = System.nanoTime();
        List<ApplicationRegistry.Choice> choices = applications.choices(sourceApp);
        long select = System.nanoTime();
        RegisteredPost.Inspection inspection = new RegisteredPost.Inspection(root);
        RegisteredPost post = RegisteredPost.select(inspection, overlay, choices);
        Log.i("MediaDownloader", "Registry source=" + sourceApp + " profileUs=" +
            ((select - lookup) / 1000L) + " reads=" + (applications.reads() - previousReads) +
            " selectUs=" + ((System.nanoTime() - select) / 1000L) +
            " mediaDiscovery=" + inspection.scanned + " mediaVisits=" + inspection.visits);
        if (post == null) {
            String reason = choices.isEmpty() ? "unavailable" : "ambiguous_target";
            String event = "source=" + sourceApp + " screen=UNKNOWN result=" + reason +
                " elapsedMs=" + (CaptureFlow.now() - pressed) + " actions=0 checks=0";
            Log.i("MediaDownloader", "Capture " + event);
            DiagnosticsStore.record(this, "capture.stop", event);
            applications.unresolved(sourceApp, reason);
            message(choices.isEmpty() ? "Check this app in Settings > Applications." :
                "Show one item or align the arrow with its photo or video.");
            return;
        }
        RegisteredPost.Evidence item = post.evidence;
        ApplicationProfile profile = item.choice.profile;
        ApplicationProfile.Flow flow = profile.flow();
        begin(root, flow.screen.name(), flow.resolver, flow.route, item.expected, item.expected,
            pressed, profile.revision);
        selected.registered = item;
        capture.story = flow.screen == ApplicationProfile.Screen.STORY;
        if (item.clue.isEmpty()) { capture.fail("unidentified_media"); return; }
        Step first = flow.route.first();
        if (flow.route == ControlRoute.AUTO && post.lacksShare()) first = Step.MORE;
        final Step role = first;
        LiveControl control = target(root, post.scope, role,
            flow.fixed() && !item.expected.isEmpty(), flow.anchored() && !item.expected.isEmpty(),
            started, () -> post.find(role), (current, node) -> {
                RegisteredPost live = RegisteredPost.select(current, overlay, item.choice);
                return live != null && item.same(live.evidence) && RegisteredPost.contains(live.scope, node);
            });
        activate(control, role);
    }

    private LiveControl target(AccessibilityNodeInfo root, AccessibilityNodeInfo scope, Step role,
            boolean fixed, boolean anchored, long started, LiveControl.Discovery discovery,
            LiveControl.Verify verification) {
        return new LiveControl(this, overlay, capture.request, root, scope, role, capture.workflow,
            fixed, anchored, started, discovery, n -> named(n, role), verification);
    }

    private boolean named(AccessibilityNodeInfo node, Step role) {
        if (!matchesMenuControl(node, role, false)) return false;
        if (role != Step.SHARE || selected == null ||
            selected.screen != ShareControlPolicy.Screen.INSTAGRAM_REEL &&
            selected.screen != ShareControlPolicy.Screen.INSTAGRAM_STORY) return true;
        if (!ShareControlPolicy.viewerShare(selected.screen, ControlWindow.resource(node),
            ControlWindow.string(node.getContentDescription()), ControlWindow.string(node.getText()))) return false;
        // Apply the same ownership test to a direct ID hit, discovery and the
        // refreshed node. A generic Share icon may be nested in a retained row.
        AccessibilityNodeInfo owner = node.getParent();
        for (int depth = 0; owner != null && depth < 16; depth++, owner = owner.getParent()) {
            String id = ControlWindow.resource(owner);
            if (!ShareControlPolicy.viewerOwner(selected.screen, id)) return false;
            if (selected.reel && InstagramReelView.isPagerId(id) ||
                selected.account != null && id.endsWith(":id/reel_viewer_root")) break;
        }
        return true;
    }

    private void activate(LiveControl control, Step role) {
        if (!control.locate()) { capture.fail(control.failure()); return; }
        capture.dispatch(control, role);
    }

    private static boolean containsNode(AccessibilityNodeInfo scope, AccessibilityNodeInfo node) {
        for (int i = 0; i < 32 && node != null; i++, node = node.getParent())
            if (scope.equals(node)) return true;
        return false;
    }

    private AccessibilityNodeInfo semantic(AccessibilityNodeInfo scope, ShareControlPolicy.Screen screen) {
        if (scope == null) return null;
        ShareControlDetector.Match match = controlDetector.find(scope, sourceApp, screen);
        if (match != null && named(match.node, Step.SHARE)) return match.node;
        if (controlDetector.lastDecision().contains("ambiguous=true") ||
            controlDetector.lastDecision().contains("complete=false")) return null;
        // Retain the identified owner when an app moves its action off the old rail.
        return LiveControl.unique(scope, n -> named(n, Step.SHARE));
    }

    private boolean isLandscape(AccessibilityNodeInfo root) {
        if (root != null) {
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            if (!bounds.isEmpty()) return bounds.width() > bounds.height();
        }
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private AccessibilityNodeInfo findTikTokStoryViewer(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo story = findNodeById(root, ":id/vp_story_immersive_feed");
        if (story != null && story.isVisibleToUser()) return story;
        story = findNodeById(root, ":id/vp_story_collection");
        return story != null && story.isVisibleToUser() ? story : null;
    }

    boolean captureAllowed(ControlRequest request) {
        return collecting && capture != null && capture.request == request && overlay != null &&
            overlayParams != null && request.source.app.equals(sourceApp) && isSourcePackage(sourceApp) &&
            android.provider.Settings.canDrawOverlays(this);
    }

    boolean isCaptureOverlay(AccessibilityNodeInfo root) {
        return root != null && getPackageName().equals(ControlWindow.string(root.getPackageName())) &&
            isOverlayWindow(root);
    }

    boolean matchesMenuControl(AccessibilityNodeInfo node, Step role, boolean chooser) {
        if (selected != null && selected.registered != null)
            return RegisteredPost.matches(selected.registered.choice.profile.flow(), node, role, chooser);
        return LiveControl.named(node, role, chooser);
    }

    boolean captureMoved() {
        if (selected == null || selected.epoch < 0) return false;
        if (TIKTOK.equals(sourceApp)) return !capture.story && tiktokFeedMotion.movedSince(selected.epoch);
        if (INSTAGRAM.equals(sourceApp)) return selected.reel ?
            instagramPostMotion.reelMovedSince(selected.epoch) :
            instagramPostMotion.homeMovedSince(selected.epoch);
        return REDNOTE.equals(sourceApp) && redNotePostMotion.movedSince(selected.epoch);
    }

    void clipboardFocus(boolean focus) {
        if (overlay == null || overlayParams == null || windowManager == null) return;
        if (focus) overlayParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else overlayParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        windowManager.updateViewLayout(overlay, overlayParams);
        overlay.setFocusableInTouchMode(focus);
        if (focus) overlay.requestFocus();
    }

    String confirmPayload(String link) throws Exception {
        if (captureMoved()) throw new Exception();
        if (selected.account != null) {
            String canonical = InstagramStoryCurrent.canonical(selected.account, link);
            if (selected.firstStory == null) {
                selected.firstStory = canonical;
                capture.confirm(() -> confirmInstagramStory(0));
                return null;
            }
            if (!InstagramStoryCurrent.sameStory(selected.firstStory, canonical)) throw new Exception();
            capture.evidence = MediaLinks.key(canonical);
            return canonical;
        }
        if (TIKTOK.equals(sourceApp) && !capture.story && !selected.clue.isEmpty() &&
            TikTokFeedMotionGuard.changedVisiblePost(selected.clue, visibleTikTokFeedPostKeyInWindows()))
            throw new Exception();
        if (INSTAGRAM.equals(sourceApp) && !selected.clue.isEmpty()) {
            String current = visibleInstagramPostKeyInWindows();
            // An open modal can hide the underlying item from Accessibility.
            // Only close the exact Copy sheet once. Validate again after it
            // exits, without accepting a missing or changed media clue.
            if (current.isEmpty()) {
                if (capture.dismissOwnedSheet()) {
                    capture.sourceSheetClosing();
                    return null;
                }
                // The viewer can still be rebuilding after Close. Wait only
                // for missing evidence, never for a conflicting item to change.
                if (capture.awaitingSourceReturn()) return null;
            }
            if (InstagramPostMotionGuard.changedVisiblePost(selected.clue, current)) throw new Exception();
        }
        if (selected.red != null) {
            RedNotePostReturn result = RedNotePostReturn.check(getWindows(),
                selected.redClosed ? getRootInActiveWindow() : null, selected.red, selected.redClosed);
            if (result == RedNotePostReturn.CLOSED) {
                selected.redClosed = true;
                capture.sourceSheetClosing();
            }
            if (result == RedNotePostReturn.CLOSED || result == RedNotePostReturn.WAIT) return null;
            if (result == RedNotePostReturn.CHANGED) throw new Exception();
            if (result == RedNotePostReturn.RETURNED_WITHOUT_CLUE) capture.evidence = "";
        }
        return link;
    }

    private void confirmInstagramStory(int attempts) {
        if (attempts > 12) { capture.fail("timeout"); return; }
        if (capture.dismissOwnedSheet() || dismissClipboardPreview()) {
            capture.after(210, () -> confirmInstagramStory(attempts + 1));
            return;
        }
        long started = System.nanoTime();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !INSTAGRAM.equals(ControlWindow.string(root.getPackageName())) ||
            !selected.account.equals(instagramStoryAccount(findInstagramStoryHeader(root)))) {
            if (attempts < 3) capture.after(200, () -> confirmInstagramStory(attempts + 1));
            else capture.fail("media_changed");
            return;
        }
        instagramShare(root, started, "");
    }

    boolean validateAcquisition(CaptureFlow session, String link) {
        if (session != capture || !captureAllowed(session.request) || captureMoved()) return false;
        RegisteredPost.Evidence item = selected.registered;
        if (item == null) return true;
        if (item.expected.isEmpty()) {
            if (MediaLinks.resolver(link) == MediaLinks.Resolver.SHARED_IMAGE) return false;
            RegisteredPost live = RegisteredPost.select(getRootInActiveWindow(), overlay, item.choice);
            if (live == null || !item.same(live.evidence)) return false;
        }
        return applications.bind(item.choice, session, link, item.mediaId, item.ownerId);
    }

    void captureEnded(CaptureFlow session, boolean accepted, String reason) {
        if (session != capture) return;
        Selection previous = selected;
        SetupChecks.capture(this, session, reason);
        if (previous.registered != null)
            applications.result(previous.registered.choice, session, accepted, reason);
        if (accepted && !session.evidence.isEmpty() && previous.screen != null) {
            String selector = session.selectors.get(Step.SHARE);
            if (selector != null && !selector.isEmpty())
                controlProfiles.remember(session.request.source.app, previous.screen, selector);
        }
        capture = null;
        selected = null;
        collecting = false;
        if ("destroyed".equals(reason)) return;
        if (!accepted && !"active".equals(reason) && !"saved".equals(reason)) {
            switch (reason) {
                case "media_changed": message("The post changed. Choose the item again."); break;
                case "resolver_required": message("Link found. A media resolver is required for this source."); break;
                case "unsupported_url": message("This link needs a different media resolver."); break;
                case "unidentified_media": message("This view does not identify the item. Use Android sharing."); break;
                case "ambiguous_payload": message("Share one photo or one post link."); break;
                case "unavailable": case "permission": message("Check access and try again."); break;
                case "target_obscured": message("Uncover the control and try again."); break;
                case "missing_control": case "ambiguous_target":
                    message("Show Share on one post or use Android sharing."); break;
                case "missing_menu_control": case "timeout":
                    message("Could not confirm the share. Use Android sharing or repair the button."); break;
                case "unexpected_window": case "cancelled": break;
                default: message("Could not start the download. Try sharing the post manually.");
            }
        }
        final long serial = ++captureGeneration;
        handler.postDelayed(() -> {
            if (collecting || serial != captureGeneration || overlay == null) return;
            if (previous.red == null) session.dismissOwnedSheet();
            if (previous.zoomPhoto && (accepted || "saved".equals(reason) || "active".equals(reason)))
                restoreRedNotePhoto(session, previous, serial);
            if (previous.searchPhoto && previous.detailWindow >= 0 && !previous.clue.isEmpty()) {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null && root.getWindowId() == previous.detailWindow &&
                    REDNOTE.equals(ControlWindow.string(root.getPackageName())) &&
                    findNodeById(root, ":id/noteDetailRoot") != null &&
                    previous.clue.equals(RedNotePostIdentity.visibleTitleAndAccount(root)))
                    performGlobalAction(GLOBAL_ACTION_BACK);
            }
            scheduleVisibilityCheck(0);
        }, 210);
    }

    private void restoreRedNotePhoto(CaptureFlow session, Selection previous, long serial) {
        long started = System.nanoTime();
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (pressPending || !sameZoomPost(previous, root)) return;
            LiveControl restore = new LiveControl(this, overlay, session.request, root, root, Step.RESTORE,
                session.workflow, false, false, started, () -> RedNotePhotoLayer.embedded(root),
                RedNotePhotoLayer::image, (current, node) -> sameZoomPost(previous, current) &&
                    node.equals(RedNotePhotoLayer.embedded(current)));
            if (!restore.locate() || restore.dispatch(0) == null) return;
            // Allow for the image and detail animations. This observation is
            // independent of transfer and never retries a gesture.
            handler.postDelayed(() -> {
                if (collecting || pressPending || serial != captureGeneration || overlay == null) return;
                boolean restored = false;
                try {
                    AccessibilityNodeInfo live = getRootInActiveWindow();
                    restored = sameZoomPost(previous, live) && RedNotePhotoLayer.zoom(live) != null;
                } catch (RuntimeException ignored) { }
                String result = "screen=REDNOTE_PHOTO restored=" + restored;
                Log.i("MediaDownloader", "Return " + result);
                DiagnosticsStore.trace(this, "control.return", result);
            }, 850);
        } catch (RuntimeException unavailable) {
            DiagnosticsStore.record(this, "control.return", "screen=REDNOTE_PHOTO result=window_unavailable");
        }
    }

    private boolean sameZoomPost(Selection previous, AccessibilityNodeInfo root) {
        return root != null && root.getWindowId() == previous.detailWindow &&
            REDNOTE.equals(ControlWindow.string(root.getPackageName())) &&
            !redNotePostMotion.movedSince(previous.epoch) && RedNotePhotoLayer.sameDetail(root, previous.clue);
    }

    private boolean dismissClipboardPreview() {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !"com.android.systemui".equals(
                    String.valueOf(root.getPackageName()))) continue;
            List<AccessibilityNodeInfo> previews = root.findAccessibilityNodeInfosByViewId(
                "com.android.systemui:id/clipboard_ui");
            if (previews == null || previews.isEmpty()) continue;
            List<AccessibilityNodeInfo> dismissButtons = root.findAccessibilityNodeInfosByViewId(
                "com.android.systemui:id/dismiss_button");
            if (dismissButtons == null || dismissButtons.size() != 1 ||
                !dismissButtons.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                DiagnosticsStore.trace(this, "overlay.clipboard_preview",
                    "Waiting for system clipboard preview without an actionable dismiss button");
                return true;
            }
            DiagnosticsStore.trace(this, "overlay.clipboard_preview",
                "Dismissed system clipboard preview before Story confirmation");
            return true;
        }
        return false;
    }

    private String instagramStoryAccount(AccessibilityNodeInfo header) {
        if (header == null || header.getContentDescription() == null) return null;
        Matcher match = INSTAGRAM_STORY_HEADER.matcher(header.getContentDescription());
        return match.find() ? match.group(1) : null;
    }

    private AccessibilityNodeInfo findInstagramStoryHeader(AccessibilityNodeInfo node) {
        if (node == null || !node.isVisibleToUser() ||
            ControlWindow.resource(node).endsWith(":id/reels_tray_container") ||
            ControlWindow.resource(node).endsWith(":id/avatar_image_view")) return null;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (bounds.top < getResources().getDisplayMetrics().heightPixels / 4 &&
            instagramStoryAccount(node) != null) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findInstagramStoryHeader(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo root, String needle) {
        if (root == null || !root.isVisibleToUser()) return null;
        CharSequence description = root.getContentDescription();
        CharSequence value = root.getText();
        if ((description != null && description.toString().startsWith(needle)) ||
            (value != null && value.toString().startsWith(needle))) return root;
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo match = find(root.getChild(i), needle);
            if (match != null) return match;
        }
        return null;
    }

    private AccessibilityNodeInfo findShare(AccessibilityNodeInfo root, boolean openedReel) {
        java.util.ArrayList<AccessibilityNodeInfo> candidates = new java.util.ArrayList<>();
        collectShare(root, candidates);
        if (candidates.isEmpty()) return null;
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        int[] button = new int[2];
        if (overlay != null) overlay.getLocationOnScreen(button);
        int buttonX = button[0] + (overlay == null ? 0 : overlay.getWidth() / 2);
        int buttonY = button[1] + (overlay == null ? 0 : overlay.getHeight() / 2);
        java.util.ArrayList<AccessibilityNodeInfo> mediaGroups = new java.util.ArrayList<>();
        java.util.ArrayList<AccessibilityNodeInfo> actionRows = new java.util.ArrayList<>();
        if (!openedReel && !collectInstagramFeedContext(root, mediaGroups, actionRows))
            return null;
        AccessibilityNodeInfo reel = null;
        AccessibilityNodeInfo feed = null;
        ShareActionChooser reelActions = new ShareActionChooser();
        ShareActionChooser feedActions = new ShareActionChooser();
        Rect bounds = new Rect();
        for (AccessibilityNodeInfo candidate : candidates) {
            candidate.getBoundsInScreen(bounds);
            String label = String.valueOf(candidate.getContentDescription());
            boolean reelRail = openedReel && label.equals("Share") &&
                bounds.centerX() >= screen.left + screen.width() * 4 / 5 &&
                bounds.centerY() >= screen.top + screen.height() * 3 / 5;
            boolean feedRow = !openedReel &&
                (label.startsWith("Send post.") || label.startsWith("Send reel.")) &&
                feedShareMatchesVisibleMedia(candidate,
                    bounds, mediaGroups, actionRows, buttonX, buttonY, screen);
            if (InstagramFeedSharePolicy.allowsAction(openedReel, reelRail, feedRow)) {
                AccessibilityNodeInfo action = clickableAncestor(candidate);
                if (action == null) continue;
                if (openedReel) {
                    if (reel == null) reel = candidate;
                    reelActions.offer(action);
                } else {
                    if (feed == null) feed = candidate;
                    feedActions.offer(action);
                }
            }
        }
        // The opposite view's actions may remain in the tree, but cannot win.
        AccessibilityNodeInfo best = openedReel ?
            reelActions.usable() ? reel : null : feedActions.usable() ? feed : null;
        Log.d("MediaDownloader", "Instagram share target=" +
            (best == null ? "none" : openedReel ? "opened-reel" : "feed") +
            " candidates=" + candidates.size());
        return best;
    }

    private boolean scrollInstagramFeedForShare(AccessibilityNodeInfo root) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        if (!collectInstagramMediaGroups(root, groups)) return false;
        int[] button = new int[2];
        if (overlay == null) return false;
        overlay.getLocationOnScreen(button);
        int buttonX = button[0] + overlay.getWidth() / 2;
        int buttonY = button[1] + overlay.getHeight() / 2;
        AccessibilityNodeInfo selected = null;
        Rect media = new Rect();
        for (AccessibilityNodeInfo group : groups) {
            group.getBoundsInScreen(media);
            if (InstagramFeedSharePolicy.revealContainsButton(
                    screen.width(), screen.height(), buttonX, buttonY,
                    media.left, media.top, media.right, media.bottom)) {
                if (selected != null) return false;
                selected = group;
            }
        }
        if (selected == null) {
            Log.d("MediaDownloader", "Instagram feed media not selected groups=" +
                groups.size() + " button=" + buttonX + "," + buttonY +
                " screen=" + screen.toShortString());
            return false;
        }
        selected.getBoundsInScreen(media);
        capture.album = visibleInstagramAlbumItemsInGroup(selected);
        int x = InstagramFeedSharePolicy.revealGestureX(screen.left, screen.right,
            media.left, media.right);
        if (x < screen.left || x >= screen.right) return false;
        String originalMediaKey = mediaClue(selected);
        if (originalMediaKey.isEmpty()) {
            Log.d("MediaDownloader", "Instagram hidden Share has no stable item clue");
            return false;
        }
        return dispatchInstagramFeedReveal(originalMediaKey, 0, x, screen);
    }

    private static String mediaClue(AccessibilityNodeInfo group) {
        String text = InstagramFeedPostIdentity.visibleMediaKey(group);
        if (text.isEmpty() && group != null)
            text = ControlWindow.string(group.getContentDescription()).trim();
        if (!text.isEmpty() || group == null) return text;
        // Instagram can place the profile header beside the media group
        // inside one feed item. Never search a list of adjacent items.
        AccessibilityNodeInfo item = group;
        for (int i = 0; i < 6; i++) {
            AccessibilityNodeInfo parent = item.getParent();
            if (parent == null || parent.isScrollable() ||
                ControlWindow.resource(parent).endsWith(":id/list")) break;
            item = parent;
            if (item.getChildCount() >= 3) break;
        }
        String[] header = {""};
        if (!VisibleNodeWalker.walk(item, node -> {
            if (!ControlWindow.resource(node).endsWith(":id/row_feed_profile_header")) return;
            String name = ControlWindow.string(node.getContentDescription()).trim();
            header[0] = MediaLinks.mergeKeys(header[0], name);
        })) return "";
        return MediaLinks.AMBIGUOUS.equals(header[0]) ? "" : header[0];
    }

    private AccessibilityNodeInfo revealedGroup(AccessibilityNodeInfo root, String key) {
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        if (key.isEmpty() || !collectInstagramMediaGroups(root, groups)) return null;
        AccessibilityNodeInfo match = null;
        for (AccessibilityNodeInfo group : groups) {
            if (!key.equals(mediaClue(group))) continue;
            if (match != null) return null;
            match = group;
        }
        return match;
    }

    private boolean dispatchInstagramFeedReveal(String key, int attempt, int x, Rect screen) {
        if (attempt >= 3) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getWindowId() != capture.request.originWindow ||
            !INSTAGRAM.equals(ControlWindow.string(root.getPackageName()))) return false;
        AccessibilityNodeInfo selectedGroup = revealedGroup(root, key);
        if (selectedGroup == null || !selectedGroup.refresh() || !key.equals(mediaClue(selectedGroup))) return false;
        Rect media = new Rect();
        selectedGroup.getBoundsInScreen(media);
        if (x < media.left || x >= media.right || !media.intersect(screen)) return false;
        int startY = Math.min(screen.top + screen.height() * 4 / 5, media.bottom - 4);
        int endY = startY - screen.height() / 7;
        if (startY <= media.top || endY <= screen.top) return false;
        ControlWindow window = new ControlWindow(this, overlay, root, false, false);
        if (!window.clear(new ControlTargeting.Box(x, startY, 1, 1))) return false;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 450))
                .build();
        CaptureFlow session = capture;
        if (!session.request.arm(Step.REVEAL, CaptureFlow.now(), 3000, 0)) return false;
        int generation = session.generation();
        if (!session.request.dispatchOnce(generation, CaptureFlow.now())) return false;
        this.selected.epoch = -1;
        session.armDeadline();
        if (!dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                if (session.current(generation))
                    session.after(430, () -> openScrolledInstagramShare(key, attempt + 1));
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                if (session.current(generation)) session.fail("cancelled");
            }
        }, handler)) session.fail("action_failed");
        return true;
    }

    private void openScrolledInstagramShare(String key, int revealCount) {
        long started = System.nanoTime();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getWindowId() != capture.request.originWindow ||
            !INSTAGRAM.equals(ControlWindow.string(root.getPackageName())) || isInstagramReelViewer(root)) {
            capture.fail("unexpected_window");
            return;
        }
        AccessibilityNodeInfo group = revealedGroup(root, key);
        if (group == null) { capture.fail("media_changed"); return; }
        int count = visibleInstagramAlbumItemsInGroup(group);
        if (capture.album > 1 && count > 1 && capture.album != count) {
            capture.fail("media_changed");
            return;
        }
        AccessibilityNodeInfo action = findRevealedInstagramShare(root, group);
        if (action == null) {
            Rect screen = new Rect(), media = new Rect();
            root.getBoundsInScreen(screen);
            group.getBoundsInScreen(media);
            int x = InstagramFeedSharePolicy.revealGestureX(screen.left, screen.right, media.left, media.right);
            if (media.bottom >= screen.bottom - screen.height() / 5 &&
                dispatchInstagramFeedReveal(key, revealCount, x, screen)) return;
            capture.fail("missing_control");
            return;
        }
        selected.epoch = instagramPostMotion.homeCheckpoint();
        instagramShare(root, started, key, action);
    }

    private int visibleInstagramAlbumItemsAtButton(AccessibilityNodeInfo root) {
        if (root == null || overlay == null) return 0;
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        if (!collectInstagramMediaGroups(root, groups)) return 0;
        int[] button = new int[2];
        overlay.getLocationOnScreen(button);
        int x = button[0] + overlay.getWidth() / 2;
        int y = button[1] + overlay.getHeight() / 2;
        AccessibilityNodeInfo selected = null;
        Rect bounds = new Rect();
        for (AccessibilityNodeInfo group : groups) {
            group.getBoundsInScreen(bounds);
            if (!bounds.contains(x, y)) continue;
            if (selected != null) return 0;
            selected = group;
        }
        return visibleInstagramAlbumItemsInGroup(selected);
    }

    private int visibleInstagramAlbumItemsInGroup(AccessibilityNodeInfo media) {
        if (media == null) return 0;
        final int[] total = {0};
        final boolean[] conflict = {false};
        boolean complete = VisibleNodeWalker.walk(media, node -> {
            String id = node.getViewIdResourceName();
            int count = InstagramVisibleAlbum.count(id != null &&
                id.endsWith(":id/carousel_index_indicator_text_view") &&
                node.getText() != null ? node.getText().toString() : null);
            if (count == 0 && node.getContentDescription() != null)
                count = InstagramVisibleAlbum.count(node.getContentDescription().toString());
            if (count == 0) return;
            if (total[0] != 0 && total[0] != count) conflict[0] = true;
            total[0] = count;
        });
        return complete && !conflict[0] ? total[0] : 0;
    }

    private AccessibilityNodeInfo findRevealedInstagramShare(
            AccessibilityNodeInfo root, AccessibilityNodeInfo mediaGroup) {
        if (mediaGroup == null) return null;
        Rect screen = new Rect();
        Rect media = new Rect();
        root.getBoundsInScreen(screen);
        mediaGroup.getBoundsInScreen(media);
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        java.util.ArrayList<AccessibilityNodeInfo> actionRows = new java.util.ArrayList<>();
        if (!collectInstagramFeedContext(root, groups, actionRows)) return null;
        int nextMediaTop = screen.bottom;
        Rect other = new Rect();
        for (AccessibilityNodeInfo group : groups) {
            if (mediaGroup.equals(group)) continue;
            group.getBoundsInScreen(other);
            if (other.top >= media.bottom &&
                other.right > media.left && other.left < media.right)
                nextMediaTop = Math.min(nextMediaTop, other.top);
        }
        java.util.ArrayList<AccessibilityNodeInfo> candidates = new java.util.ArrayList<>();
        collectShare(root, candidates);
        ShareActionChooser actions = new ShareActionChooser();
        AccessibilityNodeInfo selected = null;
        Rect share = new Rect();
        int tolerance = OverlaySettings.dp(this, 24);
        for (AccessibilityNodeInfo candidate : candidates) {
            String label = candidate.getContentDescription() == null ? "" :
                candidate.getContentDescription().toString();
            if (!label.startsWith("Send post.") && !label.startsWith("Send reel."))
                continue;
            candidate.getBoundsInScreen(share);
            if (media.width() < share.width() * 2) continue;
            String id = candidate.getViewIdResourceName();
            boolean matched = InstagramFeedSharePolicy.matchesRevealedMedia(
                id, share.centerX(), share.top, screen.top, screen.bottom,
                media.left, media.top, media.right, media.bottom, tolerance);
            if (!matched) {
                Rect row = new Rect();
                for (AccessibilityNodeInfo actionRow : actionRows) {
                    actionRow.getBoundsInScreen(row);
                    if (InstagramFeedSharePolicy.matchesRevealedMediaActionRow(
                            id, share.centerX(), share.top, screen.top, screen.bottom,
                            media.left, media.top, media.right, media.bottom,
                            row.left, row.top, row.right, row.bottom,
                            nextMediaTop, tolerance)) {
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) continue;
            AccessibilityNodeInfo action = clickableAncestor(candidate);
            if (action == null) continue;
            if (selected == null) selected = candidate;
            actions.offer(action);
        }
        Log.d("MediaDownloader", "Instagram revealed Share target=" +
            (actions.usable() ? "original-post" : "none") +
            " candidates=" + candidates.size() +
            " media=" + media.toShortString() +
            " nextMediaTop=" + nextMediaTop +
            " actionRows=" + actionRows.size() +
            " lastShare=" + share.toShortString());
        if (!actions.usable()) DiagnosticsStore.trace(this, "overlay.instagram_reveal_unmatched",
            "media=" + media.toShortString() + " next=" + nextMediaTop +
                " rows=" + actionRows.size() + " share=" + share.toShortString());
        return actions.usable() ? selected : null;
    }

    private boolean feedShareMatchesVisibleMedia(AccessibilityNodeInfo shareNode, Rect share,
            java.util.List<AccessibilityNodeInfo> mediaGroups,
            java.util.List<AccessibilityNodeInfo> actionRows,
            int buttonX, int buttonY, Rect screen) {
        Rect media = new Rect();
        int tolerance = OverlaySettings.dp(this, 24);
        int borderSlack = (overlay == null ? 0 : overlay.getWidth() / 2) +
            OverlaySettings.dp(this, 16);
        Rect footer = instagramFeedFooter(shareNode, share, screen, tolerance);
        for (AccessibilityNodeInfo group : mediaGroups) {
            group.getBoundsInScreen(media);
            if (media.isEmpty() || media.width() < share.width() * 2) continue;
            if (!InstagramFeedSharePolicy.matchesCurrentColumn(buttonX,
                    share.centerX(), media.left, media.right,
                    screen.width(), borderSlack)) continue;
            String shareId = shareNode.getViewIdResourceName();
            if (InstagramFeedSharePolicy.matchesCurrentPost(shareId, share.top,
                    screen.top, screen.bottom, media.top, media.bottom,
                    buttonY, tolerance))
                return true;
            if (footer != null && InstagramFeedSharePolicy.matchesCurrentPostFooter(
                    shareId, share.top, screen.top, screen.bottom, media.top,
                    media.bottom, buttonY, tolerance, footer.top, footer.bottom))
                return true;
            int nextMediaTop = screen.bottom;
            Rect next = new Rect();
            for (AccessibilityNodeInfo other : mediaGroups) {
                if (other == group) continue;
                other.getBoundsInScreen(next);
                if (next.top >= media.bottom - tolerance &&
                    next.right > media.left && next.left < media.right)
                    nextMediaTop = Math.min(nextMediaTop, next.top);
            }
            Rect row = new Rect();
            for (AccessibilityNodeInfo actionRow : actionRows) {
                actionRow.getBoundsInScreen(row);
                if (row.left > media.left + tolerance ||
                    row.right < media.right - tolerance) continue;
                if (InstagramFeedSharePolicy.matchesCurrentPostActionRow(
                        shareId, share.top, screen.top, screen.bottom,
                        media.top, media.bottom, buttonY, tolerance,
                        row.top, row.bottom, nextMediaTop)) return true;
            }
        }
        return false;
    }

    private Rect instagramFeedFooter(AccessibilityNodeInfo share, Rect action,
                                     Rect screen, int tolerance) {
        Rect footer = null;
        for (int depth = 0; share != null && depth < 5;
             depth++, share = share.getParent()) {
            Rect bounds = new Rect();
            share.getBoundsInScreen(bounds);
            if (bounds.width() >= screen.width() * 3 / 4 &&
                Math.abs(bounds.top - action.top) <= tolerance &&
                bounds.bottom >= action.bottom &&
                bounds.height() <= screen.height() / 3 &&
                bounds.bottom <= screen.bottom)
                footer = bounds;
        }
        return footer;
    }

    private void collectVisibleNodesById(AccessibilityNodeInfo root, String suffix,
            java.util.List<AccessibilityNodeInfo> found) {
        if (root == null || !root.isVisibleToUser()) return;
        String id = root.getViewIdResourceName();
        if (id != null && id.endsWith(suffix)) found.add(root);
        for (int i = 0; i < root.getChildCount(); i++)
            collectVisibleNodesById(root.getChild(i), suffix, found);
    }

    private boolean collectInstagramMediaGroups(AccessibilityNodeInfo root,
            java.util.List<AccessibilityNodeInfo> found) {
        return collectInstagramFeedContext(root, found, null);
    }

    private boolean collectInstagramFeedContext(AccessibilityNodeInfo root,
            java.util.List<AccessibilityNodeInfo> media,
            java.util.List<AccessibilityNodeInfo> actionRows) {
        return VisibleNodeWalker.walk(root, node -> {
            String id = node.getViewIdResourceName();
            if (InstagramFeedSharePolicy.isHomeMediaGroupId(id)) media.add(node);
            else if (actionRows != null &&
                InstagramFeedSharePolicy.isHomeActionRowId(id)) actionRows.add(node);
        });
    }

    private AccessibilityNodeInfo findRedNoteShare(AccessibilityNodeInfo root) {
        if (root == null || controlDetector == null) return null;
        ShareControlDetector.Match match = controlDetector.findFixed(root, REDNOTE,
            ShareControlPolicy.Screen.REDNOTE_POST);
        return match == null ? null : match.node;
    }

    private void collectShare(AccessibilityNodeInfo root, java.util.List<AccessibilityNodeInfo> found) {
        if (root == null || !root.isVisibleToUser()) return;
        CharSequence description = root.getContentDescription();
        if (description != null) {
            String label = description.toString();
            if (label.startsWith("Send post.") || label.startsWith("Send reel.") ||
                label.equals("Share")) found.add(root);
        }
        for (int i = 0; i < root.getChildCount(); i++) collectShare(root.getChild(i), found);
    }

    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node) {
        for (int depth = 0; node != null && depth < 5; depth++, node = node.getParent()) {
            if (node.isClickable() || node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK))
                return node;
        }
        return null;
    }

    private String visibleTikTokFeedPostKeyInWindows() {
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null ||
                !TIKTOK.contentEquals(root.getPackageName()) ||
                findTikTokStoryViewer(root) != null ||
                findNodeById(root, ":id/viewpager") == null) continue;
            String key = isLandscape(root) ?
                TikTokFeedPostIdentity.playerClue(findNodeById(root, ":id/player_view")) :
                TikTokFeedPostIdentity.visibleCreatorCaption(findTikTokCurrentFeedItem(root));
            if (!key.isEmpty()) return key;
        }
        return "";
    }

    private String visibleInstagramPostKeyInWindows() {
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null ||
                !INSTAGRAM.contentEquals(root.getPackageName()) ||
                selected.reel != isInstagramReelViewer(root)) continue;
            String key;
            if (selected.reel) {
                InstagramReelView.Evidence post = InstagramReelPostIdentity.read(root);
                if (MediaLinks.AMBIGUOUS.equals(post.key())) return MediaLinks.AMBIGUOUS;
                key = post.clue();
            } else {
                key = InstagramFeedPostIdentity.visiblePostKey(root, findShare(root, false));
            }
            if (!key.isEmpty()) return key;
        }
        return "";
    }

    private AccessibilityNodeInfo findCopyInWindow(AccessibilityNodeInfo root) {
        if (root == null || root.getPackageName() == null) return null;
        ShareControlDetector.Match match = controlDetector.find(root,
            root.getPackageName().toString(), ShareControlPolicy.Screen.COPY_LINK);
        return match == null ? null : clickableAncestor(match.node);
    }

}
