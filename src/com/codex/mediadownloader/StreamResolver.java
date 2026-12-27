package com.codex.mediadownloader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URL;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;

public final class StreamResolver {
    interface Trace { void event(String component, String detail); }
    static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36";
    private static final String MOBILE_USER_AGENT = "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final BrowserProfile DESKTOP = new BrowserProfile(USER_AGENT, false);
    private static final BrowserProfile WIDE_DESKTOP = new BrowserProfile(USER_AGENT, true);
    private static final BrowserProfile MOBILE = new BrowserProfile(MOBILE_USER_AGENT, false);
    private static final Pattern VIDEO_ID = Pattern.compile("/video/(\\d{15,22})");
    private static final Pattern PHOTO_ID = Pattern.compile("/photo/(\\d{15,22})");
    private static final Pattern CREATOR_POST_PATH = Pattern.compile("^/@([A-Za-z0-9._-]{1,32})/(?:video|photo)/(\\d{15,22})/?$");
    private static final Pattern UNIVERSAL = Pattern.compile("<script[^>]*id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"[^>]*>(.*?)</script>", Pattern.DOTALL);

    private static final class MissingPublicDetailException extends Exception {
        MissingPublicDetailException(String message) { super(message); }
    }

    private StreamResolver() { }

    private static final class BrowserProfile {
        final String userAgent;
        final boolean wide;
        BrowserProfile(String userAgent, boolean wide) {
            this.userAgent = userAgent; this.wide = wide;
        }
    }

    public static final class Result {
        final String profileName;
        final String accountId;
        final String videoId;
        final String coverUrl;
        final String pageUrl;
        // An optional, query-free fetch address can contain more context than
        // the stable post URL used in history, file metadata and duplicate keys.
        final String readUrl;
        final PostText postText;
        final CookieManager cookies;
        final long publishTimeSeconds;
        final List<Candidate> candidates;
        final List<PhotoCandidate> photos;
        final List<AlbumItem> albumItems;
        final String platform;
        Result(String profileName, String accountId, String videoId, String coverUrl, String pageUrl,
               PostText postText, long publishTimeSeconds, List<Candidate> candidates,
               List<PhotoCandidate> photos, CookieManager cookies) {
            this(profileName, accountId, videoId, coverUrl, pageUrl, postText,
                publishTimeSeconds, candidates, photos, cookies, "tiktok");
        }
        Result(String profileName, String accountId, String videoId, String coverUrl, String pageUrl,
               PostText postText, long publishTimeSeconds, List<Candidate> candidates,
               List<PhotoCandidate> photos, CookieManager cookies, String platform) {
            this(profileName, accountId, videoId, coverUrl, pageUrl, postText,
                publishTimeSeconds, candidates, photos, cookies, platform, photoItems(photos));
        }
        Result(String profileName, String accountId, String videoId, String coverUrl, String pageUrl,
               PostText postText, long publishTimeSeconds, List<Candidate> candidates,
               List<PhotoCandidate> photos, CookieManager cookies, String platform,
               List<AlbumItem> albumItems) {
            this(profileName, accountId, videoId, coverUrl, pageUrl, postText, publishTimeSeconds,
                candidates, photos, cookies, platform, albumItems, pageUrl);
        }
        Result(String profileName, String accountId, String videoId, String coverUrl, String pageUrl,
               PostText postText, long publishTimeSeconds, List<Candidate> candidates,
               List<PhotoCandidate> photos, CookieManager cookies, String platform,
               List<AlbumItem> albumItems, String readUrl) {
            this.profileName = profileName;
            this.accountId = accountId;
            this.videoId = videoId;
            this.coverUrl = coverUrl;
            this.pageUrl = pageUrl;
            this.readUrl = readUrl;
            this.postText = postText;
            this.cookies = cookies;
            this.publishTimeSeconds = publishTimeSeconds;
            this.candidates = candidates;
            this.photos = photos;
            for (int i = 0; i < albumItems.size(); i++)
                if (albumItems.get(i) == null || albumItems.get(i).index != i + 1)
                    throw new IllegalArgumentException("Album items must keep source order");
            this.albumItems = new ArrayList<>(albumItems);
            this.platform = platform;
        }

        boolean isAlbum() { return !albumItems.isEmpty(); }
        boolean hasAlbumVideos() {
            for (AlbumItem item : albumItems) if (item.video != null) return true;
            return false;
        }
        private static List<AlbumItem> photoItems(List<PhotoCandidate> photos) {
            List<AlbumItem> items = new ArrayList<>();
            for (PhotoCandidate photo : photos) items.add(AlbumItem.photo(photo, photo.sourceId));
            return items;
        }
    }

    static final class AlbumItem {
        final int index;
        final String sourceId;
        final PhotoCandidate photo;
        final List<Candidate> video;
        private AlbumItem(int index, String sourceId, PhotoCandidate photo, List<Candidate> video) {
            this.index = index;
            this.sourceId = sourceId;
            this.photo = photo;
            this.video = video;
        }
        static AlbumItem photo(PhotoCandidate candidate) {
            return photo(candidate, "");
        }
        static AlbumItem photo(PhotoCandidate candidate, String sourceId) {
            if (candidate == null || candidate.index < 1) throw new IllegalArgumentException("Invalid album photo");
            return new AlbumItem(candidate.index, sourceId == null ? "" : sourceId, candidate, null);
        }
        static AlbumItem video(int index, List<Candidate> candidates) {
            return video(index, candidates, "");
        }
        static AlbumItem video(int index, List<Candidate> candidates, String sourceId) {
            if (index < 1 || candidates == null || candidates.isEmpty())
                throw new IllegalArgumentException("Invalid album video");
            return new AlbumItem(index, sourceId == null ? "" : sourceId,
                null, new ArrayList<>(candidates));
        }
    }

    static final class PhotoCandidate {
        final int index, width, height;
        final List<String> urls;
        final String sourceId;
        enum Listing { UNKNOWN, ORIGINAL_FIRST, SIZE_ONLY, PREVIEWS_ONLY }
        final Listing listing;
        PhotoCandidate(int index, int width, int height, List<String> urls) {
            this(index, width, height, urls, "");
        }
        PhotoCandidate(int index, int width, int height, List<String> urls, String sourceId) {
            this(index, width, height, urls, sourceId, Listing.UNKNOWN);
        }
        PhotoCandidate(int index, int width, int height, List<String> urls, String sourceId,
                       Listing listing) {
            this.index = index; this.width = width; this.height = height;
            this.urls = urls; this.sourceId = sourceId == null ? "" : sourceId;
            this.listing = width > 0 && height > 0 && !urls.isEmpty() ? listing : Listing.UNKNOWN;
        }
    }

    static final class Candidate {
        final String url;
        final int width;
        final int height;
        final int bitrate;
        final String variant;
        final boolean sourceSilent;
        final String audioUrl;
        final long shortSourceAudioMs;
        Candidate(String url, int width, int height, int bitrate, String variant) {
            this(url, width, height, bitrate, variant, false);
        }
        Candidate(String url, int width, int height, int bitrate, String variant,
                  boolean sourceSilent) {
            this(url, width, height, bitrate, variant, sourceSilent, "");
        }
        Candidate(String url, int width, int height, int bitrate, String variant,
                  boolean sourceSilent, String audioUrl) {
            this(url, width, height, bitrate, variant, sourceSilent, audioUrl, 0);
        }
        Candidate(String url, int width, int height, int bitrate, String variant,
                  boolean sourceSilent, String audioUrl, long shortSourceAudioMs) {
            this.url = url; this.width = width; this.height = height; this.bitrate = bitrate; this.variant = variant;
            this.sourceSilent = sourceSilent;
            this.audioUrl = audioUrl == null ? "" : audioUrl;
            this.shortSourceAudioMs = shortSourceAudioMs;
        }
    }

    public static Result resolve(String shareUrl, Trace trace) throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        String videoId = idFromUrl(shareUrl);
        boolean photoLink = false;
        String resolvedShareUrl = shareUrl;
        if (videoId == null) {
            StringBuilder redirected = new StringBuilder();
            String sharedHtml = fetchTextWithRetry(shareUrl, redirected, DESKTOP, cookies, trace);
            if (redirected.length() > 0) resolvedShareUrl = redirected.toString();
            Matcher photo = PHOTO_ID.matcher(redirected.toString());
            if (photo.find()) {
                videoId = photo.group(1);
                photoLink = true;
            } else {
                Matcher video = VIDEO_ID.matcher(redirected.toString());
                if (video.find()) videoId = video.group(1);
                else {
                    JSONObject shared = itemFromPage(sharedHtml, "webapp.reflow.video.detail", trace);
                    videoId = shared.optString("id", "");
                }
                if (videoId.isEmpty()) throw new Exception("Could not identify the shared post");
            }
        }
        String pageUrl = "https://www.tiktok.com/@_/" + (photoLink ? "photo" : "video") + "/" + videoId;
        Log.i("MediaDownloader", "Resolving TikTok " + (photoLink ? "photo" : "video") + " post " + videoId);
        // TikTok sometimes omits its visitor cookie from a direct video-page response.
        // Establish the same anonymous web session before requesting signed media URLs.
        try { openSession(cookies, trace); } catch (Exception ignored) { /* The video page may still work. */ }
        String directUrl = directPostUrl(resolvedShareUrl, videoId, photoLink);
        final String expectedPostId = videoId;
        final boolean expectedPhoto = photoLink;
        String[] creatorPostUrl = {directUrl};
        JSONObject item = firstPublicPostWithMedia(directUrl, pageUrl, videoId, photoLink,
            (url, profileName) -> {
                BrowserProfile profile = "mobile".equals(profileName) ? MOBILE :
                    "wide_desktop".equals(profileName) ? WIDE_DESKTOP : DESKTOP;
                StringBuilder finalUrl = new StringBuilder();
                JSONObject fetched = itemFromPage(fetchText(url, finalUrl, profile, cookies, trace),
                    "webapp.video-detail", trace, expectedPostId, expectedPhoto);
                if (directUrl.equals(url) && finalUrl.length() > 0)
                    creatorPostUrl[0] = finalUrl.toString();
                return fetched;
            }, trace);
        return fromItem(item, videoId, photoLink, pageUrl, creatorPostUrl[0], cookies, trace);
    }

