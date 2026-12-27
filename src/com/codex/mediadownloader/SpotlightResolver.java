package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;
import static com.codex.mediadownloader.StreamResolver.*;

/** Only the selected public Spotlight clip. Never read chat, stories, or the recommended feed. */
final class SpotlightResolver {
    private static final Pattern SCRIPT = Pattern.compile("(?i)<script\\b([^>]{0,1024})>");
    private static final Pattern PLAYER = Pattern.compile("\"video\"\\s*:\\s*(?=\\{)");
    private static final String PUSH = "__next_f.push(";

    private SpotlightResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        // The first-party embed addresses a single Snap, even when the share omits its owner.
        String embed = "https://www.snapchat.com/spotlight/" + item.id + "/embed";
        try {
            return parse(item, client.document(embed));
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted() || HttpDeadline.nameLookupFailed(unavailable))
                throw unavailable;
            PublicRequest.Page page = client.page(item);
            return parse(page.item, page.text);
        }
    }

    static Result parse(PublicLink item, String html) throws IOException {
        if (item == null || item.source != PublicSource.SNAPCHAT || item.unresolved)
            throw new IOException("Select a public Spotlight link");
        String canonical = canonical(html);
        if (!canonical.isEmpty() && !matches(item, canonical))
            throw new IOException("Snapchat opened a different Spotlight");
        PublicPost post = new PublicPost(item);
        List<Candidate> options = new ArrayList<>();
        StringBuilder chunks = new StringBuilder();
        Matcher script = SCRIPT.matcher(html);
        int at = 0;
        for (int i = 0; i < 512 && script.find(at); i++) {
            int end = html.indexOf("</script", script.end());
            if (end < 0) break;
            at = end + 8;
            String attrs = script.group(1);
            String body = html.substring(script.end(), end).trim();
            if ("application/ld+json".equalsIgnoreCase(attribute(attrs, "type"))) {
                JSONObject v = object(body);
                if (v == null || !"VideoObject".equals(text(v, "@type")) || !matches(item, text(v, "url"))) continue;
                post.addVideo(options, text(v, "contentUrl"), v.optInt("width"), v.optInt("height"), 0, false);
                post.title = text(v, "name");
                post.caption = text(v, "description");
                post.published = time(text(v, "uploadDate"));
                post.cover = text(v, "thumbnailUrl");
            } else if ("__NEXT_DATA__".equals(attribute(attrs, "id"))) {
                JSONObject props = child(object(body), "props", "pageProps");
                video(post, options, child(props, "video"), false);
            } else if (body.startsWith("self." + PUSH) || body.startsWith(PUSH)) {
                int start = body.indexOf(PUSH) + PUSH.length(), close = body.lastIndexOf(')');
                if (close <= start) continue;
                try {
                    JSONArray frame = new JSONArray(body.substring(start, close));
                    if (frame.optInt(0) == 1 && frame.opt(1) instanceof String) chunks.append(frame.optString(1));
                } catch (Exception ignored) { /* Not a data frame. */ }
            }
        }

        // React can split one JSON value across several strings. Decode the strings as
        // data and read only a named player object, never the next URL in the document.
        Matcher player = PLAYER.matcher(chunks);
        for (int n = 0; n < 48 && player.find(); n++) {
            int start = player.end();
            JSONObject v = object(chunks.substring(start, Math.min(chunks.length(), start + 65536)));
            video(post, options, v, true);
        }
        if (options.isEmpty()) throw new IOException("No public video for this Snapchat Spotlight");
        post.video(item.id, options);
        return post.finish(1);
    }

    private static boolean matches(PublicLink item, String url) {
        PublicLink page = PublicLink.parse(url);
        return page != null && page.source == item.source && item.id.equals(page.id);
    }

    private static String field(JSONObject data, String key, boolean flight) {
        String value = text(data, key);
        // In streamed React data an unescaped "$" denotes a reference or a
        // missing value. A literal dollar sign is encoded as "$$".
        if (!flight || !value.startsWith("$")) return value;
        return value.startsWith("$$") ? value.substring(1) : "";
    }

    private static void video(PublicPost post, List<Candidate> options, JSONObject v, boolean flight) {
        if (v == null || !post.link.id.equals(text(v, "id", "rawSnapId"))) return;
        String url = text(v, "videoUrl");
        if (!post.link.source.media(url)) return;
        boolean silent = Boolean.FALSE.equals(v.opt("hasAudio")) || Boolean.TRUE.equals(v.opt("isSilent"));
        post.addVideo(options, url, v.optInt("width"), v.optInt("height"), v.optInt("bitrate"), silent);
        // The structured entry may have already supplied dimensions for
        // the same file, without the player's explicit silent-source flag.
        if (silent) for (int i = 0; i < options.size(); i++) {
            Candidate c = options.get(i);
            if (url.equals(c.url) && !c.sourceSilent)
                options.set(i, new Candidate(c.url, c.width, c.height, c.bitrate, c.variant, true));
        }
        String author = field(v, "postingUsername", flight);
        if (author.matches("[a-zA-Z0-9._-]{1,40}")) post.profile = author;
        String account = field(v, "postingBusinessProfileId", flight);
        if (account.matches("[a-zA-Z0-9._-]{1,64}")) post.account = account;
        if (post.account.isEmpty()) post.account = post.profile;
        String caption = field(v, "caption", flight);
        if (!caption.isEmpty()) post.caption = caption;
        if (!post.asset(text(v, "posterUrl")).isEmpty()) post.cover = text(v, "posterUrl");
        if (post.published == 0) post.published = time(text(v, "uploadTimestampMs"));
    }
}
