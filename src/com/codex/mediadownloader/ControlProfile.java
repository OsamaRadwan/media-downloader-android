package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.ApplicationProfile.*;

/**
 * Trusted semantic definitions layered over the same finite flows as portable
 * profiles. Pattern definitions come from the APK, never from imported JSON.
 * No Android window, node, pixel position or mutable calibration belongs here.
 */
final class ControlProfile {
    enum Mark {
        SHARE, ROW_SHARE, COUNTED_SHARE, ROW_MENU, MENU, NESTED_MENU, SHARE_IN_MENU, BLOCKED,
        STORY, POSITION, FULL_MEDIA, CLIP, PLAYER, TABS, OWNER, EXCLUDE, COUNT, PERMALINK,
        PERMALINK_ID, SECONDARY, BOTTOM_SHARE, WIDE, ACTIVE_TAB, SCROLLING_SHARE, ROW_CONTAINER,
        ROW_FOOTER, ROW_SUMMARY, ROW_LIST, ROW_HEADER, ROW_MARKER, ROW_ACTIONS, VIEWER_ROOT, VIEWER_ACTIONS,
        VIEWER_PAGER, OBSTRUCTING_LAYER, ITEM_LABEL
    }
    interface LinkPolicy { String validate(String workflow, String value); }
    interface Signals { boolean has(Mark mark); }

    static final class LayoutRule {
        final String workflow;
        final OverlayPlacement placement;
        final Flow flow;
        final List<Condition> alternatives = new ArrayList<>();
        boolean rotatingMenu;
        boolean allowMenu, allowShareVia;
        boolean textClues = true;
        LayoutRule noTextClues() { textClues = false; return this; }
        LayoutRule(String workflow, OverlayPlacement placement, Screen screen, Kind type,
                   MediaLinks.Resolver resolver, ControlRoute route) {
            this.workflow = workflow;
            this.placement = placement;
            ApplicationProfile.Definition definition = new ApplicationProfile.Definition(screen, type,
                route, resolver, screen == Screen.FEED ? Layout.MOVING_ROW : Layout.FIXED_VIEWER,
                "", "", Collections.emptyMap());
            definition.id = workflow;
            this.flow = definition.build();
        }
        LayoutRule when(Mark... present) {
            alternatives.add(new Condition(present));
            return this;
        }
        LayoutRule unless(Mark... absent) {
            Collections.addAll(alternatives.get(alternatives.size() - 1).exclude, absent);
            return this;
        }
        LayoutRule withShareVia() { allowShareVia = true; return this; }
        LayoutRule withMenu() { allowMenu = true; return this; }
        LayoutRule withRotatingMenu() { rotatingMenu = true; return this; }
        boolean matches(Signals signals) {
            for (Condition alternative : alternatives)
                if (alternative.matches(signals)) return true;
            return false;
        }
    }

    private static final class Condition {
        final Mark[] include;
        final EnumSet<Mark> exclude = EnumSet.noneOf(Mark.class);
        Condition(Mark[] include) { this.include = include.clone(); }
        boolean matches(Signals signals) {
            for (Mark test : include) if (!signals.has(test)) return false;
            for (Mark test : exclude) if (signals.has(test)) return false;
            return true;
        }
    }

    final String app, name;
    final boolean sharedRowRole;
    final int revision;
    final String feedId;
    final int scanScrolls;
    final List<LayoutRule> layouts;
    final LinkPolicy links;
    private final EnumMap<Mark, Pattern> patterns;
    private final EnumMap<Mark, List<String>> indexes;

    static final class Builder {
        private final String app, name;
        private final int revision;
        private final LinkPolicy links;
        private boolean sharedRowRole;
        private final EnumMap<Mark, Pattern> patterns = new EnumMap<>(Mark.class);
        private final EnumMap<Mark, List<String>> indexes = new EnumMap<>(Mark.class);
        private final List<LayoutRule> layouts = new ArrayList<>();
        private String feedId = "";
        private int scanScrolls;

