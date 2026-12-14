package com.codex.mediadownloader;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/** Runs against this test APK's own Android windows. Has no download or account access. */
public final class PostWindowTest extends Instrumentation {
    private UiAutomation ui;
    private PostTestActivity activity;
    private final Bundle report = new Bundle();

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        int result = 0;
        try {
            ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS |
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            ui.setServiceInfo(info);
            activity = (PostTestActivity) startActivitySync(new Intent(
                getTargetContext(), PostTestActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            settle();
            redNote();
            instagram();
            tikTok();
            result = -1;
        } catch (Throwable t) {
            report.putString("error", android.util.Log.getStackTraceString(t));
        } finally {
            if (activity != null) runOnMainSync(activity::finish);
            finish(result, report);
        }
    }

    private void settle() { waitForIdleSync(); SystemClock.sleep(400); }

    private AccessibilityNodeInfo root() {
        AccessibilityNodeInfo node = ui.getRootInActiveWindow();
        require(node != null && activity.getPackageName().contentEquals(node.getPackageName()),
            "Unexpected active window");
        return node;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void await(BooleanSupplier condition, String reason) {
        for (int i = 0; i < 30; i++) {
            if (condition.getAsBoolean()) return;
            SystemClock.sleep(50);
        }
        throw new AssertionError(reason);
    }

    private void click(AccessibilityNodeInfo node) {
        require(node != null && activity.getPackageName().contentEquals(node.getPackageName()) &&
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Test control unavailable");
    }

    private void redNote() throws Exception {
        String clue = RedNotePostIdentity.visibleTitleAndAccount(root());
        require(!clue.isEmpty(), "Missing baseline detail");
        RedNotePostReturn.Target key = new RedNotePostReturn.Target(false, clue);
        RedNotePostReturn.Target portrait = new RedNotePostReturn.Target(true, "");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), portrait, false)
            == RedNotePostReturn.CHANGED, "A detail cannot stand in for a video feed");
        runOnMainSync(activity::showSheet);
        settle();
        click(root().findAccessibilityNodeInfosByText("Copy link").get(0));
        await(() -> activity.copies == 1, "Copy link was not activated");
        runOnMainSync(activity::showCover);
        settle();
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), key, false) == RedNotePostReturn.WAIT,
            "Covered Share sheet was used");
        runOnMainSync(activity.cover::dismiss);
        settle();
        require(activity.closes == 0, "Touched a covered control");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), key, true) == RedNotePostReturn.WAIT,
            "Second dismissal allowed");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), key, false) == RedNotePostReturn.CLOSED,
            "Did not close top Share sheet");
        await(() -> activity.closes == 1, "Close callback missing");
        settle();
        require(RedNotePostReturn.check(ui.getWindows(), null, key, true) == RedNotePostReturn.WAIT,
            "Cached window was used without a live returning root");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), key, true) == RedNotePostReturn.MATCH,
            "Original post failed to return");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), new RedNotePostReturn.Target(false, "other"),
            true) == RedNotePostReturn.CHANGED,
            "Wrong post accepted");
        report.putString("sheet", "PASS covered, close once, match and mismatch");
        runOnMainSync(activity::portrait);
        settle();
        AccessibilityNodeInfo post = root();
        require(post.findAccessibilityNodeInfosByViewId(activity.getPackageName() +
            ":id/matrixNickNameView").isEmpty() && post.findAccessibilityNodeInfosByViewId(
            activity.getPackageName() + ":id/noteContentText").isEmpty(), "Unexpected clue");
        GenericShareDetector detector = new GenericShareDetector();
        GenericShareDetector.Result scan = detector.scan(post);
        require(scan.count == 1 && !scan.missingRequiredPostKey() && scan.postKeys.get(0).isEmpty(),
            "Portrait discovery " + scan.status + " count " + scan.count);
        ShareControlDetector controls = new ShareControlDetector(new ShareControlProfiles(activity),
            new ControlScanStore(activity));
        ShareControlDetector.Match share = controls.findFixed(root(), activity.getPackageName(),
            ShareControlPolicy.Screen.REDNOTE_POST);
        require(share != null, "No live Share");
        click(share.node);
        await(() -> activity.shares == 1, "Share was not activated");
        settle();
        ShareControlDetector.Match copy = controls.find(root(), activity.getPackageName(),
            ShareControlPolicy.Screen.COPY_LINK);
        require(copy != null, "Copy action missing");
        click(copy.node);
        await(() -> activity.copies == 2, "Copy was not activated");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), portrait, true) == RedNotePostReturn.WAIT,
            "Retried an already issued Close");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), portrait, false) == RedNotePostReturn.CLOSED,
            "No-clue portrait Share sheet left open after Copy");
        await(() -> activity.closes == 2, "No-clue sheet not closed once");
        settle();
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), portrait, true)
            == RedNotePostReturn.RETURNED_WITHOUT_CLUE, "Missing text treated as exact identity");
        require(RedNotePostReturn.check(ui.getWindows(), ui.getRootInActiveWindow(), new RedNotePostReturn.Target(true, "known"),
            true) == RedNotePostReturn.WAIT, "Lost the original clue requirement");
        require(activity.closes == 2, "Extra dismissal after return");
        report.putString("noClueReturn", "PASS single Close, same viewer, changed view and missing clue");
        require(scan.sameTargets(detector.scan(root())), "Lost portrait Share on return");
        report.putString("portrait", "PASS no creator or caption, live Share and Copy, stable return");
        String pkg = activity.getPackageName();
        long version = activity.getPackageManager().getPackageInfo(pkg, 0).getLongVersionCode();
        ControlScanStore store = new ControlScanStore(activity);
        if (version == 2) {
            org.json.JSONObject previous = store.result(pkg);
            require(previous.optLong("appVersion") == 1 && previous.has("selectors") &&
                "stale".equals(previous.optString("status")) && store.verifiedViewIds(pkg).isEmpty(),
                "Upgrade must invalidate a real version 1 record before rescanning");
            require(new ShareControlProfiles(activity).preferredId(pkg,
                ShareControlPolicy.Screen.REDNOTE_POST).isEmpty(), "Reused old capture ID on upgrade");
            report.putString("upgrade", "PASS previous scan and capture invalidated");
        }
        store.begin(java.util.Collections.singletonList(pkg));
        store.next();
        store.complete(pkg, "verified", scan, version);
        require(store.verifiedViewIds(pkg).contains(pkg + ":id/navBarShareBtn"),
            "Missing verified labeled action");
        org.json.JSONObject old = store.result(pkg);
        String saved = old.toString();
        String record = "result|" + pkg;
        org.json.JSONObject changed = new org.json.JSONObject(saved);
        changed.put("deviceId", "another-test-device");
        store.preferences().edit().putString(record, changed.toString()).apply();
        require(store.verifiedViewIds(pkg).isEmpty(), "Reused a different device's scan");
        // Simulate a missing Android ID on this test store only. Never edit device settings.
        ControlScanStore anonymous = new ControlScanStore(activity);
        Field id = ControlScanStore.class.getDeclaredField("deviceId");
        id.setAccessible(true);
        id.set(anonymous, "");
        changed.remove("deviceId");
        store.preferences().edit().putString(record, changed.toString()).apply();
        require(anonymous.verifiedViewIds(pkg).isEmpty(), "Matched two missing device IDs");
        anonymous.begin(java.util.Collections.singletonList(pkg));
        anonymous.next();
        require("stale".equals(anonymous.complete(pkg, "verified", scan, version)) &&
            !anonymous.result(pkg).has("selector") && !anonymous.result(pkg).has("selectors"),
            "Saved an unscoped scan");
        store.begin(java.util.Collections.singletonList(pkg));
        store.next();
        require("stale".equals(store.complete(pkg, "verified", scan, -1)) &&
            !store.result(pkg).has("selector") && !store.result(pkg).has("selectors"),
            "Saved an unknown app version");
        old.remove("allActionsLabeled");
        store.preferences().edit().putString("result|" + pkg, old.toString()).apply();
        require(store.verifiedViewIds(pkg).isEmpty(), "Reused an unproven legacy label");
        runOnMainSync(() -> {
            android.widget.TextView shareButton = activity.findViewById(activity.id("navBarShareBtn"));
            shareButton.setContentDescription(null);
            shareButton.setText("");
        });
        settle();
        GenericShareDetector.Result unlabeled = detector.scan(root());
        require(unlabeled.count == 1 && !scan.sameTargets(unlabeled),
            "Removing the label must invalidate the scan");
        store.begin(java.util.Collections.singletonList(pkg));
        store.next();
        store.complete(pkg, "verified", unlabeled, version);
        require("unlabeled".equals(store.result(pkg).optString("status")) &&
            store.verifiedViewIds(pkg).isEmpty(), "Unlabeled action was recorded as verified");
        report.putString("labels", "PASS labeled, legacy rescan, removed label");
        store.preferences().edit().putString(record, saved).commit();
        ShareControlProfiles profiles = new ShareControlProfiles(activity);
        profiles.remember(pkg, ShareControlPolicy.Screen.REDNOTE_POST, share.viewId);
        require(share.viewId.equals(profiles.preferredId(pkg, ShareControlPolicy.Screen.REDNOTE_POST)) &&
            new ControlScanStore(activity).verifiedViewIds(pkg).contains(share.viewId),
            "Current version and device should retain the verified scan and capture");
        report.putString("scope", "PASS same, other and missing device, unknown version");
    }

    private void tikTok() {
        for (String mode : new String[]{"ordinary", "overlap", "other", "preview"}) {
            runOnMainSync(() -> activity.feed(mode));
            settle();
            AccessibilityNodeInfo window = root();
            GenericShareDetector.Result scan = new GenericShareDetector().scan(window);
            require("not_found".equals(scan.status), mode + " scan " + scan.status);
            java.util.List<AccessibilityNodeInfo> tabs =
                window.findAccessibilityNodeInfosByViewId("android:id/text1");
            require(tabs.size() == 1 && tabs.get(0).isVisibleToUser() &&
                tabs.get(0).isSelected() == !"other".equals(mode),
                "Invalid For You fixture tab in " + mode + " " + tabs);
            AccessibilityNodeInfo pager = RepresentativePostNavigator.tikTokFeedToAdvance(
                window, activity.getPackageName(), scan);
            if ("preview".equals(mode)) {
                require(pager != null, "Preview mismatch " +
                    window.findAccessibilityNodeInfosByViewId(activity.getPackageName() + ":id/viewpager") +
                    window.findAccessibilityNodeInfosByViewId(activity.getPackageName() + ":id/view_rootview"));
                require(pager.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD),
                    "Preview pager did not advance");
            } else require(pager == null, "Unsafe advance for " + mode);
        }
        report.putString("feed", "PASS preview only, ordinary, overlap, unselected tab");
    }

    private static class Service extends OverlayAccessibilityService {
        Service(PostTestActivity activity) { attachBaseContext(activity); }
    }

    private void instagram() throws Exception {
        runOnMainSync(activity::columns);
        settle();
        GenericShareDetector detector = new GenericShareDetector();
        GenericShareDetector.Result repeated = detector.scan(root());
        require(repeated.count == 2 && "ambiguous".equals(repeated.status),
            "Identical posts were " + repeated.status + " count=" + repeated.count +
            " same on reread=" + repeated.sameTargets(detector.scan(root())));
        require(activity.selected.isEmpty(), "Calibration clicked an ambiguous post");
        Service service = new Service(activity);
        Field overlay = OverlayAccessibilityService.class.getDeclaredField("overlay");
        overlay.setAccessible(true);
        overlay.set(service, activity.arrow);
        Method lookup = OverlayAccessibilityService.class.getDeclaredMethod(
            "findShare", AccessibilityNodeInfo.class, boolean.class);
        lookup.setAccessible(true);
        String previous = null;
        for (String side : new String[]{"left", "right"}) {
            runOnMainSync(() -> activity.arrow.setX("left".equals(side) ? 20 : activity.width - 110));
            settle();
            AccessibilityNodeInfo feed = root();
            AccessibilityNodeInfo action = (AccessibilityNodeInfo) lookup.invoke(service, feed, false);
            require(action != null, "No target at " + side);
            String key = InstagramFeedPostIdentity.visiblePostKey(feed, action);
            require(!key.isEmpty() && (previous == null || previous.equals(key)), "Different clues");
            previous = key;
            click(action);
            await(() -> side.equals(activity.selected), "Wrong column at " + side);
        }
        runOnMainSync(() -> {
            android.view.View first = activity.page.findViewById(activity.id("row_feed_profile_header"));
            first.setContentDescription("Different account");
        });
        settle();
        GenericShareDetector.Result distinct = detector.scan(root());
        require(distinct.count == 2 && distinct.requiresPostKey && distinct.allActionsLabeled &&
            distinct.sameTargets(detector.scan(root())), "Distinct columns did not settle");
        report.putString("calibration", "PASS identical clues ambiguous, distinct columns stable");
        runOnMainSync(activity::competingShare);
        settle();
        require(lookup.invoke(service, root(), false) == null, "Competing Share was selected");
        report.putString("columns", "PASS same clues, left then right Share, ambiguous pair rejected");
        for (boolean listVisible : new boolean[]{true, false}) {
            runOnMainSync(() -> activity.recommendation(listVisible));
            settle();
            GenericShareDetector.Result scan = detector.scan(root());
            require("not_found".equals(scan.status) && scan.count == 0,
                "Recommendation eligible for Share with list=" + listVisible);
            require(lookup.invoke(service, root(), false) == null, "Recommendation selected");
        }
        report.putString("recommendation", "PASS hidden title, list only and clipped media");
    }
}
