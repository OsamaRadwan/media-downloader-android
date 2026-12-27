package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Select source tracks for one full-size MP4 from the same public player response. */
final class YouTubeVideo {
    static final String WEBM_VP9 = "youtube_vp9";
    private static final Pattern VP9 = Pattern.compile(
        "video/webm\\s*;\\s*codecs\\s*=\\s*\"(?:vp9|vp09)(?:\\.\\d+)*\"");

    private final YouTubeLinks item;
    private final JSONObject details;
    private final List<StreamResolver.Candidate> streams;

    private YouTubeVideo(YouTubeLinks item, JSONObject details, List<StreamResolver.Candidate> streams) {
        this.item = item;
        this.details = details;
        this.streams = streams;
    }

    static YouTubeVideo parse(YouTubeLinks item, JSONObject player) throws IOException {
        JSONObject state = player.optJSONObject("playabilityStatus");
        JSONObject details = player.optJSONObject("videoDetails");
        JSONObject listing = player.optJSONObject("streamingData");
        if (item == null || item.post || state == null)
            throw new IOException("YouTube did not provide playback status");
        if (!"OK".equals(state.optString("status"))) throw playbackError(state);
        if (details == null) throw new IOException("YouTube did not identify this video");
        if (details.optBoolean("isPrivate")) throw new IOException("This YouTube video is private");
        if (details.optBoolean("isLive") || details.optBoolean("isUpcoming"))
            throw new IOException("This YouTube broadcast is not a public recording");
        if (listing == null) throw new IOException("YouTube did not include video formats");
        if (listing.has("licenseInfos")) throw new IOException("This YouTube recording requires a license");
        if (!item.id.equals(details.optString("videoId")))
            throw new IOException("The YouTube player returned a different video");

        JSONArray adaptive = listing.optJSONArray("adaptiveFormats");
        JSONArray combined = listing.optJSONArray("formats");
        JSONObject audio = bestAudio(adaptive);
        List<JSONObject> available = new ArrayList<>();
        long largest = 0;
        for (int pass = 0; pass < 2; pass++) {
            JSONArray formats = pass == 0 ? adaptive : combined;
            if (formats == null) continue;
            for (int i = 0; i < formats.length(); i++) {
                JSONObject format = formats.optJSONObject(i);
                if (!direct(format)) continue;
                String mime = mime(format);
                int w = format.optInt("width"), h = format.optInt("height");
                if (!mime.startsWith("video/") || w <= 0 || h <= 0 || w > 32768 || h > 32768) continue;
                if (area(format) > largest) {
                    largest = area(format);
                    available.clear();
                }
                if (area(format) != largest) continue;
                boolean mp4 = mime.startsWith("video/mp4") &&
                    (mime.contains("avc1") || mime.contains("av01") || mime.contains("hvc1") ||
                        mime.contains("hev1") || mime.contains("vp09"));
                if (!mp4 && !VP9.matcher(mime).matches()) continue;
                boolean muxed = mp4 && mime.contains("mp4a");
                if (!muxed && (pass != 0 || audio == null || !matchesDuration(format, audio))) continue;
                int index = 0;
                while (index < available.size() && !better(format, available.get(index))) index++;
                if (index < 4) {
                    available.add(index, format);
                    if (available.size() > 4) available.remove(4);
                }
            }
        }
        if (available.isEmpty())
            throw new IOException("YouTube did not expose a full-size video with matching audio");
        List<StreamResolver.Candidate> streams = new ArrayList<>();
        for (JSONObject format : available) {
            String audioUrl = mime(format).contains("mp4a") ? "" : audio.optString("url");
            String variant = audioUrl.isEmpty() ? "youtube_mp4" :
                mime(format).startsWith("video/webm") ? WEBM_VP9 : "youtube_dash";
            streams.add(new StreamResolver.Candidate(format.optString("url"),
                format.optInt("width"), format.optInt("height"), format.optInt("bitrate"),
                variant, false, audioUrl));
        }
        return new YouTubeVideo(item, details, streams);
    }

    // Keep raw server messages, account details and temporary links out of history.
    private static IOException playbackError(JSONObject state) {
        String reason = state.optString("reason").toLowerCase(Locale.ROOT);
        if (reason.contains("not a bot") || reason.contains("verify") || reason.contains("traffic"))
            return new IOException("YouTube requires viewer verification for this request");
        if (reason.contains("version") || reason.contains("update your app"))
            return new IOException("YouTube does not support this player version");
        switch (state.optString("status")) {
            case "LOGIN_REQUIRED": return new IOException("YouTube requires sign-in for this recording");
            case "LIVE_STREAM_OFFLINE": return new IOException("This YouTube broadcast is offline");
            case "UNPLAYABLE": return new IOException("YouTube marked this recording unplayable");
            case "AGE_CHECK_REQUIRED": case "CONTENT_CHECK_REQUIRED":
                return new IOException("YouTube requires confirmation to play this recording");
            default: return new IOException("YouTube did not provide public playback for this request");
        }
    }

