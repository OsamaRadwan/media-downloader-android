package com.codex.mediadownloader;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

public final class FacebookMediaTest {
    private static final String ROOT = FacebookLinks.ROOT;
    private static final String CDN = "https://example.fbcdn.net/";
    private static final String REEL = ROOT + "/reel/11111111/";
    private static final String PHOTO = ROOT + "/photo/?fbid=22222222";
    private static final String POST = ROOT + "/Telescope/posts/33333333/";
    private static final String ALBUM = ROOT + "/media/set/?set=a.44444444";
    private static final String STORY = ROOT + "/stories/55555/UzpfSVNDOjEyMzQ1Njc4OQ==/";
    private static final String ALIAS = ROOT + "/share/r/AaBbCcDd/";

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static String script(Object value) {
        return "<script type=\"application/json\" data-sjs>" + value + "</script>";
    }
    private static String canonical(String url) {
        return "<link href='" + url + "' rel='canonical'/>";
    }
    private static FacebookPage page(String request, String html) throws Exception {
        return FacebookPage.parse(html, FacebookLinks.parse(request));
    }
    private static void unavailable(String request, String html, String reason) throws Exception {
        try {
            page(request, html).result();
            throw new AssertionError(reason);
        } catch (IOException expected) { }
    }
    private static JSONObject image(String file, int w, int h) throws org.json.JSONException {
        return new JSONObject().put("uri", CDN + file).put("width", w).put("height", h);
    }
    private static JSONObject photo(String id) throws org.json.JSONException {
        return new JSONObject().put("__typename", "Photo").put("id", id)
            .put("image", image(id + "_preview.jpg", 512, 256))
            .put("viewer_image", image(id + ".jpg", 4096, 2048))
            .put("profile_picture", image("avatar.jpg", 8192, 8192))
            .put("owner", new JSONObject().put("name", "Telescope").put("id", "12345678"))
            .put("suggestions", image("suggested.jpg", 12288, 8192));
    }
    private static JSONObject video(String id) throws org.json.JSONException {
        return new JSONObject().put("__typename", "Video").put("id", id)
            .put("width", 640).put("height", 360).put("playable_url", CDN + id + ".mp4")
            .put("thumbnailImage", image("thumb.jpg", 144, 90));
    }
    private static JSONObject attachment(JSONObject media) throws org.json.JSONException {
        return new JSONObject().put("styles", new JSONObject().put("attachment",
            new JSONObject().put("media", media)));
    }

    private static String representation(String file, String attributes) {
        return "<Representation " + attributes + "><BaseURL>" + CDN + file +
            "</BaseURL></Representation>";
    }
    private static String dash() {
        return "<MPD><Period><AdaptationSet contentType='video' mimeType='video/mp4'>" +
            representation("small.mp4", "width='1280' height='720' bandwidth='1900000'") +
            representation("hd.mp4", "width='2560' height='1440' bandwidth='3200000'") +
            representation("best.mp4", "width='2560' height='1440' bandwidth='4400000'") +
            "</AdaptationSet><AdaptationSet contentType='audio' mimeType='audio/mp4'>" +
            representation("low.m4a", "bandwidth='48000'") +
            representation("sound.m4a", "bandwidth='128000'") +
            "</AdaptationSet></Period></MPD>";
    }

