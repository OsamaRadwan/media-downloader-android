package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Read published page data without executing scripts or opening an account session. */
final class FacebookHtml {
    private static final Pattern SCRIPT = Pattern.compile("(?i)<script\\b[^>]{0,2400}>");
    private static final Pattern CLOSE = Pattern.compile("(?i)</script\\s*>");
    private static final Pattern ASSIGN = Pattern.compile(
        "^(?:(?:var|let|const)\\s+)?[\\w$.]+(?:\\[['\"][\\w$.-]+['\"]\\])?\\s*=\\s*|" +
        "^for\\s*\\(\\s*;\\s*;\\s*\\)\\s*;\\s*");
    private static final Pattern PARSE = Pattern.compile("^JSON\\s*\\.\\s*parse\\s*\\(\\s*(?=[\"'])");
    private static final Pattern VIDEO_DATA = Pattern.compile("\"videoData\"\\s*:\\s*(?=\\[)");
    private static final Pattern WATCH = Pattern.compile("(?i)href=[\"'](?:https://www.facebook.com)?/watch/([A-Za-z0-9._-]{1,100})/?\\?ref=embed_video");
    private static final Pattern TITLE = Pattern.compile("(?i)href=[\"']https://www.facebook.com/watch/\\?[^\"']*?v=([0-9]+)[\"'][^>]{0,500}>([^<]{1,1000})</a>");
    private static final Pattern PREFIX = Pattern.compile("(?i)^\\s*[\\d,.]+[KMB]? views?[^|]*\\|\\s*");

    private FacebookHtml() { }

    static FacebookLinks.Link canonical(Map<String, String> head) {
        FacebookLinks.Link link = FacebookLinks.parse(head.get("canonical"));
        if (link == null || link.kind == FacebookLinks.Kind.SHORT)
            link = FacebookLinks.parse(head.get("og:url"));
        return link == null || link.kind == FacebookLinks.Kind.SHORT ? null : link;
    }

    static void inspect(String html, FacebookPage page) throws Exception {
        Matcher start = SCRIPT.matcher(html), close = CLOSE.matcher(html);
        List<int[]> deferred = new ArrayList<>();
        int offset = 0, bytes = 0, scripts = 0;
        while (scripts++ < 240 && start.find(offset)) {
            int from = start.end();
            if (!close.find(from)) break;
            int end = close.start();
            offset = close.end();
            if (end - from > 2400000) continue;
            String body = html.substring(from, end).trim();
            boolean playerData = page.link.kind == FacebookLinks.Kind.VIDEO && body.contains("\"videoData\"");
            if (!body.contains(page.link.id) && !playerData &&
                !(page.navigation != null && FacebookAlbum.navigationScript(body))) {
                if (page.grouped()) deferred.add(new int[]{from, end});
                continue;
            }
            if ((bytes += body.length()) > 4800000) break;
            Object root = data(body);
            if (root != null) {
                page.inspect(root);
                // A chunk may mention the parent before actually declaring its attachment list.
                if (page.grouped() && page.items.isEmpty()) deferred.add(new int[]{from, end});
            } else if (playerData) {
                Matcher player = VIDEO_DATA.matcher(body);
                int players = 0;
                while (player.find() && ++players <= 6) {
                    Object rows = json(body.substring(player.end()));
                    if (rows instanceof JSONArray) page.inspect(rows);
                }
            }
        }
        // Read unrelated chunks only if a selected parent has named an exact
        // child in them. Keep offsets, never retain an entire parsed document.
        for (int[] span : deferred) {
            if (page.items.isEmpty() || bytes >= 4800000) break;
            String body = html.substring(span[0], span[1]).trim();
            if (body.length() > 4800000 - bytes || !page.referencesMember(body)) continue;
            bytes += body.length();
            Object root = data(body);
            if (root != null) page.inspectDetails(root);
        }
        if (page.link.kind == FacebookLinks.Kind.VIDEO && page.complete()) {
            Matcher name = WATCH.matcher(html), title = TITLE.matcher(html);
            if (page.profile.isEmpty() && name.find()) page.profile = name.group(1);
            while (title.find()) {
                if (title.group(1).equals(page.link.id)) {
                    page.title = PublicData.entity(title.group(2));
                    break;
                }
            }
        }
    }

    private static Object data(String body) {
        Matcher prefix = ASSIGN.matcher(body).region(0, Math.min(161, body.length()));
        if (prefix.lookingAt() && prefix.end() <= 160) body = body.substring(prefix.end());
        Matcher parse = PARSE.matcher(body);
        if (parse.lookingAt()) {
            // One literal only. Do not interpret variables, concatenation or calls.
            try {
                JSONTokener t = new JSONTokener(body.substring(parse.end()));
                Object decoded = t.nextValue();
                if (!(decoded instanceof String) || t.nextClean() != ')') return null;
                char last = t.nextClean();
                if (last == ';') last = t.nextClean();
                if (last != 0) return null;
                body = ((String) decoded).trim();
            } catch (Exception invalid) { return null; }
        }
        return body.startsWith("{") || body.startsWith("[") ? json(body) : null;
    }

    private static Object json(String s) {
        try { return new JSONTokener(s).nextValue(); }
        catch (Exception | StackOverflowError malformed) { return null; }
    }

    static void enrich(FacebookPage page, Map<String, String> head) {
        String title = head.get("og:title");
        if (title != null && !"Facebook".equalsIgnoreCase(title)) {
            title = PREFIX.matcher(title).replaceFirst("").trim();
            int last = title.lastIndexOf(" | ");
            if (last > 0) title = title.substring(0, last);
            if (page.title.isEmpty()) page.title = title;
        }
        String desc = head.get("og:description");
        if (desc != null && page.caption.isEmpty()) page.caption = desc;
        if (page.date == 0 && head.containsKey("article:published_time")) {
            try { page.date = java.time.Instant.parse(head.get("article:published_time")).getEpochSecond(); }
            catch (RuntimeException ignored) { }
        }
        String cover = head.get("og:image");
        if (page.cover.isEmpty() && FacebookLinks.mediaHost(cover)) page.cover = cover;
    }
}
