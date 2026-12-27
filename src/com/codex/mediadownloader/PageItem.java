package com.codex.mediadownloader;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** One item, scoped to one verified active slide. Transport URLs never enter a row or diagnostic. */
final class PageItem {
    final int position;
    final String child, identity;
    final boolean video;
    private final PageTarget target;
    private final String asset,timeline;
    private final boolean silent;
    final List<Candidate> streams = new ArrayList<>();
    final Map<String,int[]> pictures = new LinkedHashMap<>();
    final Set<String> assets = new LinkedHashSet<>();
    private int width, height;

    PageItem(PageTarget target, JSONObject frame, List<String> requests) throws Exception {
        this.target=target;
        position = frame.getInt("position");
        child = frame.optString("id");
        video = frame.getBoolean("video");
        if (position < 1 || position > 100 || !target.supports(video) ||
            !child.matches("[A-Za-z0-9_.:-]{0,160}")) throw BrowserPost.invalid();
        asset = frame.optString("asset"); timeline = frame.optString("timeline");
        if (asset.length() > 160 || timeline.length() > 160) throw BrowserPost.invalid();
        silent = frame.optBoolean("sourceSilent") && !"youtube".equals(target.profile.platform);
        boolean paired = "instagram".equals(target.profile.platform) || "facebook".equals(target.profile.platform)
            || "youtube".equals(target.profile.platform) || PublicSource.supportsPairedTracks(target.profile.platform)
            || target.post == null;
        String audio = "";
        JSONArray tracks = frame.getJSONArray("tracks");
        JSONArray sources = frame.getJSONArray("sources");
        if (tracks.length() + sources.length() > 40) throw BrowserPost.invalid();
        if ((!video || !asset.isEmpty()) && !requests.isEmpty()) {
            sources=copy(sources); tracks=copy(tracks);
            if (!video) PageRenditions.responsive(target,requests,sources);
            PageRenditions.bind(target,asset,timeline,video,requests,sources,tracks);
        }
        if (video && paired && !silent && !asset.isEmpty() && !timeline.isEmpty()) {
            int rate = -1;
            for (int i=0;i<tracks.length();i++) {
                JSONObject track=tracks.getJSONObject(i);
                String url=track.getString("url");
                if (asset.equals(track.optString("key")) && timeline.equals(track.optString("clock")) &&
                    target.permits(url,true) && track.optInt("rate")>rate) {
                    audio=url; rate=track.optInt("rate");
                }
            }
        }
        int pictureW = dimension(frame,"width"), pictureH = dimension(frame,"height");
        Set<String> bound = new HashSet<>();
        for (int i=0;i<sources.length();i++) {
            JSONObject source = sources.getJSONObject(i);
            String url = source.getString("url"), role = source.optString("role");
            if (video && "instagram".equals(target.profile.platform) && url.contains("efg=")) {
                // A partial request may identify the player, but must never be a direct candidate.
                InstagramBrowserMedia.Track track=InstagramBrowserMedia.track(url);
                if (track!=null && !track.audio && target.permits(track.url,true)) bound.add(track.url);
            }
            if (!target.permits(url, video)) continue;
            String mime = source.optString("mime").toLowerCase(Locale.ROOT);
            int w = dimension(source,"w"), h = dimension(source,"h");
            if (video) {
                String path = URI.create(url).getPath().toLowerCase(Locale.ROOT);
                if (path.matches(".*\\.(?:aac|mp3|m4a|wav)$") || mime.startsWith("audio/") ||
                    mime.contains("mpegurl") || mime.contains("dash+xml")) continue;
                if ("rednote".equals(target.profile.platform) && !"original".equals(role) &&
                    !RedNoteVideoPolicy.cleanStream(-1,url)) continue;
                String pairedUrl = asset.equals(source.optString("key")) && timeline.equals(source.optString("clock"))
                    ? audio : "";
                if (url.equals(pairedUrl) || "video".equals(role) && pairedUrl.isEmpty() && !silent) continue;
                if (!"video".equals(role) && !source.optBoolean("separate")) pairedUrl = "";
                String variant = "rednote".equals(target.profile.platform) && "original".equals(role) ?
                    "origin" : pairedUrl.isEmpty() ? "browser" : "browser-dash";
                if ("tiktok".equals(target.profile.platform) && source.optBoolean("marked"))
                    variant=TikTokVideoPolicy.MARKED;
                if (w <= 0 && h <= 0 && sources.length()==1) { w=pictureW; h=pictureH; }
                add(new Candidate(url,w,h,Math.max(0,source.optInt("rate")),variant,silent,pairedUrl));
                bound.add(InstagramBrowserMedia.stripByteRange(url));
            } else {
                if (mime.startsWith("video/") || mime.startsWith("audio/")) continue;
                if (w > 0 && h == 0 && pictureW>0 && pictureH>0)
                    h = (int)Math.round((double)w*pictureH/pictureW);
                if (h>32768 || w>0 && h>0 && !PhotoQuality.matchesAspect(w,h,pictureW,pictureH)) continue;
                addPicture(url,w,h);
            }
        }
        if (video && paired) {
            String manifest = frame.optString("mpd");
            if (!manifest.isEmpty() && manifest.length()<=98304 &&
                    manifest.indexOf("<Period")==manifest.lastIndexOf("<Period")) {
                for (InstagramDashManifest.Rendition track : InstagramDashManifest.parse(manifest,silent,
                        u->target.permits(u,true)?u:"")) {
                    if (!target.permits(track.videoUrl,true) ||
                        !track.audioUrl.isEmpty()&&!target.permits(track.audioUrl,true)) continue;
                    add(new Candidate(track.videoUrl,track.width,track.height,track.bitrate,"browser-dash",silent,track.audioUrl));
                }
            }
            if ("instagram".equals(target.profile.platform) && !target.story) {
                // Only a video URL from this exact player or its declared asset can bind an observed track.
                List<InstagramBrowserMedia.Track> seen = new ArrayList<>();
                Set<String> playerIds = new HashSet<>();
                if (asset.matches("[0-9]{5,24}")) playerIds.add(asset);
                for (String address : requests) {
                    InstagramBrowserMedia.Track track = InstagramBrowserMedia.track(address);
                    if (track==null || !target.permits(track.url,true)) continue;
                    if (bound.contains(track.url)) playerIds.add(track.assetId);
                    seen.add(track);
                }
                if (playerIds.size()>1) throw BrowserPost.invalid();
                seen.removeIf(t->!playerIds.contains(t.assetId));
                if (!seen.isEmpty() && pictureW>0 && pictureH>0) {
                    String path=URI.create(target.page).getPath();
                    List<Candidate> pairedTracks=Collections.emptyList();
                    try { pairedTracks=InstagramBrowserMedia.candidates(path,URI.create(frame.getString("url")).getPath(),
                        1,pictureW,pictureH,seen); }
                    catch (Exception stillLoading) { /* A later sample may supply the matching audio. */ }
                    for (Candidate c : pairedTracks) add(c);
                }
            }
        }
        identity = !child.isEmpty() ? child : assets.isEmpty() ? "" : stableIdentity(assets.iterator().next());
    }

