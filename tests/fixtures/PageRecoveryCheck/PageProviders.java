package com.codex.mediadownloader;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

import static com.codex.mediadownloader.PageCheck.require;

/**
 * Force an empty normal lookup on each example and use the production passive+rendered recovery.
 * The one reflective handoff simulates the existing replacement argument of runAttempt. Nothing
 * in the real APK has a fixture switch. PageJobs separately exercises real intake and receipts.
 */
final class PageProviders {
    private final Instrumentation instrument;
    private final PageJobs jobs;
    private final PageOrigin site;
    private final PageCheck.LocalService service = new PageCheck.LocalService();
    private final Method handoff;
    private final Constructor<?> fresh;

    PageProviders(Instrumentation instrument, PageJobs jobs) throws Exception {
        this.instrument=instrument;this.jobs=jobs;this.site=jobs.site;
        Class<?> baseline=Class.forName("com.codex.mediadownloader.DownloadService$RetryBaseline");
        fresh=baseline.getDeclaredConstructor(DownloadStore.Entry.class);fresh.setAccessible(true);
        handoff=DownloadService.class.getDeclaredMethod("runAttempt",String.class,int.class,DownloadStore.Entry.class,
            boolean.class,baseline,StreamResolver.Result.class);
        handoff.setAccessible(true);
    }

    void run(String filter,Bundle out) throws Exception {
        instrument.runOnMainSync(()->service.attach(jobs.app));
        List<String> failed=new ArrayList<>();
        int ordinal=0;
        try {
            if ("tiktokQuality".equals(filter) || "tiktokFiles".equals(filter)) {
                for(String mode:new String[]{"PLAY_FIRST","EXPIRED_PLAY","EXPORT_ONLY","BROWSER_PLAY",
                        "HTML_PLAY","SCHEMA_PLAY","MISSING_AUDIO","MIRROR_PLAY","RENDERED_PLAY"}) {
                    if ("tiktokFiles".equals(filter) && "RENDERED_PLAY".equals(mode)) continue;
                    tiktokQuality(mode,++ordinal,out);
                }
                return;
            }
            if ("layouts".equals(filter)) {
                for(PageExamples x:PageExamples.all()) {
                    if(x.story) continue;
                    if("instagram".equals(x.platform)) {
                        exercise(x,"album","strip",83,out);
                        exercise(x,"album","permalink",84,out);
                        exercise(x,"album","hydrated",85,out);
                        exercise(x,"album","lateAlbum",89,out);
                        exercise(x,"album","embedded",86,out);
                        PageLayouts.negatives(jobs,x.target(3),out);
                    } else if("threads".equals(x.platform)) exercise(x,"album","missingContainer",87,out);
                    else if("youtube".equals(x.platform)&&!x.video.isEmpty()) {
                        exercise(x,"video","player",88,out);
                        exercise(x,"video","latePlayer",90,out);
                    }
                }
                return;
            }
            if ("guards".equals(filter)) {
                PageGuards.run(jobs,out);
                for (PageExamples example:PageExamples.all())
                    if ("instagram".equals(example.platform)&&example.album) {
                        exercise(example,"album","partial",81,out);
                        exercise(example,"album","authorAlbum",82,out);
                    }
                return;
            }
            for(PageExamples example:PageExamples.all()) {
                for (String type:new String[]{"photo","video","album"}) {
                    if(type.equals("photo")&&example.photo.isEmpty() || type.equals("video")&&example.video.isEmpty()
                        || type.equals("album")&&!example.album) continue;
                    String name=example.platform+(example.story?"_story_":"_")+type;
                    ordinal++;
                    if(filter.contains(":")&&!name.matches(filter.substring(filter.indexOf(':')+1))) continue;
                    try { exercise(example,type,name,ordinal,out); }
                    catch(Exception | AssertionError e) {
                        failed.add(name);
                        out.putString(name,"FAIL "+e.toString()+" "+e.getStackTrace()[0]);
                        android.util.Log.w("PageCheck","FAIL "+name,e);
                    }
                }
            }
            if(!filter.contains(":")) custom(out);
        } finally { instrument.runOnMainSync(service::onDestroy); }
        require(failed.isEmpty(),"Failed "+failed);
    }

