package com.codex.mediadownloader;

import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.StreamResolver.*;

/** The parent, a neighboring reply and the selected nested reply each have a different photo. */
public final class RedditCommentTest {
    private static final String BASE = "https://www.reddit.com/r/example/comments/1abcd23/";
    private static final String LINK = BASE + "comment/miyzu3n/";
    private static final String ORIGINAL = "https://i.redd.it/selected1234.jpeg";
    private static final String FULL = "https://preview.redd.it/title-v0-selected1234.jpeg?width=4032&amp;format=pjpg&amp;s=abc";
    private static final String IMAGE = "<figure class='rte-media'><a href='" + FULL +
        "'><img src='" + FULL + "' width='240' height='auto' srcset='https://preview.redd.it/wrong1234.jpeg?width=320 1x'></a></figure>";
    private static final String BODY = "<div id='t1_miyzu3n-post-rtjson-content'>My #photo " + IMAGE + "</div>";
    private static final String ALIAS = "https://www.reddit.com/r/example/s/ShortCode01";

    private static String embed() throws Exception {
        JSONObject data = new JSONObject().put("post", new JSONObject().put("id", "t3_1abcd23")
                .put("url", "https://i.redd.it/parent1234.png").put("type", "image"))
            .put("comment", new JSONObject().put("id", "t1_miyzu3n").put("post_id", "t3_1abcd23")
                .put("parent_id", "t1_abcdefg").put("type", "comment").put("created_timestamp", 1742564269326L));
        return "<shreddit-screenview-data data='" + data + "'></shreddit-screenview-data>" +
            "<a href='https://www.reddit.com/user/replyAuthor/?utm_source=embed' data-testid='user-name'></a>" +
            "<embed-event-handler id='t1_miyzu3n' link='" + BASE + "post_title/miyzu3n/'></embed-event-handler>" +
            "<img src='https://i.redd.it/parent1234.png'>" +
            BODY.replace("miyzu3n", "abcdefg").replace("selected1234", "sibling123") + BODY;
    }

    private static void identity(PublicLink selected) throws Exception {
        for (String url : new String[]{BASE + "post_title/MIYZU3N?context=3#other", BASE + "_/miyzu3n",
                BASE + "?comment=t1_miyzu3n&utm_source=app", LINK + "?comment_id=miyzu3n",
                LINK.replace("www.", "old.") + "?share_id=private"})
            check(link(PublicSource.REDDIT, url, LINK).key().equals(selected.key()), "Comment link variant");
        String simple = "https://www.reddit.com/comments/1abcd23/comment/miyzu3n/";
        check(link(PublicSource.REDDIT, "https://redd.it/1abcd23?comment=miyzu3n", simple).key()
            .equals(selected.key()), "Community-free comment");
        check(SharedPostLink.fromText(simple + " " + LINK).equals(LINK), "Prefer the complete path");
        String longId = "19abc123def45";
        String modern = BASE + "comment/" + longId + "/";
        PublicLink reply = link(PublicSource.REDDIT, BASE + "post_name/" + longId, modern);
        check(SharedPostLink.fromText(BASE + "?comment_id=t1_" + longId).equals(modern) &&
            DownloadIdentity.fromResolved("reddit", reply.id).equals(reply.key()) &&
            DownloadRetry.retryUrl(ALIAS, modern, reply.id, BASE).equals(modern),
            "Keep a long native comment ID through share, matching and retry");
        check(PublicLink.parse(BASE + "comment/012345678901234567890123456789012/") == null,
            "Discard oversized IDs without falling back to the post");
        check(SharedPostLink.fromText(LINK + " " + BASE) == null, "Comment and post are different");
        check(SharedPostLink.fromText(LINK + " " + LINK.replace("miyzu3n", "another")) == null,
            "Two comments are ambiguous");
        for (String bad : new String[]{LINK + "?comment=another", BASE + "?comment=", BASE + "?comment=bad!",
                BASE + "?comment=miyzu3n&comment=another", LINK + "more/", LINK.replace("www.", "evil.")})
            check(PublicLink.parse(bad) == null, "Reject conflicting and invalid links");
        check(!RedditPage.allowed(selected, BASE) && !RedditPage.allowed(selected, LINK.replace("miyzu3n", "another")),
            "Do not navigate from a reply to its parent or sibling");
        String alias = MediaLinks.key(ALIAS);
        check(!DownloadIdentity.matches(selected.key(), "", BASE, BASE, "1abcd23"), "Saved parent");
        check(!DownloadIdentity.matches(alias, "", BASE, ALIAS, "1abcd23"), "Recheck legacy short-link result");
        check(!DownloadIdentity.matches(alias, selected.key(), BASE, ALIAS, "1abcd23"), "Never reuse the parent file");
        check(DownloadIdentity.matches(alias, MediaLinks.key(BASE), BASE, ALIAS, "1abcd23"), "Existing actual post");
        check(DownloadIdentity.matches(alias, "", LINK, ALIAS, selected.id), "Same short comment link");
        check(DownloadIdentity.matches(selected.key(), "", LINK, ALIAS, selected.id), "Same full comment link");
        check(DownloadRetry.url(ALIAS, LINK).equals(LINK) &&
            DownloadRetry.retryUrl(ALIAS, LINK, selected.id, BASE).equals(LINK), "Retry the verified comment");
    }

