package com.codex.mediadownloader;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.HttpCookie;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Real MP4 containers and counted HTTP requests exercise the bounded range path. */
public final class VideoStreamProbeTest {
    public static void main(String[] args) throws Exception {
        File fixtures = new File("tests/fixtures");
        byte[] small = Files.readAllBytes(new File(fixtures, "probe-64-audio.mp4").toPath());
        byte[] large = Files.readAllBytes(new File(fixtures, "probe-128-audio.mp4").toPath());
        byte[] silent = Files.readAllBytes(new File(fixtures, "probe-192-silent.mp4").toPath());
        AtomicInteger ranges = new AtomicInteger(), complete = new AtomicInteger();
        AtomicInteger denied = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/small", exchange -> serve(exchange, small, ranges, complete));
        server.createContext("/large", exchange -> serve(exchange, large, ranges, complete));
        server.createContext("/silent", exchange -> serve(exchange, silent, ranges, complete));
        server.createContext("/visitor", exchange -> {
            String cookie = exchange.getRequestHeaders().getFirst("Cookie");
            if (cookie == null || !(cookie.contains("visitor=ok") ||
                    cookie.contains("visitor=\"ok\""))) {
                denied.incrementAndGet();
                exchange.sendResponseHeaders(403, -1);
                exchange.close();
            } else serve(exchange, large, ranges, complete);
        });
        server.start();
        try {
            String root = "http://127.0.0.1:" + server.getAddress().getPort();
            // The source dimensions are intentionally misleading. MP4 track sizes win.
            List<StreamResolver.Candidate> candidates = Arrays.asList(
                new StreamResolver.Candidate(root + "/small", 400, 400, 0, "small"),
                new StreamResolver.Candidate(root + "/silent", 800, 800, 0, "silent"),
                new StreamResolver.Candidate(root + "/large", 64, 48, 0, "large"));
            VideoStreamProbe.Plan plan = VideoStreamProbe.plan(candidates, "instagram", root,
                url -> (HttpURLConnection) url.openConnection());
            check(plan.skippedNoAudio == 1, "a source with no audio is excluded before full transfer");
            check(plan.choices.size() == 2, "two muxed options remain");
            check(plan.choices.get(0).candidate.variant.equals("large"),
                "actual 128x96 ranks above listed 400x400");
            check(plan.choices.get(0).header.width == 128 && plan.choices.get(0).header.height == 96 &&
                plan.choices.get(0).header.audio, "tail moov and audio are parsed");
            check(plan.choices.get(1).header.width == 64 && plan.choices.get(1).header.audio,
                "front moov is parsed");
            check(ranges.get() >= 3 && complete.get() == 0, "alternatives used only byte ranges");
            check(plan.probeBytes < small.length + large.length + silent.length,
                "bounded probes transferred less than all full candidates");
            HttpURLConnection selected = (HttpURLConnection) new URL(plan.choices.get(0).candidate.url).openConnection();
            try {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                try (InputStream input = selected.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
                byte[] saved = output.toByteArray();
                check(Arrays.equals(large, saved), "selected full response is the highest usable file");
            } finally { selected.disconnect(); }
            check(complete.get() == 1, "one complete response produced the output file");
            StreamResolver.Candidate export = new StreamResolver.Candidate(
                root + "/large?watermark=1", 128, 96, 0, "browser");
            StreamResolver.Candidate quiet = new StreamResolver.Candidate(root + "/silent?a", 192, 128, 0, "default");
            StreamResolver.Candidate quietMirror = new StreamResolver.Candidate(root + "/silent?b", 192, 128, 0, "bitrate");
            StreamResolver.Candidate ordinary = new StreamResolver.Candidate(root + "/small", 64, 48, 0, "default");
            AtomicInteger exportRequests = new AtomicInteger();
            VideoStreamProbe.ConnectionFactory countExports = url -> {
                if (export.url.equals(url.toString())) exportRequests.incrementAndGet();
                return (HttpURLConnection) url.openConnection();
            };
            VideoStreamProbe.Plan working = VideoStreamProbe.plan(
                Arrays.asList(quiet, export, ordinary), "tiktok", root, countExports);
            check(working.skippedNoAudio == 1 && working.choices.get(0).header.audio &&
                working.choices.get(0).candidate == ordinary && exportRequests.get() == 0,
                "prefer the small playback file with audio without probing the marked file");
            TikTokFullResolutionPlan enhanced = TikTokFullResolutionPlan.scan(
                Arrays.asList(quiet, export, ordinary), root, null, countExports);
            check(enhanced.playback.choices.get(0).candidate == ordinary &&
                !enhanced.playback.choices.get(0).candidate.sourceSilent &&
                enhanced.playback.rangedRequests == working.rangedRequests &&
                enhanced.playback.probeBytes == working.probeBytes,
                "opt-in uses the same range budget and keeps the sound requirement");
            int probes = ranges.get();
            String quality = enhanced.summary();
            check(quality.contains("withAudioMax=64x48") && quality.contains("silentMax=192x144") &&
                quality.contains("listedMax=192x128") &&
                quality.contains("reserved=1") && !quality.contains(root) &&
                ranges.get() == probes && exportRequests.get() == 0, "quality evidence uses only existing probes");
            List<VideoStreamProbe.Choice> higher = enhanced.pictureUpgrades(ordinary, 64, 48);
            check(higher.size() == 1 && higher.get(0).candidate == quiet &&
                higher.get(0).width() == 192 && higher.get(0).height() == 144,
                "pair the actual higher picture with the same verified post's audio");
            check(enhanced.pictureUpgrades(export, 64, 48).isEmpty() &&
                enhanced.pictureUpgrades(candidates.get(0), 64, 48).isEmpty(),
                "neither an export nor a similar file from another lookup can supply audio");
            check(enhanced.pictureUpgrades(ordinary, 192, 144).isEmpty() &&
                enhanced.pictureUpgrades(ordinary, 48, 64).isEmpty() &&
                enhanced.pictureUpgrades(ordinary, 64, 36).isEmpty(),
                "no redundant, rotated or cropped upgrade");
            check(TikTokFullResolutionPlan.largerPicture(1024, 576, 1920, 1080) &&
                TikTokFullResolutionPlan.largerPicture(720, 1280, 1080, 1920) &&
                TikTokFullResolutionPlan.largerPicture(720, 1280, 1080, 1918) &&
                !TikTokFullResolutionPlan.largerPicture(0, 0, 1080, 1920), "portrait, landscape and codec rounding");
            check(TikTokFullResolutionPlan.sameTimeline(195134, 195100) &&
                !TikTokFullResolutionPlan.sameTimeline(195134, 195900) &&
                !TikTokFullResolutionPlan.sameTimeline(195134, 15345) && !TikTokFullResolutionPlan.sameTimeline(0, 0),
                "accept equivalent timelines and reject previews, edits and unknown durations");
            check(ranges.get() == probes && exportRequests.get() == 0 && complete.get() == 1,
                "pair selection makes no additional requests");
            enhanced.retireExports(ordinary);
            check(enhanced.playback.choices.size() == 1 && working.choices.size() == 2,
                "the copy retires exports without touching the original plan");
            TikTokFullResolutionPlan exportsOnly = TikTokFullResolutionPlan.scan(
                Arrays.asList(quiet, export, quietMirror), root, null, countExports);
            check(exportsOnly.playback.choices.size() == 1 &&
                exportsOnly.pictureUpgrades(exportsOnly.playback.choices.get(0).candidate, 64, 48).isEmpty(),
                "an export must not supply the audio");
            VideoStreamProbe.Plan quietOnly = VideoStreamProbe.plan(
                Arrays.asList(quiet, export, quietMirror), "tiktok", root, countExports);
            check(quietOnly.skippedNoAudio == 2 && quietOnly.choices.size() == 1 &&
                quietOnly.choices.get(0).candidate.url.equals(export.url) && quietOnly.rangedRequests > 0 &&
                quietOnly.probeBytes > 0 && exportRequests.get() == 0,
                "all playback streams missing required audio leaves one last resort without a redundant probe");
            VideoStreamProbe.Plan unaffected = VideoStreamProbe.plan(
                Arrays.asList(ordinary, export), "instagram", root, countExports);
            check(unaffected.choices.get(0).candidate == export && exportRequests.get() > 0 && complete.get() == 1,
                "other providers still rank by resolution and keep probes bounded");
            int beforeDuplicate = ranges.get();
            VideoStreamProbe.Plan duplicate = VideoStreamProbe.plan(
                Arrays.asList(candidates.get(0), candidates.get(0)), "instagram", root,
                url -> (HttpURLConnection) url.openConnection());
            check(duplicate.choices.size() == 1 && ranges.get() == beforeDuplicate,
                "one distinct URL needs no preliminary request");
            VideoStreamProbe.Plan silentAllowed = VideoStreamProbe.plan(
                Arrays.asList(candidates.get(0), new StreamResolver.Candidate(root + "/silent",
                    800, 800, 0, "silent", true)), "instagram", root,
                url -> (HttpURLConnection) url.openConnection());
            check(silentAllowed.skippedNoAudio == 0 &&
                silentAllowed.choices.get(0).candidate.variant.equals("silent"),
                "an explicitly source-silent album item remains eligible");
            String clip = NineGagResolver.CHECK_AUDIO;
            StreamResolver.Candidate loop = new StreamResolver.Candidate(root + "/silent", 0, 0, 0, clip);
            VideoStreamProbe.Plan loops = VideoStreamProbe.plan(Arrays.asList(loop,
                new StreamResolver.Candidate(root + "/silent?alt=1", 0, 0, 0, clip)), "ninegag", root,
                url -> (HttpURLConnection) url.openConnection());
            check(loops.skippedNoAudio == 0 && loops.choices.size() == 2 && !loops.choices.get(0).header.audio,
                "multiple unlabelled silent loops stay eligible for file inspection");
            VideoStreamProbe.Plan sound = VideoStreamProbe.plan(Arrays.asList(loop,
                new StreamResolver.Candidate(root + "/large", 0, 0, 0, clip)), "ninegag", root,
                url -> (HttpURLConnection) url.openConnection());
            check(sound.skippedNoAudio == 1 && sound.choices.size() == 1 && sound.choices.get(0).header.audio,
                "a larger silent rendition cannot replace the original with audio");
            VideoStreamProbe.Plan paired = VideoStreamProbe.plan(Arrays.asList(candidates.get(0),
                new StreamResolver.Candidate(root + "/silent", 800, 800, 0, "dash", false,
                    root + "/audio")), "instagram", root,
                url -> (HttpURLConnection) url.openConnection());
            check(paired.skippedNoAudio == 0 && paired.choices.size() == 2 &&
                !paired.choices.get(0).candidate.audioUrl.isEmpty(),
                "a video-only DASH representation remains eligible only with paired audio");
            VideoStreamProbe.Choice unknown = new VideoStreamProbe.Choice(
                candidates.get(0), null, -1);
            VideoStreamProbe.Choice known = new VideoStreamProbe.Choice(
                candidates.get(2), new Mp4HeaderProbe.Result(128, 96, true), large.length);
            VideoStreamProbe.Plan fallback = new VideoStreamProbe.Plan(
                Arrays.asList(unknown, known), 0, 0, 0, "instagram");
            check(fallback.betterAfter(0, "small", 64, 48, small.length),
                "an unknown first file cannot hide a known better file");
            VideoStreamProbe.Plan unprobed = new VideoStreamProbe.Plan(
                Arrays.asList(known, new VideoStreamProbe.Choice(
                    new StreamResolver.Candidate(root + "/missing", 256, 192, 0, "listed-large"),
                    null, -1)), 0, 0, 0, "instagram");
            check(unprobed.betterAfter(0, "large", 128, 96, large.length),
                "a higher source-listed unprobed option stays eligible for fallback");
            CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            HttpCookie cookie = new HttpCookie("visitor", "ok");
            cookie.setDomain("127.0.0.1");
            cookie.setPath("/");
            cookies.getCookieStore().add(new URI(root), cookie);
            VideoStreamProbe.Plan visitor = VideoStreamProbe.plan(Arrays.asList(
                candidates.get(0), new StreamResolver.Candidate(root + "/visitor", 128, 96, 0,
                    "visitor")), "tiktok", root, cookies,
                url -> (HttpURLConnection) url.openConnection());
            check(denied.get() == 1 && visitor.choices.get(0).candidate.variant.equals("visitor") &&
                visitor.choices.get(0).header != null,
                "an anonymous visitor cookie can complete a rejected bounded probe");
        } finally { server.stop(0); }
        System.out.println("VideoStreamProbeTest passed");
    }

    private static void serve(HttpExchange exchange, byte[] data, AtomicInteger ranges,
            AtomicInteger complete) throws IOException {
        try {
            String header = exchange.getRequestHeaders().getFirst("Range");
            int start = 0, end = data.length - 1;
            if (header != null && header.matches("bytes=[0-9]+-[0-9]+")) {
                String[] parts = header.substring(6).split("-");
                start = Integer.parseInt(parts[0]);
                end = Math.min(end, Integer.parseInt(parts[1]));
                ranges.incrementAndGet();
                exchange.getResponseHeaders().set("Content-Range",
                    "bytes " + start + "-" + end + "/" + data.length);
            } else complete.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "video/mp4");
            exchange.sendResponseHeaders(header == null ? 200 : 206, end - start + 1);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(data, start, end - start + 1);
            }
        } finally { exchange.close(); }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
