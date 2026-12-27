package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.RedditResolverTest.*;
import static com.codex.mediadownloader.RedditSelection.Kind;

/** Same public card in a feed and a viewer, with deliberately distinct adjacent originals. */
public final class RedditCommunityTest {
    private static final String SITE = "https://www.reddit.com";
    private static final String PATH = "/r/example/comments/1abcd23/a_photo/";
    private static final String COMMUNITY = "https://embed.reddit.com/r/example/";
    private static final PublicLink SHORT = PublicLink.parse(SITE + "/r/Example/s/AbCdEf2345");
    private static final String HEADING = "<embed-event-handler link='" + SITE + "/r/Example/' id='t5_xyz'>";
    private static final String LABEL = "From Example, Posted 1 hour ago, Photo, A & B, 69 upvotes, 5 comments, Reposted 0 times";

    private static String html(JSONObject obj) {
        return obj.toString().replace("\\/", "/").replace("\"", "&quot;");
    }

    static String card(String path, String title, String author, int votes) throws Exception {
        String id = "t3_" + PublicLink.parse(SITE + path).id;
        JSONObject row = new JSONObject().put("id", id).put("url", SITE + path)
            .put("created_timestamp", 1700000000000L).put("type", "multi_media").put("promoted", false);
        return "<div id='embed-feed-post-" + id + "' class='post' data-postdata='" + html(row) + "'>" +
            "<a href='" + SITE + "/user/" + author + "/?utm_source=ignored' data-testid='user-name'>Author</a>" +
            "<a href='" + SITE + path + "?ref=ignored' data-testid='post-title'> " + title + " </a>" +
            "<img src='https://preview.redd.it/thumb123.jpg?width=320'>" +
            "<a data-testid='upvote'><faceplate-number number='" + votes + "' pretty></faceplate-number></a></div>";
    }

    static String page(String kind, String original) throws Exception {
        JSONObject row = new JSONObject().put("id", "t3_1abcd23").put("url", original).put("type", kind)
            .put("created_timestamp", 1700000000000L);
        return "<embed-event-handler link='" + SITE + PATH + "' id='t3_1abcd23'>" +
            "<shreddit-screenview-data data='" + html(new JSONObject().put("post", row)) + "'>" +
            "<a href='https://www.reddit.com/user/sample/?utm_source=embed'>creator</a>" +
            "<h1>Photo, A &amp; B</h1><shreddit-aspect-ratio style='--aspect-ratio: 1.1874; width: 100%;'>";
    }

    private static StreamResolver.Result resolve(RedditSelection hint, String feed, String detail) throws Exception {
        List<String> calls = new ArrayList<>();
        PublicRequest http = new PublicRequest(url -> {
            String address = url.toString();
            calls.add(address);
            if (address.equals(COMMUNITY)) return new Response(url, 200, feed, null);
            if (address.equals("https://embed.reddit.com" + PATH)) return new Response(url, 200, detail, null);
            if (address.equals(BASE + "/DASHPlaylist.mpd")) return new Response(url, 200, MPD, null);
            throw new AssertionError("No opaque redirect, tracking parameters, thumbnail, or third-party lookup");
        });
        StreamResolver.Result r = RedditResolver.resolve(SHORT, http, ignored -> {
            throw new AssertionError("No rendering during normal resolution");
        }, RedditSelection.decode(hint.encode()));
        check(calls.size() == (hint.kind == Kind.VIDEO ? 3 : 2), "Bounded same-service page requests");
        check(r.videoId.equals("1abcd23") && r.pageUrl.equals(LINK) && r.readUrl.equals(SITE + PATH),
            "Verified post ID, clean metadata and reusable permalink");
        return r;
    }

