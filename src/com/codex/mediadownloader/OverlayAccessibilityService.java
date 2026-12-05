package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.ClipDescription;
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
    private static final String TIKTOK = "com.zhiliaoapp.musically";
    private static final String INSTAGRAM = "com.instagram.android";
    private static final String REDNOTE = "com.xingin.xhs";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Pattern INSTAGRAM_STORY_HEADER = Pattern.compile(
        "^([A-Za-z0-9._]{1,40})'s story(?:,|$)", Pattern.CASE_INSENSITIVE);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private WindowManager.LayoutParams overlayParams;
    private ImageView overlay;
    private OverlayPreferences settings;
    private CustomIconStore customIcons;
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
    private final Runnable visibilityCheck = () -> {
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
        syncVisibility();
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        settings = new SharedPreferencesOverlayPreferences(this);
        customIcons = new CustomIconStore(this);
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
                    tiktokStoryCapture = false;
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
        return TIKTOK.equals(name) || INSTAGRAM.equals(name) || REDNOTE.equals(name);
    }

    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        instagramStoryAccountAtTap = null;
        handler.removeCallbacks(visibilityCheck);
        visibilityCheckQueued = false;
        visibilityCheckImmediate = false;
        if (settings != null) settings.stopObserving();
        hideOverlay();
        super.onDestroy();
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
                OverlayPlacement instagramPlacement = find(root, "Reels") != null && find(root, "Home") == null ?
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
        AccessibilityNodeInfo player = findNodeById(root, ":id/player_view");
        if (player == null) return null;
        Rect screenBounds = new Rect();
        root.getBoundsInScreen(screenBounds);
        Rect playerBounds = new Rect();
        player.getBoundsInScreen(playerBounds);
        if (playerBounds.isEmpty() || !screenBounds.contains(playerBounds)) return null;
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


    @Override public void onClick(View view) {
        if (collecting) return;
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
            if (findNodeById(root, ":id/player_view") == null) {
                Toast.makeText(this, "Open a video first", Toast.LENGTH_SHORT).show();
                return;
            }
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            collecting = true;
            landscapeCapture = true;
            DiagnosticsStore.trace(this, "overlay.landscape", "Opening share in the full-screen player");
            tapTikTokLandscapeShare(screen.right - OverlaySettings.dp(this, 68),
                screen.top + OverlaySettings.dp(this, 36), 0, System.currentTimeMillis() + 5000);
            return;
        }
        if (REDNOTE.equals(app) && isRedNoteLandscapePlayer(root)) {
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            Rect video = findRedNoteLandscapeVideoBounds(root);
            if (video.isEmpty()) {
                Toast.makeText(this, "Open a video first", Toast.LENGTH_SHORT).show();
                return;
            }
            collecting = true;
            landscapeCapture = true;
            DiagnosticsStore.trace(this, "overlay.rednote_landscape", "Opening current full-screen share");
            tapRedNoteLandscapeShare(video, screen, 0, System.currentTimeMillis() + 4000);
            return;
        }
        if (REDNOTE.equals(app) && isRedNoteFullScreenPhoto(root)) {
            collecting = true;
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
        String instagramStoryAccount = null;
        if (TIKTOK.equals(app)) {
            story = findTikTokStoryViewer(root);
            tiktokStory = story != null;
            if (tiktokStory) {
                Rect screen = new Rect();
                root.getBoundsInScreen(screen);
                share = findTikTokStoryShare(root, screen);
            } else share = findTikTokShare(root);
        } else if (INSTAGRAM.equals(app)) {
            AccessibilityNodeInfo storyShare = findInstagramStoryShare(root);
            instagramStoryAccount = storyShare == null ? null :
                instagramStoryAccount(findInstagramStoryHeader(root));
            if (storyShare != null && instagramStoryAccount == null) {
                Toast.makeText(this, "Story account is unavailable", Toast.LENGTH_SHORT).show();
                return;
            }
            share = instagramStoryAccount == null ? findShare(root) : storyShare;
        } else if (REDNOTE.equals(app)) {
            share = findRedNoteShare(root);
        }
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (action == null) {
            if (INSTAGRAM.equals(app) && instagramStoryAccount == null &&
                scrollInstagramFeedForShare(root)) return;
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
        DiagnosticsStore.trace(this, tiktokStory || instagramStoryAccount != null ?
            "overlay.story_current" : "overlay.share",
            "Share control activated");
        handler.postDelayed(() -> clickCopyWhenReady(app, System.currentTimeMillis() + 4000),
            INSTAGRAM.equals(app) ? 1000 : 600);
    }

    private boolean isLandscape(AccessibilityNodeInfo root) {
        if (root != null) {
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            if (!bounds.isEmpty()) return bounds.width() > bounds.height();
        }
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private AccessibilityNodeInfo findTikTokShare(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo share = find(root, "Share video");
        if (share == null) share = find(root, "Share photo");
        if (share == null) share = find(root, "Share post");
        if (share == null) share = find(root, "Share story");
        if (share == null) share = find(root, "Share Story");
        // Photo detail can label its bottom-right post action simply "Share".
        // Keep the location check so a profile or navigation action is not selected.
        if (share == null) {
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            share = findTikTokStoryShare(root, screen);
        }
        return share;
    }

    private AccessibilityNodeInfo findTikTokStoryViewer(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo story = findNodeById(root, ":id/vp_story_immersive_feed");
        if (story != null && story.isVisibleToUser()) return story;
        story = findNodeById(root, ":id/vp_story_collection");
        return story != null && story.isVisibleToUser() ? story : null;
    }

    private AccessibilityNodeInfo findTikTokStoryShare(AccessibilityNodeInfo root, Rect screen) {
        if (root == null || !root.isVisibleToUser()) return null;
        CharSequence label = root.getContentDescription();
        if (label != null && "Share".contentEquals(label)) {
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            if (bounds.centerX() >= screen.left + screen.width() * 4 / 5 &&
                bounds.centerY() >= screen.top + screen.height() * 4 / 5)
                return root;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo share = findTikTokStoryShare(root.getChild(i), screen);
            if (share != null) return share;
        }
        return null;
    }

    private void tapTikTokLandscapeShare(int x, int y, int taps, long deadline) {
        if (!collecting || !landscapeCapture) return;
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
        if (taps == 2) {
            if (System.currentTimeMillis() < deadline) {
                handler.postDelayed(() -> tapTikTokLandscapeShare(x, y, taps, deadline), 200);
                return;
            }
            failCollecting(new Exception("Could not open TikTok's full-screen share menu"));
            return;
        }
        Path path = new Path();
        path.moveTo(x, y);
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 70))
                .build();
        if (!dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription ignored) {
                handler.postDelayed(() -> tapTikTokLandscapeShare(x, y, taps + 1, deadline), 400);
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                failCollecting(new Exception("Could not tap TikTok's full-screen share control"));
            }
        }, handler)) failCollecting(new Exception("Could not send the share tap"));
    }

    private void tapRedNoteLandscapeShare(Rect video, Rect screen, int taps, long deadline) {
        if (!collecting || !landscapeCapture) return;
        boolean copyVisible = findActionInWindows("Copy link") != null ||
            find(getRootInActiveWindow(), "Copy link") != null;
        Log.d("MediaDownloader", "RedNote landscape share step=" + taps +
            " copyVisible=" + copyVisible + " video=" + video.toShortString());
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
        if (taps >= 2 || System.currentTimeMillis() > deadline) {
            failCollecting(new Exception("Could not open RedNote's full-screen share menu"));
            return;
        }
        int x = video.right - OverlaySettings.dp(this, 30);
        int y = screen.top + OverlaySettings.dp(this, 46);
        Log.d("MediaDownloader", "RedNote landscape share tap x=" + x + " y=" + y);
        tapRedNoteLandscapePoint(x, y, () ->
            handler.postDelayed(() -> tapRedNoteLandscapeShare(video, screen, taps + 1, deadline), 900));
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
            if (!valid) throw new Exception("Copied link is not a post from the current app");
            if (instagramStoryAccountAtTap != null)
                shareUrl = InstagramStoryCurrent.canonical(instagramStoryAccountAtTap, shareUrl);
            Log.i("MediaDownloader", "Fresh post link copied at " + copiedAt);
            DiagnosticsStore.trace(this, "overlay.fresh_link", "host=" + host +
                " clipboardAgeMs=" + Math.max(0, System.currentTimeMillis() - copiedAt));
            Intent intent = new Intent(this, DownloadService.class);
            intent.putExtra("shareUrl", shareUrl);
            if (tiktokStoryCapture) intent.putExtra("story", true);
            if (instagramStoryAccountAtTap != null)
                DiagnosticsStore.trace(this, "overlay.instagram_story", "queued_current_tab=true");
            startForegroundService(intent);
            boolean shareSheetOpen = INSTAGRAM.equals(app) ? isInstagramShareSheetOpen() :
                findActionInWindows("Copy link") != null ||
                (tiktokStoryCapture && findActionInWindows("Send to") != null);
            boolean returnToSearchPhoto = redNoteSearchPhotoCapture;
            if (INSTAGRAM.equals(app))
                Log.d("MediaDownloader", "Instagram share sheet open after copy=" + shareSheetOpen);
            finishCollecting();
            if (shareSheetOpen) {
                if (INSTAGRAM.equals(app))
                    handler.postDelayed(this::dismissInstagramShareSheet, 250);
                else performGlobalAction(GLOBAL_ACTION_BACK);
            }
            if (returnToSearchPhoto) handler.postDelayed(this::returnToRedNoteSearchPhoto, 650);
        } catch (Exception error) { failCollecting(error); }
    }

    private void failCollecting(Exception error) {
        if (!collecting) return;
        DiagnosticsStore.record(this, "overlay.start_download", error);
        Log.e("MediaDownloader", "Could not start download", error);
        Toast.makeText(this, "Could not start download: " + error.getMessage(), Toast.LENGTH_LONG).show();
        boolean closeShareSheet = ((landscapeCapture || tiktokStoryCapture) &&
            (findActionInWindows("Copy link") != null ||
             findActionInWindows("Send to") != null)) ||
            (INSTAGRAM.equals(sourceApp) && isInstagramShareSheetOpen());
        boolean instagramCapture = INSTAGRAM.equals(sourceApp);
        boolean returnToSearchPhoto = redNoteSearchPhotoCapture;
        finishCollecting();
        if (closeShareSheet) {
            if (instagramCapture) handler.postDelayed(this::dismissInstagramShareSheet, 250);
            else performGlobalAction(GLOBAL_ACTION_BACK);
        }
        if (returnToSearchPhoto) handler.postDelayed(this::returnToRedNoteSearchPhoto, 650);
    }

    private void finishCollecting() {
        releaseOverlayFocus();
        collecting = false;
        landscapeCapture = false;
        redNoteSearchPhotoCapture = false;
        tiktokStoryCapture = false;
        instagramStoryAccountAtTap = null;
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

    private AccessibilityNodeInfo findInstagramStoryShare(AccessibilityNodeInfo root) {
        if (root == null) return null;
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        return findInstagramStoryShare(root, screen);
    }

    private AccessibilityNodeInfo findInstagramStoryShare(AccessibilityNodeInfo node, Rect screen) {
        if (node == null || !node.isVisibleToUser()) return null;
        if (node.getContentDescription() != null &&
            "Share".contentEquals(node.getContentDescription())) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.centerX() >= screen.left + screen.width() * 4 / 5 &&
                bounds.centerY() >= screen.top + screen.height() * 4 / 5) return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findInstagramStoryShare(node.getChild(i), screen);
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

    private AccessibilityNodeInfo findShare(AccessibilityNodeInfo root) {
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
        collectVisibleNodesById(root, ":id/media_group", mediaGroups);
        collectVisibleNodesById(root, ":id/carousel_media_group", mediaGroups);
        collectVisibleNodesById(root, ":id/carousel_video_media_group", mediaGroups);
        int middle = screen.centerY();
        AccessibilityNodeInfo best = null;
        int bestDistance = Integer.MAX_VALUE;
        boolean bestIsReel = false;
        Rect bounds = new Rect();
        for (AccessibilityNodeInfo candidate : candidates) {
            candidate.getBoundsInScreen(bounds);
            String label = String.valueOf(candidate.getContentDescription());
            boolean reelRail = label.equals("Share") &&
                bounds.centerX() >= screen.left + screen.width() * 4 / 5 &&
                bounds.centerY() >= screen.top + screen.height() * 3 / 5;
            boolean feedRow = (label.startsWith("Send post.") || label.startsWith("Send reel.")) &&
                bounds.centerX() <= screen.left + screen.width() * 3 / 4 &&
                feedShareMatchesVisibleMedia(bounds, mediaGroups, buttonX, buttonY);
            if (!reelRail && !feedRow) continue;
            int distance = Math.abs(bounds.centerY() - middle);
            // The full-screen Reel rail wins over any feed row left in the tree.
            if (best == null || (reelRail && !bestIsReel) ||
                (reelRail == bestIsReel && distance < bestDistance)) {
                best = candidate;
                bestDistance = distance;
                bestIsReel = reelRail;
            }
        }
        Log.d("MediaDownloader", "Instagram share target=" +
            (best == null ? "none" : bestIsReel ? "opened-reel" : "feed") +
            " candidates=" + candidates.size());
        return best;
    }

    private boolean scrollInstagramFeedForShare(AccessibilityNodeInfo root) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        collectVisibleNodesById(root, ":id/media_group", groups);
        collectVisibleNodesById(root, ":id/carousel_media_group", groups);
        collectVisibleNodesById(root, ":id/carousel_video_media_group", groups);
        int[] button = new int[2];
        if (overlay == null) return false;
        overlay.getLocationOnScreen(button);
        int buttonX = button[0] + overlay.getWidth() / 2;
        int buttonY = button[1] + overlay.getHeight() / 2;
        AccessibilityNodeInfo selected = null;
        Rect media = new Rect();
        for (AccessibilityNodeInfo group : groups) {
            group.getBoundsInScreen(media);
            if (media.contains(buttonX, buttonY) &&
                media.height() >= screen.height() / 2) {
                if (selected != null) return false;
                selected = group;
            }
        }
        if (selected == null) return false;
        AccessibilityNodeInfo original = AccessibilityNodeInfo.obtain(selected);
        int x = screen.centerX();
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
                handler.postDelayed(() -> openScrolledInstagramShare(original), 600);
            }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription ignored) {
                failCollecting(new Exception("Could not reveal this post's Share control"));
            }
        }, handler)) {
            failCollecting(new Exception("Could not scroll to this post's Share control"));
        }
        return true;
    }

    private void openScrolledInstagramShare(AccessibilityNodeInfo original) {
        if (!collecting) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !INSTAGRAM.contentEquals(root.getPackageName())) {
            failCollecting(new Exception("Instagram changed before sharing"));
            return;
        }
        java.util.ArrayList<AccessibilityNodeInfo> groups = new java.util.ArrayList<>();
        collectVisibleNodesById(root, ":id/media_group", groups);
        collectVisibleNodesById(root, ":id/carousel_media_group", groups);
        collectVisibleNodesById(root, ":id/carousel_video_media_group", groups);
        AccessibilityNodeInfo sameMedia = null;
        for (AccessibilityNodeInfo group : groups) {
            if (original.equals(group)) {
                sameMedia = group;
                break;
            }
        }
        if (sameMedia == null) {
            failCollecting(new Exception("The feed post changed while revealing Share"));
            return;
        }
        AccessibilityNodeInfo share = findShare(root);
        String label = share == null || share.getContentDescription() == null ?
            "" : share.getContentDescription().toString();
        Rect bounds = new Rect();
        if (share != null) share.getBoundsInScreen(bounds);
        int[] button = new int[2];
        if (overlay != null) overlay.getLocationOnScreen(button);
        int buttonX = button[0] + (overlay == null ? 0 : overlay.getWidth() / 2);
        int buttonY = button[1] + (overlay == null ? 0 : overlay.getHeight() / 2);
        if (!(label.startsWith("Send post.") || label.startsWith("Send reel.")) ||
            !feedShareMatchesVisibleMedia(bounds,
                java.util.Collections.singletonList(sameMedia), buttonX, buttonY)) {
            failCollecting(new Exception("The original post's Share control is unavailable"));
            return;
        }
        AccessibilityNodeInfo action = clickableAncestor(share);
        if (action == null || !action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            failCollecting(new Exception("Could not share the original feed post"));
            return;
        }
        DiagnosticsStore.trace(this, "overlay.share", "Original feed post Share revealed and activated");
        handler.postDelayed(() -> clickCopyWhenReady(INSTAGRAM, System.currentTimeMillis() + 4000),
            1000);
    }

    private boolean feedShareMatchesVisibleMedia(Rect share,
            java.util.List<AccessibilityNodeInfo> mediaGroups, int buttonX, int buttonY) {
        Rect media = new Rect();
        int tolerance = OverlaySettings.dp(this, 24);
        for (AccessibilityNodeInfo group : mediaGroups) {
            group.getBoundsInScreen(media);
            if (media.isEmpty() || media.width() < share.width() * 2) continue;
            if (buttonX >= media.left && buttonX < media.right &&
                buttonY >= media.top - tolerance && buttonY <= media.bottom + tolerance &&
                Math.abs(share.top - media.bottom) <= tolerance)
                return true;
        }
        return false;
    }

    private void collectVisibleNodesById(AccessibilityNodeInfo root, String suffix,
            java.util.List<AccessibilityNodeInfo> found) {
        if (root == null || !root.isVisibleToUser()) return;
        String id = root.getViewIdResourceName();
        if (id != null && id.endsWith(suffix)) found.add(root);
        for (int i = 0; i < root.getChildCount(); i++)
            collectVisibleNodesById(root.getChild(i), suffix, found);
    }

    private AccessibilityNodeInfo findRedNoteShare(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo labelled = find(root, "分享");
        if (labelled != null) return labelled;
        return findRedNoteShareIcon(root);
    }

    private AccessibilityNodeInfo findRedNoteShareIcon(AccessibilityNodeInfo root) {
        if (root == null || !root.isVisibleToUser()) return null;
        if ("android.widget.ImageView".contentEquals(root.getClassName())) {
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            int width = getResources().getDisplayMetrics().widthPixels;
            int height = getResources().getDisplayMetrics().heightPixels;
            if (bounds.left >= width * 8 / 10 && bounds.top < height / 10 &&
                bounds.width() >= 40 && bounds.width() <= 120 && bounds.height() <= 120)
                return root;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo candidate = findRedNoteShareIcon(root.getChild(i));
            if (candidate != null) return candidate;
        }
        return null;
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

    private AccessibilityNodeInfo findActionInWindows(String label) {
        AccessibilityNodeInfo action = findAction(getRootInActiveWindow(), label);
        if (action != null) return action;
        for (AccessibilityWindowInfo window : getWindows()) {
            action = findAction(window.getRoot(), label);
            if (action != null) return action;
        }
        return null;
    }

    private boolean isInstagramShareSheetOpen() {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !INSTAGRAM.equals(String.valueOf(root.getPackageName()))) continue;
            if (findAction(root, "Copy link") != null) return true;
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            if (hasLowerSearchField(root, screen.top + screen.height() / 3)) return true;
        }
        return false;
    }

    private void dismissInstagramShareSheet() {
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
