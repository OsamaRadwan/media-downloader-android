package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlRequest.Step;
import java.util.Arrays;

public final class ControlNamesTest {
    public static void main(String[] args) {
        for (String value : new String[]{"Share", "مشاركة", "分享", "Share video", "Send post. Example"})
            check(ControlNames.matches(Step.SHARE, "", value, "", false), value);
        for (String value : new String[]{"copy link", "نسخ الرابط", "复制链接"})
            check(ControlNames.matches(Step.COPY, "", "", value, false), value);
        String channel = "org.example.player:id/ll_channel_copy_link";
        check(ControlNames.copyChannelCaption(channel, "Copylink and share") &&
            ControlNames.copyChannelCaption(channel, "نسخ الرابط"), "copy channel requires a live copy caption");
        for (String other : new String[]{"", "Send to friends", "Copylink and share to chat", "Archive"})
            check(!ControlNames.copyChannelCaption(channel, other), "reject changed tile: " + other);
        check(!ControlNames.copyChannelCaption("pkg:id/ll_channel_facebook", "Copylink and share") &&
            !ControlNames.copyChannelCaption("pkg:id/ll_channel_copy_link_to", "Copylink and share") &&
            !ControlNames.matches(Step.COPY, channel, "", "", false) &&
            !ControlNames.matches(Step.COPY, "", "", "Copylink and share", true),
            "neither a channel ID nor an ambiguous destination caption alone means copy");
        String key = ControlNames.copyInGroup("pkg:id/menu", "", "Copy link");
        check(!key.isEmpty() && key.equals(ControlNames.copyInGroup("pkg:id/menu", "Copy link", "")),
            "one known panel and label");
        check(!key.equals(ControlNames.copyInGroup("pkg:id/menu", "", "Copy URL")) &&
            !key.equals(ControlNames.copyInGroup("pkg:id/other", "", "Copy link")), "same panel and label required");
        check(!ControlNames.copyInGroup("pkg:id/menu", "نسخ الرابط", "").isEmpty(), "Arabic label");
        check(ControlNames.copyInGroup("", "Copy link", "").isEmpty() &&
            ControlNames.copyInGroup("pkg:id/menu", "Copy link", "Delete").isEmpty() &&
            ControlNames.copyInGroup("pkg:id/menu", "Bookmark", "").isEmpty(), "missing or conflicting evidence");
        check(!ControlNames.matches(Step.SHARE, "pkg:id/share", "Delete", "", false), "ID replaced");
        check(!ControlNames.matches(Step.SHARE, "", "Share via", "", false), "Via is distinct");
        for (String label : new String[]{"Share now", "Share publicly", "Share and post", "Share to group",
                "Share with someone", "Share via", "Send post to group"})
            check(!ControlNames.consistent(Step.SHARE, "pkg:id/share", label, "", false), label);
        check(!ControlNames.consistent(Step.SHARE, "pkg:id/share", "Share", "Publish", false),
            "different caption on matching ID");
        check(ControlNames.consistent(Step.SHARE, "", "Share", "2.4K", false), "count on same action");
        check(ControlNames.matches(Step.SHARE, "pkg:id/action", "Share video. 127 shares", "", false),
            "counted video label must survive live validation");
        check(!ControlNames.matches(Step.SHARE, "pkg:id/action", "Like video. 127 likes", "", false),
            "another control with the same ID");
        check(!ControlNames.consistent(Step.SHARE, "", "Share video. 127 shares", "Publish", false),
            "counted label cannot override a contradictory caption");
        check(ControlNames.consistent(Step.SHARE, "pkg:id/share_video", "", "٣٫٧K", false),
            "the action is on the button and the counter is localized");
        check(ControlNames.consistent(Step.SHARE, "pkg:id/g65", "Share this recording, 190 shares", "", false),
            "live role check accepts an unseen object");
        check(!ControlNames.consistent(Step.SHARE, "pkg:id/g65", "Share recording with friends", "Share", false),
            "similar action cannot bypass the destination guard");
        check(ControlNames.consistent(Step.SHARE, "pkg:id/g65", "مشاركة المقطع، ٧ مشاركات", "٧", false),
            "RTL revalidation after the language changes");
        GenericSharePolicy.localizedShare("Delen");
        ControlNames.localizedCopy("Link kopiëren", "URL kopiëren", "Kopiëren");
        check(ControlNames.matches(Step.SHARE, "", "Delen", "", false) &&
            ControlNames.matches(Step.SHARE, "", "Delen 177", "", false), "device Share action");
        check(!ControlNames.matches(Step.SHARE, "pkg:id/share", "Publish share", "Share", false),
            "contradictory caption cannot promote a publishing action");
        check(ControlNames.matches(Step.COPY, "", "", "Link kopiëren", false), "device Copy link");
        check(!ControlNames.matches(Step.COPY, "", "", "Kopiëren", false) &&
            ControlNames.matches(Step.COPY, "", "", "Kopiëren", true), "plain Copy is chooser-only");
        GenericSharePolicy.localizedShare("");
        ControlNames.localizedCopy("", "", "");
        check(!ControlNames.matches(Step.SHARE, "", "Delen", "", false), "language replaced");
        check(ControlNames.matches(Step.VIA, "", "Share via", "", false), "Via");
        for (String prefix : new String[]{"android", "com.android.intentresolver", "com.google.android.intentresolver"}) {
            String copy = prefix + ":id/chooser_copy_button";
            check(ControlNames.systemCopyId(copy) && ControlNames.matches(Step.COPY, copy, "", "", true),
                "Exact Android copy button in a verified sharesheet");
            check(!ControlNames.matches(Step.COPY, copy, "", "", false) &&
                !ControlNames.matches(Step.COPY, copy, "Send", "", true),
                "ID alone never selects a copy action in an app or with a conflicting caption");
        }
        check(!ControlNames.systemCopyId("unrelated:id/chooser_copy_button") &&
            !ControlNames.systemCopyId("android:id/chooser_copy_button2") &&
            !ControlNames.matches(Step.VIA, "", "Share to a friend", "", false),
            "No lookalike IDs or recipient action");
        check(!ControlNames.matches(Step.COPY, "pkg:id/copy_link", "Edit", "", false), "recycled button");
        check(!ControlNames.matches(Step.RECEIVE, "", "", "Media Downloader", false), "fake destination");
        check(ControlNames.matches(Step.RECEIVE, "", "", "Download with Media Downloader", true), "chooser");
        check(!ControlNames.matches(Step.COPY, "", "Copy", "", false), "unrelated copy");
        check(ControlNames.matches(Step.COPY, "", "Copy", "", true), "chooser copy");
        check(ControlRoute.identify(Arrays.asList(Step.SHARE, Step.VIA, Step.RECEIVE)) ==
            ControlRoute.SHARE_VIA_RECEIVE, "via chooser");
        check(ControlRoute.identify(Arrays.asList(Step.SHARE, Step.SHARE)) ==
            ControlRoute.AUTO, "unusable sequence");
        check(ControlRoute.MORE_SHARE_COPY.next(Step.MORE) == Step.SHARE, "overflow");
        check(SharedPostLink.singleHttps("One https://one.example/p/a and https://one.example/p/b") == null,
            "reject two payloads");
        check("https://one.example/p/a".equals(SharedPostLink.singleHttps("One https://one.example/p/a.")),
            "unknown provider reported separately");
        check(DownloadIdentity.fromUrl("content://photo.test/media/a").equals("image:photo.test/media/a"),
            "image identity");
        System.out.println("ControlNamesTest passed");
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }
}
