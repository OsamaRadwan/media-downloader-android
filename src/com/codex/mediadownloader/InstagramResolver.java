package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Iterator;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Resolves public Instagram embed data without using the installed app's session. */
final class InstagramResolver {
    private static final long INSTAGRAM_EPOCH_MS = 1314220021721L;
    private static final int MAX_PAGE_BYTES = 2_000_000;
    private static final String MODERN_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36";

    private InstagramResolver() { }

    static boolean accepts(String link) { return shortcode(link) != null || storyParts(link) != null; }

    static boolean isStory(String link) { return storyParts(link) != null; }

    static StreamResolver.Result resolve(String link, StreamResolver.Trace trace) throws Exception {
        String[] story = storyParts(link);
        if (story != null) return resolveStory(story, trace);
        String code = shortcode(link);
        if (code == null) throw new Exception("Invalid Instagram post link");
        String kind = new URI(link).getPath().startsWith("/reel/") ? "reel" : "p";
        String canonical = "https://www.instagram.com/" + kind + "/" + code + "/";
        // The public post embed also serves Reel media. No account or source-app cookie is attached.
        String embed = "https://www.instagram.com/p/" + code + "/embed/";
        String html = null;
        for (String agent : new String[]{"Mozilla/5.0", "facebookexternalhit/1.1", "Instagram 219.0.0.12.117 Android"}) {
            html = fetch(embed, agent, trace);
            Log.d("MediaDownloader", "Instagram embed for " + code + " chars=" + html.length() +
                " context=" + (contextJson(html) != null) + " agent=" + agent);
            if (contextJson(html) != null || ("p".equals(kind) && singlePhotoProfile(html, code) != null)) break;
        }
        StreamResolver.Result result;
        if (contextJson(html) != null) {
            boolean resolvedModern = false;
            try {
                result = parse(html, canonical, code);
            } catch (Exception legacyError) {
                if (!"Instagram did not provide a public video stream".equals(legacyError.getMessage()))
                    throw legacyError;
                // A matching legacy video may omit its URL while the exact modern post
                // still exposes a direct stream. The modern parser checks both IDs.
                trace(trace, "instagram.legacy_video", "stream_missing=true trying_modern=true");
                result = resolveModern(canonical, code, trace);
                resolvedModern = true;
            }
            if (!resolvedModern && result.isAlbum()) {
                try {
                    StreamResolver.Result modern = resolveModern(canonical, code, trace);
                    result = withPhotoRenditions(result, modern);
                    if (result.hasAlbumVideos()) result = withSourceSilentEvidence(result, modern);
                } catch (Exception unavailable) {
                    trace(trace, "instagram.album_renditions", "available=false " +
                        unavailable.getClass().getSimpleName());
                }
            } else if (!resolvedModern && !result.isAlbum() && !result.candidates.isEmpty()) {
                try {
                    StreamResolver.Result modern = resolveModern(canonical, code, trace);
                    StreamResolver.Result merged = withVideoRenditions(result, modern);
                    trace(trace, "instagram.video_renditions", "legacy=" + result.candidates.size() +
                        " combined=" + merged.candidates.size());
                    result = merged;
                } catch (Exception unavailable) {
                    trace(trace, "instagram.video_renditions", "available=false " +
                        unavailable.getClass().getSimpleName());
                }
            }
        } else if ("p".equals(kind)) {
            // Some single-photo embeds omit contextJSON but still list the main image's
            // signed renditions. Bind that image to the shortcode via ig_cache_key;
            // other images on the page may belong to suggested posts.
            String profile = singlePhotoProfile(html, code);
            if (profile == null) {
                result = resolveModern(canonical, code, trace);
                trace(trace, "instagram.resolved", "kind=" + (result.isAlbum() ? "photos" : "video") +
                    " photos=" + result.photos.size() + " streams=" + result.candidates.size());
                return result;
            }
            String postId = idFromShortcode(code);
            String accountId = "";
            String caption = "";
            try {
                String endpoint = "https://www.instagram.com/api/v1/oembed/?url=" +
                    URLEncoder.encode(canonical, "UTF-8");
                JSONObject metadata = new JSONObject(fetch(endpoint, "Mozilla/5.0", trace));
                String ownerId = metadata.optString("author_id", "");
                if (profile.equals(metadata.optString("author_name")) && ownerId.matches("[0-9]{1,24}") &&
                    (postId + "_" + ownerId).equals(metadata.optString("media_id"))) {
                    accountId = ownerId;
                    caption = metadata.optString("title", "");
                    trace(trace, "instagram.oembed", "matched=true caption_chars=" + caption.length());
                } else {
                    trace(trace, "instagram.oembed", "matched=false");
                }
            } catch (Exception error) {
                trace(trace, "instagram.oembed", "available=false " + error.getClass().getSimpleName());
            }
            if (accountId.isEmpty() && !profile.isEmpty()) {
                try {
                    String profileHtml = fetch("https://www.instagram.com/" + profile + "/", "Mozilla/5.0", trace);
                    if (profileHtml.contains("\"username\":\"" + profile + "\"")) {
                        Matcher ownerId = Pattern.compile("\"profile_id\":\"([0-9]{1,24})\"")
                            .matcher(profileHtml);
                        if (ownerId.find()) accountId = ownerId.group(1);
                    }
                } catch (Exception error) {
                    trace(trace, "instagram.photo_owner", "available=false " + error.getClass().getSimpleName());
                }
            }
            result = parseSinglePhoto(html, accountId, caption, canonical, code);
            try {
                result = withPhotoRenditions(result, resolveModern(canonical, code, trace));
            } catch (Exception unavailable) {
                trace(trace, "instagram.photo_renditions", "available=false " +
                    unavailable.getClass().getSimpleName());
            }
        } else {
            result = resolveModern(canonical, code, trace);
        }
        trace(trace, "instagram.resolved", "kind=" + (result.isAlbum() ? "photos" : "video") +
            " photos=" + result.photos.size() + " streams=" + result.candidates.size());
        return result;
    }

