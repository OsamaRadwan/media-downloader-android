package com.codex.mediadownloader;

/** Visible controls that identify Instagram's opened Reel player. */
final class InstagramReelView {
    private static final String TITLE = ":id/clips_viewer_action_bar_title_container";
    private static final String PAGER = ":id/clips_viewer_view_pager";

    private InstagramReelView() { }

    static boolean isAnchorId(String id) {
        return id != null && (id.endsWith(TITLE) || id.endsWith(PAGER));
    }

    static boolean isPagerId(String id) {
        return id != null && id.endsWith(PAGER);
    }
}
