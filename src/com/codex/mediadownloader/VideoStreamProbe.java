package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.CookieManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded HTTP byte-range checks before one complete video transfer. */
final class VideoStreamProbe {
    private static final int FIRST_BYTES = 8192;
    private static final int MAX_MOOV = 1024 * 1024;
    private static final int MAX_REQUESTS = 8;
    private static final Pattern RANGE = Pattern.compile("^bytes (\\d+)-(\\d+)/(\\d+)$");

    interface ConnectionFactory { HttpURLConnection open(URL url) throws Exception; }

    static final class Choice {
        final StreamResolver.Candidate candidate;
        final Mp4HeaderProbe.Result header;
        final long bytes;

        Choice(StreamResolver.Candidate candidate, Mp4HeaderProbe.Result header, long bytes) {
            this.candidate = candidate;
            this.header = header;
            this.bytes = bytes;
        }

        int width() { return header == null ? candidate.width : header.width; }
        int height() { return header == null ? candidate.height : header.height; }
    }

    static final class Plan {
        final List<Choice> choices;
        final int skippedNoAudio;
        final int rangedRequests;
        final long probeBytes;
        final String platform;
        private int reserveStart=-1;

        Plan(List<Choice> choices, int skippedNoAudio, int rangedRequests,
                long probeBytes, String platform) {
            this.choices = choices;
            this.skippedNoAudio = skippedNoAudio;
            this.rangedRequests = rangedRequests;
            this.probeBytes = probeBytes;
            this.platform = platform;
        }

        private void defer(List<StreamResolver.Candidate> fallback) {
            reserveStart=choices.size();
            for (StreamResolver.Candidate candidate:fallback)
                choices.add(new Choice(candidate,null,-1));
        }

        // Called only after a complete file passed the media checks. Retire
        // exports even if a subsequent, higher-ranked playback mirror fails.
        boolean betterAfter(int at, String selectedVariant, int width, int height, long bytes) {
            if (reserveStart>=0 && at<reserveStart) {
                choices.subList(reserveStart,choices.size()).clear();
                reserveStart=-1;
            }
            for (int i = at + 1; i < choices.size(); i++) {
                Choice other = choices.get(i);
                if (VideoQuality.better(platform, other.candidate.variant,
                    other.width(), other.height(), other.bytes, selectedVariant, width, height, bytes))
                    return true;
            }
            return false;
        }
    }

    private VideoStreamProbe() { }

    static Plan plan(List<StreamResolver.Candidate> candidates, String platform, String referer,
            CookieManager cookies) {
        return plan(candidates, platform, referer, cookies, NetworkRouteStore::open);
    }

    static Plan plan(List<StreamResolver.Candidate> candidates, String platform, String referer,
            ConnectionFactory connections) {
        return plan(candidates, platform, referer, null, connections);
    }

    static Plan plan(List<StreamResolver.Candidate> candidates, String platform, String referer,
            CookieManager cookies, ConnectionFactory connections) {
        if ("tiktok".equals(platform) && candidates.size()>1) {
            TikTokVideoPolicy.Options options=new TikTokVideoPolicy.Options(candidates);
            if (!options.playback.isEmpty() && !options.fallback.isEmpty()) {
                Plan primary=inspect(options.playback,platform,referer,cookies,connections);
                if (!primary.choices.isEmpty()) {
                    primary.defer(options.fallback);
                    return primary;
                }
                // All primary files were rejected by the header checks.
                Plan backup=inspect(options.fallback,platform,referer,cookies,connections);
                return new Plan(backup.choices,primary.skippedNoAudio+backup.skippedNoAudio,
                    primary.rangedRequests+backup.rangedRequests,primary.probeBytes+backup.probeBytes,platform);
            }
        }
        return inspect(candidates,platform,referer,cookies,connections);
    }

    private static Plan inspect(List<StreamResolver.Candidate> candidates,String platform,String referer,
            CookieManager cookies,ConnectionFactory connections) {
        Set<String> urls = new HashSet<>();
        Set<String> distinctUrls = new HashSet<>();
        for (StreamResolver.Candidate candidate : candidates) distinctUrls.add(candidate.url);
        List<Choice> choices = new ArrayList<>();
        List<Choice> silentLoops = new ArrayList<>();
        int noAudio = 0, requests = 0;
        long bytes = 0;
        for (StreamResolver.Candidate candidate : candidates) {
            if (!urls.add(candidate.url)) continue;
            if (distinctUrls.size() == 1) {
                choices.add(new Choice(candidate, null, -1));
                continue;
            }
            Reader reader = new Reader(candidate.url, referer,
                "rednote".equals(platform) && "origin".equals(candidate.variant),
                "tiktok".equals(platform) ? cookies : null, connections);
            Mp4HeaderProbe.Result header = null;
            try { header = reader.inspect(); }
            catch (Exception ignored) { /* A refused range is ranked by source listing. */ }
            requests += reader.requests;
            bytes += reader.received;
            if (reader.notMp4) continue;
            if (header != null && !header.audio && NineGagResolver.CHECK_AUDIO.equals(candidate.variant)) {
                silentLoops.add(new Choice(candidate, header, reader.total));
                continue;
            }
            if (header != null && !header.audio && !candidate.sourceSilent &&
                candidate.audioUrl.isEmpty()) {
                noAudio++;
                continue;
            }
            choices.add(new Choice(candidate, header, reader.total));
        }
        // An unlabelled 9GAG animation can have several silent encodings. Prefer a
        // rendition with sound whenever one is present, even when it is smaller.
        if (choices.isEmpty()) choices.addAll(silentLoops);
        else noAudio += silentLoops.size();
        List<Choice> ordered = new ArrayList<>();
        for (Choice choice : choices) {
            int at = 0;
            while (at < ordered.size() && !better(platform, choice, ordered.get(at))) at++;
            ordered.add(at, choice);
        }
        return new Plan(ordered, noAudio, requests, bytes, platform);
    }

