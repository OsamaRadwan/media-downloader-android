package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import static com.codex.mediadownloader.ProfileSchema.CONFLICT;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** One app. Each screen can advance, fail or roll back without changing another. */
final class ProfileHistory {
    final String app;
    final Map<String, Slot> screens = new LinkedHashMap<>();
    final Set<String> scope = new LinkedHashSet<>(), excluded = new LinkedHashSet<>();
    Type type = Type.MINIMAL;
    String name, lastIssue = "";
    int revision;
    long minVersion, maxVersion;
    long generation = java.util.UUID.randomUUID().getLeastSignificantBits();
    boolean enabled;

    static final class Slot {
        ApplicationProfile active, previous, candidate;
        String request = "", failure = "", device = "";
        long verifiedAt, sourceVersion, boundVersion = -1;
        int consecutive;
        boolean restoring, automatic, adapting;
        long editId = java.util.UUID.randomUUID().getLeastSignificantBits();
        WorkflowProgress verified = new WorkflowProgress(), draft = new WorkflowProgress(),
            preceding = new WorkflowProgress();

        WorkflowProgress progress(boolean trial) { return trial ? draft : verified; }
        void invalidate() {
            editId++;
            if (!request.isEmpty()) {
                request = "";
                draft.problem("interrupted");
                failure = "interrupted";
            }
        }

        ApplicationProfile selected(boolean testing) {
            return (testing || restoring) && candidate != null ? candidate : active;
        }
        ApplicationProfile definition() { return active != null ? active : candidate; }
        boolean working() { return active != null; }
        int nextRevision() {
            int last = active == null ? 0 : active.revision;
            if (candidate != null) last = Math.max(last, candidate.revision);
            if (previous != null) last = Math.max(last, previous.revision);
            return last + 1;
        }
        void stage(ApplicationProfile next) {
            editId++;
            candidate = next;
            draft = new WorkflowProgress();
            request = failure = "";
            restoring = automatic = adapting = false;
        }
        /** A live repair is staged only after an independently checked
         * payload. An existing user edit always takes precedence. */
        boolean repair(Flow observed) {
            if (active == null || !request.isEmpty() || restoring || candidate != null && !adapting ||
                    !active.flow().id.equals(observed.id) || !active.flow().needsRepair(observed)) return false;
            if (adapting && candidate != null && !candidate.flow().needsRepair(observed)) return true;
            int revision = nextRevision();
            if (revision > MAX_REVISION) return false;
            Definition update = observed.edit();
            restoreSourceMethod(update);
            update.origin = Origin.REPAIRED;
            update.revision = revision;
            stage(new ApplicationProfile(active.app, active.name, revision, active.minVersion, active.maxVersion,
                java.util.Collections.singletonList(update.build())));
            adapting = true;
            return true;
        }
        /** A control temporarily used inside a menu must be dynamic there.
         * On return to its original role recover only the targeting preference.
         * The new revision still needs its own live selectors and calibration. */
        private void restoreSourceMethod(Definition update) {
            Flow current = active.flow();
            ControlRequest.Step first = update.route.first();
            if (previous == null || current.origin != Origin.REPAIRED ||
                current.route.first() == first || !previous.compatible(sourceVersion)) return;
            Flow prior = previous.flow();
            Selector live = update.controls.get(first);
            if (live == null || !prior.controls.containsKey(first) || prior.route.first() != first ||
                !prior.id.equals(update.id) || prior.screen != update.screen ||
                prior.layout != update.layout || prior.ownership != update.ownership) return;
            update.controls.put(first, new Selector(live.id, live.parent, live.alternatives,
                prior.selector(first).method));
        }
        boolean restore(long version) {
            if (previous == null || !previous.compatible(version) || !request.isEmpty()) return false;
            stage(previous);
            restoring = true;
            return true;
        }
        private void abandonRestore() {
            // An automatic attempt reuses the previous verified definition.
            // Do not leave a second copy parked as an unverified user edit.
            if (automatic) {
                candidate = null;
                draft = new WorkflowProgress();
            }
            restoring = automatic = false;
        }
        void bind(ApplicationProfile proposed, String requestId) { bind(proposed, requestId, -1); }
        void bind(ApplicationProfile proposed, String requestId, long version) {
            if (candidate == null || !request.isEmpty() || requestId.isEmpty() ||
                proposed.revision != candidate.revision || !proposed.app.equals(candidate.app) ||
                !proposed.flow().id.equals(candidate.flow().id))
                throw new IllegalStateException("Another verification is active");
            candidate = proposed;
            request = requestId;
            boundVersion = version;
            failure = "";
        }
        boolean finish(String requestId, Kind kind, boolean freshFile, long version, long time,
                       String scope, String reason) {
            if (candidate == null || request.isEmpty() || !request.equals(requestId)) return false;
            request = "";
            Flow tested = candidate.flow();
            if (!freshFile || kind == Kind.AUTO || boundVersion >= 0 && boundVersion != version ||
                !candidate.compatible(version) ||
                !tested.covers(kind) || tested.resolver == null || tested.route == ControlRoute.AUTO) {
                failure = reason.isEmpty() ? "verification_required" : reason;
                draft.problem(failure);
                abandonRestore();
                return false;
            }
            // Retesting a working revision must not evict the real rollback revision.
            if (active != null && active.revision != candidate.revision) {
                previous = active;
                preceding = verified;
            }
            if (active == null || active.revision != candidate.revision) verified = draft;
            verified.verified(kind, version, scope, time, tested.resolver);
            active = candidate;
            candidate = null;
            draft = new WorkflowProgress();
            revalidated(version, scope, time);
            restoring = automatic = adapting = false;
            return true;
        }
        boolean canRevalidate(int revision, Kind type, long observed, long installed) {
            return candidate == null && canCalibrate(revision, type, observed, installed);
        }
        boolean canCalibrate(int revision, Kind type, long observed, long installed) {
            // Each revision has its own targeting cache. A draft may never
            // absorb an active revision's success or alter its selector.
            return active != null && active.revision == revision && !restoring && request.isEmpty() &&
                (candidate == null || candidate.revision != revision) &&
                observed >= 0 && observed == installed && active.compatible(installed) &&
                type != Kind.AUTO && active.flow().covers(type);
        }
        void revalidated(long version, String scope, long time) {
            sourceVersion = version;
            device = scope;
            verifiedAt = time;
            failure = "";
            consecutive = 0;
        }
        boolean failed(boolean test, String code, long version) {
            failure = code;
            progress(test).problem(code);
            if (test || active == null) {
                request = "";
                abandonRestore();
                return false;
            }
            if (!isControlFailure(code) || consecutive >= 2) return false;
            consecutive++;
            if (consecutive != 2 || candidate != null || !restore(version)) return false;
            automatic = true;
            return true;
        }
        static boolean isControlFailure(String code) {
            return "missing_control".equals(code) || "missing_menu_control".equals(code) ||
                "action_failed".equals(code) || "timeout".equals(code) ||
                "changed_before_action".equals(code);
        }

