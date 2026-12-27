package com.codex.mediadownloader;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Per-render observations, discarded before transfer. A request is never proof of ownership. */
final class PageLoad {
    private static final int LIMIT=160;
    private static final long FIRST_MS=2400, QUIET_MS=1050;
    private static final Pattern UI_FILE=Pattern.compile(
        "(?i).+\\.(?:js|mjs|css|map|woff2?|otf|ttf|eot|ico|svg|wasm|html?)$");
    private static final Pattern PART=Pattern.compile(
        "(?i)(?:^|&)(?:range|byte(?:start|end)|segment|fragment|chunk|part|sq)=");
    private static final Pattern MIME=Pattern.compile(
        "(?i)(?:^|&)(?:mime|mime_type|content-type)=(audio|video|image)(?:%2f|/|_)");
    private final PageTarget target;
    private final LinkedHashMap<String,Boolean> urls=new LinkedHashMap<>();
    private List<String> snapshot=Collections.emptyList();
    private boolean dirty, ready, settled, player, interactive, timed, metadata;
    private long first=-1, last=-1;
    private int video,audio,images,manifests,segments,finished,requested,loadedVideos,loadedAudio,players;
    private enum Type { VIDEO, AUDIO, IMAGE, MANIFEST, PART, OTHER }

    PageLoad(PageTarget target) { this.target=target; }

    // The callback already validated scheme and host. Keep browser chrome and site
    // resources out of the media budget even on pages with hundreds of JS bundles.
    static boolean useful(String address) {
        if (address==null || address.isEmpty() || address.length()>8192) return false;
        int q=address.indexOf('?');
        String path=q<0?address:address.substring(0,q);
        return !UI_FILE.matcher(path).matches() && !path.contains("/rsrc.php/") &&
            !path.startsWith("https://static.cdninstagram.com/") &&
            !path.startsWith("https://static.xx.fbcdn.net/");
    }

    private static Type kind(URI uri,String tag) {
        String path=uri.getRawPath().toLowerCase(Locale.ROOT);
        String query=uri.getRawQuery();
        if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return Type.MANIFEST;
        if (path.endsWith(".m4s") || path.endsWith(".ts") || query!=null && PART.matcher(query).find())
            return Type.PART;
        if (query!=null) {
            java.util.regex.Matcher m=MIME.matcher(query);
            if (m.find()) return Type.valueOf(m.group(1).toUpperCase(Locale.ROOT));
        }
        if (path.endsWith(".m4a") || path.endsWith(".aac") || path.endsWith(".mp3") ||
            "audio".equals(tag) || query!=null && query.contains("track_type=audio")) return Type.AUDIO;
        if (path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".webm") ||
            "video".equals(tag) || query!=null && (query.contains("track_type=video") ||
            query.contains("track_type=muxed"))) return Type.VIDEO;
        if ("img".equals(tag) || path.endsWith(".jpg") || path.endsWith(".jpeg") ||
            path.endsWith(".png") || path.endsWith(".avif") || path.endsWith(".webp") ||
            query!=null && query.contains("track_type=image")) return Type.IMAGE;
        return Type.OTHER;
    }

    private void note(String url,String initiator,boolean ended,long now) {
        if (!useful(url) || !PageProfile.allowed(target.profile.resourceHosts,url)) return;
        URI uri=URI.create(url);
        Type type=kind(uri,initiator);
        boolean part=type==Type.PART;
        // A range can identify a player via provider metadata. Never use
        // it directly as a full file. Manifests likewise remain observations.
        if ((type==Type.OTHER && !url.contains("asset_id=") && !url.contains("efg=")) ||
            (!part && type!=Type.MANIFEST && !target.permits(url,false) && !target.permits(url,true))) return;
        Boolean prior=urls.get(url);
        if (prior!=null && (!ended || prior)) return;
        if (prior==null) {
            if (urls.size()==LIMIT) {
                // Do not let continuous playback fragments evict useful file evidence.
                if (part) return;
                String remove=null;
                for (String key:urls.keySet()) {
                    if (kind(URI.create(key),"")==Type.PART) { remove=key; break; }
                }
                urls.remove(remove==null?urls.keySet().iterator().next():remove);
            }
            dirty=true;
            requested++;
            switch(type) {
                case VIDEO: video++; break;
                case AUDIO: audio++; break;
                case IMAGE: images++; break;
                case MANIFEST: manifests++; break;
                case PART: segments++; break;
                default: break;
            }
        }
        urls.put(url,ended);
        if (ended) {
            finished++;
            if(type==Type.VIDEO) loadedVideos++;
            if(type==Type.AUDIO) loadedAudio++;
        }
        if (!part) last=now;
    }

    // Network starts come from WebViewClient. Response-end observations come from
    // Resource Timing on the exact page. Neither list includes a response body.
    void sample(JSONObject frame,JSONArray starts,long now) throws Exception {
        for (int i=0;i<starts.length();i++) note(starts.getString(i),"",false,now);
        JSONObject load=(JSONObject)frame.remove("load");
        if (load==null) throw BrowserPost.invalid();
        JSONArray entries=load.getJSONArray("entries");
        if (entries.length()>48) throw BrowserPost.invalid();
        for (int i=0;i<entries.length();i++) {
            JSONArray item=entries.getJSONArray(i);
            note(item.getString(0),item.getString(1),true,now);
        }
        ready=load.optBoolean("ready");
        interactive=load.optBoolean("interactive");
        timed=load.optBoolean("timed");
        metadata|=load.optBoolean("metadata");
        players=Math.max(players,load.optInt("players"));
        player|=frame.optBoolean("playerReady");
        if (!ready) { first=-1; settled=false; return; }
        if (first<0) first=now;
        // Keep sampling while late renditions appear. Busy players can continue
        // buffering forever, so segments never extend the wait for a complete file.
        settled=now-first>=FIRST_MS && (last<0 || now-last>=QUIET_MS) && !load.optBoolean("more");
    }

    List<String> observed() {
        if (dirty) {
            snapshot=Collections.unmodifiableList(new ArrayList<>(urls.keySet()));
            dirty=false;
        }
        return snapshot;
    }

    boolean settled() { return settled; }
    boolean ready() { return ready; }
    String timing(long start) {
        return " loaded="+ready+" loadMs="+(first<0?-1:Math.max(0,first-start))+" settled="+settled;
    }
    String summary() {
        return "mediaRequests="+requested+" responseEnds="+finished+
            " video="+video+" audio="+audio+" images="+images+" manifests="+manifests+
            " parts="+segments+" videoEnds="+loadedVideos+" audioEnds="+loadedAudio+
            " players="+players+" playerReady="+player+" metadata="+metadata+
            " doc="+(ready?"complete":interactive?"interactive":"loading")+" timed="+timed;
    }
    void clear() { urls.clear(); snapshot=Collections.emptyList(); dirty=false; }
}
