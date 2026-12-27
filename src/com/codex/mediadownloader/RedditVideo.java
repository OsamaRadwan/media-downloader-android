package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import static com.codex.mediadownloader.StreamResolver.Candidate;

/** Reddit's DASH and CMAF variants use relative track names, including extensionless legacy tracks. */
final class RedditVideo {
    private RedditVideo() { }

    static String identity(String address) {
        URI uri = PublicLink.https(address, 4096);
        if (uri == null || !"v.redd.it".equalsIgnoreCase(uri.getHost()) || uri.getRawFragment() != null) return "";
        String path = uri.getRawPath();
        if (!path.matches("/[A-Za-z0-9_-]{6,40}(?:/[A-Za-z0-9_.-]{1,100})?/?")) return "";
        return path.split("/")[1];
    }

    static List<Candidate> tracks(String id, String manifest, boolean allowSilent) {
        String base = "https://v.redd.it/" + id + "/";
        List<InstagramDashManifest.Rendition> renditions = InstagramDashManifest.parse(
            manifest, allowSilent, raw -> {
                if (raw.isEmpty() || raw.contains("..") || raw.length() > 4096) return "";
                try {
                    String url = URI.create(base).resolve(raw).toString();
                    if (!id.equals(identity(url)) || !url.startsWith(base) ||
                        !URI.create(url).getRawPath().matches("/[A-Za-z0-9_-]+/[A-Za-z0-9_-]+(?:\\.mp4|\\.m4a)?")) return "";
                    return url;
                } catch (IllegalArgumentException invalid) { return ""; }
            });
        List<Candidate> options = new ArrayList<>();
        for (InstagramDashManifest.Rendition r : renditions) {
            if (r.videoUrl.equals(r.audioUrl)) continue;
            options.add(new Candidate(r.videoUrl, r.width, r.height, r.bitrate, "reddit-dash",
                r.audioUrl.isEmpty(), r.audioUrl));
        }
        return options;
    }

    static void add(PublicPost post, PublicRequest client, String sourceId, String selected,
                    String fallback, int width, int height, Boolean audio) throws Exception {
        String id = identity(selected);
        String other = identity(fallback);
        if (id.isEmpty() || !other.isEmpty() && !id.equals(other))
            throw new IOException("The video addresses do not identify one Reddit clip");
        List<Candidate> options;
        String mpd = "https://v.redd.it/" + id + "/DASHPlaylist.mpd";
        try {
            options = tracks(id, client.document(mpd), !Boolean.TRUE.equals(audio));
        } catch (IOException unavailable) {
            if (Thread.currentThread().isInterrupted() || !Boolean.FALSE.equals(audio)) throw unavailable;
            options = new ArrayList<>();
        }
        // A Reddit fallback URL often omits sound. Only use it for an explicitly silent source.
        if (options.isEmpty() && Boolean.FALSE.equals(audio) && id.equals(other) &&
            URI.create(fallback).getRawPath().matches("/[A-Za-z0-9_-]+/[A-Za-z0-9_-]+(?:\\.mp4)?"))
            post.addVideo(options, fallback, width, height, 0, true);
        if (options.isEmpty()) throw new IOException("Reddit did not supply complete video and audio tracks");
        post.video(sourceId, options);
    }
}