        JSONObject encode() throws JSONException {
            JSONObject out = new JSONObject();
            if (active != null) out.put("active", active.encode());
            if (previous != null) out.put("previous", previous.encode());
            if (candidate != null) out.put("candidate", candidate.encode());
            out.put("editId", editId).put("boundVersion", boundVersion).put("activeProgress", verified.encode())
                .put("candidateProgress", draft.encode()).put("previousProgress", preceding.encode());
            return out.put("request", request).put("failure", failure).put("verified", verifiedAt)
                .put("sourceVersion", sourceVersion).put("device", device)
                .put("streak", consecutive).put("restoring", restoring).put("automatic", automatic)
                .put("adapting", adapting);
        }
        private static ApplicationProfile read(JSONObject row, String key, String app, String screen)
                throws JSONException {
            if (!row.has(key)) return null;
            ApplicationProfile p = ApplicationProfile.read(row.getJSONObject(key), key.equals("candidate"));
            if (!app.equals(p.app) || p.flows.size() != 1 || !screen.equals(p.flow().id))
                throw new JSONException("Conflicting local profile");
            return p;
        }
        Slot() { }
        Slot(JSONObject row, String app, String screen) throws JSONException {
            active = read(row, "active", app, screen);
            previous = read(row, "previous", app, screen);
            candidate = read(row, "candidate", app, screen);
            request = row.optString("request", "");
            failure = row.optString("failure", "");
            device = row.optString("device", "");
            verifiedAt = row.optLong("verified");
            sourceVersion = row.optLong("sourceVersion");
            consecutive = row.optInt("streak");
            restoring = row.optBoolean("restoring");
            automatic = restoring && row.optBoolean("automatic");
            adapting = !restoring && candidate != null && row.optBoolean("adapting");
            editId = row.optLong("editId", editId);
            boundVersion = row.optLong("boundVersion", -1);
            verified = new WorkflowProgress(row.optJSONObject("activeProgress"));
            draft = new WorkflowProgress(row.optJSONObject("candidateProgress"));
            preceding = new WorkflowProgress(row.optJSONObject("previousProgress"));
            if (!row.has("activeProgress") && active != null && verifiedAt > 0)
                verified.verified(active.flow().kind, sourceVersion, device, verifiedAt, active.flow().resolver);
        }
    }

