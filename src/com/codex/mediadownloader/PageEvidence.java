package com.codex.mediadownloader;

import java.net.HttpURLConnection;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;

/**
 * Scoped to a single download worker, including its existing retry pass. This is a reference to an
 * already-read public response, never another request. No persistent cache or cross-job values.
 */
final class PageEvidence implements AutoCloseable {
    private static final ThreadLocal<PageEvidence> CURRENT = new ThreadLocal<>();
    // Some native clients receive only empty document tags. There is no representation
    // to replay in that case. Keep the existing HTML reader eligible for its own request.
    private static final java.util.regex.Pattern EMPTY_WRAPPER=java.util.regex.Pattern.compile(
        "(?i)\\s*+(?:<!doctype\\s++html>\\s*+)?<html>\\s*+(?:<head>\\s*+</head>\\s*+)?"+
        "(?:<body>\\s*+</body>\\s*+)?</html>\\s*+");
    final String key;
    private final Set<String> recovered = new HashSet<>();
    boolean observing, attempted, rendered, stopped, cancelled;
    int expected;
    String address="", document="", policy="", embedded="";

    PageEvidence(String link) {
        key=MediaLinks.key(link);
        CURRENT.set(this);
    }

    static PageEvidence current() { return CURRENT.get(); }

    static String remember(HttpURLConnection http,String content) {
        PageEvidence lease=CURRENT.get();
        if (lease==null || !lease.observing || content==null) return content;
        try {
            // Only a verified post response may be replayed. A same-ID embed is independent
            // evidence for passive structured data only. It must never replace the page.
            String url=http.getURL().toExternalForm();
            if (url.endsWith("/embed/") || url.endsWith("/embed")) {
                String canonical=url.substring(0,url.lastIndexOf("/embed"));
                if ((lease.key.startsWith("instagram:post:") || lease.key.startsWith("threads:")) &&
                    lease.key.equals(MediaLinks.key(canonical)) && PublicLink.https(url,8192)!=null &&
                    "GET".equals(http.getRequestMethod()) && http.getHeaderField("Content-Disposition")==null &&
                    content.length()<=4*1024*1024 && !content.isEmpty() &&
                    "text/html".equalsIgnoreCase(String.valueOf(http.getContentType()).split(";",2)[0].trim()))
                    lease.embedded=content;
                return content;
            }
            String actual=MediaLinks.key(url);
            if (actual.isEmpty() || actual.contains(":link:") ||
                    !actual.equals(lease.key) && !(lease.key.contains(":link:") &&
                    actual.startsWith(lease.key.substring(0,lease.key.indexOf(':')+1)))) return content;
            String mime=http.getContentType();
            if (mime==null || !mime.toLowerCase(Locale.ROOT).split(";",2)[0].trim().equals("text/html") ||
                    !"GET".equals(http.getRequestMethod()) || http.getHeaderField("Content-Disposition")!=null)
                return content;
            if (content.isEmpty() || content.length()>4*1024*1024) { lease.stopped=true; return content; }
            if (content.length()<=1024 && EMPTY_WRAPPER.matcher(content).matches()) return content;
            String policy=http.getHeaderField("Content-Security-Policy");
            if (policy!=null && (policy.length()>8192 || policy.contains("\n") || policy.contains("\r"))) {
                lease.stopped=true;
                return content;
            }
            lease.policy=policy==null?"":policy;
            lease.address=url;
            lease.document=content;
        } catch (RuntimeException ignored) { /* Evidence must never change the provider's return value. */ }
        return content;
    }

    void forget() { observing=false; document=""; address=""; policy=""; embedded=""; }

    void transferring(StreamResolver.Result result) {
        for (StreamResolver.Candidate c:result.candidates) track(c);
        for (StreamResolver.AlbumItem item:result.albumItems) {
            if(item.photo!=null) recovered.addAll(item.photo.urls);
            else for (StreamResolver.Candidate c:item.video) track(c);
        }
    }
    private void track(StreamResolver.Candidate stream) {
        recovered.add(stream.url);
        if(!stream.audioUrl.isEmpty()) recovered.add(stream.audioUrl);
    }

    static HttpURLConnection directOnly(HttpURLConnection connection) {
        PageEvidence lease=CURRENT.get();
        if (lease!=null && lease.recovered.contains(connection.getURL().toExternalForm()))
            connection.setInstanceFollowRedirects(false);
        return connection;
    }

    @Override public void close() {
        forget(); recovered.clear(); CURRENT.remove();
    }
}
