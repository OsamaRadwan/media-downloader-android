package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ControlRequest.Step;

import static com.codex.mediadownloader.ApplicationProfile.*;

/** Strict reader for the original portable schema and pre-upgrade private slots. */
final class LegacyProfile {
    private LegacyProfile() { }

    static ApplicationProfile read(JSONObject data, boolean local) throws JSONException {
        if (number(data, "schema") != 1) throw new JSONException("Unsupported profile version");
        exact(data, "schema", "profileId", "revision", "package", "name", "minVersion", "maxVersion",
            "capabilities", "screens");
        String app = text(data, "package"), name = text(data, "name");
        if (!packageName(app) || !("media." + app).equals(text(data, "profileId")) ||
            name.trim().isEmpty() || name.length() > 96 ||
            name.matches("(?s).*[\\p{Cc}<>\\u202a-\\u202e\\u2066-\\u2069].*") || name.contains("://"))
            throw new JSONException("Invalid application identity");
        long version = number(data, "revision");
        long low = number(data, "minVersion"), high = number(data, "maxVersion");
        if (version <= 0 || version > 1000000000 || low < 0 || high < 0 || high != 0 && high < low)
            throw new JSONException("Invalid version range");
        JSONArray rows = data.getJSONArray("screens");
        if (rows.length() == 0 || rows.length() > 4)
            throw new JSONException("Invalid number of screens");
        List<Flow> list = new ArrayList<>();
        Set<Screen> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            Flow f = readFlow(app, rows.getJSONObject(i), local);
            if (!seen.add(f.screen)) throw new JSONException("Conflicting screen definitions");
            list.add(f);
        }
        ApplicationProfile profile = new ApplicationProfile(app, name, (int) version, low, high, list);
        JSONArray needs = data.getJSONArray("capabilities");
        Set<String> required = profile.capabilities();
        if (needs.length() != required.size()) throw new JSONException("Unsupported engine capability");
        for (int i = 0; i < needs.length(); i++)
            if (!(needs.get(i) instanceof String) || !required.remove(needs.getString(i)))
                throw new JSONException("Unsupported engine capability");
        return profile;
    }

    private static Flow readFlow(String app, JSONObject row, boolean local) throws JSONException {
        exact(row, "screen", "mediaType", "route", "layout", "media", "container", "controls", "resolver",
            "payload", "validation", "recovery");
        String resolverName = text(row, "resolver");
        MediaLinks.Resolver resolver;
        try { resolver = local && resolverName.equals("AUTO") ? null : MediaLinks.Resolver.valueOf(resolverName); }
        catch (IllegalArgumentException invalid) { throw new JSONException(MISSING_RESOLVER); }
        try {
            Screen screen = Screen.valueOf(text(row, "screen"));
            if (screen == Screen.UNKNOWN) throw new JSONException(UNSUPPORTED);
            Kind kind = Kind.valueOf(text(row, "mediaType"));
            ControlRoute route = ControlRoute.valueOf(text(row, "route"));
            Layout layout = Layout.valueOf(text(row, "layout"));
            String media = text(row, "media"), container = text(row, "container");
            boolean image = resolver == MediaLinks.Resolver.SHARED_IMAGE;
            if (!local && (route == ControlRoute.AUTO || kind == Kind.AUTO) ||
                !resource(app, media) || !resource(app, container) ||
                screen == Screen.FEED && layout == Layout.FIXED_VIEWER ||
                image && (route.destination() || kind == Kind.VIDEO || kind == Kind.ALBUM) ||
                !(image ? "GRANTED_IMAGE" : "HTTPS").equals(text(row, "payload")) ||
                !"CURRENT_ITEM".equals(text(row, "validation")) ||
                !"LIVE_OR_REPAIR".equals(text(row, "recovery"))) throw new JSONException(UNSUPPORTED);
            Map<Step, Selector> controls = new EnumMap<>(Step.class);
            Flow spec = new Flow(screen, kind, route, resolver, layout, media, container, controls);
            Step step = route == ControlRoute.AUTO ? null : route.first();
            JSONArray actions = row.getJSONArray("controls");
            for (int i = 0; i < actions.length(); i++) {
                JSONObject action = actions.getJSONObject(i);
                exact(action, "role", "resource", "parent", "method", "fallback", "expect");
                if (step == null || !step.name().equals(text(action, "role"))) throw new JSONException(UNSUPPORTED);
                Step next = route.next(step);
                if (!(next == null ? "PAYLOAD" : next.name()).equals(text(action, "expect")) ||
                    !spec.method(step).equals(text(action, "method")) ||
                    !"DYNAMIC".equals(text(action, "fallback")))
                    throw new JSONException("Invalid workflow transition");
                String id = text(action, "resource"), parent = text(action, "parent");
                if (!resource(app, id) || !resource(app, parent) ||
                    !id.isEmpty() && id.equals(parent)) throw new JSONException("Invalid control definition");
                controls.put(step, new Selector(id, parent));
                step = next;
            }
            if (step != null) throw new JSONException("Incomplete workflow");
            return new Flow(screen, kind, route, resolver, layout, media, container, controls);
        } catch (IllegalArgumentException invalid) { throw new JSONException(UNSUPPORTED); }
    }
    private static void exact(JSONObject data, String... keys) throws JSONException {
        if (data.length() != keys.length) throw new JSONException("Unexpected profile fields");
        for (String key : keys) if (!data.has(key) || data.isNull(key))
            throw new JSONException("Missing profile field");
    }
    private static String text(JSONObject data, String key) throws JSONException {
        if (!(data.get(key) instanceof String)) throw new JSONException("Invalid text field");
        return data.getString(key);
    }
    private static long number(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof Integer) && !(value instanceof Long)) throw new JSONException("Invalid number");
        return ((Number) value).longValue();
    }
}