    ProfileHistory(String app) {
        this.app = app;
        this.name = app;
        enabled = !SourceControlCatalog.isDraft(app);
    }

    boolean excluded(String id, Screen family) {
        return excluded.contains(id) || excluded.contains(family.name());
    }
    Screen family(String id) {
        Slot slot = screens.get(id);
        if (slot != null) return slot.definition().flow().screen;
        try { return Screen.valueOf(id); }
        catch (IllegalArgumentException unknown) { return Screen.UNKNOWN; }
    }
    static ProfileHistory load(String expected, String text) throws JSONException {
        ProfileHistory history = new ProfileHistory(expected);
        if (text.isEmpty()) return history;
        JSONObject data = new JSONObject(text);
        int format = data.getInt("store");
        if ((format != 1 && format != 2) || !expected.equals(data.getString("app")))
            throw new JSONException("Invalid local record");
        history.enabled = data.getBoolean("enabled");
        JSONObject rows = data.getJSONObject("screens");
        if (rows.length() > MAX_FLOWS) throw new JSONException("Too many workflows");
        for (java.util.Iterator<String> it = rows.keys(); it.hasNext();) {
            String id = it.next();
            if (!ProfileSchema.workflowId(id) || format == 1 &&
                !Arrays.asList("VIEWER", "FEED", "STORY", "PLAYER").contains(id))
                throw new JSONException("Invalid local workflow");
            Slot slot = new Slot(rows.getJSONObject(id), expected, id);
            if (slot.definition() == null || slot.restoring && slot.candidate == null ||
                !slot.request.isEmpty() && slot.candidate == null) throw new JSONException("Invalid local slot");
            history.screens.put(id, slot);
            if (format == 1) {
                history.name = slot.definition().name;
                history.revision = Math.max(history.revision, slot.nextRevision() - 1);
                history.type = Type.PARTIAL;
            }
        }
        if (format == 2) {
            ApplicationProfile identity = ProfileSchema.read(data.getJSONObject("identity"));
            if (!expected.equals(identity.app) || !identity.flows.isEmpty()) throw new JSONException(CONFLICT);
            history.name = identity.name;
            history.revision = identity.revision;
            history.minVersion = identity.minVersion;
            history.maxVersion = identity.maxVersion;
            history.excluded.addAll(identity.excluded);
            history.lastIssue = data.optString("issue", "");
            history.type = Type.valueOf(data.getString("type"));
            history.scope.addAll(identity.scope);
            history.generation = data.optLong("generation", history.generation);
        }
        return history;
    }

    String encode() throws JSONException {
        JSONObject rows = new JSONObject();
        for (String id : screens.keySet()) rows.put(id, screens.get(id).encode());
        // The declaration belongs to the whole record. Its definitions live in
        // slots, so the empty identity header makes no completeness claim.
        ApplicationProfile identity = new ApplicationProfile(app, name, Math.max(1, revision), minVersion,
            maxVersion, Collections.emptyList(), Type.MINIMAL, scope, excluded, Collections.emptySet(),
            false, true, true);
        return new JSONObject().put("store", 2).put("app", app).put("enabled", enabled)
            .put("identity", identity.encode()).put("type", type.name()).put("generation", generation)
            .put("issue", lastIssue).put("screens", rows).toString();
    }