    private String stableIdentity(String address) {
        URI uri=URI.create(address);
        String key="bluesky".equals(target.profile.platform) ? BlueskyBlob.identity(uri) : uri.getRawPath();
        return UUID.nameUUIDFromBytes((position+"|"+key).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static int dimension(JSONObject object, String key) {
        int n = object.optInt(key,0);
        return n<0||n>32768?0:n;
    }

    private static JSONArray copy(JSONArray source) throws Exception {
        JSONArray result=new JSONArray();
        for (int i=0;i<source.length();i++) result.put(source.get(i));
        return result;
    }

    boolean ready() { return video ? !streams.isEmpty() : !pictures.isEmpty(); }

    boolean sameActiveMedia(PageItem prior) {
        return prior!=null && position==prior.position && video==prior.video && silent==prior.silent &&
            child.equals(prior.child) && asset.equals(prior.asset) && timeline.equals(prior.timeline) &&
            (!child.isEmpty() || !asset.isEmpty() && (!video || !timeline.isEmpty()) ||
                !Collections.disjoint(assets,prior.assets));
    }

    void include(PageItem prior) throws Exception {
        if (video) {
            for (Candidate c:prior.streams) add(c);
        } else {
            for (Map.Entry<String,int[]> picture:prior.pictures.entrySet()) {
                int[] size=picture.getValue();
                if (PhotoQuality.matchesAspect(size[0],size[1],width,height))
                    addPicture(picture.getKey(),size[0],size[1]);
            }
        }
    }

    private void addPicture(String url, int w, int h) throws Exception {
        if (pictures.size() >= 32 && !pictures.containsKey(url)) throw BrowserPost.invalid();
        int[] old = pictures.get(url);
        if (old==null || (long)w*h > (long)old[0]*old[1]) pictures.put(url,new int[]{w,h});
        assets.add(url);
        if ((long)w*h > (long)width*height) { width=w; height=h; }
    }

    private void add(Candidate c) throws Exception {
        for (int i=0;i<streams.size();i++) {
            Candidate old=streams.get(i);
            if (!old.url.equals(c.url)) continue;
            if (!old.audioUrl.isEmpty() && !c.audioUrl.isEmpty() && !old.audioUrl.equals(c.audioUrl))
                throw BrowserPost.invalid();
            boolean improves=old.audioUrl.isEmpty() && !c.audioUrl.isEmpty() ||
                old.audioUrl.equals(c.audioUrl) && (long)c.width*c.height > (long)old.width*old.height;
            Candidate best=improves?c:old;
            // currentSrc and a marked source element can identify the same URL.
            if ("tiktok".equals(target.profile.platform) && (TikTokVideoPolicy.MARKED.equals(old.variant) ||
                TikTokVideoPolicy.MARKED.equals(c.variant))) best=TikTokVideoPolicy.tag(best,TikTokVideoPolicy.MARKED);
            if (best!=old) streams.set(i,best);
            return;
        }
        if (streams.size() >= 32) throw BrowserPost.invalid();
        assets.add(c.url); streams.add(c);
    }

    void merge(AlbumItem part) throws Exception {
        if (part.index != position || (part.video != null) != video ||
                !child.isEmpty() && !part.sourceId.isEmpty() && !child.equals(part.sourceId))
            throw BrowserPost.invalid();
        if (part.video != null) {
            for (Candidate c:part.video)
                if (target.permits(c.url,true) && (c.audioUrl.isEmpty() || target.permits(c.audioUrl,true))) add(c);
        } else {
            if (width>0 && part.photo.width>0 && !PhotoQuality.matchesAspect(width,height,part.photo.width,part.photo.height))
                throw BrowserPost.invalid();
            for (String u:part.photo.urls)
                if (target.permits(u,false)) addPicture(u,part.photo.width,part.photo.height);
        }
    }

    String fingerprint() {
        StringBuilder out=new StringBuilder(position+":"+child+":"+video+":"+width+":"+height);
        for (String url:pictures.keySet()) out.append('|').append(url);
        for (Candidate c:streams)
            out.append('|').append(c.url).append('|').append(c.audioUrl).append('|').append(c.width).append('x').append(c.height);
        return out.toString();
    }

    AlbumItem build() throws Exception {
        if (!ready()) throw BrowserPost.invalid();
        if (video) {
            streams.sort((a,b)->{
                int pixels=Long.compare((long)b.width*b.height,(long)a.width*a.height);
                return pixels!=0 ? pixels : Integer.compare(b.bitrate,a.bitrate);
            });
            return AlbumItem.video(position,streams,identity);
        }
        List<String> urls=new ArrayList<>(pictures.keySet());
        urls.sort((a,b)->{
            int[] l=pictures.get(a), r=pictures.get(b);
            return Long.compare((long)r[0]*r[1],(long)l[0]*l[1]);
        });
        return AlbumItem.photo(new PhotoCandidate(position,width,height,urls,identity),identity);
    }
}
