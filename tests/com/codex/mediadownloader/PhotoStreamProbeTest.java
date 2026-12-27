package com.codex.mediadownloader;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/** Counts bounded rendition checks separately from the one complete image transfer. */
public final class PhotoStreamProbeTest {
    public static void main(String[] args) throws Exception {
        byte[] small = png(640, 480), large = png(1920, 1440);
        AtomicInteger ranges = new AtomicInteger(), complete = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/small", e -> serve(e, small, ranges, complete));
        server.createContext("/large", e -> serve(e, large, ranges, complete));
        byte[] tiled = tiledHeicPrefix();
        server.createContext("/tiled", e -> serve(e, tiled, ranges, complete));
        AtomicInteger rateLimited = new AtomicInteger();
        server.createContext("/rate", e -> {
            rateLimited.incrementAndGet();
            e.sendResponseHeaders(429, -1);
            e.close();
        });
        server.start();
        try {
            String root = "http://127.0.0.1:" + server.getAddress().getPort();
            StreamResolver.PhotoCandidate candidate = new StreamResolver.PhotoCandidate(1,
                1920, 1440, Arrays.asList(root + "/small", root + "/large"));
            PhotoStreamProbe.Plan plan = PhotoStreamProbe.plan(candidate, "instagram", root,
                null, url -> (HttpURLConnection) url.openConnection());
            check(plan.choices.size() == 2 && plan.choices.get(0).url.endsWith("/large"),
                "decoded dimensions rank the larger photo first");
            check(plan.requests == 2 && ranges.get() == 2 && complete.get() == 0 &&
                plan.probeBytes < small.length + large.length,
                "only bounded ranges fetched for alternatives");
            HttpURLConnection selected = (HttpURLConnection) new URL(plan.choices.get(0).url).openConnection();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (InputStream input = selected.getInputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            } finally { selected.disconnect(); }
            check(Arrays.equals(large, output.toByteArray()) && complete.get() == 1,
                "one complete response produces the highest-resolution output");
            int before = ranges.get();
            PhotoStreamProbe.Plan duplicate = PhotoStreamProbe.plan(
                new StreamResolver.PhotoCandidate(1, 640, 480,
                    Arrays.asList(root + "/small", root + "/small")),
                "instagram", root, null, url -> (HttpURLConnection) url.openConnection());
            check(duplicate.choices.size() == 1 && ranges.get() == before,
                "one distinct image URL needs no probe");
            for (StreamResolver.PhotoCandidate.Listing source : new StreamResolver.PhotoCandidate.Listing[]{
                    StreamResolver.PhotoCandidate.Listing.ORIGINAL_FIRST, StreamResolver.PhotoCandidate.Listing.SIZE_ONLY}) {
                StreamResolver.PhotoCandidate original = new StreamResolver.PhotoCandidate(1, 1920, 1440,
                    Arrays.asList(root + "/large", root + "/small", root + "/large"), "123", source);
                PhotoStreamProbe.Plan first = PhotoStreamProbe.plan(original, "instagram", root, null,
                    url -> (HttpURLConnection) url.openConnection());
                int probes = source == StreamResolver.PhotoCandidate.Listing.ORIGINAL_FIRST ? 0 : 1;
                check(first.requests == probes && first.choices.size() == 1 &&
                    first.choices.get(0).url.endsWith("/large"), "Stop at the listed or measured original");
                check(first.remaining != null && first.remaining.sourceId.equals("123") &&
                    first.remaining.listing == StreamResolver.PhotoCandidate.Listing.UNKNOWN &&
                    first.remaining.urls.size() == 1 && first.remaining.urls.get(0).endsWith("/small"),
                    "Retain each alternative once without another attempt at the rejected original");
            }
            StreamResolver.PhotoCandidate delayed = new StreamResolver.PhotoCandidate(1, 1920, 1440,
                Arrays.asList(root + "/small", root + "/large", root + "/tiled"), "124",
                StreamResolver.PhotoCandidate.Listing.SIZE_ONLY);
            PhotoStreamProbe.Plan later = PhotoStreamProbe.plan(delayed, "instagram", root, null,
                url -> (HttpURLConnection) url.openConnection());
            check(later.requests == 2 && later.choices.get(0).url.endsWith("/large") &&
                later.remaining.urls.size() == 1 && later.remaining.urls.get(0).endsWith("/tiled"),
                "A thumbnail cannot end the search and the unused image receives no request");
            check(plan.knownBetterAfter(0, 640, 480, small.length) == false,
                "the highest known rendition needs no further full transfer");
            check(PhotoHeaderProbe.inspect(jpeg(800, 600)).width == 800,
                "JPEG frame dimensions are read from the header");
            check(PhotoHeaderProbe.inspect(tiled) == null, "Tiles alone cannot establish the original size");
            StreamResolver.PhotoCandidate tiledPhoto = new StreamResolver.PhotoCandidate(1, 4002, 3001,
                Arrays.asList(root + "/large", root + "/small", root + "/tiled"));
            int initial = complete.get();
            PhotoStreamProbe.Plan heic = PhotoStreamProbe.plan(tiledPhoto, "rednote", root, null,
                url -> (HttpURLConnection) url.openConnection());
            check(heic.requests == 3 && heic.choices.size() == 3 && complete.get() == initial &&
                heic.choices.get(0).url.endsWith("/tiled") && heic.choices.get(1).url.endsWith("/large") &&
                !heic.knownBetterAfter(0, 4002, 3001, tiled.length),
                "Check a possible original before downloading undersized previews");
            HttpURLConnection original = (HttpURLConnection) new URL(heic.choices.get(0).url).openConnection();
            try (InputStream input = original.getInputStream()) {
                byte[] buffer = new byte[8192];
                int read = 0, n;
                while ((n = input.read(buffer)) != -1) read += n;
                check(read == tiled.length && complete.get() == initial + 1, "Only the original transferred fully");
            } finally { original.disconnect(); }
            for (int listed : new int[]{0, 1920}) {
                PhotoStreamProbe.Plan known = PhotoStreamProbe.plan(new StreamResolver.PhotoCandidate(1,
                    listed, listed == 0 ? 0 : 1440, Arrays.asList(root + "/tiled", root + "/large")),
                    "rednote", root, null, url -> (HttpURLConnection) url.openConnection());
                check(known.choices.get(0).url.endsWith("/large"),
                    "A measured full-size option still wins over an unknown image");
            }
            PhotoStreamProbe.plan(new StreamResolver.PhotoCandidate(1, 640, 480,
                Arrays.asList(root + "/rate", root + "/large")), "tiktok", root,
                new CookieManager(), url -> (HttpURLConnection) url.openConnection());
            check(rateLimited.get() == 1, "rate limits do not trigger a visitor-cookie retry");
        } finally { server.stop(0); }
        System.out.println("PhotoStreamProbeTest passed");
    }

