package com.codex.mediadownloader;

import java.util.HashSet;
import java.util.Set;

public final class PlacementScreenTest {
    private static final Set<OverlayOption> options = new HashSet<>();

    public static void main(String[] args) {
        screen("placement:0", "TikTok", OverlayPlacement.TIKTOK,
            OverlayOption.SIDE, OverlayOption.HEIGHT, OverlayOption.SIDE_GAP);
        screen("placement:1", "TikTok full-screen landscape", OverlayPlacement.TIKTOK_LANDSCAPE,
            OverlayOption.TIKTOK_LANDSCAPE_SIDE, OverlayOption.TIKTOK_LANDSCAPE_HEIGHT,
            OverlayOption.TIKTOK_LANDSCAPE_GAP);
        screen("placement:2", "Instagram feed posts", OverlayPlacement.INSTAGRAM_FEED,
            OverlayOption.INSTAGRAM_FEED_SIDE, OverlayOption.INSTAGRAM_FEED_HEIGHT,
            OverlayOption.INSTAGRAM_FEED_GAP);
        screen("placement:3", "Instagram Reels", OverlayPlacement.INSTAGRAM_REEL,
            OverlayOption.INSTAGRAM_REEL_SIDE, OverlayOption.INSTAGRAM_REEL_HEIGHT,
            OverlayOption.INSTAGRAM_REEL_GAP);
        screen("placement:4", "RedNote photo posts", OverlayPlacement.REDNOTE_PHOTO,
            OverlayOption.REDNOTE_PHOTO_SIDE, OverlayOption.REDNOTE_PHOTO_HEIGHT,
            OverlayOption.REDNOTE_PHOTO_GAP);
        screen("placement:5", "RedNote videos", OverlayPlacement.REDNOTE_VIDEO,
            OverlayOption.REDNOTE_VIDEO_SIDE, OverlayOption.REDNOTE_VIDEO_HEIGHT,
            OverlayOption.REDNOTE_VIDEO_GAP);
        screen("placement:6", "RedNote full-screen landscape", OverlayPlacement.REDNOTE_LANDSCAPE,
            OverlayOption.REDNOTE_LANDSCAPE_SIDE, OverlayOption.REDNOTE_LANDSCAPE_HEIGHT,
            OverlayOption.REDNOTE_LANDSCAPE_GAP);

        screen("placement:7", "Facebook feed posts", OverlayPlacement.FACEBOOK_FEED,
            OverlayOption.FACEBOOK_FEED_SIDE, OverlayOption.FACEBOOK_FEED_HEIGHT,
            OverlayOption.FACEBOOK_FEED_GAP);
        screen("placement:8", "Facebook Reels", OverlayPlacement.FACEBOOK_REEL,
            OverlayOption.FACEBOOK_REEL_SIDE, OverlayOption.FACEBOOK_REEL_HEIGHT,
            OverlayOption.FACEBOOK_REEL_GAP);
        screen("placement:9", "Facebook photos", OverlayPlacement.FACEBOOK_PHOTO,
            OverlayOption.FACEBOOK_PHOTO_SIDE, OverlayOption.FACEBOOK_PHOTO_HEIGHT,
            OverlayOption.FACEBOOK_PHOTO_GAP);
        screen("placement:10", "Facebook videos", OverlayPlacement.FACEBOOK_VIDEO,
            OverlayOption.FACEBOOK_VIDEO_SIDE, OverlayOption.FACEBOOK_VIDEO_HEIGHT,
            OverlayOption.FACEBOOK_VIDEO_GAP);
        screen("placement:11", "Facebook full-screen landscape", OverlayPlacement.FACEBOOK_PLAYER,
            OverlayOption.FACEBOOK_PLAYER_SIDE, OverlayOption.FACEBOOK_PLAYER_HEIGHT,
            OverlayOption.FACEBOOK_PLAYER_GAP);
        screen("placement:12", "Facebook Stories", OverlayPlacement.FACEBOOK_STORY,
            OverlayOption.FACEBOOK_STORY_SIDE, OverlayOption.FACEBOOK_STORY_HEIGHT,
            OverlayOption.FACEBOOK_STORY_GAP);
        screen("placement:13", "YouTube Shorts", OverlayPlacement.YOUTUBE_SHORTS,
            OverlayOption.YOUTUBE_SHORTS_SIDE, OverlayOption.YOUTUBE_SHORTS_HEIGHT,
            OverlayOption.YOUTUBE_SHORTS_GAP);
        screen("placement:14", "YouTube photo posts", OverlayPlacement.YOUTUBE_POST,
            OverlayOption.YOUTUBE_POST_SIDE, OverlayOption.YOUTUBE_POST_HEIGHT,
            OverlayOption.YOUTUBE_POST_GAP);
        int index = 15;
        for (PublicSource source : PublicSource.values()) {
            for (OverlayPlacement value : new OverlayPlacement[] {source.viewer, source.feed}) {
                if (value == null) continue;
                String section = "placement:" + index++;
                PlacementScreen screen = PlacementScreen.forSection(section);
                check(screen != null && (screen.label.equals(source.name) || screen.label.startsWith(source.name + " ")), "Missing " + source.name);
                screen(section, screen.label, value, OverlayOption.valueOf(value.name() + "_SIDE"),
                    OverlayOption.valueOf(value.name() + "_HEIGHT"), OverlayOption.valueOf(value.name() + "_GAP"));
            }
        }
        check(PlacementScreen.values().length == index, "Unexpected placement menu");
        check(options.size() == index * 3, "Each placement requires independent option keys");
        for (String other : new String[] {null, "placement", "placement:" + index, "placement:-1", "appearance"})
            check(PlacementScreen.forSection(other) == null, "Unexpected placement for " + other);
        check(OverlayPlacement.REGISTERED.side == OverlayOption.SIDE &&
            OverlayPlacement.REGISTERED.height == OverlayOption.HEIGHT &&
            OverlayPlacement.REGISTERED.gap == OverlayOption.SIDE_GAP, "Added apps keep the shared defaults");
        System.out.println("PlacementScreenTest passed");
    }

    private static void screen(String section, String label, OverlayPlacement expected,
                               OverlayOption side, OverlayOption height, OverlayOption gap) {
        PlacementScreen menu = PlacementScreen.forSection(section);
        check(menu != null && label.equals(menu.label), "Wrong menu for " + section);
        check(menu.placement == expected, "Wrong preview for " + label);
        check(menu.placement.side == side && menu.placement.height == height &&
            menu.placement.gap == gap, "Wrong position keys for " + label);
        check(options.add(side) && options.add(height) && options.add(gap), "Shared built-in key for " + label);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
