package com.codex.mediadownloader;

import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.THREADS;
import static com.codex.mediadownloader.StreamResolver.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class ThreadsResolverTest {
    static final String BASE = "https://www.threads.com/@tester/post/DQEmdfkkSNE";
    static final String PHOTO = "https://scontent.cdninstagram.com/v/photo.jpg?x=1&amp;y=2";
    static final String VIDEO = "https://video.xx.fbcdn.net/media/clip.mp4";
    static final String PICTURE = "<div class=\"MediaScrollImageContainer\"><img height=\"300\" src=\"" +
        PHOTO + "\"></div>";
    static final String CLIP = "<div class=\"MediaScrollImageContainer\"><video><source src=\"" +
        VIDEO + "\"></video></div>";
    static final String PAGE = "<body><div class=\"LinkContainer\"><a href=\"" +
        BASE.replace("@", "&#064;") + "?xmt=discard\"></a></div>" +
        "<div class=\"BodyContainerParent BodyContainer\">" + PICTURE + "</div>" +
        "<div class=\"BodyContainerNoThreadLine\"><span class=\"BodyTextContainer\"><span>Post #hello</span></span>" +
        "<div class=\"MediaContainer\">" + PICTURE + CLIP + "</div>" +
        "<div class=\"QuoteContainer\">" + PICTURE + "</div></div></body>";

    private static void firstRead(PublicLink item) throws Exception {
        // Both share hosts must select the same page settings without a preflight, embed or cookie.
        for (String host : new String[]{"www.threads.com", "threads.net"}) {
            PublicLink selected = PublicLink.parse(BASE.replace("www.threads.com", host) + "?xmt=private");
            java.util.List<Response> sent = new java.util.ArrayList<>();
            PublicRequest request = new PublicRequest(url -> {
                Response response = new Response(url, 200, sampleAlbum(item), null);
                sent.add(response);
                return response;
            });
            StringBuilder log = new StringBuilder();
            request.traceTo((stage, detail) -> log.append(detail));
            Result result = ThreadsResolver.resolve(selected, request, new ThreadsReadLimit());
            check(sent.size() == 1 && sent.get(0).getURL().toString().equals(BASE) &&
                sent.get(0).getRequestMethod().equals("GET") && sent.get(0).closed &&
                sent.get(0).getRequestProperty("User-Agent") == null &&
                log.toString().contains("phase=page profile=android") &&
                result.videoId.equals(item.id) && result.photos.size() == sampleSizes().length,
                "Resolve the whole original album on the first clean Android request");
        }
        for (String body : new String[]{"", "Too many requests for a private identifier",
                "Please wait a few minutes before you try again. private", "private"}) {
            StringBuilder log = new StringBuilder();
            AtomicInteger count = new AtomicInteger();
            PublicRequest request = new PublicRequest(url -> {
                if (count.incrementAndGet() != 1) throw new AssertionError("Unexpected second read");
                Response response = new Response(url, 429, body, null);
                response.retryAfter = body.isEmpty() ? null : "invalid";
                return response;
            });
            request.traceTo((stage, detail) -> log.append(detail));
            rejects(() -> ThreadsResolver.resolve(item, request, new ThreadsReadLimit()));
            String notice = body.isEmpty() ? "empty" : body.startsWith("Too") ? "rate_limit" :
                body.startsWith("Please") ? "temporary_limit" : "unspecified";
            check(count.get() == 1 && log.toString().contains("notice=" + notice) &&
                log.toString().contains("delayMs=30000") && !log.toString().contains("private") &&
                !log.toString().contains(item.id), "Limited responses report only fixed categories");
        }
    }

    private static void recovery(PublicLink item, String structured) throws Exception {
        long when = 1700000000000L;
        check(PublicRequest.Status.delay("4", when) == 4000 &&
            PublicRequest.Status.delay("Tue, 14 Nov 2023 22:13:23 GMT", when) == 3000 &&
            PublicRequest.Status.delay("Tue, 14 Nov 2023 22:10:00 GMT", when) == 0 &&
            PublicRequest.Status.delay("bad", when) > 0 &&
            PublicRequest.Status.delay(null, when) > 0 &&
            PublicRequest.Status.delay("9999999999999999999", when) > 5000, "Server cooldown bounds");
        for (String document : new String[]{PAGE, structured}) {
            int[] calls = {0};
            PublicRequest limited = new PublicRequest(url -> {
                if (++calls[0] == 1) {
                    check(url.toString().equals(BASE), "Use clean selected post first");
                    Response response = new Response(url, 429, "not user-facing", null);
                    response.retryAfter = "0";
                    return response;
                }
                check(calls[0] == 2 && url.toString().equals(BASE + "/embed"), "One matching embed");
                return new Response(url, 200, document, null);
            });
            Result result = ThreadsResolver.resolve(item, limited);
            check(result.albumItems.size() == 2 && result.videoId.equals(item.id) &&
                result.albumItems.get(1).video.get(0).url.equals(VIDEO) && calls[0] == 2, "Recover selected media");
            int[] success = {0};
            ThreadsResolver.resolve(item, new PublicRequest(url -> {
                success[0]++;
                return new Response(url, 200, document, null);
            }));
            check(success[0] == 1, "No second request for an already readable post");
        }
        java.util.List<Response> shells = new java.util.ArrayList<>();
        PublicRequest shell = new PublicRequest(url -> {
            Response reply = new Response(url, 200, shells.isEmpty() ?
                "<body><script>var classes = 'BodyContainer LinkContainer';</script>secret</body>" : PAGE, null);
            shells.add(reply);
            return reply;
        });
        StringBuilder detail = new StringBuilder();
        shell.traceTo((stage, note) -> detail.append(note));
        Result loaded = ThreadsResolver.resolve(item, shell);
        check(shells.size() == 2 && loaded.albumItems.size() == 2 &&
            shells.get(1).getURL().toString().equals(BASE + "/embed") &&
            shells.get(1).getRequestProperty("User-Agent") == null &&
            detail.toString().contains("phase=embed profile=android") &&
            detail.toString().contains("phase=selection document=page") &&
            !detail.toString().contains("secret") && !detail.toString().contains(item.id),
            "No legacy embed override or private diagnostics if a public document contains no post");
        AtomicInteger empty = new AtomicInteger();
        PublicRequest unavailable = new PublicRequest(url -> {
            int n = empty.incrementAndGet();
            check(n <= 2 && url.toString().equals(n == 1 ? BASE : BASE + "/embed"),
                "A missing public post cannot trigger a second round of requests");
            return new Response(url, 200, n == 1 ?
                "<body><script type='application/json'>{\"code\":\"" + item.id + "\"}</script></body>" :
                "<body>This post is not available.</body>", null);
        });
        rejects(() -> ThreadsResolver.resolve(item, unavailable, new ThreadsReadLimit()));
        check(empty.get() == 2, "A correct permalink without attachments cannot produce a media file");
        for (int code : new int[]{401, 403, 404, 429, 503}) {
            int[] calls = {0};
            rejects(() -> ThreadsResolver.resolve(item, new PublicRequest(url -> {
                calls[0]++;
                Response reply = new Response(url, code, "", null);
                reply.retryAfter = code == 429 || code == 503 ? "900" : "0";
                return reply;
            }), new ThreadsReadLimit()));
            check(calls[0] == 1, "Do not repeat an access restriction or long cooldown");
        }
        for (String document : new String[]{"", PAGE.replace(item.id, "OTHER_CODE")}) {
            int[] calls = {0};
            rejects(() -> ThreadsResolver.resolve(item, new PublicRequest(url -> {
                boolean first = ++calls[0] == 1;
                Response reply = new Response(url, first || document.isEmpty() ? 429 : 200, document, null);
                reply.retryAfter = "0";
                return reply;
            })));
            check(calls[0] == 2, "Never fall through to a different post or loop");
        }
        int[] counted = {0};
        rejects(() -> ThreadsResolver.resolve(item, new PublicRequest(url -> {
            counted[0]++;
            return new Response(url, 200, structured.replace("3748289942410830660", "12345"), null);
        })));
        check(counted[0] == 1, "Do not replace identified mismatches with a permissive embed");
    }

    private static void sharedLimit(PublicLink item) throws Exception {
        AtomicLong now = new AtomicLong(10000);
        AtomicInteger calls = new AtomicInteger();
        ThreadsReadLimit reads = new ThreadsReadLimit(now::get, now::addAndGet);
        PublicRequest request = new PublicRequest(url -> {
            int number = calls.incrementAndGet();
            if (number == 3) return new Response(url, 200, PAGE, null);
            check(number <= 2 && url.toString().equals(number == 1 ? BASE : BASE + "/embed"),
                "One page and at most one exact embed");
            Response response = new Response(url, 429, "sensitive response", null);
            response.retryAfter = number == 1 ? "1" : "900";
            return response;
        });
        StringBuilder trace = new StringBuilder();
        request.traceTo((stage, detail) -> trace.append(detail).append('\n'));
        try {
            ThreadsResolver.resolve(item, request, reads);
            throw new AssertionError("Repeated rate limit");
        } catch (java.io.IOException blocked) {
            check(blocked.getMessage().contains("Threads") && blocked.getMessage().contains("429") &&
                blocked.getMessage().contains("900") && !blocked.getMessage().contains("sensitive"),
                "Show the source and retry advice without a response body");
        }
        check(calls.get() == 2 && now.get() == 11000, "Wait exactly once before trying the embed");
        check(trace.toString().contains("phase=page retryHeader=true delayMs=1000") &&
            trace.toString().contains("phase=embed retryHeader=true delayMs=900000") &&
            !trace.toString().contains(item.id), "Distinguish missing headers from a server wait, without post IDs");
        PublicLink other = PublicLink.parse(BASE.replace(item.id, "DQEmdfkkSNA"));
        for (PublicLink link : new PublicLink[]{other, item}) {
            rejects(() -> ThreadsResolver.resolve(link, new PublicRequest(url -> {
                throw new AssertionError("A second job must not contact Threads during Retry-After");
            }), reads));
        }
        check(now.get() == 11000, "Long waits leave Retry available without parking a worker");
        PublicLink photo = PublicLink.parse("https://i.redd.it/independent123.jpg");
        check(RedditResolver.resolve(photo, new PublicRequest(url -> {
            throw new AssertionError("Unexpected preflight for the unrelated image");
        })).photos.size() == 1, "Other sources keep working during a Threads limit");
        now.addAndGet(896000);
        Result result = ThreadsResolver.resolve(item, request, reads);
        check(result.videoId.equals(item.id) && result.albumItems.size() == 2 && calls.get() == 3 &&
            now.get() == 911000, "Wait only for the remaining four seconds and resume the right job");
        // A first 429 with no guidance stops the job before it requests an embed.
        calls.set(0);
        try {
            ThreadsResolver.resolve(item, new PublicRequest(url -> {
                calls.incrementAndGet();
                return new Response(url, 429, "", null);
            }), reads);
            throw new AssertionError("Missing rejection");
        } catch (ThreadsReadLimit.Limited blocked) {
            check(blocked.delayMs == 30000 && blocked.getMessage().contains("30 seconds"),
                "An unspecified wait must pause on the first rejection");
        }
        check(calls.get() == 1 && now.get() == 911000, "A limited page must not trigger an embed");
        rejects(() -> ThreadsResolver.resolve(other, new PublicRequest(url -> {
            throw new AssertionError("A different Threads job must respect the shared pause");
        }), reads));
        check(now.get() == 911000, "The app must not park a transfer worker for 30 seconds");
        now.addAndGet(28_000);
        ThreadsResolver.resolve(item, new PublicRequest(url -> new Response(url, 200, PAGE, null)), reads);
        check(now.get() == 941000, "A later retry waits only for the two remaining seconds");
        check(reads.read(() -> "ready").equals("ready") && now.get() == 941000,
            "A successful public page clears the limit");
        check(!new PublicRequest.Status(429, "bad").serverDelay &&
            new PublicRequest.Status(429, "2").serverDelay,
            "A real two-second wait differs from a locally chosen wait");
    }

    private static void concurrentLimit() throws Exception {
        AtomicLong now = new AtomicLong(1000);
        ThreadsReadLimit reads = new ThreadsReadLimit(now::get, now::addAndGet);
        CountDownLatch active = new CountDownLatch(1), release = new CountDownLatch(1);
        FutureTask<String> first = new FutureTask<>(() -> reads.read(() -> {
            active.countDown();
            if (!release.await(4, TimeUnit.SECONDS)) throw new AssertionError("Concurrent worker stalled");
            return "ok";
        }));
        Thread worker = new Thread(first, "Threads-read-test");
        worker.start();
        try {
            check(active.await(3, TimeUnit.SECONDS), "Healthy requests can overlap");
            rejects(() -> reads.read(() -> { throw new PublicRequest.Status(429, "35"); }));
        } finally { release.countDown(); }
        check(first.get(3, TimeUnit.SECONDS).equals("ok"), "Earlier request finished");
        rejects(() -> reads.read(() -> { throw new AssertionError("Late success lost the newer limit"); }));
        now.addAndGet(35000);
        check(reads.read(() -> "ready").equals("ready"), "An elapsed limit allows a new request");
        rejects(() -> reads.read(() -> { throw new PublicRequest.Status(429, "1"); }));
        CountDownLatch probing = new CountDownLatch(1), reply = new CountDownLatch(1);
        FutureTask<Boolean> probe = new FutureTask<>(() -> {
            rejects(() -> reads.read(() -> {
                probing.countDown();
                if (!reply.await(3, TimeUnit.SECONDS)) throw new AssertionError("Probe stalled");
                throw new PublicRequest.Status(429, "35");
            }));
            return true;
        });
        new Thread(probe, "Threads-recovery-test").start();
        try {
            check(probing.await(3, TimeUnit.SECONDS), "One recovery request allowed");
            FutureTask<Boolean> following = new FutureTask<>(() -> {
                rejects(() -> reads.read(() -> { throw new AssertionError("Overlapping recovery reads"); }));
                return true;
            });
            new Thread(following, "Threads-following-test").start();
            reply.countDown();
            check(probe.get(3, TimeUnit.SECONDS) && following.get(3, TimeUnit.SECONDS),
                "Second job honors the extended limit");
        } finally { reply.countDown(); }
        ThreadsReadLimit stopped = new ThreadsReadLimit(now::get, ms -> { throw new InterruptedException(); });
        rejects(() -> stopped.read(() -> { throw new PublicRequest.Status(429, "2"); }));
        try {
            stopped.read(() -> { throw new AssertionError("A cancelled wait dispatched a request"); });
            throw new AssertionError("Missing cancellation");
        } catch (InterruptedException expected) { /* interrupted wait left no request behind */ }
        now.addAndGet(2000);
        check(stopped.read(() -> true), "Cancelled wait left the next read available");
    }

    // Dimensions observed for the HMD feed sample. IDs and addresses are synthetic.
    static int[][] sampleSizes() {
        return new int[][]{{1536,2048}, {1492,1989}, {2172,2896}, {3072,4096},
            {1086,1448}, {1397,1862}, {2640,3520}};
    }

    static String sampleAlbum(PublicLink item) throws Exception {
        int[][] sizes = sampleSizes();
        org.json.JSONArray album = new org.json.JSONArray();
        for (int i = 0; i < sizes.length; i++) {
            org.json.JSONArray options = new org.json.JSONArray();
            String base = "https://scontent.cdninstagram.com/album/" + i;
            options.put(new org.json.JSONObject().put("width", 300).put("height", 400)
                .put("url", base + "-thumb.jpg"));
            options.put(new org.json.JSONObject().put("width", sizes[i][0]).put("height", sizes[i][1])
                .put("url", base + ".png"));
            album.put(new org.json.JSONObject().put("media_type", 1).put("pk", 100 + i)
                .put("image_versions2", new org.json.JSONObject().put("candidates", options)));
        }
        org.json.JSONObject post = new org.json.JSONObject().put("code", item.id).put("media_type", 8)
            .put("carousel_media_count", sizes.length).put("carousel_media", album);
        return "<script type=\"application/json\">" + post + "</script>";
    }

    private static void retryCarousel(PublicLink item) throws Exception {
        int[][] sizes = sampleSizes();
        String content = sampleAlbum(item);
        AtomicLong time = new AtomicLong(10000);
        ThreadsReadLimit reads = new ThreadsReadLimit(time::get, time::addAndGet);
        AtomicInteger calls = new AtomicInteger();
        Result result = ThreadsResolver.resolve(item, new PublicRequest(url -> {
            if (calls.incrementAndGet() == 1) {
                Response limited = new Response(url, 429, "", null);
                limited.retryAfter = "2";
                return limited;
            }
            check(url.toString().equals(BASE + "/embed"), "Keep the selected carousel after throttling");
            return new Response(url, 200, content, null);
        }), reads);
        PublicResolver.validate(item, result, sizes.length);
        check(time.get() == 12000 && calls.get() == 2 && result.photos.size() == sizes.length,
            "One delayed fallback recovers all seven items");
        for (int i = 0; i < sizes.length; i++) {
            PhotoCandidate image = result.photos.get(i);
            check(image.width == sizes[i][0] && image.height == sizes[i][1] &&
                image.urls.size() == 1 && image.urls.get(0).endsWith("/" + i + ".png"),
                "Original, ordered item " + i);
        }
    }

    private static void croppedFirst(PublicLink item) throws Exception {
        String src = "https://scontent.cdninstagram.com/";
        String first = "{\"width\":160,\"height\":160,\"url\":\"" + src + "crop.jpg\"}";
        String original = "{\"width\":2316,\"height\":3088,\"url\":\"" + src + "full.jpg\"}";
        String invalid = "{\"width\":4000,\"height\":6000,\"url\":\"https://wrong.invalid/else.jpg\"}," +
            "{\"width\":5000000,\"height\":5000000,\"url\":\"" + src + "bad.jpg\"}";
        String prefix = "<script type='application/json'>{\"code\":\"" + item.id + "\",\"media_type\":1,";
        String after = "\"image_versions2\":{\"candidates\":[";
        String end = "]}}</script>";
        for (String dimensions : new String[]{"", "\"original_height\":3088,", "\"original_width\":2316,"}) {
            for (String order : new String[]{first + "," + invalid + "," + original, original + "," + first}) {
                AtomicInteger calls = new AtomicInteger();
                Result result = ThreadsResolver.resolve(item, new PublicRequest(url -> {
                    check(url.toString().equals(item.url), "Only the normal permalink may run");
                    calls.incrementAndGet();
                    return new Response(url, 200, prefix + dimensions + after + order + end, null);
                }), new ThreadsReadLimit());
                PhotoCandidate picked = result.photos.get(0);
                check(calls.get() == 1 && picked.width == 2316 && picked.height == 3088 &&
                    picked.urls.size() == 1 && picked.urls.get(0).equals(src + "full.jpg"),
                    "A cropped tile or an invalid size must not outrank the original");
            }
        }
        String square = prefix + "\"original_width\":160,\"original_height\":160," + after;
        check(ThreadsMedia.read(item, square + first + "," + original + end).photos.get(0).width == 160,
            "A declared square must stay square");
        rejects(() -> ThreadsMedia.read(item, square + original + end));
        rejects(() -> ThreadsMedia.read(item, prefix + "\"carousel_media_count\":2," + after + first + end));
        Result unknown = ThreadsMedia.read(item, prefix + after + "{\"url\":\"" + src + "only.jpg\"}" + end);
        check(unknown.photos.get(0).width == 0 && unknown.photos.get(0).height == 0,
            "Allow a sole trusted asset with missing dimensions to be measured from its bytes");
    }

    public static void main(String[] args) throws Exception {
        PublicLink item = link(THREADS, BASE.replace(".com", ".net") + "?xmt=secret", BASE);
        firstRead(item);
        sharedLimit(item);
        croppedFirst(item);
        concurrentLimit();
        retryCarousel(item);
        String shortForm = "https://www.threads.com/t/DQEmdfkkSNE";
        PublicLink compact = link(THREADS, shortForm + "/", shortForm);
        Result album = ThreadsResolver.parse(compact, PAGE.replace("</body>", "<script>ignored()</script>"));
        check(album.albumItems.size() == 2 && album.photos.size() == 1 && album.albumItems.get(1).video.get(0)
            .url.equals(VIDEO), "Gallery excludes quoted and parent posts");
        check(album.photos.get(0).width == 0 && album.photos.get(0).urls.get(0).endsWith("?x=1&y=2"),
            "Ignore presentation dimensions and decode HTML");
        check(album.pageUrl.equals(BASE) && album.profileName.equals("tester") && album.publishTimeSeconds > 0,
            "Creator and clean permalink");
        check(ThreadsResolver.parse(item, PAGE.replace(PICTURE, "")).candidates.size() == 1, "Single video");
        check(ThreadsResolver.parse(item, PAGE.replace(CLIP, "")).photos.size() == 1, "Single image");
        rejects(() -> ThreadsResolver.parse(item, PAGE.replace(PICTURE + CLIP, "")));
        rejects(() -> ThreadsResolver.parse(item, PAGE.replace("DQEmdfkkSNE", "DQEmdfkkSNA")));
        rejects(() -> ThreadsResolver.parse(item, PAGE.replace(VIDEO, "https://example.org/a.mp4")));
        rejects(() -> ThreadsResolver.parse(item, PAGE.replace(CLIP, CLIP.replace(VIDEO, ""))));
        rejects(() -> ThreadsResolver.parse(item, "<body>Login</body>"));
        check(PublicLink.parse("https://www.threads.net/@user") == null && PublicLink.parse(
            BASE.replace("www.threads.com", "www.threads.com.invalid")) == null, "No profile or lookalike links");
        String video = "{\"media_type\":2,\"pk\":\"99\",\"has_audio\":false,\"video_versions\":[" +
            "{\"width\":360,\"height\":448,\"url\":\"https://video.fbcdn.net/small.mp4\"}," +
            "{\"width\":720,\"height\":900,\"url\":\"" + VIDEO + "\"}]}";
        String structured = "<script type=\"application/json\">{\"newWrapper\":[{\"pk\":\"3748289942410830660\"," +
            "\"code\":\"DQEmdfkkSNE\",\"media_type\":8,\"carousel_media_count\":2,\"carousel_media\":[" +
            "{\"media_type\":1,\"pk\":\"1\",\"image_versions2\":{\"candidates\":[" +
            "{\"width\":600,\"height\":800,\"url\":\"" + PHOTO + "\"}]}}," + video + "]}]}</script>";
        Result rich = ThreadsMedia.read(item, structured);
        check(rich.albumItems.size() == 2 && rich.photos.get(0).width == 600 &&
            rich.albumItems.get(1).video.get(0).sourceSilent && rich.albumItems.get(1).video.get(0).width == 720,
            "Match the exact record through changing wrappers and keep highest quality and source silence");
        rejects(() -> ThreadsMedia.read(item, structured.replace("3748289942410830660", "3748289942410830661")));
        rejects(() -> ThreadsMedia.read(item, structured.replace("count\":2", "count\":3")));
        check(ThreadsMedia.read(item, structured.replace("DQEmdfkkSNE", "OTHER_CODE")) == null,
            "Related posts are never used as the source");
        recovery(item, structured);
        System.out.println("ThreadsResolverTest passed");
    }
}
