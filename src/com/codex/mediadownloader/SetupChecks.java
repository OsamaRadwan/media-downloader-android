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
        if (session.confirmed.contains(Step.MORE) || session.confirmed.contains(Step.SHARE)) progress |= SHARE;
        if ((progress & SHARE) != 0 && (session.observed.contains(Step.COPY) ||
            session.observed.contains(Step.RECEIVE))) progress |= MENU;
        if ("resolver_required".equals(reason)) progress |= PAYLOAD | VALID;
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
            String type = ApplicationRegistry.kind(entry).name();
            long version = ApplicationRegistry.get(context).version(entry.sourcePackage);
            String device = ControlCalibration.deviceScope(context);
            edit.putLong(key + "|version", version).putString(key + "|device", device)
                .putString(key + "|kind", type)
                .putLong(key + "|version|" + type, version).putString(key + "|device|" + type, device);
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

    boolean current(String app, String screen, ApplicationProfile.Kind kind, long version,
                    ProfileHistory.Slot slot) {
        if (kind == ApplicationProfile.Kind.AUTO || version < 0) return false;
        String device = ControlCalibration.deviceScope(context);
        if (device.isEmpty()) return false;
        if (slot != null) return slot.verified.current(kind, version, device);
        if (!SourceControlCatalog.supports(app)) return false;
        String key = app + "|" + screen, type = kind.name();
        return data.getLong(key + "|version|" + type, -1) == version &&
            device.equals(data.getString(key + "|device|" + type, "")) ||
            type.equals(data.getString(key + "|kind", "")) &&
            data.getLong(key + "|version", -1) == version && device.equals(data.getString(key + "|device", ""));
    }

    SetupStatus status(String app, String screen, boolean enabled, long version, ProfileHistory.Slot slot) {
        String key = app + "|" + screen;
        boolean builtIn = SourceControlCatalog.supports(app);
        boolean verified = builtIn ? data.contains(key + "|version") :
            slot != null && slot.working() && slot.verified.highest() == WorkflowProgress.Level.VERIFIED;
        long observed = builtIn ? data.getLong(key + "|version", -1) : verified ? slot.sourceVersion : -1;
        String scope = builtIn ? data.getString(key + "|device", "") : verified ? slot.device : "";
        String reason = slot != null ? slot.failure : data.getString(key + "|result", "");
        boolean pending = slot != null && slot.candidate != null;
        SetupStatus status = SetupStatus.assess(version >= 0, enabled, access, overlay, verified,
            pending || builtIn && !verified, slot != null && !slot.request.isEmpty(),
            builtIn ? version == observed && !scope.isEmpty() && ControlCalibration.deviceScope(context).equals(scope) :
                slot != null && slot.verified.anyCurrent(version, ControlCalibration.deviceScope(context)), reason);
        if (slot == null) return status;
        boolean incomplete = false;
        if (slot.active != null) for (ApplicationProfile.Kind type : slot.active.flow().kinds)
            if (!current(app, screen, type, version, slot)) incomplete = true;
        return status.coverage(incomplete, slot.progress(pending).highest(),
            slot.working() || !slot.request.isEmpty() || !reason.isEmpty());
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
