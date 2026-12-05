package com.codex.mediadownloader;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class InstagramBrowserMediaTest {
    private static String url(String asset, String tag, int bitrate) {
        String json = "{\"xpv_asset_id\":\"" + asset + "\",\"vencode_tag\":\"" + tag +
            "\",\"bitrate\":" + bitrate + "}";
        String efg = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        return "https://instagram.example.fna.fbcdn.net/o1/v/t2/video.mp4?efg=" + efg +
            "&token=signed&bytestart=0&byteend=999";
    }

    private static void check(boolean passes, String message) {
        if (!passes) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        String asset = "1558012533038181";
        List<InstagramBrowserMedia.Track> tracks = new ArrayList<>();
        tracks.add(InstagramBrowserMedia.track(url(asset, "dash_video_q20", 120000)));
        tracks.add(InstagramBrowserMedia.track(url(asset, "dash_video_q90", 1920000)));
        tracks.add(InstagramBrowserMedia.track(url(asset, "dash_audio", 128000)));
        check(tracks.stream().allMatch(t -> t != null), "signed tracks parsed");
        List<StreamResolver.Candidate> options = InstagramBrowserMedia.candidates(
            "/reel/De1xAD9BLmi/", "/reel/De1xAD9BLmi/", 1, 1080, 1920, tracks);
        check(options.size() == 2 && options.get(0).bitrate == 1920000,
            "highest video variant first");
        check(options.get(0).audioUrl.equals(tracks.get(2).url), "matched audio paired");
        check(InstagramBrowserMedia.candidates("/p/De1xAD9BLmi/",
            "/reel/De1xAD9BLmi/", 1, 1080, 1920, tracks).size() == 2,
            "same post redirect accepted");
        check(!options.get(0).url.contains("bytestart") &&
            options.get(0).url.contains("token=signed"), "full signed media retained");
        StreamResolver.Candidate oldVideoOnly = new StreamResolver.Candidate(
            options.get(0).url, 720, 1280, 0, "old-dash");
        StreamResolver.Candidate oldMuxed = new StreamResolver.Candidate(
            "https://cdn.test/direct.mp4", 720, 1280, 0, "old-direct");
        List<StreamResolver.Candidate> merged = InstagramBrowserMedia.merge(options,
            java.util.Arrays.asList(oldVideoOnly, oldMuxed));
        check(merged.size() == 3 && !merged.get(0).audioUrl.isEmpty() &&
            merged.get(2).url.equals(oldMuxed.url),
            "paired browser rendition upgrades duplicate video while retaining direct fallback");
        boolean rejected = false;
        try { InstagramBrowserMedia.candidates("/reel/De1xAD9BLmi/",
            "/reel/other/", 1, 1080, 1920, tracks); }
        catch (Exception expected) { rejected = true; }
        check(rejected, "different post rejected");
        rejected = false;
        try { InstagramBrowserMedia.candidates("/reel/De1xAD9BLmi/",
            "/reel/De1xAD9BLmi/", 2, 1080, 1920, tracks); }
        catch (Exception expected) { rejected = true; }
        check(rejected, "multiple visible videos rejected");
        tracks.add(InstagramBrowserMedia.track(url("2558012533038181", "dash_video_q90", 1920000)));
        rejected = false;
        try { InstagramBrowserMedia.candidates("/reel/De1xAD9BLmi/",
            "/reel/De1xAD9BLmi/", 1, 1080, 1920, tracks); }
        catch (Exception expected) { rejected = true; }
        check(rejected, "mixed media assets rejected");
        check(InstagramBrowserMedia.track("https://example.com/video.mp4?efg=x") == null,
            "foreign CDN rejected");
        System.out.println("Instagram public browser media tests passed");
    }
}
