package com.codex.mediadownloader;

import android.os.Bundle;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;
import static com.codex.mediadownloader.PageCheck.require;
import static com.codex.mediadownloader.StreamResolver.*;

/** Unlabeled, scrollable, hydrated and changed-layout controls. Synthetic offline posts only. */
final class PageLayouts {
    static String strip(PageTarget t,boolean neighbors,boolean ambiguous) {
        StringBuilder track=new StringBuilder("<ul>");
        for (int i=1;i<=3;i++) track.append("<li><picture><img width=300 height=225 src='")
            .append(PageExamples.IG).append("tiny.png' data-srcset='").append(PageExamples.IG)
            .append("pic").append(i).append(".png ").append(new int[]{0,4000,1600,2048}[i])
            .append("w'></picture></li>");
        track.append("</ul>");
        String other="<article><a href='/p/BadCode987/'>date</a><figure><img width=9000 height=6750 src='"+
            PageExamples.IG+"wrong.png'></figure></article>";
        String area=neighbors?"article":"main";
        String markup=(neighbors?other:"")+"<"+area+"><a href='"+t.page+"'>date</a>"+
            "<img alt='profile picture' width=72 height=72 src='"+PageExamples.IG+"wrong.png'>"+
            "<figure>"+track+"</figure></"+area+">";
        String html="<head><link rel=canonical href='"+t.page+"'><style>ul{margin:0;padding:0;list-style:none;"+
            "width:300px;height:225px;display:flex;overflow-x:auto}li{flex:none;width:300px;height:225px}</style>"+
            "</head><body><script>setTimeout(()=>{document.body.insertAdjacentHTML('beforeend',atob('"+
            Base64.getEncoder().encodeToString(markup.getBytes(StandardCharsets.UTF_8))+
            "'));document.querySelector('ul').scrollLeft="+(ambiguous?150:300)+"},120)</script></body>";
        return html;
    }

    static String hydration(PageTarget t,String original) {
        String json=original.substring(original.indexOf("<script data-sjs>")+17,original.indexOf("</script>"));
        return "<head><link rel=canonical href='"+t.page+"'></head><body>"+
            "<script type='application/json'>{\"polarisRouteConfig\":{\"pageID\":\"httpErrorPage\"},"+
            "\"url\":\"/p/"+t.id+"/\"}</script><script>setTimeout(()=>{const node=document.createElement('script');"+
            "node.type='application/json';node.textContent=atob('"+
            Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))+
            "');document.body.appendChild(node)},1450);</script></body>";
    }

    static String player(PageTarget t,String file) {
        return "<head><link rel=canonical href='"+t.page+"'></head><body><script>"+
            "window.ytInitialPlayerResponse={playabilityStatus:{status:'OK'},videoDetails:{videoId:'"+t.id+
            "'},streamingData:{formats:[{width:960,height:540,bitrate:2200000,"+
            "mimeType:'video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"',url:"+JSONObject.quote(file)+"}]}};"+
            "</script></body>";
    }

    static String latePlayer(PageTarget t,String file) {
        return player(t,file).replace("</script>",
            "const formats=window.ytInitialPlayerResponse.streamingData.formats,full=formats[0];"+
            "formats[0]={...full,width:640,height:360,url:'https://media.googlevideo.com/videoplayback?itag=18&low=1'};"+
            "setTimeout(()=>{formats[0]=full},3800);</script>");
    }

    static Result expired(PageJobs jobs,PageTarget t,DownloadStore.Entry row,Trace trace) throws Exception {
        String stale="https://media.googlevideo.com/videoplayback?itag=22&expires=1";
        Result old=new Result("","",t.mediaId,"",t.page,PostText.from("","",Collections.emptyList()),0,
            Collections.singletonList(new Candidate(stale,960,540,1234,"youtube_mp4",false,"")),
            Collections.emptyList(),new java.net.CookieManager(),"youtube");
        row.state="downloading";row.videoId=t.mediaId;
        Result fresh=PageRecovery.transfer(jobs.app,t.page,row,old,trace,new IOException("HTTP 403"));
        require(fresh.candidates.size()==1&&!stale.equals(fresh.candidates.get(0).url),"expired option reused");
        require(BrowserFallback.afterFailure(jobs.app,t.page,row,old,new IOException("HTTP 403"))==null,
            "second renderer");
        row.state="resolving";
        return fresh;
    }

    static void lowOnly(android.content.Context app,Bundle out) throws Exception {
        for (PageExamples example:PageExamples.all()) {
            if (!"youtube".equals(example.platform) || example.video.isEmpty()) continue;
            PageTarget t=example.target(1);
            String html=player(t,example.video).replace("width:960,height:540","width:640,height:360");
            Candidate prior=new Candidate("https://media.googlevideo.com/videoplayback?itag=137&expires=1",
                1920,1080,4000000,"youtube_mp4",false,"");
            BrowserReplacements.Video need=new BrowserReplacements.Video(Collections.singletonList(prior),"youtube");
            List<String> events=new ArrayList<>();
            long start=SystemClock.elapsedRealtime();
            try {
                PageBrowser.read(app,t,html,"","",null,(k,v)->events.add(k+" "+v),start+7500,need);
                throw new AssertionError("smaller replacement accepted");
            } catch (IOException expected) {
                long elapsed=SystemClock.elapsedRealtime()-start;
                require(elapsed>=7450 && elapsed<=10500 && PageSession.empty(app) && PageSession.idle() &&
                    events.size()==3 && events.get(0).contains("stage=start") &&
                    events.get(1).contains("stage=unavailable") && events.get(1).contains("settled=true") &&
                    events.get(2).contains("requiredPixels=2073600 listedPixels=230400"),"incomplete wait "+events);
                out.putString("lowOnly","one session, 360p refused, no handoff, cleanup verified, "+elapsed+"ms");
                return;
            }
        }
        throw new AssertionError("missing player fixture");
    }

    static void negatives(PageJobs jobs,PageTarget t,Bundle out) throws Exception {
        String strip=strip(t,true,false);
        int count=0;
        for (String invalid:Arrays.asList(strip(t,false,true),strip.replace(t.id,"A98WrongPage"),
            strip.replace("document.querySelector('ul').scrollLeft=300",
                "document.querySelector('li').setAttribute('aria-setsize','7')"),
            strip.replace("document.querySelector('ul').scrollLeft=300",
                "document.querySelector('li').remove()"))) {
            try {
                PageBrowser.read(jobs.app,t,invalid,"","",null,null,SystemClock.elapsedRealtime()+3200);
                throw new AssertionError("Accepted unproven strip");
            } catch(IOException expected) {
                require(PageSession.empty(jobs.app)&&PageSession.idle(),"strip not cleaned");
                count++;
            }
        }
        out.putString("rejectedStrips",count+" ambiguous, conflicting or partial lists. No handoff.");
    }

}