    interface PublicPostPage {
        JSONObject read(String url, String profile) throws Exception;
    }

    static JSONObject firstPublicPostWithMedia(String directUrl, String pageUrl, String videoId,
            boolean photoLink, PublicPostPage page, Trace trace) throws Exception {
        String[] urls = {directUrl, pageUrl, directUrl, directUrl};
        String[] profiles = {"desktop", "desktop", "mobile", "wide_desktop"};
        JSONObject firstExact = null;
        Exception lastRetryable = null;
        boolean wrongId = false;
        for (int i = 0; i < urls.length; i++) {
            if (i == 1 && directUrl.equals(pageUrl)) continue;
            try {
                JSONObject candidate = page.read(urls[i], profiles[i]);
                if (!videoId.equals(candidate.optString("id", ""))) {
                    wrongId = true;
                    trace(trace, "resolver.media_retry", "profile=" + profiles[i] +
                        " exactPost=false");
                    continue;
                }
                if (firstExact == null) firstExact = candidate;
                if (hasPostMedia(candidate, photoLink)) return candidate;
                trace(trace, "resolver.media_retry", "profile=" + profiles[i] +
                    " exactPost=true media=false");
            } catch (Exception error) {
                if (!isTransportFailure(error) && !(error instanceof MissingPublicDetailException))
                    throw error;
                lastRetryable = error;
                trace(trace, "resolver.media_retry", "profile=" + profiles[i] +
                    " error=" + DiagnosticsFormat.describe(error));
            }
        }
        if (firstExact != null) return firstExact;
        if (wrongId) throw new Exception("TikTok returned a different video");
        if (lastRetryable != null) throw lastRetryable;
        throw new MissingPublicDetailException("TikTok did not expose public video data");
    }