    private static void embedded(PublicLink selected) throws Exception {
        String html = embed();
        int[] calls = {0};
        PublicRequest pages = new PublicRequest(url -> {
            ++calls[0];
            if (url.toString().equals(ALIAS))
                return new Response(url, 301, "", BASE + "post_title/miyzu3n/?share_id=secret");
            check(url.toString().equals(LINK.replace("www.", "embed.")), "Only read the requested comment");
            return new Response(url, 200, html, null);
        });
        Result result = RedditResolver.resolve(PublicLink.parse(ALIAS), pages);
        PublicResolver.validate(selected, result, 1);
        rejects(() -> PublicResolver.validate(PublicLink.parse(BASE), result, 1));
        check(calls[0] == 2 && result.pageUrl.equals(LINK) && result.photos.size() == 1 &&
            result.albumItems.size() == 1 && result.candidates.isEmpty(), "One exact comment photo");
        check("replyAuthor".equals(result.profileName) && result.publishTimeSeconds == 1742564269 &&
            result.postText.description.equals("My #photo"), "Use only comment metadata");
        String modern = "19abc123def45";
        Result longReply = RedditResolver.resolve(PublicLink.parse(ALIAS), new PublicRequest(u ->
            u.toString().equals(ALIAS) ? new Response(u, 301, "", BASE + "comment/" + modern + "?utm_source=android") :
                new Response(u, 200, html.replace("miyzu3n", modern), null)));
        check(longReply.pageUrl.equals(LINK.replace("miyzu3n", modern)) && longReply.photos.size() == 1 &&
            longReply.photos.get(0).urls.get(0).equals(ORIGINAL), "Long reply from the native share redirect");
        PhotoCandidate photo = result.photos.get(0);
        check(photo.urls.size() == 2 && photo.urls.get(0).equals(ORIGINAL) &&
            photo.urls.get(1).equals(PublicData.entity(FULL)), "Prefer original, keep full-size backup");
        check(photo.width == 4032 && RedditComment.fullSize(photo, 4032, 3024) &&
            !RedditComment.fullSize(photo, 320, 240), "Reject the inline thumbnail");
        PhotoStreamProbe.Plan plan = PhotoStreamProbe.plan(photo, "reddit", result.pageUrl, result.cookies,
            u -> {throw new AssertionError("Unexpected preflight request");});
        check(plan.requests == 0 && plan.choices.get(0).url.equals(ORIGINAL), "Original first, no duplicate transfer");
        Response redirect = new Response(new URL(ORIGINAL), 302, "", "https://i.redd.it/parent1234.jpeg");
        redirect.setUseCaches(false);
        redirect.setReadTimeout(5000);
        rejects(() -> PublicMediaRedirects.open(redirect, LINK, u -> {throw new AssertionError("Wrong attachment");}));
        for (String wrong : new String[]{html.replace("t3_1abcd23", "t3_other01"),
                html.replace("post_title/miyzu3n", "post_title/abcdefg"), html.replace("id='t1_miyzu3n'", "id='t1_abcdefg'"),
                html.replace(BODY, BODY.replace(IMAGE, "no attachment")), html + BODY, html.replace(BODY, BODY.replace(IMAGE, IMAGE + IMAGE)),
                html.replace(BODY, BODY.replace(IMAGE, BODY.replace("miyzu3n", "other123").replace("selected1234", "sibling123"))),
                html.replace(BODY, BODY.replace(IMAGE, "<SHREDDIT-POST>" + IMAGE + "</SHREDDIT-POST>")),
                html.replace(BODY, BODY.replace(IMAGE, IMAGE + "<FIGURE></FIGURE>")),
                html.replace("preview.redd.it", "preview.redd.it.example.org"),
                html.replace("src='" + FULL, "src='" + FULL.replace("selected1234", "other1234"))})
            rejects(() -> RedditResolver.resolve(selected, new PublicRequest(u -> {
                check(u.getHost().equals("embed.reddit.com"), "Never fall back to the post");
                return new Response(u, 200, wrong, null);
            })));
        check(RedditPage.rendered(PublicLink.parse(ALIAS), new JSONObject().put("location", LINK)
            .put("id", "t3_1abcd23").put("href", "https://i.redd.it/parent1234.png"), pages)
            .photos.get(0).urls.get(0).equals(ORIGINAL), "Browser short-link fallback follows the reply");
    }