    private void tiktokQuality(String mode,int index,Bundle out) throws Exception {
        String post="731234567890123450"+index;
        String link="https://www.tiktok.com/@sample/video/"+post;
        boolean browser=mode.equals("BROWSER_PLAY"), only=mode.equals("EXPORT_ONLY");
        boolean quiet=mode.equals("MISSING_AUDIO"), mirrors=mode.equals("MIRROR_PLAY");
        boolean fallback=mode.equals("EXPIRED_PLAY")||only||quiet;
        site.reset(mode,post);
        site.url=link;
        String play=asset(PageExamples.TT+"ordinary.mp4",quiet?"silent.mp4":"other.mp4","tiktok");
        String export=asset(PageExamples.TT+"opaque.mp4"+(browser?"?watermark=1":""),"low.mp4","tiktok");
        DownloadStore.Entry row=new DownloadStore.Entry(71090+index);
        row.shareUrl=link;row.state="resolving";
        try (PageEvidence evidence=new PageEvidence(link)) {
            StreamResolver.Result result;
            if (mode.equals("RENDERED_PLAY")) {
                PageTarget t=new PageTarget(BrowserPost.from(link),1,false);
                String html=document(t,Collections.singletonList(export),true).replace("slide.appendChild(media);",
                    "for(const [file,w,h,wm] of [[items[index],1280,720,1],['"+play+"',960,540,0]]){"+
                    "const s=document.createElement('source');s.src=file;s.type='video/mp4';s.dataset.watermark=wm;"+
                    "s.dataset.width=w;s.dataset.height=h;media.appendChild(s)}slide.appendChild(media);");
                result=PageBrowser.read(jobs.app,t,html,"","",null,null,SystemClock.elapsedRealtime()+26000);
                require(result.candidates.size()==2 && new TikTokVideoPolicy.Options(result.candidates).fallback.size()==1 &&
                    PageSession.empty(jobs.app),"rendered source lost its watermark marker");
            } else if (mode.equals("HTML_PLAY")) {
                String html="<body><article data-post-id='"+post+"'><video src='"+export+"' width='1280' height='720'>"+
                    "<source data-watermarked='true' src='"+export+"'>"+
                    "<source width='960' height='540' src='"+play+"'></video></article></body>";
                result=BrowserDocument.read(BrowserPost.from(link),html,1);
            } else if (mode.equals("SCHEMA_PLAY")) {
                JSONObject schema=new JSONObject().put("@type","VideoObject").put("url",link)
                    .put("contentUrl",export).put("watermarked",true).put("width",1280).put("height",720)
                    .put("encoding",new JSONArray().put(new JSONObject().put("contentUrl",play)
                        .put("width",960).put("height",540).put("hasWatermark",false)));
                result=BrowserDocument.read(BrowserPost.from(link),
                    "<script type='application/ld+json'>"+schema+"</script>",1);
            } else if (browser) {
                BrowserPost page=BrowserPost.from(link);
                BrowserMedia.Video versions=new BrowserMedia.Video();
                versions.add(page,export,"video/mp4",1280,720);
                versions.add(page,play,"video/mp4",960,540);
                BrowserMedia media=new BrowserMedia(page);
                media.video(versions);
                result=media.finish(1);
            } else {
                JSONObject v=new JSONObject().put("width",1280).put("height",720).put("downloadAddr",export);
                JSONArray urls=new JSONArray();
                if (mirrors) urls.put(asset(PageExamples.TT+"first.mp4","expired.mp4","tiktok"));
                urls.put(play);
                if (!only) v.put("bitrateInfo",new JSONArray().put(new JSONObject().put("PlayAddr",
                    new JSONObject().put("Width",960).put("Height",540).put("UrlList",urls))));
                result=new StreamResolver.Result("sample","",post,"",link,PostText.from("","",Collections.emptyList()),
                    0,StreamResolver.videoCandidates(v),Collections.emptyList(),new java.net.CookieManager());
            }
            handoff.invoke(service,link,row.id,row,false,fresh.newInstance(new Object[]{null}),result);
            require(row.state.equals("complete") && post.equals(row.videoId) && site.unrelated==0 &&
                !evidence.rendered && !evidence.attempted,"wrong TikTok handoff "+row.state+" "+row.error);
            String name=fallback?"low.mp4":"other.mp4";
            require(site.received.size()==(quiet?2:1) && Integer.valueOf(1).equals(site.received.get(name)) &&
                (!quiet || Integer.valueOf(1).equals(site.received.get("silent.mp4"))),
                "extra full transfer "+site.received);
            String first=quiet?"silent.mp4":mirrors?"expired.mp4":"other.mp4";
            require(fallback==site.inspected.contains("low.mp4") && (only || site.inspected.get(0).equals(first)),
                "touched export early "+site.inspected);
            String decoded=fallback?jobs.files.export(row.savedUri):jobs.files.video(row.savedUri,true,false);
            out.putString(mode,decoded+" transfers="+site.received+" requests="+site.inspected);
        } finally {jobs.files.remove(row);}
    }

