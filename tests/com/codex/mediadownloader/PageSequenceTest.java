package com.codex.mediadownloader;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;
import static com.codex.mediadownloader.PageSequence.Step.*;

public final class PageSequenceTest {
    private static int checks;
    private interface Throwing { void run() throws Exception; }
    private static void check(boolean condition,String failure) {
        if(!condition) throw new AssertionError(failure);
        checks++;
    }
    private static void rejected(Throwing action) throws Exception {
        try { action.run(); } catch (IOException expected) { checks++; return; }
        throw new AssertionError("Accepted unsafe or incomplete evidence");
    }
    private static final String URL="https://www.instagram.com/p/DQEmdfkkSNE/";
    private static final String CDN=PageExamples.IG;
    private static PageTarget target(int expected) throws Exception {
        return new PageTarget(BrowserPost.from(URL),expected,false);
    }
    private static JSONObject source(String path, int w,int h) throws Exception {
        return new JSONObject().put("url",path).put("w",w).put("h",h);
    }
    static JSONObject photo(int position,int count) throws Exception {
        return new JSONObject().put("url",URL).put("canon",new JSONArray().put(URL))
            .put("owner","DQEmdfkkSNE").put("id","id"+position).put("position",position).put("count",count)
            .put("first",position==1).put("last",position==3).put("prev",position>1).put("next",position<3)
            .put("video",false).put("width",4000).put("height",3000)
            .put("sources",new JSONArray().put(source(CDN+"photo"+position+".png",4000,3000)))
            .put("tracks",new JSONArray());
    }
    private static PageSequence.Step settle(PageSequence seq,JSONObject frame,long now) throws Exception {
        check(seq.observe(frame,Collections.emptyList(),now)==WAIT,"accepted on first observation");
        return seq.observe(frame,Collections.emptyList(),now+951);
    }
    private static void coverage() throws Exception {
        Set<String> providers = new HashSet<>();
        for(PageExamples x:PageExamples.all()) {
            PageTarget t;
            try { t=x.target(x.album?2:1); }
            catch (Exception ex) { throw new AssertionError(x.platform+" "+x.page,ex); }
            providers.add(x.platform);
            check(t.profile.platform.equals(x.platform) && t.owns(t.id) && t.matches(x.page),x.platform+" page");
            if(!x.photo.isEmpty())
                check(t.supports(false)&&t.permits(x.photo,false),x.platform+" verified image "+x.photo);
            if(!x.video.isEmpty())
                check(t.supports(true)&&t.permits(x.video,true),x.platform+" verified video "+x.video);
            if(x.story||!x.album&&!t.profile.albums) rejected(()->x.target(2));
            check(!t.matches(x.page.replace("https:","http:"))&&!t.permits("https://invalid.test/image.png",false),
                x.platform+" rejected invalid host");
        }
        check(providers.size()==16,"profile count");
        rejected(()->new PageTarget(BrowserPost.from("https://vt.tiktok.com/ZSc123456/"),1,false));
        rejected(()->BrowserPost.from("https://www.reddit.com/r/test/comments/123456/name/abcdef/"));
        rejected(()->BrowserPost.from("content://media/external/images/123"));
        rejected(()->new PageTarget(BrowserPost.from(URL),1,true));
        PageTarget story=new PageTarget(BrowserPost.exactStory("https://www.instagram.com/stories/sample/1234567890123456/"),1,true);
        check(!story.matches("https://www.instagram.com/stories/sample/1234567890123457/") &&
            !story.matches(URL),"different story");
        PageTarget t=target(0);
        for (String fragment:new String[]{"bytestart=0&byteend=2456","x=ok&range=1-32","segment=1","sq=7"})
            check(!t.permits(CDN+"a.mp4?"+fragment,true),"partial player URL "+fragment);
        for(String url:new String[]{CDN+"seg-1.mp4",CDN+"chunk32.mp4",CDN+"poster.jpg",CDN+"image.svg",
            CDN+"movie.m3u8",CDN+"init.mp4",CDN+"video.mpd",CDN+"v.m4s",CDN+"x.js","blob:"+CDN,
            "http://media.cdninstagram.com/movie.mp4","https://media.cdninstagram.com.evil.test/movie.mp4",
            "https://example@media.cdninstagram.com/film.mp4","file:///cache/v","content://image/x"})
            check(!t.permits(url,true)&&!t.permits(url,false),"unsafe address "+url);
    }
    private static void albums() throws Exception {
        for(int expected:new int[]{0,3}) {
            PageSequence s=new PageSequence(target(expected));
            check(settle(s,photo(2,expected),0)==PREVIOUS&&s.command().getInt("dir")==-1,"start midway");
            rejected(()->s.finish(null));
            check(settle(s,photo(1,expected),1100)==NEXT,"first");
            check(settle(s,photo(2,expected),2200)==NEXT,"second");
            check(settle(s,photo(3,expected),3300)==COMPLETE,"last");
            Result r=s.finish(null);
            check(s.moves()==3&&r.albumItems.size()==3&&r.profileName.isEmpty(),"order/count");
            for(int n=1;n<=3;n++) check(("id"+n).equals(r.albumItems.get(n-1).sourceId),"identity");
            rejected(()->settle(s,photo(1,expected),4400));
        }
        PageSequence gap=new PageSequence(target(3));
        settle(gap,photo(1,3),0);
        rejected(()->settle(gap,photo(3,3),1050));
        PageSequence stall=new PageSequence(target(3));
        settle(stall,photo(1,3),0);
        rejected(()->stall.observe(photo(1,3),Collections.emptyList(),4600));
        PageSequence fresh=new PageSequence(target(0));
        JSONObject thumb=photo(1,1).put("last",true).put("next",false)
            .put("sources",new JSONArray().put(source(CDN+"small.png",320,240)));
        check(fresh.observe(thumb,Collections.emptyList(),0)==WAIT &&
            fresh.observe(thumb,Collections.emptyList(),510)==WAIT,"preview settled too quickly");
        thumb.getJSONArray("sources").put(source(CDN+"large.png",4000,3000));
        check(fresh.observe(thumb,Collections.emptyList(),610)==WAIT &&
            fresh.observe(thumb,Collections.emptyList(),1010)==WAIT &&
            fresh.observe(thumb,Collections.emptyList(),1570)==COMPLETE,"reset settle window");
        Result result=fresh.finish(null);
        check(result.photos.get(0).urls.get(0).endsWith("/large.png"),"largest");
        check(PageOutcome.media(result,1)==PageOutcome.COMPLETE&&PageOutcome.media(result,3)==PageOutcome.INCOMPLETE,
            "media classification");
        for(JSONObject bad:new JSONObject[]{photo(1,4),photo(1,3).put("owner","somebody"),
            photo(1,3).put("url",URL.replace("DQE","DQC")),photo(1,3).put("last",true).put("next",false),
            photo(1,3).put("first",false),photo(1,3).put("canon",new JSONArray().put(URL).put("https://other.test")),
            photo(1,3).put("id","invalid value"),photo(1,3).put("stop",true)})
            rejected(()->settle(new PageSequence(target(3)),bad,0));
        PageSequence duplicate=new PageSequence(target(3));
        settle(duplicate,photo(1,3),0);
        check(settle(duplicate,photo(2,3).put("id","id1"),1100)==WAIT,"old slide");
        rejected(()->duplicate.observe(photo(2,3).put("id","id1"),Collections.emptyList(),4700));
        PageSequence again=new PageSequence(target(0));
        settle(again,photo(1,0),0);settle(again,photo(2,0),1100);
        rejected(()->settle(again,photo(3,0).put("last",false),2200));
    }
    private static void variants() throws Exception {
        PageTarget target=target(1);
        String policy=target.profile.policy("script-src 'none'");
        check(policy.startsWith("script-src 'none', default-src 'none'") &&
              policy.contains("https://*.cdninstagram.com") && policy.contains("form-action 'none'") &&
              !policy.contains("http:") && !policy.contains("https://* "),"origin policy");
        JSONObject f=photo(1,1).put("video",true).put("sources",new JSONArray())
            .put("asset","movie1").put("timeline","A");
        String args="?asset_id=movie1&timeline_id=A&track_type=";
        String audio=CDN+"match.m4a"+args+"audio&bitrate=192000";
        String movie=CDN+"movie.mp4"+args+"video&width=1920&height=1080";
        List<String> observed=Arrays.asList(movie,audio);
        PageItem player=new PageItem(target,f,observed);
        check(player.streams.size()==1 && player.streams.get(0).audioUrl.equals(audio) &&
            player.streams.get(0).url.equals(movie) && player.streams.get(0).width==1920,"bound request pair");
        for (String invalid:new String[]{movie+"&range=0-999",movie+"&bytestart=0&byteend=120",
            movie+"&asset_id=movie1",movie.replace("movie1","movie2"),movie.replace("timeline_id=A","timeline_id=B"),
            movie.replace("1920","65536"),movie.replace("movie.mp4","chunk1.mp4"),movie+"&chunk=1",
            movie.replace("movie.mp4","poster.png"),movie.replace(CDN,"https://not-my-host.test/")})
            check(!new PageItem(target,f,Arrays.asList(invalid,audio)).ready(),"unverified observation "+invalid);
        check(!new PageItem(target,f,Arrays.asList(movie,audio.replace("timeline_id=A","timeline_id=B"))).ready(),
            "wrong timeline");
        check(!new PageItem(target,f,Collections.singletonList(movie)).ready(),"missing paired audio");
        check(!new PageItem(target,f.put("asset",""),observed).ready(),"no match by request order");
        JSONObject image=photo(1,1).put("asset","abc").put("sources",new JSONArray());
        String same=CDN+"original.png?asset_id=abc&track_type=image&width=4000&height=3000";
        PageItem picture=new PageItem(target,image,Arrays.asList(same,same.replace("abc","abd")));
        check(picture.pictures.size()==1 && picture.pictures.containsKey(same),"bound image");
        PageItem one=new PageItem(target,photo(1,1),Collections.emptyList());
        rejected(()->one.merge(AlbumItem.photo(new PhotoCandidate(1,800,600,
            Collections.singletonList(same),"wrong"),"wrong")));
        rejected(()->one.merge(AlbumItem.video(1,player.streams,"id1")));
        rejected(()->one.merge(AlbumItem.photo(new PhotoCandidate(1,900,600,
            Collections.singletonList(same),"id1"),"id1")));
        Result candidate=new Result("","",target.mediaId,"",target.page,PostText.from("","",Collections.emptyList()),
            0,player.streams,Collections.emptyList(),new CookieManager(),"instagram");
        try(PageEvidence lease=new PageEvidence(URL)) {
            lease.transferring(candidate);
            for (String url:Arrays.asList(movie,audio,same)) {
                HttpURLConnection request=(HttpURLConnection)new URL(url).openConnection();
                request.setInstanceFollowRedirects(true);
                check(PageEvidence.directOnly(request).getInstanceFollowRedirects()==url.equals(same),
                    "redirect scope");
            }
        }
    }