    private static void viewerShare() throws Exception {
        String preview = "https://preview.redd.it/selected1234.jpeg?utm_medium=android_app&utm_source=share" +
            "&width=640&auto=webp&s=example";
        PublicLink image = link(PublicSource.REDDIT, preview, ORIGINAL);
        check(image.id.equals("img_selected1234") && image.key().equals(DownloadIdentity.fromUrl(ORIGINAL)) &&
            SharedPostLink.fromText(preview).equals(ORIGINAL), "A viewer share identifies the original, never the preview");
        link(PublicSource.REDDIT, PublicData.entity(FULL), ORIGINAL);
        link(PublicSource.REDDIT, "https://www.reddit.com/media?url=https%3A%2F%2Fpreview.redd.it%2Fselected1234.jpeg%3Fwidth%3D320", ORIGINAL);
        Result result = RedditResolver.resolve(image, new PublicRequest(u -> {
            throw new AssertionError("A selected attachment needs no short-link redirect");
        }));
        check(result.photos.size() == 1 && result.photos.get(0).urls.size() == 1 &&
            ORIGINAL.equals(result.photos.get(0).urls.get(0)) && ORIGINAL.equals(result.pageUrl),
            "Viewer image uses one clean original");
        for (String bad : new String[]{
                preview.replace("preview.redd.it", "external-preview.redd.it"),
                preview.replace("preview.redd.it", "preview.redd.it.example.org"),
                preview.replace("selected1234", "a/b"), preview.replace("selected1234", "a%2Fb"),
                preview.replace(".jpeg", ".mp4"), preview.replace("selected1234", "a"),
                preview.replace("selected1234", "abc-xyz"), preview + "#unrelated"})
            check(PublicLink.parse(bad) == null, "Never accept an unrelated preview");
        check(SharedPostLink.fromText(preview + " " + LINK) == null, "Do not combine a reply and another image");
        Response redirect = new Response(new URL(ORIGINAL), 302, "", "https://i.redd.it/another1234.jpeg");
        redirect.setReadTimeout(5000);
        rejects(() -> PublicMediaRedirects.open(redirect, ORIGINAL, u -> {
            throw new AssertionError("The viewer must keep its selected asset");
        }));
        try {
            RedditResolver.resolve(PublicLink.parse(ALIAS), new PublicRequest(u -> new Response(u, 403, "", null)));
            throw new AssertionError("A refused short URL must not download the post");
        } catch (java.io.IOException blocked) {
            check(blocked.getMessage().contains("download arrow") && blocked.getMessage().contains("403"),
                "Show how to open the attachment directly when the short URL cannot be read");
        }
    }

