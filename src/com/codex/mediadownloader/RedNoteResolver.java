package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reads media listed by a public RedNote share page, without the installed app's session. */
final class RedNoteResolver {
    private static final String MOBILE_AGENT = "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final Pattern NOTE_PATH = Pattern.compile("^/(?:discovery/item|explore)/([a-fA-F0-9]{24})/?$");
    private static final int MAX_PAGE_BYTES = 4_000_000;

    private RedNoteResolver() { }

    static boolean accepts(String link) {
        try {
            URI uri = new URI(link);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getPort() != -1) return false;
            host = host.toLowerCase(java.util.Locale.ROOT);
            if ("xhslink.cn".equals(host) || "www.xhslink.cn".equals(host))
                return uri.getPath().matches("^/o/[A-Za-z0-9]{6,32}$");
            return ("www.rednote.com".equals(host) || "www.xiaohongshu.com".equals(host)) &&
                NOTE_PATH.matcher(uri.getPath()).matches();
        } catch (Exception ignored) { return false; }
    }

    static StreamResolver.Result resolve(String link, StreamResolver.Trace trace) throws Exception {
        if (!accepts(link)) throw new Exception("Invalid RedNote post link");
        StringBuilder resolved = new StringBuilder();
        String html = fetch(link, trace, resolved);
        return parse(html, resolved.length() == 0 ? link : resolved.toString(), trace);
    }

    static StreamResolver.Result parse(String html, String link, StreamResolver.Trace trace) throws Exception {
        String marker = "window.__INITIAL_STATE__=";
        int start = html.indexOf(marker);
        JSONObject note = null;
        if (start >= 0) {
            start += marker.length();
            int end = html.indexOf("</script>", start);
            if (end >= 0 && end - start <= MAX_PAGE_BYTES) {
                String raw = html.substring(start, end).replaceAll(":undefined(?=[,}])", ":null").trim();
                if (raw.endsWith(";")) raw = raw.substring(0, raw.length() - 1);
                try {
                    JSONObject state = new JSONObject(raw);
                    JSONObject noteData = state.optJSONObject("noteData");
                    JSONObject data = noteData == null ? null : noteData.optJSONObject("data");
                    note = data == null ? null : data.optJSONObject("noteData");
                } catch (Exception malformed) { /* An exact post in another script may still be usable. */ }
            }
        }
        Matcher exact = NOTE_PATH.matcher(new URI(link).getPath());
        if (exact.matches() && (note == null ||
            !exact.group(1).equalsIgnoreCase(note.optString("noteId", "")) ||
            !hasPublicMediaShape(note))) {
            for (JSONObject root : PublicPageJson.objects(html, MAX_PAGE_BYTES)) {
                JSONObject found = findExactPublicNote(root, exact.group(1), 0, new int[]{0});
                if (found != null) { note = found; break; }
            }
        }
        if (note == null) throw new Exception("RedNote exposed no usable public media for this post");
        String id = note.optString("noteId", "");
        if (!id.matches("[a-fA-F0-9]{24}")) throw new Exception("RedNote post ID is missing");
        Matcher requested = NOTE_PATH.matcher(new URI(link).getPath());
        if (requested.matches() && !id.equalsIgnoreCase(requested.group(1)))
            throw new Exception("RedNote returned a different post");
        JSONObject author = note.optJSONObject("user");
        String account = author == null ? "" : author.optString("userId", "");
        if (!account.matches("[a-fA-F0-9]{24}")) account = "";
        String profile = (author == null ? "" : author.optString("nickName", ""))
            .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (profile.length() > 60) profile = profile.substring(0, 60);
        long publishedMs = note.optLong("time", 0);
        if (publishedMs < 1262304000000L || publishedMs > System.currentTimeMillis() + 86400000L)
            publishedMs = 0;
        List<String> tags = new ArrayList<>();
        JSONArray tagList = note.optJSONArray("tagList");
        if (tagList != null) for (int i = 0; i < tagList.length(); i++) {
            JSONObject tag = tagList.optJSONObject(i);
            if (tag != null && "topic".equals(tag.optString("type"))) tags.add(tag.optString("name", ""));
        }
        PostText postText = PostText.from(note.optString("title", ""), note.optString("desc", ""), tags);
        String canonical = "https://www.rednote.com/discovery/item/" + id;
        JSONArray images = note.optJSONArray("imageList");
        String cover = "";
        if (images != null && images.length() > 0) {
            JSONObject first = images.optJSONObject(0);
            if (first != null) cover = secure(first.optString("url", ""));
        }
        List<StreamResolver.Candidate> videos = new ArrayList<>();
        JSONObject video = note.optJSONObject("video");
        if ("video".equals(note.optString("type")) || video != null) {
            Object discoveryRoot = videoDiscoveryRoot(note, video);
            JSONObject consumer = video == null ? null : video.optJSONObject("consumer");
            String originalKey = consumer == null ? "" : consumer.optString("originVideoKey",
                consumer.optString("origin_video_key", ""));
            if (RedNoteVideoPolicy.originalUrl(originalKey).isEmpty())
                originalKey = findOriginalVideoKey(discoveryRoot, id, 0, new int[]{0});
            String originalUrl = RedNoteVideoPolicy.originalUrl(originalKey);
            if (isMedia(originalUrl)) videos.add(new StreamResolver.Candidate(originalUrl, 0, 0, 0, "origin"));
            JSONObject mediaV2 = video == null ? null : video.optJSONObject("mediaV2");
            if (mediaV2 == null && video != null) {
                String mediaV2Text = video.optString("mediaV2", "");
                if (mediaV2Text.startsWith("{") && mediaV2Text.length() < 1_000_000)
                    try { mediaV2 = new JSONObject(mediaV2Text); } catch (Exception ignored) { }
            }
            JSONObject videoV2 = mediaV2 == null ? null : mediaV2.optJSONObject("video");
            JSONObject opaque = videoV2 == null ? null : videoV2.optJSONObject("opaque1");
            if (opaque != null) {
                for (String field : new String[]{"hd_screencast_stream", "default_screencast_stream"}) {
                    JSONArray renditions = opaque.optJSONArray(field);
                    if (renditions == null) {
                        JSONObject single = opaque.optJSONObject(field);
                        if (single != null) {
                            renditions = new JSONArray();
                            renditions.put(single);
                        }
                    }
                    if (renditions == null) continue;
                    for (int i = 0; i < renditions.length() && i < 16; i++) {
                        JSONObject rendition = renditions.optJSONObject(i);
                        if (rendition == null) continue;
                        String url = secure(rendition.optString("masterUrl",
                            rendition.optString("master_url", "")));
                        if (!isMedia(url) || !RedNoteVideoPolicy.cleanScreencast(url)) continue;
                        videos.add(new StreamResolver.Candidate(url, rendition.optInt("width", 0),
                            rendition.optInt("height", 0), rendition.optInt("videoBitrate", 0), field + "-" + i));
                    }
                }
            }
            JSONObject media = video == null ? null : video.optJSONObject("media");
            JSONObject streams = media == null ? null : media.optJSONObject("stream");
            if (streams != null) for (String codec : new String[]{"h264", "h265", "h266", "av1"}) {
                JSONArray versions = streams.optJSONArray(codec);
                if (versions == null) continue;
                for (int i = 0; i < versions.length() && i < 32; i++) {
                    JSONObject version = versions.optJSONObject(i);
                    if (version == null) continue;
                    String url = secure(version.optString("masterUrl", ""));
                    if (!isMedia(url) || !RedNoteVideoPolicy.cleanStream(version.optInt("streamType", -1), url)) continue;
                    videos.add(new StreamResolver.Candidate(url, version.optInt("width", 0),
                        version.optInt("height", 0), version.optInt("videoBitrate", 0), codec + "-" + i));
                }
            }
            JSONObject streamsV2 = mediaV2 == null ? null : mediaV2.optJSONObject("stream");
            if (streamsV2 != null) for (String codec : new String[]{"h264", "h265", "h266", "av1"}) {
                JSONArray versions = streamsV2.optJSONArray(codec);
                if (versions == null) continue;
                for (int i = 0; i < versions.length() && i < 32; i++) {
                    JSONObject version = versions.optJSONObject(i);
                    if (version == null) continue;
                    String url = secure(version.optString("master_url", version.optString("masterUrl", "")));
                    int type = version.optInt("stream_type", version.optInt("streamType", -1));
                    if (!isMedia(url) || !RedNoteVideoPolicy.cleanStream(type, url)) continue;
                    videos.add(new StreamResolver.Candidate(url, version.optInt("width", 0),
                        version.optInt("height", 0), version.optInt("video_bitrate",
                            version.optInt("videoBitrate", 0)), "v2-" + codec + "-" + i));
                }
            }
            // A public page can rename the container or codec field. Discover
            // only URLs whose own stream path proves a clean playback type.
            Set<String> seenVideoUrls = new LinkedHashSet<>();
            for (StreamResolver.Candidate candidate : videos) seenVideoUrls.add(candidate.url);
            for (String url : PublicMediaUrls.collect(discoveryRoot, PublicMediaUrls.Kind.VIDEO,
                    64, "noteId", id))
                if (isMedia(url) && RedNoteVideoPolicy.cleanScreencast(url) && seenVideoUrls.add(url))
                    videos.add(new StreamResolver.Candidate(url, 0, 0, 0, "discovered"));
            for (String url : declaredCleanVideo(discoveryRoot, id, 64))
                if (seenVideoUrls.add(url))
                    videos.add(new StreamResolver.Candidate(url, 0, 0, 0, "declared-clean"));
            if (mediaV2 != null)
                for (String url : PublicMediaUrls.collect(mediaV2, PublicMediaUrls.Kind.VIDEO, 64))
                    if (isMedia(url) && RedNoteVideoPolicy.cleanScreencast(url) && seenVideoUrls.add(url))
                        videos.add(new StreamResolver.Candidate(url, 0, 0, 0, "discovered-v2"));
            if (videos.isEmpty()) throw new Exception("RedNote did not expose a watermark-free public video stream");
            int fixedFirst = "origin".equals(videos.get(0).variant) ? 1 : 0;
            Collections.sort(videos.subList(fixedFirst, videos.size()), (a, b) -> {
                int pixels = Long.compare((long) b.width * b.height, (long) a.width * a.height);
                if (pixels != 0) return pixels;
                int bitrate = Integer.compare(b.bitrate, a.bitrate);
                if (bitrate != 0) return bitrate;
                return Boolean.compare(!a.variant.startsWith("h264"), !b.variant.startsWith("h264"));
            });
        }
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        List<StreamResolver.AlbumItem> albumItems = new ArrayList<>();
        if (videos.isEmpty()) {
            if (images == null || images.length() == 0 || images.length() > 100)
                throw new Exception("RedNote did not list this post's photos");
            for (int i = 0; i < images.length(); i++) {
                JSONObject image = images.optJSONObject(i);
                if (image == null) throw new Exception("RedNote album image is missing");
                Set<String> urls = new LinkedHashSet<>();
                String fileId = image.optString("fileId", "");
                boolean validFileId = RedNotePhotoPath.valid(fileId);
                if (validFileId) urls.add(RedNotePhotoPath.originalUrl(fileId));
                String main = secure(image.optString("url", ""));
                if (isPhotoMedia(main)) urls.add(main);
                JSONArray info = image.optJSONArray("infoList");
                if (info != null) for (int j = 0; j < info.length() && j < 32; j++) {
                    JSONObject rendition = info.optJSONObject(j);
                    String url = rendition == null ? "" : secure(rendition.optString("url", ""));
                    if (isPhotoMedia(url)) urls.add(url);
                }
                for (String url : PublicMediaUrls.collect(image, PublicMediaUrls.Kind.PHOTO,
                        32, "noteId", id))
                    if (isPhotoMedia(url)) urls.add(url);
                if (validFileId) {
                    List<String> observed = new ArrayList<>(urls);
                    int inferred = 0;
                    for (String url : observed) {
                        String original = RedNotePhotoPath.originalUrl(fileId, url);
                        if (!original.isEmpty() && urls.add(original) && ++inferred >= 8) break;
                    }
                }
                if (urls.isEmpty()) throw new Exception("RedNote album photo " + (i + 1) + " has no public URL");
                StreamResolver.PhotoCandidate photo = new StreamResolver.PhotoCandidate(i + 1,
                    image.optInt("width", 0), image.optInt("height", 0), new ArrayList<>(urls));
                photos.add(photo);
                albumItems.add(StreamResolver.AlbumItem.photo(photo, validFileId ? fileId : ""));
            }
            cover = photos.get(0).urls.get(0);
        }
        if (trace != null) trace.event("rednote.resolved", "kind=" + (photos.isEmpty() ? "video" : "photos") +
            " streams=" + videos.size() + " photos=" + photos.size());
        return new StreamResolver.Result(profile, account, id, cover, canonical, postText,
            publishedMs / 1000L, videos, photos,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), "rednote", albumItems);
    }

    private static Object videoDiscoveryRoot(JSONObject note, JSONObject video) {
        if (video != null) return video;
        JSONArray branches = new JSONArray();
        java.util.Iterator<String> names = note.keys();
        int checked = 0;
        while (names.hasNext() && checked++ < 64 && branches.length() < 16) {
            String key = names.next();
            String name = key.toLowerCase(java.util.Locale.ROOT);
            if (name.contains("cover") || name.contains("related") ||
                name.contains("recommend") || name.contains("suggest") ||
                name.contains("profile") || name.contains("share") ||
                name.contains("thumb") || name.contains("avatar") ||
                name.contains("user") || name.contains("comment") ||
                name.contains("music") || name.contains("sound")) continue;
            Object branch = note.opt(key);
            if (!(branch instanceof JSONObject || branch instanceof JSONArray)) continue;
            if (branch instanceof JSONObject) {
                String branchId = ((JSONObject) branch).optString("noteId", "");
                if (!branchId.isEmpty() && !branchId.equalsIgnoreCase(note.optString("noteId", "")))
                    continue;
            }
            boolean namedMedia = name.contains("video") || name.contains("media");
            boolean cleanMedia = !findOriginalVideoKey(branch, note.optString("noteId", ""),
                0, new int[]{0}).isEmpty();
            if (!cleanMedia) for (String url : PublicMediaUrls.collect(branch,
                    PublicMediaUrls.Kind.VIDEO, 16, "noteId", note.optString("noteId", ""))) {
                if (isMedia(url) && RedNoteVideoPolicy.cleanScreencast(url)) {
                    cleanMedia = true;
                    break;
                }
            }
            if (!cleanMedia)
                cleanMedia = !declaredCleanVideo(branch, note.optString("noteId", ""), 1).isEmpty();
            if (namedMedia || cleanMedia) branches.put(branch);
        }
        return branches;
    }

    private static String findOriginalVideoKey(Object node, String expectedId,
            int depth, int[] visited) {
        if (node == null || depth > 12 || visited[0]++ >= 512) return "";
        if (node instanceof JSONObject) {
            JSONObject json = (JSONObject) node;
            String branchId = json.optString("noteId", "");
            if (!branchId.isEmpty() && !branchId.equalsIgnoreCase(expectedId)) return "";
            String key = json.optString("originVideoKey", json.optString("origin_video_key", ""));
            if (!RedNoteVideoPolicy.originalUrl(key).isEmpty()) return key;
            java.util.Iterator<String> names = json.keys();
            while (names.hasNext()) {
                String name = names.next();
                if (PublicMediaUrls.skip(name, PublicMediaUrls.Kind.VIDEO)) continue;
                String found = findOriginalVideoKey(json.opt(name), expectedId,
                    depth + 1, visited);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findOriginalVideoKey(array.opt(i), expectedId,
                    depth + 1, visited);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static List<String> declaredCleanVideo(Object node, String expectedId, int limit) {
        Set<String> urls = new LinkedHashSet<>();
        collectDeclaredCleanVideo(node, expectedId, 0, new int[]{0}, Math.min(64, limit), urls);
        return new ArrayList<>(urls);
    }

    private static void collectDeclaredCleanVideo(Object node, String expectedId, int depth,
            int[] visited, int limit, Set<String> urls) {
        if (node == null || depth > 8 || visited[0]++ >= 512 || urls.size() >= limit) return;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && urls.size() < limit; i++)
                collectDeclaredCleanVideo(array.opt(i), expectedId, depth + 1, visited, limit, urls);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject object = (JSONObject) node;
        String branchId = object.optString("noteId", "");
        if (!branchId.isEmpty() && !branchId.equalsIgnoreCase(expectedId)) return;
        int type = object.optInt("streamType", object.optInt("stream_type", -1));
        java.util.Iterator<String> names = object.keys();
        int checked = 0;
        while (names.hasNext() && checked++ < 64 && urls.size() < limit) {
            String name = names.next();
            if (PublicMediaUrls.skip(name, PublicMediaUrls.Kind.VIDEO)) continue;
            Object value = object.opt(name);
            if (value instanceof String) {
                String url = (String) value;
                if ((type == 258 || type == 301) && isMedia(url) &&
                    RedNoteVideoPolicy.cleanStream(type, url)) urls.add(url);
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length() && i < 16 && urls.size() < limit; i++) {
                    String url = array.optString(i, "");
                    if ((type == 258 || type == 301) && isMedia(url) &&
                        RedNoteVideoPolicy.cleanStream(type, url)) urls.add(url);
                }
                collectDeclaredCleanVideo(value, expectedId, depth + 1, visited, limit, urls);
            } else if (value instanceof JSONObject) {
                collectDeclaredCleanVideo(value, expectedId, depth + 1, visited, limit, urls);
            }
        }
    }

    private static JSONObject findExactPublicNote(Object node, String expectedId,
            int depth, int[] visited) {
        if (node == null || depth > 32 || visited[0]++ >= 5000) return null;
        if (node instanceof JSONObject) {
            JSONObject json = (JSONObject) node;
            if (json.optInt("statusCode", 0) != 0 || json.optInt("status_code", 0) != 0)
                return null;
            if (expectedId.equalsIgnoreCase(json.optString("noteId", "")) &&
                hasPublicMediaShape(json))
                return json;
            java.util.Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                JSONObject found = findExactPublicNote(json.opt(keys.next()), expectedId,
                    depth + 1, visited);
                if (found != null) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findExactPublicNote(array.opt(i), expectedId,
                    depth + 1, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean hasPublicMediaShape(JSONObject note) {
        JSONArray images = note.optJSONArray("imageList");
        JSONObject video = note.optJSONObject("video");
        return images != null && images.length() > 0 ||
            video != null && video.length() > 0 ||
            "video".equals(note.optString("type")) &&
                ((JSONArray) videoDiscoveryRoot(note, null)).length() > 0;
    }

    private static String fetch(String link, StreamResolver.Trace trace,
            StringBuilder resolved) throws Exception {
        URL current = new URL(link);
        for (int redirect = 0; redirect < 5; redirect++) {
            if (!accepts(current.toString())) {
                if ("www.rednote.com".equalsIgnoreCase(current.getHost()) &&
                    current.getPath().startsWith("/404"))
                    throw new Exception("RedNote public post is unavailable");
                String[] segments = current.getPath().split("/");
                String pathKind = segments.length > 1 ? segments[1] : "root";
                if (pathKind.matches("[0-9]+")) pathKind = "numeric-" + pathKind.length();
                else if (pathKind.matches("[a-fA-F0-9]+")) pathKind = "hex-" + pathKind.length();
                else if (!pathKind.matches("[A-Za-z_-]{1,32}")) pathKind = "other-" + pathKind.length();
                throw new Exception("RedNote redirect unsupported at host " + current.getHost() +
                    " path kind " + pathKind + " segments " + Math.max(0, segments.length - 1));
            }
            HttpURLConnection connection = NetworkRouteStore.open(current);
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("User-Agent", MOBILE_AGENT);
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
                int status = connection.getResponseCode();
                if (trace != null) trace.event("rednote.page", "host=" + current.getHost() + " http=" + status +
                    " bytes=" + connection.getContentLengthLong());
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new Exception("RedNote redirect has no location");
                    current = new URL(current, location);
                    continue;
                }
                if (status != 200) throw new Exception("RedNote public post returned HTTP " + status);
                resolved.append(current);
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > MAX_PAGE_BYTES) throw new Exception("RedNote post page is too large");
                        output.write(buffer, 0, count);
                    }
                    return output.toString(StandardCharsets.UTF_8.name());
                }
            } finally { connection.disconnect(); }
        }
        throw new Exception("RedNote redirected too many times");
    }

    private static String secure(String url) {
        return url.startsWith("http://") ? "https://" + url.substring(7) : url;
    }

    private static boolean isMedia(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null && uri.getPort() == -1 &&
                (host.endsWith(".rednotecdn.com") || host.endsWith(".xhscdn.com"));
        } catch (Exception ignored) { return false; }
    }

    private static boolean isPhotoMedia(String url) {
        // These URLs come from one image of an exact-ID public note. The image
        // header, dimensions, and aspect are verified before a file is saved.
        return PublicMediaUrls.safeUrl(url);
    }
}
