package com.codex.mediadownloader;

import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.REDDIT;
import static com.codex.mediadownloader.StreamResolver.*;

public final class RedditResolverTest {
    static final String LINK = "https://www.reddit.com/comments/1abcd23/";
    static final String VID = "123sampleid";
    static final String BASE = "https://v.redd.it/" + VID;
    static final String PIC = "https://i.redd.it/abc123456.jpg";
    static final String VIDEO = "<AdaptationSet contentType='video'>" +
        "<Representation width='640' height='360' bandwidth='200000'><BaseURL>DASH_360.mp4</BaseURL></Representation>" +
        "<Representation width='1920' height='1080' bandwidth='9000000'><BaseURL>CMAF_1080.mp4</BaseURL></Representation>" +
        "</AdaptationSet>";
    static final String AUDIO = "<AdaptationSet contentType='audio'>" +
        "<Representation bandwidth='64000'><BaseURL>DASH_AUDIO_64.mp4</BaseURL></Representation>" +
        "<Representation bandwidth='128000'><BaseURL>CMAF_AUDIO_128.mp4</BaseURL></Representation>" +
        "</AdaptationSet>";
    static final String MPD = "<MPD xmlns='urn:mpeg:dash:schema:mpd:2011'><Period>" + VIDEO + AUDIO + "</Period></MPD>";

    static JSONObject listing(JSONObject post) throws Exception {
        JSONObject other = new JSONObject().put("id", "other").put("url", PIC.replace("abc", "wrong"));
        JSONArray children = new JSONArray().put(new JSONObject().put("kind", "t3").put("data", other))
            .put(new JSONObject().put("kind", "t3").put("data", post));
        return new JSONObject().put("data", new JSONObject().put("children", children));
    }

    static JSONObject media(String id) throws Exception {
        return new JSONObject().put("id", id).put("status", "valid").put("s",
            new JSONObject().put("x", 4608).put("y", 3456).put("u", "https://preview.redd.it/" + id + ".jpg?x=1&amp;y=2"));
    }

    private static void renderedPost(PublicLink post, PublicLink alias, PublicRequest client) throws Exception {
        String route = "/r/example/comments/" + post.id + "/sample/";
        JSONObject card = new JSONObject().put("id", "t3_" + post.id).put("permalink", route)
            .put("location", "https://www.reddit.com" + route).put("author", "sample").put("type", "video")
            .put("href", BASE).put("date", "2025-01-01T00:00:00Z");
        check(RedditPage.rendered(alias, card, client).candidates.get(0).height == 1080, "Short link to post");
        for (String next : new String[]{"https://other.test" + route, "https://www.reddit.com/login/",
                BASE, "https://www.reddit.com/comments/wrong123/", "https://www.reddit.com/r/name/s/alias123"})
            check(!RedditPage.allowed(post, next), "Unexpected navigation");
        card.put("permalink", "/comments/wrong123/");
        rejects(() -> RedditPage.rendered(post, card, client));
        card.put("permalink", route).put("id", "t3_other123");
        rejects(() -> RedditPage.rendered(post, card, client));
        card.put("id", "t3_" + post.id).put("type", "gallery").put("gallery", "t3_" + post.id)
            .put("href", "https://www.reddit.com/gallery/" + post.id);
        JSONObject a = new JSONObject().put("original", PIC).put("slot", "page-1")
            .put("width", 3000).put("height", 4000);
        JSONObject b = new JSONObject().put("original", PIC.replace("abc", "def")).put("slot", "page-2");
        card.put("pages", new JSONArray().put(a).put(b));
        PublicRequest shell = new PublicRequest(u -> new Response(u, 200, "<html></html>", null));
        Result album = RedditResolver.resolve(post, shell, item -> RedditPage.rendered(item, card, shell));
        check(album.photos.size() == 2 && album.photos.get(0).height == 4000 &&
            album.photos.get(1).urls.get(0).endsWith("def123456.jpg"), "Rendered gallery order");
        b.put("slot", "page-3");
        rejects(() -> RedditPage.rendered(post, card, client));
        b.put("slot", "page-2").put("original", PIC);
        rejects(() -> RedditPage.rendered(post, card, client));
        b.put("original", "https://i.redd.it.attacker.test/image123.jpg");
        rejects(() -> RedditPage.rendered(post, card, client));
        card.put("gallery", "t3_other");
        rejects(() -> RedditPage.rendered(post, card, client));
    }

