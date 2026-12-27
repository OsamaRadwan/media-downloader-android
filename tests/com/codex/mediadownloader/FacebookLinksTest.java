package com.codex.mediadownloader;

import java.io.IOException;
import java.util.Collections;
import static com.codex.mediadownloader.FacebookLinks.Kind;

public final class FacebookLinksTest {
    private static final String ROOT = FacebookLinks.ROOT;
    private static final String VIDEO = ROOT + "/reel/1234567890123456/";
    private static final String PHOTO = ROOT + "/photo/?fbid=1987654321098765";
    private static final String STORY = ROOT + "/stories/654321/UzpfSVNDOjEyMzQ1Njc4OQ==/";
    private static final String SHORT = ROOT + "/share/r/AbCdef0123/";
    private static final String POST = ROOT + "/Public.Page/posts/123456789123456/";
    private static final String ALBUM = ROOT + "/media/set/?set=a.12345678";

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void verify(String input, String clean, Kind kind) throws Exception {
        FacebookLinks.Link link = FacebookLinks.parse(input);
        check(link != null && link.kind == kind && clean.equals(link.url), "Wrong canonical form for " + input);
        check(link.key().equals(MediaLinks.key(input)), "Unstable media identity");
        check(clean.equals(FacebookLinks.clean(clean)), "Cleaning must be idempotent");
        check(clean.equals(DiagnosticsFormat.publicPostUrl(input)), "Unexpected tracking in diagnostic URL");
        check(input.equals(SharedPostLink.fromText("Example! (" + input + ").")), "Shared text extraction");
        check(MediaLinks.resolver(input) == MediaLinks.Resolver.FACEBOOK, "Wrong resolver");
        if (kind == Kind.SHORT) {
            try {
                SourcePostUrl.forMetadata(input);
                throw new AssertionError("Short link in metadata");
            } catch (IOException expected) { }
        } else {
            check(clean.equals(SourcePostUrl.forResolved("facebook", "", link.id, input)),
                "Permalink must reflect the resolved item");
        }
    }

    private static void rejectRedirect(String source, String destination) {
        try {
            FacebookResolver.redirect(FacebookLinks.parse(source), destination);
            throw new AssertionError("Wrong Facebook redirect");
        } catch (IOException expected) { }
    }

    private static void redirects() throws Exception {
        String storyShare = ROOT + "/share/s/Xyz09876/";
        check(FacebookResolver.redirect(FacebookLinks.parse(storyShare), STORY).kind == Kind.STORY,
            "Exact Story share");
        rejectRedirect(storyShare, VIDEO);
        rejectRedirect(SHORT, PHOTO);
        rejectRedirect(STORY, STORY.replace("654321", "111111"));
        rejectRedirect(ROOT + "/999999/posts/222222/", ROOT + "/888888/videos/333333/");
        rejectRedirect(ROOT + "/999999/posts/222222/", ROOT + "/888888/posts/222222/");
        rejectRedirect(ROOT + "/share/p/Abcd0000/", STORY);

        check(FacebookResolver.redirect(FacebookLinks.parse(SHORT), VIDEO).id.equals("1234567890123456"),
            "Share redirect");
        for (String other : new String[]{ROOT + "/reel/654321/", ROOT + "/login.php", PHOTO,
                "https://example.org/"}) {
            try {
                FacebookResolver.redirect(FacebookLinks.parse(VIDEO), other);
                throw new AssertionError("Mismatched target accepted");
            } catch (IOException expected) { }
        }
        try {
            SourcePostUrl.forResolved("facebook", "", "7654321", VIDEO);
            throw new AssertionError("Metadata for a different item");
        } catch (IOException expected) { }
    }

