package com.codex.mediadownloader;

import static com.codex.mediadownloader.ControlRequest.Step;
import java.util.Arrays;

public final class ControlNamesTest {
    public static void main(String[] args) {
        for (String value : new String[]{"Share", "مشاركة", "分享", "Share video", "Send post. Example"})
            check(ControlNames.matches(Step.SHARE, "", value, "", false), value);
        for (String value : new String[]{"copy link", "نسخ الرابط", "复制链接"})
            check(ControlNames.matches(Step.COPY, "", "", value, false), value);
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
        check(ControlNames.matches(Step.VIA, "", "Share via", "", false), "Via");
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
