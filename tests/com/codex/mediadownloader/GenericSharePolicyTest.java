package com.codex.mediadownloader;

public final class GenericSharePolicyTest {
    public static void main(String[] args) {
        // The same obfuscated ID is used for Like and Share. The spoken
        // action, including its changing metric, must carry the decision.
        for (String label : new String[]{"Share video. 127 shares", "Share video. 1 share",
                "Share photo. 0 shares", "Share post, 12,345 shares",
                "Share story. 2.1K shares", "Share this video. 1\u202f200 shares.",
                "Share reel. ١٢ shares", "Share video. 10M shares"}) {
            check(score(label, "", "pkg:id/action", 920, 1914, 1080, 2064) > 0, label);
        }
        for (String label : new String[]{"Like video. 127 likes", "Share now. 127 shares",
                "Share video. 128 comments", "Share video. 33 shares to friends", "Share with",
                "Share photo to feed", "Share video. 123 shares. Delete", "Share video. 3..4 shares",
                "Share to. 123 shares", "Share video. shares", "Share video. 33 likes"}) {
            check(score(label, "", "pkg:id/share", 920, 1914, 1080, 2064) == 0, label);
        }
        // The object is open-ended. A new noun or format should not need an APK update.
        for (String label : new String[]{"Share clip", "Share highlight", "Share this recording",
                "Share this photo collection • 81", "Share recording (1.24M)", "Share, 175",
                "SHARE THIS MOMENT · 45,017 shares", "Share post, shared 120 times",
                "Share\u00a0video\u202f—\u202f٢٣\u202fshares", "Share, 4.8K shares",
                "مشاركة هذا المقطع، ١٬٤٢٠ مشاركة", "مشاركة الصورة", "分享这条动态，17次分享",
                "Partager cette publication", "Teilen", "Paylaş"}) {
            check(score(label, "", "pkg:id/g65", 920, 1914, 1080, 2064) > 0, label);
        }
        for (String label : new String[]{"Shared clip", "Shareholder", "Share your location",
                "Share recording WITH someone", "Share reel via chat", "Share privately",
                "Share as a message", "Share now", "Share this clip · Publish",
                "Share button. Double tap to share this post now.", "Share on Facebook",
                "Share to my Story", "Share to", "Share via…", "Share settings",
                "مشاركة الفيديو مع الأصدقاء", "مشاركة الآن", "分享到朋友圈",
                "Partager avec Marie", "Like", "Delete", "Archive"}) {
            check(score(label, "", "pkg:id/share_button", 920, 1914, 1080, 2064) == 0, label);
        }
        check(score("", "１２", "pkg:id/share_button", 920, 1914, 1080, 2064) > 0,
            "the button ID can identify the action when all we hear is the total");
        check(score("", "１２", "pkg:id/g65", 920, 1914, 1080, 2064) == 0,
            "a number and a generic ID do not identify an action");
        check(score("Publish", "Share", "pkg:id/share_button", 920, 1914, 1080, 2064) == 0,
            "conflicting button and caption");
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
        // A clickable layout can contain only a decorative icon and a separate count.
        check(GenericSharePolicy.SHARE_IDS.contains("ll_share"),
            "icon-only Share layout is discoverable before the overlay is visible");
        for (String id : new String[]{"com.kwai.video:id/ll_share", "org.example.player:id/ll_share"}) {
            check(score("", "", id, 939, 1970, 1059, 2125) == GenericSharePolicy.RESOURCE,
                "the clickable Share layout supplies its own role");
            check(score("", "48", id, 939, 1970, 1059, 2125) == GenericSharePolicy.RESOURCE,
                "a changing count does not change the role");
            check(score("Send to friends", "", id, 939, 1970, 1059, 2125) == 0 &&
                score("", "Like", id, 939, 1970, 1059, 2125) == 0,
                "a conflicting action on a recycled layout takes precedence");
        }
        for (String id : new String[]{"tv_share_count", "ll_like", "ll_comment", "ll_share_to", "direct_share"})
            check(score("", "", "pkg:id/" + id, 939, 1970, 1059, 2125) == 0,
                "do not infer a target from a sibling, metric or destination");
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
