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
        final long registration, editId, version;
        final long resetEpoch = ControlCalibration.resetEpoch();
        final ControlProfile controls;
        final SourceControlCatalog.Workflow shipped;
        final ControlProfile.LayoutRule layout;

        Choice(ApplicationProfile profile, boolean test, long registration, long editId, long version) {
            this.profile = profile;
            this.registration = registration;
            this.editId = editId;
            this.version = version;
            this.test = test;
            controls = null;
            shipped = null;
            layout = null;
        }
        Choice(String app, SourceControlCatalog.Workflow definition, long generation, long installed) {
            shipped = definition;
            controls = SourceControlCatalog.profile(app);
            layout = controls == null ? null : controls.layout(definition.flow.id);
            test = false;
            registration = generation;
            editId = 0;
            version = installed;
            profile = new ApplicationProfile(app, SourceControlCatalog.label(app),
                controls == null ? 1 : controls.revision, 0, 0, Collections.singletonList(definition.flow));
        }
        String workflow() { return profile.flow().id; }
        int revision() { return shipped == null ? profile.revision : 0; }
        SourceControlCatalog.Identity identity() {
            return shipped == null ? SourceControlCatalog.Identity.CURRENT_ITEM : shipped.identity;
        }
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
    private String testing;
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
        if (!store.contains(pkg)) return SourceControlCatalog.supports(pkg) && !SourceControlCatalog.isDraft(pkg);
        return store.enabled(pkg);
    }
    synchronized boolean recognizes(String pkg) {
        if (!enabled(pkg)) return false;
        if (SourceControlCatalog.supports(pkg)) return true;
        ProfileHistory state = details(pkg);
        if (state == null || !state.enabled) return false;
        long installed = version(pkg);
        return installed >= 0 && installed >= state.minVersion &&
            (state.maxVersion == 0 || installed <= state.maxVersion);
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
        for (String screen : state.screens.keySet()) {
            ProfileHistory.Slot slot = state.screens.get(screen);
            if (slot.request.isEmpty()) continue;
            int job = DownloadStore.acceptedJob(context, slot.request);
            DownloadStore.Entry entry = job > 0 ? DownloadStore.find(context, job) : null;
            if (edit == null) edit = store.edit(state.app);
            boolean complete = state.enabled && !state.excluded(screen, state.family(screen)) &&
                (slot.boundVersion < 0 || slot.boundVersion == version(state.app)) &&
                entry != null && state.app.equals(entry.sourcePackage) &&
                screen.equals(entry.captureScreen) && slot.request.equals(entry.requestId) &&
                entry.profileRevision == slot.candidate.revision && fresh(context, entry);
            edit.screens.get(screen).finish(slot.request, complete ? kind(entry) : Kind.AUTO, complete,
                version(state.app), System.currentTimeMillis(), ControlCalibration.deviceScope(context), "interrupted");
        }
        if (edit != null) store.save(edit);
    }

    private long generation(String app) {
        if (!store.contains(app)) return 0;
        ProfileHistory state = details(app);
        return state == null ? -1 : state.generation;
    }
    synchronized Choice shipped(String app, String screen) {
        SourceControlCatalog.Workflow workflow = SourceControlCatalog.workflow(app, screen);
        if (workflow == null || !enabled(app)) throw new IllegalArgumentException("Unknown workflow");
        return new Choice(app, workflow, generation(app), version(app));
    }
    synchronized List<Choice> choices(String app) {
        if (!recognizes(app)) return Collections.emptyList();
        long installed = version(app);
        if (SourceControlCatalog.supports(app)) {
            long generation = generation(app);
            List<Choice> choices = new ArrayList<>();
            for (String id : SourceControlCatalog.workflows(app))
                choices.add(new Choice(app, SourceControlCatalog.workflow(app, id), generation, installed));
            return choices;
        }
        String testing = testScreen(app);
        ProfileHistory state = details(app);
        List<Choice> result = new ArrayList<>();
        for (String screen : state.screens.keySet()) {
            if (testing != null && !screen.equals(testing) || state.excluded(screen, state.family(screen))) continue;
            ProfileHistory.Slot slot = state.screens.get(screen);
            boolean trial = screen.equals(testing) || slot.restoring || slot.active == null;
            ApplicationProfile profile = slot.selected(trial);
            if (profile == null || !profile.compatible(installed) || trial && !slot.request.isEmpty()) continue;
            result.add(new Choice(profile, trial, state.generation, slot.editId, installed));
        }
        return result;
    }

    /** Resolve one observed owner against this app only. A new definition
     * remains provisional even when its first menu works. */
    synchronized Choice encounter(String app, WorkflowDiscovery observation, List<Choice> offered) {
        try {
            ProfileHistory state = details(app);
            if (state == null || !state.enabled || !store.contains(app) || SourceControlCatalog.supports(app))
                return null;
            List<Flow> definitions = new ArrayList<>();
            for (ProfileHistory.Slot slot : state.screens.values()) definitions.add(slot.definition().flow());
            int match = observation.choose(definitions, state.excluded);
            if (match == WorkflowDiscovery.AMBIGUOUS || match == WorkflowDiscovery.EXCLUDED) {
                observation.issue = match == WorkflowDiscovery.EXCLUDED ? "excluded" : "ambiguous_owner";
                return null;
            }
            if (match >= 0) {
                String id = definitions.get(match).id;
                for (Choice choice : offered) {
                    if (!id.equals(choice.workflow()) || !current(choice)) continue;
                    if (!choice.test) return choice;
                    ApplicationProfile profile = choice.profile;
                    return new Choice(profile.only(observation.fill(profile.flow())), true,
                        choice.registration, choice.editId, choice.version);
                }
                // Incompatible, disabled, or already waiting for this screen's
                // verification. Do not make a duplicate draft under another ID.
                return null;
            }
            if (testScreen(app) != null || state.screens.size() >= MAX_FLOWS) return null;
            String family = observation.family.name(), id = family;
            for (int i = 2; state.screens.containsKey(id); i++) id = family + "_" + i;
            if (state.excluded(id, observation.family)) {
                observation.issue = "excluded";
                return null;
            }
            ProfileHistory edit = store.edit(app);
            Flow flow = observation.newFlow(id);
            ProfileHistory.Slot slot = new ProfileHistory.Slot();
            slot.stage(new ApplicationProfile(app, state.name, 1, state.minVersion, state.maxVersion,
                Collections.singletonList(flow)));
            slot.draft.observe(observation.hint, WorkflowProgress.Level.OBSERVED, Collections.emptyList(), null);
            edit.screens.put(id, slot);
            edit.lastIssue = "";
            store.save(edit);
            changed();
            return new Choice(slot.candidate, true, state.generation, slot.editId, version(app));
        } catch (Exception failure) {
            DiagnosticsStore.record(context, "profile.discovery", "Could not store the observed screen");
            return null;
        }
    }

    synchronized void register(String app) throws Exception {
        if (registered(app)) return;
        ApplicationProfile minimal = ApplicationProfile.minimal(app, installedName(app));
        ProfileHistory state = store.edit(app);
        state.stage(minimal, version(app), false);
        store.save(state);
        changed();
    }

    synchronized boolean current(Choice choice) {
        if (choice == null || choice.resetEpoch != ControlCalibration.resetEpoch()) return false;
        String app = choice.profile.app;
        if (choice.shipped != null)
            return enabled(app) && choice.shipped == SourceControlCatalog.workflow(app, choice.workflow()) &&
                choice.registration == generation(app) && choice.version == version(app);
        if (!store.contains(app) || !enabled(app)) return false;
        ProfileHistory state = details(app);
        if (state == null || state.generation != choice.registration ||
                state.excluded(choice.workflow(), choice.profile.flow().screen)) return false;
        ProfileHistory.Slot slot = state.screens.get(choice.workflow());
        if (slot == null || slot.editId != choice.editId) return false;
        ApplicationProfile expected = choice.test ? slot.candidate : slot.active;
        return expected != null && expected.revision == choice.profile.revision &&
            (choice.version < 0 || choice.version == version(app));
    }

    synchronized void draft(String app, String screen, Kind kind, ControlRoute route) throws Exception {
        String name = installedName(app);
        ProfileHistory history = store.edit(app);
        ProfileHistory.Slot slot = history.screens.get(screen);
        int revision = slot == null ? 1 : slot.nextRevision();
        Definition draft = slot == null ? ApplicationProfile.draft(app, name, revision, history.family(screen),
            kind, route).flow().edit() : slot.definition().flow().edit();
        draft.id = screen;
        draft.revision = revision;
        draft.route = route;
        if (route != ControlRoute.AUTO) draft.controls.keySet().removeIf(step -> !route.contains(step));
        history.stage(new ApplicationProfile(app, name, revision, 0, 0,
            Collections.singletonList(draft.build())), version(app), false);
        store.save(history);
        changed();
    }
    synchronized String importProfile(String text) throws Exception {
        ApplicationProfile imported = ApplicationProfile.parse(text);
        if (context.getPackageName().equals(imported.app)) throw new JSONException("Application ownership conflict");
        ProfileHistory state = store.edit(imported.app);
        state.stage(imported, version(imported.app), true);
        store.save(state);
        changed();
        return imported.app;
    }
    synchronized String exportProfile(String app) throws Exception {
        if (SourceControlCatalog.supports(app)) throw new IOException("Built-in rules are included in the app");
        ApplicationProfile portable = store.get(app).portable();
        String json = portable.encode().toString();
        ApplicationProfile.parse(json);
        return json;
    }
    synchronized void enable(String app, boolean value) throws Exception {
        if (!registered(app)) throw new IOException("Add this application first");
        ProfileHistory edit = store.edit(app);
        if (edit.enabled != value) {
            edit.generation++;
            for (ProfileHistory.Slot slot : edit.screens.values()) slot.invalidate();
        }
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
    synchronized void restore(String app, String screen) throws Exception {
        ProfileHistory edit = store.edit(app);
        ProfileHistory.Slot slot = edit.screens.get(screen);
        if (slot == null || !slot.restore(version(app))) throw new IOException("No compatible previous setup");
        store.save(edit);
        changed();
    }
    synchronized String testScreen(String pkg) {
        return pkg.equals(testApp) && SystemClock.elapsedRealtime() < testUntil ? testing : null;
    }
    synchronized void startTest(String app, String screen) throws Exception {
        installedName(app);
        ProfileHistory state = details(app);
        if (state == null || !state.enabled) throw new IOException("Enable this application first");
        ProfileHistory.Slot slot = state.screens.get(screen);
        if (slot == null || !slot.request.isEmpty()) throw new IOException("Finish the current test first");
        if (state.excluded(screen, state.family(screen))) throw new IOException("This workflow is excluded");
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

    /** A reset invalidates in-flight evidence independently of deleting
     * local geometry. The saved definitions remain available for discovery. */
    synchronized boolean invalidate(String app, String screen) {
        if (!registered(app)) return true;
        try {
            ProfileHistory edit = store.edit(app);
            if (screen.isEmpty() || SourceControlCatalog.supports(app)) edit.generation++;
            for (String id : edit.screens.keySet())
                if (screen.isEmpty() || id.equals(screen)) edit.screens.get(id).invalidate();
            store.save(edit);
            return true;
        } catch (Exception error) {
            DiagnosticsStore.record(context, "profile.reset", "Could not invalidate workflow");
            return false;
        }
    }

    synchronized void resetAllControls() {
        // The registry is lazy. Only a screen with an outstanding handoff
        // can own a persisted test request in this process.
        Set<String> affected = new java.util.HashSet<>();
        for (CaptureFlow.Calibration sample : pending.snapshot().values()) affected.add(sample.pin.profile.app);
        for (String app : affected) invalidate(app, "");
        pending.evictAll();
        ControlCalibration.reset(context, "", "", "");
    }

    synchronized boolean reset(String app, String screen, String role) {
        if (!invalidate(app, screen)) return false;
        ControlCalibration.reset(context, app, screen, role);
        if (role.isEmpty() || "SHARE".equals(role)) {
            for (ShareControlPolicy.Screen known : SourceControlCatalog.screens(app))
                if (known.name().equals(screen)) new ShareControlProfiles(context).forget(app, known);
        }
        if (role.isEmpty()) SetupChecks.clear(context, app, screen);
        changed();
        return true;
    }

    synchronized void mark(String app, String screen, ControlRequest.Step step) throws Exception {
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
            Definition repair = flow.observed(route, flow.resolver, flow.kind, flow.media, flow.container, controls).edit();
            repair.origin = Origin.REPAIRED;
            repair.revision = slot.nextRevision();
            if (repair.revision > MAX_REVISION) return false;
            slot.stage(new ApplicationProfile(app, p.name, repair.revision, p.minVersion, p.maxVersion,
                Collections.singletonList(repair.build())));
            store.save(edit);
            ControlCalibration.reset(context, app, testing, step.name());
            marking = null;
            changed();
            return true;
        } catch (Exception badMark) {
            DiagnosticsStore.record(context, "profile.mark", "No usable sharing selector");
            return false;
        }
    }

    synchronized void unresolved(String app, String reason) {
        String screen = testScreen(app);
        if (!store.contains(app) || SourceControlCatalog.supports(app)) return;
        try {
            if (screen == null) {
                ProfileHistory current = store.get(app);
                if (reason.equals(current.lastIssue)) return;
                ProfileHistory edit = store.edit(app);
                edit.lastIssue = reason;
                store.save(edit);
                changed();
                return;
            }
            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(screen);
            if (slot == null || !slot.request.isEmpty()) return;
            slot.failure = reason;
            slot.progress(slot.candidate != null).problem(reason);
            store.save(edit);
            changed();
        } catch (Exception invalid) {
            DiagnosticsStore.record(context, "profile.status", "Could not save verification status");
        }
    }

    private static Kind observedKind(Flow f, CaptureFlow session) {
        return session.request.expectedKey.startsWith("image:") ? Kind.PHOTO : f.kind;
    }

    private static void trace(Context context, Choice choice, WorkflowProgress data) {
        String event = "source=" + choice.profile.app + " screen=" + choice.workflow() +
            " revision=" + choice.revision() + " level=" + data.highest() + " phase=" + data.phase +
            " reason=" + (data.reason.isEmpty() ? "none" : data.reason);
        DiagnosticsStore.trace(context, "profile.progress", event);
        Log.i("MediaDownloader", "Learning " + event);
    }

    /** Event driven and monotonic. A stable warm path does not write anything. */
    synchronized void transitioned(Choice choice, CaptureFlow session) {
        if (choice.shipped != null || !choice.test || !current(choice)) return;
        try {
            Flow flow = choice.profile.flow();
            ProfileHistory.Slot current = store.get(choice.profile.app).screens.get(flow.id);
            if (current.draft.transitions.containsAll(session.confirmed)) return;
            ProfileHistory edit = store.edit(choice.profile.app);
            WorkflowProgress progress = edit.screens.get(flow.id).draft;
            if (!progress.observe(observedKind(flow, session), WorkflowProgress.Level.ACTION,
                    session.confirmed, null)) return;
            progress.phase = WorkflowProgress.Phase.CONTROL;
            progress.reason = "";
            store.save(edit);
            trace(context, choice, progress);
        } catch (Exception error) {
            DiagnosticsStore.record(context, "profile.learn", "Sharing action needs revalidation");
        }
    }

    /** A queued Android intent can arrive after a screen was reset. Only a
     * live handoff may introduce a new job. Existing receipts replay first. */
    synchronized boolean allowsIntake(String requestId, String app, String screen, int revision, String link) {
        CaptureFlow.Calibration handoff = pending.get(requestId);
        if (handoff == null || handoff.request.step() != ControlRequest.Step.SUBMIT ||
            handoff.request.expired(CaptureFlow.now())) return false;
        Choice pin = handoff.pin;
        return pin.profile.app.equals(app) && pin.workflow().equals(screen) && pin.revision() == revision &&
            handoff.request.payloadKey().equals(MediaLinks.key(link)) && current(pin);
    }

    private boolean handoff(CaptureFlow session, MediaLinks.Resolver resolver) {
        return resolver != null && bind(new CaptureFlow.Calibration(session));
    }

    synchronized boolean bind(CaptureFlow.Calibration sample) {
        ControlRequest request = sample.request;
        Choice pin = sample.pin;
        if (request.step() != ControlRequest.Step.SUBMIT || request.payloadKey().isEmpty() ||
            !pin.profile.app.equals(request.source.app) || !pin.workflow().equals(request.source.screen) ||
            !current(pin) || pending.get(request.id) != null) return false;
        pending.put(request.id, sample);
        return true;
    }

    /** A provider failure preserves the UI observations. Only a verified,
     * matching fresh file can activate a discovered or repaired definition. */
    synchronized boolean confirmedPayload(Choice choice, CaptureFlow session, MediaLinks.Resolver provider,
                                          String media, String container) {
        if (!current(choice) || session.pin != choice) return false;
        if (choice.shipped != null) return handoff(session, provider);
        String app = choice.profile.app;
        Flow f = choice.profile.flow();
        try {
            ControlRoute route = ControlRoute.identify(session.observed);
            if (route == ControlRoute.AUTO) return false;
            EnumMap<ControlRequest.Step, Selector> selectors = new EnumMap<>(ControlRequest.Step.class);
            for (ControlRequest.Step step : session.observed) {
                String id = safeId(app, session.selectors.get(step));
                String parent = safeId(app, session.parents.get(step));
                selectors.put(step, new Selector(id, parent.equals(id) ? "" : parent));
            }
            String mediaId = safeId(app, media), owner = safeId(app, container);
            Flow observed = f.observed(route, provider, f.kind, mediaId,
                mediaId.equals(owner) ? "" : owner, selectors);
            ProfileHistory current = store.get(app);
            if (!choice.test && provider != null && !f.needsRepair(observed) && current.lastIssue.isEmpty())
                return handoff(session, provider);

            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(f.id);
            if (!edit.enabled || slot == null) return false;
            if (choice.test && (!slot.request.isEmpty() || slot.candidate == null ||
                slot.candidate.revision != choice.profile.revision || !slot.restoring && slot.active != null &&
                !slot.adapting && !f.id.equals(testScreen(app)))) return false;

            boolean trial = choice.test;
            ApplicationProfile update = choice.profile.only(observed);
            boolean retest = trial && slot.active != null && slot.active.revision == choice.revision();
            if (retest && f.needsRepair(observed)) {
                // Test of a working definition revealed a new variant.
                slot.candidate = null;
                trial = false;
            }
            if (!trial && slot.repair(observed)) {
                trial = true;
                update = slot.candidate;
            }
            WorkflowProgress progress = slot.progress(trial);
            progress.observe(observedKind(f, session), WorkflowProgress.Level.PAYLOAD, session.observed, provider);
            progress.phase = WorkflowProgress.Phase.PAYLOAD;
            progress.reason = "";
            if (trial) {
                if (provider == null) slot.candidate = update;
                else slot.bind(update, session.request.id, choice.version);
            }
            edit.lastIssue = "";
            store.save(edit);
            if (trial) {
                session.pin = new Choice(update, true, edit.generation, slot.editId, choice.version);
                session.revision = update.revision;
            }
            trace(context, session.pin, progress);
            reconciled.add(app);
            return handoff(session, provider);
        } catch (Exception invalid) {
            DiagnosticsStore.record(context, "profile.bind", "Could not persist verification");
            return false;
        }
    }

    synchronized void result(Choice choice, CaptureFlow session, boolean accepted, String reason) {
        if (!accepted) pending.remove(session.request.id);
        if (choice == null || choice.shipped != null || !current(choice)) return;
        String app = choice.profile.app;
        String screen = choice.profile.flow().id;
        try {
            if (!store.contains(app)) return;
            ProfileHistory state = store.get(app);
            ProfileHistory.Slot current = state.screens.get(screen);
            if (current == null || !state.enabled) return;
            if (accepted) {
                if (choice.test && screen.equals(testScreen(app))) cancelTest();
                return;
            }
            if (!choice.test && (current.active == null || choice.profile.revision != current.active.revision)) return;
            if (choice.test && (!current.request.isEmpty() && !session.request.id.equals(current.request) ||
                current.candidate == null || choice.profile.revision != current.candidate.revision)) return;
            ProfileHistory edit = store.edit(app);
            ProfileHistory.Slot slot = edit.screens.get(screen);
            boolean fallback = slot.failed(choice.test, reason, version(app));
            trace(context, choice, slot.progress(choice.test));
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
        ProfileHistory.Slot slot = current.screens.get(entry.captureScreen);
        if (slot == null) return false;
        ApplicationProfile profile = entry.requestId.equals(slot.request) ? slot.candidate : slot.active;
        if (profile == null || profile.revision != entry.profileRevision) return false;
        Kind type = !result.isAlbum() ? Kind.VIDEO : result.albumItems.size() > 1 ? Kind.ALBUM :
            result.albumItems.get(0).video == null ? Kind.PHOTO : Kind.VIDEO;
        return profile.flow().permits(type, entry.shareUrl, result.platform);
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
            get(context).finish(entry, saved, failure);
        } catch (Exception error) {
            DiagnosticsStore.record(context, "profile.finish", "Profile verification needs another test");
        }
    }
    private synchronized void finish(DownloadStore.Entry entry, boolean saved, String failure) throws Exception {
        String app = entry.sourcePackage, screen = entry.captureScreen;
        if (entry.requestId == null || entry.requestId.isEmpty() || screen == null || screen.isEmpty()) return;
        CaptureFlow.Calibration evidence = pending.remove(entry.requestId);
        Choice pin = evidence == null ? null : evidence.pin;
        if (pin != null && (!app.equals(pin.profile.app) || !screen.equals(pin.workflow()) ||
            entry.profileRevision != pin.revision() || !current(pin))) return;
        if (entry.profileRevision == 0) {
            // A retry from history is not a new control test.
            if (pin == null || pin.shipped == null) return;
        } else if (!finishProfile(entry, saved, failure, evidence)) return;
        SetupChecks.finished(context, entry, saved, failure);
        changed();
    }

    private void calibrate(CaptureFlow.Calibration sample) {
        if (sample == null || !sample.sameRevision) return;
        Choice pin = sample.pin;
        Choice promoted = pin.test ? new Choice(pin.profile, false, pin.registration, pin.editId, pin.version) : pin;
        main.post(() -> { if (current(promoted)) sample.apply(); });
    }

    private boolean finishProfile(DownloadStore.Entry entry, boolean saved, String failure,
                                  CaptureFlow.Calibration evidence) throws Exception {
        String app = entry.sourcePackage, screen = entry.captureScreen;
        if (!store.contains(app)) return false;
        ProfileHistory state = store.get(app);
        ProfileHistory.Slot now = state.screens.get(screen);
        if (now == null || !state.enabled || state.excluded(screen, state.family(screen))) return false;
        boolean trial = entry.requestId.equals(now.request) && now.candidate != null &&
            entry.profileRevision == now.candidate.revision;
        // A persisted candidate request survives process death. A warm
        // observation without its original generation cannot teach anything.
        if (evidence == null && !trial) return false;
        long installed = version(app);
        long observed = evidence == null ? now.boundVersion : evidence.pin.version;
        String device = ControlCalibration.deviceScope(context);
        boolean calibrated = !trial && saved &&
            now.canCalibrate(entry.profileRevision, kind(entry), observed, installed);
        if (calibrated) calibrate(evidence);
        boolean revalidated = calibrated && now.canRevalidate(entry.profileRevision, kind(entry), observed, installed);
        if (!trial && (now.active == null || now.active.revision != entry.profileRevision ||
            !now.request.isEmpty() || now.candidate != null)) return false;
        if (!trial && saved && now.consecutive == 0 && now.failure.isEmpty() &&
            revalidated && now.verified.current(kind(entry), installed, device)) return true;
        ProfileHistory edit = store.edit(app);
        ProfileHistory.Slot slot = edit.screens.get(screen);
        if (trial) {
            boolean promoted = slot.finish(entry.requestId, kind(entry), saved &&
                (observed < 0 || observed == installed), installed, System.currentTimeMillis(), device, failure);
            DiagnosticsStore.trace(context, "profile.verify", "screen=" + screen +
                " saved=" + saved + " verified=" + promoted + " revision=" + entry.profileRevision);
            Log.i("MediaDownloader", "Profile screen=" + screen + " saved=" + saved +
                " verified=" + promoted + " revision=" + entry.profileRevision + " job=" + entry.id);
            store.save(edit);
            if (promoted) calibrate(evidence);
            if (!promoted && saved) { changed(); return false; }
            return true;
        }
        if (revalidated) {
            long time = System.currentTimeMillis();
            slot.revalidated(installed, device, time);
            slot.verified.verified(kind(entry), installed, device, time, MediaLinks.resolver(entry.shareUrl));
        } else {
            slot.failure = failure.isEmpty() ? "verification_required" : failure;
            slot.verified.problem(slot.failure);
        }
        store.save(edit);
        return !saved || revalidated;
    }
}
