package com.codex.mediadownloader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static com.codex.mediadownloader.ControlProfile.Mark.*;

public final class PublicSourcesTest {
    interface Checked { void run() throws Exception; }

    static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    static void rejects(Checked action) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected rejection");
    }

    static PublicLink link(PublicSource source, String input, String clean) throws Exception {
        return link(source, input, clean, clean);
    }

    static PublicLink link(PublicSource source, String input, String clean, String readUrl) throws Exception {
        PublicLink parsed = PublicLink.parse(input);
        check(parsed != null && parsed.source == source && clean.equals(parsed.url), "Clean link " + input);
        check(MediaLinks.resolver(input) == source.resolver, "Resolver integration");
        check(readUrl.equals(SharedPostLink.fromText("Text " + input)), "Share intake");
        check(parsed.key().equals(MediaLinks.key(input)), "Download key");
        if (parsed.unresolved) rejects(() -> SourcePostUrl.forMetadata(input));
        else {
            check(clean.equals(SourcePostUrl.forResolved(source.platform, "", parsed.id, input)), "Saved link");
            check(parsed.key().equals(DownloadIdentity.fromResolved(source.platform, parsed.id)), "Resolved key");
            check(parsed.id.equals(DownloadHistoryQuery.searchInput(input)), "History search");
        }
        for (PublicSource other : PublicSource.values()) {
            ControlProfile profile = SourceControlCatalog.profile(other.packageName);
            for (ControlProfile.LayoutRule rule : profile.layouts) {
                String actual = profile.links.validate(rule.placement.name(), input);
                check((source == other ? readUrl : "").equals(actual), "Keep each provider's own links");
            }
        }
        return parsed;
    }

    static final class Response extends HttpURLConnection {
        final byte[] bytes;
        final String redirect;
        boolean closed;
        String retryAfter;
        String contentType;
        IOException failure;

        Response(URL url, int status, String data, String location) {
            super(url);
            bytes = data.getBytes(StandardCharsets.UTF_8);
            responseCode = status;
            redirect = location;
        }
        public void connect() {}
        public boolean usingProxy() { return false; }
        public void disconnect() { closed = true; }
        public String getContentType() { return contentType; }
        public int getResponseCode() throws IOException {
            check(!getInstanceFollowRedirects() && !getUseCaches() && getReadTimeout() > 0 &&
                getRequestProperty("Authorization") == null && getRequestProperty("Cookie") == null,
                "Anonymous bounded lookup");
            if (failure != null) throw failure;
            return responseCode;
        }
        public String getHeaderField(String key) {
            return "Retry-After".equalsIgnoreCase(key) ? retryAfter : "Location".equalsIgnoreCase(key) ? redirect : null;
        }
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        public InputStream getErrorStream() {
            return responseCode >= 400 ? new ByteArrayInputStream(bytes) : null;
        }
    }

    public static void main(String[] args) throws Exception {
        Set<String> apps = new HashSet<>();
        for (PublicSource source : PublicSource.values()) {
            check(apps.add(source.packageName) && PublicSource.fromResolver(source.resolver) == source &&
                PublicSource.platform(source.platform) == source && PublicSource.fromPackage(source.packageName) == source,
                "Provider registration");
            check(source.platform.equalsIgnoreCase(source.resolver.name()), "Flow result naming");
            ControlProfile profile = SourceControlCatalog.profile(source.packageName);
            check(profile != null && profile.share("Share", "") && !profile.share("Send message", ""),
                "Shared detection");
            for (String name : new String[]{"Open share menu", "فتح قائمة المشاركة", "开启分享菜单"}) {
                check(profile.share(name, "", "postShareBtn") && profile.share(name, ""),
                    "A named menu can open the Share controls");
                check(!profile.share(name, "Publish", "postShareBtn"), "Conflicting action label");
            }
            for (String name : new String[]{"Share now", "Share with friends", "Share to Instagram Story",
                    "Repost", "Open share menu and send", "Share as image", "Open share settings"})
                check(!profile.share(name, "", "postShareBtn"), "Reject direct or conflicting actions");
            if (source.feed != null) {
                Set<ControlProfile.Mark> layout = EnumSet.of(SHARE, ROW_SHARE, FULL_MEDIA, SCROLLING_SHARE);
                check(profile.choose(layout::contains).placement == source.feed,
                    "A tall image with a moving Share control is still a feed");
                layout.add(PLAYER);
                check(profile.choose(layout::contains).placement == source.viewer,
                    "Explicit fullscreen state has priority");
                layout.remove(PLAYER);
                layout.remove(SCROLLING_SHARE);
                check(profile.choose(layout::contains).placement == source.viewer,
                    "A separate viewer toolbar can stay fixed");
            }
            for (OverlayPlacement placement : new OverlayPlacement[] {source.viewer, source.feed}) {
                if (placement == null) continue;
                check(profile.layout(placement.name()).allowShareVia, "Optional Share via on a missing Copy action");
                check(profile.layout(placement.name()).flow.fixed() == (placement == source.viewer),
                    "Reacquire moving controls");
            }
            for (String url : new String[] {"https://127.0.0.1/private", "https://user@example.org/x",
                "https://example.org:8080/media", "file:///etc/a", "http://example.org/b", "https://127.1:443/a"})
                check(!source.media(url), "Limit media origins");
        }
        PublicLink alias = PublicLink.parse("https://k.kwai.com/AbCdEf");
        for (String target : new String[] {"https://other.test/file", "//localhost/file",
            "https://www.youtube.com/shorts/abcdefghijk", alias.url}) {
            PublicRequest client = new PublicRequest(url -> new Response(url, 302, "", target));
            rejects(() -> client.expand(alias));
        }
        rejects(() -> new PublicRequest(url -> new Response(url, 200, "<html>Sign in</html>", null)).expand(alias));
        rejects(() -> new PublicRequest(url -> new Response(url, 403, "Forbidden", null)).page(alias));
        rejects(() -> new PublicRequest(url -> new Response(url, 200, new String(new char[6291457]), null)).page(alias));
        documentProfiles();
        redirects();
        unreachableImageHosts();
        System.out.println("PublicSourcesTest passed");
    }

    private static void unreachableImageHosts() throws Exception {
        String first = "https://a.douyinpic.com/photo.webp";
        String alternate = "https://a.douyinpic.com/photo.jpg";
        String reachable = "https://b.douyinpic.com/other.jpg";
        String post = "https://www.douyin.com/note/7364955261448064283";
        StreamResolver.PhotoCandidate photo = new StreamResolver.PhotoCandidate(1, 960, 720,
            java.util.Arrays.asList(first, alternate, reachable));
        Set<String> timedOut = new HashSet<>();
        int[] opens = {0};
        PhotoStreamProbe.ConnectionFactory network = url -> {
            opens[0]++;
            if (url.getHost().startsWith("a.")) return new HttpURLConnection(url) {
                public void connect() {}
                public boolean usingProxy() { return false; }
                public void disconnect() {}
                public int getResponseCode() throws IOException { throw new java.net.SocketTimeoutException(); }
            };
            return new Response(url, 416, "", null);
        };
        PhotoStreamProbe.Plan plan = PhotoStreamProbe.plan(photo, "douyin", post, null, network, timedOut);
        check(plan.choices.size() == 1 && plan.choices.get(0).url.equals(reachable) && opens[0] == 2,
            "Skip the offline mirror and retain a host that declines byte ranges");
        PhotoStreamProbe.plan(photo, "douyin", post, null, network, timedOut);
        check(opens[0] == 3, "Only available hosts on the next album item");
        PhotoStreamProbe.plan(photo, "douyin", post, null, network);
        check(opens[0] == 5, "A new attempt can reach a recovered host");
    }

    private static void documentProfiles() throws Exception {
        // Interleave real document paths to catch per-client header state leaking across sources.
        String threads = "https://www.threads.com/@sample/post/ABC_D123456";
        String mobile = "https://likee.video/@author/video/7627102444256621106";
        String standard = "https://x.com/sample/status/1816862466816496101";
        java.util.List<Response> reads = new java.util.ArrayList<>();
        PublicRequest client = new PublicRequest(url -> {
            Response reply = new Response(url, 200, "ok", null);
            reads.add(reply);
            return reply;
        });
        for (String url : new String[] {mobile, threads, standard, threads + "/embed", mobile})
            check(client.document(url).equals("ok"), "One document for each selection");
        String mobileAgent = reads.get(0).getRequestProperty("User-Agent");
        check(reads.size() == 5 && mobileAgent != null && mobileAgent.contains("Mobile") &&
            reads.get(1).getRequestProperty("User-Agent") == null &&
            StreamResolver.USER_AGENT.equals(reads.get(2).getRequestProperty("User-Agent")) &&
            reads.get(3).getRequestProperty("User-Agent") == null &&
            mobileAgent.equals(reads.get(4).getRequestProperty("User-Agent")),
            "The validated source controls the first request, even after switching apps");
    }

    private static void redirects() throws Exception {
        String page = "https://www.threads.com/@sample/post/ABC_D123456";
        URL origin = new URL("https://video.fbcdn.net/recording");
        String target = "https://scontent.cdninstagram.com/video.mp4";
        Response first = new Response(origin, 302, "", target);
        first.setUseCaches(false);
        first.setConnectTimeout(1000);
        first.setReadTimeout(1000);
        first.setInstanceFollowRedirects(false);
        first.setRequestProperty("Range", "bytes=500-");
        first.setRequestProperty("If-Range", "validator");
        Response last = (Response) PublicMediaRedirects.open(first, page, url ->
            new Response(url, 206, "part", null));
        check(first.closed && target.equals(last.getURL().toExternalForm()) &&
            "bytes=500-".equals(last.getRequestProperty("Range")) &&
            "validator".equals(last.getRequestProperty("If-Range")), "Keep resume headers on trusted redirects");
        for (String unsafe : new String[] {origin.toString(), "file:///tmp/file", "https://localhost/x",
                "https://video.fbcdn.net.attacker.test/file", "https://example.test@video.fbcdn.net/file",
                "http://video.fbcdn.net/not-secure", "https://i.pinimg.com/other-provider"}) {
            Response hop = new Response(origin, 307, "", unsafe);
            hop.setUseCaches(false);
            hop.setReadTimeout(200);
            rejects(() -> PublicMediaRedirects.open(hop, page, url -> {
                throw new AssertionError("An invalid destination was contacted");
            }));
        }
    }
}