    StreamResolver.Result result(long published) {
        String title = details.optString("title", "");
        String description = details.optString("shortDescription", "");
        PostText text = PostText.fromTitleAndCaption(title, description);
        return new StreamResolver.Result(profile(details.optString("author", "")),
            account(details.optString("channelId", "")), item.id, cover(details.optJSONObject("thumbnail")),
            item.url, text, published, streams, Collections.emptyList(),
            YouTubeResolver.anonymous(), "youtube");
    }

    static String profile(String name) {
        String safe = name.trim().replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]+", "_");
        int count = safe.codePointCount(0, safe.length());
        return count > 32 ? safe.substring(0, safe.offsetByCodePoints(0, 32)) : safe;
    }

    static String account(String channel) {
        return channel.matches("UC[A-Za-z0-9_-]{20,30}") ? channel : "";
    }

    private static String cover(JSONObject thumbnail) {
        JSONArray list = thumbnail == null ? null : thumbnail.optJSONArray("thumbnails");
        if (list != null) for (int i = list.length() - 1; i >= 0; i--) {
            JSONObject entry = list.optJSONObject(i);
            String url = entry == null ? "" : entry.optString("url");
            if (url.startsWith("https://i.ytimg.com/")) return url;
        }
        return "";
    }

    private static long area(JSONObject f) { return (long) f.optInt("width") * f.optInt("height"); }

    private static boolean better(JSONObject next, JSONObject current) {
        if (area(next) != area(current)) return area(next) > area(current);
        if (next.optInt("fps") != current.optInt("fps")) return next.optInt("fps") > current.optInt("fps");
        // Keep MP4 input first when it offers the same frame rate and resolution.
        boolean webm = mime(next).startsWith("video/webm");
        if (webm != mime(current).startsWith("video/webm")) return !webm;
        return next.optInt("bitrate") > current.optInt("bitrate");
    }

    private static boolean matchesDuration(JSONObject video, JSONObject audio) {
        long v = video.optLong("approxDurationMs"), a = audio.optLong("approxDurationMs");
        return v <= 0 || a <= 0 || Math.abs(v - a) <= 1500;
    }

    private static String mime(JSONObject f) { return f.optString("mimeType").toLowerCase(Locale.ROOT); }

    private static boolean direct(JSONObject format) {
        return format != null && !format.has("drmFamilies") && !format.has("licenseInfos") &&
            !format.has("signatureCipher") && !format.has("cipher") && !format.has("targetDurationSec") &&
            streamUrl(format.optString("url"));
    }

    static boolean streamUrl(String address) {
        if (address == null || address.length() > 16384) return false;
        try {
            URI uri = URI.create(address);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && host.equals(uri.getRawAuthority()) &&
                host.endsWith(".googlevideo.com") && "/videoplayback".equals(uri.getRawPath()) &&
                uri.getRawQuery() != null && uri.getRawFragment() == null;
        } catch (IllegalArgumentException invalid) { return false; }
    }

    private static JSONObject bestAudio(JSONArray formats) {
        if (formats == null) return null;
        JSONObject best = null;
        int bestScore = -1;
        String selectedTrack = null;
        boolean ambiguous = false;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject candidate = formats.optJSONObject(i);
            if (!direct(candidate) || !mime(candidate).startsWith("audio/mp4") ||
                !mime(candidate).contains("mp4a")) continue;
            JSONObject track = candidate.optJSONObject("audioTrack");
            String id = track == null ? "" : track.optString("id");
            String name = track == null ? "" : track.optString("displayName").toLowerCase(Locale.ROOT);
            int score = name.matches(".*\\boriginal\\b.*") ? 2 :
                track != null && track.optBoolean("audioIsDefault") ? 1 : 0;
            if (score < bestScore) continue;
            if (score > bestScore) {
                bestScore = score;
                selectedTrack = id;
                ambiguous = false;
                best = null;
            }
            if (!id.equals(selectedTrack)) ambiguous = true;
            if (best == null || (candidate.optBoolean("isDrc") != best.optBoolean("isDrc") ?
                !candidate.optBoolean("isDrc") : candidate.optInt("bitrate") > best.optInt("bitrate")))
                best = candidate;
        }
        return ambiguous ? null : best;
    }
}
