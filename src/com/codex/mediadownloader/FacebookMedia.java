package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Renditions for one specific attachment. Thumbnails never stand in for a video. */
final class FacebookMedia {
    final String id;
    final boolean video;
    private final Map<String, StreamResolver.Candidate> streams = new LinkedHashMap<>();
    private final Map<String, Long> pictures = new LinkedHashMap<>();
    private int width, height;
    private boolean silent, declaresAudio, live;
    String cover = "";

    FacebookMedia(String id, boolean video) {
        this.id = id;
        this.video = video;
    }

    boolean available() {
        if (live) return false;
        if (!video) return !pictures.isEmpty();
        for (StreamResolver.Candidate stream : streams.values())
            if (eligible(stream)) return true;
        return false;
    }

    private boolean eligible(StreamResolver.Candidate stream) {
        // A separate record can declare silence after the video-only manifest.
        // Until then the manifest is evidence of a picture track only.
        return !stream.sourceSilent || !"facebook_dash".equals(stream.variant) || silent && !declaresAudio;
    }
    boolean isLive() { return live; }

    boolean hasDash() {
        for (StreamResolver.Candidate stream : streams.values())
            if ("facebook_dash".equals(stream.variant) && eligible(stream)) return true;
        return false;
    }

    void merge(FacebookMedia other) {
        if (other == null || video != other.video || !id.equals(other.id)) return;
        silent |= other.silent;
        declaresAudio |= other.declaresAudio;
        live |= other.live;
        for (StreamResolver.Candidate stream : other.streams.values()) addStream(stream);
        for (Map.Entry<String, Long> e : other.pictures.entrySet()) keepPicture(e.getKey(), e.getValue());
        if ((long) other.width * other.height > (long) width * height) {
            width = other.width;
            height = other.height;
        }
        if (cover.isEmpty()) cover = other.cover;
    }

    void read(JSONObject record) {
        if (video) {
            live |= record.optBoolean("is_live_stream") || record.optBoolean("is_live_streaming");
            if (live) return;
            if (Boolean.TRUE.equals(record.opt("has_audio"))) declaresAudio = true;
            if (Boolean.FALSE.equals(record.opt("has_audio")) ||
                "NO_AUDIO".equals(record.optString("audio_availability"))) silent = true;
            if (cover.isEmpty()) {
                for (String key : new String[]{"thumbnailImage", "first_frame_thumbnail", "preferred_thumbnail", "thumbnail"}) {
                    JSONObject image = record.optJSONObject(key);
                    if (image != null && image.optJSONObject("image") != null) image = image.optJSONObject("image");
                    if (image != null && FacebookLinks.mediaHost(image.optString("uri"))) {
                        cover = image.optString("uri");
                        break;
                    }
                }
            }
        }
        visit(record, "", 0, new int[]{0});
    }

    private void visit(Object value, String parent, int depth, int[] visited) {
        if (value == null || depth > 9 || ++visited[0] > 550) return;
        if (value instanceof JSONArray) {
            JSONArray rows = (JSONArray) value;
            for (int i = 0; i < Math.min(rows.length(), 40); i++)
                visit(rows.opt(i), parent, depth + 1, visited);
            return;
        }
        if (!(value instanceof JSONObject)) return;
        JSONObject obj = (JSONObject) value;
        String item = FacebookPage.value(obj, "video_id", "photo_id", "id");
        if (!item.isEmpty() && !item.equals(id)) return;
        int w = dimension(obj, "width", "width_px");
        int h = dimension(obj, "height", "height_px");
        for (Iterator<String> it = obj.keys(); it.hasNext() && visited[0] < 550;) {
            String name = it.next();
            String field = name.toLowerCase(Locale.ROOT);
            if (field.contains("preview") || field.contains("sprite") || field.contains("subtitle") ||
                field.contains("thumbnail") || field.contains("poster") || field.contains("blurred") ||
                field.contains("watermark") || field.contains("cover") || field.contains("feedback") ||
                field.contains("tracking") || field.contains("actor") || field.contains("owner") ||
                field.contains("mediaset") || field.contains("story") || field.contains("attachment") ||
                field.contains("caption") || field.contains("advert") || field.contains("permalink") ||
                PublicMediaUrls.skip(field, video ? PublicMediaUrls.Kind.VIDEO : PublicMediaUrls.Kind.PHOTO)) continue;
            Object part = obj.opt(name);
            if (part instanceof JSONObject || part instanceof JSONArray) {
                visit(part, field, depth + 1, visited);
            } else if (part instanceof String) {
                String raw = (String) part;
                if (video && (field.contains("manifest") || raw.startsWith("<MPD") ||
                    raw.startsWith("<?xml")) && raw.contains("<MPD")) {
                    for (InstagramDashManifest.Rendition pair : InstagramDashManifest.parse(raw, !declaresAudio)) {
                        if (!FacebookLinks.mediaHost(pair.videoUrl) ||
                            !pair.audioUrl.isEmpty() && !FacebookLinks.mediaHost(pair.audioUrl)) continue;
                        if (!pair.audioUrl.isEmpty()) declaresAudio = true;
                        addStream(new StreamResolver.Candidate(pair.videoUrl, pair.width, pair.height,
                            pair.bitrate, "facebook_dash", pair.audioUrl.isEmpty(), pair.audioUrl));
                    }
                } else if (FacebookLinks.mediaHost(raw)) {
                    String path = raw.split("\\?", 2)[0].toLowerCase(Locale.ROOT);
                    if (video && !field.contains("dash") && !path.endsWith(".m4a") &&
                        (field.startsWith("hd_src") || field.startsWith("sd_src") ||
                         field.startsWith("playable_url") || field.startsWith("browser_native_") ||
                         field.contains("progressive") || parent.contains("progressive") ||
                         path.endsWith(".mp4") && !parent.contains("audio"))) {
                        int rate = obj.optInt("bitrate", obj.optInt("bandwidth", 0));
                        addStream(new StreamResolver.Candidate(raw, w, h, rate,
                            field.contains("hd") ? "facebook_hd" : "facebook_progressive", silent));
                    } else if (!video && (path.matches(".*\\.(?:png|webp|jpg|jpeg|heic|heif)") ||
                        (field.equals("uri") || field.equals("url")) && (parent.contains("image") || w > 0))) {
                        addPicture(raw, w, h);
                    }
                }
            }
        }
    }

