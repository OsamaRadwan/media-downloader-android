package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Portable descriptions of supported media workflows. No flags, coordinates,
 * samples, action callbacks or device-specific verification in this format. */
final class ApplicationProfile {
    static final int SCHEMA = 1;
    enum Screen { VIEWER, FEED, STORY, PLAYER }
    enum Kind { AUTO, VIDEO, PHOTO, ALBUM }
    enum Layout { FIXED_VIEWER, MOVING_ROW, LIVE }
    private static final Pattern PACKAGE = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+");
    private static final Pattern RESOURCE = Pattern.compile(
        "(?:(?:[a-zA-Z][a-zA-Z0-9_]*\\.)*[a-zA-Z][a-zA-Z0-9_]*:id/)?[a-zA-Z_][a-zA-Z_0-9]{0,80}");
    static final String MISSING_RESOLVER = "Media resolver required";
    static final String UNSUPPORTED = "Unsupported workflow";
    final String app, name;
    final int revision;
    final long minVersion, maxVersion;
    final List<Flow> flows;

    static final class Selector {
        final String id, parent;
        Selector(String id, String parent) {
            this.id = id;
            this.parent = parent;
        }
    }

    static final class Flow {
        final Screen screen;
        final Kind kind;
        final ControlRoute route;
        final MediaLinks.Resolver resolver;
        final Layout layout;
        final String media, container;
        final Map<Step, Selector> controls;

        Flow(Screen screen, Kind kind, ControlRoute route, MediaLinks.Resolver resolver,
             Layout layout, String media, String container, Map<Step, Selector> controls) {
            this.screen = screen;
            this.kind = kind;
            this.route = route;
            this.resolver = resolver;
            this.layout = layout;
            this.media = media;
            this.container = container;
            EnumMap<Step, Selector> copy = new EnumMap<>(Step.class);
            copy.putAll(controls);
            this.controls = Collections.unmodifiableMap(copy);
        }
        Selector selector(Step step) {
            return controls.containsKey(step) ? controls.get(step) : new Selector("", "");
        }
        Flow observed(ControlRoute path, MediaLinks.Resolver provider, Kind type, String itemId,
                      String ownerId, Map<Step, Selector> observed) {
            return new Flow(screen, type, path, provider, layout, itemId, ownerId, observed);
        }
        boolean covers(Kind type) { return kind == Kind.AUTO || kind == type; }
        boolean fixed() { return layout == Layout.FIXED_VIEWER; }
        boolean anchored() { return layout == Layout.MOVING_ROW; }
        private String method(Step step) {
            if (step != route.first()) return "DYNAMIC";
            return fixed() ? "STATIC" : anchored() ? "ANCHORED" : "DYNAMIC";
        }
        JSONObject encode() throws JSONException {
            JSONArray actions = new JSONArray();
            if (route != ControlRoute.AUTO) {
                for (Step step = route.first(); step != null; step = route.next(step)) {
                    Step next = route.next(step);
                    Selector selector = selector(step);
                    actions.put(new JSONObject().put("role", step.name())
                        .put("resource", selector.id).put("parent", selector.parent)
                        .put("method", method(step)).put("fallback", "DYNAMIC")
                        .put("expect", next == null ? "PAYLOAD" : next.name()));
                }
            }
            return new JSONObject().put("screen", screen.name()).put("mediaType", kind.name())
                .put("route", route.name()).put("layout", layout.name())
                .put("media", media).put("container", container).put("controls", actions)
                .put("resolver", resolver == null ? "AUTO" : resolver.name())
                .put("payload", resolver == MediaLinks.Resolver.SHARED_IMAGE ? "GRANTED_IMAGE" : "HTTPS")
                .put("validation", "CURRENT_ITEM").put("recovery", "LIVE_OR_REPAIR");
        }
    }

    ApplicationProfile(String app, String name, int revision, long minVersion, long maxVersion, List<Flow> flows) {
        this.app = app;
        this.name = name;
        this.revision = revision;
        this.minVersion = minVersion;
        this.maxVersion = maxVersion;
        this.flows = Collections.unmodifiableList(new ArrayList<>(flows));
    }
    static ApplicationProfile draft(String app, String name, int revision, Screen screen, Kind kind,
                                    ControlRoute route) {
        Layout layout = screen == Screen.FEED ? Layout.MOVING_ROW : Layout.FIXED_VIEWER;
        Flow flow = new Flow(screen, kind, route, null, layout, "", "", Collections.emptyMap());
        return new ApplicationProfile(app, name, revision, 0, 0, Collections.singletonList(flow));
    }
    String id() { return "media." + app; }
    boolean compatible(long version) { return version >= minVersion && (maxVersion == 0 || version <= maxVersion); }
    ApplicationProfile only(Flow flow) {
        return new ApplicationProfile(app, name, revision, minVersion, maxVersion, Collections.singletonList(flow));
    }
    Flow flow() {
        if (flows.size() != 1) throw new IllegalStateException("Select one screen");
        return flows.get(0);
    }
    static boolean packageName(String pkg) {
        return pkg != null && pkg.length() <= 160 && PACKAGE.matcher(pkg).matches();
    }
    static boolean resource(String app, String id) {
        return id != null && (id.isEmpty() || id.length() <= 220 && RESOURCE.matcher(id).matches() &&
            (!id.contains(":") || id.startsWith(app + ":id/") || id.startsWith("android:id/")));
    }
    static String safeId(String app, String id) { return resource(app, id) ? id : ""; }

    private Set<String> capabilities() {
        Set<String> needs = new java.util.TreeSet<>();
        needs.add("ACCESSIBLE_CONTROLS");
        for (Flow f : flows) {
            needs.add(f.route.destination() ? "ANDROID_SHARE" : "COPY_LINK");
            if (f.resolver == MediaLinks.Resolver.SHARED_IMAGE) needs.add("READ_GRANT");
        }
        return needs;
    }
    JSONObject encode() throws JSONException {
        JSONArray screens = new JSONArray();
        for (Flow f : flows) screens.put(f.encode());
        return new JSONObject().put("schema", SCHEMA).put("profileId", id()).put("revision", revision)
            .put("package", app).put("name", name).put("minVersion", minVersion).put("maxVersion", maxVersion)
            .put("capabilities", new JSONArray(capabilities())).put("screens", screens);
    }

    static ApplicationProfile parse(String json) throws JSONException {
        return read(ProfileJson.read(json), false);
    }

    static ApplicationProfile read(JSONObject data, boolean local) throws JSONException {
        if (number(data, "schema") != SCHEMA) throw new JSONException("Unsupported profile version");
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
        if (rows.length() == 0 || rows.length() > Screen.values().length)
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
            return spec.observed(route, resolver, kind, media, container, controls);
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
