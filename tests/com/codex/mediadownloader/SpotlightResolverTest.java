package com.codex.mediadownloader;

import java.util.EnumSet;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.SNAPCHAT;
import static com.codex.mediadownloader.ControlProfile.Mark.*;
import static com.codex.mediadownloader.StreamResolver.Result;

public final class SpotlightResolverTest {
    static final String ID = "W7_Abcd01234567890123456789-Abcdef";
    static final String BASE = "https://www.snapchat.com/spotlight/" + ID;
    static final String VIDEO = "https://bolt-gcdn.sc-cdn.net/video.mp4?temporary=value";
    static final String OWNER = "https://www.snapchat.com/@name/spotlight/" + ID;

    private static String frame(String text) throws Exception {
        return "<script nonce=\"abcd\">self.__next_f.push(" + new JSONArray().put(1).put(text) + ")</script>";
    }

    public static void main(String[] args) throws Exception {
        PublicLink item = link(SNAPCHAT, BASE + "?share_id=secret&locale=en#discard", BASE);
        PublicLink named = link(SNAPCHAT, OWNER.replace("www.", "") + "/?ref=secret", OWNER);
        check(named.key().equals(item.key()), "One clip identity");
        link(SNAPCHAT, BASE + "/embed", BASE);
        PublicLink shortLink = link(SNAPCHAT, "https://snapchat.com/t/aBcD112?private=bad", "https://snapchat.com/t/aBcD112");
        rejects(() -> new PublicRequest(url -> new Response(url, 302, "", "/add/name")).expand(shortLink));
        rejects(() -> new PublicRequest(url -> new Response(url, 302, "", "/spotlight/" + ID + "b")).page(item));
        for (String path : new String[]{"add/name", "@name", "stories/" + ID, "chat/" + ID, "spotlight/bad",
                "lens/" + ID, "spotlight/" + ID + "/message"})
            check(PublicLink.parse("https://www.snapchat.com/" + path) == null, "Only Spotlight");
        check(!SNAPCHAT.media("https://sc-cdn.net.example.com/x") && !SNAPCHAT.media("https://user@sc-cdn.net/a"),
            "Keep trusted media origin");
        ControlProfile controls = SourceControlCatalog.profile(SNAPCHAT.packageName);
        EnumSet<ControlProfile.Mark> cues = EnumSet.of(SHARE, CLIP, FULL_MEDIA);
        check(controls.choose(cues::contains) == null, "Reject other tabs and chat");
        cues.add(ACTIVE_TAB);
        check(controls.choose(cues::contains).placement == SNAPCHAT.viewer, "Selected Spotlight");
        cues.remove(SHARE);
        check(controls.choose(cues::contains) == null && !controls.share("Send To", ""),
            "A recipient picker cannot start capture");

        JSONObject video = new JSONObject().put("postingUsername", "creator").put("id", ID)
            .put("videoUrl", VIDEO).put("uploadTimestampMs", 1700000000123L)
            .put("caption", "A #test").put("posterUrl", "https://cf-st.sc-cdn.net/poster.jpg");
        String record = "f0:[\"$\",\"$L5\",null,{\"video\":" + video + "}]";
        int split = record.indexOf("videoUrl") + 3;
        String html = frame(record.replace(ID, ID + "z").replace("video.mp4", "wrong.mp4")) +
            frame(record.substring(0, split)) + frame(record.substring(split));
        Result clip = SpotlightResolver.resolve(item, new PublicRequest(url -> {
            check(url.toString().equals(BASE + "/embed"), "Exact one-clip embed first");
            return new Response(url, 200, html, null);
        }));
        check(clip.videoId.equals(ID) && clip.candidates.size() == 1 && clip.candidates.get(0).url.equals(VIDEO) &&
            !clip.candidates.get(0).sourceSilent && clip.publishTimeSeconds == 1700000000L &&
            clip.profileName.equals("creator") && !clip.pageUrl.contains("?"), "Correct split player and clean metadata");
        PublicResolver.validate(item, clip, 1);
        rejects(() -> SpotlightResolver.parse(item, frame(record.replace(ID, "other"))));
        rejects(() -> SpotlightResolver.parse(item, frame(record.replace("sc-cdn.net", "untrusted.test"))));
        rejects(() -> SpotlightResolver.parse(item, "<link rel=\"canonical\" href=\"" + BASE + "b\">" + html));
        String ld = "<script type=\"application/ld+json\">" + new JSONObject().put("@type","VideoObject")
            .put("url", OWNER).put("width", 1080).put("height", 1920).put("contentUrl", VIDEO) + "</script>";
        Result structured = SpotlightResolver.parse(item, ld + frame(record));
        check(structured.candidates.size() == 1 && structured.candidates.get(0).width == 1080, "Same rendition enriched");
        rejects(() -> SpotlightResolver.parse(item, ld.replace(ID, ID + "b")));
        JSONObject absent = new JSONObject(video.toString()).put("caption", "$undefined")
            .put("postingBusinessProfileId", "$undefined").put("posterUrl", "$undefined");
        Result clean = SpotlightResolver.parse(item, frame("{\"video\":" + absent + "}"));
        check(clean.postText.title.isEmpty() && clean.postText.description.isEmpty() &&
            clean.accountId.equals("creator") && clean.coverUrl.isEmpty(), "Ignore missing React values");
        Result dollars = SpotlightResolver.parse(item, frame(record.replace("A #test", "$$10 #test")));
        check("$10 #test".equals(dollars.postText.description), "Keep an escaped dollar sign");
        String larger = frame("{\"video\":" + new JSONObject(video.toString())
            .put("videoUrl", VIDEO.replace("video.mp4", "large.mp4"))
            .put("width", 2160).put("height", 3840) + "}");
        Result high = SpotlightResolver.parse(item, ld + larger);
        check(high.candidates.size() == 1 && high.candidates.get(0).height == 3840,
            "Consider all matching player records, including a later full-size stream");
        Result quiet = SpotlightResolver.parse(item, ld + frame("{\"video\":" + absent.put("hasAudio", false) + "}"));
        check(quiet.candidates.get(0).sourceSilent && quiet.candidates.get(0).height == 1920,
            "Combine source audio information with the structured dimensions");
        String old = "<script id=\"__NEXT_DATA__\">{\"props\":{\"pageProps\":{\"video\":" +
            video.put("hasAudio", false) + "}}}</script>";
        check(SpotlightResolver.parse(item, old).candidates.get(0).sourceSilent, "Explicitly silent clip");
        System.out.println("SpotlightResolverTest passed");
    }
}