    private static void listing(PublicLink selected) throws Exception {
        JSONObject metadata = new JSONObject().put("selected1234", RedditResolverTest.media("selected1234"));
        JSONObject target = new JSONObject().put("id", "miyzu3n").put("name", "t1_miyzu3n")
            .put("link_id", "t3_1abcd23").put("parent_id", "t1_another").put("author", "replyAuthor")
            .put("body", "Hello ![img](selected1234)").put("media_metadata", metadata);
        JSONArray rows = new JSONArray().put(new JSONObject().put("kind", "t3")
            .put("data", new JSONObject().put("id", "1abcd23").put("url", RedditResolverTest.PIC)))
            .put(new JSONObject().put("kind", "t1").put("data", target));
        JSONObject listing = new JSONObject().put("data", new JSONObject().put("children", rows));
        Result result = RedditResolver.resolve(selected, new PublicRequest(u -> {
            if (u.getHost().equals("embed.reddit.com")) return new Response(u, 200, "<html/>", null);
            check(u.toString().equals("https://www.reddit.com/api/info.json?id=t1_miyzu3n&raw_json=1"),
                "Fallback never reads the post listing");
            return new Response(u, 200, listing.toString(), null);
        }));
        PhotoCandidate photo = result.photos.get(0);
        check(photo.urls.get(0).equals("https://i.redd.it/selected1234.jpg") &&
            result.postText.description.equals("Hello") && RedditComment.fullSize(photo, 4608, 3456) &&
            !RedditComment.fullSize(photo, 2560, 1920), "Listing original, dimensions and caption");
        for (String field : new String[]{"link_id", "name", "id", "body"}) {
            String value = target.getString(field);
            target.put(field, field.equals("body") ? "[removed]" : "other123");
            rejects(() -> RedditComment.listing(selected, listing));
            target.put(field, value);
        }
        metadata.put("other123", RedditResolverTest.media("other123"));
        rejects(() -> RedditComment.listing(selected, listing));
        metadata.remove("other123");
        rows.put(rows.getJSONObject(1));
        rejects(() -> RedditComment.listing(selected, listing));
    }