    private static void videos() throws Exception {
        JSONObject record = video("11111111").put("videoDeliveryLegacyFields",
            new JSONObject().put("dash_manifest_xml_string", dash()))
            .put("creation_story", new JSONObject().put("creation_time", 1700000000L)
                .put("message", new JSONObject().put("text", "A star #Orion #سماء"))
                .put("actors", new JSONArray().put(new JSONObject()
                    .put("id", "87654321").put("username", "Observatory"))))
            .put("nested", video("99999999"));
        String html = canonical(REEL + "?fbclid=tracking") +
            "<meta property='og:title' content='10K views | Space &amp; time | Telescope'>" +
            script(new JSONObject().put("newContainer", new JSONArray().put(video("88888888"))
                .put(record).put(video("99999999"))));
        StreamResolver.Result result = page(ALIAS, html).result();
        check(result.platform.equals("facebook") && result.pageUrl.equals(REEL) &&
            "11111111".equals(result.videoId) && !result.isAlbum(), "Resolve a shared Reel");
        check(result.profileName.equals("Observatory") && result.accountId.equals("87654321") &&
            result.publishTimeSeconds == 1700000000L && result.postText.title.equals("Space & time") &&
            result.postText.hashtags.contains("#Orion") && result.postText.hashtags.contains("#سماء"),
            "Optional post metadata");
        check(result.coverUrl.equals(CDN + "thumb.jpg") &&
            result.cookies.getCookieStore().getCookies().isEmpty(), "Thumbnail, anonymous retrieval");
        StreamResolver.Candidate top = result.candidates.get(0);
        check(top.width == 2560 && top.height == 1440 && top.bitrate == 4400000 &&
            top.url.equals(CDN + "best.mp4") && top.audioUrl.equals(CDN + "sound.m4a"),
            "Best paired video and audio");
        check(result.candidates.size() == 3 && result.candidates.get(2).url.equals(CDN + "11111111.mp4"),
            "No duplicate quality, poster or neighbour");
        JSONObject embed = new JSONObject().put("video_id", "11111111")
            .put("sd_src", CDN + "sd.mp4").put("hd_src", CDN + "hd.mp4");
        StreamResolver.Result embedded = page(REEL, "<script>start({\"videoData\":[" +
            embed + "]});</script>").result();
        check(embedded.candidates.get(0).url.endsWith("/hd.mp4") && embedded.accountId.isEmpty(),
            "Embedded player and missing metadata");
        unavailable(REEL, script(video("99999999")), "Other video in feed");
        unavailable(REEL, canonical(ROOT + "/reel/99999999/") + script(record), "Canonical mismatch");
        unavailable(REEL, script(new JSONObject().put("suggested", record)), "Recommendation");
        unavailable(REEL, script(video("11111111").put("playable_url", "https://example.org/m.mp4")),
            "Foreign CDN");
        unavailable(REEL, script(video("11111111").put("is_live_streaming", true)), "Ongoing Live");
        unavailable(ALIAS, script(record), "Share token without exact redirect");
        unavailable(REEL, canonical(REEL) + "<meta property='og:image' content='" + CDN +
            "poster.jpg'>", "Poster used in place of a video");
    }

    private static void quality() throws Exception {
        FacebookMedia photos = new FacebookMedia("22222222", false);
        FacebookMedia more = new FacebookMedia("22222222", false);
        FacebookMedia movies = new FacebookMedia("11111111", true);
        StringBuilder dash = new StringBuilder("<MPD><Period><AdaptationSet contentType='video'>");
        for (int i = 0; i < 40; i++) {
            photos.addPicture(CDN + "size" + i + ".jpg", 640 + i, 360 + i);
            movies.read(new JSONObject().put("playable_url", CDN + "clip" + i + ".mp4")
                .put("width", 640 + i).put("height", 360 + i));
            if (i < 25) dash.append(representation("clip" + i + ".mp4",
                "width='" + (640 + i) + "' height='" + (360 + i) + "'"));
        }
        check(photos.photo(1).urls.get(0).endsWith("size39.jpg"), "Late full-size image");
        more.addPicture(CDN + "original.jpg", 4096, 2048);
        photos.merge(more);
        check(photos.photo(1).urls.size() == 24 && photos.photo(1).urls.get(0).endsWith("original.jpg"),
            "Bounded detail merge retains full size");
        check(movies.videos().size() == 32 && movies.videos().get(0).url.endsWith("clip39.mp4"),
            "Late full-sized video");
        movies.read(new JSONObject().put("has_audio", false));
        check(movies.videos().get(0).sourceSilent, "Later explicit silence for the same source");
        movies.read(new JSONObject().put("has_audio", true));
        check(!movies.videos().get(0).sourceSilent, "Contradictory audio declarations require audio");

        dash.append("</AdaptationSet></Period></MPD>");
        JSONObject only = new JSONObject().put("id", "11111111").put("dash_manifest", dash.toString());
        unavailable(REEL, script(only), "Video-only playlist is not evidence of silence");
        only.put("has_audio", false);
        StreamResolver.Result result = page(REEL, script(only)).result();
        StreamResolver.Candidate top = result.candidates.get(0);
        check(result.candidates.size() == 16 && top.url.endsWith("clip24.mp4") &&
            top.audioUrl.isEmpty() && top.sourceSilent, "Explicit silent DASH and highest rendition");
        unavailable(REEL, script(only) + script(new JSONObject().put("id", "11111111")
            .put("has_audio", true)), "A later audio declaration invalidates silent-only DASH");
        only.put("dash_manifest", dash.toString().replace("</Period>",
            "<AdaptationSet contentType='audio'><Representation><BaseURL>invalid</BaseURL>" +
            "</Representation></AdaptationSet></Period>"));
        unavailable(REEL, script(only), "Unavailable audio must never be marked silent");
    }

