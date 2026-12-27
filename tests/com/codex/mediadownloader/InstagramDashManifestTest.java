package com.codex.mediadownloader;

import java.util.List;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.lang.reflect.Method;

public final class InstagramDashManifestTest {
    public static void main(String[] args) throws Exception {
        if (args.length == 2 && "--page".equals(args[0])) {
            String html = new String(Files.readAllBytes(Paths.get(args[1])), StandardCharsets.UTF_8);
            String code = "DehZj9wggt0";
            String canonical = "https://www.instagram.com/reel/" + code + "/";
            Method parse = InstagramResolver.class.getDeclaredMethod("parseModern", String.class,
                String.class, String.class, StreamResolver.Trace.class);
            parse.setAccessible(true);
            StreamResolver.Result post = (StreamResolver.Result) parse.invoke(null, html,
                canonical, code, null);
            check(post.videoId.equals("4008597565992995700") && post.candidates.stream().anyMatch(
                candidate -> candidate.width == 1080 && candidate.height == 1920 &&
                    candidate.audioUrl.startsWith("https://")),
                "exact live Reel parser retains the paired 1080p option");
            System.out.println("InstagramDashManifestTest live post passed");
            return;
        }
        if (args.length == 1) {
            String liveXml = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
            List<InstagramDashManifest.Rendition> live = InstagramDashManifest.parse(liveXml);
            check(!live.isEmpty() && live.get(0).width == 1080 && live.get(0).height == 1920 &&
                live.get(0).audioUrl.startsWith("https://"),
                "live public Reel exposes a paired 1080x1920 video and audio option");
            System.out.println("InstagramDashManifestTest live manifest passed");
            return;
        }
        String xml = "<MPD><Period>" +
            "<AdaptationSet contentType='video' mimeType='video/mp4'>" +
            "<Representation width='720' height='1280' bandwidth='500000'>" +
            "<BaseURL>https://cdn.test/low.mp4?a=1&amp;b=2</BaseURL></Representation>" +
            "<Representation width='1080' height='1920' bandwidth='1200000'>" +
            "<BaseURL>https://cdn.test/high.mp4</BaseURL></Representation></AdaptationSet>" +
            "<AdaptationSet contentType='audio' mimeType='audio/mp4'>" +
            "<Representation bandwidth='64000'><BaseURL>https://cdn.test/a64.m4a</BaseURL></Representation>" +
            "<Representation bandwidth='96000'><BaseURL>https://cdn.test/a96.m4a</BaseURL></Representation>" +
            "</AdaptationSet></Period></MPD>";
        List<InstagramDashManifest.Rendition> found = InstagramDashManifest.parse(xml);
        check(found.size() == 2 && found.get(0).width == 1080 && found.get(0).height == 1920,
            "largest exact-manifest video is ranked first");
        check(found.get(0).audioUrl.equals("https://cdn.test/a96.m4a") &&
            found.get(1).videoUrl.equals("https://cdn.test/low.mp4?a=1&b=2"),
            "both video options are paired with the best listed audio");
        String reversed = xml.replace("64000", "128000");
        InstagramDashManifest.Rendition best = InstagramDashManifest.parse(reversed).get(0);
        check(best.bitrate == 1200000 && best.audioUrl.equals("https://cdn.test/a64.m4a"),
            "Video bandwidth and the highest audio bandwidth survive reordering");
        String namespaced = xml.replace("<MPD>",
            "<MPD xmlns='urn:mpeg:dash:schema:mpd:2011'>");
        List<InstagramDashManifest.Rendition> namespacedFound = InstagramDashManifest.parse(namespaced);
        check(namespacedFound.size() == 2 && namespacedFound.get(0).width == 1080 &&
            namespacedFound.get(0).audioUrl.equals("https://cdn.test/a96.m4a"),
            "namespaced live-style DASH retains paired video and audio");
        check(InstagramDashManifest.parse(xml.replace("https://cdn.test/a96.m4a", "http://cdn.test/a96.m4a"))
            .get(0).audioUrl.equals("https://cdn.test/a64.m4a"), "insecure audio is ignored");
        check(InstagramDashManifest.parse(xml.replace("<AdaptationSet contentType='audio'", "<AdaptationSet contentType='text'")
            .replace("mimeType='audio/mp4'", "mimeType='text/plain'")).isEmpty(),
            "a video-only manifest cannot be treated as an audible rendition");
        check(InstagramDashManifest.parse("<!DOCTYPE MPD [<!ENTITY x SYSTEM 'file:///secret'>]>" + xml).isEmpty(),
            "external entities are rejected");
        System.out.println("InstagramDashManifestTest passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