    static boolean hasPostMedia(JSONObject item, boolean photoLink) {
        JSONObject video = videoFromItem(item);
        JSONArray images = photoArrayFromItem(item, photoLink);
        if (images != null && images.length() > 0) return true;
        return !photoLink && video != null && !videoCandidates(video).isEmpty();
    }

    static JSONArray photoArrayFromItem(JSONObject item, boolean photoLink) {
        JSONObject known = item.optJSONObject("imagePost");
        JSONArray images = known == null ? null : known.optJSONArray("images");
        if (images != null && images.length() > 0) return images;
        if (!photoLink) return null;
        JSONArray[] found = {null};
        boolean[] ambiguous = {false};
        int[] visited = {0};
        Iterator<String> keys = item.keys();
        int checked = 0;
        while (keys.hasNext() && checked++ < 64 && !ambiguous[0]) {
            String key = keys.next();
            if (skipPhotoBranch(key)) continue;
            findPhotoArray(item.opt(key), item.optString("id", ""), 0, visited, found, ambiguous);
        }
        return ambiguous[0] ? null : found[0];
    }

    private static void findPhotoArray(Object node, String postId, int depth, int[] visited,
            JSONArray[] found, boolean[] ambiguous) {
        if (node == null || depth > 3 || visited[0]++ >= 256 || ambiguous[0]) return;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            if (!isPhotoArray(array, postId)) return;
            if (found[0] != null && found[0] != array) ambiguous[0] = true;
            else found[0] = array;
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (foreignPhotoPost(object, postId, true)) return;
            Iterator<String> keys = object.keys();
            int checked = 0;
            while (keys.hasNext() && checked++ < 64 && !ambiguous[0]) {
                String key = keys.next();
                if (skipPhotoBranch(key)) continue;
                findPhotoArray(object.opt(key), postId, depth + 1,
                    visited, found, ambiguous);
            }
        }
    }

    private static boolean isPhotoArray(JSONArray array, String postId) {
        if (array.length() < 1 || array.length() > 100) return false;
        for (int i = 0; i < array.length(); i++) {
            JSONObject photo = array.optJSONObject(i);
            if (photo == null || foreignPhotoPost(photo, postId, false)) return false;
            boolean hasUrl = false;
            for (String url : PublicMediaUrls.collect(photo, PublicMediaUrls.Kind.PHOTO, 16)) {
                if (isMediaUrl(url)) { hasUrl = true; break; }
            }
            if (!hasUrl) return false;
        }
        return true;
    }

    private static boolean foreignPhotoPost(JSONObject object, String postId,
            boolean branch) {
        for (String key : new String[]{"postId", "itemId", "awemeId"}) {
            String id = object.optString(key, "");
            if (!id.isEmpty() && !postId.equals(id)) return true;
        }
        String id = object.optString("id", "");
        return branch && id.matches("\\d{16,20}") && !postId.equals(id);
    }

    private static boolean skipPhotoBranch(String key) {
        String name = key.toLowerCase(Locale.ROOT);
        return PublicMediaUrls.skip(key, PublicMediaUrls.Kind.PHOTO) ||
            name.contains("cover") || name.contains("thumb") ||
            name.contains("poster") || name.contains("display") ||
            name.contains("stats");
    }

    static Result fromItem(JSONObject item, String videoId, boolean photoLink, String pageUrl,
            String creatorPostUrl, CookieManager cookies, Trace trace) throws Exception {
        if (!videoId.equals(item.optString("id", ""))) throw new Exception("TikTok returned a different video");
        if (!hasPostMedia(item, photoLink)) {
            trace(trace, "resolver.post_shape", "postId=" + videoId + " media=empty");
            throw new MissingPublicDetailException("TikTok did not expose public media for this post");
        }
        JSONObject author = item.optJSONObject("author");
        String accountId = author == null ? "" : author.optString("id", "");
        if (accountId.isEmpty()) accountId = item.optString("authorId", "");
        String profileName = author == null ? "" : author.optString("uniqueId", "");
        if (!accountId.matches("\\d{6,24}")) accountId = "";
        if (profileName.isEmpty()) profileName = creatorHandleFromPostUrl(creatorPostUrl, videoId);
        profileName = profileName.replaceAll("[^A-Za-z0-9._-]", "_");
        if (profileName.replace("_", "").isEmpty()) profileName = "";
        long publishTimeSeconds = item.optLong("createTime", 0);
        if (publishTimeSeconds < 1000000000L || publishTimeSeconds > System.currentTimeMillis() / 1000L + 86400L)
            publishTimeSeconds = 0;
        List<String> listedHashtags = new ArrayList<>();
        JSONArray textExtra = item.optJSONArray("textExtra");
        if (textExtra != null) for (int i = 0; i < textExtra.length(); i++) {
            JSONObject extra = textExtra.optJSONObject(i);
            if (extra != null) listedHashtags.add(extra.optString("hashtagName", ""));
        }
        PostText postText = PostText.from(item.optString("title", ""), item.optString("desc", ""), listedHashtags);
        JSONArray images = photoArrayFromItem(item, photoLink);
        if (images != null && images.length() > 0) {
            if (images.length() > 100) throw new Exception("Photo album has too many images");
            List<PhotoCandidate> photos = photoCandidates(images);
            int addedVariants = 0;
            for (BrowserProfile profile : new BrowserProfile[]{WIDE_DESKTOP, MOBILE}) {
                try {
                    JSONObject alternative = itemFromPage(fetchText(pageUrl, null, profile, cookies, trace),
                        "webapp.video-detail", trace, videoId, true);
                    if (!videoId.equals(alternative.optString("id", ""))) continue;
                    JSONArray alternateImages = photoArrayFromItem(alternative, true);
                    if (alternateImages == null || alternateImages.length() != photos.size()) continue;
                    addedVariants += mergePhotoCandidates(photos, photoCandidates(alternateImages));
                } catch (Exception error) {
                    trace(trace, "resolver.alternative", "profile=" + profileName(profile) +
                        " error=" + DiagnosticsFormat.describe(error));
                    Log.w("MediaDownloader", "Additional photo browser profile unavailable: " + error.getMessage());
                }
            }
            Log.i("MediaDownloader", "Album " + videoId + ": " + photos.size() +
                " photos, " + addedVariants + " additional renditions");
            String albumPage = profileName.isEmpty() ? pageUrl :
                "https://www.tiktok.com/@" + profileName + "/photo/" + videoId;
            String albumCover = "";
            for (PhotoCandidate photo : photos) if (!photo.urls.isEmpty()) {
                albumCover = photo.urls.get(0);
                break;
            }
            return new Result(profileName, accountId, videoId, albumCover, albumPage,
                postText, publishTimeSeconds, Collections.emptyList(), photos, cookies);
        }
        if (photoLink) throw new Exception("TikTok did not provide the album images");
        JSONObject video = videoFromItem(item);
        if (video == null) throw new Exception("TikTok did not provide video streams");
        String coverUrl = video.optString("cover", "");
        if (!coverUrl.startsWith("https://")) coverUrl = video.optString("originCover", "");
        if (!coverUrl.startsWith("https://")) coverUrl = video.optString("dynamicCover", "");
        List<Candidate> candidates = videoCandidates(video);
        long shortSourceAudioMs = shortSourceAudioMs(item);
        Map<String,String> exports=new HashMap<>();
        Set<String> seenUrls = new HashSet<>();
        Map<String, Integer> qualityMirrors = new HashMap<>();
        for (Candidate candidate : candidates) {
            seenUrls.add(candidate.url);
            String quality = videoQualityKey(candidate);
            qualityMirrors.put(quality, qualityMirrors.getOrDefault(quality, 0) + 1);
        }
        for (BrowserProfile profile : new BrowserProfile[]{WIDE_DESKTOP, MOBILE}) {
            try {
                JSONObject alternative = itemFromPage(fetchText(pageUrl, null, profile, cookies, trace),
                    "webapp.video-detail", trace, videoId, false);
                if (!videoId.equals(alternative.optString("id", ""))) continue;
                JSONObject otherVideo = videoFromItem(alternative);
                if (otherVideo == null) continue;
                int added = 0;
                for (Candidate candidate : videoCandidates(otherVideo)) {
                    if (TikTokVideoPolicy.reserve(candidate.variant)) exports.put(candidate.url,candidate.variant);
                    String quality = videoQualityKey(candidate);
                    int mirrors = qualityMirrors.getOrDefault(quality, 0);
                    if (!seenUrls.contains(candidate.url) && mirrors < 2) {
                        seenUrls.add(candidate.url);
                        qualityMirrors.put(quality, mirrors + 1);
                        candidates.add(candidate);
                        added++;
                    }
                }
                trace(trace, "resolver.video_alternative", "profile=" + profileName(profile) +
                    " added=" + added);
            } catch (Exception error) {
                trace(trace, "resolver.video_alternative", "profile=" + profileName(profile) +
                    " error=" + DiagnosticsFormat.describe(error));
            }
        }
        if (candidates.isEmpty()) throw new Exception("No downloadable playback stream was listed");
        int fallbackCount=0;
        for (int i=0;i<candidates.size();i++) {
            Candidate current=candidates.get(i);
            if (exports.containsKey(current.url) && !TikTokVideoPolicy.reserve(current.variant)) {
                current=TikTokVideoPolicy.tag(current,exports.get(current.url));
                candidates.set(i,current);
            }
            if (TikTokVideoPolicy.reserve(current.variant)) fallbackCount++;
        }
        trace(trace,"resolver.video_sources","playback="+(candidates.size()-fallbackCount)+" exports="+fallbackCount);
        if (shortSourceAudioMs > 0) {
            List<Candidate> marked = new ArrayList<>();
            for (Candidate candidate : candidates)
                marked.add(new Candidate(candidate.url, candidate.width, candidate.height,
                    candidate.bitrate, candidate.variant, candidate.sourceSilent,
                    candidate.audioUrl, shortSourceAudioMs));
            candidates = marked;
        }
        Collections.sort(candidates, (a, b) -> {
            boolean exportA=TikTokVideoPolicy.reserve(a.variant), exportB=TikTokVideoPolicy.reserve(b.variant);
            if (exportA!=exportB) return exportA?1:-1;
            boolean wideA = a.width > a.height;
            boolean wideB = b.width > b.height;
            if (wideA != wideB) return wideA ? -1 : 1;
            long pixelsA = (long) a.width * a.height;
            long pixelsB = (long) b.width * b.height;
            int resolution = Long.compare(pixelsB, pixelsA);
            if (resolution != 0) return resolution;
            boolean defaultA = a.variant.equals("default");
            boolean defaultB = b.variant.equals("default");
            if (defaultA != defaultB) return defaultA ? -1 : 1;
            return Integer.compare(b.bitrate, a.bitrate);
        });
        return new Result(profileName, accountId, videoId, coverUrl, pageUrl, postText,
            publishTimeSeconds, candidates, Collections.emptyList(), cookies);
    }

    static long shortSourceAudioMs(JSONObject item) {
        JSONObject music = item.optJSONObject("music");
        JSONObject precise = music == null ? null : music.optJSONObject("preciseDuration");
        double seconds = precise == null ? 0 : precise.optDouble("preciseDuration", 0);
        if (Double.isNaN(seconds) || Double.isInfinite(seconds) || seconds <= 0 || seconds > 1) return 0;
        int declared = music.optInt("duration", 0);
        if (declared != 1) return 0;
        return Math.max(1, Math.round(seconds * 1000));
    }

    private static JSONObject videoFromItem(JSONObject item) {
        JSONObject known = item.optJSONObject("video");
        if (known != null && !videoCandidates(known).isEmpty()) return known;
        Iterator<String> names = item.keys();
        int checked = 0;
        JSONObject unnamedMedia = null;
        while (names.hasNext() && checked++ < 64) {
            String key = names.next();
            String name = key.toLowerCase(Locale.ROOT);
            if (name.contains("related") || name.contains("recommend") ||
                name.contains("suggest") || name.contains("cover") ||
                name.contains("image") || name.contains("photo") ||
                name.contains("share") || name.contains("author") ||
                name.contains("profile") || name.contains("music") ||
                name.contains("sound") || name.contains("comment")) continue;
            JSONObject direct = item.optJSONObject(key);
            if (direct == null || videoCandidates(direct).isEmpty()) continue;
            String branchId = direct.optString("id", "");
            if (!branchId.isEmpty() && !branchId.equals(item.optString("id", ""))) continue;
            if (name.contains("video") || name.contains("playback")) return direct;
            // A future field name can be opaque. Require media dimensions before
            // treating an otherwise unnamed direct branch as this post's video.
            if (unnamedMedia == null && direct.optInt("width", 0) > 0 &&
                direct.optInt("height", 0) > 0) unnamedMedia = direct;
        }
        return unnamedMedia == null ? known : unnamedMedia;
    }

    static List<Candidate> videoCandidates(JSONObject video) {
        List<Candidate> candidates = new ArrayList<>();
        JSONArray bitrates = video.optJSONArray("bitrateInfo");
        if (bitrates != null) for (int i = 0; i < bitrates.length(); i++) {
            JSONObject bitrate = bitrates.optJSONObject(i);
            if (bitrate == null) continue;
            JSONObject play = bitrate.optJSONObject("PlayAddr");
            if (play == null || play.optString("UrlKey").contains("bytevc2")) continue;
            int width = play.optInt("Width", 0);
            int height = play.optInt("Height", 0);
            int rate = bitrate.optInt("Bitrate", 0);
            String variant = play.optString("UrlKey", "");
            if (variant.isEmpty()) variant = "bitrate-" + i;
            JSONArray urls = play.optJSONArray("UrlList");
            if (urls == null) continue;
            for (int j = 0; j < urls.length(); j++) {
                String url = urls.optString(j, "");
                if (isMediaUrl(url)) candidates.add(new Candidate(url, width, height, rate, variant));
            }
        }
        int defaultWidth = video.optInt("width", 0);
        int defaultHeight = video.optInt("height", 0);
        addPlayback(candidates, video.opt("playAddr"), defaultWidth, defaultHeight, "default");
        addPlayback(candidates, video.opt("playAddrH264"), defaultWidth, defaultHeight, "h264");
        addPlayback(candidates, video.opt("playAddrBytevc1"), defaultWidth, defaultHeight, "bytevc1");
        return TikTokVideoPolicy.classify(video,candidates);
    }

    private static String videoQualityKey(Candidate candidate) {
        return candidate.variant + "|" + candidate.width + "x" + candidate.height +
            "|" + candidate.bitrate;
    }

    private static void addPlayback(List<Candidate> candidates, Object address, int width, int height, String variant) {
        if (address instanceof String) {
            String url = (String) address;
            if (isMediaUrl(url)) candidates.add(new Candidate(url, width, height, 0, variant));
        } else if (address instanceof JSONObject) {
            JSONObject object = (JSONObject) address;
            addPlayback(candidates, object.optString("src", ""), width, height, variant);
            addPlayback(candidates, object.optString("url", ""), width, height, variant);
            JSONArray urls = object.optJSONArray("UrlList");
            if (urls == null) urls = object.optJSONArray("urlList");
            if (urls != null) for (int i = 0; i < urls.length(); i++)
                addPlayback(candidates, urls.optString(i, ""), width, height, variant);
        }
    }

    private static boolean isMediaUrl(String url) {
        try {
            URL parsed = new URL(url);
            return "https".equals(parsed.getProtocol()) && !"www.tiktok.com".equalsIgnoreCase(parsed.getHost());
        } catch (Exception ignored) { return false; }
    }

    private static List<PhotoCandidate> photoCandidates(JSONArray images) {
        List<PhotoCandidate> photos = new ArrayList<>();
        for (int i = 0; i < images.length(); i++) {
            JSONObject image = images.optJSONObject(i);
            JSONObject address = image == null ? null : image.optJSONObject("imageURL");
            JSONArray urlList = address == null ? null : address.optJSONArray("urlList");
            List<String> urls = new ArrayList<>();
            if (urlList != null) for (int j = 0; j < urlList.length(); j++) {
                String url = urlList.optString(j, "");
                if (isMediaUrl(url) && !urls.contains(url)) urls.add(url);
            }
            if (image != null) for (String url : PublicMediaUrls.collect(image,
                    PublicMediaUrls.Kind.PHOTO, 32))
                if (isMediaUrl(url) && !urls.contains(url)) urls.add(url);
            photos.add(new PhotoCandidate(i + 1, image == null ? 0 : image.optInt("imageWidth", 0),
                image == null ? 0 : image.optInt("imageHeight", 0), urls, photoSourceId(urls)));
        }
        return photos;
    }

    static int mergePhotoCandidates(List<PhotoCandidate> base, List<PhotoCandidate> alternate) {
        int added = 0;
        for (int i = 0; i < base.size(); i++) {
            PhotoCandidate current = base.get(i);
            PhotoCandidate other = alternate.get(i);
            if (other.urls.isEmpty()) continue;
            if (!current.sourceId.isEmpty() && !other.sourceId.isEmpty() &&
                !current.sourceId.equals(other.sourceId)) continue;
            boolean sameSource = !current.sourceId.isEmpty() &&
                current.sourceId.equals(other.sourceId);
            if (!sameSource && !current.urls.isEmpty() &&
                !assetKey(current.urls.get(0)).equals(assetKey(other.urls.get(0))))
                continue;
            Set<String> existing = new HashSet<>();
            for (String url : current.urls) existing.add(renditionKey(url));
            Set<String> newRenditions = new HashSet<>();
            List<String> urls = new ArrayList<>(current.urls);
            for (String url : other.urls) {
                String key = renditionKey(url);
                if (!existing.contains(key) && !urls.contains(url)) {
                    urls.add(url);
                    newRenditions.add(key);
                }
            }
            added += newRenditions.size();
            boolean larger = (long) other.width * other.height > (long) current.width * current.height;
            base.set(i, new PhotoCandidate(current.index, larger ? other.width : current.width,
                larger ? other.height : current.height, urls,
                current.sourceId.isEmpty() ? other.sourceId : current.sourceId));
        }
        return added;
    }

    private static String assetKey(String url) {
        try {
            String path = new URL(url).getPath();
            int template = path.indexOf('~');
            return template < 0 ? path : path.substring(0, template);
        } catch (Exception ignored) { return url; }
    }

    static String photoSourceId(List<String> urls) {
        String asset = "";
        for (String url : urls) {
            if (!isMediaUrl(url)) continue;
            String path = assetKey(url);
            if (!path.matches("/[A-Za-z0-9/._-]{24,300}") ||
                path.contains("//") || path.contains("/./") || path.contains("/../")) continue;
            // Keep IDs already written for the current TikTok namespace stable.
            // New namespaces use the opaque asset token, which survives a CDN or
            // parent-path change while still distinguishing album items.
            String identity = path;
            if (!path.contains("-i-photomode")) {
                String token = path.substring(path.lastIndexOf('/') + 1);
                if (!token.matches("[A-Za-z0-9_-]{24,128}(\\.[A-Za-z0-9]{1,8})?")) continue;
                identity = "asset:" + token;
            }
            if (!asset.isEmpty() && !asset.equals(identity)) return "";
            asset = identity;
        }
        if (asset.isEmpty()) return "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(asset.getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder("tt:");
            char[] hex = "0123456789abcdef".toCharArray();
            for (byte part : digest) {
                id.append(hex[(part >>> 4) & 15]);
                id.append(hex[part & 15]);
            }
            return id.toString();
        } catch (Exception ignored) { return ""; }
    }

    private static String renditionKey(String url) {
        try {
            URL parsed = new URL(url);
            StringBuilder key = new StringBuilder(parsed.getPath());
            String query = parsed.getQuery();
            if (query != null) for (String part : query.split("&")) {
                int equals = part.indexOf('=');
                String name = equals < 0 ? part : part.substring(0, equals);
                if (name.equals("x-signature") || name.equals("x-expires") ||
                    name.equals("t") || name.equals("idc")) continue;
                key.append('&').append(part);
            }
            return key.toString();
        } catch (Exception ignored) { return url; }
    }

    private static void openSession(CookieManager cookies, Trace trace) throws Exception {
        HttpURLConnection connection = NetworkRouteStore.open(new URL("https://www.tiktok.com/"));
        long started = System.nanoTime();
        HttpDeadline deadline = new HttpDeadline(connection, 8);
        try {
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            MediaRequestCookies.attach(connection, cookies, true);
            int status = connection.getResponseCode();
            MediaRequestCookies.capture(connection, cookies);
            trace(trace, "resolver.visitor_page", "host=" + connection.getURL().getHost() +
                " http=" + status + " elapsedMs=" + (System.nanoTime() - started) / 1_000_000 +
                " cookieCount=" + cookies.getCookieStore().getCookies().size());
        } catch (Exception error) {
            error = deadline.translate(error);
            trace(trace, "resolver.visitor_page", "host=www.tiktok.com elapsedMs=" +
                (System.nanoTime() - started) / 1_000_000 + " error=" + DiagnosticsFormat.describe(error));
            throw error;
        } finally { deadline.close(); connection.disconnect(); }
    }

    static String directPostUrl(String shareUrl, String videoId, boolean photoLink) {
        String fallback = "https://www.tiktok.com/@_/" + (photoLink ? "photo" : "video") + "/" + videoId;
        try {
            URL parsed = new URL(shareUrl);
            if (!parsed.getHost().endsWith(".tiktok.com")) return fallback;
            String path = parsed.getPath();
            Matcher match = (photoLink ? PHOTO_ID : VIDEO_ID).matcher(path);
            return match.find() && videoId.equals(match.group(1)) ?
                "https://www.tiktok.com" + path : fallback;
        } catch (Exception ignored) { return fallback; }
    }

    private static boolean isTransportFailure(Exception error) {
        return error instanceof SocketTimeoutException || error instanceof SocketException;
    }

    private static String fetchTextWithRetry(String url, StringBuilder resolvedUrl,
                                             BrowserProfile profile, CookieManager cookies, Trace trace) throws Exception {
        StringBuilder firstUrl = resolvedUrl == null ? null : new StringBuilder();
        try {
            String page = fetchText(url, firstUrl, profile, cookies, trace);
            if (resolvedUrl != null) resolvedUrl.append(firstUrl);
            return page;
        }
        catch (Exception first) {
            if (!isTransportFailure(first)) throw first;
            trace(trace, "resolver.retry", "host=" + new URL(url).getHost() +
                " reason=" + DiagnosticsFormat.describe(first));
            StringBuilder retryUrl = resolvedUrl == null ? null : new StringBuilder();
            String page = fetchText(url, retryUrl, profile, cookies, trace);
            if (resolvedUrl != null) resolvedUrl.append(retryUrl);
            return page;
        }
    }

    private static String idFromUrl(String url) {
        Matcher match = VIDEO_ID.matcher(url);
        return match.find() ? match.group(1) : null;
    }

    static JSONObject itemFromPage(String html, String scopeKey, Trace trace) throws Exception {
        return itemFromPage(html, scopeKey, trace, null, false);
    }

    static JSONObject itemFromPage(String html, String scopeKey, Trace trace,
                                   String expectedId, boolean photoLink) throws Exception {
        Matcher script = UNIVERSAL.matcher(html);
        if (!script.find()) {
            JSONObject exact = exactItemFromScripts(html, scopeKey, expectedId, photoLink);
            if (exact != null) {
                trace(trace, "resolver.page_shape", "requested=" + scopeKey + " script_fallback=true");
                return exact;
            }
            throw new MissingPublicDetailException("TikTok did not expose public video data");
        }
        JSONObject root;
        try { root = new JSONObject(script.group(1)); }
        catch (Exception changedEncoding) {
            JSONObject exact = exactItemFromScripts(html, scopeKey, expectedId, photoLink);
            if (exact != null) {
                trace(trace, "resolver.page_shape", "requested=" + scopeKey + " encoded_fallback=true");
                return exact;
            }
            throw new MissingPublicDetailException("TikTok did not expose public video data");
        }
        JSONObject scope = root.optJSONObject("__DEFAULT_SCOPE__");
        JSONObject detail = scope == null ? null : scope.optJSONObject(scopeKey);
        if (detail == null && scope != null) {
            detail = scope.optJSONObject(scopeKey.equals("webapp.video-detail") ? "webapp.reflow.video.detail" : "webapp.video-detail");
        }
        if (detail == null) {
            JSONObject exact = expectedId == null ? null :
                findExactPublicItem(root, expectedId, photoLink, 0, new int[]{0});
            if (exact == null)
                exact = exactItemFromScripts(html, scopeKey, expectedId, photoLink);
            if (exact != null) {
                trace(trace, "resolver.page_shape", "requested=" + scopeKey + " exact_fallback=true");
                return exact;
            }
            JSONArray names = scope == null ? null : scope.names();
            StringBuilder shape = new StringBuilder();
            int count = names == null ? 0 : names.length();
            for (int i = 0; i < Math.min(count, 40); i++) {
                String name = names.optString(i, "").replaceAll("[^A-Za-z0-9._-]", "_");
                if (shape.length() > 0) shape.append(',');
                shape.append(name.length() > 50 ? name.substring(0, 50) : name);
            }
            Log.w("MediaDownloader", "TikTok public detail scope missing: requested=" + scopeKey +
                " scopeCount=" + count + " scopes=" + shape);
            trace(trace, "resolver.page_shape", "requested=" + scopeKey +
                " scopeCount=" + count + " scopes=" + shape);
            throw new MissingPublicDetailException("TikTok post details were unavailable");
        }
        int status = detail.optInt("statusCode", 0);
        if (status != 0)
            throw new MissingPublicDetailException("TikTok returned video status " + status);
        JSONObject info = detail.optJSONObject("itemInfo");
        JSONObject item = info == null ? null : info.optJSONObject("itemStruct");
        if (expectedId != null && (item == null ||
            !expectedId.equals(item.optString("id", "")) || !hasPostMedia(item, photoLink))) {
            JSONObject exact = findExactPublicItem(root, expectedId, photoLink, 0, new int[]{0});
            if (exact == null)
                exact = exactItemFromScripts(html, scopeKey, expectedId, photoLink);
            if (exact != null) item = exact;
        }
        if (item == null) throw new MissingPublicDetailException("Could not read the video details");
        return item;
    }

    private static JSONObject exactItemFromScripts(String html, String scopeKey,
            String expectedId, boolean photoLink) throws Exception {
        if (expectedId == null) return null;
        List<JSONObject> roots = PublicPageJson.objects(html, 2_000_000);
        for (JSONObject root : roots) {
            JSONObject scope = root.optJSONObject("__DEFAULT_SCOPE__");
            JSONObject detail = scope == null ? null : scope.optJSONObject(scopeKey);
            if (detail != null && detail.optInt("statusCode", 0) != 0)
                throw new MissingPublicDetailException("TikTok returned video status " +
                    detail.optInt("statusCode"));
        }
        for (JSONObject root : roots) {
            JSONObject exact = findExactPublicItem(root, expectedId, photoLink, 0, new int[]{0});
            if (exact != null) return exact;
        }
        return null;
    }

    private static JSONObject findExactPublicItem(Object node, String expectedId,
            boolean photoLink, int depth, int[] visited) {
        if (node == null || depth > 32 || visited[0]++ >= 5000) return null;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.optInt("statusCode", 0) != 0 ||
                object.optInt("status_code", 0) != 0) return null;
            if (expectedId.equals(object.optString("id", "")) && hasPostMedia(object, photoLink))
                return object;
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                JSONObject found = findExactPublicItem(object.opt(keys.next()),
                    expectedId, photoLink, depth + 1, visited);
                if (found != null) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findExactPublicItem(array.opt(i),
                    expectedId, photoLink, depth + 1, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    static String creatorHandleFromPostUrl(String url, String postId) {
        try {
            URL parsed = new URL(url);
            if (!"https".equalsIgnoreCase(parsed.getProtocol()) ||
                !"www.tiktok.com".equalsIgnoreCase(parsed.getHost())) return "";
            Matcher path = CREATOR_POST_PATH.matcher(parsed.getPath());
            return path.matches() && postId.equals(path.group(2)) && !"_".equals(path.group(1)) ?
                path.group(1) : "";
        } catch (Exception ignored) { return ""; }
    }

    private static JSONObject userFromPage(String html) throws Exception {
        Matcher script = UNIVERSAL.matcher(html);
        if (!script.find()) throw new MissingPublicDetailException("TikTok creator profile was unavailable");
        JSONObject scope = new JSONObject(script.group(1)).optJSONObject("__DEFAULT_SCOPE__");
        JSONObject detail = scope == null ? null : scope.optJSONObject("webapp.user-detail");
        if (detail == null || detail.optInt("statusCode", 0) != 0)
            throw new MissingPublicDetailException("TikTok creator profile was unavailable");
        JSONObject info = detail.optJSONObject("userInfo");
        JSONObject user = info == null ? null : info.optJSONObject("user");
        if (user == null) throw new MissingPublicDetailException("TikTok creator profile was unavailable");
        return user;
    }

    private static String fetchText(String url, StringBuilder resolvedUrl, BrowserProfile profile,
                                    CookieManager cookies, Trace trace) throws Exception {
        HttpURLConnection connection = NetworkRouteStore.open(new URL(url));
        long started = System.nanoTime();
        HttpDeadline deadline = new HttpDeadline(connection, profile == DESKTOP ? 20 : 15);
        try {
            connection.setConnectTimeout(profile == DESKTOP ? 10000 : 8000);
            connection.setReadTimeout(profile == DESKTOP ? 10000 : 8000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", profile.userAgent);
            if (profile.wide) {
                connection.setRequestProperty("Viewport-Width", "4096");
                connection.setRequestProperty("Sec-CH-Viewport-Width", "4096");
                connection.setRequestProperty("DPR", "2");
                connection.setRequestProperty("Sec-CH-DPR", "2");
                connection.setRequestProperty("Width", "4096");
            }
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            MediaRequestCookies.attach(connection, cookies, true);
            int code = connection.getResponseCode();
            MediaRequestCookies.capture(connection, cookies);
            if (resolvedUrl != null) resolvedUrl.append(connection.getURL());
            if (code != 200) throw new Exception("TikTok page returned HTTP " + code);
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                    if (out.size() > 5_000_000) throw new Exception("TikTok page was too large");
                }
                trace(trace, "resolver.page", "host=" + connection.getURL().getHost() +
                    " profile=" + profileName(profile) + " http=" + code +
                    " bytes=" + out.size() + " elapsedMs=" + (System.nanoTime() - started) / 1_000_000);
                return PageEvidence.remember(connection, new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } catch (Exception error) {
            error = deadline.translate(error);
            trace(trace, "resolver.page", "host=" + connection.getURL().getHost() +
                " profile=" + profileName(profile) +
                " elapsedMs=" + (System.nanoTime() - started) / 1_000_000 +
                " error=" + DiagnosticsFormat.describe(error));
            throw error;
        } finally { deadline.close(); connection.disconnect(); }
    }

    private static String profileName(BrowserProfile profile) {
        return profile == WIDE_DESKTOP ? "wide_desktop" : profile == MOBILE ? "mobile" : "desktop";
    }

    private static void trace(Trace sink, String component, String detail) {
        if (sink == null) return;
        try { sink.event(component, detail); }
        catch (RuntimeException ignored) { /* Diagnostics must not affect resolution. */ }
    }

}