    /** Older posts may have rolled out of the public list. No adjacent post may replace them. */
    private static void missingPost(RedditSelection viewer, String feed, String detail) throws Exception {
        for (int status : new int[] {301, 403, 429}) {
            List<String> calls = new ArrayList<>();
            PublicRequest client = new PublicRequest(url -> {
                String address = url.toString();
                calls.add(address);
                if (address.equals(COMMUNITY))
                    return new Response(url, status == 429 ? 429 : 200, feed, null);
                if (address.equals(SHORT.url) && status != 429)
                    return new Response(url, status, "", status == 301 ? SITE + PATH + "?ref=ignored" : null);
                if (address.equals("https://embed.reddit.com" + PATH) && status == 301)
                    return new Response(url, 200, detail, null);
                throw new AssertionError("Unexpected request for missing post");
            });
            RedditResolver.Renderer unused = ignored -> { throw new AssertionError("Unexpected browser lookup"); };
            if (status == 301) {
                StreamResolver.Result result = RedditResolver.resolve(SHORT, client, unused, viewer);
                check(result.readUrl.equals(SITE + PATH) && result.photos.get(0).urls.get(0).equals(PIC),
                    "A real redirect can still identify an older post");
            } else {
                rejects(() -> RedditResolver.resolve(SHORT, client, unused, viewer));
            }
            check(calls.get(0).equals(COMMUNITY) && calls.size() == (status == 301 ? 3 : status == 403 ? 2 : 1),
                "One listing, at most one redirect, no retries after a refusal or rate limit");
        }
    }

    private static void gallery(String feed) throws Exception {
        String template = "<li slot='page-#'><img src='https://preview.redd.it/KEY.png?width=320' " +
            "srcset='https://preview.redd.it/KEY.png?width=320&amp;crop=smart 320w, " +
            "https://preview.redd.it/KEY.png?width=859&amp;format=png 859w'></li>";
        String detail = page("gallery", SITE + "/gallery/1abcd23") +
            "<gallery-carousel post-id='t3_1abcd23'>" +
            template.replace("#", "1").replace("KEY", "abcdef01") +
            template.replace("#", "2").replace("KEY", "abcdef02") + "</gallery-carousel>";
        RedditSelection album = RedditSelection.feed(LABEL.replace(", 69", ", Image gallery, 69"),
            Kind.GALLERY, 1700005400L);
        StreamResolver.Result pair = resolve(album, feed, detail);
        check(pair.photos.size() == 2 && pair.photos.get(0).urls.get(0).equals("https://i.redd.it/abcdef01.png")
            && pair.photos.get(1).urls.get(0).equals("https://i.redd.it/abcdef02.png"), "Two originals in order");
        check(RedditComment.fullSize(pair.photos.get(0), 859, 640) &&
            !RedditComment.fullSize(pair.photos.get(1), 320, 240), "Reject an undersized original");
        rejects(() -> resolve(album, feed, detail.replace("abcdef02.png?width=859", "other777.png?width=859")));
        rejects(() -> resolve(album, feed, detail.replace("859w", "858w")));
        String mobile = detail.replace("srcset=", "absent=");
        check(resolve(album, feed, mobile).photos.get(1).width == 320, "Mobile carousel has only a sized src");
        rejects(() -> resolve(album, feed, mobile.replace("?width=320", "")));
        rejects(() -> resolve(album, feed, mobile.replace("?width=320", "?width=320&amp;width=4096")));
        rejects(() -> resolve(album, feed, detail.replace("page-2", "page-4")));
        rejects(() -> resolve(album, feed, detail.replace("abcdef02", "abcdef01")));
        rejects(() -> resolve(album, feed, page("image", PIC)));
    }

