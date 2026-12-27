package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ControlRequest.Step;
import static com.codex.mediadownloader.ControlTargeting.Method;

/** Finite portable vocabulary. No code, regex, coordinates or device trust is imported. */
final class ProfileSchema {
    static final String INCOMPLETE = "Complete profile is missing a scoped screen, owner, media type or sharing step";
    static final String CONFLICT = "Conflicting workflow definitions";
    private ProfileSchema() { }

    static boolean workflowId(String value) {
        return value != null && value.matches("[a-zA-Z][a-zA-Z0-9_.-]{0,47}");
    }

    static ApplicationProfile read(JSONObject data) throws JSONException {
        if (number(data, "schema", SCHEMA) != SCHEMA)
            throw new JSONException("Unsupported profile version");
        Set<String> supplied = fields(data, "schema", "profileId", "revision", "package", "name", "minVersion", "maxVersion",
            "type", "scope", "exclude", "remove", "screens", "replace");
        String app = text(data, "package", "");
        String name = text(data, "name", "");
        if (!packageName(app) || !("media." + app).equals(text(data, "profileId", "media." + app)) ||
            name.trim().isEmpty() || name.length() > 96 ||
            name.matches("(?s).*[\\p{Cc}<>\\u202a-\\u202e\\u2066-\\u2069].*") || name.contains("://"))
            throw new JSONException("Invalid application identity");
        long low = number(data, "minVersion", 0), high = number(data, "maxVersion", 0);
        if (low < 0 || high < 0 || high != 0 && high < low) throw new JSONException("Invalid version range");
        int revision = revision(data, 1);
        Set<String> scope = keys(data, "scope"), exclude = keys(data, "exclude"), remove = keys(data, "remove");
        JSONArray rows = array(data, "screens");
        if (rows.length() > MAX_FLOWS) throw new JSONException("Too many workflows");
        Type defaultType = rows.length() == 0 && scope.isEmpty() ? Type.MINIMAL : Type.PARTIAL;
        Type declared = member(Type.class, text(data, "type", defaultType.name()));
        if (data.has("replace") && !(data.get("replace") instanceof Boolean))
            throw new JSONException("Invalid replacement flag");
        Set<String> seen = new HashSet<>();
        List<Flow> flows = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            Flow flow = screen(app, rows.getJSONObject(i), revision);
            if (!seen.add(flow.id) || remove.contains(flow.id)) throw new JSONException(CONFLICT);
            flows.add(flow);
        }
        ApplicationProfile result = new ApplicationProfile(app, name.trim(), revision, low, high,
            flows, declared, scope, exclude, remove, data.optBoolean("replace", false),
            data.has("type"), data.has("revision"), supplied);
        validateScope(result);
        return result;
    }

    static void validateScope(ApplicationProfile profile) throws JSONException {
        if (profile.type != Type.COMPLETE) return;
        if (profile.scope.isEmpty()) throw new JSONException(INCOMPLETE);
        Set<String> missing = new HashSet<>(profile.scope);
        for (Flow f : profile.flows) {
            if (!missing.contains(f.id)) continue;
            if (profile.excluded.contains(f.id) || profile.excluded.contains(f.screen.name()) ||
                !complete(f)) throw new JSONException(INCOMPLETE);
            missing.remove(f.id);
        }
        if (!missing.isEmpty()) throw new JSONException(INCOMPLETE);
    }

    static boolean complete(Flow f) {
        if (f.ownership == Ownership.AUTO || f.route == ControlRoute.AUTO || f.kinds.isEmpty() ||
            f.screen == Screen.UNKNOWN && f.marker.isEmpty() && f.media.isEmpty() && f.structure.isEmpty())
            return false;
        for (Step role = f.route.first(); role != null; role = f.route.next(role))
            if (!f.controls.containsKey(role)) return false;
        return true;
    }

    private static Flow screen(String app, JSONObject row, int parentRevision) throws JSONException {
        Definition d = new Definition();
        d.fields.addAll(fields(row, "id", "screen", "ownership", "layout", "media", "container",
            "marker", "structure", "mediaType", "mediaTypes", "route", "controls", "resolver",
            "origin", "revision"));
        d.screen = member(Screen.class, text(row, "screen", "UNKNOWN"));
        d.id = text(row, "id", d.screen == Screen.UNKNOWN ? "" : d.screen.name());
        if (!workflowId(d.id)) throw new JSONException("Invalid workflow ID");
        d.revision = revision(row, parentRevision);
        d.origin = member(Origin.class, text(row, "origin", "SUPPLIED"));
        d.media = resourceId(app, row, "media");
        d.container = resourceId(app, row, "container");
        d.marker = resourceId(app, row, "marker");
        d.structure = text(row, "structure", "");
        d.provider = text(row, "resolver", "");
        if ("AUTO".equals(d.provider)) d.provider = "";
        if (!d.provider.isEmpty() && !d.provider.matches("[A-Z][A-Z0-9_]{0,47}") ||
            !d.structure.isEmpty() && !d.structure.matches("s[0-9]-[a-f0-9]{8,32}"))
            throw new JSONException("Invalid recognition or resolver field");
        d.ownership = member(Ownership.class, text(row, "ownership", "AUTO"));
        d.layout = member(Layout.class, text(row, "layout", "LIVE"));
        d.route = member(ControlRoute.class, text(row, "route", "AUTO"));
        if (row.has("mediaType") && row.has("mediaTypes")) throw new JSONException(CONFLICT);
        if (row.has("mediaType")) {
            Kind single = member(Kind.class, text(row, "mediaType", ""));
            if (single != Kind.AUTO) d.kinds.add(single);
        }
        JSONArray kinds = array(row, "mediaTypes");
        if (kinds.length() > 3) throw new JSONException(CONFLICT);
        for (int i = 0; i < kinds.length(); i++) {
            Kind kind = member(Kind.class, string(kinds.get(i)));
            if (kind == Kind.AUTO || !d.kinds.add(kind)) throw new JSONException(CONFLICT);
        }
        JSONArray controls = array(row, "controls");
        if (controls.length() > 5) throw new JSONException(UNSUPPORTED);
        for (int i = 0; i < controls.length(); i++) control(app, d, controls.getJSONObject(i));
        Flow flow = d.build();
        validate(flow);
        return flow;
    }

    static void validate(Flow f) throws JSONException {
        if (f.ownership == Ownership.ROW && f.screen != Screen.FEED && f.screen != Screen.UNKNOWN ||
            f.ownership == Ownership.VIEWER && f.screen == Screen.FEED ||
            (f.ownership == Ownership.ROW || f.screen == Screen.FEED) && f.fixed() ||
            f.ownership == Ownership.VIEWER && f.anchored() ||
            !f.media.isEmpty() && f.media.equals(f.container))
            throw new JSONException(CONFLICT);
        if (f.resolver == MediaLinks.Resolver.SHARED_IMAGE &&
            (f.route.destination() || !f.kinds.isEmpty() && !f.kinds.contains(Kind.PHOTO)))
            throw new JSONException(UNSUPPORTED);
        for (Step role : f.controls.keySet()) {
            Selector selector = f.selector(role);
            if (f.route != ControlRoute.AUTO && !f.route.contains(role) ||
                selector.method == Method.STATIC && (!f.fixed() || f.route.first() != role) ||
                selector.method == Method.ANCHORED && (!f.anchored() || f.route.first() != role))
                throw new JSONException("Invalid workflow transition");
        }
    }

    private static void control(String app, Definition d, JSONObject data) throws JSONException {
        fields(data, "role", "resource", "parent", "alternatives", "method", "fallback", "expect");
        Step step = member(Step.class, text(data, "role", ""));
        if (step != Step.SHARE && step != Step.COPY && step != Step.MORE && step != Step.VIA &&
            step != Step.RECEIVE || d.controls.containsKey(step)) throw new JSONException(UNSUPPORTED);
        String id = resourceId(app, data, "resource"), parent = resourceId(app, data, "parent");
        List<String> alternatives = new ArrayList<>();
        JSONArray ids = array(data, "alternatives");
        if (ids.length() > 3 || !id.isEmpty() && id.equals(parent)) throw new JSONException(CONFLICT);
        for (int i = 0; i < ids.length(); i++) {
            String alt = string(ids.get(i));
            if (alt.isEmpty() || !resource(app, alt) || alt.equals(id) || alt.equals(parent) ||
                alternatives.contains(alt)) throw new JSONException(CONFLICT);
            alternatives.add(alt);
        }
        Method method = data.has("method") ? member(Method.class, text(data, "method", "")) : null;
        Step next = d.route.next(step);
        String expected = d.route == ControlRoute.AUTO ? "AUTO" : next == null ? "PAYLOAD" : next.name();
        if (!expected.equals(text(data, "expect", expected)) ||
            !"DYNAMIC".equals(text(data, "fallback", "DYNAMIC")))
            throw new JSONException("Invalid workflow transition");
        d.controls.put(step, new Selector(id, parent, alternatives, method));
    }

    static JSONObject encode(ApplicationProfile p) throws JSONException {
        JSONArray rows = new JSONArray();
        for (Flow f : p.flows) {
            JSONObject row = new JSONObject().put("id", f.id).put("screen", f.screen.name())
                .put("revision", f.revision > 0 ? f.revision : p.revision).put("origin", f.origin.name())
                .put("ownership", f.ownership.name()).put("layout", f.layout.name()).put("route", f.route.name());
            optional(row, "media", f.media);
            optional(row, "container", f.container);
            optional(row, "marker", f.marker);
            optional(row, "structure", f.structure);
            optional(row, "resolver", f.provider);
            JSONArray kinds = new JSONArray();
            for (Kind kind : f.kinds) kinds.put(kind.name());
            row.put("mediaTypes", kinds);
            JSONArray controls = new JSONArray();
            for (Step step : f.controls.keySet()) {
                Selector selector = f.selector(step);
                JSONObject action = new JSONObject().put("role", step.name());
                optional(action, "resource", selector.id);
                optional(action, "parent", selector.parent);
                if (!selector.alternatives.isEmpty()) action.put("alternatives", new JSONArray(selector.alternatives));
                if (selector.method != null || f.route != ControlRoute.AUTO)
                    action.put("method", f.method(step)).put("fallback", "DYNAMIC");
                if (f.route != ControlRoute.AUTO) {
                    Step next = f.route.next(step);
                    action.put("expect", next == null ? "PAYLOAD" : next.name());
                }
                controls.put(action);
            }
            rows.put(row.put("controls", controls));
        }
        JSONObject doc = new JSONObject().put("schema", SCHEMA).put("profileId", p.id()).put("revision", p.revision)
            .put("package", p.app).put("name", p.name).put("type", p.type.name())
            .put("minVersion", p.minVersion).put("maxVersion", p.maxVersion)
            .put("scope", new JSONArray(p.scope)).put("exclude", new JSONArray(p.excluded)).put("screens", rows);
        if (!p.remove.isEmpty()) doc.put("remove", new JSONArray(p.remove));
        if (p.replace) doc.put("replace", true);
        return doc;
    }

    private static void optional(JSONObject row, String key, String value) throws JSONException {
        if (!value.isEmpty()) row.put(key, value);
    }
    private static String resourceId(String app, JSONObject data, String field) throws JSONException {
        String id = text(data, field, "");
        if (!resource(app, id)) throw new JSONException("Invalid selector");
        return id;
    }
    private static Set<String> keys(JSONObject data, String field) throws JSONException {
        JSONArray ids = array(data, field);
        Set<String> result = new LinkedHashSet<>();
        if (ids.length() > MAX_FLOWS) throw new JSONException("Too many workflows");
        for (int i = 0; i < ids.length(); i++) {
            String id = string(ids.get(i));
            if (!workflowId(id) || !result.add(id)) throw new JSONException(CONFLICT);
        }
        return result;
    }
    private static Set<String> fields(JSONObject data, String... allowed) throws JSONException {
        List<String> valid = Arrays.asList(allowed);
        Set<String> seen = new HashSet<>();
        for (Iterator<String> it = data.keys(); it.hasNext();) {
            String key = it.next();
            if (!valid.contains(key) || data.isNull(key)) throw new JSONException("Unexpected profile field");
            seen.add(key);
        }
        return seen;
    }
    private static JSONArray array(JSONObject data, String key) throws JSONException {
        return data.has(key) ? data.getJSONArray(key) : new JSONArray();
    }
    private static String string(Object value) throws JSONException {
        if (!(value instanceof String)) throw new JSONException("Invalid text field");
        return (String) value;
    }
    private static String text(JSONObject data, String key, String fallback) throws JSONException {
        return data.has(key) ? string(data.get(key)) : fallback;
    }
    private static <E extends Enum<E>> E member(Class<E> type, String value) throws JSONException {
        try { return Enum.valueOf(type, value.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException bad) { throw new JSONException(UNSUPPORTED); }
    }
    private static long number(JSONObject data, String key, long fallback) throws JSONException {
        if (!data.has(key)) return fallback;
        Object value = data.get(key);
        if (!(value instanceof Integer) && !(value instanceof Long)) throw new JSONException("Invalid number");
        return ((Number) value).longValue();
    }
    private static int revision(JSONObject data, int fallback) throws JSONException {
        long revision = number(data, "revision", fallback);
        if (revision < 1 || revision > MAX_REVISION) throw new JSONException("Invalid revision");
        return (int) revision;
    }
}