        Builder(String app, String name, int revision, LinkPolicy links) {
            this.app = app;
            this.name = name;
            this.revision = revision;
            this.links = links;
        }
        Builder feed(String id, int limit) { feedId = id; scanScrolls = limit; return this; }
        Builder labels(Mark mark, String pattern, String... words) {
            patterns.put(mark, Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            List<String> terms = new ArrayList<>();
            Collections.addAll(terms, words);
            indexes.put(mark, Collections.unmodifiableList(terms));
            return this;
        }
        // Some profiles use the same verified Share role in both a viewer and a feed.
        Builder shareRoleInRows() { sharedRowRole = true; return this; }

        // An indexed Android view can contain virtual buttons absent from text search.
        Builder rowActions(String row, String actions) {
            String prefix = app + ":id/";
            return labels(Mark.ROW_CONTAINER, Pattern.quote(prefix + row))
                .labels(Mark.ROW_ACTIONS, Pattern.quote(prefix + actions), prefix + actions);
        }

        Builder viewerActions(String viewer, String actions) {
            String prefix = app + ":id/";
            return labels(Mark.VIEWER_ROOT, Pattern.quote(prefix + viewer), prefix + viewer)
                .labels(Mark.VIEWER_ACTIONS, Pattern.quote(prefix + actions));
        }

        Builder layout(LayoutRule layout) {
            for (LayoutRule prior : layouts)
                if (prior.workflow.equals(layout.workflow)) throw new IllegalArgumentException("Duplicate workflow");
            layouts.add(layout);
            return this;
        }
        ControlProfile build() { return new ControlProfile(this); }
    }

    private ControlProfile(Builder builder) {
        app = builder.app;
        name = builder.name;
        revision = builder.revision;
        sharedRowRole = builder.sharedRowRole;
        links = builder.links;
        layouts = Collections.unmodifiableList(new ArrayList<>(builder.layouts));
        patterns = new EnumMap<>(builder.patterns);
        indexes = new EnumMap<>(builder.indexes);
        feedId = builder.feedId;
        scanScrolls = builder.scanScrolls;
    }

    LayoutRule choose(Signals signals) {
        if (signals.has(Mark.BLOCKED)) return null;
        for (LayoutRule layout : layouts) if (layout.matches(signals)) return layout;
        return null;
    }
    LayoutRule layout(String name) {
        for (LayoutRule layout : layouts) if (layout.workflow.equals(name)) return layout;
        return null;
    }
    boolean landscape(OverlayPlacement placement) {
        for (LayoutRule layout : layouts)
            if (layout.placement == placement && layout.flow.screen == Screen.PLAYER) return true;
        return false;
    }
    boolean defines(Mark mark) { return patterns.containsKey(mark); }

    List<String> terms(Mark mark) {
        List<String> words = indexes.get(mark);
        return words == null ? Collections.emptyList() : words;
    }

    static String normalize(String text) {
        return text == null ? "" : text.replace('\u00a0', ' ').trim().toLowerCase(Locale.ROOT);
    }
    boolean matches(Mark mark, String text) {
        Pattern p = patterns.get(mark);
        return p != null && text != null && !text.isEmpty() && text.length() <= 2000 &&
            p.matcher(text.replace('\u00a0', ' ').trim()).matches();
    }
    boolean share(String description, String text) {
        return share(description, text, "");
    }
    boolean share(String description, String text, String id) {
        String label = normalize(description), secondary = normalize(text);
        if (label.isEmpty()) label = secondary;
        else if (!secondary.isEmpty() && !label.equals(secondary) &&
            !matches(Mark.SECONDARY, secondary)) return false;
        if (matches(Mark.BLOCKED, label) || matches(Mark.SHARE_IN_MENU, label)) return false;
        if (label.length() <= 142 && (matches(Mark.SHARE, label) ||
            matches(Mark.ROW_SHARE, label) || matches(Mark.COUNTED_SHARE, label))) return true;
        // Keep the profile's screen and menu rules. A new button can still
        // expose its role through the shared ID, action or caption policy.
        int role = GenericSharePolicy.buttonScore(description, text, id);
        return role > 0 && role != GenericSharePolicy.SEND;
    }
    int albumCount(String text) {
        Pattern p = patterns.get(Mark.COUNT);
        if (p == null || text == null || text.length() > 2000) return 0;
        Matcher match = p.matcher(normalize(text));
        if (!match.find()) return 0;
        for (int i = 1; i <= match.groupCount(); i++) {
            String s = match.group(i);
            if (s == null) continue;
            try {
                int n = Integer.parseInt(s);
                return n > 1 && n <= 100 ? n : 0;
            } catch (NumberFormatException invalid) { return 0; }
        }
        return 0;
    }
    /** Check only explicitly named links in the current item, never arbitrary text. */
    String selectionKey(String id, String description, String text) {
        String label = description == null ? "" : description.trim();
        if (label.length() > 4096) return "";
        Pattern p = patterns.get(Mark.PERMALINK);
        Matcher named = p == null ? null : p.matcher(label);
        String url;
        if (named != null && named.matches()) url = named.group(1);
        else if (id != null && id.startsWith(app + ":id/") &&
            matches(Mark.PERMALINK_ID, id.substring(app.length() + 4)))
            url = label.startsWith("https://") ? label : text;
        else return "";
        String key = MediaLinks.key(url);
        return key.contains(":link:") ? "" : key;
    }
}
