package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** One app. Each screen can advance, fail or roll back without changing another. */
final class ProfileHistory {
    final String app;
    final EnumMap<Screen, Slot> screens = new EnumMap<>(Screen.class);
    boolean enabled = true;

    static final class Slot {
        ApplicationProfile active, previous, candidate;
        String request = "", failure = "", device = "";
        long verifiedAt, sourceVersion;
        int consecutive;
        boolean restoring, automatic;

        ApplicationProfile selected(boolean testing) {
            return (testing || restoring) && candidate != null ? candidate : active;
        }
        boolean working() { return active != null; }
        int nextRevision() {
            int last = active == null ? 0 : active.revision;
            if (candidate != null) last = Math.max(last, candidate.revision);
            if (previous != null) last = Math.max(last, previous.revision);
            return last + 1;
        }
        void stage(ApplicationProfile next) {
            candidate = next;
            request = failure = "";
            restoring = automatic = false;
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
            if (automatic) candidate = null;
            restoring = automatic = false;
        }
        void bind(ApplicationProfile proposed, String requestId) {
            if (candidate == null || !request.isEmpty() || requestId.isEmpty() ||
                proposed.revision != candidate.revision || !proposed.app.equals(candidate.app) ||
                proposed.flow().screen != candidate.flow().screen)
                throw new IllegalStateException("Another verification is active");
            candidate = proposed;
            request = requestId;
            failure = "";
        }
        boolean finish(String requestId, Kind kind, boolean freshFile, long version, long time,
                       String scope, String reason) {
            if (candidate == null || request.isEmpty() || !request.equals(requestId)) return false;
            request = "";
            Flow tested = candidate.flow();
            if (!freshFile || kind == Kind.AUTO || !candidate.compatible(version) ||
                !tested.covers(kind) || tested.resolver == null || tested.route == ControlRoute.AUTO) {
                failure = reason.isEmpty() ? "verification_required" : reason;
                abandonRestore();
                return false;
            }
            // Retesting a working revision must not evict the real rollback revision.
            if (active != null && active.revision != candidate.revision) previous = active;
            active = candidate.only(tested.observed(tested.route, tested.resolver, kind, tested.media,
                tested.container, tested.controls));
            candidate = null;
            revalidated(version, scope, time);
            restoring = automatic = false;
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
            return out.put("request", request).put("failure", failure).put("verified", verifiedAt)
                .put("sourceVersion", sourceVersion).put("device", device)
                .put("streak", consecutive).put("restoring", restoring).put("automatic", automatic);
        }
        private static ApplicationProfile read(JSONObject row, String key, String app, Screen screen)
                throws JSONException {
            if (!row.has(key)) return null;
            ApplicationProfile p = ApplicationProfile.read(row.getJSONObject(key), key.equals("candidate"));
            if (!app.equals(p.app) || p.flows.size() != 1 || p.flow().screen != screen)
                throw new JSONException("Conflicting local profile");
            return p;
        }
        Slot() { }
        Slot(JSONObject row, String app, Screen screen) throws JSONException {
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
        }
    }

    ProfileHistory(String app) { this.app = app; }
    static ProfileHistory load(String expected, String text) throws JSONException {
        ProfileHistory history = new ProfileHistory(expected);
        if (text.isEmpty()) return history;
        JSONObject data = new JSONObject(text);
        if (data.getInt("store") != 1 || !expected.equals(data.getString("app")))
            throw new JSONException("Invalid local record");
        history.enabled = data.getBoolean("enabled");
        JSONObject rows = data.getJSONObject("screens");
        for (Screen screen : Screen.values()) if (rows.has(screen.name()))
            history.screens.put(screen, new Slot(rows.getJSONObject(screen.name()), expected, screen));
        return history;
    }

    String encode() throws JSONException {
        JSONObject rows = new JSONObject();
        for (Screen screen : screens.keySet()) rows.put(screen.name(), screens.get(screen).encode());
        return new JSONObject().put("store", 1).put("app", app).put("enabled", enabled)
            .put("screens", rows).toString();
    }

    void stage(ApplicationProfile profile, long version, boolean imported) throws JSONException {
        if (!app.equals(profile.app) || SourceControlCatalog.supports(app))
            throw new JSONException("Application ownership conflict");
        if (!profile.compatible(version)) throw new JSONException("Incompatible application version");
        for (Flow f : profile.flows) {
            Slot slot = screens.get(f.screen);
            if (slot != null && (!slot.request.isEmpty() ||
                imported && slot.active != null && profile.revision <= slot.active.revision))
                throw new JSONException("This revision is already installed or under test");
        }
        for (Flow f : profile.flows) {
            Slot slot = screens.get(f.screen);
            if (slot == null) screens.put(f.screen, slot = new Slot());
            slot.stage(profile.only(f));
        }
    }

    ApplicationProfile portable() throws JSONException {
        List<Flow> list = new ArrayList<>();
        int revision = 0;
        long low = 0, high = 0;
        String name = "";
        for (Slot slot : screens.values()) if (slot.working()) {
            ApplicationProfile p = slot.active;
            name = p.name;
            revision = Math.max(revision, p.revision);
            low = Math.max(low, p.minVersion);
            if (high == 0 || p.maxVersion != 0 && high > p.maxVersion) high = p.maxVersion;
            list.add(p.flow());
        }
        if (list.isEmpty()) throw new JSONException("Complete a test before exporting");
        return new ApplicationProfile(app, name, revision, low, high, list);
    }
}
