package com.codex.mediadownloader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** A chooser result belongs to its pending capture. Manual shares get a new identity. */
public final class ShareReceiverActivity extends Activity {
    interface Destination { void received(String link); }
    private static Destination destination;
    private String request;
    private String replyPicture;

    /** Resolver tiles are taller than a short, possibly clipped caption.
     * Accept only the caption's own tile. Never walk up to a whole row of apps. */
    static AccessibilityNodeInfo tile(AccessibilityNodeInfo line) {
        if (line == null) return null;
        if (line.isClickable()) return line;
        String id = ControlWindow.resource(line);
        if (!id.endsWith(":id/text1") && !id.endsWith(":id/text2")) return LiveControl.owner(line);
        AccessibilityNodeInfo parent = line.getParent();
        if (parent == null || !parent.isClickable() || parent.isScrollable() ||
            parent.getChildCount() > 6 || !ControlWindow.visible(parent, line)) return null;
        ControlTargeting.Box bounds = ControlWindow.box(parent);
        ControlTargeting.Box caption = ControlWindow.box(line);
        if (caption.w <= 0 || caption.h <= 0 || !bounds.contains(caption) ||
            bounds.h > 2 * bounds.w || bounds.w > 3 * caption.w) return null;
        return parent;
    }

    /** A destination's own ancestor can prove the resolver marker without
     * searching the entire preview for a second copy of the same list. */
    static boolean inResolverList(AccessibilityNodeInfo root, AccessibilityNodeInfo row) {
        String pkg = ControlWindow.string(root.getPackageName());
        if (!ControlWindow.resolverPackage(pkg)) return false;
        for (int i = 0; row != null && i < 12; i++, row = row.getParent()) {
            if (row.getWindowId() != root.getWindowId() ||
                !pkg.equals(ControlWindow.string(row.getPackageName()))) return false;
            String id = ControlWindow.resource(row);
            if (id.contains("shortcut") || id.contains("direct_share") || id.contains("prediction"))
                return false;
            int sep = id.indexOf(":id/");
            if (sep < 0 || !id.startsWith("android:id/") && !id.startsWith(pkg + ":id/")) continue;
            String view = id.substring(sep + 4);
            if (view.equals("resolver_list") || view.equals("chooser_grid") ||
                view.equals("chooser_list")) return true;
        }
        return false;
    }

    /** Some Android resolvers display the app name above the activity name.
     * Use only the two system labels in the same clickable destination tile.
     * A generic name by itself, or any shortcut, still requires a manual pick. */
    static boolean unambiguous(Context context, AccessibilityNodeInfo root, AccessibilityNodeInfo row) {
        if (row == null || !ControlNames.matches(ControlRequest.Step.RECEIVE, "",
            ControlWindow.string(row.getContentDescription()), ControlWindow.string(row.getText()), true))
            return false;
        String text = ControlWindow.string(row.getText()).trim();
        if (text.isEmpty()) return false;
        try {
            android.content.pm.PackageManager pm = context.getPackageManager();
            android.content.pm.ActivityInfo receiver = pm.getActivityInfo(
                new android.content.ComponentName(context, ShareReceiverActivity.class), 0);
            String title = receiver.loadLabel(pm).toString().trim();
            String app = receiver.applicationInfo.loadLabel(pm).toString().trim();
            if (!title.equals(text)) {
                if (!app.equals(text) || !ControlWindow.resource(row).endsWith(":id/text1")) return false;
                AccessibilityNodeInfo tile = tile(row);
                if (tile == null || tile.equals(row)) return false;
                int matched = 0;
                for (int i = 0; i < tile.getChildCount(); i++) {
                    AccessibilityNodeInfo line = tile.getChild(i);
                    if (line == null || line.isClickable()) return false;
                    if (ControlWindow.resource(line).endsWith(":id/text2") &&
                        line.getWindowId() == row.getWindowId() &&
                        title.equals(ControlWindow.string(line.getText()).trim())) ++matched;
                }
                if (matched != 1) return false;
            }
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain");
            boolean own = false;
            for (android.content.pm.ResolveInfo match : pm.queryIntentActivities(send,
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)) {
                if (match.activityInfo == null) return false;
                String name = String.valueOf(match.loadLabel(pm)).trim();
                if (!title.equals(name) && !app.equals(name) &&
                    !app.equals(String.valueOf(match.activityInfo.applicationInfo.loadLabel(pm)).trim())) continue;
                if (own || !title.equals(name) ||
                    !context.getPackageName().equals(match.activityInfo.packageName) ||
                    !ShareReceiverActivity.class.getName().equals(match.activityInfo.name)) return false;
                own = true;
            }
            return own && inResolverList(root, row);
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException unavailable) {
            return false;
        }
    }

    // Both the Accessibility service and this activity run on the main thread.
    static void expect(Destination pending) { destination = pending; }
    static void clear(Destination pending) {
        if (destination == pending) destination = null;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent shared = getIntent();
        String link = shared != null && Intent.ACTION_SEND.equals(shared.getAction()) &&
            "text/plain".equals(shared.getType()) ?
            SharedPostLink.fromText(shared.getStringExtra(Intent.EXTRA_TEXT)) : null;
        if (destination != null) {
            RedditReplyWindow.reset();
            destination.received(link);
            finish();
            return;
        }
        String selected = RedditReplyWindow.consume(link);
        if (link == null || MediaLinks.resolver(link) == null) {
            Toast.makeText(this, "Share one supported post link", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String delivery = shared.getIdentifier();
        if (!link.equals(selected)) replyPicture = selected;
        else if (state != null) replyPicture = state.getString("replyPicture");
        request = state == null ? null : state.getString("request");
        if (request == null) {
            request = delivery == null || delivery.isEmpty() || delivery.length() > 200 ?
                UUID.randomUUID().toString() : UUID.nameUUIDFromBytes(
                    ("share:" + delivery + "|" + MediaLinks.key(link)).getBytes(StandardCharsets.UTF_8)).toString();
        }
        Context context = getApplicationContext();
        String source = replyPicture == null ? "" : " source=reddit_comment_picture";
        try {
            DownloadIntake.start(context, request, replyPicture == null ? link : replyPicture,
                "", "", 0, false, 0, (status, job) -> {
                String result = status == DownloadIntake.ACCEPTED ? "accepted" :
                    status == DownloadIntake.REPLAY ? "replay" : status == DownloadIntake.ACTIVE ? "active" :
                    status == DownloadIntake.PRESENT ? "saved" : "failed";
                String summary = "result=" + result + " job=" + job + source;
                android.util.Log.i("MediaDownloader", "Manual share " + summary);
                DiagnosticsStore.trace(context, "share.delivery", summary);
                if (status == DownloadIntake.ACCEPTED)
                    Toast.makeText(context, "Download queued", Toast.LENGTH_SHORT).show();
                else if (status == DownloadIntake.FAILED)
                    Toast.makeText(context, "Could not start download", Toast.LENGTH_LONG).show();
            });
        } catch (RuntimeException error) {
            DiagnosticsStore.record(this, "share.start_download", error);
            Toast.makeText(this, "Could not start download", Toast.LENGTH_LONG).show();
        }
        finish();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (replyPicture != null) state.putString("replyPicture", replyPicture);
        if (request != null) state.putString("request", request);
        super.onSaveInstanceState(state);
    }
}