    private static void nativeCommentShare() throws Exception {
        String first = "Comment by test, 6 days ago, ![img](selected1234)";
        String second = "Comment by other, 2 days ago, ![img](second12345)";
        String asset = "https://i.redd.it/selected1234";
        for (String invalid : new String[]{null, "", "![img](selected1234)", first.replace("Comment", "Post"),
            first + " ![img](other1234)", first.replace("selected1234", "not/an/id"),
            first.replace("!", "> !"), first.replace("!", "\\!"), first.replace("img", "gif")})
            check(RedditReplyShare.attachment(invalid) == null, "Only a single selected reply picture");

        RedditReplyShare flow = new RedditReplyShare();
        flow.menu(first, 9, 1);
        flow.uncovered(9, 10);
        flow.sheet(9, 50);
        flow.uncovered(9, 75);
        flow.preview(ALIAS + "?tracking=discard", 11, 90);
        check(flow.consume(ALIAS, 100).equals(asset) && flow.consume(ALIAS, 101).equals(ALIAS),
            "Consume the exact visible share only once");
        for (int test = 0; test < 7; ++test) {
            flow.menu(first, 9, 1);
            flow.sheet(9, 40);
            flow.loadingPreview(11, 100);
            flow.loadingPreview(11, 107);
            if (test == 3) flow.loadingPreview(12, 109);
            if (test == 4) flow.sheet(9, 111);
            if (test != 1) flow.preview(ALIAS, test == 2 ? 12 : 11, test == 6 ? 60_005 : 160);
            if (test == 5) flow.loadingPreview(11, 200);
            check(flow.consume(ALIAS, test == 6 ? 60_009 : 205).equals(test == 0 ? asset : ALIAS),
                "Only a visible same-window link completes a loading preview " + test);
        }
        for (int test = 0; test < 12; test++) {
            flow.menu(first, 9, 1);
            if (test == 0) flow.clear();
            if (test == 1) flow.menu("Comment by test, 1 day ago, text", 9, 4);
            if (test == 2) { flow.uncovered(9, 4); flow.uncovered(9, 401); }
            if (test != 3) flow.sheet(test == 4 ? 10 : 9, test == 2 ? 460 : 500);
            if (test == 5) flow.uncovered(12, 505);
            if (test != 6) flow.preview(test == 7 ? LINK : test == 8 ? ALIAS + "xyz" : ALIAS, 11, 510);
            if (test == 9) flow.preview(ALIAS, 12, 511);
            if (test == 10) flow.preview(ALIAS + "5", 11, 511);
            check(flow.consume(ALIAS, test == 11 ? 60_001 : 530).equals(ALIAS),
                "Discard missing, interrupted, stale or ambiguous handoffs " + test);
        }
        flow.menu(first, 9, 1);
        flow.menu(second, 9, 2);
        flow.sheet(9, 5);
        flow.preview(ALIAS, 11, 6);
        check(flow.consume(ALIAS, 7).equals("https://i.redd.it/second12345"), "Newest selected reply");
        verifyAttachmentTap(asset);
        verifyAttachmentTap(PublicLink.redditGifUrl("storyGIF12345"));
        PublicLink key = PublicLink.parse(asset);
        check(key.key().equals(PublicLink.parse(ORIGINAL).key()), "Viewer and menu share one duplicate key");
        for (String ext : new String[]{"jpeg", "jpg", "png", "webp", "gif"}) {
            String full = asset + "." + ext;
            java.util.List<Response> lookups = new java.util.ArrayList<>();
            Result result = RedditResolver.resolve(key, new PublicRequest(url -> {
                check(url.toString().startsWith(asset + "."), "No post, alias or neighboring picture lookup");
                Response reply = new Response(url, full.equals(url.toString()) ? 200 : 404, "", null);
                reply.contentType = "image/" + ("jpg".equals(ext) ? "jpeg" : ext);
                lookups.add(reply);
                return reply;
            }));
            check(lookups.size() <= 5 && full.equals(result.pageUrl) &&
                result.photos.size() == 1 && result.photos.get(0).urls.size() == 1 &&
                full.equals(result.photos.get(0).urls.get(0)), "Original with confirmed extension");
            PublicResolver.validate(key, result, 0);
            for (Response reply : lookups) {
                String path = reply.getURL().getPath();
                String type = path.substring(path.lastIndexOf('.') + 1);
                check(reply.closed && "HEAD".equals(reply.getRequestMethod()) &&
                    ("image/" + ("jpg".equals(type) ? "jpeg" : type)).equals(reply.getRequestProperty("Accept")),
                    "Request image headers rather than the HTML viewer");
            }
        }
        for (int code : new int[]{200, 301, 403, 429, 503, 404}) {
            int[] count = {0};
            rejects(() -> RedditResolver.resolve(key, new PublicRequest(url -> {
                count[0]++;
                Response reply = new Response(url, code, "", "https://i.redd.it/other1234.jpeg");
                reply.contentType = "text/html";
                return reply;
            })));
            check(count[0] == (code == 404 ? 5 : 1), "Only a missing file allows a different format");
        }
    }

