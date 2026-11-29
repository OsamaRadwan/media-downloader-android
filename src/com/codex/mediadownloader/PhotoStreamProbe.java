package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded image-header checks used to choose one complete photo rendition. */
final class PhotoStreamProbe {
    private static final int PREFIX = 65536;
    private static final Pattern RANGE = Pattern.compile("^bytes 0-(\\d+)/(\\d+)$");
    interface ConnectionFactory { HttpURLConnection open(URL url) throws Exception; }

    static final class Choice {
        final String url;
        final PhotoHeaderProbe.Size size;
        final long bytes;
        final boolean visitorCookies;
        Choice(String url, PhotoHeaderProbe.Size size, long bytes, boolean visitorCookies) {
            this.url = url; this.size = size; this.bytes = bytes; this.visitorCookies = visitorCookies;
        }
    }

    static final class Plan {
        final List<Choice> choices;
        final int requests;
        final long probeBytes;
        Plan(List<Choice> choices, int requests, long probeBytes) {
            this.choices = choices; this.requests = requests; this.probeBytes = probeBytes;
        }
        boolean knownBetterAfter(int index, int width, int height, long bytes) {
            for (int i = index + 1; i < choices.size(); i++) {
                Choice other = choices.get(i);
                if (other.size != null && PhotoQuality.better(other.size.width, other.size.height,
                    other.bytes, width, height, bytes)) return true;
            }
            return false;
        }
    }

    private PhotoStreamProbe() { }
    static Plan plan(StreamResolver.PhotoCandidate candidate, String platform, String referer,
            CookieManager cookies) {
        return plan(candidate, platform, referer, cookies, NetworkRouteStore::open);
    }
    static Plan plan(StreamResolver.PhotoCandidate candidate, String platform, String referer,
            CookieManager cookies, ConnectionFactory connections) {
        Set<String> distinct = new HashSet<>(candidate.urls);
        List<Choice> ordered = new ArrayList<>();
        int requests = 0;
        long bytes = 0;
        Set<String> seen = new HashSet<>();
        for (String url : candidate.urls) {
            if (!seen.add(url)) continue;
            Choice choice;
            if (distinct.size() == 1) choice = new Choice(url, null, -1, false);
            else {
                Reader reader = new Reader(url, platform, referer, cookies, connections);
                choice = reader.read();
                requests += reader.requests;
                bytes += reader.received;
            }
            if (choice.size != null && ("instagram".equals(platform) || "rednote".equals(platform)) &&
                !PhotoQuality.matchesAspect(choice.size.width, choice.size.height,
                    candidate.width, candidate.height)) continue;
            int at = 0;
            while (at < ordered.size() && !better(choice, ordered.get(at))) at++;
            ordered.add(at, choice);
        }
        return new Plan(ordered, requests, bytes);
    }

    private static boolean better(Choice left, Choice right) {
        if (left.size == null) return false;
        if (right.size == null) return true;
        return PhotoQuality.better(left.size.width, left.size.height, left.bytes,
            right.size.width, right.size.height, right.bytes);
    }

    private static final class Reader {
        final String url, platform, referer;
        final CookieManager cookies;
        final ConnectionFactory connections;
        int requests;
        long received;
        boolean retryVisitor;
        Reader(String url, String platform, String referer, CookieManager cookies,
                ConnectionFactory connections) {
            this.url = url; this.platform = platform; this.referer = referer;
            this.cookies = cookies; this.connections = connections;
        }
        Choice read() {
            Choice publicChoice = request(false);
            if (!retryVisitor || !"tiktok".equals(platform) || cookies == null)
                return publicChoice;
            Choice visitorChoice = request(true);
            return visitorChoice.size == null ? publicChoice : visitorChoice;
        }
        private Choice request(boolean visitor) {
            HttpURLConnection connection = null;
            try {
                connection = connections.open(new URL(url));
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(7000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", StreamResolver.USER_AGENT);
                if (!("rednote".equals(platform) && new URL(url).getHost().endsWith(".xhscdn.com")))
                    connection.setRequestProperty("Referer", referer);
                connection.setRequestProperty("Accept", "image/heic,image/avif,image/webp,image/png,image/jpeg,image/*;q=0.8");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Range", "bytes=0-" + (PREFIX - 1));
                if (visitor) MediaRequestCookies.attach(connection, cookies, true);
                requests++;
                int status = connection.getResponseCode();
                if (!visitor && (status == 401 || status == 403)) retryVisitor = true;
                if (status != 200 && status != 206) return new Choice(url, null, -1, visitor);
                if (!visitor && connection.getContentType() != null &&
                    connection.getContentType().toLowerCase(java.util.Locale.ROOT).contains("text/html"))
                    retryVisitor = true;
                long total = connection.getContentLengthLong();
                if (status == 206) {
                    Matcher match = RANGE.matcher(String.valueOf(connection.getHeaderField("Content-Range")));
                    if (!match.matches() || Long.parseLong(match.group(1)) >= PREFIX)
                        return new Choice(url, null, -1, visitor);
                    total = Long.parseLong(match.group(2));
                }
                try (InputStream input = connection.getInputStream();
                     ByteArrayOutputStream output = new ByteArrayOutputStream(PREFIX)) {
                    byte[] buffer = new byte[8192];
                    while (output.size() < PREFIX) {
                        int count = input.read(buffer, 0, Math.min(buffer.length, PREFIX - output.size()));
                        if (count < 0) break;
                        output.write(buffer, 0, count);
                    }
                    received += output.size();
                    return new Choice(url, PhotoHeaderProbe.inspect(output.toByteArray()), total, visitor);
                }
            } catch (Exception ignored) {
                return new Choice(url, null, -1, visitor);
            } finally { if (connection != null) connection.disconnect(); }
        }
    }
}