    private static StreamResolver.Result resolveModern(String canonical, String code,
            StreamResolver.Trace trace) throws Exception {
        StreamResolver.Result reel = null;
        Exception reelError = null;
        try {
            reel = parseModern(fetchModern(canonical, trace), canonical, code, trace);
        } catch (Exception first) {
            if (canonical.contains("/p/") || String.valueOf(first.getMessage()).contains("HTTP 429")) throw first;
            reelError = first;
        }
        if (canonical.contains("/p/") || reel != null && reel.isAlbum()) return reel;
        // The Reel route can return usable direct media while its exact /p/ route
        // exposes a higher DASH pair. Compare both, validating post and account IDs.
        String postRoute = "https://www.instagram.com/p/" + code + "/";
        trace(trace, "instagram.modern", "checking_post_route=true");
        try {
            StreamResolver.Result post = parseModern(fetchModern(postRoute, trace), canonical, code, trace);
            if (reel == null) return post;
            StreamResolver.Result merged = withVideoRenditions(reel, post);
            trace(trace, "instagram.modern", "reel=" + reel.candidates.size() +
                " post=" + post.candidates.size() + " combined=" + merged.candidates.size());
            return merged;
        } catch (Exception postError) {
            if (reel != null) {
                trace(trace, "instagram.modern", "post_route_unavailable=" +
                    postError.getClass().getSimpleName());
                return reel;
            }
            if (reelError instanceof AgeRestrictedException) {
                reelError.addSuppressed(postError);
                throw reelError;
            }
            if (reelError != null) postError.addSuppressed(reelError);
            throw postError;
        }
    }

    private static StreamResolver.Result parseModern(String html, String canonical, String code,
            StreamResolver.Trace trace) throws Exception {
        String postId = idFromShortcode(code);
        trace(trace, "instagram.modern_page", "bytes=" + html.length() +
            " mediaRef=" + html.contains("xig_polaris_media") +
            " versionsRef=" + html.contains("video_versions"));
        Log.d("MediaDownloader", "Instagram modern page chars=" + html.length() +
            " mediaRef=" + html.contains("xig_polaris_media") +
            " versionsRef=" + html.contains("video_versions"));
        JSONObject product = null;
        boolean exactAgeGate = false;
        for (JSONObject root : PublicPageJson.objects(html, MAX_PAGE_BYTES)) {
            if (findExactAgeGate(root, code, postId, 0, new int[]{0})) exactAgeGate = true;
            if (product == null)
                product = findModernProduct(root, code, postId, 0, new int[]{0});
        }
        if (exactAgeGate) {
            trace(trace, "instagram.public_gate", "exact=true age_restricted=true");
            throw new AgeRestrictedException();
        }
        if (product == null) {
            throw new Exception("Instagram exposed no usable public media for this post");
        }
        JSONObject user = product.optJSONObject("user");
        String profile = user == null ? "" : user.optString("username", "");
        String account = user == null ? "" : user.optString("pk", user.optString("id", ""));
        if (!profile.matches("[A-Za-z0-9._]{1,40}")) profile = "";
        if (!account.matches("[0-9]{1,24}")) account = "";
        long published = product.optLong("taken_at", 0);
        if (published < 1262304000L || published > System.currentTimeMillis() / 1000L + 86400L)
            published = 0;
        JSONObject caption = product.optJSONObject("caption");
        PostText postText = PostText.from("", caption == null ? "" : caption.optString("text", ""),
            Collections.emptyList());
        String cover = modernCover(product);
        JSONArray children = albumChildren(product, account, postId);
        if (children != null) return parseModernCarousel(children, profile, account, postId,
            cover, canonical, postText, published, trace);
        if (product.optInt("media_type", 0) == 8)
            throw new Exception("Instagram album did not expose ordered items");
        if (product.optInt("media_type", 0) == 1 ||
            (product.optInt("media_type", 0) == 0 &&
             product.optJSONArray("video_versions") == null &&
             product.optJSONObject("image_versions2") != null)) {
            StreamResolver.PhotoCandidate photo = modernPhoto(product, 1);
            if (cover.isEmpty()) cover = photo.urls.get(0);
            trace(trace, "instagram.modern", "matched=true photos=1 listed=" +
                photo.width + "x" + photo.height);
            return new StreamResolver.Result(profile, account, postId, cover, canonical, postText,
                published, new ArrayList<>(), Collections.singletonList(photo),
                new CookieManager(null, CookiePolicy.ACCEPT_NONE), "instagram");
        }
        String dash = product.optString("video_dash_manifest", "");
        boolean sourceSilent = product.has("has_audio") &&
            !product.optBoolean("has_audio", true) &&
            !dash.toLowerCase(java.util.Locale.ROOT).contains("audio");
        List<StreamResolver.Candidate> videos = modernVideoCandidates(product,
            "instagram-modern", sourceSilent);
        Set<String> videoUrls = new LinkedHashSet<>();
        for (StreamResolver.Candidate video : videos) videoUrls.add(video.url);
        for (InstagramDashManifest.Rendition rendition : InstagramDashManifest.parse(dash))
            if (videoUrls.add(rendition.videoUrl)) videos.add(new StreamResolver.Candidate(
                rendition.videoUrl, rendition.width, rendition.height, rendition.bitrate,
                "instagram-modern-dash", sourceSilent, rendition.audioUrl));
        videos.sort((a, b) -> Long.compare((long) b.width * b.height, (long) a.width * a.height));
        if (videos.isEmpty()) throw new Exception("Instagram did not expose a direct video stream");
        trace(trace, "instagram.modern", "matched=true streams=" + videos.size() +
            " listed=" + product.optInt("original_width", 0) + "x" + product.optInt("original_height", 0));
        return new StreamResolver.Result(profile, account, postId, cover, canonical, postText,
            published, videos, new ArrayList<>(), new CookieManager(null, CookiePolicy.ACCEPT_NONE), "instagram");
    }

    /** A renamed album field is usable only when the exact parent still declares an album. */
    private static JSONArray albumChildren(JSONObject product, String account, String postId) throws Exception {
        JSONArray known = product.optJSONArray("carousel_media");
        if (known != null && known.length() > 0 || product.optInt("media_type", 0) != 8)
            return known;
        JSONArray[] found = {null};
        findAlbumChildren(product, account, postId, 0, new int[]{0}, found);
        return found[0];
    }

