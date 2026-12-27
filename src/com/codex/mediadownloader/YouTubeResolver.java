package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Anonymous public item lookup. No account, WebView, cookies or saved playback URLs. */
final class YouTubeResolver {
    private static final String CLIENT = "20.16.38";
    private static final String WEB_CLIENT = "2.20261216.00.00";
    static final String AGENT = "com.google.android.youtube/" + CLIENT + " (Linux; U; Android 15) gzip";
    private static final int LIMIT = 6 * 1024 * 1024;
    private static final Pattern DATA = assignment("ytInitialData");
    private static final Pattern PLAYER = assignment("ytInitialPlayerResponse");

    private static Pattern assignment(String name) {
        return Pattern.compile("(?:\\b" + name + "\\b|window\\[\\s*[\"']" + name +
            "[\"']\\s*\\])\\s*=\\s*(?=\\{)");
    }

    private YouTubeResolver() { }

    static StreamResolver.Result resolve(String raw, StreamResolver.Trace trace) throws Exception {
        YouTubeLinks item = YouTubeLinks.parse(raw);
        if (item == null) throw new IOException("Invalid YouTube item link");
        StreamResolver.Result result;
        if (item.post) {
            result = resolvePost(item, trace);
        } else {
            JSONObject client = new JSONObject().put("clientName", "ANDROID").put("clientVersion", CLIENT)
                .put("hl", "en").put("androidSdkVersion", 35).put("osName", "Android").put("osVersion", "15");
            JSONObject body = new JSONObject().put("context", new JSONObject().put("client", client))
                .put("videoId", item.id);
            String content = request(YouTubeLinks.ROOT + "/youtubei/v1/player?prettyPrint=false", body, 20);
            JSONObject player;
            try { player = new JSONObject(content); }
            catch (Exception malformed) { throw new IOException("Unreadable YouTube video response"); }
            YouTubeVideo video = YouTubeVideo.parse(item, player);
            long published = publishedAt(player, item.id);
            if (published == 0) {
                // The mobile listing often omits the publication date. A missing date is optional.
                try {
                    String watch = request(item.url, null, 5);
                    published = publishedAt(initialData(watch, PLAYER), item.id);
                } catch (Exception unavailable) {
                    if (trace != null) trace.event("youtube.date", "unavailable");
                }
            }
            result = video.result(published);
        }
        if (trace != null) trace.event("youtube.resolved", "photos=" + result.photos.size() +
            " streams=" + result.candidates.size() + " dated=" + (result.publishTimeSeconds > 0));
        return result;
    }