    private static JSONObject post(JSONArray rows, int count) throws org.json.JSONException {
        JSONObject group = new JSONObject().put("count", count).put("nodes", rows);
        JSONObject body = new JSONObject().put("all_subattachments", group);
        return new JSONObject().put("post_id", "33333333").put("attachments", new JSONArray()
            .put(new JSONObject().put("styles", new JSONObject().put("attachment", body))));
    }

    private static void photosAndAlbums() throws Exception {
        JSONObject target = photo("22222222");
        String html = canonical(PHOTO) + script(new JSONObject().put("current", target)
            .put("comments", photo("22222222").put("image", image("wrong.jpg", 16000, 16000)))
            .put("nextMedia", photo("99999999")));
        StreamResolver.Result photo = page(PHOTO, html).result();
        check(photo.isAlbum() && photo.photos.size() == 1 && photo.photos.get(0).width == 4096 &&
            photo.photos.get(0).height == 2048 && photo.photos.get(0).urls.size() == 2 &&
            photo.photos.get(0).urls.get(0).equals(CDN + "22222222.jpg"),
            "Photo ranks original above preview and excludes adjacent content");
        check(photo.accountId.equals("12345678") && photo.profileName.equals("Telescope"),
            "Photo owner");
        JSONArray rows = new JSONArray().put(new JSONObject().put("media", photo("123456")))
            .put(attachment(video("456789").put("has_audio", false)))
            .put(new JSONObject().put("node", photo("333999")));
        String albumPage = canonical(POST) + script(new JSONObject().put("value", post(rows, 3))
            .put("related", post(new JSONArray().put(photo("777777")), 1)));
        StreamResolver.Result mixed = page(POST, albumPage).result();
        check(mixed.albumItems.size() == 3 && mixed.photos.size() == 2 &&
            mixed.photos.get(1).index == 3 && "456789".equals(mixed.albumItems.get(1).sourceId) &&
            mixed.albumItems.get(1).video.get(0).sourceSilent &&
            "333999".equals(mixed.albumItems.get(2).sourceId), "Ordered photo, silent video, photo");
        StreamResolver.Result photoPost = page(POST, script(post(new JSONArray().put(target), 1))).result();
        StreamResolver.Result videoPost = page(POST, script(post(new JSONArray().put(video("5555555")), 1))).result();
        check(FacebookControls.acceptsResult("FACEBOOK_FEED", mixed) &&
            FacebookControls.acceptsResult("FACEBOOK_REEL", videoPost) &&
            FacebookControls.acceptsResult("FACEBOOK_PHOTO", photoPost) &&
            !FacebookControls.acceptsResult("FACEBOOK_REEL", photoPost) &&
            !FacebookControls.acceptsResult("FACEBOOK_VIDEO", photoPost) &&
            !FacebookControls.acceptsResult("FACEBOOK_PLAYER", photoPost) &&
            !FacebookControls.acceptsResult("FACEBOOK_PHOTO", videoPost),
            "Post permalink must deliver the type shown by the viewer");
        String alias = ROOT + "/Telescope/posts/pfbidAbCdEfGhIjKlMnOp/";
        check(page(alias, albumPage).result().videoId.equals("33333333"), "Opaque permalink");
        JSONObject album = new JSONObject().put("id", "44444444").put("media",
            new JSONObject().put("edges", rows).put("count", 3));
        check(page(ALBUM, script(album)).result().albumItems.size() == 3, "Explicit album");
        unavailable(POST, script(post(rows, 4)), "Partial album");
        JSONObject both = post(rows, 3);
        group(both).put("total_count", 4);
        unavailable(POST, script(both), "Conflicting count fields");
        unavailable(POST, script(set(3)) + script(set(4)), "Two different declared totals");
        unavailable(POST, script(set(2).put("post_id", "33333333")) + script(set(3)),
            "Partial description does not override an explicit count");
        unavailable(ALIAS, canonical(PHOTO) + script(target), "Video short link switched to photo");
        FacebookPage untrusted = page(PHOTO, canonical(PHOTO) +
            "<meta property='og:url' content='" + REEL + "'>" +
            "<meta property='og:title' content='Wrong title'>" + script(target));
        check(untrusted.complete() && untrusted.title.isEmpty(), "Mismatched social preview ignored");
        unavailable(POST, script(post(new JSONArray().put(target).put(target), 2)), "Repeated member");
        unavailable(POST, script(post(rows, 3)) + script(post(new JSONArray().put(target), 1)),
            "Conflicting ordered groups");
        unavailable(POST, script(post(rows, 3).put("post_id", "33333334")), "Next post");
        unavailable(PHOTO, script(photo("99999999")), "Neighbouring photo");
        unavailable(PHOTO, script(new JSONObject().put("id", "22222222")
            .put("avatar", image("avatar.jpg", 100, 100))), "Account photo substituted");
    }

