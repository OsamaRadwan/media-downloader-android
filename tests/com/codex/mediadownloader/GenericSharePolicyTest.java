package com.codex.mediadownloader;

public final class GenericSharePolicyTest {
    public static void main(String[] args) {
        check(score("Share 18", "", "feed_post_ufi_share_button", 555, 1269, 706, 1390) > 0,
            "Threads Share control");
        check(score("", "Share", "", 783, 2021, 880, 2071) > 0,
            "9GAG Share label");
        check(score("Share，17个Share", "", "com.bilibili.app.in:id/frame_share",
                846, 1089, 1050, 1234) > 0,
            "a counted Share label with a locale comma is discoverable");
        check(score("Share，17 friends", "", "", 846, 1089, 1050, 1234) == 0,
            "a non-Share counted label is not a Share action");
        check(score("", "", "", 940, 454, 1040, 534) == 0,
            "unlabeled Reddit icon cannot be inferred from bounds");
        check(score("Shared with: Private group", "", "", 150, 1192, 417, 1243) == 0,
            "Facebook privacy label is not a Share action");
        check(score("Share button. Double tap to share the post.", "", "",
                345, 1804, 489, 1914) > 0,
            "Facebook's visible post Share button is actionable");
        check(score("Share button. Double tap to share the post.", "", "",
                0, 0, 1080, 2400) == 0,
            "a full-window Share label is not an action");
        check(score("", "", "com.test:id/share_button", 930, 100, 1010, 180) > 0,
            "new app resource ID is discoverable");
        check(score("", "", "com.xingin.xhs:id/navBarShareBtn", 930, 100, 1010, 180) > 0,
            "camel-case Share resource ID is discoverable");
        check(score("Share", "", "", 0, 0, 1080, 2400) == 0,
            "full-screen container is not a control");
        check(GenericSharePolicy.actionContainsCandidate(783, 2021, 880, 2071,
            770, 2000, 900, 2100, 1080, 2400),
            "Share text inside a nearby clickable parent is actionable");
        check(!GenericSharePolicy.actionContainsCandidate(783, 2021, 880, 2071,
            0, 0, 1080, 2400, 1080, 2400),
            "a full-screen clickable container does not make decorative text actionable");
        check(!GenericSharePolicy.actionContainsCandidate(783, 2021, 880, 2071,
            0, 0, 100, 100, 1080, 2400),
            "an unrelated clickable control cannot validate a Share label");
        check(GenericSharePolicy.isCopyLinkId("com.instagram.barcelona:id/post_share_sheet_copy_link_button"),
            "Threads Link action is identified by its copy-link resource ID");
        check(!GenericSharePolicy.isCopyLinkId("com.instagram.barcelona:id/post_share_sheet_share_via_button"),
            "Share via is not a Copy link action");
        System.out.println("GenericSharePolicyTest passed");
    }

    private static int score(String description, String text, String id,
                             int left, int top, int right, int bottom) {
        return GenericSharePolicy.score(description, text, id, left, top, right, bottom,
            0, 0, 1080, 2400);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
