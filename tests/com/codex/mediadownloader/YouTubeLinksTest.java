package com.codex.mediadownloader;

import java.io.IOException;
import java.util.EnumSet;
import static com.codex.mediadownloader.ControlProfile.Mark.*;

public final class YouTubeLinksTest {
    private static final String VIDEO = "vA_0b-c123Z";
    private static final String POST = "Ugkx0123456789_abcdefghijklmnopq-XYZ";
    private static final String SHORT = YouTubeLinks.ROOT + "/shorts/" + VIDEO;
    private static final String PHOTO = YouTubeLinks.ROOT + "/post/" + POST;

    public static void main(String[] args) throws Exception {
        String watch = YouTubeLinks.ROOT + "/watch?v=" + VIDEO;
        String shortLink = "https://youtu.be/" + VIDEO + "?si=private";
        String noisy = SHORT + "?si=private&feature=share#fragment";
        check(SHORT.equals(SharedPostLink.fromText("My Short " + noisy + ".")), "shared Short");
        check(SHORT.equals(YouTubeControls.clean("YOUTUBE_SHORTS", noisy)), "clean capture");
        check(watch.equals(YouTubeLinks.clean(shortLink)), "short video URL");
        check(watch.equals(YouTubeLinks.clean("https://m.youtube.com/watch?t=2&v=" + VIDEO +
            "&list=ignored&si=secret")), "keep only watch ID");
        check(PHOTO.equals(YouTubeLinks.clean("https://youtube.com/@creator/community?lb=" + POST +
            "&share=secret")), "Community link");
        check(PHOTO.equals(YouTubeControls.clean("YOUTUBE_POST", PHOTO + "?si=secret")), "photo capture");
        String legacy = "http://youtube.com/post/" + POST + "?si=private";
        check(PHOTO.equals(SharedPostLink.singleHttps(legacy)) &&
            PHOTO.equals(SharedPostLink.fromText("A post " + legacy)) &&
            MediaLinks.resolver(legacy) == null && !YouTubeLinks.accepts(legacy),
            "old post text is upgraded before any resolver or request");
        for (String unsafe : new String[]{legacy.replace(".com/", ".com.example/"),
                legacy.replace("youtube.com", "user@youtube.com"), legacy.replace(".com/", ".com:443/"),
                "http://youtube.com/watch?v=" + VIDEO, "http://www.instagram.com/p/ABCDef123",
                legacy + " " + SHORT}) {
            check(SharedPostLink.fromText(unsafe) == null && SharedPostLink.singleHttps(unsafe) == null,
                "reject untrusted or conflicting non-HTTPS inputs");
        }
        check(PHOTO.equals(YouTubeControls.clean("YOUTUBE_SHORTS", PHOTO + "?si=hidden")) &&
            YouTubeControls.clean("YOUTUBE_POST", SHORT).isEmpty() &&
            YouTubeControls.clean("unknown", PHOTO).isEmpty(), "Shorts can contain an image post");
        check(!DownloadIdentity.matches(MediaLinks.key(SHORT), "", PHOTO, "", POST),
            "video and image post identities remain distinct");
        check(MediaLinks.resolver(noisy) == MediaLinks.Resolver.YOUTUBE, "registered resolver");
        check(MediaLinks.key(shortLink).equals(MediaLinks.key(noisy)) &&
            MediaLinks.key(watch).equals(DownloadIdentity.fromResolved("youtube", VIDEO)), "alias duplicate key");
        check(DownloadIdentity.matches(MediaLinks.key(shortLink), "", SHORT, "", VIDEO), "saved alias");
        check(!MediaLinks.key(noisy).equals(MediaLinks.key(SHORT.toLowerCase(java.util.Locale.ROOT))),
            "case sensitive identity");
        check(SharedPostLink.fromText(SHORT + " " + PHOTO) == null &&
            MediaLinks.AMBIGUOUS.equals(MediaLinks.selectedKey(SHORT + " " + PHOTO)), "ambiguous share");
        check(PHOTO.equals(SourcePostUrl.forMetadata(PHOTO + "?si=private")) &&
            SHORT.equals(SourcePostUrl.forResolved("youtube", "", VIDEO, noisy)), "metadata");
        check(watch.equals(DiagnosticsFormat.publicPostUrl(shortLink)), "public diagnostic identity");
        try {
            SourcePostUrl.forResolved("youtube", "", "XX_0b-c123Z", noisy);
            throw new AssertionError("Conflicting identity accepted");
        } catch (IOException expected) { }
        for (String invalid : new String[]{SHORT + "/other", SHORT + "?v=" + VIDEO,
                SHORT + "?lb=" + POST, SHORT + "0", SHORT.replace("https:", "http:"),
                SHORT.replace("www.", "user@"), SHORT.replace(".com/", ".com:443/"),
                SHORT.replace(".com/", ".com.invalid/"), watch + "&v=" + VIDEO, watch + "&lb=" + POST,
                "https://www.youtube.com/playlist?list=public", "https://youtu.be/@channel",
                "https://www.youtube.com/redirect?q=" + SHORT, "https://youtube.com/post/bad",
                SHORT.replace("/shorts/", "/shorts/%2F"), "https://www.youtube.com/@channel/shorts"}) {
            check(!YouTubeLinks.accepts(invalid) && MediaLinks.resolver(invalid) == null &&
                SharedPostLink.fromText(invalid) == null, "untrusted or ambiguous URL");
        }
        DownloadItem video = new DownloadItem(42, 0, 0, 0, 0, 1000, 1000, 0, 60000, 1080, 1920,
            1, "complete", "Saved", "Sky", "UCabcdef", VIDEO, SHORT, "sky.mp4", "", "content://downloads/42",
            "", "video/avc", "audio/mp4a-latm");
        check("YouTube".equals(video.sourceName()) && SHORT.equals(video.postUrl()) && !video.missingFile() &&
            !video.isActive(), "saved video details and source action");
        check(DownloadHistoryQuery.filter(java.util.Collections.singletonList(video),
            "youtube sky " + VIDEO + " 1080x1920").size() == 1, "source, creator, ID and resolution search");
        for (String copied : new String[]{noisy, shortLink, watch, "  " + noisy + "  "}) {
            check(VIDEO.equals(DownloadHistoryQuery.searchInput(copied)) &&
                DownloadHistoryQuery.filter(java.util.Collections.singletonList(video), copied).size() == 1,
                "pasted video aliases search by item ID without sharing parameters");
        }
        check(POST.equals(DownloadHistoryQuery.searchInput(legacy)) &&
            POST.equals(DownloadHistoryQuery.searchInput(PHOTO + "?si=ignored")),
            "copied YouTube post matches clean stored link");
        for (String value : new String[]{"youtube sky " + VIDEO, "https://example.org/shorts/" + VIDEO,
                "http://youtube.com/shorts/" + VIDEO, SHORT + " " + PHOTO, "  a title  "})
            check(value.equals(DownloadHistoryQuery.searchInput(value)), "ordinary query unchanged");
        check(SHORT.equals(DownloadRetry.url(shortLink, SHORT, VIDEO)) &&
            !DownloadRetry.allowed("complete", "video", 0, 0, true, shortLink, SHORT, VIDEO) &&
            DownloadRetry.allowed("failed", "video", 0, 0, false, shortLink, SHORT, VIDEO), "retry original");
        check(DownloadRetry.allowed("partial", "album", 5, 6, false, PHOTO, PHOTO, POST) &&
            !DownloadRetry.allowed("complete", "album", 6, 6, false, PHOTO, PHOTO, POST), "album repair");
        check(DownloadFileNames.albumLabel(1, false, POST).equals("1 photo • post " + POST) &&
            DownloadFileNames.albumLabel(4, false, POST).equals("4 photos • post " + POST) &&
            DownloadFileNames.albumLabel(3, true, POST).equals("3 items • post " + POST), "post labels");
        check(DownloadFileNames.albumPhoto("Sky", "UCabcdef", POST, false, 0, 2, 6, "png")
            .equals("Sky_profile_UCabcdef_PostID_" + POST + "_photo_002-of-006.png"), "ordered photo name");
        ControlProfile profile = SourceControlCatalog.profile("com.google.android.youtube");
        check(profile == YouTubeControls.PROFILE, "shared source catalog");
        check(profile.share("Share this video", "Share") && profile.share("Share post", "") &&
            profile.share("مشاركة هذا الفيديو", ""), "supported Share labels");
        check(!profile.share("Subscribe", "") && !profile.share("Share this video", "Dislike"),
            "unrelated actions");
        check(profile.choose(EnumSet.of(CLIP)::contains).flow.fixed(), "unindexed virtual Share");
        check(profile.matches(FULL_MEDIA, "Image attachment") && profile.matches(FULL_MEDIA, "Photo 4 of 6") &&
            !profile.matches(FULL_MEDIA, "Profile picture") &&
            profile.choose(EnumSet.of(FULL_MEDIA)::contains).flow.fixed() &&
            !profile.choose(EnumSet.of(FULL_MEDIA, ACTIVE_TAB)::contains).flow.fixed(),
            "full-frame image viewer and scrolling channel post");
        check(!profile.choose(EnumSet.of(ACTIVE_TAB, SHARE, ROW_SHARE)::contains).flow.fixed(), "moving post");
        check(!profile.choose(EnumSet.of(ACTIVE_TAB, CLIP)::contains).flow.fixed(),
            "selected Posts tab owns moving rows even when a player is visible");
        check(profile.albumCount("Image 3 of 6") == 6 && profile.albumCount("صورة ٢ من ٦") == 6 &&
            profile.albumCount("Photo 1 of 1234") == 0 && profile.albumCount("صورة ١ من ٠٠٦٦") == 0,
            "complete Latin and Arabic number tokens in a visible album count");
        check(profile.choose(EnumSet.of(SHARE)::contains) == null &&
            profile.choose(EnumSet.of(BLOCKED, CLIP)::contains) == null, "no arbitrary screen");
        System.out.println("YouTubeLinksTest passed");
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
