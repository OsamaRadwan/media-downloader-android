package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.ClipDescription;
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
    private WindowManager.LayoutParams overlayParams;
    private ImageView overlay;
    private OverlayPreferences settings;
    private CustomIconStore customIcons;
    private ShareControlProfiles controlProfiles;
    private ShareControlDetector controlDetector;
    private ShareControlDetector.Match activeShareMatch;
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
    private int scanShareRetries;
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
    private boolean landscapeCapture;
    private boolean redNoteSearchPhotoCapture;
    private boolean visibilityCheckQueued;
    private boolean visibilityCheckImmediate;
    private boolean tiktokStoryCapture;
    private String instagramStoryAccountAtTap;
    private String instagramStoryFirstLink;
    private final TikTokFeedMotionGuard tiktokFeedMotion = new TikTokFeedMotionGuard();
    private long tiktokFeedCaptureEpoch = -1;
    private String tiktokFeedPostKeyAtTap = "";
    private final InstagramPostMotionGuard instagramPostMotion = new InstagramPostMotionGuard();
    private long instagramPostCaptureEpoch = -1;
    private boolean instagramReelCapture;
    private String instagramPostKeyAtTap = "";
    private int instagramExpectedAlbumItems;
    private final RedNotePostMotionGuard redNotePostMotion = new RedNotePostMotionGuard();
    private long redNotePostCaptureEpoch = -1;
    private RedNotePostReturn.Target redNotePostAtTap;
    private boolean redNoteShareDismissedAfterCopy;
    private final Runnable visibilityCheck = () -> {
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
        syncVisibility();
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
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
        if (controlScanStore != null && eventPackage.equals(controlScanStore.pending()) &&
            (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
             type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
             type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
            scheduleControlScan(450);
        if (!isSourcePackage(eventPackage) && !getPackageName().equals(eventPackage)) {
            if (!SYSTEM_UI.equals(eventPackage) && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                // A source app can briefly raise a foreign window while its Share sheet
                // copies a Story link. Keep the focused overlay until the active app
                // itself changes; otherwise Android denies the pending clipboard read.
                AccessibilityNodeInfo active = getRootInActiveWindow();
                if (collecting && active != null && active.getPackageName() != null &&
                    isSourcePackage(String.valueOf(active.getPackageName()))) {
                    Log.d("MediaDownloader", "Keeping collection during transient window=" + eventPackage);
                    return;
                }
                handler.removeCallbacks(visibilityCheck);
                visibilityCheckQueued = false;
                visibilityCheckImmediate = false;
                if (collecting) {
                    instagramStoryAccountAtTap = null;
                    instagramStoryFirstLink = null;
                    tiktokStoryCapture = false;
                    tiktokFeedCaptureEpoch = -1;
                    tiktokFeedPostKeyAtTap = "";
                    instagramPostCaptureEpoch = -1;
                    instagramPostKeyAtTap = "";
                    instagramExpectedAlbumItems = 0;
                    redNotePostCaptureEpoch = -1;
                    redNotePostAtTap = null;
                    redNoteShareDismissedAfterCopy = false;
                    releaseOverlayFocus();
                    collecting = false;
                    landscapeCapture = false;
                    redNoteSearchPhotoCapture = false;
                }
                hideOverlay();
            }
            return;
        }
        if (collecting) return;
        scheduleVisibilityCheck(type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ? 0 : 50);
    }

    private static boolean isSourcePackage(String name) {
        return SourceControlCatalog.supports(name);
    }

    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        collecting = false;
        instagramStoryAccountAtTap = null;
        instagramStoryFirstLink = null;
        handler.removeCallbacks(visibilityCheck);
        handler.removeCallbacks(controlScan);
        verifyingControlPackage = "";
        if (controlScanStore != null && controlScanListener != null)
            controlScanStore.preferences().unregisterOnSharedPreferenceChangeListener(controlScanListener);
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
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
            scanShareRetries = 0;
            scanThreadsShareViaOpened = false;
            scanGeometryPackage = "";
            scanWindowBounds.setEmpty();
            scanGeometrySince = 0;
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
                        scanShareRetries = 0;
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
                        scanSettlingCandidate = result;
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
                    GenericShareDetector.Result candidate = result;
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
        // Some RedNote posts finish loading after the first Share click. Retry only
        // while the exact scanned post and Share bounds are still present.
        if (pkg.equals(scanOpenedPostPackage) && scanShareRetries < 1 &&
            sameControlScreen(pkg, candidate) != null) {
            scanShareRetries++;
            if (beginScanShareAction(pkg, candidate, index)) return;
        }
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
            if (!clickControl(action)) {
                Log.d("MediaDownloader", "Control scan click rejected package=" + pkg);
                return false;
            }
            verify.run();
            return true;
        }
        if (!"com.reddit.frontpage".equals(pkg) ||
            !"footer_slot".equals(candidate.selectorKind)) return false;
        Rect slot = candidate.currentPostSlot(current, index);
        if (slot == null) return false;
        Path path = new Path();
        path.moveTo(slot.centerX(), slot.centerY());
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(
                    path, 0, 70)).build();
        return dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                verify.run();
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                verifyingControlPackage = "";
                finishControlScan(pkg, "discovered", candidate);
            }
        }, handler);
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
        scanShareRetries = 0;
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
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String topApp = root.getPackageName().toString();
            // Android can report the floating button as an application window.
            if (getPackageName().equals(topApp)) {
                if (isOverlayWindow(root)) continue;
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
                } else if (isRedNoteFullScreenPhoto(root)) {
                    showOverlay(REDNOTE, OverlayPlacement.REDNOTE_PHOTO);
                } else if (find(root, "Say something") == null || findRedNoteShare(root) == null) hideOverlay();
                else showOverlay(REDNOTE, find(root, "Picture, No.") == null ?
                    OverlayPlacement.REDNOTE_VIDEO : OverlayPlacement.REDNOTE_PHOTO);
            } else hideOverlay();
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
                button.animate().cancel();
                button.setScaleX(0.78f);
                button.setScaleY(0.78f);
                button.setAlpha(0.45f);
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                       event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                button.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300).start();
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
        placeOverlay(params);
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
        placeOverlay(overlayParams);
        windowManager.updateViewLayout(overlay, overlayParams);
    }

    private void placeOverlay(WindowManager.LayoutParams params) {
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
    }

    private void hideOverlay() {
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
        String id = root.getViewIdResourceName();
        if (id != null && id.endsWith(suffix)) return root;
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeById(root.getChild(i), suffix);
            if (found != null) return found;
        }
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
        if (collecting) return;
        tiktokFeedCaptureEpoch = -1;
        tiktokFeedPostKeyAtTap = "";
        instagramStoryFirstLink = null;
        instagramPostCaptureEpoch = -1;
        instagramPostKeyAtTap = "";
        instagramExpectedAlbumItems = 0;
        redNotePostCaptureEpoch = -1;
        redNotePostAtTap = null;
        redNoteShareDismissedAfterCopy = false;
        long feedEpochAtTap = tiktokFeedMotion.checkpoint();
        long reelEpochAtTap = instagramPostMotion.reelCheckpoint();
        long instagramHomeEpochAtTap = instagramPostMotion.homeCheckpoint();
        long redNoteEpochAtTap = redNotePostMotion.checkpoint();
        activeShareMatch = null;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !isSourcePackage(String.valueOf(root.getPackageName()))) {
            hideOverlay();
            return;
        }
        Log.d("MediaDownloader", "Overlay tapped; source=" + sourceApp +
            " active=" + (root == null ? "none" : root.getPackageName()));
        DiagnosticsStore.trace(this, "overlay.tap", "source=" +
            (root == null || root.getPackageName() == null ? "unavailable" : root.getPackageName()));
        String app = root == null || root.getPackageName() == null ? "" : root.getPackageName().toString();
        if (TIKTOK.equals(app) && isLandscape(root)) {
            if (findTikTokVideoBounds(root) == null) {
                Toast.makeText(this, "Open a video first", Toast.LENGTH_SHORT).show();
                return;
            }
            collecting = true;
            landscapeCapture = true;
            tiktokFeedCaptureEpoch = feedEpochAtTap;
            DiagnosticsStore.trace(this, "overlay.landscape", "Opening share in the full-screen player");
            tapTikTokLandscapeShare(0, System.currentTimeMillis() + 5000);
            return;
        }
        if (REDNOTE.equals(app) && isRedNoteLandscapePlayer(root)) {
            Rect video = findRedNoteLandscapeVideoBounds(root);
            if (video.isEmpty()) {
                Toast.makeText(this, "Open a video first", Toast.LENGTH_SHORT).show();
                return;
            }
            collecting = true;
            redNotePostCaptureEpoch = redNoteEpochAtTap;
            landscapeCapture = true;
            DiagnosticsStore.trace(this, "overlay.rednote_landscape", "Opening current full-screen share");
            tapRedNoteLandscapeShare(0, System.currentTimeMillis() + 4000);
            return;
        }
        if (REDNOTE.equals(app) && isRedNoteFullScreenPhoto(root)) {
            collecting = true;
            redNotePostCaptureEpoch = redNoteEpochAtTap;
            landscapeCapture = true;
            AccessibilityNodeInfo viewNote = findNodeById(root, ":id/tv_view_note");
            if (viewNote != null && viewNote.isVisibleToUser()) {
                redNoteSearchPhotoCapture = true;
                AccessibilityNodeInfo openPost = clickableAncestor(viewNote);
                if (openPost == null || !openPost.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    failCollecting(new Exception("Could not open the visible RedNote photo post"));
                    return;
                }
                DiagnosticsStore.trace(this, "overlay.rednote_search_photo",
                    "Opening the visible photo's post to capture its public link");
                handler.postDelayed(() -> shareRedNoteSearchPhotoPost(
                    System.currentTimeMillis() + 5000), 1000);
                return;
            }
            DiagnosticsStore.trace(this, "overlay.rednote_photo_fullscreen",
                "Opening current full-screen photo share");
            tapRedNoteFullScreenPhotoShare(0, System.currentTimeMillis() + 4000);
            return;
        }
        AccessibilityNodeInfo share = null;
        AccessibilityNodeInfo story = null;
        boolean tiktokStory = false;
        String tiktokStoryAccount = "";
        String tiktokFeedPostKey = "";
        boolean tiktokFeedPager = false;
        boolean instagramOpenedReel = false;
        String instagramReelPostKey = "";
        String instagramStoryAccount = null;
        String instagramFeedPostKey = "";
        String redNotePostKey = "";
        boolean redNoteDetail = false;
        boolean redNoteVideoFeed = false;
        if (TIKTOK.equals(app)) {
            story = findTikTokStoryViewer(root);
            tiktokStory = story != null;
            if (tiktokStory) {
                tiktokStoryAccount = tikTokStoryVisibleAccount(story);
                share = findSemanticShare(root, ShareControlPolicy.Screen.TIKTOK_STORY);
            }
            else {
                tiktokFeedPager = findNodeById(root, ":id/viewpager") != null;
                AccessibilityNodeInfo currentPost = findTikTokCurrentFeedItem(root);
                if (currentPost != null) {
                    tiktokFeedPostKey = TikTokFeedPostIdentity.visibleCreatorCaption(currentPost);
                    share = findSemanticShare(currentPost,
                        ShareControlPolicy.Screen.TIKTOK_POST);
                }
            }
        } else if (INSTAGRAM.equals(app)) {
            String visibleStoryAccount = instagramStoryAccount(findInstagramStoryHeader(root));
            AccessibilityNodeInfo storyShare = visibleStoryAccount == null ? null :
                findSemanticShare(root, ShareControlPolicy.Screen.INSTAGRAM_STORY);
            if (storyShare != null) {
                instagramStoryAccount = visibleStoryAccount;
                share = storyShare;
            } else {
                instagramOpenedReel = isInstagramReelViewer(root);
                if (instagramOpenedReel) {
                    instagramReelPostKey =
                        InstagramReelPostIdentity.visibleCreatorCaption(root);
                    share = findSemanticShare(root,
                        ShareControlPolicy.Screen.INSTAGRAM_REEL, true);
                }
                if (share == null) {
                    share = findShare(root, instagramOpenedReel);
                    if (share != null) {
                        activeShareMatch = new ShareControlDetector.Match(share,
                            share.getViewIdResourceName(), instagramOpenedReel ?
                                ShareControlPolicy.Screen.INSTAGRAM_REEL :
                                ShareControlPolicy.Screen.INSTAGRAM_FEED);
                    }
                }
                if (!instagramOpenedReel) {
                    instagramFeedPostKey = InstagramFeedPostIdentity.visiblePostKey(root, share);
                    Log.d("MediaDownloader", "Instagram Home clue before Share present=" +
                        !instagramFeedPostKey.isEmpty());
                }
            }
        } else if (REDNOTE.equals(app)) {
            redNoteDetail = findNodeById(root, ":id/noteDetailRoot") != null;
            redNoteVideoFeed = !redNoteDetail &&
                findNodeById(root, ":id/matrix_video_feed_note_detail_list") != null;
            redNotePostKey = redNoteDetail ?
                RedNotePostIdentity.visibleTitleAndAccount(root) :
                redNoteVideoFeed ? RedNotePostIdentity.visibleVideoCreatorCaption(root) : "";
            share = findSemanticShare(root, ShareControlPolicy.Screen.REDNOTE_POST);
        } else {
            // A new registered source gets semantic detection by default. Its media
            // resolver and link validation still belong to that source integration.
            ShareControlDetector.Match match = findSingleRegisteredShare(root, app);
            if (match != null) {
                share = match.node;
                activeShareMatch = match;
            }
        }
        // Only an initially missing Home Share row may start the reveal gesture.
        // A control rejected by the final live read must end this tap.
        boolean instagramRevealEligible = INSTAGRAM.equals(app) &&
            instagramStoryAccount == null && !instagramOpenedReel && share == null;
        if (TIKTOK.equals(app) && tiktokStory && share != null) {
            AccessibilityNodeInfo liveRoot = getRootInActiveWindow();
            AccessibilityNodeInfo liveStory = liveRoot == null ? null :
                findTikTokStoryViewer(liveRoot);
            boolean sameStoryView = liveRoot != null && liveRoot.getPackageName() != null &&
                TIKTOK.contentEquals(liveRoot.getPackageName()) &&
                liveStory != null && (tiktokStoryAccount.isEmpty() ||
                    tiktokStoryAccount.equals(tikTokStoryVisibleAccount(liveStory)));
            share = sameStoryView ? findSemanticShare(liveRoot,
                ShareControlPolicy.Screen.TIKTOK_STORY) : null;
            if (share == null) {
                Log.d("MediaDownloader", "TikTok Story view changed before Share");
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "TikTok Story view changed before Share action");
            }
        }
        if (TIKTOK.equals(app) && !tiktokStory && share != null) {
            // A feed can recycle the same Share node and bounds for the next post.
            // Select again from the live pager immediately before invoking it.
            AccessibilityNodeInfo liveRoot = getRootInActiveWindow();
            boolean sameView = liveRoot != null && liveRoot.getPackageName() != null &&
                TIKTOK.contentEquals(liveRoot.getPackageName()) &&
                findTikTokStoryViewer(liveRoot) == null &&
                tiktokFeedPager == (findNodeById(liveRoot, ":id/viewpager") != null);
            AccessibilityNodeInfo livePost = sameView ?
                findTikTokCurrentFeedItem(liveRoot) : null;
            String liveKey = TikTokFeedPostIdentity.visibleCreatorCaption(livePost);
            if (livePost == null || !tiktokFeedPostKey.isEmpty() &&
                !tiktokFeedPostKey.equals(liveKey)) {
                Log.d("MediaDownloader", "TikTok feed post changed before Share");
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "TikTok feed changed before Share action");
                share = null;
            } else {
                share = findSemanticShare(livePost, ShareControlPolicy.Screen.TIKTOK_POST);
                if (share != null) tiktokFeedPostKey = liveKey;
            }
        }
        if (REDNOTE.equals(app) && share != null) {
            AccessibilityNodeInfo liveRoot = getRootInActiveWindow();
            boolean sameView = liveRoot != null && liveRoot.getPackageName() != null &&
                REDNOTE.contentEquals(liveRoot.getPackageName()) &&
                redNoteDetail == (findNodeById(liveRoot, ":id/noteDetailRoot") != null) &&
                redNoteVideoFeed ==
                    (findNodeById(liveRoot, ":id/matrix_video_feed_note_detail_list") != null);
            String liveKey = sameView ?
                redNoteVideoFeed ? RedNotePostIdentity.visibleVideoCreatorCaption(liveRoot) :
                RedNotePostIdentity.visibleTitleAndAccount(liveRoot) : "";
            if (!sameView || !redNotePostKey.isEmpty() &&
                !redNotePostKey.equals(liveKey)) {
                Log.d("MediaDownloader", "RedNote post changed before Share");
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "RedNote post changed before Share action");
                share = null;
            } else {
                share = findSemanticShare(liveRoot, ShareControlPolicy.Screen.REDNOTE_POST);
                if (share != null) redNotePostKey = liveKey;
            }
        }
        if (INSTAGRAM.equals(app) && share != null) {
            AccessibilityNodeInfo liveRoot = getRootInActiveWindow();
            boolean sameApp = liveRoot != null && liveRoot.getPackageName() != null &&
                INSTAGRAM.contentEquals(liveRoot.getPackageName());
            if (!sameApp) {
                share = null;
            } else if (instagramStoryAccount != null) {
                String liveAccount = instagramStoryAccount(findInstagramStoryHeader(liveRoot));
                share = instagramStoryAccount.equals(liveAccount) ?
                    findSemanticShare(liveRoot, ShareControlPolicy.Screen.INSTAGRAM_STORY) : null;
            } else if (instagramOpenedReel != isInstagramReelViewer(liveRoot)) {
                share = null;
            } else if (instagramOpenedReel) {
                String liveKey = InstagramReelPostIdentity.visibleCreatorCaption(liveRoot);
                if (!instagramReelPostKey.isEmpty() &&
                    !instagramReelPostKey.equals(liveKey)) share = null;
                else {
                    share = findSemanticShare(liveRoot,
                        ShareControlPolicy.Screen.INSTAGRAM_REEL, true);
                    if (share == null) share = findShare(liveRoot, true);
                    if (share != null) instagramReelPostKey = liveKey;
                }
            } else {
                AccessibilityNodeInfo liveShare = findShare(liveRoot, false);
                String liveKey = InstagramFeedPostIdentity.visiblePostKey(liveRoot, liveShare);
                Log.d("MediaDownloader", "Instagram Home clue before click present=" +
                    !liveKey.isEmpty());
                share = !instagramFeedPostKey.isEmpty() &&
                    !instagramFeedPostKey.equals(liveKey) ? null : liveShare;
                if (share != null) {
                    instagramFeedPostKey = liveKey;
                    instagramExpectedAlbumItems = visibleInstagramAlbumItemsAtButton(liveRoot);
                }
            }
            if (share != null && instagramStoryAccount == null)
                activeShareMatch = new ShareControlDetector.Match(share,
                    share.getViewIdResourceName(), instagramOpenedReel ?
                        ShareControlPolicy.Screen.INSTAGRAM_REEL :
                        ShareControlPolicy.Screen.INSTAGRAM_FEED);
            if (share == null) {
                Log.d("MediaDownloader", "Instagram post changed before Share");
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "Instagram view or post changed before Share action");
            }
        }
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (action == null) {
            if (instagramRevealEligible &&
                !instagramPostMotion.homeMovedSince(instagramHomeEpochAtTap)) {
                AccessibilityNodeInfo revealRoot = getRootInActiveWindow();
                if (revealRoot != null && revealRoot.getPackageName() != null &&
                    INSTAGRAM.contentEquals(revealRoot.getPackageName()) &&
                    !isInstagramReelViewer(revealRoot) &&
                    scrollInstagramFeedForShare(revealRoot)) return;
            }
            Log.d("MediaDownloader", "No actionable share control in the active post; found=" + (share != null));
            DiagnosticsStore.record(this, "overlay.share", "Share action unavailable on current post");
            Toast.makeText(this, "Open a post first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Toast.makeText(this, "Open a post first", Toast.LENGTH_SHORT).show();
            return;
        }
        collecting = true;
        instagramStoryAccountAtTap = instagramStoryAccount;
        tiktokStoryCapture = tiktokStory;
        if (TIKTOK.equals(app) && tiktokFeedPager) {
            tiktokFeedCaptureEpoch = feedEpochAtTap;
            tiktokFeedPostKeyAtTap = tiktokFeedPostKey;
            Log.d("MediaDownloader", "TikTok post clue captured present=" +
                !tiktokFeedPostKeyAtTap.isEmpty());
        }
        if (INSTAGRAM.equals(app) && instagramStoryAccount == null) {
            instagramReelCapture = instagramOpenedReel;
            instagramPostCaptureEpoch = instagramOpenedReel ? reelEpochAtTap :
                instagramPostMotion.homeCheckpoint();
            instagramPostKeyAtTap = instagramOpenedReel ?
                instagramReelPostKey : instagramFeedPostKey;
            Log.d("MediaDownloader", "Instagram post clue captured present=" +
                !instagramPostKeyAtTap.isEmpty());
        }
        if (REDNOTE.equals(app)) {
            redNotePostCaptureEpoch = redNoteEpochAtTap;
            if (redNoteDetail || redNoteVideoFeed)
                redNotePostAtTap = new RedNotePostReturn.Target(redNoteVideoFeed, redNotePostKey);
        }
        DiagnosticsStore.trace(this, tiktokStory || instagramStoryAccount != null ?
            "overlay.story_current" : "overlay.share",
            "Share control activated");
        handler.postDelayed(() -> clickCopyWhenReady(app, System.currentTimeMillis() + 4000),
            INSTAGRAM.equals(app) ? 1000 : 600);
    }

    private AccessibilityNodeInfo findSemanticShare(AccessibilityNodeInfo root,
            ShareControlPolicy.Screen screen) {
        return findSemanticShare(root, screen, ShareControlPolicy.hasFixedSharePosition(screen));
    }

    private AccessibilityNodeInfo findSemanticShare(AccessibilityNodeInfo root,
            ShareControlPolicy.Screen screen, boolean fixedPosition) {
        String app = root == null || root.getPackageName() == null ? "" :
            root.getPackageName().toString();
        if (!SourceControlCatalog.supports(app, screen)) return null;
        ShareControlDetector.Match match = fixedPosition ?
            controlDetector.findFixed(root, app, screen) : controlDetector.find(root, app, screen);
        if (match == null) {
            DiagnosticsStore.trace(this, "overlay.share_lookup",
                "screen=" + screen + " " + controlDetector.lastDecision());
            Log.d("MediaDownloader", "Share lookup screen=" + screen + " " +
                controlDetector.lastDecision());
        }
        else Log.d("MediaDownloader", "Share lookup screen=" + screen + " " +
            controlDetector.lastDecision());
        if (match != null) activeShareMatch = match;
        return match == null ? null : match.node;
    }

    private ShareControlDetector.Match findSingleRegisteredShare(
            AccessibilityNodeInfo root, String app) {
        ShareControlDetector.Match selected = null;
        for (ShareControlPolicy.Screen screen : SourceControlCatalog.screens(app)) {
            ShareControlDetector.Match candidate = ShareControlPolicy.hasFixedSharePosition(screen) ?
                controlDetector.findFixed(root, app, screen) :
                controlDetector.find(root, app, screen);
            if (candidate == null) continue;
            if (selected != null && !selected.node.equals(candidate.node)) return null;
            if (selected == null) selected = candidate;
        }
        return selected;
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

    private void tapTikTokLandscapeShare(int taps, long deadline) {
        if (!collecting || !landscapeCapture) return;
        if (tiktokFeedMotion.movedSince(tiktokFeedCaptureEpoch)) {
            failCollecting(new Exception("TikTok full-screen post changed while sharing"));
            return;
        }
        if (findActionInWindows("Copy link") != null) {
            DiagnosticsStore.trace(this, "overlay.landscape", "Share sheet opened without leaving full screen");
            handler.postDelayed(() -> clickCopyWhenReady(TIKTOK, System.currentTimeMillis() + 4000), 150);
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !TIKTOK.equals(String.valueOf(root.getPackageName())) || !isLandscape(root)) {
            failCollecting(new Exception("TikTok full-screen video changed before sharing"));
            return;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        Rect video = findTikTokVideoBounds(root);
        int[] target = video == null ? null : LandscapeShareTarget.tiktok(
            screen.left, screen.top, screen.right, screen.bottom,
            video.left, video.top, video.right, video.bottom);
        if (target == null) {
            // TikTok can rebuild the player immediately after an overlay tap.
            // Never use old bounds; wait for a live player in the same post.
            if (System.currentTimeMillis() < deadline) {
                handler.postDelayed(() -> tapTikTokLandscapeShare(taps, deadline), 150);
                return;
            }
            failCollecting(new Exception("TikTok full-screen video bounds are unavailable"));
            return;
        }
        if (taps == 2) {
            if (System.currentTimeMillis() < deadline) {
                handler.postDelayed(() -> tapTikTokLandscapeShare(taps, deadline), 200);
                return;
            }
            failCollecting(new Exception("Could not open TikTok's full-screen share menu"));
            return;
        }
        Path path = new Path();
        path.moveTo(target[0], target[1]);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 70))
                .build();
        if (!dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                handler.postDelayed(() -> tapTikTokLandscapeShare(taps + 1, deadline), 400);
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                failCollecting(new Exception("Could not tap TikTok's full-screen share control"));
            }
        }, handler)) failCollecting(new Exception("Could not send the share tap"));
    }

    private void tapRedNoteLandscapeShare(int taps, long deadline) {
        if (!collecting || !landscapeCapture) return;
        boolean copyVisible = findActionInWindows("Copy link") != null ||
            find(getRootInActiveWindow(), "Copy link") != null;
        Log.d("MediaDownloader", "RedNote landscape share step=" + taps +
            " copyVisible=" + copyVisible);
        if (copyVisible) {
            handler.postDelayed(() -> clickCopyWhenReady(REDNOTE, System.currentTimeMillis() + 4000), 120);
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !REDNOTE.equals(String.valueOf(root.getPackageName())) ||
            !isRedNoteLandscapePlayer(root)) {
            failCollecting(new Exception("RedNote full-screen video changed before sharing"));
            return;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        Rect video = findRedNoteLandscapeVideoBounds(root);
        int[] target = LandscapeShareTarget.redNote(
            screen.left, screen.top, screen.right, screen.bottom,
            video.left, video.top, video.right, video.bottom);
        if (target == null) {
            failCollecting(new Exception("RedNote full-screen video bounds are unavailable"));
            return;
        }
        if (taps >= 2 || System.currentTimeMillis() > deadline) {
            failCollecting(new Exception("Could not open RedNote's full-screen share menu"));
            return;
        }
        Log.d("MediaDownloader", "RedNote landscape share tap x=" + target[0] +
            " y=" + target[1]);
        tapRedNoteLandscapePoint(target[0], target[1], () ->
            handler.postDelayed(() -> tapRedNoteLandscapeShare(taps + 1, deadline), 900));
    }

    private void tapRedNoteLandscapePoint(int x, int y, Runnable afterTap) {
        Path path = new Path();
        path.moveTo(x, y);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 70))
                .build();
        if (!dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                if (collecting) afterTap.run();
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                failCollecting(new Exception("Could not tap RedNote's full-screen share control"));
            }
        }, handler)) failCollecting(new Exception("Could not send the RedNote share tap"));
    }

    private void tapRedNoteFullScreenPhotoShare(int taps, long deadline) {
        if (!collecting) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !REDNOTE.equals(String.valueOf(root.getPackageName())) ||
            !isRedNoteFullScreenPhoto(root)) {
            failCollecting(new Exception("RedNote full-screen photo changed before sharing"));
            return;
        }
        AccessibilityNodeInfo share = findNodeById(root, ":id/section_share");
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (share != null && share.isVisibleToUser() && action != null &&
            action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            handler.postDelayed(() -> clickCopyWhenReady(REDNOTE,
                System.currentTimeMillis() + 4000), 350);
            return;
        }
        if (taps >= 2 || System.currentTimeMillis() > deadline) {
            failCollecting(new Exception("Could not open RedNote's full-screen photo share menu"));
            return;
        }
        AccessibilityNodeInfo image = findNodeById(root, ":id/iv_large_image");
        Rect bounds = new Rect();
        if (image != null) image.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) {
            failCollecting(new Exception("Full-screen photo is not visible"));
            return;
        }
        tapRedNoteLandscapePoint(bounds.centerX(), bounds.centerY(), () ->
            handler.postDelayed(() -> tapRedNoteFullScreenPhotoShare(taps + 1, deadline), 300));
    }

    private void shareRedNoteSearchPhotoPost(long deadline) {
        if (!collecting || !redNoteSearchPhotoCapture) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && REDNOTE.equals(String.valueOf(root.getPackageName())) &&
            find(root, "Say something") != null &&
            findNodeById(root, ":id/tv_view_note") == null) {
            AccessibilityNodeInfo share = clickableAncestor(
                findNodeById(root, ":id/moreOperateIV"));
            if (share != null && share.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                handler.postDelayed(() -> clickCopyWhenReady(REDNOTE,
                    System.currentTimeMillis() + 4000), 350);
                return;
            }
        }
        if (System.currentTimeMillis() < deadline) {
            handler.postDelayed(() -> shareRedNoteSearchPhotoPost(deadline), 200);
        } else failCollecting(new Exception("Could not share the visible RedNote photo post"));
    }

    private void returnToRedNoteSearchPhoto() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && REDNOTE.equals(String.valueOf(root.getPackageName())) &&
            find(root, "Say something") != null &&
            findNodeById(root, ":id/tv_view_note") == null)
            performGlobalAction(GLOBAL_ACTION_BACK);
    }

    private void clickCopyWhenReady(String app, long deadline) {
        if (!collecting) return;
        String movedSource = null;
        if (TIKTOK.equals(app) && tiktokFeedCaptureEpoch >= 0 &&
            tiktokFeedMotion.movedSince(tiktokFeedCaptureEpoch))
            movedSource = "TikTok post";
        else if (INSTAGRAM.equals(app) && instagramPostCaptureEpoch >= 0 &&
            (instagramReelCapture ?
                instagramPostMotion.reelMovedSince(instagramPostCaptureEpoch) :
                instagramPostMotion.homeMovedSince(instagramPostCaptureEpoch)))
            movedSource = "Instagram post";
        else if (REDNOTE.equals(app) && redNotePostCaptureEpoch >= 0 &&
            redNotePostMotion.movedSince(redNotePostCaptureEpoch))
            movedSource = "RedNote video";
        if (movedSource != null) {
            DiagnosticsStore.trace(this, "overlay.post_changed",
                movedSource + " moved while waiting for Copy link");
            failCollecting(new Exception(movedSource + " changed before Copy link"));
            return;
        }
        AccessibilityNodeInfo copy = findActionInWindows("Copy link");
        if (copy == null && REDNOTE.equals(app)) copy = find(getRootInActiveWindow(), "Copy link");
        long copyStartedAt = System.currentTimeMillis();
        if (copy != null && copy.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            startClipboardRead(app, copyStartedAt);
            return;
        }
        if (copy != null && tapCopyControl(copy, app, copyStartedAt)) return;
        if (System.currentTimeMillis() < deadline) {
            handler.postDelayed(() -> clickCopyWhenReady(app, deadline), 200);
            return;
        }
        DiagnosticsStore.record(this, "overlay.copy_link", "Copy link action unavailable");
        failCollecting(new Exception("Could not find Copy link"));
    }

    private void confirmInstagramStoryLink(int attempts) {
        if (!collecting || instagramStoryAccountAtTap == null ||
            instagramStoryFirstLink == null) return;
        if (isInstagramShareSheetOpen()) {
            if (attempts >= 3) {
                failCollecting(new Exception("Could not close Instagram Story Share before confirmation"));
                return;
            }
            dismissInstagramShareSheet();
            handler.postDelayed(() -> confirmInstagramStoryLink(attempts + 1), 300);
            return;
        }
        if (dismissClipboardPreview()) {
            if (attempts >= 15) {
                failCollecting(new Exception("Android clipboard preview would not close"));
            } else {
                handler.postDelayed(() -> confirmInstagramStoryLink(attempts + 1), 200);
            }
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        boolean sameStoryView = root != null && root.getPackageName() != null &&
            INSTAGRAM.contentEquals(root.getPackageName()) &&
            instagramStoryAccountAtTap.equals(
                instagramStoryAccount(findInstagramStoryHeader(root)));
        if (!sameStoryView) {
            if (attempts >= 3) failCollecting(new Exception("Instagram Story viewer unavailable for link confirmation"));
            else handler.postDelayed(() -> confirmInstagramStoryLink(attempts + 1), 300);
            return;
        }
        AccessibilityNodeInfo share = findSemanticShare(root,
            ShareControlPolicy.Screen.INSTAGRAM_STORY);
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (action == null || !action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            failCollecting(new Exception("Could not confirm the visible Instagram Story link"));
            return;
        }
        DiagnosticsStore.trace(this, "overlay.instagram_story",
            "Confirming current Story Share link");
        handler.postDelayed(() -> clickCopyWhenReady(INSTAGRAM,
            System.currentTimeMillis() + 4000), 1000);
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

    private boolean tapCopyControl(AccessibilityNodeInfo copy, String app, long startedAt) {
        Rect bounds = new Rect();
        copy.getBoundsInScreen(bounds);
        if (bounds.isEmpty() || bounds.width() > 400 || bounds.height() > 400) return false;
        Path path = new Path();
        path.moveTo(bounds.centerX(), bounds.centerY());
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 70))
                .build();
        return dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                Log.d("MediaDownloader", "Copy gesture completed");
                startClipboardRead(app, startedAt);
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                Log.d("MediaDownloader", "Copy gesture cancelled");
                failCollecting(new Exception("Could not tap Copy link"));
            }
        }, handler);
    }

    private void startClipboardRead(String app, long copyStartedAt) {
        if (!collecting) return;
        Log.d("MediaDownloader", "Awaiting fresh clipboard link");
        DiagnosticsStore.trace(this, "overlay.copy_link", "Copy link control activated");
        handler.postDelayed(() -> {
                try {
                    if (!collecting) return;
                    if (overlay == null || overlayParams == null) throw new Exception("Download button disappeared");
                    overlayParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                    windowManager.updateViewLayout(overlay, overlayParams);
                    overlay.setFocusableInTouchMode(true);
                    overlay.requestFocus();
                    handler.postDelayed(() -> readFreshLink(app, copyStartedAt, System.currentTimeMillis() + 5000), 150);
                } catch (Exception error) { failCollecting(error); }
        }, 200);
    }

    private void readFreshLink(String app, long copyStartedAt, long deadline) {
        if (!collecting) return;
        try {
            if (overlay == null || overlayParams == null) throw new Exception("Download button disappeared");
            if (!overlay.hasWindowFocus()) overlay.requestFocus();
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipDescription description = clipboard.getPrimaryClipDescription();
            long copiedAt = description == null ? 0 : description.getTimestamp();
            if (!overlay.hasWindowFocus() || copiedAt < copyStartedAt) {
                if (System.currentTimeMillis() < deadline) {
                    handler.postDelayed(() -> readFreshLink(app, copyStartedAt, deadline), 200);
                    return;
                }
                String waitDetail = "focus=" + overlay.hasWindowFocus() +
                    " description=" + (description != null) +
                    " copiedAt=" + copiedAt + " startedAt=" + copyStartedAt;
                Log.w("MediaDownloader", "Fresh clipboard wait expired " + waitDetail);
                DiagnosticsStore.trace(this, "overlay.clipboard_wait", waitDetail);
                throw new Exception("The source app did not copy a fresh link");
            }
            ClipData clip = clipboard.getPrimaryClip();
            CharSequence copied = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
            Matcher match = Pattern.compile("https?://[^\\s]+", Pattern.CASE_INSENSITIVE).matcher(copied == null ? "" : copied);
            if (!match.find()) throw new Exception("The source app did not copy a link");
            String shareUrl = match.group().replaceAll("[),.;]+$", "");
            String host = Uri.parse(shareUrl).getHost();
            boolean valid = INSTAGRAM.equals(app) ? InstagramResolver.accepts(shareUrl) :
                REDNOTE.equals(app) ? RedNoteResolver.accepts(shareUrl) :
                host != null && (host.equals("tiktok.com") || host.endsWith(".tiktok.com"));
            if (!valid) {
                String path = Uri.parse(shareUrl).getPath();
                DiagnosticsStore.trace(this, "overlay.rejected_link", "source=" + app +
                    " host=" + host + " path=" + path);
                Log.w("MediaDownloader", "Rejected copied link source=" + app +
                    " host=" + host + " path=" + path);
                throw new Exception("Copied link is not a post from the current app");
            }
            if (instagramStoryAccountAtTap != null)
                shareUrl = InstagramStoryCurrent.canonical(instagramStoryAccountAtTap, shareUrl);
            if (INSTAGRAM.equals(app) && instagramStoryAccountAtTap != null) {
                if (instagramStoryFirstLink == null) {
                    instagramStoryFirstLink = shareUrl;
                    releaseOverlayFocus();
                    handler.postDelayed(() -> confirmInstagramStoryLink(0), 250);
                    return;
                }
                if (!InstagramStoryCurrent.sameStory(instagramStoryFirstLink, shareUrl)) {
                    DiagnosticsStore.trace(this, "overlay.post_changed",
                        "Two fresh Instagram Story Share links identified different tabs");
                    throw new Exception("Instagram Story tab changed while copying link");
                }
                DiagnosticsStore.trace(this, "overlay.instagram_story",
                    "Two fresh Story Share links matched the current tab");
            }
            if (TIKTOK.equals(app) && tiktokFeedCaptureEpoch >= 0 &&
                tiktokFeedMotion.movedSince(tiktokFeedCaptureEpoch)) {
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "TikTok feed moved during Share and Copy link capture");
                throw new Exception("TikTok post changed while copying link");
            }
            if (TIKTOK.equals(app) && !tiktokFeedPostKeyAtTap.isEmpty()) {
                String currentKey = visibleTikTokFeedPostKeyInWindows();
                Log.d("MediaDownloader", "TikTok post after Copy cluePresent=" +
                    !currentKey.isEmpty());
                if (TikTokFeedMotionGuard.changedVisiblePost(
                        tiktokFeedPostKeyAtTap, currentKey)) {
                    DiagnosticsStore.trace(this, "overlay.post_changed",
                        "TikTok visible post changed before the copied link was queued");
                    throw new Exception("TikTok post changed while copying link");
                }
            }
            if (INSTAGRAM.equals(app) && instagramPostCaptureEpoch >= 0 &&
                (instagramReelCapture ?
                    instagramPostMotion.reelMovedSince(instagramPostCaptureEpoch) :
                    instagramPostMotion.homeMovedSince(instagramPostCaptureEpoch))) {
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "Instagram post moved during Share and Copy link capture");
                throw new Exception("Instagram post changed while copying link");
            }
            if (INSTAGRAM.equals(app) && !instagramPostKeyAtTap.isEmpty()) {
                String currentKey = visibleInstagramPostKeyInWindows();
                Log.d("MediaDownloader", "Instagram post after Copy cluePresent=" +
                    !currentKey.isEmpty());
                if (InstagramPostMotionGuard.changedVisiblePost(
                        instagramPostKeyAtTap, currentKey)) {
                    DiagnosticsStore.trace(this, "overlay.post_changed",
                        "Instagram visible post changed before the copied link was queued");
                    throw new Exception("Instagram post changed while copying link");
                }
            }
            if (REDNOTE.equals(app) && redNotePostCaptureEpoch >= 0 &&
                redNotePostMotion.movedSince(redNotePostCaptureEpoch)) {
                DiagnosticsStore.trace(this, "overlay.post_changed",
                    "RedNote video feed moved during Share and Copy link capture");
                throw new Exception("RedNote post changed while copying link");
            }
            if (REDNOTE.equals(app) && redNotePostAtTap != null) {
                RedNotePostReturn result = RedNotePostReturn.check(getWindows(),
                    redNotePostAtTap, redNoteShareDismissedAfterCopy);
                if (result == RedNotePostReturn.WAIT || result == RedNotePostReturn.CLOSED) {
                    if (result == RedNotePostReturn.CLOSED) {
                        redNoteShareDismissedAfterCopy = true;
                        Log.d("MediaDownloader", "Closed top RedNote Share sheet after Copy");
                        DiagnosticsStore.trace(this, "overlay.rednote_post",
                            "Closed Share sheet to verify current post after Copy");
                    }
                    if (System.currentTimeMillis() < deadline) {
                        handler.postDelayed(() -> readFreshLink(app, copyStartedAt, deadline), 200);
                        return;
                    }
                    throw new Exception("RedNote post is not visible after Copy link");
                }
                Log.d("MediaDownloader", "RedNote post after Copy result=" + result);
                if (result == RedNotePostReturn.CHANGED) {
                    DiagnosticsStore.trace(this, "overlay.post_changed",
                        "RedNote visible detail changed before the copied link was queued");
                    throw new Exception("RedNote post changed while copying link");
                }
            }
            Log.i("MediaDownloader", "Fresh post link copied at " + copiedAt);
            DiagnosticsStore.trace(this, "overlay.fresh_link", "host=" + host +
                " clipboardAgeMs=" + Math.max(0, System.currentTimeMillis() - copiedAt));
            Intent intent = new Intent(this, DownloadService.class);
            intent.putExtra("shareUrl", shareUrl);
            if (tiktokStoryCapture) intent.putExtra("story", true);
            if (INSTAGRAM.equals(app) && instagramExpectedAlbumItems > 1)
                intent.putExtra("expectedMediaCount", instagramExpectedAlbumItems);
            if (instagramStoryAccountAtTap != null)
                DiagnosticsStore.trace(this, "overlay.instagram_story", "queued_current_tab=true");
            startForegroundService(intent);
            if (activeShareMatch != null && controlProfiles != null)
                controlProfiles.remember(app, activeShareMatch.screen, activeShareMatch.viewId);
            boolean shareSheetOpen = !INSTAGRAM.equals(app) && redNotePostAtTap == null &&
                (findActionInWindows("Copy link") != null ||
                (tiktokStoryCapture && findActionInWindows("Send to") != null));
            boolean returnToSearchPhoto = redNoteSearchPhotoCapture;
            finishCollecting();
            if (INSTAGRAM.equals(app))
                handler.postDelayed(this::dismissInstagramShareSheet, 250);
            else if (shareSheetOpen) performGlobalAction(GLOBAL_ACTION_BACK);
            if (returnToSearchPhoto) handler.postDelayed(this::returnToRedNoteSearchPhoto, 650);
        } catch (Exception error) { failCollecting(error); }
    }

    private void failCollecting(Exception error) {
        if (!collecting) return;
        DiagnosticsStore.record(this, "overlay.start_download", error);
        Log.e("MediaDownloader", "Could not start download", error);
        Toast.makeText(this, "Could not start download: " + error.getMessage(), Toast.LENGTH_LONG).show();
        boolean closeShareSheet = ((TIKTOK.equals(sourceApp) ||
            landscapeCapture || tiktokStoryCapture) &&
            (findActionInWindows("Copy link") != null ||
             findActionInWindows("Send to") != null));
        boolean instagramCapture = INSTAGRAM.equals(sourceApp) &&
            activeShareMatch != null;
        boolean returnToSearchPhoto = redNoteSearchPhotoCapture;
        finishCollecting();
        if (instagramCapture) handler.postDelayed(this::dismissInstagramShareSheet, 250);
        else if (closeShareSheet) performGlobalAction(GLOBAL_ACTION_BACK);
        if (returnToSearchPhoto) handler.postDelayed(this::returnToRedNoteSearchPhoto, 650);
    }

    private void finishCollecting() {
        releaseOverlayFocus();
        collecting = false;
        landscapeCapture = false;
        redNoteSearchPhotoCapture = false;
        tiktokStoryCapture = false;
        tiktokFeedCaptureEpoch = -1;
        tiktokFeedPostKeyAtTap = "";
        instagramPostCaptureEpoch = -1;
        instagramPostKeyAtTap = "";
        instagramExpectedAlbumItems = 0;
        redNotePostCaptureEpoch = -1;
        redNotePostAtTap = null;
        redNoteShareDismissedAfterCopy = false;
        instagramStoryAccountAtTap = null;
        instagramStoryFirstLink = null;
        activeShareMatch = null;
        scheduleVisibilityCheck();
    }

    private void releaseOverlayFocus() {
        if (overlay != null && overlayParams != null) {
            overlayParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            windowManager.updateViewLayout(overlay, overlayParams);
            overlay.setFocusableInTouchMode(false);
        }
    }

    private String instagramStoryAccount(AccessibilityNodeInfo header) {
        if (header == null || header.getContentDescription() == null) return null;
        Matcher match = INSTAGRAM_STORY_HEADER.matcher(header.getContentDescription());
        return match.find() ? match.group(1) : null;
    }

    private AccessibilityNodeInfo findInstagramStoryHeader(AccessibilityNodeInfo node) {
        if (node == null || !node.isVisibleToUser()) return null;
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
        instagramExpectedAlbumItems = visibleInstagramAlbumItemsInGroup(selected);
        int x = InstagramFeedSharePolicy.revealGestureX(screen.left, screen.right,
            media.left, media.right);
        if (x < screen.left || x >= screen.right) return false;
        AccessibilityNodeInfo original = AccessibilityNodeInfo.obtain(selected);
        String originalMediaKey = InstagramFeedPostIdentity.visibleMediaKey(selected);
        Log.d("MediaDownloader", "Instagram reveal media cluePresent=" +
            !originalMediaKey.isEmpty());
        return dispatchInstagramFeedReveal(original, originalMediaKey, 0, x, screen);
    }

    private boolean dispatchInstagramFeedReveal(AccessibilityNodeInfo original,
            String originalMediaKey, int attempt, int x, Rect screen) {
        int startY = screen.top + screen.height() * 4 / 5;
        int endY = startY - screen.height() / 5;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 450))
                .build();
        collecting = true;
        if (!dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                handler.postDelayed(() -> openScrolledInstagramShare(original,
                    originalMediaKey, attempt + 1), 600);
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                failCollecting(new Exception("Could not reveal this post's Share control"));
            }
        }, handler)) {
            failCollecting(new Exception("Could not scroll to this post's Share control"));
        }
        return true;
    }

    private void openScrolledInstagramShare(AccessibilityNodeInfo original,
                                           String originalMediaKey, int revealCount) {
        if (!collecting) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !INSTAGRAM.contentEquals(root.getPackageName())) {
            failCollecting(new Exception("Instagram changed before sharing"));
            return;
        }
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        if (!collectInstagramMediaGroups(root, groups)) {
            failCollecting(new Exception("Instagram feed media could not be inspected completely"));
            return;
        }
        AccessibilityNodeInfo sameMedia = null;
        for (AccessibilityNodeInfo group : groups) {
            if (original.equals(group)) {
                sameMedia = group;
                break;
            }
        }
        String currentMediaKey = InstagramFeedPostIdentity.visibleMediaKey(sameMedia);
        if (!InstagramFeedSharePolicy.sameMediaAfterReveal(
                sameMedia != null, originalMediaKey, currentMediaKey)) {
            Log.d("MediaDownloader", "Instagram reveal media changed; cluePresent=" +
                !originalMediaKey.isEmpty());
            failCollecting(new Exception("The feed post changed while revealing Share"));
            return;
        }
        int currentCount = visibleInstagramAlbumItemsInGroup(sameMedia);
        if (instagramExpectedAlbumItems > 1 && currentCount > 1 &&
            currentCount != instagramExpectedAlbumItems) {
            failCollecting(new Exception("Instagram carousel changed before sharing"));
            return;
        }
        AccessibilityNodeInfo share = findRevealedInstagramShare(root, sameMedia);
        if (share == null) {
            Rect media = new Rect();
            Rect screen = new Rect();
            sameMedia.getBoundsInScreen(media);
            root.getBoundsInScreen(screen);
            if (revealCount < 3 && media.bottom >= screen.bottom - screen.height() / 5) {
                int x = InstagramFeedSharePolicy.revealGestureX(screen.left, screen.right,
                    media.left, media.right);
                if (x >= screen.left && x < screen.right &&
                    dispatchInstagramFeedReveal(original, originalMediaKey,
                        revealCount, x, screen)) return;
            }
            failCollecting(new Exception("The original post's Share control is unavailable"));
            return;
        }
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (action == null || !action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            failCollecting(new Exception("Could not share the original feed post"));
            return;
        }
        activeShareMatch = new ShareControlDetector.Match(share,
            share.getViewIdResourceName(), ShareControlPolicy.Screen.INSTAGRAM_FEED);
        instagramReelCapture = false;
        instagramPostCaptureEpoch = instagramPostMotion.homeCheckpoint();
        instagramPostKeyAtTap = InstagramFeedPostIdentity.visiblePostKey(root, share);
        DiagnosticsStore.trace(this, "overlay.share", "Original feed post Share revealed and activated");
        handler.postDelayed(() -> clickCopyWhenReady(INSTAGRAM, System.currentTimeMillis() + 4000),
            1000);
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
            String key = TikTokFeedPostIdentity.visibleCreatorCaption(
                findTikTokCurrentFeedItem(root));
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
                instagramReelCapture != isInstagramReelViewer(root)) continue;
            String key = instagramReelCapture ?
                InstagramReelPostIdentity.visibleCreatorCaption(root) :
                InstagramFeedPostIdentity.visiblePostKey(root, findShare(root, false));
            if (!key.isEmpty()) return key;
        }
        return "";
    }

    private AccessibilityNodeInfo findActionInWindows(String label) {
        if ("Copy link".equals(label) && controlDetector != null) {
            AccessibilityNodeInfo copy = findCopyInWindow(getRootInActiveWindow());
            if (copy != null) return copy;
            for (AccessibilityWindowInfo window : getWindows()) {
                copy = findCopyInWindow(window.getRoot());
                if (copy != null) return copy;
            }
            return null;
        }
        AccessibilityNodeInfo action = findAction(getRootInActiveWindow(), label);
        if (action != null) return action;
        for (AccessibilityWindowInfo window : getWindows()) {
            action = findAction(window.getRoot(), label);
            if (action != null) return action;
        }
        return null;
    }

    private AccessibilityNodeInfo findCopyInWindow(AccessibilityNodeInfo root) {
        if (root == null || root.getPackageName() == null) return null;
        ShareControlDetector.Match match = controlDetector.find(root,
            root.getPackageName().toString(), ShareControlPolicy.Screen.COPY_LINK);
        return match == null ? null : clickableAncestor(match.node);
    }

    private boolean isInstagramShareSheetOpen() {
        for (AccessibilityWindowInfo window : getWindows()) {
            // A closing share window may remain in getWindows() briefly after
            // Instagram has already returned to the post. Back at that point
            // would leave the post, so only inspect the active source window.
            if (!window.isActive()) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !INSTAGRAM.equals(String.valueOf(root.getPackageName()))) continue;
            if (findCopyInWindow(root) != null) return true;
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            if (hasLowerSearchField(root, screen.top + screen.height() / 3)) return true;
        }
        return false;
    }

    private void dismissInstagramShareSheet() {
        if (!isInstagramShareSheetOpen()) {
            Log.d("MediaDownloader", "Instagram share sheet already closed; keeping current post");
            return;
        }
        boolean sent = performGlobalAction(GLOBAL_ACTION_BACK);
        Log.d("MediaDownloader", "Closing Instagram share sheet actionSent=" + sent);
    }

    private boolean hasLowerSearchField(AccessibilityNodeInfo node, int minimumY) {
        if (node == null || !node.isVisibleToUser()) return false;
        CharSequence text = node.getText();
        CharSequence description = node.getContentDescription();
        if ((text != null && text.toString().startsWith("Search")) ||
            (description != null && description.toString().startsWith("Search"))) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.top >= minimumY) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++)
            if (hasLowerSearchField(node.getChild(i), minimumY)) return true;
        return false;
    }

    private AccessibilityNodeInfo findAction(AccessibilityNodeInfo root, String needle) {
        if (root == null) return null;
        CharSequence description = root.getContentDescription();
        CharSequence label = root.getText();
        if ((description != null && description.toString().startsWith(needle)) ||
            (label != null && label.toString().startsWith(needle))) {
            AccessibilityNodeInfo action = clickableAncestor(root);
            if (action != null) return action;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo action = findAction(root.getChild(i), needle);
            if (action != null) return action;
        }
        return null;
    }

}
