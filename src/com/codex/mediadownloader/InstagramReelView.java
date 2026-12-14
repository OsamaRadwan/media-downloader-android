package com.codex.mediadownloader;

/** Visible controls that identify Instagram's opened Reel player. */
final class InstagramReelView {
    private static final String TITLE = ":id/clips_viewer_action_bar_title_container";
    private static final String PAGER = ":id/clips_viewer_view_pager";

    private InstagramReelView() { }

    /** Transient observations from one visible Reel. A missing author or a
     * generic content description must not discard an independently visible
     * post ID. Never put the text itself into a layout fingerprint. */
    static final class Evidence {
        private String creator = "", caption = "", key = "";
        private boolean complexCaption;

        void creator(CharSequence raw) {
            String value = text(raw);
            if (value.isEmpty()) return;
            if (!creator.isEmpty() && !creator.equals(value)) reject();
            else creator = value;
        }

        void caption(CharSequence raw, CharSequence spoken) {
            String visible = text(raw);
            String description = text(spoken);
            String value = description.isEmpty() ? visible : description;
            if (value.isEmpty()) return;
            if (!caption.isEmpty() && !caption.equals(value)) complexCaption = true;
            else caption = value;
            collect(visible);
            if (!description.equals(visible)) collect(description);
        }

        private void collect(String value) {
            if (value.contains("://")) key = MediaLinks.mergeKeys(key, MediaLinks.selectedKey(value));
        }

        void reject() { key = MediaLinks.AMBIGUOUS; }
        String key() { return key; }

        String clue() {
            if (MediaLinks.AMBIGUOUS.equals(key)) return "";
            if (!key.isEmpty()) return key;
            if (complexCaption || creator.isEmpty() || caption.isEmpty()) return "";
            return creator + "\u001f" + caption;
        }

        boolean matches(String before) {
            if (MediaLinks.AMBIGUOUS.equals(key)) return false;
            return before.isEmpty() ? key.isEmpty() : before.equals(clue());
        }

        private static String text(CharSequence value) {
            return value == null ? "" : value.toString().trim();
        }
    }

    static boolean isAnchorId(String id) {
        return id != null && (id.endsWith(TITLE) || id.endsWith(PAGER));
    }

    static boolean isPagerId(String id) {
        return id != null && id.endsWith(PAGER);
    }
}
