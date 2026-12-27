package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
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

        boolean below(long minimumPixels) {
            return size != null && (long) size.width * size.height < minimumPixels;
        }
    }

    static final class Plan {
        final List<Choice> choices;
        final int requests;
        final long probeBytes;
        final StreamResolver.PhotoCandidate remaining;
        Plan(List<Choice> choices, int requests, long probeBytes) {
            this(choices, requests, probeBytes, null);
        }
        Plan(List<Choice> choices, int requests, long probeBytes, StreamResolver.PhotoCandidate remaining) {
            this.choices = choices; this.requests = requests; this.probeBytes = probeBytes;
            this.remaining = remaining;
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
        return plan(candidate, platform, referer, cookies, connections, new HashSet<>());
    }

    /** Hosts that never responded are quarantined for this album attempt only. */
    static Plan plan(StreamResolver.PhotoCandidate candidate, String platform, String referer,
            CookieManager cookies, ConnectionFactory connections, Set<String> timedOut) {
        boolean provider = PublicSource.platform(platform) != null;
        boolean strict = PhotoQuality.requiresListedSize(platform);
        long minimumPixels = strict && candidate.width > 0 && candidate.height > 0 ?
            (long) candidate.width * candidate.height : 0;
        // The second URL for a Reddit comment is a display copy of the same attachment.
        // Try the original first, without probing the display copy on successful saves.
        PublicLink reddit = "reddit".equals(platform) ? PublicLink.parse(referer) : null;
        boolean originalFirst = reddit != null && reddit.redditComment();
        boolean instagram = "instagram".equals(platform);
        boolean listedFirst = instagram && candidate.listing == StreamResolver.PhotoCandidate.Listing.ORIGINAL_FIRST;
        boolean measured = instagram && candidate.listing == StreamResolver.PhotoCandidate.Listing.SIZE_ONLY;
        Set<String> distinct = new HashSet<>(candidate.urls);
        List<Choice> ordered = new ArrayList<>();
        int requests = 0;
        long bytes = 0;
        Set<String> seen = new HashSet<>();
        for (String url : candidate.urls) {
            if (!seen.add(url)) continue;
            String host = provider ? mediaHost(url) : "";
            if (provider && timedOut.contains(host)) continue;
            Choice choice;
            if (distinct.size() == 1 || originalFirst || listedFirst) choice = new Choice(url, null, -1, false);
            else {
                Reader reader = new Reader(url, platform, referer, cookies, connections);
                choice = reader.read();
                requests += reader.requests;
                bytes += reader.received;
                if (provider && reader.noResponse) {
                    timedOut.add(host);
                    continue;
                }
            }
            if (choice.size != null && strict &&
                !PhotoQuality.matchesAspect(choice.size.width, choice.size.height,
                    candidate.width, candidate.height)) continue;
            // An explicit original or an actual matching header is enough for a first transfer.
            // Keep unmeasured alternatives available if the file itself fails validation.
            if (listedFirst || measured && choice.size != null && PhotoQuality.matchesListed(
                    choice.size.width, choice.size.height, candidate.width, candidate.height)) {
                List<String> rest = new ArrayList<>();
                for (Choice earlier : ordered) if (earlier.size == null) rest.add(earlier.url);
                for (String other : candidate.urls) if (seen.add(other)) rest.add(other);
                StreamResolver.PhotoCandidate remaining = rest.isEmpty() ? null :
                    new StreamResolver.PhotoCandidate(candidate.index, candidate.width, candidate.height,
                        rest, candidate.sourceId);
                return new Plan(Collections.singletonList(choice), requests, bytes, remaining);
            }
            int at = 0;
            while (at < ordered.size() && !better(choice, ordered.get(at), minimumPixels)) at++;
            ordered.add(at, choice);
        }
        return new Plan(ordered, requests, bytes);
    }

    static String mediaHost(String url) {
        java.net.URI value = PublicLink.https(url, 16384);
        return value == null ? "" : value.getHost().toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean better(Choice left, Choice right, long minimumPixels) {
        // A tiled HEIC can expose several sizes in its prefix. Give an unknown
        // option a chance before fetching previews we already know are too small.
        // A measured full-size image still wins. The saved file is checked again.
        if (left.below(minimumPixels) != right.below(minimumPixels)) return !left.below(minimumPixels);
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
        boolean retryVisitor, noResponse;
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
                connection.setInstanceFollowRedirects(PublicSource.platform(platform) == null && !"youtube".equals(platform));
                connection.setRequestProperty("User-Agent", StreamResolver.USER_AGENT);
                if (!("rednote".equals(platform) && new URL(url).getHost().endsWith(".xhscdn.com")))
                    connection.setRequestProperty("Referer", referer);
                connection.setRequestProperty("Accept", "image/heic,image/avif,image/webp,image/png,image/jpeg,image/*;q=0.8");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Range", "bytes=0-" + (PREFIX - 1));
                if (visitor) MediaRequestCookies.attach(connection, cookies, true);
                requests++;
                try {
                    connection = PublicMediaRedirects.open(connection, referer, connections::open);
                } catch (SocketTimeoutException timeout) {
                    noResponse = true;
                    throw timeout;
                }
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
