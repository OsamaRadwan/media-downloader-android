package com.codex.mediadownloader;

import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded URL discovery inside an already verified post's media object. */
final class PublicMediaUrls {
    enum Kind { PHOTO, VIDEO }

    private PublicMediaUrls() { }

    static List<String> collect(Object media, Kind kind, int limit) {
        return collect(media, kind, limit, null, null);
    }

    static List<String> collect(Object media, Kind kind, int limit,
            String identityKey, String expectedId) {
        Set<String> urls = new LinkedHashSet<>();
        visit(media, kind, 0, new int[]{0}, Math.min(64, Math.max(0, limit)),
            identityKey, expectedId, urls);
        return new ArrayList<>(urls);
    }

    private static void visit(Object node, Kind kind, int depth, int[] visited,
                              int limit, String identityKey, String expectedId,
                              Set<String> urls) {
        if (node == null || depth > 7 || visited[0]++ >= 512 || urls.size() >= limit) return;
        if (node instanceof String) {
            String url = (String) node;
            if (safeUrl(url)) urls.add(url);
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (identityKey != null) {
                String foundId = object.optString(identityKey, "");
                if (!foundId.isEmpty() && !foundId.equalsIgnoreCase(expectedId)) return;
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext() && urls.size() < limit) {
                String key = keys.next();
                if (!skip(key, kind)) visit(object.opt(key), kind, depth + 1, visited,
                    limit, identityKey, expectedId, urls);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && urls.size() < limit; i++)
                visit(array.opt(i), kind, depth + 1, visited, limit,
                    identityKey, expectedId, urls);
        }
    }

    static boolean skip(String key, Kind kind) {
        String name = key.toLowerCase(Locale.ROOT);
        if (name.contains("user") || name.contains("author") || name.contains("caption") ||
            name.contains("profile") || name.contains("avatar") || name.contains("share") ||
            name.contains("comment") || name.contains("music") || name.contains("sound") ||
            name.contains("related") || name.contains("recommend") || name.contains("suggest") ||
            (name.contains("audio") && !name.contains("video")) ||
            name.contains("location")) return true;
        return kind == Kind.VIDEO && (name.contains("image") || name.contains("photo") ||
            name.contains("cover") || name.contains("thumb") || name.contains("poster") ||
            name.contains("display")) ||
            kind == Kind.PHOTO && name.contains("video");
    }

    static boolean safeUrl(String url) {
        if (url == null || url.length() < 12 || url.length() > 4096) return false;
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            return "https".equalsIgnoreCase(uri.getScheme()) &&
                host.indexOf('.') > 0 && !host.equals("localhost") &&
                !host.endsWith(".local") && !host.matches("[0-9.]+") &&
                host.indexOf(':') < 0 &&
                uri.getUserInfo() == null && uri.getPort() == -1 &&
                uri.getRawPath() != null && !uri.getRawPath().isEmpty();
        } catch (Exception ignored) { return false; }
    }
}
