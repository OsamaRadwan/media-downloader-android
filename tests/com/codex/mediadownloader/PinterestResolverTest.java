package com.codex.mediadownloader;

import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.PINTEREST;
import static com.codex.mediadownloader.StreamResolver.*;

public final class PinterestResolverTest {
    static final String ID = "1084663891475263837";
    static final String BASE = "https://www.pinterest.com/pin/" + ID + "/";
    static final String IMAGE = "https://i.pinimg.com/originals/aa/ab/abc.png";
    static final String VIDEO = "https://v1.pinimg.com/videos/720p/a.mp4";
    static final String DATA = "<script id=\"__PWS_INITIAL_PROPS__\" type=\"application/json\">" +
        "{\"initialReduxState\":{\"pins\":{\"123456789\":{\"id\":\"123456789\"},\"" + ID + "\":{" +
        "\"id\":\"" + ID + "\",\"images\":{\"orig\":{\"url\":\"" + IMAGE + "\",\"width\":2000,\"height\":3000}}," +
        "\"created_at\":\"Sun, 03 Oct 2021 07:37:34 +0000\",\"pinner\":{\"username\":\"test\",\"id\":\"123\"}" +
        "}}}}</script>";
    static final String RELAY = "<script>window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__(\"params\", " +
        "{\"data\":{\"v3GetPinQueryv2\":{\"__typename\":\"PinResponse\",\"data\":{\"__typename\":\"Pin\"," +
        "\"entityId\":\"" + ID + "\",\"images_orig\":{\"url\":\"" + IMAGE + "\"}," +
        "\"storyPinData\":{\"pages\":[{\"blocks\":[{\"__typename\":\"StoryPinVideoBlock\"," +
        "\"videoDataV2\":{\"videoListEXP7\":{\"vA\":{\"width\":640,\"height\":1138,\"url\":\"" + VIDEO + "\"}," +
        "\"vB\":{\"url\":\"https://v.pinimg.com/tiny.mp4\",\"width\":320,\"height\":569}}}}]}]}}}}});</script>";

    public static void main(String[] args) throws Exception {
        PublicLink post = link(PINTEREST, BASE + "?share_id=discard", BASE);
        link(PINTEREST, "https://uk.pinterest.com/pin/test--" + ID + "/sent/", BASE);
        link(PINTEREST, "https://www.pinterest.co.uk/pin/" + ID, BASE);
        PublicLink shortLink = link(PINTEREST, "https://pin.it/AbAbCd?share=discard", "https://pin.it/AbAbCd");
        PublicRequest client = new PublicRequest(url -> new Response(url, 308, "", url.getHost().equals("pin.it")
            ? "https://api.pinterest.com/url_shortener/AbAbCd/redirect/" : BASE + "sent/?invite=discard"));
        check(client.expand(shortLink).url.equals(BASE), "Short Pin link");
        Result image = PinterestResolver.parse(post, DATA);
        check(image.photos.size() == 1 && image.photos.get(0).urls.get(0).equals(IMAGE) &&
            image.photos.get(0).width == 2000 && image.publishTimeSeconds > 0, "Pin original");
        for (String page : new String[] {RELAY, DATA + RELAY, RELAY.replace(".mp4", ".m3u8") + RELAY}) {
            Result video = PinterestResolver.parse(post, page);
            check(video.photos.isEmpty() && video.candidates.size() == 1 &&
                video.candidates.get(0).url.equals(VIDEO), "Prefer video block over cover");
        }
        String direct = DATA.replace("\"images\":", "\"videos\":{\"video_list\":{\"V_720P\":{\"url\":\"" +
            VIDEO + "\",\"width\":1080,\"height\":1920}}},\"images\":");
        check(PinterestResolver.parse(post, direct).candidates.get(0).height == 1920, "Video Pin");
        String partial = direct.replace("1080", "240").replace("1920", "426");
        Result merged = PinterestResolver.parse(post, partial + RELAY);
        check(merged.candidates.size() == 1 && merged.candidates.get(0).url.equals(VIDEO) &&
            merged.candidates.get(0).width == 640 && merged.candidates.get(0).height == 1138,
            "A later fragment can improve the same stream's dimensions");
        Result reversed = PinterestResolver.parse(post, direct + RELAY);
        check(reversed.candidates.size() == 1 && reversed.candidates.get(0).height == 1920,
            "A smaller reference cannot downgrade an existing stream");
        PublicPost many = new PublicPost(post);
        java.util.List<Candidate> options = new java.util.ArrayList<>();
        for (int i = 0; i < 36; i++)
            many.addVideo(options, "https://v.pinimg.com/preview-" + i + ".mp4", 180, 320, i, false);
        many.addVideo(options, VIDEO, 1080, 1920, 0, false);
        many.addVideo(options, VIDEO, 1080, 1920, 4500, false);
        many.video(ID, options);
        Result best = many.finish(1);
        check(options.size() == 32 && best.candidates.size() == 1 && best.candidates.get(0).url.equals(VIDEO) &&
            best.candidates.get(0).bitrate == 4500, "A late original survives the candidate limit");
        rejects(() -> PinterestResolver.parse(post, DATA.replace(ID, "1223334444")));
        rejects(() -> PinterestResolver.parse(post, RELAY.replace(".mp4", ".m3u8")));
        rejects(() -> PinterestResolver.parse(post, DATA.replace("i.pinimg.com", "untrusted.example")));
        check(PublicLink.parse("https://pinterest.com.example/pin/" + ID) == null &&
            PublicLink.parse("https://www.pinterest.com/ideas/" + ID) == null, "Restrict Pin hosts and routes");
        System.out.println("PinterestResolverTest passed");
    }
}