    // The public post data is much smaller than the HTML page. Resolve the
    // canonical item first, and send only its opaque parameters to the fixed
    // browse endpoint. Never follow a URL supplied by the navigation response.
    private static StreamResolver.Result resolvePost(YouTubeLinks item, StreamResolver.Trace trace)
            throws Exception {
        JSONObject page;
        try {
            JSONObject client = new JSONObject().put("clientName", "WEB").put("clientVersion", WEB_CLIENT)
                .put("hl", "en");
            JSONObject context = new JSONObject().put("client", client);
            JSONObject navigation = new JSONObject(request(
                YouTubeLinks.ROOT + "/youtubei/v1/navigation/resolve_url?prettyPrint=false",
                new JSONObject().put("context", context).put("url", item.url), 9));
            JSONObject request = browseRequest(item, navigation);
            page = new JSONObject(request(YouTubeLinks.ROOT + "/youtubei/v1/browse?prettyPrint=false",
                request.put("context", context), 12));
            if (page.optJSONObject("contents") == null)
                throw new IOException("No public post data");
        } catch (DifferentPost conflict) {
            throw conflict;
        } catch (Exception unavailable) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Stopped");
            if (trace != null) trace.event("youtube.post", "lookup=document");
            return postDocument(item, request(item.url, null, 15));
        }
        if (trace != null) trace.event("youtube.post", "lookup=browse");
        return YouTubePost.parse(item, page);
    }

    private static final class DifferentPost extends IOException {
        DifferentPost() { super("YouTube navigation returned a different post"); }
    }

    static JSONObject browseRequest(YouTubeLinks item, JSONObject response) throws Exception {
        JSONObject endpoint = response.optJSONObject("endpoint");
        JSONObject command = endpoint == null ? null : endpoint.optJSONObject("commandMetadata");
        JSONObject web = command == null ? null : command.optJSONObject("webCommandMetadata");
        JSONObject browse = endpoint == null ? null : endpoint.optJSONObject("browseEndpoint");
        if (item == null || !item.post || web == null || browse == null)
            throw new IOException("No YouTube post endpoint");
        String target = web.optString("url");
        if (target.startsWith("/")) target = YouTubeLinks.ROOT + target;
        if (!item.url.equals(YouTubeLinks.clean(target))) throw new DifferentPost();
        String params = browse.optString("params");
        if (!"/youtubei/v1/browse".equals(web.optString("apiUrl")) ||
            !"FEpost_detail".equals(browse.optString("browseId")) ||
            !params.matches("[A-Za-z0-9_+/=%-]{1,2048}"))
            throw new IOException("Invalid YouTube post endpoint");
        return new JSONObject().put("browseId", "FEpost_detail").put("params", params);
    }

    static CookieManager anonymous() { return new CookieManager(null, CookiePolicy.ACCEPT_NONE); }

    static long publishedAt(JSONObject player, String id) {
        JSONObject details = player.optJSONObject("videoDetails");
        JSONObject micro = player.optJSONObject("microformat");
        if (details == null || !id.equals(details.optString("videoId")) || micro == null) return 0;
        JSONObject info = micro.optJSONObject("playerMicroformatRenderer");
        if (info == null) return 0;
        return timestamp(info.optString("publishDate", info.optString("uploadDate")));
    }

    static long timestamp(String isoTime) {
        try {
            return OffsetDateTime.parse(isoTime).toEpochSecond();
        } catch (Exception missing) { return 0; }
    }

    static StreamResolver.Result postDocument(YouTubeLinks item, String html) throws IOException {
        JSONObject page;
        try { page = initialData(html, DATA); }
        catch (IOException missing) { return YouTubePost.structured(item, html); }
        // A contradictory item or an incomplete media list must never be repaired
        // by taking a different image from the same page.
        return YouTubePost.parse(item, page);
    }

    private static JSONObject initialData(String html, Pattern pattern) throws IOException {
        Matcher script = pattern.matcher(html);
        for (int attempt = 0; attempt < 3 && script.find(); attempt++) {
            try {
                Object data = new JSONTokener(html.substring(script.end())).nextValue();
                if (data instanceof JSONObject) return (JSONObject) data;
            } catch (Exception malformed) {
                // JSON exception messages may contain the raw page and temporary URLs.
            }
        }
        throw new IOException("YouTube did not return public item data");
    }

    private static String request(String location, JSONObject payload, int timeout) throws Exception {
        HttpURLConnection connection = NetworkRouteStore.open(new URL(location));
        HttpDeadline deadline = new HttpDeadline(connection, timeout);
        try {
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(Math.min(timeout * 1000, 9000));
            connection.setReadTimeout(Math.min(timeout * 1000, 14000));
            boolean player = payload != null && payload.has("videoId");
            connection.setRequestProperty("User-Agent", player ? AGENT : StreamResolver.USER_AGENT);
            connection.setRequestProperty("Accept", payload == null ? "text/html,*/*;q=0.8" : "application/json");
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            if (payload != null) {
                byte[] data = payload.toString().getBytes(StandardCharsets.UTF_8);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setRequestProperty("Origin", YouTubeLinks.ROOT);
                connection.setRequestProperty("X-YouTube-Client-Name", player ? "3" : "1");
                connection.setRequestProperty("X-YouTube-Client-Version", player ? CLIENT : WEB_CLIENT);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(data.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(data); }
            }
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("YouTube public lookup returned HTTP " + status);
            try (InputStream stream = connection.getInputStream();
                 InputStream input = "gzip".equalsIgnoreCase(connection.getContentEncoding()) ?
                     new GZIPInputStream(stream) : stream) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > LIMIT) throw new IOException("YouTube response is too large");
                    bytes.write(buffer, 0, count);
                }
                return PageEvidence.remember(connection, bytes.toString("UTF-8"));
            }
        } catch (Exception failure) {
            throw deadline.translate(failure);
        } finally {
            deadline.close();
            connection.disconnect();
        }
    }
}