    private static void findAlbumChildren(JSONObject node, String account, String postId,
            int depth, int[] visited, JSONArray[] found) throws Exception {
        if (depth > 3 || visited[0]++ >= 256) return;
        if (depth > 0) {
            String id = node.optString("pk", node.optString("id", ""));
            if (id.matches("[0-9]{1,24}") && !postId.equals(id)) return;
            String code = node.optString("code", "");
            if (!code.isEmpty()) {
                try { if (!postId.equals(idFromShortcode(code))) return; }
                catch (Exception invalidCode) { return; }
            }
        }
        Iterator<String> keys = node.keys();
        int checked = 0;
        while (keys.hasNext() && checked++ < 64) {
            String key = keys.next();
            String name = key.toLowerCase(java.util.Locale.ROOT);
            if (name.contains("related") || name.contains("recommend") ||
                name.contains("suggest") || name.contains("comment") ||
                name.contains("user") || name.contains("author") ||
                name.contains("profile") || name.contains("music") ||
                name.contains("cover") || name.contains("thumb")) continue;
            Object value = node.opt(key);
            if (value instanceof JSONArray &&
                looksLikeAlbumChildren((JSONArray) value, account, postId)) {
                if (found[0] != null && found[0] != value)
                    throw new Exception("Instagram album child list is ambiguous");
                found[0] = (JSONArray) value;
            } else if (value instanceof JSONObject)
                findAlbumChildren((JSONObject) value, account, postId,
                    depth + 1, visited, found);
        }
    }

