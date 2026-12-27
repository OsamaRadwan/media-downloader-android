package com.codex.mediadownloader;

import java.util.List;
import java.util.Set;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** Screen-level evidence, deliberately separate from per-post evidence. */
final class WorkflowDiscovery {
    final Screen family;
    final Ownership ownership;
    final String media, container, marker, structure;
    final Kind hint;
    final Set<String> visible;
    private final String legacy, unlabelled;

    /** The role path is stable when a source starts exposing resource IDs.
     * Existing s1 evidence can still match the same path with its old IDs. */
    static final class Structure {
        private final StringBuilder roles, original, noIds;
        private final String prefix;

        Structure(Screen family, String app) {
            roles = new StringBuilder(family.name());
            original = new StringBuilder(family.name());
            noIds = new StringBuilder(family.name());
            prefix = app + ":id/";
        }
        void add(CharSequence role, String resource, boolean scrolls) {
            char flag = scrolls ? 'S' : '-';
            roles.append('/').append(role).append(flag);
            original.append('/').append(role).append('/').append(resource).append(flag);
            noIds.append('/').append(role).append('/')
                .append(resource.startsWith(prefix) ? "" : resource).append(flag);
        }
        private static String digest(String version, StringBuilder path) {
            return version + Integer.toHexString(path.toString().hashCode() | 0x80000000);
        }
        String key() { return digest("s2-", roles); }
        String legacy() { return digest("s1-", original); }
        String unlabelled() { return digest("s1-", noIds); }
    }
    static final int NONE = -1, AMBIGUOUS = -2, EXCLUDED = -3;
    String issue = "";

    WorkflowDiscovery(Screen family, Ownership ownership, Kind hint, String media, String container,
                      String marker, String structure, Set<String> visible) {
        this(family, ownership, hint, media, container, marker, structure, visible, "", "");
    }

    WorkflowDiscovery(Screen family, Ownership ownership, Kind hint, String media, String container,
                      String marker, Structure shape, Set<String> visible) {
        this(family, ownership, hint, media, container, marker, shape.key(), visible,
            shape.legacy(), shape.unlabelled());
    }

    private WorkflowDiscovery(Screen family, Ownership ownership, Kind hint, String media, String container,
                              String marker, String structure, Set<String> visible,
                              String legacy, String unlabelled) {
        this.legacy = legacy;
        this.unlabelled = unlabelled;
        this.family = family;
        this.ownership = ownership;
        this.hint = hint;
        this.media = media;
        this.container = container;
        this.marker = marker;
        this.structure = structure;
        this.visible = visible;
    }

    private static final java.util.regex.Pattern TIMELINE = java.util.regex.Pattern.compile(
        "(?iu)(?:story|القصة|قصة|快拍)\\s*([\\p{Nd}]{1,2})\\s*(?:of|/|من|共)\\s*([\\p{Nd}]{1,2})");
    static boolean timeline(String value) {
        if (value == null || value.length() > 40) return false;
        java.util.regex.Matcher m = TIMELINE.matcher(value.trim());
        if (!m.matches()) return false;
        int n = number(m.group(1)), count = number(m.group(2));
        return n > 0 && n <= count && count > 1;
    }

    // Unicode decimal digits may use a UTF-16 surrogate pair.
    private static int number(String digits) {
        int value = 0;
        for (int i = 0; i < digits.length();) {
            int point = digits.codePointAt(i);
            int digit = Character.digit(point, 10);
            if (digit < 0) return -1;
            value = value * 10 + digit;
            i += Character.charCount(point);
        }
        return value;
    }

    /** A selector may have changed without the app being upgraded. A tie
     * between equally relevant profiles cannot be resolved by their order. */
    int choose(List<Flow> flows, Set<String> excluded) {
        if (excluded.contains(family.name())) return EXCLUDED;
        int best = NONE, score = 0;
        for (int i = 0; i < flows.size(); i++) {
            Flow f = flows.get(i);
            boolean denied = excluded.contains(f.id) || excluded.contains(f.screen.name());
            if (denied && !f.marker.isEmpty() && visible.contains(f.marker) &&
                (f.screen == family || f.screen == Screen.UNKNOWN)) return EXCLUDED;
            int rank = rank(f);
            if (rank <= 0 || rank < score) continue;
            best = denied || rank == score && best == EXCLUDED ? EXCLUDED : rank == score ? AMBIGUOUS : i;
            score = rank;
        }
        return best;
    }
    int rank(Flow f) {
        if (f.ownership != Ownership.AUTO && ownership != f.ownership ||
            f.screen != Screen.UNKNOWN && family != f.screen ||
            hint != Kind.AUTO && !f.covers(hint)) return 0;
        boolean markerMatches = !f.marker.isEmpty() && visible.contains(f.marker);
        if (!f.marker.isEmpty() && !markerMatches) return 0;
        // A separately marked collection must not inherit an unmarked
        // feed's local positions just because both lists use the same row ID.
        if (family == Screen.FEED && !marker.isEmpty() && f.marker.isEmpty() &&
            !f.structure.isEmpty() && f.origin != Origin.SUPPLIED) return 0;
        boolean ownerMatches = !f.container.isEmpty() && f.container.equals(container);
        boolean mediaMatches = !f.media.isEmpty() && f.media.equals(media);
        boolean shapeMatches = !f.structure.isEmpty() && (f.structure.equals(structure) ||
            f.structure.equals(legacy) || f.media.isEmpty() && f.container.isEmpty() &&
            f.structure.equals(unlabelled));
        if (!shapeMatches && !f.structure.isEmpty() && !markerMatches && !ownerMatches && !mediaMatches)
            return 0;
        return 1 + (f.screen == family ? 2 : 0) + (markerMatches ? 32 : 0) +
            (ownerMatches ? 8 : 0) + (mediaMatches ? 4 : 0) + (shapeMatches ? 16 : 0);
    }
    Flow fill(Flow supplied) {
        Definition d = supplied.edit();
        if (d.screen == Screen.UNKNOWN) d.screen = family;
        if (d.ownership == Ownership.AUTO) d.ownership = ownership;
        if (d.media.isEmpty()) d.media = media;
        if (d.container.isEmpty()) d.container = container;
        if (d.marker.isEmpty()) d.marker = marker;
        if (d.structure.isEmpty()) d.structure = structure;
        if (!supplied.declared("layout") && d.layout == Layout.LIVE && supplied.controls.isEmpty() &&
            supplied.route == ControlRoute.AUTO)
            d.layout = ownership == Ownership.ROW ? Layout.MOVING_ROW : Layout.FIXED_VIEWER;
        return d.build();
    }
    Flow newFlow(String id) {
        Definition learned = new Definition();
        learned.id = id;
        learned.screen = family;
        learned.ownership = ownership;
        learned.media = media;
        learned.container = container;
        learned.marker = marker;
        learned.structure = structure;
        learned.layout = ownership == Ownership.ROW ? Layout.MOVING_ROW :
            ownership == Ownership.VIEWER ? Layout.FIXED_VIEWER : Layout.LIVE;
        learned.origin = Origin.DISCOVERED;
        learned.revision = 1;
        return learned.build();
    }
}
