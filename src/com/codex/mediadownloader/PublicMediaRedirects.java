package com.codex.mediadownloader;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/** Follow public file redirects only within the same provider's media domains.
 * Preserve byte ranges, including If-Range on resumption. Never forward cookies or credentials. */
final class PublicMediaRedirects {
    private static final String[] HEADERS = {"User-Agent", "Accept", "Accept-Encoding", "Referer", "Range", "If-Range"};

    private PublicMediaRedirects() { }

    static HttpURLConnection open(HttpURLConnection original, String postUrl,
                                  VideoStreamProbe.ConnectionFactory factory) throws Exception {
        PublicLink post = PublicLink.parse(postUrl);
        if (post == null) return PageEvidence.directOnly(original);
        String[] request = new String[HEADERS.length];
        for (int i = 0; i < HEADERS.length; i++) request[i] = original.getRequestProperty(HEADERS[i]);
        int connect = original.getConnectTimeout(), read = original.getReadTimeout();
        HttpURLConnection current = original;
        Set<String> visited = new HashSet<>();
        try {
            for (int i = 0; i < 4; i++) {
                String address = current.getURL().toExternalForm();
                if (!post.permitsMedia(address) || !visited.add(address))
                    throw new IOException("Unexpected media location");
                current.setInstanceFollowRedirects(false);
                current.setUseCaches(false);
                // Android may try every IP in a CDN pool, each with a new socket timeout.
                // Bound header acquisition only. A large successful transfer can keep streaming.
                int seconds = read > 0 && read <= 7000 ? 9 : 22;
                int status;
                try (HttpDeadline deadline = new HttpDeadline(current, seconds)) {
                    try { status = current.getResponseCode(); }
                    catch (Exception failure) { throw deadline.translate(failure); }
                }
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                    return current;
                String next = current.getHeaderField("Location");
                if (next == null || next.isEmpty() || next.length() > 16384 || i == 3)
                    throw new IOException("Invalid media redirect");
                URL target = new URL(current.getURL(), next);
                if (!post.permitsMedia(target.toExternalForm()) || visited.contains(target.toExternalForm()))
                    throw new IOException("Media redirected outside its provider or in a loop");
                if (post.source == PublicSource.BLUESKY &&
                    !BlueskyBlob.identity(original.getURL().toURI()).equals(BlueskyBlob.identity(target.toURI())))
                    throw new IOException("The Bluesky redirect changed the selected media");
                if ((post.redditComment() || post.source == PublicSource.REDDIT && post.id.startsWith("img_")) &&
                        !RedditComment.assetId(original.getURL().toExternalForm())
                        .equals(RedditComment.assetId(target.toExternalForm())))
                    throw new IOException("Reddit redirected to a different picture");
                if (post.source == PublicSource.NINEGAG && !post.id.equals(NineGagResolver.assetId(target.toURI())))
                    throw new IOException("9GAG redirected to a different post");
                current.disconnect();
                current = factory.open(target);
                current.setConnectTimeout(connect);
                current.setReadTimeout(read);
                for (int k = 0; k < HEADERS.length; k++) {
                    if (request[k] != null) current.setRequestProperty(HEADERS[k], request[k]);
                }
            }
            throw new IOException("Too many media redirects");
        } catch (Exception failure) {
            if (current != original) current.disconnect();
            throw failure;
        }
    }
}
