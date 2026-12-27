package com.codex.mediadownloader;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSource.NINEGAG;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.StreamResolver.*;

public final class NineGagResolverTest {
    private static final String ID = "aB2X7yZ";
    private static final String PAGE = "https://9gag.com/gag/" + ID;
    private static final String BASE = "https://img-9gag-fun.9cache.com/photo/" + ID + "_";
    private static final String MP4 = BASE + "460sv.mp4", JPG = BASE + "700b.jpg";
    private static final PublicLink ITEM = PublicLink.parse(PAGE);

    private static JSONObject file(String url, int w, int h) throws Exception {
        return new JSONObject().put("url", url).put("width", w).put("height", h);
    }

    private static JSONObject post(String type, JSONObject files) throws Exception {
        return new JSONObject().put("id", ID).put("url", PAGE + "?ref=android").put("type", type)
            .put("title", "Sun &amp; Moon #cats").put("creationTs", 1731234567L)
            .put("creator", new JSONObject().put("username", "owner").put("userId", 42)).put("images", files);
    }

    private static String html(JSONObject row) throws Exception {
        JSONObject body = new JSONObject().put("data", new JSONObject().put("post", row)
            .put("recommendations", file(JPG.replace(ID, "aOther1"), 4096, 4096)));
        return "<link rel='canonical' href='" + PAGE + "'><script>window._config = JSON.parse(" +
            JSONObject.quote(body.toString()) + ");</script>";
    }

    private static Result onlyPage(String body) throws Exception {
        return NineGagResolver.resolve(ITEM, new PublicRequest(url -> {
            check(url.toString().equals(PAGE), "Listed file needs no extra metadata lookup");
            return new Response(url, 200, body, null);
        }));
    }

    private static void listed() throws Exception {
        JSONObject photos = new JSONObject().put("image460", file(BASE + "460s.jpg", 460, 575))
            .put("imageFBThumbnail", file(BASE + "fb.jpg", 4096, 4096))
            .put("larger", file(BASE + "full.jpg", 1440, 1800));
        Result still = onlyPage(html(post("Photo", photos)));
        check(still.photos.size() == 1 && still.photos.get(0).width == 1440 &&
            still.photos.get(0).urls.size() == 1 && still.photos.get(0).urls.get(0).equals(BASE + "full.jpg"),
            "Largest post photo, no thumbnail or recommendation");
        check(still.profileName.equals("owner") && still.accountId.equals("42") &&
            still.publishTimeSeconds == 1731234567 && still.postText.hashtags.equals("#cats") &&
            still.postText.title.equals("Sun & Moon #cats"), "Post metadata");
        photos.put("image460sv", file(MP4, 460, 800))
            .put("largeMovie", file(BASE + "hd.mp4", 1080, 1920).put("hasAudio", 1));
        Result movie = onlyPage(html(post("Animated", photos)));
        PublicResolver.validate(ITEM, movie, 1);
        check(movie.candidates.size() == 1 && movie.candidates.get(0).width == 1080 &&
            movie.photos.isEmpty() && !movie.candidates.get(0).sourceSilent &&
            !NineGagResolver.CHECK_AUDIO.equals(movie.candidates.get(0).variant),
            "Require advertised audio, keep largest MP4 and omit its still");
        photos.getJSONObject("largeMovie").put("hasAudio", false);
        check(onlyPage(html(post("Animated", photos))).candidates.get(0).sourceSilent, "Silent animation");
        photos.getJSONObject("image460sv").put("hasAudio", true);
        Result mixed = onlyPage(html(post("Animated", photos)));
        check(mixed.candidates.size() == 1 && !mixed.candidates.get(0).sourceSilent &&
            mixed.candidates.get(0).width == 460, "Do not replace an audible clip with a silent rendition");
        Result og = onlyPage("<meta property='og:url' content='" + PAGE + "'>" +
            "<meta property='og:video' content='" + MP4 + "'><meta property='og:video:width' content='460'>" +
            "<meta property='og:video:height' content='816'><meta property='og:image' content='" + JPG + "'>");
        check(og.candidates.get(0).height == 816 && og.candidates.get(0).url.equals(MP4), "Open Graph MP4");
        rejects(() -> onlyPage(html(post("Video", photos).put("id", "aOther1"))));
        rejects(() -> onlyPage(html(post("Video", photos).put("isDeleted", true))));
        rejects(() -> onlyPage(html(post("Video", photos).put("isPrivate", true))));
        rejects(() -> onlyPage(html(post("Video", photos)).replace("href='" + PAGE, "href='" + PAGE.toLowerCase())));
        photos.getJSONObject("largeMovie").put("url", MP4.replace(ID, "aOther1"));
        rejects(() -> onlyPage(html(post("Video", photos))));
    }

