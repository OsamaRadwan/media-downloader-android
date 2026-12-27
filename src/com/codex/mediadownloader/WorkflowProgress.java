package com.codex.mediadownloader;

import java.util.EnumMap;
import java.util.EnumSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.Kind;
import static com.codex.mediadownloader.ControlRequest.Step;

/** One local revision. Knowledge survives a later provider failure. None of
 * these checks is portable, nor does a UI result authorize a position. */
final class WorkflowProgress {
    enum Level { NONE, OBSERVED, ACTION, PAYLOAD, VERIFIED }
    enum Phase { NONE, SCREEN, CONTROL, PAYLOAD, PROVIDER, QUEUE, TRANSFER, FILE }

    private static final class Evidence {
        Level level = Level.NONE;
        long version = -1, time;
        String device = "", resolver = "";
        Evidence() { }
        Evidence(JSONObject row) throws JSONException {
            level = Level.valueOf(row.getString("level"));
            version = row.optLong("version", -1);
            device = row.optString("device");
            time = row.optLong("time");
            resolver = row.optString("provider");
        }
        JSONObject encode() throws JSONException {
            JSONObject out = new JSONObject().put("level", level.name());
            if (!resolver.isEmpty()) out.put("provider", resolver);
            if (level == Level.VERIFIED) out.put("version", version).put("time", time).put("device", device);
            return out;
        }
    }

    private final EnumMap<Kind, Evidence> types = new EnumMap<>(Kind.class);
    final EnumSet<Step> transitions = EnumSet.noneOf(Step.class);
    Phase phase = Phase.NONE;
    String reason = "";

    WorkflowProgress() { }
    WorkflowProgress(JSONObject data) throws JSONException {
        if (data == null) return;
        for (Kind kind : Kind.values())
            if (data.has(kind.name())) types.put(kind, new Evidence(data.getJSONObject(kind.name())));
        JSONArray steps = data.getJSONArray("steps");
        for (int i = 0; i < steps.length(); i++) transitions.add(Step.valueOf(steps.getString(i)));
        phase = Phase.valueOf(data.getString("phase"));
        reason = data.optString("reason");
    }

    Level level(Kind kind) { return types.containsKey(kind) ? types.get(kind).level : Level.NONE; }
    Level highest() {
        Level best = Level.NONE;
        for (Evidence item : types.values()) if (item.level.ordinal() > best.ordinal()) best = item.level;
        return best;
    }
    boolean current(Kind kind, long version, String device) {
        Evidence item = types.get(kind);
        return item != null && item.level == Level.VERIFIED && kind != Kind.AUTO && version >= 0 &&
            item.version == version && !device.isEmpty() && device.equals(item.device);
    }
    boolean anyCurrent(long version, String device) {
        for (Kind kind : types.keySet()) if (current(kind, version, device)) return true;
        return false;
    }

    boolean observe(Kind type, Level level, Iterable<Step> completed, MediaLinks.Resolver provider) {
        if (level == Level.VERIFIED) throw new IllegalArgumentException("Require a fresh matching file");
        Evidence row = types.get(type);
        if (row == null) types.put(type, row = new Evidence());
        boolean changed = level.ordinal() > row.level.ordinal();
        if (changed) row.level = level;
        if (provider != null && level == Level.PAYLOAD && row.level != Level.VERIFIED &&
            !row.resolver.equals(provider.name())) {
            row.resolver = provider.name();
            changed = true;
        }
        for (Step step : completed) changed |= transitions.add(step);
        return changed;
    }
    void verified(Kind type, long version, String device, long time, MediaLinks.Resolver resolver) {
        if (type == Kind.AUTO) return;
        Evidence row = new Evidence();
        row.level = Level.VERIFIED;
        row.time = time;
        row.version = version;
        row.device = device;
        row.resolver = resolver == null ? "" : resolver.name();
        types.put(type, row);
        phase = Phase.FILE;
        reason = "";
    }

    void problem(String code) {
        reason = code;
        switch (code) {
            case "unidentified_media": case "ambiguous_owner": case "unavailable": case "window_changed":
                phase = Phase.SCREEN; break;
            case "resolver_required": case "unsupported_url": case "unsupported_kind": case "extraction_failed":
                phase = Phase.PROVIDER; break;
            case "transfer_failed": case "verification_required": phase = Phase.TRANSFER; break;
            case "active": case "saved": case "queue_failed": case "interrupted": phase = Phase.QUEUE; break;
            case "media_changed": case "ambiguous_payload": case "permission": phase = Phase.PAYLOAD; break;
            case "": phase = Phase.NONE; break;
            default: phase = Phase.CONTROL;
        }
    }
    JSONObject encode() throws JSONException {
        JSONArray steps = new JSONArray();
        for (Step step : transitions) steps.put(step.name());
        JSONObject out = new JSONObject().put("phase", phase.name()).put("reason", reason).put("steps", steps);
        for (Kind kind : types.keySet()) out.put(kind.name(), types.get(kind).encode());
        return out;
    }
}
