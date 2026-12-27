package com.codex.mediadownloader;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.Candidate;

/** Test source provenance before network requests, including opaque addresses and fallback paths. */
public final class TikTokVideoPolicyTest {
    private static final String CDN="https://v16.tiktokcdn.com/assets/";
    private static final String PLAY=CDN+"abc.mp4?foo=123", EXPORT=CDN+"opaque.mp4?sig=unchanged";
    private static int checks;
    private static void check(boolean ok,String msg) {
        if(!ok) throw new AssertionError(msg);
        checks++;
    }
    private static Candidate candidate(String url,int width,String variant) {
        return new Candidate(url,width,720,123,variant,false,"",470);
    }
    private static TikTokVideoPolicy.Options choices(JSONObject video) {
        return new TikTokVideoPolicy.Options(StreamResolver.videoCandidates(video));
    }

    // Desktop, mobile and the player can list the same URL in a different order.
    private static int verifyOrder(List<Candidate> input,int next) {
        if (next<input.size()) {
            int count=0;
            for (int i=next;i<input.size();i++) {
                Collections.swap(input,next,i);
                count+=verifyOrder(input,next+1);
                Collections.swap(input,next,i);
            }
            return count;
        }
        VideoStreamProbe.Plan plan=VideoStreamProbe.plan(input,"tiktok","https://www.tiktok.com/",url->{
            if (!url.toString().startsWith(PLAY)) throw new AssertionError("reserved file probed");
            throw new java.io.IOException("range refused");
        });
        if (plan.choices.size()!=4 || !PLAY.equals(plan.choices.get(0).candidate.url) ||
            !plan.choices.get(1).candidate.url.equals(PLAY+"&small=1") ||
            !TikTokVideoPolicy.reserve(plan.choices.get(2).candidate.variant) ||
            !TikTokVideoPolicy.reserve(plan.choices.get(3).candidate.variant))
            throw new AssertionError("listing order changed priority or lost a marker");
        if (plan.betterAfter(1,"default",960,720,120) || plan.choices.size()!=2)
            throw new AssertionError("second playback did not retire both exports");
        return 1;
    }
    public static void main(String[] args) throws Exception {
        JSONObject v=new JSONObject().put("width",720).put("height",1280)
            .put("downloadAddr",EXPORT).put("playAddr",PLAY)
            .put("cover",CDN+"cover.jpg").put("hasWatermark",true);
        TikTokVideoPolicy.Options standard=choices(v);
        check(standard.playback.size()==1 && standard.playback.get(0).url.equals(PLAY),"explicit player");
        check(standard.fallback.size()==1 && standard.fallback.get(0).url.equals(EXPORT),"opaque export");
        for(String key:new String[]{"download_addr","downloadUrl","exportVideo","with_watermark","downloadSuffixLogoAddr"}) {
            JSONObject a=new JSONObject().put("urlList",new JSONArray().put(EXPORT));
            TikTokVideoPolicy.Options nested=choices(new JSONObject().put("future",new JSONObject().put(key,a))
                .put("renamedPlayback",PLAY));
            check(nested.playback.size()==1 && nested.fallback.size()==1 && nested.playback.get(0).url.equals(PLAY),key);
        }
        for(String url:Arrays.asList(CDN+"playwm/x.mp4",CDN+"watermarked.mp4",PLAY+"&wm=1",
            PLAY+"&is_watermark=true",PLAY+"&watermark=1",PLAY+"&logo_name=tiktok_m",
            PLAY+"&watermark=0&watermark=1",PLAY+"&%77m=1",PLAY+"&is_download=true",
            PLAY+"&playwm=1",PLAY+"&watermarked=1")) {
            Candidate c=TikTokVideoPolicy.tag(candidate(url,4000,"browser"),null);
            check(TikTokVideoPolicy.reserve(c.variant)&&c.url.equals(url)&&c.shortSourceAudioMs==470,"export marker "+url);
        }
        for(String url:Arrays.asList(PLAY+"&wm=0",PLAY+"&is_watermark=false",PLAY+"&watermark=none",
            PLAY+"&logo_name=none",CDN+"no_watermark/file.mp4",PLAY+"&sig=a%26watermark%3D1"))
            check(!TikTokVideoPolicy.reserve(TikTokVideoPolicy.tag(candidate(url,720,"default"),null).variant),"clean address");
        check(choices(new JSONObject().put("downloadWithoutWatermark",PLAY)).fallback.isEmpty(),"no watermark field");
        TikTokVideoPolicy.Options flags=choices(new JSONObject().put("bitrateInfo",new JSONArray().put(
            new JSONObject().put("PlayAddr",new JSONObject().put("Width",1920).put("Height",1080)
                .put("has_watermark",true).put("UrlList",new JSONArray().put(EXPORT))))).put("playAddr",PLAY));
        check(flags.playback.size()==1 && flags.fallback.size()==1 && flags.fallback.get(0).width==1920,"rendition flag");
        for (String flag:new String[]{"HasWatermark","IsWatermarked","with_watermark","wm","watermarked"}) {
            JSONObject version=new JSONObject().put(flag,true).put("src",EXPORT);
            TikTokVideoPolicy.Options o=choices(new JSONObject().put("version",version).put("playAddr",PLAY));
            check(o.playback.size()==1 && o.fallback.size()==1 && o.playback.get(0).url.equals(PLAY),flag);
        }
        TikTokVideoPolicy.Options siblings=choices(new JSONObject().put("videoVersions",
            new JSONObject().put("watermark",EXPORT).put("play",PLAY)));
        check(siblings.playback.size()==1 && siblings.fallback.size()==1 && siblings.playback.get(0).url.equals(PLAY),
            "address for a branded copy is not a flag for every rendition");
        TikTokVideoPolicy.Options aliases=choices(new JSONObject().put("playAddr",EXPORT)
            .put("downloadAddr",EXPORT).put("playAddrH264",PLAY));
        check(aliases.playback.size()==1 && aliases.playback.get(0).url.equals(PLAY) && aliases.fallback.size()==1,
            "one address cannot occupy both groups");
        check(choices(new JSONObject().put("playAddr",PLAY).put("recommendations",
            new JSONObject().put("downloadAddr",EXPORT))).fallback.isEmpty(),"no recommendations");
        BrowserPost post=BrowserPost.from("https://www.tiktok.com/@fixture/video/7151234567890123456");
        for (String attr:new String[]{"data-wm","data-watermark","data-watermarked","data-has-watermark",
                "data-is-watermarked","data-with-watermark"}) {
            check(TikTokVideoPolicy.markedTag("<source "+attr+"='YES'>") &&
                !TikTokVideoPolicy.markedTag("<source "+attr+"='0'>"),attr);
        }
        BrowserMedia.Video duplicates=new BrowserMedia.Video();
        duplicates.add(post,EXPORT,"video/mp4",640,360,true);
        duplicates.add(post,EXPORT,"video/mp4",1920,1080);
        duplicates.add(post,PLAY,"video/mp4",960,540);
        BrowserMedia duplicateBody=new BrowserMedia(post);
        duplicateBody.video(duplicates);
        TikTokVideoPolicy.Options retained=new TikTokVideoPolicy.Options(duplicateBody.finish(1).candidates);
        check(retained.playback.size()==1 && retained.playback.get(0).url.equals(PLAY) &&
            retained.fallback.get(0).width==1920,"larger repeat cannot lose a watermark flag");
        BrowserMedia page=new BrowserMedia(post);
        BrowserMedia.Video inputs=new BrowserMedia.Video();
        inputs.add(post,EXPORT+"&watermark=1","video/mp4",3840,2160);
        inputs.add(post,PLAY,"video/mp4",720,1280);
        page.video(inputs);
        List<Candidate> browser=page.finish(1).candidates;
        check(browser.size()==2 && browser.get(0).url.equals(PLAY),"HTML kept smaller clean rendition");
        Candidate fresh=new Candidate(CDN+"fresh.mp4",720,1280,0,"default");
        check(new BrowserReplacements.Video(browser,"tiktok").accepts(Collections.singletonList(fresh)),
            "export should not raise the required playback size");
        check(!new BrowserReplacements.Video(browser,"instagram").accepts(Collections.singletonList(fresh)),
            "other providers retain their size floor");
        check(!new BrowserReplacements.Video(browser,"tiktok").accepts(Collections.singletonList(
            new Candidate(CDN+"smaller.mp4",360,640,0,"default"))),"no playback downgrade");
        AtomicInteger reads=new AtomicInteger();
        VideoStreamProbe.Plan p=VideoStreamProbe.plan(browser,"tiktok",post.url,url->{reads.incrementAndGet();return null;});
        check(reads.get()==0 && p.choices.size()==2 && p.choices.get(0).candidate.url.equals(PLAY),"deferred probe");
        check(!p.betterAfter(0,"browser",720,1280,12) && p.choices.size()==1,"clean success retires larger export");
        p=VideoStreamProbe.plan(browser,"tiktok",post.url,url->{throw new AssertionError("unneeded probe");});
        check(p.choices.get(1).candidate.url.equals(EXPORT+"&watermark=1"),"clean transfer failure keeps export");
        p=VideoStreamProbe.plan(Arrays.asList(candidate(EXPORT,4096,TikTokVideoPolicy.EXPORT),
            candidate(PLAY,0,"default"),candidate(PLAY+"&another=1",1920,"h264")),"tiktok",post.url,
            url->{if(url.toString().equals(EXPORT)) throw new AssertionError("probed export"); return null;});
        check(p.choices.get(0).candidate.variant.equals("h264") && p.choices.size()==3,"ordinary resolution order");
        p.betterAfter(0,"h264",200,200,16);
        check(p.choices.size()==2,"no export if later playback fails after one usable file");
        List<Candidate> only=StreamResolver.videoCandidates(new JSONObject().put("downloadAddr",EXPORT));
        check(only.size()==1 && TikTokVideoPolicy.reserve(only.get(0).variant),"no playback supplied");
        check(verifyOrder(Arrays.asList(candidate(PLAY,1920,"bitrate"),candidate(PLAY+"&small=1",960,"default"),
            candidate(EXPORT,3840,"browser"),candidate(EXPORT,3840,TikTokVideoPolicy.EXPORT),
            candidate(CDN+"alt.mp4?wm=1",4096,"browser")),0)==120,"all 120 source orderings");
        System.out.println("TikTokVideoPolicyTest passed "+checks+" assertions");
    }
}
