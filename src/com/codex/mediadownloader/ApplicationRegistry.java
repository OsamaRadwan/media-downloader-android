package com.codex.mediadownloader;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONException;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** Single package index for the overlay, setup, Detection and change notifications. */
final class ApplicationRegistry {
    static final class Choice {
        final ApplicationProfile profile;
        final boolean test;
        Choice(ApplicationProfile profile, boolean test) { this.profile = profile; this.test = test; }
    }
    private static ApplicationRegistry instance;
    static synchronized ApplicationRegistry get(Context context) {
        if (instance == null) instance = new ApplicationRegistry(context.getApplicationContext());
        return instance;
    }

    private final ProfileStorage store;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final android.util.LruCache<String, CaptureFlow.Calibration> pending =
        new android.util.LruCache<>(24);
    private final Set<Runnable> listeners = new HashSet<>();
    private final Set<String> reconciled = new HashSet<>();
    private String testApp = "";
    private Screen testing;
    private ControlRequest.Step marking;
    private long testUntil;
    private final Runnable expire = () -> { if (SystemClock.elapsedRealtime() >= testUntil) cancelTest(); };

    ApplicationRegistry(Context appContext) {
        context = appContext;
        long started = System.nanoTime();
        store = new ProfileStorage(appContext);
        Log.i("MediaDownloader", "Registry indexUs=" + ((System.nanoTime() - started) / 1000L) +
            " reads=" + store.reads());
    }
    synchronized int reads() { return store.reads(); }
    synchronized void observe(Runnable listener) { listeners.add(listener); }
    synchronized void removeObserver(Runnable listener) { listeners.remove(listener); }
    private synchronized void changed() {
        for (Runnable listener : listeners) main.post(listener);
    }

