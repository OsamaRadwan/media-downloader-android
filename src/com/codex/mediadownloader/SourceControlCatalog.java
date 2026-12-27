package com.codex.mediadownloader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static com.codex.mediadownloader.ApplicationProfile.Screen.*;
import static com.codex.mediadownloader.ApplicationProfile.Layout.*;

/** Supported source packages and the UI workflows whose controls we can resolve. */
final class SourceControlCatalog {
    static final String TIKTOK = "com.zhiliaoapp.musically";
    static final String INSTAGRAM = "com.instagram.android";
    static final String REDNOTE = "com.xingin.xhs";

    static final String YOUTUBE = "com.google.android.youtube";
    static final String FACEBOOK = "com.facebook.katana";

    enum Adapter { PROFILE, VERTICAL_PAGER, STORY_AND_REELS, NOTE }
    enum Identity { CURRENT_ITEM, ONE_FRESH_STORY, ACCOUNT_STORY }

    /** Shipped workflow policies are trusted code. Portable documents cannot
     * elect to skip a selected-item check. */
    static final class Workflow {
        final ApplicationProfile.Flow flow;
        final Identity identity;
        final ShareControlPolicy.Screen selector;

        Workflow(ApplicationProfile.Flow flow, Identity identity, ShareControlPolicy.Screen selector) {
            this.flow = flow;
            this.identity = identity;
            this.selector = selector;
        }
    }

    static final class Source {
        final String packageName, label;
        final List<ShareControlPolicy.Screen> screens;
        final java.util.Map<String, Workflow> workflows;
        final ControlProfile profile;
        final Adapter adapter;

        Source(String app, String label, Adapter adapter, Workflow... entries) {
            this(app, label, adapter, null, Arrays.asList(entries));
        }
        Source(ControlProfile profile) {
            this(profile.app, profile.name, Adapter.PROFILE, profile, declared(profile));
        }
        private Source(String app, String name, Adapter adapter, ControlProfile profile, List<Workflow> entries) {
            this.profile = profile;
            this.adapter = adapter;
            packageName = app;
            label = name;
            java.util.Map<String, Workflow> map = new java.util.LinkedHashMap<>();
            java.util.List<ShareControlPolicy.Screen> list = new java.util.ArrayList<>();
            for (Workflow w : entries) {
                if (map.put(w.flow.id, w) != null) throw new IllegalArgumentException("Duplicate workflow");
                if (w.selector != null && !list.contains(w.selector)) list.add(w.selector);
            }
            screens = Collections.unmodifiableList(list);
            workflows = Collections.unmodifiableMap(map);
        }
        private static List<Workflow> declared(ControlProfile profile) {
            List<Workflow> entries = new java.util.ArrayList<>();
            for (ControlProfile.LayoutRule layout : profile.layouts) {
                ShareControlPolicy.Screen screen = null;
                try { screen = ShareControlPolicy.Screen.valueOf(layout.workflow); }
                catch (IllegalArgumentException custom) { /* No legacy selector required. */ }
                entries.add(new Workflow(layout.flow, Identity.CURRENT_ITEM, screen));
            }
            return entries;
        }
    }

    private static Workflow shipped(String id, ApplicationProfile.Screen family, ApplicationProfile.Layout layout,
                                    MediaLinks.Resolver resolver, ControlRoute route, Identity identity,
                                    ShareControlPolicy.Screen selector) {
        ApplicationProfile.Definition d = new ApplicationProfile.Definition(family, ApplicationProfile.Kind.AUTO,
            route, resolver, layout, "", "", Collections.emptyMap());
        d.id = id;
        return new Workflow(d.build(), identity, selector);
    }

    private static final List<Source> SOURCES = builtIns();