    private static void publicEmbed(PublicLink post, PublicLink alias, PublicRequest manifest) throws Exception {
        String route = "/r/example/comments/" + post.id + "/this_title/";
        check(post.redditPath.equals(route) && post.url.equals(LINK), "Keep clean read path apart from stable ID");
        String comment = "https://www.reddit.com/r/example/comments/" + post.id + "/comment/abc456/";
        check(comment.equals(SharedPostLink.fromText("https://www.reddit.com" + route + "abc456/?token=x")),
            "Keep the selected comment and remove sharing parameters");
        check(PublicLink.parse("https://www.reddit.com/r/example/comments/" + post.id +
            "/%2e%2e/").redditPath.endsWith("/" + post.id + "/"), "Reject traversal in title");
        String named = "https://www.reddit.com" + route;
        String message = "Look " + named + "?share_id=test";
        check(named.equals(SharedPostLink.fromText(message)), "Retain clean post path at intake");
        check(named.equals(SharedPostLink.fromText(LINK + " " + message)), "Prefer named duplicate");
        check(SharedPostLink.fromText(message + " " + LINK.replace(post.id, "other123")) == null,
            "Two different posts are ambiguous");
        check(DownloadIdentity.fromUrl(named).equals(DownloadIdentity.fromUrl(LINK)) &&
            SourcePostUrl.forMetadata(named).equals(LINK), "Read path does not change identity or metadata");
        check(DownloadRetry.url(named, LINK).equals(named), "Preserve named route on retry");
        check(DownloadRetry.retryUrl(named, LINK, post.id, named.replace(post.id, "wrong123")).equals(named),
            "A newly offered permalink cannot replace a known post");
        check(DownloadRetry.retryUrl(LINK, LINK, post.id, named).equals(named),
            "A fresh, matching community path can repair a previous ID-only record");
        check(DownloadRetry.url(alias.url, LINK).equals(alias.url), "Reacquire path from native redirect");
        check(DownloadRetry.url(named, LINK.replace(post.id, "other123")).endsWith("other123/"),
            "Never replace the confirmed identity with a conflicting post");
        String data = new JSONObject().put("post", new JSONObject().put("id", "t3_" + post.id)
            .put("url", PIC).put("type", "image").put("created_timestamp", 1700000000L)).toString();
        // Android escapes forward slashes. Keep the literal URLs in this HTML fixture replaceable.
        String shell = "<shreddit-screenview-data data=\"" + data.replace("\\/", "/").replace("\"", "&quot;") + "\">" +
            "<embed-event-handler link='" + route + "'><a href='/user/sample/'>author</a>" +
            "<h1>Photo &amp; test</h1><img src='https://preview.redd.it/other123.png'>";
        int[] calls = {0};
        PublicRequest pages = new PublicRequest(url -> {
            calls[0]++;
            if (url.toString().equals(alias.url))
                return new Response(url, 301, "", "https://www.reddit.com" + route + "?share_id=private");
            check(url.toString().equals("https://embed.reddit.com" + route), "Use only exact public post path");
            return new Response(url, 200, shell, null);
        });
        Result result = RedditResolver.resolve(alias, pages);
        check(result.photos.get(0).urls.get(0).equals(PIC) && result.pageUrl.equals(LINK) &&
            result.profileName.equals("sample") && result.publishTimeSeconds == 1700000000 && calls[0] == 2,
            "Share redirect to selected original, no duplicate page request");
        String verified = DownloadRetry.verifiedPost(alias.url, result.readUrl, result.videoId);
        check(verified.equals(named) && !verified.contains("?") &&
            DownloadRetry.retryUrl(verified, LINK, result.videoId, alias.url).equals(named),
            "A verified public post does not require the opaque redirect again");
        Result retry = RedditResolver.resolve(PublicLink.parse(verified), pages);
        check(calls[0] == 3 && retry.pageUrl.equals(LINK) && retry.photos.get(0).urls.get(0).equals(PIC),
            "Retry uses only the verified embed without changing the metadata URL");
        for (String invalid : new String[]{comment, named.replace(post.id,"wrong123"), LINK,
                "https://other.test" + route, alias.url, PIC})
            check(DownloadRetry.verifiedPost(alias.url, invalid, result.videoId).equals(alias.url),
                "Do not retain a different source, reply, direct file or unverified permalink");
        rejects(() -> RedditPage.embedded(post, shell + shell, manifest));
        rejects(() -> RedditPage.embedded(post, shell.replace("t3_1abcd23", "t3_other99"), manifest));
        rejects(() -> RedditPage.embedded(post, shell.replace(route, "/comments/wrong123/"), manifest));
        check(RedditPage.embedded(post, shell.replace("i.redd.it", "i.redd.it.fake.test"), manifest) == null,
            "Unsupported embed media is never downloaded");
        String gallery = shell.replace("image", "gallery").replace(PIC, "https://www.reddit.com/gallery/" + post.id)
            + "<gallery-carousel post-id='t3_" + post.id + "'>" +
            "<li slot='page-1'><img src='https://preview.redd.it/preview.jpg'><img src='" + PIC + "'></li>" +
            "<li slot='page-2'><img src='" + PIC.replace("abc", "ghi") + "'></li></gallery-carousel>";
        Result two = RedditPage.embedded(post, gallery, manifest);
        check(two != null && two.photos.size() == 2 && two.photos.get(0).urls.get(0).equals(PIC) &&
            two.photos.get(1).urls.get(0).contains("ghi123456"), "Carousel originals in source order");
        for (String invalid : new String[] { gallery.replace("page-2", "page-3"),
                gallery.replace("ghi123456", "abc123456"), gallery.replace("i.redd.it/ghi", "preview.redd.it/ghi"),
                gallery.replace("post-id='t3_1abcd23", "post-id='t3_other456"),
                gallery.replace("/gallery/1abcd23", "/gallery/other456") })
            check(RedditPage.embedded(post, invalid, manifest) == null, "No guessed or partial carousel");
        check(RedditPage.embedded(post, "<img src='" + PIC + "'>", manifest) == null,
            "No media from unrelated previews");
        String video = shell.replace("abc123456.jpg", VID).replace("i.redd.it", "v.redd.it")
            .replace("image", "video");
        Result reel = RedditPage.embedded(post, video, manifest);
        check(reel.candidates.get(0).height == 1080 && !reel.candidates.get(0).audioUrl.isEmpty(),
            "Embed video uses the same verified DASH pairing");
    }