    private static Result fallback(int pageStatus, String html, int status, String mime) throws Exception {
        int[] calls = {0};
        Result result = NineGagResolver.resolve(ITEM, new PublicRequest(url -> {
            if (calls[0]++ == 0) {
                check(url.toString().equals(PAGE), "Canonical post first");
                return new Response(url, pageStatus, html, null);
            }
            check(calls[0] == 2 && url.toString().equals(MP4), "Check only this video's public file");
            return new HttpURLConnection(url) {
                public void connect() { }
                public boolean usingProxy() { return false; }
                public void disconnect() { }
                public String getContentType() { return mime; }
                public int getResponseCode() throws IOException {
                    check("HEAD".equals(getRequestMethod()) && !getInstanceFollowRedirects() &&
                        getRequestProperty("Cookie") == null && getRequestProperty("Authorization") == null,
                        "Anonymous headers, no second transfer");
                    if (status < 0) throw new SocketTimeoutException();
                    return status;
                }
            };
        }));
        check(calls[0] == 2, "One page and one header request");
        return result;
    }

    private static void files() throws Exception {
        Result photo = fallback(403, "", 404, "text/html");
        check(photo.photos.size() == 1 && photo.photos.get(0).urls.get(0).equals(JPG),
            "Photo can be downloaded when optional metadata is missing");
        String poster = "<meta property='og:image' content='" + JPG + "'>";
        Result clip = fallback(200, poster, 200, "video/mp4; codecs=avc1");
        check(clip.candidates.size() == 1 && clip.candidates.get(0).url.equals(MP4) &&
            NineGagResolver.CHECK_AUDIO.equals(clip.candidates.get(0).variant), "Inspect the single file for audio");
        for (int status : new int[]{-1, 403, 429, 500, 503})
            rejects(() -> fallback(200, poster, status, "text/html"));
        rejects(() -> fallback(200, poster, 200, "text/html"));
        rejects(() -> fallback(200, "<meta property='og:type' content='video.other'>" + poster, 404, ""));
        for (int status : new int[]{401, 404, 410, 429})
            rejects(() -> fallback(status, "", 200, "video/mp4"));
        Response moved = new Response(new URL(MP4), 302, "", MP4.replace(ID, "aOther1"));
        moved.setUseCaches(false);
        moved.setReadTimeout(5000);
        rejects(() -> PublicMediaRedirects.open(moved, PAGE, u -> {throw new AssertionError("Changed post");}));
    }

    public static void main(String[] args) throws Exception {
        String pkg = PublicSource.NINEGAG.packageName;
        ControlProfile controls = SourceControlCatalog.profile(pkg);
        String footer = pkg + ":id/postFooterContainerCompose";
        check(controls.terms(ControlProfile.Mark.ROW_ACTIONS).contains(footer) &&
            controls.matches(ControlProfile.Mark.ROW_ACTIONS, footer) &&
            controls.matches(ControlProfile.Mark.ROW_CONTAINER, pkg + ":id/postContainer") &&
            !controls.matches(ControlProfile.Mark.ROW_CONTAINER, pkg + ":id/commentContainer") &&
            !controls.matches(ControlProfile.Mark.ROW_ACTIONS, "other:id/postFooterContainerCompose"),
            "Only the post's own indexed action bar can supply virtual Share controls");
        check(controls.choose(mark -> mark == ControlProfile.Mark.ROW_ACTIONS) == null &&
            controls.choose(mark -> mark == ControlProfile.Mark.ROW_SHARE).placement == OverlayPlacement.NINEGAG_FEED,
            "The bar alone must never be considered a Share action");
        check(controls.terms(ControlProfile.Mark.VIEWER_ROOT).contains(pkg + ":id/overlayViewContainer") &&
            controls.matches(ControlProfile.Mark.VIEWER_ACTIONS, pkg + ":id/postActionCompose") &&
            !controls.matches(ControlProfile.Mark.VIEWER_ACTIONS, footer) &&
            controls.choose(mark -> mark == ControlProfile.Mark.PLAYER || mark == ControlProfile.Mark.SHARE)
                .placement == OverlayPlacement.NINEGAG_VIEWER,
            "The foreground viewer uses its own actions even if the feed is still attached");
        link(NINEGAG, PAGE + "?ref=android.s.share&utm_source=x#comments", PAGE);
        link(NINEGAG, PAGE.replace("9gag.com", "www.9gag.com") + "/", PAGE);
        link(NINEGAG, MP4, PAGE);
        link(NINEGAG, JPG + "?tracking=1", PAGE);
        check(!DownloadIdentity.fromUrl(PAGE).equals(DownloadIdentity.fromUrl(PAGE.toLowerCase())),
            "Post IDs are case sensitive");
        check(DownloadIdentity.matches(ITEM.key(), "", PAGE, PAGE, ID), "Saved and current link agree");
        check(SharedPostLink.fromText(PAGE + " " + PAGE.replace(ID, "aOther1")) == null, "Two posts");
        for (String invalid : new String[]{PAGE + "/other", PAGE.replace("gag/", "user/"),
                "https://9gag.com/", PAGE.replace("9gag.com", "9gag.com.example.com"),
                MP4.replace("img-9gag-fun", "untrusted"), JPG.replace("photo/", "avatar/")}) {
            check(PublicLink.parse(invalid) == null && !NINEGAG.media(invalid), "Reject unrelated media");
        }
        listed();
        files();
        System.out.println("NineGagResolverTest passed");
    }
}