    private static byte[] tiledHeicPrefix() {
        java.nio.ByteBuffer data = java.nio.ByteBuffer.allocate(200000);
        data.putInt(16).putInt(0x66747970).putInt(0x68656963).putInt(0); // ftyp, heic
        data.putInt(20).putInt(0x69737065).putInt(0).putInt(640).putInt(896); // ispe for a tile
        data.putInt(20).putInt(0x69737065).putInt(0).putInt(4002).putInt(3001);
        return data.array();
    }

    private static byte[] png(int width, int height) {
        byte[] data = new byte[200000];
        data[0] = (byte) 0x89; data[1] = 'P'; data[2] = 'N'; data[3] = 'G';
        data[16] = (byte) (width >> 24); data[17] = (byte) (width >> 16);
        data[18] = (byte) (width >> 8); data[19] = (byte) width;
        data[20] = (byte) (height >> 24); data[21] = (byte) (height >> 16);
        data[22] = (byte) (height >> 8); data[23] = (byte) height;
        return data;
    }
    private static byte[] jpeg(int width, int height) {
        return new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xc0,
            0, 11, 8, (byte) (height >> 8), (byte) height,
            (byte) (width >> 8), (byte) width, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }
    private static void serve(HttpExchange exchange, byte[] data, AtomicInteger ranges,
            AtomicInteger complete) throws java.io.IOException {
        try {
            boolean partial = exchange.getRequestHeaders().getFirst("Range") != null;
            int length = partial ? Math.min(data.length, 65536) : data.length;
            if (partial) {
                ranges.incrementAndGet();
                exchange.getResponseHeaders().set("Content-Range",
                    "bytes 0-" + (length - 1) + "/" + data.length);
            } else complete.incrementAndGet();
            exchange.sendResponseHeaders(partial ? 206 : 200, length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(data, 0, length); }
        } finally { exchange.close(); }
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
