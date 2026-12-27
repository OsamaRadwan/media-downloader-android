package com.codex.mediadownloader;

import java.net.URI;
import java.net.URLDecoder;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Full-file request metadata for players with a declared asset and timeline.
 * A request and an active element must independently name the same asset. No URL is reconstructed. */
final class PageRenditions {
    private PageRenditions() { }

    // For a responsive image with no asset label require the *same* HTTPS file, aspect
    // and every non-size query field, including any crop, identity and signature. Add only
    // URLs that the page actually requested. Never manufacture a higher-resolution address.
    static void responsive(PageTarget target,List<String> requests,JSONArray sources) throws Exception {
        if (sources.length()==0 || sources.length()>=32) return;
        Map<String,int[]> live=new HashMap<>();
        Set<String> known=new HashSet<>();
        for (int i=0;i<sources.length();i++) {
            String address=sources.getJSONObject(i).optString("url");
            if (!known.add(address) || !target.permits(address,false)) continue;
            int[] dimensions=new int[2];
            String key=imageKey(address,dimensions);
            if (key!=null) live.put(key,dimensions);
        }
        if (live.isEmpty()) return;
        for (String url:requests) {
            if (sources.length()>=32) break;
            if (!known.add(url) || !target.permits(url,false)) continue;
            int[] dimensions=new int[2];
            String key=imageKey(url,dimensions);
            int[] base=key==null?null:live.get(key);
            if (base==null || dimensions[0]<=base[0] || dimensions[1]<=base[1] ||
                (long)base[0]*dimensions[1]!=(long)base[1]*dimensions[0]) continue;
            sources.put(new JSONObject().put("url",url).put("role","responsive")
                .put("w",dimensions[0]).put("h",dimensions[1]));
        }
    }

    private static String imageKey(String address,int[] size) {
        URI uri=URI.create(address);
        String query=uri.getRawQuery();
        if (query==null || query.length()>4096 || !uri.getRawPath().matches("(?i).+\\.(png|jpe?g|webp|avif)") ||
            fields(address).isEmpty()) return null;
        StringBuilder key=new StringBuilder(address.substring(0,address.indexOf('?')));
        for (String pair:query.split("&",-1)) {
            int at=pair.indexOf('=');
            if (at<1) return null;
            String field=pair.substring(0,at);
            if (!field.matches("[A-Za-z0-9_-]+")) return null;
            key.append('&').append(field).append('=');
            if (field.matches("w|width|h|height")) {
                int dimension=field.startsWith("w")?0:1;
                if (size[dimension]!=0) return null;
                size[dimension]=number(pair.substring(at+1),32768);
                if (size[dimension]==0) return null;
            } else key.append(pair.substring(at+1));
        }
        return size[0]>0&&size[1]>0?key.toString():null;
    }

    static void bind(PageTarget target, String asset, String timeline, boolean video,
                     List<String> requests, JSONArray sources, JSONArray audio) throws Exception {
        if (requests.isEmpty() || asset.isEmpty() || video && timeline.isEmpty()) return;
        for (String address:requests) {
            if (sources.length()+audio.length()>=40) return;
            if (!address.contains("asset_id=") || !target.permits(address,video)) continue;
            Map<String,String> values=fields(address);
            if (!asset.equals(values.get("asset_id")) ||
                    video && !timeline.equals(values.get("timeline_id"))) continue;
            String type=values.get("track_type");
            if (video ? !("video".equals(type)||"audio".equals(type)||"muxed".equals(type))
                    : !"image".equals(type)) continue;
            String path=URI.create(address).getPath().toLowerCase(Locale.ROOT);
            boolean sound="audio".equals(type);
            if (video && !completeFormat(path,values,sound)) continue;
            int width=number(values.get("width"),32768),height=number(values.get("height"),32768);
            if (!sound && (width==0 || height==0)) continue;
            JSONObject entry=new JSONObject().put("url",address).put("w",width).put("h",height)
                .put("key",asset).put("clock",timeline).put("role",type)
                .put("rate",number(values.get("bitrate"),Integer.MAX_VALUE));
            (sound?audio:sources).put(entry);
        }
    }

    // A player may request a typed, extensionless file. A stream label on its
    // own never qualifies. Identity and an exact timeline have already matched.
    private static boolean completeFormat(String path,Map<String,String> values,boolean sound) {
        String name=path.substring(path.lastIndexOf('/')+1);
        String format=values.get("mime");
        if (values.containsKey("mime_type")) {
            if (format!=null) return false;
            format=values.get("mime_type");
        }
        if (format!=null && !format.matches(sound?"(?i)audio[/_](?:mp4|webm|m4a)":"(?i)video[/_](?:mp4|webm|quicktime)"))
            return false;
        if (name.indexOf('.')<0) return !name.isEmpty() && format!=null;
        return sound ? name.matches(".+\\.(?:mp4|m4a|webm)$") : name.matches(".+\\.(?:mp4|webm|mov)$");
    }

    private static Map<String,String> fields(String address) {
        try {
            String query=URI.create(address).getRawQuery();
            if (query==null || query.length()>8192) return Collections.emptyMap();
            String[] entries=query.split("&",65);
            if (entries.length>64) return Collections.emptyMap();
            Map<String,String> result=new HashMap<>();
            for (String pair:entries) {
                int i=pair.indexOf('=');
                if (i<1) continue;
                String key=URLDecoder.decode(pair.substring(0,i),"UTF-8").toLowerCase(Locale.ROOT);
                if (key.matches(".*(?:range|fragment|segment|chunk).*|offset|(?:byte)?(?:start|end)|part|index|sq") ||
                    result.put(key,URLDecoder.decode(pair.substring(i+1),"UTF-8"))!=null)
                    return Collections.emptyMap();
            }
            return result;
        } catch (Exception malformed) { return Collections.emptyMap(); }
    }

    private static int number(String value,int maximum) {
        if(value==null || !value.matches("[1-9][0-9]{0,9}")) return 0;
        long n=Long.parseLong(value);
        return n>maximum?0:(int)n;
    }
}