    private static void hostedReplyGif() throws Exception {
        String summary = "Comment by tester, 4 days ago, ![gif](giphy|CaseSensitive123Ab)";
        String url = "https://media.giphy.com/media/CaseSensitive123Ab/giphy.gif";
        RedditReplyShare flow = new RedditReplyShare();
        flow.menu(summary, 9, 1);
        flow.sheet(9, 25);
        flow.loadingPreview(10, 30);
        flow.preview(ALIAS, 10, 100);
        check(url.equals(flow.consume(ALIAS, 101)) && ALIAS.equals(flow.consume(ALIAS, 102)),
            "Use only this Reddit reply's animated original, once");
        PublicLink gif = link(PublicSource.REDDIT, url, url);
        check(gif.key().equals(DownloadIdentity.fromUrl(url)) &&
            !gif.key().equals(DownloadIdentity.fromUrl(url.replace("Case", "case"))), "Case-sensitive GIF identity");
        Result result = RedditResolver.resolve(gif, new PublicRequest(u -> {
            throw new AssertionError("No parent or short link lookup for a confirmed GIF");
        }));
        PublicResolver.validate(gif, result, 1);
        check(result.photos.size() == 1 && result.photos.get(0).urls.equals(java.util.Collections.singletonList(url)),
            "A single full GIF without a resized preview");
        for (String bad : new String[]{summary.replace("giphy|", "unknown|"), summary + " ![img](another123)",
                summary.replace("CaseSensitive", "bad/path"), summary.replace("gif", "img"),
                summary.replace("giphy|", "giphy|https://example.org/"), summary.replace("Comment by", "Post by")})
            check(RedditReplyShare.attachment(bad) == null, "Unknown, ambiguous or unsafe reply GIF");
        for (String bad : new String[]{url + "?utm_source=bad", url + "#test", url.replace("media.", "media1."),
                url.replace(".com/", ".com.example.org/"), url.replace("giphy.gif", "200w.gif"),
                url.replace("CaseSensitive", "bad%2Fvalue"), url.replace("/media/", "/media/a/b/")})
            check(PublicLink.parse(bad) == null, "Only a clean original GIF is recognized");
        for (String target : new String[]{url.replace("Case", "Other"), ORIGINAL}) {
            Response hop = new Response(new URL(url), 302, "", target);
            hop.setReadTimeout(5000);
            rejects(() -> PublicMediaRedirects.open(hop, url, u -> { throw new AssertionError("GIF identity changed"); }));
        }
        Response unrelated = new Response(new URL(url), 200, "", null);
        rejects(() -> PublicMediaRedirects.open(unrelated, LINK, u -> { throw new AssertionError("Wrong host"); }));
    }

    private static void verifyAttachmentTap(String asset) {
        ControlRequest.Definition source = new ControlRequest.Definition(PublicSource.REDDIT.packageName,
            "REDDIT_FEED", MediaLinks.Resolver.REDDIT, false);
        ControlRequest tapped = new ControlRequest(source, MediaLinks.key(asset), 9, 100);
        check(tapped.submitAttachment(asset, 9, 102) && tapped.step() == ControlRequest.Step.SUBMIT &&
            tapped.payloadKey().equals(MediaLinks.key(asset)) && !tapped.submitAttachment(asset, 9, 103) &&
            tapped.accepted(tapped.id, 2), "One verified attachment accepted with its normal job receipt");
        for (String unexpected : new String[]{ALIAS, LINK, "https://i.redd.it/unrelated123", asset + "?bad=1",
                "https://external-preview.redd.it/opaque.gif", "https://media.giphy.com/media/differentGIF/giphy.gif"}) {
            ControlRequest request = new ControlRequest(source, MediaLinks.key(asset), 9, 100);
            check(!request.submitAttachment(unexpected, 9, 101) && request.payloadKey().isEmpty(),
                "Never submit an alias, preview or another reply");
        }
        check(!new ControlRequest(source, MediaLinks.key(ALIAS), 9, 100).submitAttachment(ALIAS, 9, 101) &&
            !new ControlRequest(source, MediaLinks.key(asset), 9, 100).submitAttachment(asset, 8, 101) &&
            !new ControlRequest(source, MediaLinks.key(asset), 9, 100).submitAttachment(asset, 9, 40000) &&
            !new ControlRequest(source, "", 9, 100).submitAttachment(asset, 9, 120),
            "Missing identity, expired request, changed window and opaque link rejected");
    }

    public static void main(String[] args) throws Exception {
        String preview = "https://external-preview.redd.it/aVeryLongPreviewIdentifier.gif?width=500&s=signature";
        check(RedditReplyShare.previewOnly(preview) && PublicLink.parse(preview) == null &&
            !RedditReplyShare.previewOnly(preview.replace("redd.it", "redd.it.invalid")) &&
            !RedditReplyShare.previewOnly(preview.replace(".gif", ".jpeg")) &&
            !RedditReplyShare.previewOnly(ORIGINAL),
            "Offer the direct comment action for GIF previews, never treat them as originals");
        nativeCommentShare();
        hostedReplyGif();
        PublicLink selected = link(PublicSource.REDDIT, LINK, LINK);
        identity(selected);
        viewerShare();
        embedded(selected);
        listing(selected);
        System.out.println("RedditCommentTest passed");
    }
}