    private static List<Source> builtIns() {
        List<Source> sources = new java.util.ArrayList<>(Arrays.asList(
        new Source(TIKTOK, "TikTok", Adapter.VERTICAL_PAGER,
            shipped("TIKTOK_POST", FEED, MOVING_ROW, MediaLinks.Resolver.TIKTOK, ControlRoute.SHARE_COPY,
                Identity.CURRENT_ITEM, ShareControlPolicy.Screen.TIKTOK_POST),
            shipped("TIKTOK_PLAYER", PLAYER, FIXED_VIEWER, MediaLinks.Resolver.TIKTOK, ControlRoute.SHARE_COPY,
                Identity.CURRENT_ITEM, ShareControlPolicy.Screen.TIKTOK_POST),
            shipped("TIKTOK_STORY", STORY, FIXED_VIEWER, MediaLinks.Resolver.TIKTOK, ControlRoute.SHARE_COPY,
                Identity.ONE_FRESH_STORY, ShareControlPolicy.Screen.TIKTOK_STORY)),
        new Source(INSTAGRAM, "Instagram", Adapter.STORY_AND_REELS,
            shipped("INSTAGRAM_FEED", FEED, LIVE, MediaLinks.Resolver.INSTAGRAM, ControlRoute.SHARE_COPY,
                Identity.CURRENT_ITEM, ShareControlPolicy.Screen.INSTAGRAM_FEED),
            shipped("INSTAGRAM_REEL", VIEWER, FIXED_VIEWER, MediaLinks.Resolver.INSTAGRAM, ControlRoute.SHARE_COPY,
                Identity.CURRENT_ITEM, ShareControlPolicy.Screen.INSTAGRAM_REEL),
            shipped("INSTAGRAM_STORY", STORY, FIXED_VIEWER, MediaLinks.Resolver.INSTAGRAM, ControlRoute.SHARE_COPY,
                Identity.ACCOUNT_STORY, ShareControlPolicy.Screen.INSTAGRAM_STORY)),
        new Source(REDNOTE, "RedNote", Adapter.NOTE,
            note("REDNOTE_POST", VIEWER), note("REDNOTE_PHOTO", VIEWER),
            note("REDNOTE_VIDEO", VIEWER), note("REDNOTE_PLAYER", PLAYER)),
        new Source(FacebookControls.PROFILE),
        new Source(YouTubeControls.PROFILE)
        ));
        for (PublicSource provider : PublicSource.values()) sources.add(new Source(PublicControls.profile(provider)));
        return Collections.unmodifiableList(sources);
    }

    private static Workflow note(String id, ApplicationProfile.Screen family) {
        return shipped(id, family, FIXED_VIEWER, MediaLinks.Resolver.REDNOTE, ControlRoute.AUTO,
            Identity.CURRENT_ITEM, ShareControlPolicy.Screen.REDNOTE_POST);
    }

    static Adapter adapter(String app) {
        Source source = source(app);
        return source == null ? Adapter.PROFILE : source.adapter;
    }

    static Workflow workflow(String app, String id) {
        Source source = source(app);
        return source == null ? null : source.workflows.get(id);
    }

    private SourceControlCatalog() { }

    /** One registration feeds overlay eligibility and the Detection settings catalog. */
    static List<Source> sources() { return SOURCES; }

    static ControlProfile profile(String packageName) {
        Source source = source(packageName);
        return source == null ? null : source.profile;
    }

    static ControlProfile profile(ShareControlPolicy.Screen screen) {
        if (screen == null) return null;
        for (Source s : SOURCES)
            if (s.profile != null && s.screens.contains(screen)) return s.profile;
        return null;
    }

    static int feedScanLimit(String pkg) {
        ControlProfile profile = profile(pkg);
        return profile == null ? 0 : profile.scanScrolls;
    }

    static boolean landscape(String pkg, OverlayPlacement placement) {
        ControlProfile profile = profile(pkg);
        return profile != null && profile.landscape(placement);
    }

    static boolean supports(String packageName) {
        return source(packageName) != null;
    }

    /** Drafts stay in Applications and keep their saved settings, but require opt-in. */
    static boolean isDraft(String packageName) {
        return PublicSource.KWAI.packageName.equals(packageName);
    }

    static boolean supports(String packageName, ShareControlPolicy.Screen screen) {
        Source source = source(packageName);
        return source != null && source.screens.contains(screen);
    }

    static List<ShareControlPolicy.Screen> screens(String packageName) {
        Source source = source(packageName);
        return source == null ? Collections.emptyList() : source.screens;
    }

    static String label(String pkg) {
        Source source = source(pkg);
        return source == null ? pkg : source.label;
    }

    static List<String> workflows(String pkg) {
        Source source = source(pkg);
        return source == null ? Collections.emptyList() :
            Collections.unmodifiableList(new java.util.ArrayList<>(source.workflows.keySet()));
    }

    private static Source source(String packageName) {
        for (Source source : SOURCES)
            if (source.packageName.equals(packageName)) return source;
        return null;
    }
}