    private static JSONObject group(JSONObject post) throws org.json.JSONException {
        return post.getJSONArray("attachments").getJSONObject(0).getJSONObject("styles")
            .getJSONObject("attachment").getJSONObject("all_subattachments");
    }

    private static JSONObject set(int count) throws org.json.JSONException {
        JSONObject partial = post(new JSONArray().put(photo("100001")).put(photo("100002")), count);
        partial.getJSONArray("attachments").getJSONObject(0).getJSONObject("styles")
            .getJSONObject("attachment").put("mediaset_token", "pcb.33333333");
        return partial;
    }

    private static FacebookPage prefix() throws Exception {
        FacebookPage result = page(POST, script(set(4)));
        check(!result.complete() && result.needsContinuation() && result.expectedSize() == 4,
            "Do not commit a truncated photo set");
        return result;
    }

    private static String neighbour(String key, String id) throws org.json.JSONException {
        return script(new JSONObject().put("__isMediaSet", "MediaContainerMediaSet")
            .put(key, new JSONObject().put("__typename", "Photo").put("id", id)));
    }

    private static FacebookPage detail(FacebookLinks.Link input, String set, String fault) throws Exception {
        int id = Integer.parseInt(input.id);
        String token = java.util.Base64.getEncoder().encodeToString(("mediaset:" +
            ("set".equals(fault) ? "pcb.000000" : set)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        JSONObject current = photo(input.id).put("container_story",
            new JSONObject().put("post_id", "post".equals(fault) ? "33333334" : "33333333"));
        current.put("default_mediaset", new JSONObject().put("nextMedia", photo("999999")));
        String data = script(new JSONObject().put("currMedia", current)
            .put("mediaset", new JSONObject().put("id", token)));
        data += neighbour("prevMediaBeforeNodeId", "prior".equals(fault) ? "111111" : "" + (id - 1));
        if (!"missing".equals(fault)) data += neighbour("nextMediaAfterNodeId",
            "loop".equals(fault) ? "100001" : id == 100004 && !"longer".equals(fault) ? "100001" : "" + (id + 1));
        if ("conflict".equals(fault)) data += neighbour("nextMediaAfterNodeId", "111111");
        return FacebookPage.parse(data, input, set);
    }

    private static void continuation() throws Exception {
        FacebookPage album = prefix();
        int[] lookups = {0};
        int remaining = FacebookAlbum.complete(album, (input, set) -> {
            lookups[0]++;
            check(set.equals("pcb.33333333") && input.id.equals("" + (100001 + lookups[0])),
                "Continue from final known row and use correct post set");
            return detail(input, set, "");
        });
        check(remaining == 1 && lookups[0] == 3 && album.complete() &&
            album.result().albumItems.size() == 4 &&
            album.result().albumItems.get(3).sourceId.equals("100004"), "Complete and reuse viewer details");
        check(FacebookAlbum.complete(album, (link, set) -> {
            throw new AssertionError("No extra walk for a full set");
        }) == 4, "Already complete");
        JSONObject anonymous = set(4);
        group(anonymous).remove("count");
        group(anonymous).put("page_info", new JSONObject().put("has_next_page", true));
        FacebookPage open = page(POST, script(anonymous));
        check(open.openEnded() && !open.complete(), "No count must not imply one additional item");
        FacebookAlbum.complete(open, (input, set) -> detail(input, set, ""));
        check(open.complete() && open.expectedSize() == 4 && open.items.size() == 4, "Reach actual set end");
        try {
            FacebookAlbum.complete(page(POST, script(anonymous)), (input, set) ->
                detail(input, set, "100004".equals(input.id) ? "missing" : ""));
            throw new AssertionError("Missing final navigation accepted without a count");
        } catch (IOException expected) { }
        for (String fault : new String[]{"set", "post", "prior", "missing", "loop", "longer", "conflict"}) {
            FacebookPage invalid = prefix();
            try {
                FacebookAlbum.complete(invalid, (input, set) -> detail(input, set, fault));
                throw new AssertionError("Accepted bad continuation " + fault);
            } catch (IOException expected) { }
        }
    }

    private static JSONObject tab(String id, JSONObject media) throws org.json.JSONException {
        return new JSONObject().put("id", id).put("attachments", new JSONArray().put(attachment(media)));
    }

    private static void stories() throws Exception {
        String exact = FacebookLinks.parse(STORY).id;
        JSONObject before = tab("UzpfSVNDOjEyMzQ1Njc4OA==", photo("11111111"));
        JSONObject after = tab("UzpfSVNDOjEyMzQ1Njc4Nw==", video("44444444"));
        for (boolean movie : new boolean[]{true, false}) {
            JSONObject current = tab(exact, movie ? video("33333333") : photo("22222222"));
            JSONObject set = new JSONObject().put("stories", new JSONObject()
                .put("nodes", new JSONArray().put(before).put(current).put(after)));
            StreamResolver.Result only = page(STORY, script(set)).result();
            check(only.videoId.equals(exact) && only.pageUrl.equals(STORY), "Exact Story identity");
            if (movie) check(only.candidates.size() == 1 && !only.isAlbum() &&
                only.candidates.get(0).url.equals(CDN + "33333333.mp4"), "Current video tab");
            else check(only.albumItems.size() == 1 && only.albumItems.get(0).sourceId.equals("22222222"),
                "Current photo tab");
        }
        unavailable(STORY, script(new JSONArray().put(before).put(after)), "No neighbouring Story fallback");
        unavailable(STORY, "<html>Log in to continue</html>", "Login wall");
        unavailable(STORY, script(before.put("permalink_url", STORY)), "Tab ID and permalink disagree");
        unavailable(STORY, canonical(STORY.replace("55555", "44444")) +
            script(tab(exact, photo("22222222"))), "Wrong Story owner");
        unavailable(STORY, canonical(POST) + script(tab(exact, photo("22222222"))), "Story to post");
        unavailable(STORY, script(new JSONObject().put("id", exact).put("attachments",
            new JSONArray().put(attachment(photo("22222222"))).put(attachment(video("33333333"))))),
            "Multiple items in a single tab");
    }

    private static String standaloneGrid(boolean more) throws org.json.JSONException {
        JSONArray rows = new JSONArray().put(new JSONObject().put("node", photo("100001")))
            .put(new JSONObject().put("node", photo("100002")));
        return script(new JSONObject().put("id", "44444444").put("__isMediaSet", "Album")
            .put("grid_media", new JSONObject().put("edges", rows)
                .put("page_info", new JSONObject().put("has_next_page", more))));
    }

    private static String albumTotal(int count) throws org.json.JSONException {
        return script(new JSONObject().put("id", "44444444").put("__isMediaSet", "Album")
            .put("media", new JSONObject().put("count", count))
            .put("contained_post_stories_feed", new JSONObject().put("count", 0)));
    }

    private static JSONObject albumNeighbour(int id) throws org.json.JSONException {
        JSONArray rows = new JSONArray();
        if (id > 0) rows.put(new JSONObject().put("node", photo(Integer.toString(id))));
        return new JSONObject().put("edges", rows);
    }

    private static FacebookPage albumView(FacebookLinks.Link input, String set, String fault) throws Exception {
        int current = Integer.parseInt(input.id);
        JSONObject next = albumNeighbour(current < 100004 ? current + 1 : 0);
        if ("duplicate".equals(fault)) next = albumNeighbour(current);
        if ("multiple".equals(fault)) next.getJSONArray("edges").put(new JSONObject().put("node", photo("700001")));
        JSONObject nav = new JSONObject().put("__isMediaSet", "Album")
            .put("id", "wrong".equals(fault) ? "55555555" : "44444444")
            .put("prevMedia", albumNeighbour("prior".equals(fault) ? current + 1 : current - 1))
            .put("nextMedia", next);
        if ("missing".equals(fault)) nav.remove("nextMedia");
        JSONObject photo = photo(input.id).put("default_mediaset", nav);
        JSONObject doc = new JSONObject().put("currMedia", photo);
        if (!"default".equals(fault)) doc.put("mediaset", nav);
        return FacebookPage.parse(script(doc), input, set);
    }

    private static void standaloneAlbums() throws Exception {
        String preview = standaloneGrid(true), total = albumTotal(4);
        for (String data : new String[]{preview + total, total + preview, preview}) {
            FacebookPage album = page(ALBUM, data);
            check(album.needsContinuation() && "a.44444444".equals(album.postSet()),
                "A standalone grid names its own album");
            int lookups = FacebookAlbum.complete(album, (link, set) -> albumView(link, set, ""));
            check(lookups == 1 && album.complete() && album.result().albumItems.size() == 4 &&
                album.result().albumItems.get(3).sourceId.equals("100004") &&
                ALBUM.equals(album.result().pageUrl), "Complete the exact album in order");
        }
        check(page(ALBUM, albumTotal(2) + standaloneGrid(false)).result().albumItems.size() == 2,
            "A complete standalone grid requires no continuation");
        for (String fault : new String[]{"wrong", "prior", "missing", "duplicate", "multiple", "default"}) {
            FacebookPage partial = page(ALBUM, total + preview);
            try {
                FacebookAlbum.complete(partial, (link, set) -> albumView(link, set, fault));
                throw new AssertionError("Unsafe standalone album navigation " + fault);
            } catch (IOException expected) { }
        }
        FacebookPage unknown = page(ALBUM, preview.replace("has_next_page", "unknown"));
        check(unknown.openEnded() && unknown.needsContinuation(), "Missing grid limits need confirmation");
        FacebookAlbum.complete(unknown, (link, set) -> albumView(link, set, ""));
        check(unknown.result().albumItems.size() == 4, "Confirm the end in the viewer");
        unavailable(ALBUM, standaloneGrid(false) + albumTotal(4), "Last page contradicts a later total");
        unavailable(ALBUM, albumTotal(4) + standaloneGrid(false), "Last page contradicts an earlier total");
        unavailable(ALBUM, preview + albumTotal(2), "Next page conflicts with final total");
        unavailable(ALBUM, albumTotal(4) + preview + albumTotal(5), "Conflicting totals");
        unavailable(ALBUM, albumTotal(101) + preview, "Over album limit");
        unavailable(ALBUM, total + preview.replace("44444444", "55555555"), "Unrelated grid");
        unavailable(ALBUM, total + preview.replace("grid_media", "recommended_media"), "Recommended photos");
    }

    private static void sharedPosts() throws Exception {
        String outer = ROOT + "/Observatory/posts/600001/";
        JSONObject original = post(new JSONArray().put(photo("123456")).put(video("654321")), 2)
            .put("message", "original caption").put("__typename", "Story");
        JSONObject parent = new JSONObject().put("post_id", "600001")
            .put("attached_story", original).put("message", "outer caption");
        StreamResolver.Result result = page(outer, script(new JSONArray().put(post(
            new JSONArray().put(photo("777777")), 1).put("post_id", "800001")).put(parent))).result();
        check(result.videoId.equals("600001") && result.pageUrl.equals(outer) &&
            result.postText.description.equals("outer caption") && result.albumItems.size() == 2 &&
            result.albumItems.get(0).sourceId.equals("123456") &&
            result.albumItems.get(1).sourceId.equals("654321"), "Only the embedded post supplies media");
        String alias = ROOT + "/Telescope/posts/pfbidAbCdEfGhIjKlMnOp/";
        JSONObject stub = new JSONObject().put("id", "StoryObject12345").put("permalink_url", alias);
        String first = script(new JSONObject().put("post_id", "600001").put("attached_story", stub));
        unavailable(outer, first + script(parent), "An alias alone is not evidence for a different number");
        original.put("id", "StoryObject12345");
        for (String data : new String[]{first + script(parent), script(parent) + first}) {
            check(page(outer, data).result().albumItems.size() == 2, "Link two projections by stable story ID");
        }
        original.remove("id");
        original.put("url", alias);
        check(page(outer, first + script(parent)).result().albumItems.size() == 2,
            "The same permalink links an alias to a numeric original");
        JSONObject conflicting = new JSONObject().put("post_id", "600001").put("attached_story",
            new JSONObject().put("url", alias).put("post_id", "800002"));
        unavailable(outer, script(parent) + script(conflicting), "A shared alias cannot hide two numeric IDs");
        original.remove("url");
        // Facebook may deliver the album prefix before it names the original numerically.
        JSONObject preview = set(4).put("id", "StoryObject12345").put("permalink_url", alias);
        preview.remove("post_id");
        String previewOnly = script(new JSONObject().put("post_id", "600001").put("attached_story", preview));
        String identityOnly = script(new JSONObject().put("post_id", "600001").put("attached_story",
            new JSONObject().put("id", "StoryObject12345").put("post_id", "33333333")));
        for (String sequence : new String[]{previewOnly + identityOnly, identityOnly + previewOnly}) {
            FacebookPage projected = page(outer, sequence);
            check(projected.needsContinuation() && "pcb.33333333".equals(projected.postSet()),
                "Use the verified original even when its ID follows the photo prefix");
            FacebookAlbum.complete(projected, (input, token) -> detail(input, token, ""));
            check(projected.result().albumItems.size() == 4 && projected.result().pageUrl.equals(outer),
                "Keep the outer link and the full ordered set");
        }
        unavailable(outer, previewOnly, "A media set cannot establish the original post by itself");
        unavailable(outer, previewOnly + identityOnly.replace("33333333", "77777777"),
            "A later, unrelated post number cannot unlock the preview set");
        unavailable(outer, previewOnly + previewOnly.replace("pcb.33333333", "pcb.44444444") + identityOnly,
            "Contradictory preview sets must not be combined");
        JSONObject partial = set(4);
        JSONObject nested = new JSONObject().put("post_id", "33333333").put("comet_sections",
            new JSONObject().put("content", new JSONObject().put("story", partial)));
        JSONObject wrapper = new JSONObject().put("post_id", "600001").put("attached_story", nested);
        FacebookPage ordered = page(outer, script(wrapper));
        check(ordered.needsContinuation() && ordered.postSet().equals("pcb.33333333"),
            "A shared album belongs to the original post set");
        FacebookAlbum.complete(ordered, (input, token) -> detail(input, token, ""));
        check(ordered.result().albumItems.size() == 4 && ordered.result().videoId.equals("600001"),
            "Keep the requested post identity while completing its embedded set");
        unavailable(outer, script(new JSONObject().put("post_id", "600001").put("related", original)),
            "Another post on the page is not an embedded post");
        unavailable(outer, script(parent) + script(new JSONObject().put("post_id", "600001")
            .put("attached_story", new JSONObject().put("post_id", "900001"))), "Ambiguous original");
        unavailable(outer, script(wrapper.put("attached_story", nested.put("post_id", "55555555"))),
            "Conflicting embedded identity");
        try {
            page(outer, script(wrapper.put("message", "Private sample content")));
            throw new AssertionError("Conflicting primary and nested IDs");
        } catch (IOException expected) {
            String diagnostic = String.valueOf(expected.getCause());
            check(diagnostic.contains("nested_original") && diagnostic.contains("kind=POST") &&
                !diagnostic.contains("55555555") && !diagnostic.contains("33333333") &&
                !diagnostic.contains("600001") && !diagnostic.contains("Private") &&
                !diagnostic.contains("https:"), "Only structural data in diagnostics");
        }
        unavailable(outer, script(new JSONObject().put("post_id", "600001").put("attached_story",
            post(new JSONArray().put(photo("123456")), 3))), "Incomplete shared media");
        unavailable(STORY, script(new JSONObject().put("id", FacebookLinks.parse(STORY).id)
            .put("attached_story", original)), "No recursive Story fallback");
    }

    private static JSONObject reference(String id, String type) throws org.json.JSONException {
        return new JSONObject().put("__typename", type).put("id", id);
    }

    private static void splitMedia() throws Exception {
        JSONObject small = reference("221100", "Photo").put("image", image("small.jpg", 180, 135));
        JSONObject clip = reference("332200", "Video");
        JSONArray members = new JSONArray().put(attachment(small)).put(attachment(clip));
        JSONObject selected = post(members, 2).put("message", "selected post");
        JSONObject full = photo("221100").put("message", "never replace the parent text");
        JSONObject movie = video("332200").put("dash_manifest", dash());
        String unrelated = script(new JSONObject().put("recommendations", photo("221100")
            .put("wrong", image("wrong.jpg", 8192, 8192))).put("data", video("443300")));
        for (String html : new String[]{
                script(full) + script(selected) + unrelated + script(movie),
                script(movie) + script(full) + script(selected),
                script(new JSONObject().put("debug_label", "33333333").put("data", full)) +
                    script(selected) + script(movie),
                script(new JSONObject().put("payload", new JSONArray().put(movie).put(selected).put(full)))}) {
            StreamResolver.Result result = page(POST, html).result();
            check(result.videoId.equals("33333333") && result.postText.description.equals("selected post") &&
                result.albumItems.size() == 2 && result.photos.get(0).width == 4096 &&
                result.photos.get(0).urls.get(0).equals(CDN + "221100.jpg") &&
                result.albumItems.get(1).sourceId.equals("332200") &&
                result.albumItems.get(1).video.get(0).audioUrl.equals(CDN + "sound.m4a"),
                "Join exact detached media without replacing the ordered parent");
        }
        JSONObject set = new JSONObject().put("album_id", "44444444").put("photos",
            new JSONObject().put("edges", members).put("count", 2));
        check(page(ALBUM, script(set) + script(new JSONArray().put(full).put(movie)))
            .result().albumItems.size() == 2, "Standalone album with detached assets");
        String tabId = FacebookLinks.parse(STORY).id;
        String selectedTab = script(tab(tabId, clip));
        check(page(STORY, script(video("555999")) + selectedTab + script(movie))
            .result().candidates.get(0).url.equals(CDN + "best.mp4"), "Exact detached Story media");
        for (JSONObject wrong : new JSONObject[]{video("123456"), photo("332200"),
                new JSONObject().put("suggested", movie), new JSONObject().put("comments", movie),
                tab("OtherTab00000", movie), post(new JSONArray().put(movie), 1),
                video("332200").put("is_live_streaming", true),
                video("332200").put("video_id", "999999")}) {
            unavailable(STORY, selectedTab + script(wrong), "Unrelated media joined to Story");
        }
        unavailable(POST, script(selected) + script(new JSONObject().put("related", movie)),
            "A recommended clip must not complete a partial album");
        unavailable(POST, script(full) + script(movie), "No parent membership");
        unavailable(POST, script(post(members, 3)) + script(full) + script(movie),
            "Detached records cannot change the declared count");
    }

    private static void scriptFormats() throws Exception {
        String payload = new JSONArray().put(video("990011")).put(video("11111111")).toString();
        for (String body : new String[]{"window.state = " + payload + ";", "for (;;);" + payload,
                "window['renamed-state'] = " + payload + ";",
                "window.viewer = JSON.parse(" + JSONObject.quote(payload) + ");",
                "JSON.parse('" + payload.replace("\\", "\\\\") + "')"}) {
            StreamResolver.Result result = page(REEL, "<SCRIPT>" + body + "</SCRIPT>").result();
            check(result.candidates.size() == 1 && result.candidates.get(0).url.endsWith("/11111111.mp4"),
                "Exact video from a wrapped JSON array");
        }
        check(page(ALIAS, canonical(ALIAS) + "<meta property='og:url' content='" + REEL + "'>" +
            script(video("11111111"))).result().pageUrl.equals(REEL),
            "A self-referential short canonical can still name an exact public URL");
        unavailable(ALIAS, canonical(ROOT + "/share/r/OtherItem/") +
            "<meta property='og:url' content='" + REEL + "'>" + script(video("11111111")),
            "A different short link cannot authorize the page preview");
        unavailable(REEL, "<script>window.state = JSON.parse(load('" + payload + "'))</script>",
            "Never evaluate an expression as player data");
        unavailable(REEL, "<script>JSON.parse(" + JSONObject.quote(payload) + " + extension)</script>",
            "Do not trust concatenated script data");
    }

    private static void audioEvidence() throws Exception {
        String manifest = "<MPD><Period><AdaptationSet contentType='video'>" +
            representation("silent.mp4", "width='1280' height='720'") + "</AdaptationSet></Period></MPD>";
        JSONObject track = reference("11111111", "Video").put("dash_manifest", manifest);
        JSONObject silent = reference("11111111", "Video").put("has_audio", false);
        JSONObject loud = reference("11111111", "Video").put("has_audio", true);
        check(page(REEL, script(track) + script(silent)).result().candidates.get(0).sourceSilent,
            "A later explicit silence declaration should allow the same video-only manifest");
        unavailable(REEL, script(track) + script(silent) + script(loud), "Contradictory late audio");
        unavailable(REEL, script(track) + script(silent.put("id", "123456")), "Silence for another video");
        StringBuilder crowded = new StringBuilder(script(video("11111111")));
        for (int group = 0; group < 2; group++) {
            StringBuilder variants = new StringBuilder("<MPD><Period><AdaptationSet contentType='video'>");
            for (int i = 0; i < 16; i++)
                variants.append(representation("unpaired-" + group + "-" + i + ".mp4",
                    "width='1920' height='1080' bandwidth='" + (50000 + i) + "'"));
            variants.append("</AdaptationSet></Period></MPD>");
            crowded.append(script(reference("11111111", "Video").put("dash_manifest", variants.toString())));
        }
        StreamResolver.Result valid = page(REEL, crowded.toString()).result();
        check(valid.candidates.size() == 1 && valid.candidates.get(0).url.endsWith("/11111111.mp4"),
            "Unconfirmed silent options cannot evict a playable source");
        unavailable(POST, script(post(new JSONArray().put(video("11111111")
            .put("is_live_streaming", true)), 1)), "Active broadcast in feed attachment");
    }

    public static void main(String[] args) throws Exception {
        videos();
        quality();
        photosAndAlbums();
        stories();
        continuation();
        splitMedia();
        scriptFormats();
        audioEvidence();
        sharedPosts();
        standaloneAlbums();
        System.out.println("Facebook public media and Story identity tests passed");
    }
}
