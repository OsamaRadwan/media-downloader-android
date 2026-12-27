package com.codex.mediadownloader;

import java.net.URI;
import java.net.URLDecoder;
import java.util.*;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.Candidate;

/** Keep TikTok export copies out of the playback quality contest. Never rewrite a signed URL. */
final class TikTokVideoPolicy {
    static final String EXPORT="tiktok_download", MARKED="tiktok_marked";
    private static final Pattern STAMP=Pattern.compile(
        "(?:^|[/._-])(?:play[_-]?wm|wm|with[_-]?logo|water[_-]?mark(?:ed)?)(?:[/._-]|$)",Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAN=Pattern.compile(
        "(?:^|[/._-])(?:no|without)[_-]?(?:wm|water[_-]?mark|logo)(?:[/._-]|$)",Pattern.CASE_INSENSITIVE);
    private static final Pattern OFF=Pattern.compile("0+|false|none|null|off|no",Pattern.CASE_INSENSITIVE);
    private static final Pattern SIGNAL=Pattern.compile(
        "watermark(?:ed)?|iswatermark(?:ed)?|haswatermark|withwatermark|wm|playwm|logoname|download|isdownload|nowm|nowatermark");
    private static final String[] FLAGS={"hasWatermark","has_watermark","HasWatermark",
        "isWatermarked","isWatermark","is_watermark","is_watermarked","IsWatermarked","IsWatermark",
        "withWatermark","with_watermark","watermark","waterMark","watermarked","Watermark","wm","logo_name","logoName"};
    private static final int MAX=48;
    private final Map<String,String> roles=new LinkedHashMap<>();
    private int visited;
    private TikTokVideoPolicy() { }

    // A downloadAddr may be an opaque signed MP4 with no watermark flag in its
    // URL. Preserve field provenance before the normal mirror merge loses it.
    static List<Candidate> classify(JSONObject video,List<Candidate> known) {
        TikTokVideoPolicy source=new TikTokVideoPolicy();
        source.visit(video,"",0);
        List<Candidate> out=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for (Candidate c:known) {
            String role=source.roles.get(c.url);
            out.add(tag(c,role));
            seen.add(c.url);
        }
        for (Map.Entry<String,String> entry:source.roles.entrySet()) {
            String url=entry.getKey();
            if (!seen.add(url) || "www.tiktok.com".equalsIgnoreCase(URI.create(url).getHost())) continue;
            out.add(tag(new Candidate(url,video.optInt("width"),video.optInt("height"),0,"discovered"),entry.getValue()));
        }
        return out;
    }

    private void visit(Object node,String inherited,int depth) {
        if (node==null || depth>7 || ++visited>512) return;
        if (node instanceof String) {
            String url=(String)node;
            if (!PublicMediaUrls.safeUrl(url) || roles.size()>=MAX && !roles.containsKey(url)) return;
            String before=roles.get(url);
            if (before==null || MARKED.equals(inherited) || EXPORT.equals(inherited) && before.isEmpty())
                roles.put(url,inherited);
        } else if (node instanceof JSONArray) {
            JSONArray list=(JSONArray)node;
            for (int i=0;i<list.length() && visited<512;i++) visit(list.opt(i),inherited,depth+1);
        } else if (node instanceof JSONObject) {
            JSONObject obj=(JSONObject)node;
            String role=inherited;
            // A post-wide flag cannot distinguish playback from an export.
            // Honor flags scoped to individual renditions.
            if (depth>0 && marked(obj)) role=MARKED;
            for (Iterator<String> it=obj.keys();it.hasNext() && visited<512;) {
                String field=it.next();
                if (PublicMediaUrls.skip(field,PublicMediaUrls.Kind.VIDEO)) continue;
                String key=field.toLowerCase(Locale.ROOT).replace("_","").replace("-","");
                String child=role;
                if (!MARKED.equals(role)) {
                    if (key.contains("nowatermark") || key.contains("withoutwatermark") || key.contains("nowm"))
                        child="";
                    else if (key.contains("watermark") || key.contains("playwm") || key.contains("suffixlogo"))
                        child=MARKED;
                    else if (key.contains("download") || key.startsWith("export")) child=EXPORT;
                }
                visit(obj.opt(field),child,depth+1);
            }
        }
    }

    static boolean marked(JSONObject item) {
        for (String name:FLAGS) {
            Object value=item.opt(name);
            if (value instanceof Boolean || value instanceof Number || value instanceof String) {
                String text=value.toString().trim();
                // A URL under a watermark field describes an alternate file, not its siblings.
                if (text.length()<=64 && !text.contains("/") && enabled(text)) return true;
            }
        }
        return false;
    }

    static boolean markedTag(String tag) {
        for (String name:new String[]{"data-watermark","data-watermarked","data-has-watermark",
                "data-is-watermarked","data-with-watermark","data-wm"}) {
            String value=PublicData.attribute(tag,name).trim();
            if (value.equals("1") || value.equalsIgnoreCase("true") || value.equalsIgnoreCase("yes")) return true;
        }
        return false;
    }

    private static boolean enabled(String value) {
        return !value.isEmpty() && !OFF.matcher(value).matches();
    }

    static boolean reserve(String variant) { return EXPORT.equals(variant) || MARKED.equals(variant); }

    static long playbackPixels(List<Candidate> candidates) {
        Options options=new Options(candidates);
        return PublicPost.listedPixels(options.playback.isEmpty()?options.fallback:options.playback);
    }

    static final class Options {
        final List<Candidate> playback=new ArrayList<>(),fallback=new ArrayList<>();
        Options(List<Candidate> input) {
            Map<String,Candidate> distinct=new LinkedHashMap<>();
            for (Candidate c:input) {
                Candidate tagged=tag(c,null), before=distinct.get(c.url);
                if (before==null || reserve(tagged.variant) && !reserve(before.variant)) distinct.put(c.url,tagged);
            }
            for (Candidate c:distinct.values()) (reserve(c.variant)?fallback:playback).add(c);
        }
    }

    static Candidate tag(Candidate c,String field) {
        String role=reserve(c.variant)?c.variant:field;
        if (!MARKED.equals(role)) {
            String target=addressRole(c.url);
            if (MARKED.equals(target) || "clean".equals(target) || EXPORT.equals(target)) role=target;
            if (!CLEAN.matcher(c.variant).find() && STAMP.matcher(c.variant).find()) role=MARKED;
        }
        if (!reserve(role) || role.equals(c.variant)) return c;
        return new Candidate(c.url,c.width,c.height,c.bitrate,role,c.sourceSilent,c.audioUrl,c.shortSourceAudioMs);
    }

    private static String addressRole(String url) {
        try {
            URI uri=URI.create(url);
            String path=uri.getPath();
            boolean clean=CLEAN.matcher(path).find();
            if (!clean && STAMP.matcher(path).find()) return MARKED;
            boolean download=path.toLowerCase(Locale.ROOT).contains("/download/");
            String query=uri.getRawQuery();
            if (query!=null) for (String pair:query.split("&",129)) {
                int split=pair.indexOf('=');
                if (split<=0) continue;
                String key=pair.substring(0,split);
                if (key.indexOf('%')>=0) key=URLDecoder.decode(key,"UTF-8");
                key=key.toLowerCase(Locale.ROOT).replace("_","").replace("-","");
                if (!SIGNAL.matcher(key).matches()) continue;
                String val=URLDecoder.decode(pair.substring(split+1),"UTF-8");
                if (val.isEmpty()) continue;
                if (key.endsWith("download")) download|=enabled(val);
                else if (key.startsWith("no")) clean|=enabled(val);
                else if (enabled(val)) return MARKED;
                else clean=true;
            }
            return clean?"clean":download?EXPORT:"";
        } catch (Exception malformed) { return ""; }
    }
}