    private static boolean looksLikeAlbumChildren(JSONArray children, String account, String postId) {
        if (children == null || children.length() < 2 || children.length() > 100) return false;
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (child == null) return false;
            String id = child.optString("pk", "");
            if (!id.matches("[0-9]{1,24}") || id.equals(postId) || !ids.add(id)) return false;
            String code = child.optString("code", "");
            if (!code.isEmpty()) {
                try { if (!id.equals(idFromShortcode(code))) return false; }
                catch (Exception invalidCode) { return false; }
            }
            JSONObject user = child.optJSONObject("user");
            String owner = user == null ? "" : user.optString("pk", user.optString("id", ""));
            if (!account.isEmpty() && !owner.isEmpty() && !account.equals(owner)) return false;
            int type = child.optInt("media_type", 0);
            if (type == 1 && PublicMediaUrls.collect(child, PublicMediaUrls.Kind.PHOTO,
                    1, "pk", id).isEmpty() ||
                type == 2 && PublicMediaUrls.collect(child, PublicMediaUrls.Kind.VIDEO,
                    1, "pk", id).isEmpty() ||
                type != 1 && type != 2) return false;
        }
        return true;
    }

    private static StreamResolver.Result parseModernCarousel(JSONArray children, String profile,
            String account, String postId, String cover, String canonical, PostText postText,
            long published, StreamResolver.Trace trace) throws Exception {
        if (children.length() == 0 || children.length() > 100)
            throw new Exception("Instagram album has an invalid number of items");
        Set<String> childIds = new LinkedHashSet<>();
        List<StreamResolver.AlbumItem> items = new ArrayList<>();
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (child == null) throw new Exception("Instagram album item is missing");
            String childId = child.optString("pk", "");
            if (!childId.matches("[0-9]{1,24}") || !childIds.add(childId))
                throw new Exception("Instagram album has an invalid or repeated item ID");
            String childCode = child.optString("code", "");
            if (!childCode.isEmpty() && !childId.equals(idFromShortcode(childCode)))
                throw new Exception("Instagram album item ID does not match its code");
            JSONObject childUser = child.optJSONObject("user");
            if (childUser != null) {
                String childOwner = childUser.optString("pk", childUser.optString("id", ""));
                if (!account.isEmpty() && !childOwner.isEmpty() && !account.equals(childOwner))
                    throw new Exception("Instagram album item belongs to another account");
            }
            int index = i + 1;
            int mediaType = child.optInt("media_type", 0);
            if (mediaType == 1) {
                StreamResolver.PhotoCandidate photo = modernPhoto(child, index);
                photos.add(photo);
                items.add(StreamResolver.AlbumItem.photo(photo, childId));
                if (cover.isEmpty() && index == 1) cover = photo.urls.get(0);
            } else if (mediaType == 2) {
                String dash = child.optString("video_dash_manifest", "");
                boolean sourceSilent = child.has("has_audio") &&
                    !child.optBoolean("has_audio", true) &&
                    !dash.toLowerCase(java.util.Locale.ROOT).contains("audio");
                List<StreamResolver.Candidate> videos = modernVideoCandidates(child,
                    "instagram-modern-album-" + index, sourceSilent);
                if (videos.isEmpty()) throw new Exception("Instagram album video " + index + " has no public stream");
                items.add(StreamResolver.AlbumItem.video(index, videos, childId));
                if (cover.isEmpty() && index == 1) cover = modernCover(child);
            } else throw new Exception("Instagram album item " + index + " has an unknown media type");
        }
        trace(trace, "instagram.modern", "matched=true album_items=" + items.size() +
            " photos=" + photos.size());
        return new StreamResolver.Result(profile, account, postId, cover, canonical, postText,
            published, new ArrayList<>(), photos,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), "instagram", items);
    }

    /** Add direct or paired renditions tied to the same post before stream preflight. */
    static StreamResolver.Result withVideoRenditions(StreamResolver.Result legacy,
            StreamResolver.Result modern) {
        if (!legacy.videoId.equals(modern.videoId) || !legacy.pageUrl.equals(modern.pageUrl) ||
            legacy.isAlbum() || modern.isAlbum() || legacy.candidates.isEmpty() ||
            modern.candidates.isEmpty() ||
            !legacy.accountId.isEmpty() && !modern.accountId.isEmpty() &&
                !legacy.accountId.equals(modern.accountId)) return legacy;
        boolean silentEvidence = true;
        for (StreamResolver.Candidate candidate : modern.candidates)
            silentEvidence &= candidate.sourceSilent;
        Set<String> urls = new LinkedHashSet<>();
        List<StreamResolver.Candidate> candidates = new ArrayList<>();
        for (StreamResolver.Candidate candidate : legacy.candidates)
            if (urls.add(candidate.url)) candidates.add(silentEvidence ?
                new StreamResolver.Candidate(candidate.url, candidate.width, candidate.height,
                    candidate.bitrate, candidate.variant, true, candidate.audioUrl,
                    candidate.shortSourceAudioMs) : candidate);
        for (StreamResolver.Candidate candidate : modern.candidates)
            if (urls.add(candidate.url)) candidates.add(candidate);
        if (!silentEvidence && candidates.size() == legacy.candidates.size()) return legacy;
        return new StreamResolver.Result(legacy.profileName, legacy.accountId, legacy.videoId,
            legacy.coverUrl, legacy.pageUrl, legacy.postText, legacy.publishTimeSeconds,
            candidates, legacy.photos, legacy.cookies, legacy.platform);
    }

    /** Add photo URLs only when the parent and every ordered album child match. */
    static StreamResolver.Result withPhotoRenditions(StreamResolver.Result legacy,
            StreamResolver.Result modern) {
        if (!legacy.videoId.equals(modern.videoId) || !legacy.pageUrl.equals(modern.pageUrl) ||
            !legacy.isAlbum() || legacy.albumItems.size() != modern.albumItems.size() ||
            !legacy.accountId.isEmpty() && !modern.accountId.isEmpty() &&
                !legacy.accountId.equals(modern.accountId)) return legacy;
        boolean multiple = legacy.albumItems.size() > 1;
        for (int i = 0; i < legacy.albumItems.size(); i++) {
            StreamResolver.AlbumItem oldItem = legacy.albumItems.get(i);
            StreamResolver.AlbumItem newItem = modern.albumItems.get(i);
            if ((oldItem.photo == null) != (newItem.photo == null) ||
                multiple && (oldItem.sourceId.isEmpty() ||
                    !oldItem.sourceId.equals(newItem.sourceId))) return legacy;
        }
        boolean added = false;
        List<StreamResolver.AlbumItem> items = new ArrayList<>();
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        for (int i = 0; i < legacy.albumItems.size(); i++) {
            StreamResolver.AlbumItem oldItem = legacy.albumItems.get(i);
            StreamResolver.AlbumItem newItem = modern.albumItems.get(i);
            if (oldItem.photo == null) {
                items.add(oldItem);
                continue;
            }
            Set<String> urls = new LinkedHashSet<>(oldItem.photo.urls);
            int before = urls.size();
            urls.addAll(newItem.photo.urls);
            added |= urls.size() > before;
            StreamResolver.PhotoCandidate photo = new StreamResolver.PhotoCandidate(
                oldItem.index, oldItem.photo.width, oldItem.photo.height,
                new ArrayList<>(urls), oldItem.sourceId);
            photos.add(photo);
            items.add(StreamResolver.AlbumItem.photo(photo, oldItem.sourceId));
        }
        return added ? new StreamResolver.Result(legacy.profileName, legacy.accountId,
            legacy.videoId, legacy.coverUrl, legacy.pageUrl, legacy.postText,
            legacy.publishTimeSeconds, legacy.candidates, photos, legacy.cookies,
            legacy.platform, items) : legacy;
    }

    /** The modern page may declare a video source-silent while the legacy embed has its better photo list. */
    static StreamResolver.Result withSourceSilentEvidence(StreamResolver.Result legacy,
            StreamResolver.Result modern) {
        if (!legacy.videoId.equals(modern.videoId) || !legacy.pageUrl.equals(modern.pageUrl) ||
            !legacy.isAlbum() || legacy.albumItems.size() != modern.albumItems.size() ||
            !legacy.accountId.isEmpty() && !modern.accountId.isEmpty() &&
                !legacy.accountId.equals(modern.accountId)) return legacy;
        for (int i = 0; i < legacy.albumItems.size(); i++) {
            StreamResolver.AlbumItem oldItem = legacy.albumItems.get(i);
            StreamResolver.AlbumItem newItem = modern.albumItems.get(i);
            if (oldItem.sourceId.isEmpty() || !oldItem.sourceId.equals(newItem.sourceId) ||
                (oldItem.video == null) != (newItem.video == null)) return legacy;
        }
        boolean marked = false;
        List<StreamResolver.AlbumItem> items = new ArrayList<>();
        for (int i = 0; i < legacy.albumItems.size(); i++) {
            StreamResolver.AlbumItem oldItem = legacy.albumItems.get(i);
            StreamResolver.AlbumItem newItem = modern.albumItems.get(i);
            if (oldItem.video == null || !newItem.video.get(0).sourceSilent) {
                items.add(oldItem);
                continue;
            }
            List<StreamResolver.Candidate> candidates = new ArrayList<>();
            for (StreamResolver.Candidate candidate : oldItem.video)
                candidates.add(new StreamResolver.Candidate(candidate.url, candidate.width,
                    candidate.height, candidate.bitrate, candidate.variant, true));
            items.add(StreamResolver.AlbumItem.video(oldItem.index, candidates, oldItem.sourceId));
            marked = true;
        }
        return marked ? new StreamResolver.Result(legacy.profileName, legacy.accountId,
            legacy.videoId, legacy.coverUrl, legacy.pageUrl, legacy.postText,
            legacy.publishTimeSeconds, legacy.candidates, legacy.photos, legacy.cookies,
            legacy.platform, items) : legacy;
    }

    private static StreamResolver.PhotoCandidate modernPhoto(JSONObject child, int index) throws Exception {
        int width = child.optInt("original_width", 0);
        int height = child.optInt("original_height", 0);
        Set<String> urls = new LinkedHashSet<>();
        JSONObject image = child.optJSONObject("image_versions2");
        JSONArray candidates = image == null ? null : image.optJSONArray("candidates");
        if (candidates != null) for (int i = 0; i < candidates.length() && i < 32; i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null) continue;
            int candidateWidth = candidate.optInt("width", 0);
            int candidateHeight = candidate.optInt("height", 0);
            if (candidateWidth > 0 && candidateHeight > 0 &&
                !PhotoQuality.matchesAspect(candidateWidth, candidateHeight, width, height))
                continue;
            String url = candidate.optString("url", "");
            if (https(url)) urls.add(url);
        }
        String display = child.optString("display_uri", "");
        if (https(display)) urls.add(display);
        for (String url : PublicMediaUrls.collect(child, PublicMediaUrls.Kind.PHOTO,
                32, "pk", child.optString("pk", "")))
            if (https(url)) urls.add(url);
        if (urls.isEmpty()) throw new Exception("Instagram album photo " + index + " has no public image");
        return new StreamResolver.PhotoCandidate(index, width, height, new ArrayList<>(urls));
    }

    private static List<StreamResolver.Candidate> modernVideoCandidates(JSONObject media, String label) {
        List<StreamResolver.Candidate> videos = modernVideoCandidates(media, label, false);
        Set<String> urls = new LinkedHashSet<>();
        for (StreamResolver.Candidate video : videos) urls.add(video.url);
        for (InstagramDashManifest.Rendition rendition : InstagramDashManifest.parse(
                media.optString("video_dash_manifest", ""))) {
            if (urls.add(rendition.videoUrl)) videos.add(new StreamResolver.Candidate(
                rendition.videoUrl, rendition.width, rendition.height, rendition.bitrate,
                label + "-dash", false, rendition.audioUrl));
        }
        videos.sort((a, b) -> Long.compare((long) b.width * b.height, (long) a.width * a.height));
        return videos;
    }

    private static List<StreamResolver.Candidate> modernVideoCandidates(JSONObject media, String label,
            boolean sourceSilent) {
        List<StreamResolver.Candidate> videos = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        JSONArray versions = media.optJSONArray("video_versions");
        if (versions != null) for (int i = versions.length() - 1; i >= 0; i--) {
            JSONObject version = versions.optJSONObject(i);
            if (version == null) continue;
            String url = version.optString("url", "");
            if (https(url) && seen.add(url)) videos.add(new StreamResolver.Candidate(url,
                version.optInt("width", 0), version.optInt("height", 0), 0,
                label + "-" + version.optString("type", Integer.toString(i)), sourceSilent));
        }
        String primary = media.optString("video_url", "");
        if (https(primary) && seen.add(primary))
            videos.add(new StreamResolver.Candidate(primary, media.optInt("original_width", 0),
                media.optInt("original_height", 0), 0, label + "-primary", sourceSilent));
        for (String url : PublicMediaUrls.collect(media, PublicMediaUrls.Kind.VIDEO,
                32, "pk", media.optString("pk", "")))
            if (https(url) && seen.add(url))
                videos.add(new StreamResolver.Candidate(url, media.optInt("original_width", 0),
                    media.optInt("original_height", 0), 0, label + "-discovered", sourceSilent));
        videos.sort((a, b) -> Long.compare((long) b.width * b.height, (long) a.width * a.height));
        return videos;
    }

    private static String modernCover(JSONObject media) {
        String cover = media.optString("display_uri", "");
        if (https(cover)) return cover;
        JSONObject image = media.optJSONObject("image_versions2");
        JSONArray candidates = image == null ? null : image.optJSONArray("candidates");
        JSONObject first = candidates == null ? null : candidates.optJSONObject(0);
        cover = first == null ? "" : first.optString("url", "");
        return https(cover) ? cover : "";
    }

    private static JSONObject findModernProduct(Object node, String code, String postId,
            int depth, int[] visited) {
        if (depth > 40 || visited[0]++ >= 5000) return null;
        if (node instanceof JSONObject) {
            JSONObject json = (JSONObject) node;
            JSONObject media = json.optJSONObject("xig_polaris_media");
            JSONObject product = media == null ? null : media.optJSONObject("if_not_gated_logged_out");
            if (product != null && code.equals(product.optString("code")) &&
                postId.equals(product.optString("pk")) && hasModernMedia(product)) return product;
            // The public page may rename its wrapper. An exact post object with
            // media remains usable even when the enclosing field name changes.
            if (code.equals(json.optString("code")) && postId.equals(json.optString("pk")) &&
                json.optJSONObject("gating_ruling") == null &&
                hasModernMedia(json))
                return json;
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                JSONObject found = findModernProduct(json.opt(keys.next()), code, postId,
                    depth + 1, visited);
                if (found != null) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findModernProduct(array.opt(i), code, postId,
                    depth + 1, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean hasModernMedia(JSONObject post) {
        if (!post.optString("video_dash_manifest", "").isEmpty()) return true;
        int type = post.optInt("media_type", 0);
        // Keep the existing missing-items error for an exact declared album.
        if (type == 8) return true;
        if (type != 1 && !PublicMediaUrls.collect(post,
                PublicMediaUrls.Kind.VIDEO, 1).isEmpty()) return true;
        return type != 2 && !PublicMediaUrls.collect(post,
            PublicMediaUrls.Kind.PHOTO, 1).isEmpty();
    }

    private static boolean findExactAgeGate(Object node, String code, String postId,
            int depth, int[] visited) {
        if (depth > 40 || visited[0]++ >= 5000) return false;
        if (node instanceof JSONObject) {
            JSONObject json = (JSONObject) node;
            JSONObject media = json.optJSONObject("xig_polaris_media");
            if (media != null && code.equals(media.optString("code")) &&
                postId.equals(media.optString("pk")) &&
                media.optJSONObject("if_not_gated_logged_out") == null) {
                JSONObject ruling = media.optJSONObject("gating_ruling");
                if (ruling != null && ruling.optInt("gating_type", 0) == 3) return true;
            }
            if (code.equals(json.optString("code")) && postId.equals(json.optString("pk")) &&
                json.optJSONObject("if_not_gated_logged_out") == null) {
                JSONObject ruling = json.optJSONObject("gating_ruling");
                if (ruling != null && ruling.optInt("gating_type", 0) == 3) return true;
            }
            Iterator<String> keys = json.keys();
            while (keys.hasNext())
                if (findExactAgeGate(json.opt(keys.next()), code, postId,
                        depth + 1, visited)) return true;
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++)
                if (findExactAgeGate(array.opt(i), code, postId,
                        depth + 1, visited)) return true;
        }
        return false;
    }

    private static final class AgeRestrictedException extends Exception {
        AgeRestrictedException() {
            super("Instagram marks this post as age-restricted for logged-out visitors");
        }
    }

    private static String fetchModern(String url, StreamResolver.Trace trace) throws Exception {
        return fetchPage(url, MODERN_USER_AGENT, trace, true);
    }

    /** A Story is resolved by its own ID. Never substitute an embedded/shared post. */
    private static StreamResolver.Result resolveStory(String[] story, StreamResolver.Trace trace) throws Exception {
        String profile = story[0], storyId = story[1];
        String canonical = "https://www.instagram.com/stories/" + profile + "/" + storyId + "/";
        String html = fetch("https://www.instagram.com/" + profile + "/", "Mozilla/5.0", trace);
        Matcher accountMatch = Pattern.compile("\\\"profile_id\\\":\\\"([0-9]{1,24})\\\"").matcher(html);
        if (!accountMatch.find()) throw new Exception("Instagram did not expose the Story owner ID publicly");
        String account = accountMatch.group(1);
        String json = fetchStoryData(account, canonical, trace);
        JSONObject response = new JSONObject(json);
        JSONObject reels = response.optJSONObject("reels");
        JSONObject reel = reels == null ? null : reels.optJSONObject(account);
        if (reel == null && reels != null) reel = reels.optJSONObject(profile);
        JSONArray items = reel == null ? null : reel.optJSONArray("items");
        trace(trace, "instagram.story_data", "reels=" + (reels == null ? -1 : reels.length()) +
            " accountMatched=" + (reel != null) + " items=" + (items == null ? -1 : items.length()));
        if (items == null || items.length() == 0)
            throw new Exception("Instagram returned no public Story items for this account");
        JSONObject item = null;
        for (int i = 0; i < items.length(); i++) {
            JSONObject candidate = items.optJSONObject(i);
            if (candidate != null && storyId.equals(candidate.optString("pk", candidate.optString("id")))) {
                item = candidate;
                break;
            }
        }
        if (item == null) throw new Exception("This Story ID was absent from Instagram's public Story list");
        long published = item.optLong("taken_at", 0);
        if (published < 1000000000L || published > System.currentTimeMillis() / 1000L + 86400L)
            published = 0;
        JSONObject caption = item.optJSONObject("caption");
        PostText postText = PostText.from("", caption == null ? "" : caption.optString("text", ""), Collections.emptyList());
        List<StreamResolver.Candidate> videos = new ArrayList<>();
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        String cover = "";
        JSONArray variants = item.optJSONArray("video_versions");
        if (variants != null && variants.length() > 0) {
            JSONObject stills = item.optJSONObject("image_versions2");
            JSONArray previews = stills == null ? null : stills.optJSONArray("candidates");
            if (previews != null) for (int i = 0; i < previews.length(); i++) {
                JSONObject preview = previews.optJSONObject(i);
                if (preview != null && https(preview.optString("url", ""))) {
                    cover = preview.optString("url");
                    break;
                }
            }
            for (int i = 0; i < variants.length() && i < 24; i++) {
                JSONObject variant = variants.optJSONObject(i);
                if (variant == null) continue;
                String url = variant.optString("url", "");
                if (https(url)) videos.add(new StreamResolver.Candidate(url,
                    variant.optInt("width", 0), variant.optInt("height", 0), 0, "instagram-story"));
            }
            if (videos.isEmpty()) throw new Exception("Instagram Story has no public video stream");
        } else {
            JSONObject versions = item.optJSONObject("image_versions2");
            JSONArray images = versions == null ? null : versions.optJSONArray("candidates");
            Set<String> urls = new LinkedHashSet<>();
            int largestWidth = 0, largestHeight = 0;
            if (images != null) for (int i = 0; i < images.length() && i < 24; i++) {
                JSONObject image = images.optJSONObject(i);
                if (image == null || !https(image.optString("url", ""))) continue;
                urls.add(image.optString("url"));
                int width = image.optInt("width", 0), height = image.optInt("height", 0);
                if ((long) width * height > (long) largestWidth * largestHeight) {
                    largestWidth = width; largestHeight = height;
                }
            }
            if (urls.isEmpty()) throw new Exception("Instagram Story has no public photo rendition");
            photos.add(new StreamResolver.PhotoCandidate(1, largestWidth, largestHeight, new ArrayList<>(urls)));
            cover = urls.iterator().next();
        }
        trace(trace, "instagram.story", "kind=" + (photos.isEmpty() ? "video" : "photo") +
            " variants=" + (photos.isEmpty() ? videos.size() : photos.get(0).urls.size()));
        return new StreamResolver.Result(profile, account, storyId, cover, canonical, postText,
            published, videos, photos, new CookieManager(null, CookiePolicy.ACCEPT_NONE), "instagram");
    }

    private static String fetchStoryData(String account, String referer, StreamResolver.Trace trace) throws Exception {
        String url = "https://www.instagram.com/api/v1/feed/reels_media/?reel_ids=" + account;
        HttpURLConnection connection = NetworkRouteStore.open(new URL(url));
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Referer", referer);
            int status = connection.getResponseCode();
            trace(trace, "instagram.story_api", "http=" + status + " bytes=" + connection.getContentLengthLong());
            if (status != 200) throw new Exception("Instagram public Story returned HTTP " + status);
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_PAGE_BYTES) throw new Exception("Instagram Story response is too large");
                    output.write(buffer, 0, count);
                }
                return output.toString(StandardCharsets.UTF_8.name());
            }
        } finally { connection.disconnect(); }
    }

    private static String[] storyParts(String link) {
        try {
            URI url = new URI(link);
            String host = url.getHost();
            if (!"https".equalsIgnoreCase(url.getScheme()) || host == null || url.getPort() != -1 ||
                !(host.equalsIgnoreCase("instagram.com") || host.equalsIgnoreCase("www.instagram.com"))) return null;
            Matcher match = Pattern.compile("^/stories/([A-Za-z0-9._]{1,40})/([0-9]{15,22})/?$").matcher(url.getPath());
            return match.matches() ? new String[]{match.group(1), match.group(2)} : null;
        } catch (Exception error) { return null; }
    }

    static StreamResolver.Result parse(String html, String canonical, String code) throws Exception {
        String json = contextJson(html);
        if (json == null) throw new Exception("Instagram exposed no usable public media for this post");
        JSONObject data = new JSONObject(json);
        JSONObject gql = data.optJSONObject("gql_data");
        JSONObject media = gql == null ? null : gql.optJSONObject("shortcode_media");
        if (media == null) throw new Exception("Instagram exposed no usable public media for this post");
        if (!code.equals(media.optString("shortcode")))
            throw new Exception("Instagram returned a different post");
        String mediaId = media.optString("id", "");
        long id;
        try { id = Long.parseLong(mediaId); }
        catch (NumberFormatException error) { throw new Exception("Instagram did not provide a numeric post ID"); }
        if (!mediaId.equals(idFromShortcode(code)))
            throw new Exception("Instagram returned media for a different post");
        long published = legacyPublishTimeSeconds(id);
        JSONObject owner = media.optJSONObject("owner");
        String account = owner == null ? "" : owner.optString("id", "");
        String profile = owner == null ? "" : owner.optString("username", "");
        if (!account.matches("[0-9]{1,24}")) account = "";
        if (!profile.matches("[A-Za-z0-9._]{1,40}")) profile = "";
        String caption = "";
        JSONObject captions = media.optJSONObject("edge_media_to_caption");
        JSONArray captionEdges = captions == null ? null : captions.optJSONArray("edges");
        if (captionEdges != null && captionEdges.length() > 0) {
            JSONObject edge = captionEdges.optJSONObject(0);
            JSONObject node = edge == null ? null : edge.optJSONObject("node");
            if (node != null) caption = node.optString("text", "");
        }
        PostText postText = PostText.from("", caption, Collections.emptyList());
        CookieManager anonymous = new CookieManager(null, CookiePolicy.ACCEPT_NONE);
        String cover = media.optString("display_url", "");
        if (!https(cover)) cover = "";
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        List<StreamResolver.Candidate> videos = new ArrayList<>();
        List<StreamResolver.AlbumItem> albumItems = new ArrayList<>();
        JSONObject sidecar = media.optJSONObject("edge_sidecar_to_children");
        JSONArray edges = sidecar == null ? null : sidecar.optJSONArray("edges");
        if (edges != null) {
            JSONObject pageInfo = sidecar.optJSONObject("page_info");
            InstagramAlbumPage.requireComplete(edges.length(), sidecar.optInt("count", -1),
                pageInfo != null && pageInfo.optBoolean("has_next_page"));
            Set<String> childIds = new LinkedHashSet<>();
            for (int i = 0; i < edges.length(); i++) {
                JSONObject edge = edges.optJSONObject(i);
                JSONObject child = edge == null ? null : edge.optJSONObject("node");
                if (child == null) throw new Exception("Instagram album item is missing");
                JSONObject childOwner = child.optJSONObject("owner");
                if (!account.isEmpty() && childOwner != null &&
                    !account.equals(childOwner.optString("id", account)))
                    throw new Exception("Instagram album item belongs to another account");
                String childId = child.optString("id", "");
                if (!childId.matches("[0-9]{1,24}") || !childIds.add(childId))
                    throw new Exception("Instagram album has an invalid or repeated item ID");
                if (child.optBoolean("is_video"))
                    albumItems.add(StreamResolver.AlbumItem.video(i + 1,
                        videoCandidates(child, i + 1), childId));
                else {
                    StreamResolver.PhotoCandidate image = photo(child, i + 1);
                    photos.add(image);
                    albumItems.add(StreamResolver.AlbumItem.photo(image, childId));
                }
            }
        } else if (media.optBoolean("is_video")) {
            videos.addAll(videoCandidates(media, 0));
        } else {
            photos.add(photo(media, 1));
        }
        if (cover.isEmpty() && !photos.isEmpty()) cover = photos.get(0).urls.get(0);
        return edges == null ? new StreamResolver.Result(profile, account, mediaId, cover, canonical,
            postText, published, videos, photos, anonymous, "instagram") :
            new StreamResolver.Result(profile, account, mediaId, cover, canonical,
                postText, published, videos, photos, anonymous, "instagram", albumItems);
    }

    private static List<StreamResolver.Candidate> videoCandidates(JSONObject item, int index) throws Exception {
        List<StreamResolver.Candidate> variants = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String label = index < 1 ? "instagram-post" : "instagram-album-" + index;
        JSONArray resources = item.optJSONArray("video_resources");
        if (resources != null) for (int i = 0; i < resources.length(); i++) {
            JSONObject resource = resources.optJSONObject(i);
            if (resource == null) continue;
            String url = resource.optString("src", "");
            if (https(url) && seen.add(url))
                variants.add(new StreamResolver.Candidate(url,
                    resource.optInt("config_width", 0), resource.optInt("config_height", 0),
                    0, label + "-variant-" + i));
        }
        String primary = item.optString("video_url", "");
        JSONObject dimensions = item.optJSONObject("dimensions");
        if (https(primary) && seen.add(primary))
            variants.add(new StreamResolver.Candidate(primary,
                dimensions == null ? 0 : dimensions.optInt("width", 0),
                dimensions == null ? 0 : dimensions.optInt("height", 0), 0,
                label + "-primary"));
        if (variants.isEmpty()) throw new Exception(index < 1 ?
            "Instagram did not provide a public video stream" :
            "Instagram did not provide a public video stream for item " + index);
        variants.sort((a, b) -> Long.compare((long) b.width * b.height, (long) a.width * a.height));
        return variants;
    }

    private static String singlePhotoProfile(String html, String code) throws Exception {
        String postId = idFromShortcode(code);
        Matcher images = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        while (images.find()) {
            String tag = images.group();
            String alt = attribute(tag, "alt").replace("&#064;", "@");
            Matcher owner = Pattern.compile("^Instagram post shared by @([A-Za-z0-9._]{1,40})$").matcher(alt);
            String sources = attribute(tag, "srcSet");
            if (sources.isEmpty()) sources = attribute(tag, "src");
            if (hasPostImage(sources, postId)) return owner.matches() ? owner.group(1) : "";
        }
        return null;
    }

    private static StreamResolver.Result parseSinglePhoto(String html, String accountId, String caption,
            String canonical, String code) throws Exception {
        String postId = idFromShortcode(code);
        String profile = singlePhotoProfile(html, code);
        if (profile == null) throw new Exception("Instagram did not expose this post's main photo");
        List<String> urls = new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        Matcher images = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        while (images.find()) {
            String tag = images.group();
            String alt = attribute(tag, "alt").replace("&#064;", "@");
            if (!profile.isEmpty() && !alt.equals("Instagram post shared by @" + profile)) continue;
            String sources = attribute(tag, "srcSet");
            if (sources.isEmpty()) sources = attribute(tag, "src");
            if (!hasPostImage(sources, postId)) continue;
            Matcher variants = Pattern.compile("(https://\\S+?)\\s+([0-9]{2,5})w(?:,|$)")
                    .matcher(attribute(tag, "srcSet").replace("&amp;", "&"));
            while (variants.find()) {
                String url = variants.group(1);
                if (postId.equals(cachePostId(url)) && unique.add(url)) urls.add(url);
                if (urls.size() >= 24) break;
            }
            String src = attribute(tag, "src").replace("&amp;", "&");
            if (postId.equals(cachePostId(src)) && unique.add(src)) urls.add(src);
            break;
        }
        if (urls.isEmpty()) throw new Exception("Instagram did not expose this post's photo renditions");
        long numericId = Long.parseLong(postId);
        long published = legacyPublishTimeSeconds(numericId);
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        photos.add(new StreamResolver.PhotoCandidate(1, 0, 0, urls));
        return new StreamResolver.Result(profile, accountId, postId, urls.get(0), canonical,
            PostText.from("", caption, Collections.emptyList()), published,
            new ArrayList<>(), photos, new CookieManager(null, CookiePolicy.ACCEPT_NONE), "instagram");
    }

    private static long legacyPublishTimeSeconds(long numericId) {
        long timestamp = (numericId >>> 23) + INSTAGRAM_EPOCH_MS;
        return timestamp < 1262304000000L || timestamp > System.currentTimeMillis() + 86400000L ?
            0 : timestamp / 1000L;
    }

    private static String attribute(String tag, String name) {
        Matcher match = Pattern.compile("(?:^|\\s)" + name + "=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE).matcher(tag);
        return match.find() ? match.group(1) : "";
    }

    private static boolean hasPostImage(String source, String postId) {
        Matcher variants = Pattern.compile("https://[^\\s,]+", Pattern.CASE_INSENSITIVE).matcher(source.replace("&amp;", "&"));
        while (variants.find()) if (postId.equals(cachePostId(variants.group()))) return true;
        return false;
    }

    private static String cachePostId(String url) {
        Matcher key = Pattern.compile("(?:[?&])ig_cache_key=([^&]+)").matcher(url);
        if (!key.find()) return "";
        try {
            String encoded = URLDecoder.decode(key.group(1), "UTF-8").split("\\.")[0];
            String id = new String(Base64.getDecoder().decode(encoded), StandardCharsets.US_ASCII);
            return id.matches("[0-9]{1,20}") ? id : "";
        } catch (Exception error) { return ""; }
    }

    static String idFromShortcode(String code) throws Exception {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        long id = 0;
        for (int i = 0; i < code.length(); i++) {
            int digit = alphabet.indexOf(code.charAt(i));
            if (digit < 0 || id > (Long.MAX_VALUE - digit) / 64)
                throw new Exception("Invalid Instagram post code");
            id = id * 64 + digit;
        }
        return Long.toString(id);
    }

    private static StreamResolver.PhotoCandidate photo(JSONObject item, int index) throws Exception {
        JSONObject dimensions = item.optJSONObject("dimensions");
        int width = dimensions == null ? 0 : dimensions.optInt("width", 0);
        int height = dimensions == null ? 0 : dimensions.optInt("height", 0);
        Set<String> urls = new LinkedHashSet<>();
        String display = item.optString("display_url", "");
        if (https(display)) urls.add(display);
        JSONArray resources = item.optJSONArray("display_resources");
        if (resources != null) for (int i = 0; i < resources.length(); i++) {
            JSONObject resource = resources.optJSONObject(i);
            if (resource == null) continue;
            int candidateWidth = resource.optInt("config_width", 0);
            int candidateHeight = resource.optInt("config_height", 0);
            if (candidateWidth > 0 && candidateHeight > 0 &&
                !PhotoQuality.matchesAspect(candidateWidth, candidateHeight, width, height))
                continue; // Omit square crops of a portrait or landscape original.
            String url = resource.optString("src", "");
            if (https(url)) urls.add(url);
            if (urls.size() >= 12) break;
        }
        if (urls.isEmpty()) throw new Exception("Instagram exposed no usable public media for item " + index);
        return new StreamResolver.PhotoCandidate(index, width, height, new ArrayList<>(urls));
    }

    private static String contextJson(String html) throws Exception {
        String marker = "\"contextJSON\":";
        int start = html.indexOf(marker);
        if (start < 0) return null;
        start += marker.length();
        if (start >= html.length() || html.charAt(start) != '"') return null;
        boolean escaped = false;
        for (int i = start + 1; i < html.length(); i++) {
            char ch = html.charAt(i);
            if (escaped) { escaped = false; continue; }
            if (ch == '\\') { escaped = true; continue; }
            if (ch == '"') return new JSONArray("[" + html.substring(start, i + 1) + "]").getString(0);
        }
        throw new Exception("Instagram embed contains incomplete media data");
    }

    private static String fetch(String url, String agent, StreamResolver.Trace trace) throws Exception {
        return fetchPage(url, agent, trace, false);
    }

    private static String fetchPage(String url, String agent, StreamResolver.Trace trace,
            boolean modern) throws Exception {
        HttpURLConnection connection = NetworkRouteStore.open(new URL(url));
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            // Instagram's legacy public embed currently serves structured media for this
            // minimal browser identity; a current desktop Chrome identity gets the app shell.
            connection.setRequestProperty("User-Agent", agent);
            connection.setRequestProperty("Accept", modern ?
                "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8" :
                "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", modern ? "en-us,en;q=0.5" : "en-US,en;q=0.9");
            if (modern) connection.setRequestProperty("Sec-Fetch-Mode", "navigate");
            int status = connection.getResponseCode();
            trace(trace, modern ? "instagram.page" : "instagram.embed",
                "http=" + status + " bytes=" + connection.getContentLengthLong());
            if (status != 200) throw new Exception("Instagram public post returned HTTP " + status);
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_PAGE_BYTES) throw new Exception("Instagram public page is too large");
                    output.write(buffer, 0, count);
                }
                return output.toString(StandardCharsets.UTF_8.name());
            }
        } finally { connection.disconnect(); }
    }

    private static String shortcode(String link) {
        try {
            URI url = new URI(link);
            String host = url.getHost();
            if (!"https".equalsIgnoreCase(url.getScheme()) || host == null ||
                !(host.equalsIgnoreCase("instagram.com") || host.equalsIgnoreCase("www.instagram.com")) ||
                url.getPort() != -1) return null;
            String[] parts = url.getPath().split("/");
            if (parts.length < 3 || !("p".equals(parts[1]) || "reel".equals(parts[1]) || "tv".equals(parts[1])) ||
                !parts[2].matches("[A-Za-z0-9_-]{5,20}")) return null;
            return parts[2];
        } catch (Exception error) { return null; }
    }

    private static boolean https(String value) {
        try { return "https".equalsIgnoreCase(new URI(value).getScheme()); }
        catch (Exception error) { return false; }
    }

    private static void trace(StreamResolver.Trace trace, String component, String detail) {
        if (trace != null) trace.event(component, detail);
    }
}