    private static void networkRefusal(PublicLink alias) throws Exception {
        String notice = "This request was blocked by network security";
        for (int scenario = 0; scenario < 5; scenario++) {
            boolean compressed = scenario == 1;
            int padding = scenario == 2 ? 262144 : 8170;
            String message = scenario == 3 ? "blocked unrelated page" : notice;
            byte[] bytes = (new String(new char[padding]) + message + " secret-link")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
            if (compressed) {
                try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(data)) {
                    out.write(bytes);
                }
            } else data.write(bytes);
            int[] calls = {0};
            String mime = scenario == 4 ? "image/png" : "text/html; charset=UTF-8";
            PublicRequest refused = new PublicRequest(u -> new java.net.HttpURLConnection(u) {
                public int getResponseCode() { calls[0]++; return 403; }
                public String getContentType() { return mime; }
                public String getContentEncoding() { return compressed ? "gzip" : ""; }
                public java.io.InputStream getErrorStream() { return new java.io.ByteArrayInputStream(data.toByteArray()); }
                public String getHeaderField(String key) { return null; }
                public void connect() {}
                public void disconnect() {}
                public boolean usingProxy() { return false; }
            });
            StringBuilder trace = new StringBuilder();
            refused.traceTo((key, value) -> trace.append(value));
            try {
                RedditResolver.resolve(alias, refused);
                throw new AssertionError("A network refusal cannot identify a post");
            } catch (java.io.IOException failure) {
                check(calls[0] == 1 && failure.getMessage().contains("403") &&
                    failure.getMessage().contains("this connection") == (scenario < 2) &&
                    trace.toString().contains("network_policy") == (scenario < 2) &&
                    !trace.toString().contains("secret-link") && !failure.getMessage().contains("secret-link"),
                    "Classify only a bounded explicit Reddit denial and never expose the body");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        ControlProfile viewer = PublicControls.profile(REDDIT);
        check(viewer.matches(ControlProfile.Mark.VIEWER_PAGER, "fbp_vertical_pager") &&
            !viewer.matches(ControlProfile.Mark.VIEWER_PAGER, "feed_lazy_column") &&
            viewer.matches(ControlProfile.Mark.VIEWER_ROOT, "video_metadata") &&
            viewer.matches(ControlProfile.Mark.VIEWER_ACTIONS, "action_bar") &&
            viewer.matches(ControlProfile.Mark.ITEM_LABEL, "Post title, sample") &&
            !viewer.matches(ControlProfile.Mark.ITEM_LABEL, "42 comments") &&
            viewer.matches(ControlProfile.Mark.OBSTRUCTING_LAYER, "share_bottom_sheet"),
            "Separate a foreground Reddit post from a scrolling feed and its menus");
        String named = "https://www.reddit.com/r/example/comments/1abcd23/this_title/";
        PublicLink post = link(REDDIT, named + "?utm_source=bad", LINK, named);
        link(REDDIT, "https://old.reddit.com/comments/1abcd23/?share_id=secret", LINK);
        link(REDDIT, "https://reddit.com/gallery/1abcd23?ref=bad", LINK);
        link(REDDIT, "https://redd.it/1abcd23", LINK);
        PublicLink alias = link(REDDIT, "https://www.reddit.com/r/test/s/abcDe123?share_id=secret",
            "https://www.reddit.com/r/test/s/abcDe123");
        for (PublicLink failure : new PublicLink[]{post, alias}) {
            int[] calls = {0};
            PublicRequest noDns = new PublicRequest(u -> {
                calls[0]++;
                throw new java.net.UnknownHostException();
            });
            rejects(() -> RedditResolver.resolve(failure, noDns, ignored -> {
                throw new AssertionError("Do not render the same unresolved host again");
            }));
            check(calls[0] == 1, "One failed lookup per request");
        }
        Response[] redirect = new Response[1];
        PublicLink expanded = new PublicRequest(u -> redirect[0] = new Response(u, 302, "", LINK)).expand(alias);
        check(redirect[0].getRequestMethod().equals("GET") && redirect[0].closed, "One normal redirect request");
        networkRefusal(alias);
        for (int blocked : new int[]{403, 429}) {
            int[] reads = {0};
            PublicRequest client = new PublicRequest(u -> {
                reads[0]++;
                return new Response(u, blocked, "restricted", null);
            });
            rejects(() -> RedditResolver.resolve(alias, client, ignored -> {
                throw new AssertionError("Do not repeat a refused short-link request in a browser");
            }));
            check(reads[0] == 1, "Stop on explicit refusal");
        }
        check(expanded.key().equals(post.key()), "Resolve shared post");
        rejects(() -> new PublicRequest(u -> new Response(u, 302, "", "https://www.snapchat.com/")).expand(alias));
        PublicLink clip = link(REDDIT, BASE + "/?share_id=bad", BASE);
        PublicLink photo = link(REDDIT, PIC + "?utm_source=bad", PIC);
        link(REDDIT, "https://www.reddit.com/media?url=https%3A%2F%2Fi.redd.it%2Fabc123456.jpg", PIC);
        for (String url : new String[]{"https://reddit.com/r/space/", "https://www.reddit.com/user/creator",
                "https://evil.redd.it/abc123456.jpg", "https://www.reddit.com/media?url=https://other.org/a.jpg",
                "https://i.redd.it/photo.jpg/extra", "https://v.redd.it/abc123/../private",
                "https://www.reddit.com.attacker.test/comments/1abcd23"})
            check(PublicLink.parse(url) == null, "Reject wrong resource");
        check(!REDDIT.media("https://other.i.redd.it/photo.jpg"), "Exact hosting");
        check(PublicSource.supportsPairedTracks("reddit") && PublicSource.supportsPairedTracks("threads") &&
            !PublicSource.supportsPairedTracks("snapchat"), "DASH transfer gate");
        PublicRequest client = new PublicRequest(u -> {
            check(u.toString().equals(BASE + "/DASHPlaylist.mpd"), "Manifest must match selected clip");
            return new Response(u, 200, MPD, null);
        });
        Result v = RedditResolver.resolve(clip, client);
        check(v.candidates.size() == 1 && v.candidates.get(0).height == 1080 &&
            v.candidates.get(0).url.equals(BASE + "/CMAF_1080.mp4") &&
            v.candidates.get(0).audioUrl.equals(BASE + "/CMAF_AUDIO_128.mp4"), "Full size with best audio");
        check(RedditResolver.resolve(photo, client).photos.get(0).urls.get(0).equals(PIC), "Direct photo");
        check(RedditVideo.tracks(VID, MPD.replace(AUDIO, "</Period><Period>" + AUDIO), false).isEmpty(),
            "Never pair video and sound across separate periods");
        String silent = MPD.replace(AUDIO, "");
        check(RedditVideo.tracks(VID, silent, false).isEmpty(), "Missing required audio");
        check(RedditVideo.tracks(VID, silent, true).get(0).sourceSilent, "Silent source");
        check(RedditVideo.tracks(VID, "<!DOCTYPE MPD>" + MPD, true).isEmpty(), "No XML declaration expansion");
        check(RedditVideo.tracks(VID, MPD.replace("<BaseURL>", "<BaseURL>https://v.redd.it/other123/"), true).isEmpty(),
            "Never use the next clip");
        check(RedditVideo.tracks(VID, MPD.replace("<BaseURL>", "<BaseURL>https://attacker.test/"), true).isEmpty(),
            "Reject other hosts");
        check(RedditVideo.tracks(VID, MPD.replace("CMAF_AUDIO_128.mp4", "audio")
            .replace("CMAF_1080.mp4", "DASH_1080"), false).get(0).audioUrl.equals(BASE + "/audio"),
            "Legacy tracks without an extension");
        JSONObject selected = new JSONObject().put("id", post.id).put("author", "creator").put("url", PIC)
            .put("author_fullname", "t2_author").put("title", "title &amp; caption").put("created_utc", 1700000000.0);
        Result image = RedditResolver.listing(post, listing(selected), client);
        check(image.profileName.equals("creator") && image.photos.size() == 1 &&
            image.photos.get(0).urls.get(0).equals(PIC) && image.publishTimeSeconds == 1700000000, "Exact post");
        rejects(() -> RedditResolver.listing(post, listing(new JSONObject().put("id", "different")), client));
        rejects(() -> RedditResolver.listing(post, listing(new JSONObject().put("id", post.id).put("url", "https://other.test/pic.png")), client));
        JSONObject player = new JSONObject().put("dash_url", BASE + "/DASHPlaylist.mpd")
            .put("fallback_url", BASE + "/DASH_360.mp4").put("has_audio", true);
        selected.put("url", BASE).put("secure_media", new JSONObject().put("reddit_video", player));
        Result result = RedditResolver.listing(post, listing(selected), client);
        check(result.candidates.size() == 1 && result.videoId.equals(post.id), "Preserve post and direct media identities");
        player.put("fallback_url", "https://v.redd.it/wrong123/DASH_1080.mp4");
        rejects(() -> RedditResolver.listing(post, listing(selected), client));
        JSONObject metadata = new JSONObject().put("abcdef11", media("abcdef11")).put("abcdef22", media("abcdef22"));
        JSONObject album = new JSONObject().put("id", post.id).put("is_gallery", true).put("media_metadata", metadata)
            .put("gallery_data", new JSONObject().put("items", new JSONArray()
                .put(new JSONObject().put("media_id", "abcdef22")).put(new JSONObject().put("media_id", "abcdef11"))));
        Result gallery = RedditResolver.listing(post, listing(album), client);
        check(gallery.photos.size() == 2 && gallery.photos.get(0).urls.get(0).endsWith("abcdef22.jpg?x=1&y=2")
            && gallery.photos.get(1).width == 4608, "Gallery order and originals");
        metadata.remove("abcdef11");
        rejects(() -> RedditResolver.listing(post, listing(album), client));
        metadata.put("abcdef11", media("abcdef22"));
        rejects(() -> RedditResolver.listing(post, listing(album), client));
        String card = "<shreddit-post id='t3_1abcd23' author='creator' post-type='image' content-href='" + PIC + "'>";
        Result web = RedditResolver.resolve(post, new PublicRequest(u -> u.getPath().endsWith(".json") ?
            new Response(u, 403, "", null) : new Response(u, 200, card, null)));
        check(web.photos.size() == 1 && web.profileName.equals("creator"), "Public post envelope");
        rejects(() -> RedditPage.parse(post, card.replace("1abcd23", "1xxxx12"), client));
        rejects(() -> RedditPage.parse(post, "<img src='" + PIC + "'>", client));
        PhotoHeaderProbe.Size size = PhotoHeaderProbe.inspect(new byte[]{'G','I','F','8','9','a',0,2,0,1,0,0});
        check(size != null && size.width == 512 && size.height == 256, "Animated image dimensions");
        renderedPost(post, alias, client);
        publicEmbed(post, alias, client);
        System.out.println("RedditResolverTest passed");
    }
}