    private static void outcomes() throws Exception {
        check(PageOutcome.failure(new CancellationException())==PageOutcome.CANCELLED,"cancel");
        check(PageOutcome.failure(new SocketTimeoutException())==PageOutcome.PAUSED,"network");
        check(PageOutcome.failure(new IOException("No media found"))==PageOutcome.MISSING,"missing");
        for(String stop:new String[]{"HTTP 403","HTTP 429","private post","captcha","wrong post","storage full",
            "offline","not the selected photo","Sign in required","removed","encrypted","restricted"})
            check(PageOutcome.failure(new IOException("wrapper",new IOException(stop)))==PageOutcome.DENIED,stop);
        PageTarget t=target(0);
        String shell="<html><script>load()</script></html>";
        IOException absent=new IOException("This Threads post is not publicly available");
        check(PageOutcome.layoutMiss("threads",absent),"Threads parser miss");
        check(!PageOutcome.layoutMiss("instagram",absent),"No provider crossover");
        check(!PageOutcome.layoutMiss("threads",new IOException("This Threads post is not public")),"Actual privacy gate");
        absent.addSuppressed(new PublicRequest.Status(429,"1"));
        check(!PageOutcome.layoutMiss("threads",absent),"Do not mask earlier rate limit");
        check(!PageOutcome.lookupExpired(new SocketTimeoutException()),"ordinary timeout");
        String deadline="Request exceeded its time limit";
        check(PageOutcome.lookupExpired(new SocketTimeoutException(deadline).initCause(
            new SocketException("Socket closed"))),"initial request deadline");
        for(Exception nested:Arrays.asList(new UnknownHostException(),new ConnectException(),
            new IOException("login required"),new InterruptedIOException(),new javax.net.ssl.SSLException("closed"),
            new IOException("denied"),new PublicRequest.Status(403,null),new CancellationException()))
            check(!PageOutcome.lookupExpired(new SocketTimeoutException(deadline).initCause(nested)),"deadline guard "+nested);
        check(PageOutcome.exhaustedFile(new IOException("Stream HTTP 403")),"unavailable file");
        check(!PageOutcome.exhaustedFile(new IOException("403 private")),"private asset");
        check(!PageOutcome.exhaustedFile(new SocketTimeoutException(deadline)),"transfer deadline");
        check(!PageOutcome.exhaustedFile(new IOException("HTTP 403",new UnknownHostException())),"DNS");
        check(PageOutcome.needsNavigation(t,shell,new InstagramResolver.AlbumUnavailable(3)),"new navigation for error shell");
        check(!PageOutcome.needsNavigation(t,shell,new IOException("missing media")),"replay JS shell");
        PageTarget thread=new PageTarget(BrowserPost.from("https://www.threads.com/@fixture/post/DQEmdfkkSNE"),3,false);
        IOException gap=new IOException("This Threads post is not publicly available");
        check(!PageOutcome.needsNavigation(thread,"<script>document.createElement('article')</script>",gap),
            "executable article retained despite parser miss");
        check(PageOutcome.needsNavigation(thread,"<html><body><script src='app.js'></script></body></html>",gap),
            "browser navigation for bare external shell");
        String unnamed="https://www.threads.com/@/post/"+thread.id;
        check(!thread.matches(unnamed)&&thread.post.unnamedThreadsReference(unnamed),"metadata only");
        check(PageOutcome.document(thread,"<link rel='canonical' href='"+unnamed+"'>"+shell)==PageOutcome.DYNAMIC,
            "empty handle with exact ID");
        JSONObject claim=new JSONObject().put("url",thread.page).put("owner",thread.id)
            .put("canon",new JSONArray().put(unnamed));
        PageSequence identify=new PageSequence(thread);
        identify.verifyPage(claim);
        rejected(()->identify.verifyPage(claim.put("owner","")));
        rejected(()->identify.verifyPage(claim.put("owner","DQEmdfkkXYZ")));
        claim.put("owner",thread.id);
        for (String bad:new String[]{unnamed.replace("DQEm","DQFx"),unnamed.replace("/@/","/@else/"),
            unnamed.replace("threads.com","wrong.invalid"),unnamed+"?extra=1",unnamed+"#post"})
            rejected(()->identify.verifyPage(claim.put("canon",new JSONArray().put(bad))));
        check(!PageOutcome.needsNavigation(t,"<article></article>"+shell,
            new IOException("Instagram exposed no usable public media for this post")),"replay useful post");
        check(PageOutcome.document(t,shell)==PageOutcome.DYNAMIC,"JS-only");
        check(PageOutcome.document(t,"<input type=password>"+shell)==PageOutcome.DENIED,"login");
        check(PageOutcome.document(t,"<link rel='canonical' href='https://www.instagram.com/p/DQExxxxxxxx/'>"+shell)
            ==PageOutcome.CONFLICT,"conflicting head");
        String canonical="<link rel='canonical' href='"+URL+"'>";
        String ownerMeta="<meta property='og:url' content='"+URL.replace("/p/","/sample.creator/p/")+"'>";
        check(PageOutcome.document(t,canonical+ownerMeta+shell)==PageOutcome.ALBUM_ONLY,
            "Author-prefixed Instagram metadata permits only verified embedded album data");
        check(PageOutcome.document(t,ownerMeta+canonical+"<input type=password>"+shell)==PageOutcome.DENIED,
            "Author metadata cannot override a login gate");
        check(PageOutcome.document(t,ownerMeta+shell)==PageOutcome.CONFLICT,"Matching canonical required");
        check(PageOutcome.document(t,canonical+ownerMeta.replace("www.instagram.com","example.org")+shell)
            ==PageOutcome.CONFLICT,"Wrong metadata host");
        for (String wrong:new String[]{"example..test","../sample","other%2Fexample",
                "a.b.c.d.e.f.g.h.i.j.k.l.m.n.o.p.q","sample."}) {
            String value=ownerMeta.replace("sample.creator",wrong);
            check(PageOutcome.document(t,canonical+value+shell)==PageOutcome.CONFLICT,
                "Invalid account path");
        }
        check(PageOutcome.document(t,canonical+ownerMeta.replace("DQEmdfkkSNE","DQExxxxxxxx")+shell)
             ==PageOutcome.CONFLICT,"Matching author cannot validate a different post");
        try(PageEvidence e=new PageEvidence(URL)) {
            check(PageEvidence.current()==e,"worker lease");
            HttpURLConnection page=new HttpURLConnection(new URL(URL)) {
                public void connect() {}
                public void disconnect() {}
                public boolean usingProxy() {return false;}
                public String getContentType() {return "text/html; charset=utf-8";}
            };
            e.observing=true;
            for(String path:new String[]{URL.replace("DQEmdfkkSNE","DQEmdfkkABC")+"embed/",URL+"embed/"}) {
                HttpURLConnection embedded=new HttpURLConnection(new URL(path)) {
                    public void connect() {}
                    public void disconnect() {}
                    public boolean usingProxy() {return false;}
                    public String getContentType() {return "text/html";}
                };
                PageEvidence.remember(embedded,shell);
                check(e.document.isEmpty()&&e.embedded.isEmpty()!=path.startsWith(URL),"separate same-ID embed");
            }
            e.forget(); check(e.embedded.isEmpty(),"drop embed"); e.observing=true;
            for (String blank:Arrays.asList("<html></html>"," <!doctype html>\n<HTML><head> </head><body></body></HTML> ")) {
                check(PageEvidence.remember(page,blank)==blank && e.document.isEmpty() && !e.stopped,
                    "empty wrappers leave the prior HTML reader available");
            }
            for (String body:Arrays.asList(shell,"<html><head><meta property='og:image' content='one'></head></html>",
                    "<html><body>Login required</body></html>")) {
                check(PageEvidence.remember(page,body)==body && e.document==body && !e.stopped,
                    "preserve real HTML, including script-only and login pages");
                check(PageEvidence.remember(page,"<html></html>").length()==13 && e.document==body,
                    "blank response cannot overwrite useful evidence");
            }
        }
        check(PageEvidence.current()==null,"worker cleanup");
    }
    private static void responsive() throws Exception {
        String base=CDN+"live.jpg?photo=one&w=400&h=300&crop=full";
        String full=base.replace("400","4000").replace("300","3000");
        JSONObject live=photo(1,1).put("sources",new JSONArray().put(source(base,400,300)));
        PageItem item=new PageItem(target(1),live,Arrays.asList(full,full.replace("4000","5000"),
            full.replace("live","next"),full.replace("full","square"),full.replace("one","two"),
            full.replace("media.","other."),full+"&w=4000",full+"&crop=full",full+"&range=0-5000",
            full.replace("4000","80000"),full.replace("w=","width=")));
        check(item.pictures.size()==2&&item.pictures.containsKey(full),"only exact, uncropped observed image");
        check(item.build().photo.urls.get(0).equals(full)&&item.build().photo.width==4000,"full before small");
    }
    private static JSONObject loadFrame(boolean ready,boolean more,String... names) throws Exception {
        JSONArray entries=new JSONArray();
        for(String s:names) entries.put(new JSONArray().put(s).put("fetch"));
        return new JSONObject().put("load",new JSONObject().put("ready",ready).put("more",more).put("entries",entries));
    }
    private static void streamTracking() throws Exception {
        PageLoad watch=new PageLoad(target(1));
        String v=CDN+"movie.mp4?asset_id=one&timeline_id=T&track_type=video&width=1920&height=1080";
        String a=CDN+"voice.m4a?asset_id=one&timeline_id=T&track_type=audio";
        String other=v.replace("=one","=ad");
        JSONArray noise=new JSONArray();
        for(int i=0;i<150;i++) noise.put(CDN+i+".js");
        noise.put("https://example.invalid/test.mp4").put("https://static.cdninstagram.com/static.jpg")
            .put(CDN+"style.css").put(other).put(v).put(CDN+"segment.m4s").put(CDN+"manifest.mpd");
        JSONObject pending=loadFrame(false,false);
        pending.getJSONObject("load").put("interactive",true).put("players",1).put("metadata",true);
        watch.sample(pending,noise,0);
        check(watch.summary().contains("doc=interactive") && watch.summary().contains("metadata=true"),
            "early player metadata without a complete document");
        check(!watch.ready() && !watch.settled() && watch.observed().size()==4,"preload filtering");
        watch.sample(loadFrame(true,false,v,v),new JSONArray(),3000);
        check(watch.ready()&&!watch.settled(),"ready is not settled");
        watch.sample(loadFrame(true,false,a),new JSONArray(),5200);
        watch.sample(loadFrame(true,false),new JSONArray(),5401);
        check(!watch.settled() && watch.observed().size()==5,"late audio extends wait, duplicate video coalesced");
        watch.sample(loadFrame(true,true),new JSONArray(),6500);
        check(!watch.settled(),"pending completion batch");
        watch.sample(loadFrame(true,false),new JSONArray().put(CDN+"later.m4s"),6600);
        String metrics=watch.summary();
        check(watch.settled() && metrics.contains("videoEnds=1 audioEnds=1") && metrics.contains("parts=2") &&
            !metrics.contains("https") && !metrics.contains("asset"),"private metrics and finite segment wait");
        check(metrics.contains("doc=complete timed=false") && metrics.contains("players=1"),
            "navigation timings optional, player count retained");
        JSONObject f=photo(1,1).put("last",true).put("next",false).put("video",true)
            .put("sources",new JSONArray()).put("asset","one").put("timeline","T");
        PageItem loaded=new PageItem(target(1),f,watch.observed());
        check(loaded.streams.size()==1 && loaded.streams.get(0).url.equals(v) &&
            loaded.streams.get(0).audioUrl.equals(a),"bind only the loaded track pair");
        BrowserReplacements.Video replacement=new BrowserReplacements.Video(loaded.streams,"instagram");
        PageSequence retry=new PageSequence(target(1),null,replacement);
        JSONObject changing=photo(1,1).put("last",true).put("next",false).put("video",true);
        changing.put("sources",new JSONArray().put(source(CDN+"movie360.mp4",640,360)));
        check(settle(retry,changing,0)==WAIT && retry.size()==0 &&
            replacement.summary().contains("requiredPixels=2073600 listedPixels=230400"),
            "wait past a small preview "+replacement.summary());
        check(!replacement.accepts(loaded.streams),"already tried stream");
        changing.put("sources",new JSONArray().put(source(v,1920,1080)));
        check(settle(retry,changing,2100)==WAIT,"wait past the exhausted rendition");
        changing.put("sources",new JSONArray().put(source(CDN+"late.mp4",1920,1080)));
        check(settle(retry,changing,4000)==COMPLETE && retry.size()==1,"accept a late full-size alternative");
        String feed=v.replace("movie.mp4","play")+"&mime=video%2Fmp4";
        String sound=a.replace("voice.m4a","sound")+"&mime_type=audio_mp4";
        PageItem typed=new PageItem(target(1),f,Arrays.asList(feed,sound));
        check(typed.streams.size()==1 && typed.streams.get(0).audioUrl.equals(sound),"typed extensionless stream pair");
        for(String bad:new String[]{feed.replace("video%2Fmp4","audio%2Fmp4"),feed.replace("video%2Fmp4","video%2Fmp2t"),
                feed.replace("play?","play.exe?"),feed+"&mime_type=video_mp4",feed+"&range=0-99"})
            check(!new PageItem(target(1),f,Arrays.asList(bad,sound)).ready(),"invalid playback source");
        check(!new PageItem(target(1),f.put("timeline","W"),watch.observed()).ready(),"second timeline rejected");
        check(!new PageItem(target(1),f.put("asset",""),watch.observed()).ready(),"timing alone is not identity");
        watch.clear();
        check(watch.observed().isEmpty(),"stream addresses discarded");
        for(int b=0;b<3;b++){
            JSONArray full=new JSONArray();
            for(int j=0;j<90;j++)full.put(CDN+"bulk"+b+"_"+j+".jpg");
            watch.sample(loadFrame(true,false),full,6601+b);
        }
        watch.sample(loadFrame(true,false),new JSONArray().put(v).put(a),6700);
        check(watch.observed().size()==160 && watch.observed().containsAll(Arrays.asList(v,a)),"late stream admission at capacity");
        watch.sample(loadFrame(false,false),new JSONArray(),7600);
        check(!watch.ready()&&!watch.settled(),"load state reset");
        for(boolean change:new boolean[]{false,true}) {
            PageSequence seq=new PageSequence(target(1));
            JSONObject big=photo(1,1).put("last",true).put("next",false).put("complete",true);
            JSONObject small=photo(1,1).put("last",true).put("next",false).put("complete",true)
                .put("sources",new JSONArray().put(source(CDN+"small.png",320,240)));
            if(change) small.put("id","id2");
            check(seq.observe(big,Collections.emptyList(),0,false)==WAIT &&
                seq.observe(big,Collections.emptyList(),1550,false)==WAIT,"page loading blocks even explicit completion");
            check(seq.observe(small,Collections.emptyList(),1700,false)==WAIT &&
                seq.observe(small,Collections.emptyList(),2900,true)==COMPLETE,"wait for final page");
            PhotoCandidate saved=seq.finish(null).photos.get(0);
            check(saved.width==(change?320:4000) && saved.urls.size()==(change?1:2),"retain variants only for the same child");
        }
    }
    public static void main(String[] args) throws Exception {
        coverage(); albums(); variants(); outcomes(); responsive(); streamTracking();
        System.out.println("PageSequenceTest passed "+checks+" assertions");
    }
}
