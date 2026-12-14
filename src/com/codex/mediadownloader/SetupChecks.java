package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.accessibilityservice.AccessibilityServiceInfo;
import java.util.ArrayList;
import java.util.List;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Device-local capability results. No UI text, content identity or link is stored. */
final class SetupChecks {
    private static final String FILE = "workflow_checks_v1";
    private static final int SCREEN = 1, MEDIA = 2, SHARE = 4, MENU = 8, PAYLOAD = 16,
        VALID = 32, RESOLVER = 64, EXTRACTED = 128, SAVED = 256, ALL = 511;
    private static final String[] LABELS = {"Screen", "Selected item", "Share or More", "Menu",
        "Link or image", "Validation", "Media resolver", "Media extraction", "Saved file"};
    final boolean access, overlay;
    private final Context context;
    private final SharedPreferences data;

    SetupChecks(Context context) {
        this.context = context.getApplicationContext();
        data = this.context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        overlay = Settings.canDrawOverlays(context);
        AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        boolean active = false;
        if (manager != null && manager.isEnabled())
            for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK))
                if (info.getResolveInfo() != null && info.getResolveInfo().serviceInfo != null &&
                    context.getPackageName().equals(info.getResolveInfo().serviceInfo.packageName) &&
                    info.getCanRetrieveWindowContent()) active = true;
        access = active;
    }

    static void capture(Context context, CaptureFlow session, String reason) {
        ControlRequest request = session.request;
        String key = request.source.app + "|" + request.source.screen;
        SharedPreferences data = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        int progress = SCREEN;
        if (!"unidentified_media".equals(reason) && !"ambiguous_target".equals(reason)) progress |= MEDIA;
        if (session.observed.contains(Step.MORE) || session.observed.contains(Step.SHARE)) progress |= SHARE;
        if (session.observed.contains(Step.COPY) || session.observed.contains(Step.RECEIVE)) progress |= MENU;
        if ("resolver_required".equals(reason) || "unsupported_url".equals(reason) ||
            "media_changed".equals(reason) && (progress & MENU) != 0) progress |= PAYLOAD;
        if (!request.payloadKey().isEmpty()) progress |= PAYLOAD | VALID | RESOLVER;
        // A synchronous short file can finish before the queue acknowledgement.
        if ("accepted".equals(reason) && request.acceptedJob() > 0 &&
                data.getInt(key + "|job", 0) == request.acceptedJob()) return;
        data.edit().putInt(key, progress)
            .putString(key + "|result", "accepted".equals(reason) ? "" : reason).apply();
    }

    static void finished(Context context, DownloadStore.Entry entry, boolean saved, String failure) {
        if (entry.sourcePackage == null || entry.sourcePackage.isEmpty() ||
            entry.captureScreen == null || entry.captureScreen.isEmpty()) return;
        String key = entry.sourcePackage + "|" + entry.captureScreen;
        SharedPreferences.Editor edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit();
        int checks = SCREEN | MEDIA | SHARE | MENU | PAYLOAD | VALID | RESOLVER;
        if (saved || "transfer_failed".equals(failure)) checks |= EXTRACTED;
        if (saved) {
            edit.putLong(key + "|version", ApplicationRegistry.get(context).version(entry.sourcePackage))
                .putString(key + "|device", ControlCalibration.deviceScope(context))
                .putString(key + "|kind", ApplicationRegistry.kind(entry).name());
        }
        edit.putInt(key + "|job", entry.id).putInt(key, saved ? ALL : checks)
            .putString(key + "|result", saved ? "" : failure.isEmpty() ? "verification_required" : failure)
            .apply();
    }
    static void clear(Context context, String app, String screen) {
        SharedPreferences data = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String prefix = app + "|" + screen;
        SharedPreferences.Editor edit = data.edit();
        for (String key : data.getAll().keySet())
            if (key.equals(prefix) || key.startsWith(screen.isEmpty() ? prefix : prefix + "|")) edit.remove(key);
        edit.apply();
    }

    SetupStatus status(String app, String screen, boolean enabled, long version, ProfileHistory.Slot slot) {
        String key = app + "|" + screen;
        boolean builtIn = SourceControlCatalog.supports(app);
        boolean verified = builtIn ? data.contains(key + "|version") : slot != null && slot.working();
        long observed = builtIn ? data.getLong(key + "|version", -1) : verified ? slot.sourceVersion : -1;
        String scope = builtIn ? data.getString(key + "|device", "") : verified ? slot.device : "";
        String reason = slot != null ? slot.failure : data.getString(key + "|result", "");
        boolean pending = slot != null && slot.candidate != null;
        return SetupStatus.assess(version >= 0, enabled, access, overlay, verified,
            pending || builtIn && !verified, slot != null && !slot.request.isEmpty(),
            version == observed && !scope.isEmpty() && ControlCalibration.deviceScope(context).equals(scope), reason);
    }

    String summary(String app, String screen, boolean installed) {
        List<String> passed = new ArrayList<>(), waiting = new ArrayList<>();
        passed.add("App recognized");
        (installed ? passed : waiting).add("Installed");
        (access ? passed : waiting).add("Accessibility");
        (overlay ? passed : waiting).add("Floating button");
        int result = data.getInt(app + "|" + screen, 0);
        for (int i = 0; i < LABELS.length; ++i)
            ((result & (1 << i)) != 0 ? passed : waiting).add(LABELS[i]);
        return "Confirmed\n" + String.join("  ·  ", passed) +
            (waiting.isEmpty() ? "" : "\n\nStill to verify\n" + String.join("  ·  ", waiting));
    }
}