    private static int dimension(JSONObject o, String key, String alt) {
        int n = o.optInt(key, o.optInt(alt));
        return n > 0 && n <= 32768 ? n : 0;
    }

    void addPicture(String url, int w, int h) {
        if (video || !FacebookLinks.mediaHost(url)) return;
        long pixels = (long) w * h;
        if (pixels > (long) width * height) { width = w; height = h; }
        keepPicture(url, pixels);
    }

    /** Retain the largest listings even when the page sends small versions first. */
    private void keepPicture(String url, long pixels) {
        Long old = pictures.get(url);
        if (old != null && old >= pixels) return;
        if (old == null && pictures.size() >= 24) {
            String smallest = java.util.Collections.min(pictures.keySet(),
                (a, b) -> Long.compare(pictures.get(a), pictures.get(b)));
            if (pixels <= pictures.get(smallest)) return;
            pictures.remove(smallest);
        }
        pictures.put(url, pixels);
    }

    private static int compare(StreamResolver.Candidate a, StreamResolver.Candidate b) {
        int pixels = Long.compare((long) b.width * b.height, (long) a.width * a.height);
        if (pixels != 0) return pixels;
        if (a.audioUrl.isEmpty() != b.audioUrl.isEmpty()) return a.audioUrl.isEmpty() ? -1 : 1;
        if (a.bitrate != b.bitrate) return Integer.compare(b.bitrate, a.bitrate);
        return Boolean.compare(b.variant.equals("facebook_hd"), a.variant.equals("facebook_hd"));
    }

    // Pending video-only representations can become usable later, but must
    // never evict an already usable option from the bounded candidate set.
    private int retentionOrder(StreamResolver.Candidate a, StreamResolver.Candidate b) {
        int ready = Boolean.compare(eligible(b), eligible(a));
        return ready != 0 ? ready : compare(a, b);
    }

    private void addStream(StreamResolver.Candidate stream) {
        StreamResolver.Candidate old = streams.get(stream.url);
        if (old == null && streams.size() >= 32) {
            StreamResolver.Candidate worst = java.util.Collections.max(streams.values(), this::retentionOrder);
            if (retentionOrder(stream, worst) >= 0) return;
            streams.remove(worst.url);
        }
        if (old == null || !stream.audioUrl.isEmpty() && old.audioUrl.isEmpty() ||
            old.audioUrl.equals(stream.audioUrl) && retentionOrder(stream, old) < 0)
            streams.put(stream.url, stream);
    }

    List<StreamResolver.Candidate> videos() {
        List<StreamResolver.Candidate> sorted = new ArrayList<>(streams.values());
        sorted.sort(FacebookMedia::compare);
        List<StreamResolver.Candidate> result = new ArrayList<>();
        int previousWidth = -1, previousHeight = -1;
        for (StreamResolver.Candidate next : sorted) {
            if (!eligible(next)) continue;
            boolean allowSilence = silent && !declaresAudio && next.audioUrl.isEmpty();
            if (next.sourceSilent != allowSilence) {
                next = new StreamResolver.Candidate(next.url, next.width, next.height, next.bitrate,
                    next.variant, allowSilence, next.audioUrl);
            }
            if ("facebook_dash".equals(next.variant)) {
                if (previousWidth == next.width && previousHeight == next.height) continue;
                previousWidth = next.width;
                previousHeight = next.height;
            }
            result.add(next);
        }
        return result;
    }

    StreamResolver.PhotoCandidate photo(int index) {
        List<String> urls = new ArrayList<>(pictures.keySet());
        urls.sort((a, b) -> Long.compare(pictures.get(b), pictures.get(a)));
        return new StreamResolver.PhotoCandidate(index, width, height, urls, id);
    }
}
