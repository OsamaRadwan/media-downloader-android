package com.codex.mediadownloader;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View.MeasureSpec;
import android.webkit.*;
import androidx.webkit.WebViewCompat;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.PageCheck.require;

/** Offline WebView-only transport. Exercise real Resource Timing without feeding the native request list. */
final class PageCompletion {
    private static final String ROOT="https://media.fixture.invalid/";
    private static final String VIDEO=ROOT+"high.mp4?asset_id=one&timeline_id=T&track_type=video&width=1920&height=1080";
    private static final String AUDIO=ROOT+"matching.m4a?asset_id=one&timeline_id=T&track_type=audio";
    private static final String OTHER=ROOT+"wrong.m4a?asset_id=one&timeline_id=W&track_type=audio";
    private final Map<String,byte[]> bodies=new HashMap<>();
    private final CountDownLatch loaded=new CountDownLatch(1);
    private final Instrumentation test;
    private WebView view;

    PageCompletion(Instrumentation test) { this.test=test; }

    void run(Bundle out) throws Exception {
        Context app=test.getTargetContext();
        require(app.checkSelfPermission(android.Manifest.permission.INTERNET)!=0 && PageIsolation.supported(),"offline only");
        PageProfile profile=new PageProfile("gallery","https://media\\.fixture\\.invalid/posts/([a-z0-9]+)",
            "media.fixture.invalid","media.fixture.invalid","v",".gallery",".panel",".fwd",".back",".end","video",".elsewhere");
        PageTarget target=new PageTarget(profile,null,ROOT+"posts/known1",1,false);
        String script=new String(PageOrigin.read(app.getAssets().open("recovery.js")),StandardCharsets.UTF_8).trim();
        for (String u:new String[]{VIDEO,AUDIO,OTHER})
            bodies.put(u,PageOrigin.read(app.getAssets().open(u.substring(ROOT.length(),u.indexOf('?')))));
        // No direct HTTPS element source. The selected player uses a local object URL.
        String page="<body><article class=gallery data-post-id=known1 data-count=1>"+
            "<div class=panel data-active=true data-slide-index=0 data-child-id=one>"+
            "<video preload=metadata muted width=960 height=540 data-asset-id=one data-timeline=T></video></div></article>"+
            "<script>const bytes=async url=>(await fetch(url)).arrayBuffer();"+
            "const movie=document.querySelector('video');window.sizes=[];"+
            "async function read(u,i){const b=await bytes(u); sizes[i]=b.byteLength;"+
            "if(i===0)movie.src=URL.createObjectURL(new Blob([b],{type:'video/mp4'}));}"+
            "setTimeout(()=>read('"+VIDEO+"',0),220);setTimeout(()=>read('"+OTHER+"',1),400);"+
            "setTimeout(()=>read('"+AUDIO+"',2),1450);</script></body>";
        bodies.put(target.page,page.getBytes(StandardCharsets.UTF_8));
        PageLoad load=new PageLoad(target);
        PageSequence sequence=new PageSequence(target);
        try {
            long start=SystemClock.elapsedRealtime();
            test.runOnMainSync(()->open(app,target.page));
            require(loaded.await(6,TimeUnit.SECONDS),"document did not finish");
            int cursor=0;
            boolean sawUnpaired=false;
            while (SystemClock.elapsedRealtime()-start<11500) {
                JSONObject frame=new JSONObject(evaluate(script+"("+target.settings()+",null,"+cursor+")"));
                cursor=frame.getJSONObject("load").getInt("cursor");
                long now=SystemClock.elapsedRealtime();
                load.sample(frame,new JSONArray(),now);
                if (!load.ready()) { Thread.sleep(120); continue; }
                if (load.observed().contains(VIDEO) && load.observed().contains(OTHER) && !load.observed().contains(AUDIO)) {
                    require(!new PageItem(target,frame,load.observed()).ready(),"wrong soundtrack");
                    sawUnpaired=true;
                }
                PageSequence.Step step=sequence.observe(frame,load.observed(),now,load.settled());
                if(step==PageSequence.Step.COMPLETE) {
                    List<StreamResolver.Candidate> c=sequence.finish(null).candidates;
                    require(sawUnpaired && c.size()==1 && c.get(0).url.equals(VIDEO) && c.get(0).audioUrl.equals(AUDIO),
                        "selection "+load.summary());
                    JSONArray sizes=new JSONArray(evaluate("window.sizes"));
                    int i=0;
                    for(String u:new String[]{VIDEO,OTHER,AUDIO})
                        require(sizes.getInt(i++)==bodies.get(u).length,"incomplete response");
                    require(load.summary().contains("videoEnds=1 audioEnds=2") && load.observed().size()==3,"timing "+load.summary());
                    out.putString("responseEnds",sizes+" bytes in the browser, 0 native hints, same timeline, "+load.summary());
                    return;
                }
                require(step==PageSequence.Step.WAIT,"unexpected movement");
                Thread.sleep(120);
            }
            throw new AssertionError("no match "+load.summary()+" sizes="+evaluate("window.sizes"));
        } finally {
            load.clear();
            test.runOnMainSync(()->{ if(view!=null) { view.stopLoading(); view.destroy(); view=null; } });
        }
    }

    private String evaluate(String script) throws Exception {
        ArrayBlockingQueue<String> reply=new ArrayBlockingQueue<>(1);
        test.runOnMainSync(()->view.evaluateJavascript(script,reply::offer));
        String value=reply.poll(3,TimeUnit.SECONDS);
        require(value!=null && !"null".equals(value),"no browser result");
        return value;
    }

    private void open(Context app,String url) {
        view=new WebView(app);
        WebViewCompat.setAudioMuted(view,true);
        view.setFocusable(false);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        view.measure(MeasureSpec.makeMeasureSpec(960,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(1920,MeasureSpec.EXACTLY));
        view.layout(0,0,960,1920);
        view.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r) {
                String address=r.getUrl().toString();
                byte[] b=bodies.get(address);
                if (b==null) return new WebResourceResponse("text/plain","UTF-8",404,"Missing",
                    Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
                String type=address.equals(url)?"text/html":address.equals(VIDEO)?"video/mp4":"audio/mp4";
                return new WebResourceResponse(type,address.equals(url)?"UTF-8":null,200,"OK",
                    Collections.singletonMap("Content-Length",String.valueOf(b.length)),new ByteArrayInputStream(b));
            }
            @Override public void onPageFinished(WebView v,String address) {
                if(url.equals(address)&&!v.isAttachedToWindow()&&WebViewCompat.isAudioMuted(v)) loaded.countDown();
            }
        });
        view.loadUrl(url);
    }
}