    public static void main(String[] args) throws Exception {
        String chosen = card(PATH, "Photo, A &amp; B", "sample", 71);
        String neighbor = card(PATH.replace("1abcd23", "2abcd34"), "Other post", "neighbor", 69);
        String feed = HEADING + neighbor + chosen;
        String detail = page("image", PIC);
        RedditSelection viewer = RedditSelection.viewer("Example", "Photo, A & B", "Sample", Kind.PHOTO);
        RedditSelection row = RedditSelection.feed(LABEL, Kind.PHOTO, 1700005400L);
        check(viewer.applies(SHORT) && row.applies(SHORT) && !viewer.encode().contains("Sample") &&
            !viewer.encode().contains("Photo, A"), "Bind to community and retain only fingerprints");
        check(resolve(viewer, feed, detail).photos.get(0).urls.get(0).equals(PIC), "Viewer original");
        check(resolve(row, feed, detail).photos.get(0).urls.get(0).equals(PIC), "Feed original");
        missingPost(viewer, HEADING + neighbor, detail);
        check(RedditCommunity.find(viewer, feed.replace("/r/Example/", "/r/other/")) == null,
            "Reject a listing from another community");
        for (String flag : new String[]{"promoted", "private", "removed", "quarantine"}) {
            String marker = "&quot;promoted&quot;:false";
            String restricted = chosen.replace(marker, (flag.equals("promoted") ? "" : marker + ",") +
                "&quot;" + flag + "&quot;:true");
            check(RedditCommunity.find(viewer, HEADING + restricted) == null, "Do not use " + flag + " rows");
        }
        check(RedditCommunity.find(row, HEADING + chosen + chosen) == null, "Reject duplicate row");
        check(RedditCommunity.find(viewer, HEADING + chosen + neighbor.replace("Other post", "Photo, A &amp; B"))
            == null, "Do not rank identical titles");
        check(RedditCommunity.find(viewer, feed.replace("/user/sample", "/user/someone")) == null,
            "A different creator cannot supply media");
        check(!viewer.applies(PublicLink.parse(SITE + "/r/others/s/AbCdEf2345")) &&
            !viewer.applies(PublicLink.parse(SITE + PATH)) && !viewer.applies(PublicLink.parse(SITE + PATH + "reply1/")),
            "No inference for other communities, full links or comments");
        rejects(() -> resolve(viewer, feed, detail.replace("1abcd23", "2abcd34")));
        rejects(() -> resolve(viewer, feed, detail.replace("sample", "another")));
        rejects(() -> resolve(viewer, feed, detail.replace("A &amp; B", "Unrelated")));
        rejects(() -> resolve(viewer, feed, detail.replace("1700000000000", "1700000100000")));
        gallery(feed);
        RedditSelection video = RedditSelection.feed(LABEL.replace(", 69", ", Video, 69"), null, 1700005400L);
        StreamResolver.Result clip = resolve(video, feed, page("video", BASE));
        check(clip.candidates.get(0).height == 1080 && clip.candidates.get(0).audioUrl.endsWith("CMAF_AUDIO_128.mp4"),
            "Highest video with audio");
        rejects(() -> resolve(video, feed, detail));
        check(!RedditSelection.feed(LABEL.replace("1 hour", "9 hours"), Kind.PHOTO,
            1700005400L).matchesDetails("sample", 1700000000L, 69), "Reject another publication window");
        String stale = feed.replace("number='71'", "number='114'");
        check(RedditCommunity.find(row, stale) == null, "Stale votes alone cannot establish a match");
        RedditSelection shape = RedditSelection.feed(LABEL, Kind.PHOTO, 1700005400L, 1000, 843);
        check(resolve(shape, stale, detail).photos.size() == 1, "Corroborate a stale score by photo shape");
        rejects(() -> resolve(shape, stale, detail.replace("1.1874", "1.535")));
        rejects(() -> resolve(shape, stale, detail.replace("shreddit-aspect-ratio", "missing")));
        check(RedditSelection.decode("1|invalid") == null && RedditSelection.viewer("Example",
            "Truncated…", "sample", Kind.PHOTO) == null, "Malformed hints cannot select anything");
        check(PublicLink.parse(SITE + PATH.replace("a_photo", "عادي")).id.equals("1abcd23"),
            "Arabic permalink retains its independent ID");
        String translated = detail.replace("Photo, A &amp; B", "Other language").replace("&quot;image&quot;",
            "&quot;image&quot;,&quot;translation_state&quot;:true,&quot;translation_language&quot;:&quot;en&quot;");
        check(resolve(viewer, feed, translated).postText.title.equals("Photo, A & B"), "Retain the exact display title");
        System.out.println("RedditCommunityTest passed");
    }
}
