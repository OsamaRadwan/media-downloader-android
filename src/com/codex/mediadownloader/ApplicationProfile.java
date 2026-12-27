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
    static final int SCHEMA = 2;
    enum Screen { VIEWER, FEED, STORY, PLAYER, UNKNOWN }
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

    enum Type { MINIMAL, PARTIAL, COMPLETE }
    enum Ownership { AUTO, VIEWER, ROW }
    enum Origin { SUPPLIED, DISCOVERED, REPAIRED }
    static final int MAX_FLOWS = 24, MAX_REVISION = 1_000_000_000;
    final Type type;
    final Set<String> scope, excluded, remove;
    final boolean replace, explicitType, explicitRevision;
    final Set<String> supplied;

    /** A role is always semantic. IDs and parent/anchor IDs narrow the live search only. */
    static final class Selector {
        final String id, parent;
        final List<String> alternatives;
        final ControlTargeting.Method method;
        Selector(String id, String parent) { this(id, parent, Collections.emptyList(), null); }
        Selector(String id, String parent, List<String> alternatives, ControlTargeting.Method method) {
            this.id = id;
            this.parent = parent;
            this.alternatives = Collections.unmodifiableList(new ArrayList<>(alternatives));
            this.method = method;
        }
        List<String> ids() {
            if (id.isEmpty()) return alternatives;
            if (alternatives.isEmpty()) return Collections.singletonList(id);
            List<String> all = new ArrayList<>();
            all.add(id);
            all.addAll(alternatives);
            return all;
        }
        Selector learned(Selector observed) {
            if (observed.id.isEmpty()) return this;
            List<String> other = new ArrayList<>();
            String anchor = observed.parent.isEmpty() ? parent : observed.parent;
            if (anchor.equals(observed.id)) anchor = "";
            for (String previous : ids())
                if (!previous.equals(observed.id) && !previous.equals(anchor) && other.size() < 3)
                    other.add(previous);
            return new Selector(observed.id, anchor, other, method);
        }
    }

    /** A builder is short lived. Only copied, detached values can enter a history slot. */
    static final class Definition {
        String id = "", media = "", container = "", marker = "", structure = "", provider = "";
        Screen screen = Screen.UNKNOWN;
        final Set<Kind> kinds = java.util.EnumSet.noneOf(Kind.class);
        ControlRoute route = ControlRoute.AUTO;
        Layout layout = Layout.LIVE;
        Ownership ownership = Ownership.AUTO;
        Origin origin = Origin.SUPPLIED;
        int revision;
        final EnumMap<Step, Selector> controls = new EnumMap<>(Step.class);
        final Set<String> fields = new HashSet<>();
        Definition() { }
        Definition(Flow f) {
            id = f.id;
            media = f.media;
            container = f.container;
            marker = f.marker;
            structure = f.structure;
            provider = f.provider;
            screen = f.screen;
            kinds.addAll(f.kinds);
            route = f.route;
            layout = f.layout;
            ownership = f.ownership;
            origin = f.origin;
            revision = f.revision;
            controls.putAll(f.controls);
            fields.addAll(f.fields);
        }
        Definition(Screen screen, Kind kind, ControlRoute route, MediaLinks.Resolver resolver,
                   Layout layout, String media, String container, Map<Step, Selector> controls) {
            id = screen.name();
            this.screen = screen;
            if (kind != Kind.AUTO) kinds.add(kind);
            this.route = route;
            this.layout = layout;
            this.media = media;
            this.container = container;
            this.controls.putAll(controls);
            ownership = screen == Screen.FEED ? Ownership.ROW : Ownership.VIEWER;
            provider = resolver == null ? "" : resolver.name();
            fields.addAll(Arrays.asList("screen", "layout", "ownership", "mediaTypes", "route",
                "media", "container", "controls", "resolver"));
        }
        Flow build() { return new Flow(this); }
    }

    static final class Flow {
        final String id, media, container, marker, structure, provider;
        final Screen screen;
        final Kind kind;
        final Set<Kind> kinds;
        final ControlRoute route;
        final MediaLinks.Resolver resolver;
        final Layout layout;
        final Ownership ownership;
        final Origin origin;
        final int revision;
        final Map<Step, Selector> controls;
        private final Set<String> fields;

        Flow(Screen screen, Kind kind, ControlRoute route, MediaLinks.Resolver resolver,
             Layout layout, String media, String container, Map<Step, Selector> controls) {
            this(new Definition(screen, kind, route, resolver, layout, media, container, controls));
        }
        private Flow(Definition d) {
            id = d.id;
            screen = d.screen;
            kinds = Collections.unmodifiableSet(new java.util.LinkedHashSet<>(d.kinds));
            kind = kinds.size() == 1 ? kinds.iterator().next() : Kind.AUTO;
            route = d.route;
            provider = d.provider;
            MediaLinks.Resolver known = null;
            if (!provider.isEmpty()) {
                try { known = MediaLinks.Resolver.valueOf(provider); }
                catch (IllegalArgumentException unavailable) { /* Keep portable UI knowledge. */ }
            }
            resolver = known;
            layout = d.layout;
            ownership = d.ownership;
            media = d.media;
            container = d.container;
            marker = d.marker;
            structure = d.structure;
            origin = d.origin;
            revision = d.revision;
            controls = Collections.unmodifiableMap(new EnumMap<>(d.controls));
            fields = Collections.unmodifiableSet(new HashSet<>(d.fields));
        }
        Selector selector(Step step) {
            return controls.containsKey(step) ? controls.get(step) : new Selector("", "");
        }
        boolean declared(String key) { return fields.contains(key); }
        Definition edit() { return new Definition(this); }
        Flow observed(ControlRoute path, MediaLinks.Resolver provider, Kind type, String itemId,
                      String ownerId, Map<Step, Selector> observed) {
            Definition d = edit();
            d.route = path;
            if (provider != null) d.provider = provider.name();
            if (type != Kind.AUTO && d.kinds.isEmpty()) d.kinds.add(type);
            if (!itemId.isEmpty()) d.media = itemId;
            if (!ownerId.isEmpty()) d.container = ownerId;
            if (path != ControlRoute.AUTO) d.controls.keySet().removeIf(step -> !path.contains(step));
            for (Map.Entry<Step, Selector> entry : observed.entrySet()) {
                Step step = entry.getKey();
                if (path != ControlRoute.AUTO && !path.contains(step)) continue;
                Selector next = selector(step).learned(entry.getValue());
                if (path.first() != step && next.method != null && next.method != ControlTargeting.Method.DYNAMIC)
                    next = new Selector(next.id, next.parent, next.alternatives, ControlTargeting.Method.DYNAMIC);
                d.controls.put(step, next);
            }
            return d.build();
        }

        /** Compare detached route/locator evidence only. Layout variants
         * for the same ID (e.g. a moved toolbar) belong to ControlTargeting. */
        boolean needsRepair(Flow observed) {
            if (route != observed.route || !media.equals(observed.media) ||
                !container.equals(observed.container) || !marker.equals(observed.marker)) return true;
            for (Step role : observed.controls.keySet()) {
                Selector seen = observed.selector(role);
                Selector known = selector(role);
                if (!seen.id.isEmpty() && !known.ids().contains(seen.id)) return true;
                if (!seen.parent.isEmpty() && !known.parent.equals(seen.parent) &&
                    (seen.id.isEmpty() || known.id.equals(seen.id))) return true;
            }
            return false;
        }

        /** An omitted property in an additive update never deletes a learned one. */
        Flow merge(Flow old) {
            Definition d = edit();
            if (!fields.contains("screen")) d.screen = old.screen;
            if (!fields.contains("layout")) d.layout = old.layout;
            if (!fields.contains("ownership")) d.ownership = old.ownership;
            if (!fields.contains("resolver")) d.provider = old.provider;
            if (!fields.contains("route")) d.route = old.route;
            if (!fields.contains("media")) d.media = old.media;
            if (!fields.contains("container")) d.container = old.container;
            if (!fields.contains("marker")) d.marker = old.marker;
            if (!fields.contains("structure")) d.structure = old.structure;
            d.kinds.addAll(old.kinds);
            for (Step role : old.controls.keySet()) {
                if (d.route != ControlRoute.AUTO && !d.route.contains(role)) continue;
                Selector prior = old.selector(role);
                Selector added = controls.get(role);
                if (added == null) d.controls.put(role, prior);
                else if (added.id.isEmpty()) d.controls.put(role, new Selector(prior.id,
                    added.parent.isEmpty() ? prior.parent : added.parent,
                    added.alternatives.isEmpty() ? prior.alternatives : added.alternatives,
                    added.method == null ? prior.method : added.method));
            }
            return d.build();
        }
        boolean covers(Kind type) { return kinds.isEmpty() || kinds.contains(type); }
        /** A route may share a granted image on one post and an HTTPS link on
         * the next. Verify the current provider's own result and the media kind.
         * A portable hint from an earlier post is not a provider restriction. */
        boolean permits(Kind type, String url, String platform) {
            MediaLinks.Resolver handler = MediaLinks.resolver(url);
            return type != null && type != Kind.AUTO && covers(type) && handler != null &&
                handler.name().equalsIgnoreCase(platform) &&
                (handler != MediaLinks.Resolver.SHARED_IMAGE || type == Kind.PHOTO);
        }
        boolean fixed() { return layout == Layout.FIXED_VIEWER; }
        boolean anchored() { return layout == Layout.MOVING_ROW; }
        ControlTargeting.Method targeting(Step step) {
            if (step != route.first()) return ControlTargeting.Method.DYNAMIC;
            ControlTargeting.Method declared = selector(step).method;
            if (declared != null) return declared;
            return fixed() ? ControlTargeting.Method.STATIC :
                anchored() ? ControlTargeting.Method.ANCHORED : ControlTargeting.Method.DYNAMIC;
        }
        String method(Step step) { return targeting(step).name(); }
    }

    ApplicationProfile(String app, String name, int revision, long minVersion, long maxVersion, List<Flow> flows) {
        this(app, name, revision, minVersion, maxVersion, flows, flows.isEmpty() ? Type.MINIMAL : Type.PARTIAL,
            Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), false, false, true);
    }
    ApplicationProfile(String app, String name, int revision, long minVersion, long maxVersion,
                       List<Flow> flows, Type type, Set<String> scope, Set<String> excluded,
                       Set<String> remove, boolean replace, boolean explicitType, boolean explicitRevision) {
        this(app, name, revision, minVersion, maxVersion, flows, type, scope, excluded, remove, replace,
            explicitType, explicitRevision, java.util.Collections.emptySet());
    }
    ApplicationProfile(String app, String name, int revision, long minVersion, long maxVersion,
                       List<Flow> flows, Type type, Set<String> scope, Set<String> excluded,
                       Set<String> remove, boolean replace, boolean explicitType, boolean explicitRevision,
                       Set<String> supplied) {
        this.supplied = immutable(supplied);
        this.type = type;
        this.scope = immutable(scope);
        this.excluded = immutable(excluded);
        this.remove = immutable(remove);
        this.replace = replace;
        this.explicitType = explicitType;
        this.explicitRevision = explicitRevision;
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

    Set<String> capabilities() {
        Set<String> needs = new java.util.TreeSet<>();
        needs.add("ACCESSIBLE_CONTROLS");
        for (Flow f : flows) {
            needs.add(f.route.destination() ? "ANDROID_SHARE" : "COPY_LINK");
            if (f.resolver == MediaLinks.Resolver.SHARED_IMAGE) needs.add("READ_GRANT");
        }
        return needs;
    }

    private static Set<String> immutable(Set<String> values) {
        return Collections.unmodifiableSet(new java.util.LinkedHashSet<>(values));
    }

    static ApplicationProfile minimal(String app, String name) throws JSONException {
        return parse(new JSONObject().put("package", app).put("name", name).toString());
    }
    JSONObject encode() throws JSONException { return ProfileSchema.encode(this); }

    static ApplicationProfile parse(String json) throws JSONException {
        return read(ProfileJson.read(json), false);
    }
    static ApplicationProfile read(JSONObject data, boolean local) throws JSONException {
        if (data.has("schema") && data.optInt("schema") == 1) return LegacyProfile.read(data, local);
        return ProfileSchema.read(data);
    }
}