    private String asset(String address,String name,String platform) throws Exception {
        if(platform.equals("bluesky")) {
            String cid=BlueskyBlob.contentId(MessageDigest.getInstance("SHA-256").digest(site.files.get(name)));
            address=BlueskyBlob.url(PageExamples.DID,cid);
        }
        site.mapped.put(address,name);
        return address;
    }
    static String document(PageTarget target,List<String> urls,boolean video) throws Exception {
        String encoded=Base64.getEncoder().encodeToString(new JSONArray(urls).toString().getBytes(StandardCharsets.UTF_8));
        return "<html><body><script>const items=JSON.parse(atob('"+encoded+"'));"+
            "let index=0;function draw(){document.querySelector('article')?.remove();"+
            "const root=document.createElement('article');root.className='gallery';"+
            "root.dataset."+(target.story?"storyId":"postId")+"="+JSONObject.quote(target.id)+";"+
            "root.dataset.count=items.length;document.body.appendChild(root);"+
            "const slide=document.createElement('div');slide.className='panel';"+
            "slide.dataset.slideIndex=index;slide.dataset.childId='fixture'+index;"+
            "slide.dataset.renditionsComplete='true';slide.dataset.active='true';root.appendChild(slide);"+
            "const media=document.createElement('"+(video?"video":"img")+"');"+
            "media.width="+(video?"960":"[4000,1600][index]")+";media.height="+(video?"540":"[3000,1200][index]")+";"+
            "media.preload='none';media.src=items[index];slide.appendChild(media);"+
            "const next=document.createElement('button');next.innerText='Next';next.className='fwd';"+
            "next.setAttribute('aria-label','Next');next.disabled=index===items.length-1;"+
            "next.onclick=()=>{index++;draw()};root.appendChild(next)}setTimeout(draw,35);</script></body></html>";
    }
    private void custom(Bundle out) throws Exception {
        PageTarget t=PageCheck.custom(2);
        String html=document(t,Arrays.asList("https://media.fixture.invalid/big.png","https://media.fixture.invalid/small.png"),false)
            .replace("media.src=items[index]","media.dataset.masterFile=items[index]");
        long now=SystemClock.elapsedRealtime();
        StreamResolver.Result matched=PageBrowser.read(jobs.app,t,html,"","",null,null,now+26000);
        require(matched.albumItems.size()==2 && matched.albumItems.get(0).sourceId.equals("fixture0") &&
            matched.albumItems.get(1).sourceId.equals("fixture1") && PageSession.empty(jobs.app),"custom profile");
        out.putString("custom","two ordered candidates, custom selectors and variant attributes, one session");
    }
    private void exercise(PageExamples example,String type,String name,int index,Bundle out) throws Exception {
        boolean named=name.equals("authorAlbum");
        boolean strip=name.equals("strip")||name.equals("permalink")||name.equals("missingContainer");
        boolean hydrated=name.equals("hydrated")||name.equals("lateAlbum"), embedded=name.equals("embedded");
        boolean player=name.equals("player")||name.equals("latePlayer");
        int count=named||strip||hydrated||embedded?3:type.equals("album")?2:1;
        boolean video=type.equals("video");
        PageTarget t=example.target(count);
        site.reset(named?"AUTHOR_ALBUM":"CONTROLLED",t.id);
        site.url=t.page;
        List<String> urls=new ArrayList<>();
        urls.add(asset(video?example.video:example.photo,video?"other.mp4":"pic1.png",example.platform));
        if(count==2) urls.add(asset(example.photo.replace("first","second"),"pic2.png",example.platform));
        if(!named) site.fixture=document(t,urls,video);
        if(strip) {
            site.fixture=PageLayouts.strip(t,!name.equals("strip"),false);
            if(name.equals("missingContainer")) site.fixture=site.fixture.replace("href='"+t.page+"'",
                "href='https://www.threads.com/@/post/"+t.id+"'")
                .replace("<body>","<body><article aria-busy='true'>Loading</article>")
                .replace("document.body.insertAdjacentHTML","document.querySelector('article').remove();document.body.insertAdjacentHTML");
        }
        if(hydrated||embedded) {
            site.reset("AUTHOR_ALBUM",t.id);
            String original=site.html();
            if(embedded) {
                site.attachment=original;
                site.fixture="<body><script>void 0</script></body>";
            } else site.fixture=PageLayouts.hydration(t,original);
            if(name.equals("lateAlbum")) site.fixture=site.fixture.replace("},1450)","},9800)");
        }
        if(player) site.fixture=name.equals("latePlayer")?PageLayouts.latePlayer(t,example.video):PageLayouts.player(t,example.video);
        boolean partial=name.equals("partial");
        if (partial) site.fixture=site.fixture.replace("slide.appendChild(media);",
            "if(index>0)slide.appendChild(media);else slide.dataset.kind='photo';");
        DownloadStore.Entry row = new DownloadStore.Entry(70000+index);
        row.shareUrl=t.page;row.state="resolving";row.story=t.story;row.expectedMediaCount=count==1?0:count;
        long start=SystemClock.elapsedRealtime();
        List<String> trace=new ArrayList<>();
        try(PageEvidence scope=new PageEvidence(t.page)) {
            StreamResolver.Trace events=(kind,details)->{
                if(kind.equals("page.recovery")) {
                    trace.add(details);
                    android.util.Log.i("PageCheck",name+" "+details);
                }
            };
            StreamResolver.Result matched;
            if(player) matched=PageLayouts.expired(jobs,t,row,events);
            else matched=PageRecovery.lookup(jobs.app,t.page,row,events,()->{
                HttpURLConnection http=(HttpURLConnection)new URL(site.url).openConnection();
                require(http.getResponseCode()==200,"wrong fixture page");
                PageEvidence.remember(http,new String(PageOrigin.read(http.getInputStream()),StandardCharsets.UTF_8));
                if(embedded) {
                    HttpURLConnection more=(HttpURLConnection)new URL(site.url+"embed/").openConnection();
                    require(more.getResponseCode()==200,"wrong fixture embed");
                    PageEvidence.remember(more,new String(PageOrigin.read(more.getInputStream()),StandardCharsets.UTF_8));
                    throw new InstagramResolver.AlbumUnavailable(3);
                }
                if(name.equals("missingContainer")) throw new IOException("This Threads post is not publicly available");
                if (partial) {
                    StreamResolver.PhotoCandidate first=new StreamResolver.PhotoCandidate(
                        1,4000,3000,Collections.singletonList(urls.get(0)),"fixture0");
                    return new StreamResolver.Result("","",t.mediaId,"",t.page,PostText.from("","",Collections.emptyList()),
                        0,Collections.emptyList(),Collections.singletonList(first),new java.net.CookieManager(),example.platform);
                }
                throw new IOException("No public media in the initial listing");
            });
            boolean recovered=named||embedded ? scope.attempted && !scope.rendered && trace.isEmpty() &&
                "sample.creator".equals(matched.profileName) : trace.size()==(name.equals("missingContainer")?3:2) &&
                trace.get(trace.size()-1).contains("stage=matched");
            if(strip) require(trace.toString().contains("moves=3"),"did not start in middle "+trace);
            if(name.equals("latePlayer")) require(SystemClock.elapsedRealtime()-start>=3800 &&
                matched.candidates.get(0).url.equals(example.video) && trace.toString().contains("settled=true"),
                "did not wait for the fresh full-size listing "+trace);
            if(name.equals("lateAlbum")) require(SystemClock.elapsedRealtime()-start>=9800 &&
                trace.toString().contains("loaded=true") && trace.toString().contains("settled=true"),
                "late album did not complete its page load "+trace);
            if(embedded) require(site.embed==1,"embed requested twice");
            require(matched.videoId.equals(t.mediaId) && recovered
                && site.primary==1&&PageSession.idle()&&PageSession.empty(jobs.app),"resolution "+trace);
            handoff.invoke(service,row.shareUrl,row.id,row,false,fresh.newInstance(new Object[]{null}),matched);
            require(row.state.equals("complete") && site.unrelated==0 && row.videoId.equals(t.mediaId),
                row.state+" "+row.error+" unrelated="+site.unrelated);
            List<String> decoded=new ArrayList<>();
            if(video) decoded.add(jobs.files.video(row.savedUri,true,false));
            else {
                require(row.photos.size()==count,"bad item count");
                for(int i=0;i<count;i++) {
                    String child=(named||embedded||hydrated?"374123456789012345":"fixture")+i;
                    require(strip?!row.photos.get(i).sourceId.isEmpty():row.photos.get(i).sourceId.equals(child),"bad child ID");
                    decoded.add(jobs.files.photo(row.photos.get(i).savedUri,i));
                }
            }
            String verified="saved "+decoded+(named||embedded?" 0 sessions ":" 1 session ")+(SystemClock.elapsedRealtime()-start)+"ms";
            out.putString(name,verified);
            android.util.Log.i("PageCheck",name+" "+verified);
        } finally { jobs.files.remove(row); }
    }
}