    private static boolean better(String platform, Choice left, Choice right) {
        if (left.width() < 1 || left.height() < 1) return false;
        if (right.width() < 1 || right.height() < 1) return true;
        return VideoQuality.better(platform, left.candidate.variant, left.width(), left.height(),
            left.bytes, right.candidate.variant, right.width(), right.height(), right.bytes);
    }

    private static final class Reader {
        final String url, referer;
        final boolean noReferer;
        final ConnectionFactory connections;
        final CookieManager cookies;
        byte[] first;
        long total = -1;
        boolean ranges;
        int requests;
        long received;
        boolean notMp4;
        boolean visitorCookies;
        final long deadline = System.nanoTime() + 12_000_000_000L;

        Reader(String url, String referer, boolean noReferer, CookieManager cookies,
                ConnectionFactory connections) {
            this.url = url;
            this.referer = referer;
            this.noReferer = noReferer;
            this.connections = connections;
            this.cookies = cookies;
        }

        Mp4HeaderProbe.Result inspect() throws Exception {
            first = request(0, FIRST_BYTES);
            if (first == null || first.length < 8) return null;
            if (cookies != null && !visitorCookies &&
                (first[4] != 'f' || first[5] != 't' || first[6] != 'y' || first[7] != 'p')) {
                visitorCookies = true;
                first = request(0, FIRST_BYTES);
                if (first == null || first.length < 8) return null;
            }
            if (first[4] != 'f' || first[5] != 't' || first[6] != 'y' || first[7] != 'p') {
                notMp4 = true;
                return null;
            }
            long at = 0;
            for (int boxes = 0; boxes < 20; boxes++) {
                byte[] head = readAt(at, 16);
                if (head == null || head.length < 8) return null;
                long size = uint(head, 0), header = size == 1 ? 16 : 8;
                if (size == 1) {
                    if (head.length < 16 || uint(head, 8) != 0) return null;
                    size = uint(head, 12);
                } else if (size == 0) {
                    if (total <= at) return null;
                    size = total - at;
                }
                if (size < header || size > Long.MAX_VALUE - at ||
                    total > 0 && at + size > total) return null;
                if (head[4] == 'm' && head[5] == 'o' && head[6] == 'o' && head[7] == 'v') {
                    if (size > MAX_MOOV) return null;
                    byte[] moov = readAt(at, (int) size);
                    return Mp4HeaderProbe.inspectMoov(moov);
                }
                at += size;
                if (total > 0 && at >= total) return null;
            }
            return null;
        }

        private byte[] readAt(long at, int count) throws Exception {
            if (at < 0 || count < 1) return null;
            if (at + count <= first.length) return Arrays.copyOfRange(first, (int) at, (int) at + count);
            if (!ranges || total <= 0 || at >= total) return null;
            return request(at, (int) Math.min(count, total - at));
        }

        private byte[] request(long start, int count) throws Exception {
            if (requests >= MAX_REQUESTS || System.nanoTime() > deadline ||
                received + count > MAX_MOOV + FIRST_BYTES + 256) return null;
            HttpURLConnection connection = connections.open(new URL(url));
            try {
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(7000);
                connection.setInstanceFollowRedirects(PublicLink.parse(referer) == null);
                connection.setRequestProperty("User-Agent", StreamResolver.USER_AGENT);
                if (!noReferer) connection.setRequestProperty("Referer", referer);
                connection.setRequestProperty("Accept", "video/mp4,video/*;q=0.9,*/*;q=0.8");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Range", "bytes=" + start + "-" + (start + count - 1));
                if (cookies != null) MediaRequestCookies.attach(connection, cookies, visitorCookies);
                requests++;
                connection = PublicMediaRedirects.open(connection, referer, connections);
                int status = connection.getResponseCode();
                if ((status == 401 || status == 403) && cookies != null && !visitorCookies) {
                    visitorCookies = true;
                    return request(start, count);
                }
                if (status != 206 && !(status == 200 && start == 0)) return null;
                long expected = count;
                if (status == 206) {
                    Matcher match = RANGE.matcher(String.valueOf(connection.getHeaderField("Content-Range")));
                    if (!match.matches()) return null;
                    long from = Long.parseLong(match.group(1));
                    long to = Long.parseLong(match.group(2));
                    long length = Long.parseLong(match.group(3));
                    if (from != start || to < from || to >= length || to - from + 1 > count ||
                        total > 0 && total != length) return null;
                    total = length;
                    expected = to - from + 1;
                    ranges = true;
                } else if (connection.getContentLengthLong() > 0) total = connection.getContentLengthLong();
                try (InputStream input = connection.getInputStream();
                     ByteArrayOutputStream output = new ByteArrayOutputStream((int) expected)) {
                    byte[] buffer = new byte[8192];
                    while (output.size() < expected) {
                        int read = input.read(buffer, 0, (int) Math.min(buffer.length, expected - output.size()));
                        if (read < 0) break;
                        output.write(buffer, 0, read);
                    }
                    received += output.size();
                    return status == 206 && output.size() != expected ? null : output.toByteArray();
                }
            } finally { connection.disconnect(); }
        }

        private static long uint(byte[] data, int at) {
            return ((long) (data[at] & 255) << 24) | ((long) (data[at + 1] & 255) << 16) |
                ((long) (data[at + 2] & 255) << 8) | (data[at + 3] & 255);
        }
    }
}