    /** Validate the entire import before replacing even one slot. An absent
     * installed package can keep a definition, but it cannot run. */
    void stage(ApplicationProfile profile, long version, boolean imported) throws JSONException {
        if (!app.equals(profile.app) || SourceControlCatalog.supports(app))
            throw new JSONException("Application ownership conflict");
        long low = revision > 0 && !profile.supplied.contains("minVersion") ? minVersion : profile.minVersion;
        long high = revision > 0 && !profile.supplied.contains("maxVersion") ? maxVersion : profile.maxVersion;
        if (high != 0 && high < low || version >= 0 && (version < low || high != 0 && version > high))
            throw new JSONException("Incompatible application version");
        Map<String, ApplicationProfile> proposed = new LinkedHashMap<>();
        Set<String> after = new LinkedHashSet<>(screens.keySet());
        for (String id : profile.remove) {
            Slot slot = screens.get(id);
            if (slot == null || !slot.request.isEmpty()) throw new JSONException(CONFLICT);
            after.remove(id);
        }
        for (Flow f : profile.flows) {
            Slot slot = screens.get(f.id);
            int next = profile.explicitRevision ? profile.revision : slot == null ? 1 : slot.nextRevision();
            if (next > MAX_REVISION || slot != null && (!slot.request.isEmpty() ||
                imported && (slot.active != null && next <= slot.active.revision ||
                slot.candidate != null && next <= slot.candidate.revision)))
                throw new JSONException("This revision is already installed or under test");
            Flow definition = slot != null && imported && !profile.replace ? f.merge(slot.definition().flow()) : f;
            Definition d = definition.edit();
            d.revision = next;
            definition = d.build();
            ProfileSchema.validate(definition);
            proposed.put(f.id, new ApplicationProfile(app, profile.name, next, low, high,
                Collections.singletonList(definition)));
            after.add(f.id);
        }
        if (after.size() > MAX_FLOWS) throw new JSONException("Too many workflows");
        Set<String> nextExcluded = new LinkedHashSet<>();
        if (!profile.replace || !profile.supplied.contains("exclude")) nextExcluded.addAll(excluded);
        nextExcluded.addAll(profile.excluded);
        if (nextExcluded.size() > MAX_FLOWS) throw new JSONException("Too many exclusions");
        Type nextType = revision == 0 || imported && profile.explicitType ? profile.type : type;
        Set<String> nextScope = new LinkedHashSet<>(revision > 0 && !profile.supplied.contains("scope") ?
            scope : profile.scope);
        if (nextType == Type.COMPLETE) {
            List<Flow> combined = new ArrayList<>();
            for (String id : after)
                combined.add((proposed.containsKey(id) ? proposed.get(id) : screens.get(id).definition()).flow());
            ProfileSchema.validateScope(new ApplicationProfile(app, profile.name, profile.revision,
                profile.minVersion, profile.maxVersion, combined, nextType, nextScope, nextExcluded,
                Collections.emptySet(), false, true, true));
        }
        for (String id : profile.remove) screens.remove(id);
        for (Map.Entry<String, ApplicationProfile> entry : proposed.entrySet()) {
            Slot slot = screens.get(entry.getKey());
            if (slot == null) screens.put(entry.getKey(), slot = new Slot());
            slot.stage(entry.getValue());
        }
        // A change to one slot must not strand a different screen's
        // accepted request. Invalidate only the affected compatibility scopes.
        for (Map.Entry<String, Slot> entry : screens.entrySet()) {
            String id = entry.getKey();
            Screen family = family(id);
            boolean denied = nextExcluded.contains(id) || nextExcluded.contains(family.name());
            if (low != minVersion || high != maxVersion || denied != excluded(id, family))
                entry.getValue().invalidate();
        }
        type = nextType;
        scope.clear();
        scope.addAll(nextScope);
        excluded.clear();
        excluded.addAll(nextExcluded);
        name = profile.name;
        revision = Math.max(revision, profile.revision);
        minVersion = low;
        maxVersion = high;
    }

    ApplicationProfile portable() throws JSONException { return portable(false); }
    ApplicationProfile portable(boolean proposed) throws JSONException {
        List<Flow> list = new ArrayList<>();
        int portableRevision = 0;
        long low = minVersion, high = maxVersion;
        for (Slot slot : screens.values()) {
            ApplicationProfile p = proposed && slot.candidate != null ? slot.candidate : slot.definition();
            portableRevision = Math.max(portableRevision, p.revision);
            low = Math.max(low, p.minVersion);
            if (high == 0 || p.maxVersion != 0 && high > p.maxVersion) high = p.maxVersion;
            Flow flow = p.flow();
            if (flow.kinds.isEmpty() && p == slot.active) {
                Definition exported = flow.edit();
                for (Kind type : Kind.values())
                    if (type != Kind.AUTO && slot.verified.level(type) == WorkflowProgress.Level.VERIFIED)
                        exported.kinds.add(type);
                flow = exported.build();
            }
            list.add(flow);
        }
        ApplicationProfile result = new ApplicationProfile(app, name,
            portableRevision == 0 ? Math.max(1, revision) : portableRevision, low, high,
            list, type, scope, excluded, Collections.emptySet(), false, true, true);
        ProfileSchema.validateScope(result);
        return result;
    }
}