    private static void controls() {
        for (String label : new String[]{"Share", "Share, 1.4K shares", "Share, 12 shares",
                "Share button. Double tap to share the post.", "مشاركة", "分享视频"})
            check(FacebookControls.PROFILE.share(label, ""), "Missed Share " + label);
        for (String label : new String[]{"Share now", "Share to feed", "Reshare to your story",
                "Send", "Share with friends", "Share via", "Share as a message", "مشاركة الآن"})
            check(!FacebookControls.PROFILE.share(label, "Share"), "Wrong action " + label);
        check(!FacebookControls.PROFILE.share("Share", "Share now") &&
            !FacebookControls.PROFILE.share("Share button. Double tap to share the post now.", "Share") &&
            !FacebookControls.PROFILE.share("زر المشاركة. إرسال", ""), "Publish actions");
        check(FacebookControls.PROFILE.share("Share this collection", "", "pkg:id/r4") &&
            FacebookControls.PROFILE.share("", "45", "pkg:id/share_button") &&
            !FacebookControls.PROFILE.share("Share this story", "", "pkg:id/share_button") &&
            !FacebookControls.PROFILE.share("Share now", "Share", "pkg:id/share_button"),
            "shared fallback preserves protected menu and publishing rules");
        String expected = FacebookControls.PROFILE.selectionKey("", "Current post link: " + POST, "");
        check(MediaLinks.key(POST).equals(expected) &&
            expected.equals(FacebookControls.PROFILE.selectionKey("com.facebook.katana:id/post_permalink", "", POST)) &&
            FacebookControls.PROFILE.selectionKey("", "", POST).isEmpty() &&
            FacebookControls.PROFILE.selectionKey("", "Permalink: " + SHORT, "").isEmpty() &&
            FacebookControls.PROFILE.selectionKey("post_permalink", "", POST).isEmpty() &&
            FacebookControls.PROFILE.selectionKey("", "Read more " + POST, "").isEmpty() &&
            !expected.equals(FacebookControls.PROFILE.selectionKey("", "Permalink: " + VIDEO, "")),
            "Only independently exposed permalink semantics identify an item");
        check(FacebookControls.PROFILE.matches(ControlProfile.Mark.POSITION, "Story 1 of 17") && FacebookControls.PROFILE.matches(ControlProfile.Mark.POSITION, "Story 17 of 17"),
            "Story tabs");
        check(!FacebookControls.PROFILE.matches(ControlProfile.Mark.POSITION, "Create a story") && !FacebookControls.PROFILE.matches(ControlProfile.Mark.POSITION, "Story by a friend"),
            "Feed must not become a Story");
        check(FacebookControls.PROFILE.matches(ControlProfile.Mark.NESTED_MENU, "More options for this item") &&
            FacebookControls.PROFILE.matches(ControlProfile.Mark.SHARE_IN_MENU, "Share this story") &&
            !FacebookControls.PROFILE.matches(ControlProfile.Mark.SHARE_IN_MENU, "Reshare to your story"), "Story menu safety");
        check(FacebookControls.PROFILE.albumCount("Photo 2 of 11") == 11 &&
            FacebookControls.PROFILE.albumCount("Video 1 of 3") == 3 &&
            FacebookControls.PROFILE.albumCount("صورة ٢ من ١٢") == 12 &&
            FacebookControls.PROFILE.albumCount("Story 1 of 17") == 0, "Album length");
        check(FacebookControls.accepts("FACEBOOK_PLAYER", VIDEO) &&
            FacebookControls.accepts("FACEBOOK_VIDEO", VIDEO) &&
            FacebookControls.accepts("FACEBOOK_REEL", SHORT) &&
            FacebookControls.accepts("FACEBOOK_FEED", ALBUM) &&
            FacebookControls.accepts("FACEBOOK_PHOTO", PHOTO) &&
            FacebookControls.accepts("FACEBOOK_STORY", STORY), "Valid live source");
        check(!FacebookControls.accepts("FACEBOOK_REEL", PHOTO) &&
            !FacebookControls.accepts("FACEBOOK_PHOTO", SHORT) &&
            !FacebookControls.accepts("FACEBOOK_STORY", POST) &&
            !FacebookControls.accepts("FACEBOOK_STORY", ROOT + "/share/p/Test987/") &&
            !FacebookControls.accepts("FACEBOOK_FEED", STORY) &&
            !FacebookControls.accepts("FACEBOOK_FEED", ROOT + "/share/s/Test987/") &&
            !FacebookControls.accepts("FACEBOOK_REEL", "https://www.instagram.com/reel/xyz123/"),
            "Wrong surface or provider");
    }

