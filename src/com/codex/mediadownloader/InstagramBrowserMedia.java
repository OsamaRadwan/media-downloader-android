package com.codex.mediadownloader;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/** Validates media requests from one anonymous, exact-post browser page. */
final class InstagramBrowserMedia {
    static final class Track {
        final String url, assetId, tag;
        final int bitrate;
        final boolean audio;

        Track(String url, String assetId, String tag, int bitrate, boolean audio) {
            this.url = url;
            this.assetId = assetId;
            this.tag = tag;
            this.bitrate = bitrate;
            this.audio = audio;
        }
    }

    private InstagramBrowserMedia() { }

    static Track track(String requestUrl) {
        try {
            if (!PublicMediaUrls.safeUrl(requestUrl)) return null;
            URI uri = new URI(requestUrl);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!host.endsWith(".fbcdn.net") && !host.endsWith(".cdninstagram.com")) return null;
            if (!uri.getPath().toLowerCase(Locale.ROOT).endsWith(".mp4")) return null;
            String metadata = query(uri.getRawQuery(), "efg");
            if (metadata.isEmpty()) return null;
            JSONObject data = new JSONObject(new String(Base64.getDecoder().decode(metadata),
                StandardCharsets.UTF_8));
            String asset = data.optString("xpv_asset_id", "");
            if (!asset.matches("[0-9]{5,24}")) return null;
            String tag = data.optString("vencode_tag", "").toLowerCase(Locale.ROOT);
            if (!tag.contains("dash") || tag.length() > 160) return null;
            boolean audio = tag.matches(".*(?:^|[_-])audio(?:[_-]|$).*");
            int bitrate = Math.max(0, Math.min(100_000_000, data.optInt("bitrate", 0)));
            String full = stripByteRange(requestUrl);
            return PublicMediaUrls.safeUrl(full) ? new Track(full, asset, tag, bitrate, audio) : null;
        } catch (Exception invalid) { return null; }
    }

    private static String query(String raw, String name) throws Exception {
        if (raw == null) return "";
        for (String part : raw.split("&", 80)) {
            int equals = part.indexOf('=');
            if (equals > 0 && name.equals(part.substring(0, equals)))
                return URLDecoder.decode(part.substring(equals + 1).replace("+", "%2B"), "UTF-8");
        }
        return "";
    }

    static String stripByteRange(String url) {
        int question = url.indexOf('?');
        if (question < 0) return url;
        StringBuilder full = new StringBuilder(url.substring(0, question));
        int kept = 0;
        for (String part : url.substring(question + 1).split("&", -1)) {
            if (part.isEmpty() || part.startsWith("bytestart=") || part.startsWith("byteend="))
                continue;
            full.append(kept++ == 0 ? '?' : '&').append(part);
        }
        return full.toString();
    }

    static List<StreamResolver.Candidate> candidates(String expectedPath, String observedPath,
            int visibleVideos, int observedWidth, int observedHeight, List<Track> requests)
            throws Exception {
        if (!samePost(expectedPath, observedPath) || visibleVideos != 1 ||
            observedWidth < 1 || observedHeight < 1 ||
            observedWidth > 16384 || observedHeight > 16384)
            throw new Exception("Instagram browser did not verify the exact single video");
        Set<String> assets = new LinkedHashSet<>();
        Map<String, Track> videos = new LinkedHashMap<>();
        Map<String, Track> audios = new LinkedHashMap<>();
        for (Track track : requests) {
            if (track == null) continue;
            assets.add(track.assetId);
            if (assets.size() > 1) throw new Exception("Instagram browser loaded multiple media assets");
            (track.audio ? audios : videos).put(track.url, track);
            if (videos.size() > 16 || audios.size() > 8)
                throw new Exception("Instagram browser exposed too many media tracks");
        }
        if (videos.isEmpty() || audios.isEmpty())
            throw new Exception("Instagram browser exposed no paired public video and audio");
        Track audio = null;
        for (Track track : audios.values())
            if (audio == null || track.bitrate > audio.bitrate) audio = track;
        List<Track> ranked = new ArrayList<>(videos.values());
        ranked.sort(Comparator.comparingInt((Track track) -> track.bitrate).reversed());
        List<StreamResolver.Candidate> result = new ArrayList<>();
        for (Track video : ranked) result.add(new StreamResolver.Candidate(video.url,
            0, 0, video.bitrate, "instagram-browser-dash", false, audio.url));
        return result;
    }

    static List<StreamResolver.Candidate> merge(List<StreamResolver.Candidate> browser,
            List<StreamResolver.Candidate> staticPage) {
        Map<String, StreamResolver.Candidate> byUrl = new LinkedHashMap<>();
        for (StreamResolver.Candidate candidate : browser)
            if (candidate != null && byUrl.size() < 64) byUrl.putIfAbsent(candidate.url, candidate);
        for (StreamResolver.Candidate candidate : staticPage) {
            if (candidate == null || byUrl.size() >= 64) continue;
            StreamResolver.Candidate previous = byUrl.get(candidate.url);
            if (previous == null || previous.audioUrl.isEmpty() && !candidate.audioUrl.isEmpty())
                byUrl.put(candidate.url, candidate);
        }
        return new ArrayList<>(byUrl.values());
    }

    private static boolean samePost(String expected, String observed) {
        if (expected == null || observed == null ||
            !expected.matches("/(p|reel|tv)/[A-Za-z0-9_-]{5,20}/?") ||
            !observed.matches("/(p|reel|tv)/[A-Za-z0-9_-]{5,20}/?")) return false;
        String[] first = expected.split("/");
        String[] second = observed.split("/");
        return first.length >= 3 && second.length >= 3 && first[2].equals(second[2]);
    }
}