    synchronized Set<String> packages() {
        Set<String> names = store.packages();
        for (SourceControlCatalog.Source source : SourceControlCatalog.sources()) names.add(source.packageName);
        return names;
    }
    synchronized List<SocialControlCatalog.App> detectionApps() {
        Set<String> apps = packages();
        Set<String> disabled = new HashSet<>();
        for (String app : apps) if (!enabled(app)) disabled.add(app);
        return SocialControlCatalog.installed(context, apps, disabled);
    }
    synchronized boolean registered(String pkg) {
        return SourceControlCatalog.supports(pkg) || store.contains(pkg);
    }
    synchronized boolean enabled(String pkg) {
        if (!store.contains(pkg)) return SourceControlCatalog.supports(pkg);
        ProfileHistory history = details(pkg);
        return history != null && history.enabled;
    }
    synchronized boolean recognizes(String pkg) {
        if (!enabled(pkg)) return false;
        if (SourceControlCatalog.supports(pkg) || testScreen(pkg) != null) return true;
        ProfileHistory state = details(pkg);
        if (state != null) for (ProfileHistory.Slot slot : state.screens.values())
            if (slot.working()) return true;
        return false;
    }
    long version(String app) {
        try {
            android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(app, 0);
            return info.applicationInfo != null && info.applicationInfo.enabled ? info.getLongVersionCode() : -1;
        } catch (PackageManager.NameNotFoundException missing) { return -1; }
    }
    private String installedName(String app) throws Exception {
        PackageManager pm = context.getPackageManager();
        if (!packageName(app) || app.equals(context.getPackageName()) ||
            pm.getLaunchIntentForPackage(app) == null)
            throw new IOException("Choose an installed application");
        String label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(app, 0)));
        return label.length() > 96 || label.contains("://") ? app : label;
    }

    synchronized ProfileHistory details(String app) {
        if (!store.contains(app)) return new ProfileHistory(app);
        try {
            ProfileHistory state = store.get(app);
            if (reconciled.add(app)) reconcile(state);
            return store.get(app);
        } catch (Exception invalid) {
            DiagnosticsStore.record(context, "profile.load", "Local profile could not be read");
            return null;
        }
    }
    /** Only the selected package is reconciled. A dead process cannot promote
     * a pending test merely because a job ID was reserved. */
    private void reconcile(ProfileHistory state) throws Exception {
        ProfileHistory edit = null;
        for (Screen screen : state.screens.keySet()) {
            ProfileHistory.Slot slot = state.screens.get(screen);
            if (slot.request.isEmpty()) continue;
            int job = DownloadStore.acceptedJob(context, slot.request);
            DownloadStore.Entry entry = job > 0 ? DownloadStore.find(context, job) : null;
            if (edit == null) edit = store.edit(state.app);
            boolean complete = entry != null && state.app.equals(entry.sourcePackage) &&
                screen.name().equals(entry.captureScreen) && slot.request.equals(entry.requestId) &&
                entry.profileRevision == slot.candidate.revision && fresh(context, entry);
            edit.screens.get(screen).finish(slot.request, complete ? kind(entry) : Kind.AUTO, complete,
                version(state.app), System.currentTimeMillis(), ControlCalibration.deviceScope(context), "interrupted");
        }
        if (edit != null) store.save(edit);
    }

    synchronized List<Choice> choices(String app) {
        if (!recognizes(app) || SourceControlCatalog.supports(app)) return Collections.emptyList();
        long installed = version(app);
        Screen testing = testScreen(app);
        ProfileHistory state = details(app);
        List<Choice> result = new ArrayList<>();
        for (Screen screen : state.screens.keySet()) {
            if (testing != null && screen != testing) continue;
            ProfileHistory.Slot slot = state.screens.get(screen);
            boolean trial = testing == screen || slot.restoring;
            ApplicationProfile profile = slot.selected(trial);
            if (profile == null || !profile.compatible(installed) || trial && !slot.request.isEmpty()) continue;
            result.add(new Choice(profile, trial));
        }
        return result;
    }

    synchronized void draft(String app, Screen screen, Kind kind, ControlRoute route) throws Exception {
        String name = installedName(app);
        ProfileHistory history = store.edit(app);
        ProfileHistory.Slot slot = history.screens.get(screen);
        history.stage(ApplicationProfile.draft(app, name, slot == null ? 1 : slot.nextRevision(),
            screen, kind, route), version(app), false);
        store.save(history);
        changed();
    }
    synchronized String importProfile(String text) throws Exception {
        ApplicationProfile imported = ApplicationProfile.parse(text);
        String label = installedName(imported.app);
        ApplicationProfile local = new ApplicationProfile(imported.app, label, imported.revision,
            imported.minVersion, imported.maxVersion, imported.flows);
        ProfileHistory state = store.edit(local.app);
        state.stage(local, version(local.app), true);
        store.save(state);
        changed();
        return local.app;
    }
    synchronized String exportProfile(String app) throws Exception {
        if (SourceControlCatalog.supports(app)) throw new IOException("Built-in rules are included in the app");
        ApplicationProfile portable = store.get(app).portable();
        String json = portable.encode().toString(2);
        ApplicationProfile.parse(json);
        return json;
    }
    synchronized void enable(String app, boolean value) throws Exception {
        if (!registered(app)) throw new IOException("Add this application first");
        ProfileHistory edit = store.edit(app);
        edit.enabled = value;
        store.save(edit);
        if (!value && testApp.equals(app)) cancelTest();
        changed();
    }
    synchronized void remove(String app) throws Exception {
        if (SourceControlCatalog.supports(app)) throw new IOException("A built-in app can only be disabled");
        if (testApp.equals(app)) cancelTest();
        store.delete(app);
        reconciled.remove(app);
        ControlCalibration.reset(context, app, "", "");
        SetupChecks.clear(context, app, "");
        new ControlScanStore(context).clearResult(app);
        changed();
    }
    synchronized void restore(String app, Screen screen) throws Exception {
        ProfileHistory edit = store.edit(app);
        ProfileHistory.Slot slot = edit.screens.get(screen);
        if (slot == null || !slot.restore(version(app))) throw new IOException("No compatible previous setup");
        store.save(edit);
        changed();
    }
    synchronized Screen testScreen(String pkg) {
        return pkg.equals(testApp) && SystemClock.elapsedRealtime() < testUntil ? testing : null;
    }
    synchronized void startTest(String app, Screen screen) throws Exception {
        installedName(app);
        ProfileHistory state = details(app);
        if (state == null || !state.enabled) throw new IOException("Enable this application first");
        ProfileHistory.Slot slot = state.screens.get(screen);
        if (slot == null || !slot.request.isEmpty()) throw new IOException("Finish the current test first");
        if (slot.candidate == null && slot.active != null) {
            ProfileHistory edit = store.edit(app);
            edit.screens.get(screen).stage(slot.active);
            store.save(edit);
        }
        marking = null;
        testing = screen;
        testApp = app;
        testUntil = SystemClock.elapsedRealtime() + 300000L;
        main.removeCallbacks(expire);
        main.postDelayed(expire, 300000L);
        changed();
    }
    synchronized void cancelTest() {
        marking = null;
        testing = null;
        testApp = "";
        testUntil = 0;
        main.removeCallbacks(expire);
        changed();
    }

    synchronized void reset(String app, String screen, String role) {
        ControlCalibration.reset(context, app, screen, role);
        if (role.isEmpty() || "SHARE".equals(role)) {
            for (ShareControlPolicy.Screen known : SourceControlCatalog.screens(app))
                if (known.name().equals(screen)) new ShareControlProfiles(context).forget(app, known);
        }
        if (role.isEmpty()) SetupChecks.clear(context, app, screen);
        changed();
    }

    synchronized void mark(String app, Screen screen, ControlRequest.Step step) throws Exception {
        if (step != ControlRequest.Step.SHARE && step != ControlRequest.Step.COPY &&
            step != ControlRequest.Step.MORE && step != ControlRequest.Step.VIA)
            throw new IOException("Choose a sharing action");
        startTest(app, screen);
        marking = step;
        changed();
    }
    synchronized ControlRequest.Step marking(String app) {
        return app != null && testScreen(app) != null ? marking : null;
    }

    synchronized boolean marked(String app, ControlRequest.Step step, String id, String parent) {
        if (step == null || step != marking(app) || safeId(app, id).isEmpty()) return false;
        try {
            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(testing);
            if (!edit.enabled || slot == null || slot.candidate == null || !slot.request.isEmpty()) return false;
            ApplicationProfile p = slot.candidate;
            Flow flow = p.flow();
            ControlRoute route = flow.route;
            boolean present = false;
            if (route != ControlRoute.AUTO)
                for (ControlRequest.Step role = route.first(); role != null; role = route.next(role))
                    if (role == step) present = true;
            if (!present) route = step == ControlRequest.Step.MORE ? ControlRoute.MORE_COPY :
                step == ControlRequest.Step.VIA ? ControlRoute.SHARE_VIA_COPY : ControlRoute.SHARE_COPY;
            EnumMap<ControlRequest.Step, Selector> controls = new EnumMap<>(ControlRequest.Step.class);
            controls.putAll(flow.controls);
            controls.put(step, new Selector(id, id.equals(parent) ? "" : safeId(app, parent)));
            slot.stage(p.only(flow.observed(route, flow.resolver, flow.kind, flow.media, flow.container, controls)));
            store.save(edit);
            reset(app, testing.name(), step.name());
            marking = null;
            changed();
            return true;
        } catch (Exception badMark) {
            DiagnosticsStore.record(context, "profile.mark", "No usable sharing selector");
            return false;
        }
    }

    synchronized void unresolved(String app, String reason) {
        Screen screen = testScreen(app);
        if (screen == null || !store.contains(app)) return;
        try {
            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(screen);
            if (slot == null || !slot.request.isEmpty()) return;
            slot.failure = reason;
            store.save(edit);
            changed();
        } catch (Exception invalid) {
            DiagnosticsStore.record(context, "profile.status", "Could not save verification status");
        }
    }

    synchronized boolean bind(Choice choice, CaptureFlow session, String link, String media, String container) {
        if (choice == null) return false;
        if (!choice.test) {
            if (!recognizes(choice.profile.app)) return false;
            ProfileHistory.Slot current = details(choice.profile.app).screens.get(choice.profile.flow().screen);
            if (current == null || current.active == null || current.active.revision != choice.profile.revision)
                return false;
            pending.put(session.request.id, new CaptureFlow.Calibration(session));
            return true;
        }
        ApplicationProfile profile = choice.profile;
        Flow f = profile.flow();
        try {
            ProfileHistory edit = store.edit(profile.app);
            ProfileHistory.Slot slot = edit.screens.get(f.screen);
            if (!edit.enabled || slot == null || slot.candidate == null ||
                slot.candidate.revision != profile.revision ||
                !slot.restoring && testScreen(profile.app) != f.screen) return false;
            ControlRoute route = ControlRoute.identify(session.observed);
            if (route == ControlRoute.AUTO || f.route != ControlRoute.AUTO && route != f.route)
                return false;
            EnumMap<ControlRequest.Step, Selector> selectors = new EnumMap<>(ControlRequest.Step.class);
            for (ControlRequest.Step step : session.observed) {
                String id = safeId(profile.app, session.selectors.get(step));
                String parent = safeId(profile.app, session.parents.get(step));
                selectors.put(step, new Selector(id, parent.equals(id) ? "" : parent));
            }
            Flow observed = f.observed(route, MediaLinks.resolver(link), f.kind, safeId(profile.app, media),
                safeId(profile.app, container), selectors);
            slot.bind(profile.only(observed), session.request.id);
            store.save(edit);
            reconciled.add(profile.app);
            pending.put(session.request.id, new CaptureFlow.Calibration(session));
            return true;
        } catch (Exception invalid) {
            DiagnosticsStore.record(context, "profile.bind", "Could not persist verification");
            return false;
        }
    }

    synchronized void result(Choice choice, CaptureFlow session, boolean accepted, String reason) {
        if (choice == null) return;
        if (!accepted) pending.remove(session.request.id);
        String app = choice.profile.app;
        Screen screen = choice.profile.flow().screen;
        try {
            if (!store.contains(app)) return;
            ProfileHistory state = store.get(app);
            ProfileHistory.Slot current = state.screens.get(screen);
            if (current == null || !state.enabled) return;
            if (accepted) {
                if (choice.test && testScreen(app) == screen) cancelTest();
                return;
            }
            if (!choice.test && (!ProfileHistory.Slot.isControlFailure(reason) ||
                current.active == null || choice.profile.revision != current.active.revision)) return;
            if (choice.test && (!current.request.isEmpty() && !session.request.id.equals(current.request) ||
                current.candidate == null || choice.profile.revision != current.candidate.revision)) return;
            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(screen);
            boolean fallback = slot.failed(choice.test, reason, version(app));
            store.save(edit);
            DiagnosticsStore.trace(context, "profile.failure", "screen=" + screen +
                " reason=" + reason + " recovery=" + fallback);
            changed();
        } catch (Exception failure) {
            DiagnosticsStore.record(context, "profile.status", "Could not save verification status");
        }
    }

    static boolean permits(Context context, DownloadStore.Entry entry, StreamResolver.Result result) {
        if (entry.profileRevision == 0) return true;
        ProfileHistory current = get(context).details(entry.sourcePackage);
        if (current == null) return false;
        ProfileHistory.Slot slot = current.screens.get(Screen.valueOf(entry.captureScreen));
        if (slot == null) return false;
        ApplicationProfile profile = entry.requestId.equals(slot.request) ? slot.candidate : slot.active;
        if (profile == null || profile.revision != entry.profileRevision) return false;
        Kind type = !result.isAlbum() ? Kind.VIDEO : result.albumItems.size() > 1 ? Kind.ALBUM :
            result.albumItems.get(0).video == null ? Kind.PHOTO : Kind.VIDEO;
        return profile.flow().covers(type) && profile.flow().resolver == MediaLinks.resolver(entry.shareUrl);
    }

    static Kind kind(DownloadStore.Entry entry) {
        if (!"album".equals(entry.mediaType)) return Kind.VIDEO;
        if (entry.photos.size() != 1) return Kind.ALBUM;
        return "video".equals(entry.photos.get(0).kind) ? Kind.VIDEO : Kind.PHOTO;
    }

    private static boolean fresh(Context context, DownloadStore.Entry entry) {
        if (!"complete".equals(entry.state) || entry.finishedAt <= 0 || entry.downloadedBytes <= 0)
            return false;
        if (!"album".equals(entry.mediaType))
            return entry.width > 0 && entry.height > 0 && !SavedMedia.resolve(context,
                entry.savedUri, entry.fileName, entry.downloadedBytes).isEmpty();
        if (entry.photos.isEmpty()) return false;
        for (DownloadStore.Entry.Photo p : entry.photos)
            if (p.width <= 0 || p.height <= 0 || p.bytes <= 0 ||
                SavedMedia.resolve(context, p.savedUri, p.fileName, p.bytes).isEmpty()) return false;
        return true;
    }

    static void finished(Context context, DownloadStore.Entry entry, String failure) {
        if (entry.sourcePackage == null || entry.sourcePackage.isEmpty()) return;
        try {
            boolean saved = failure.isEmpty() && fresh(context, entry);
            ApplicationRegistry registry = get(context);
            if (entry.profileRevision != 0) registry.finish(entry, saved, failure);
            if (registry.registered(entry.sourcePackage)) {
                SetupChecks.finished(context, entry, saved, failure);
                registry.changed();
            }
        } catch (Exception error) {
            DiagnosticsStore.record(context, "profile.finish", "Profile verification needs another test");
        }
    }
    private synchronized void finish(DownloadStore.Entry entry, boolean saved, String failure) throws Exception {
        CaptureFlow.Calibration evidence = pending.remove(entry.requestId);
        String app = entry.sourcePackage;
        if (!store.contains(app)) return;
        Screen screen = Screen.valueOf(entry.captureScreen);
        ProfileHistory state = store.get(app);
        ProfileHistory.Slot now = state.screens.get(screen);
        if (now == null) return;
        boolean trial = entry.requestId.equals(now.request) && now.candidate != null &&
            entry.profileRevision == now.candidate.revision;
        long installed = version(app);
        long observed = evidence == null ? -1 : evidence.sourceVersion();
        String device = ControlCalibration.deviceScope(context);
        boolean calibrated = !trial && state.enabled && saved &&
            now.canCalibrate(entry.profileRevision, kind(entry), observed, installed);
        if (calibrated) main.post(evidence::apply);
        boolean revalidated = calibrated && now.canRevalidate(entry.profileRevision, kind(entry), observed, installed);
        if (!trial && (now.active == null || now.active.revision != entry.profileRevision ||
            !now.request.isEmpty() || now.candidate != null || saved && now.consecutive == 0 &&
            now.failure.isEmpty() && (!revalidated || now.sourceVersion == observed &&
                device.equals(now.device)))) return;
        ProfileHistory edit = store.edit(app);
        ProfileHistory.Slot slot = edit.screens.get(screen);
        if (trial) {
            boolean promoted = slot.finish(entry.requestId, kind(entry), saved && edit.enabled &&
                (observed < 0 || observed == installed), installed, System.currentTimeMillis(), device, failure);
            DiagnosticsStore.trace(context, "profile.verify", "screen=" + screen +
                " saved=" + saved + " verified=" + promoted + " revision=" + entry.profileRevision);
            Log.i("MediaDownloader", "Profile screen=" + screen + " saved=" + saved +
                " verified=" + promoted + " revision=" + entry.profileRevision + " job=" + entry.id);
        } else if (revalidated) {
            slot.revalidated(installed, device, System.currentTimeMillis());
        } else {
            slot.failure = failure;
            if (saved) slot.consecutive = 0;
        }
        store.save(edit);
        if (trial && evidence != null && slot.active != null && slot.candidate == null &&
            slot.active.revision == entry.profileRevision) main.post(evidence::apply);
        changed();
    }
}