    private static void history() {
        String id = "1234567890123456";
        String other = "https://www.tiktok.com/@test/video/" + id;
        check(DownloadIdentity.matches(MediaLinks.key(ROOT + "/watch/?v=" + id), "",
                VIDEO, SHORT, id), "Watch alias should be a duplicate");
        check(DownloadIdentity.matches(MediaLinks.key(SHORT), "", VIDEO, SHORT, id),
            "Repeated short URL");
        check(!DownloadIdentity.matches(MediaLinks.key(other), "", VIDEO, SHORT, id),
            "Different source with same numeric ID");
        check(DownloadRetry.allowed("complete", "video", 0, 0, false, SHORT, VIDEO, id) &&
            !DownloadRetry.allowed("complete", "video", 0, 0, true, SHORT, VIDEO, id) &&
            DownloadRetry.allowed("partial", "album", 2, 3, false, "", POST, id) &&
            VIDEO.equals(DownloadRetry.url(SHORT, VIDEO, id)), "File-aware recovery");
        DownloadItem item = new DownloadItem(7, 7, 7, 0, 0, 100, 100, 0, 0, 2560, 1440, 0,
            "complete", "Complete", "Space", "12345", id, SHORT, "Space_video.mp4", "",
            "content://media/7", "", "video/av01", "audio/mp4a-latm", "video", VIDEO,
            "Launch", "Space exploration", "#Space", Collections.emptyList(), true);
        check("Facebook".equals(item.sourceName()) && item.fromFacebook() &&
            VIDEO.equals(item.postUrl()), "History source and reopen link");
        check(DownloadHistoryQuery.filter(Collections.singletonList(item),
            "Facebook launch #space 2560x1440 12345").size() == 1, "Cross-field Facebook search");
    }

    public static void main(String[] args) throws Exception {
        String token = "mibextid=private&fbclid=secret";
        verify("https://m.facebook.com/reel/1234567890123456/?" + token, VIDEO, Kind.VIDEO);
        verify(ROOT + "/watch/?v=1234567890123456&" + token, ROOT + "/watch/?v=1234567890123456", Kind.VIDEO);
        verify(ROOT + "/Public.Page/videos/take-off/1234567890123456?ref=share",
            ROOT + "/Public.Page/videos/take-off/1234567890123456/", Kind.VIDEO);
        verify(ROOT + "/Public.Page/photos/a.987654/1987654321098765/", PHOTO, Kind.PHOTO);
        verify(ROOT + "/photo.php?" + token + "&fbid=1987654321098765", PHOTO, Kind.PHOTO);
        verify(ROOT + "/story.php?id=Public.Page&story_fbid=123456789123456&" + token, POST, Kind.POST);
        verify(ROOT + "/groups/abc/permalink/987654/", ROOT + "/groups/abc/posts/987654/", Kind.POST);
        verify(ROOT + "/Public.Page/albums/12345678/", ALBUM, Kind.ALBUM);
        verify(STORY.replace("=", "%3D") + "?" + token, STORY, Kind.STORY);
        verify(SHORT + "?" + token, SHORT, Kind.SHORT);
        verify("https://fb.watch/Ab23_cd?ref=share", "https://fb.watch/Ab23_cd/", Kind.SHORT);
        for (String bad : new String[]{null, "", "http://www.facebook.com/reel/123456/",
                "https://facebook.com.example.org/reel/123456/", "https://user@facebook.com/reel/123456/",
                "https://facebook.com:443/reel/123456/", ROOT + "/photo?fbid=12345&fbid=54321",
                ROOT + "/photo?fbid=12345%26fbid=23456", ROOT + "/reel/0", ROOT + "/stories/12345/",
                ROOT + "/watch", ROOT + "/profile.php?id=123456", ROOT + "/login.php",
                ROOT + "/Page/posts/..%2Fpost/123456", ROOT + "/sharer.php?u=" + VIDEO})
            check(!FacebookLinks.accepts(bad), "Invalid post was accepted");
        check(SharedPostLink.fromText(PHOTO + " " + VIDEO) == null, "Multiple media links");
        check(FacebookLinks.mediaHost("https://video.example.fbcdn.net/movie.mp4?q=x") &&
            !FacebookLinks.mediaHost("https://fbcdn.net.example.org/movie.mp4") &&
            !FacebookLinks.mediaHost("https://other@video.fbcdn.net/x") &&
            !FacebookLinks.mediaHost("file:///tmp/clip"), "Allowed media hosts");
        redirects();
        controls();
        history();
        System.out.println("Facebook links, controls and history tests passed");
    }
}
