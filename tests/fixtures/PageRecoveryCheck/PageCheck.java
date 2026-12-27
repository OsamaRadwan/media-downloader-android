package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.CookieManager;
import android.webkit.WebView;
import java.util.Collections;
import org.json.JSONObject;

public final class PageCheck extends Instrumentation {
    public static final class LocalService extends DownloadService {
        void attach(Context base) { attachBaseContext(base); onCreate(); }
        @Override public Object getSystemService(String name) {
            return CONNECTIVITY_SERVICE.equals(name) ? null : super.getSystemService(name);
        }
    }

    private static final String SITE = "https://fixture.invalid/posts/known1";
    private Context app;
    private Bundle options;
    static void require(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    @Override public void onCreate(Bundle args) { super.onCreate(args); options=args; start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            app=getTargetContext();
            require("com.codex.mediadownloader.pagecheck".equals(app.getPackageName()),"wrong package");
            require(app.checkSelfPermission(android.Manifest.permission.INTERNET)!=0,"test must be offline");
            result.putString("version",android.os.Build.VERSION.RELEASE+" WebView "+WebView.getCurrentWebViewPackage().versionName);
            String group=options.getString("checks","privacy,PHOTO,VIDEO,MIXED");
            PageJobs jobs=null;
            for (String test:group.split(",")) {
                if ("unsupported".equals(test)) {
                    boolean[] canMute={false};
                    runOnMainSync(()->canMute[0]=PageIsolation.supported());
                    require(!canMute[0],"mute feature is available on this runtime");
                    if (jobs==null) jobs=new PageJobs(app);
                    jobs.exercise("NO_MUTE",result);
                    jobs.exercise("NO_MUTE",result);
                    result.putString("unsupported","MUTE_AUDIO unavailable, refused twice, original error, 0 files or retained sessions");
                }
                else if ("vpn".equals(test)) {
                    try(PageVpn.Check local=PageVpn.attach(app)) {
                        profileCheck(result);
                        if (jobs==null) jobs=new PageJobs(app);
                        jobs.exercise("PHOTO",result);
                        local.verify();
                        jobs.exercise("MIXED",result);
                        local.verify();
                        result.putString("vpn","same test-only Android transport before, during and after two saved jobs");
                    }
                }
                else if ("privacy".equals(test)) profileCheck(result);
                else if ("responseEnds".equals(test)) new PageCompletion(this).run(result);
                else if ("lowOnly".equals(test)) PageLayouts.lowOnly(app,result);
                else if (test.equals("grant")) {
                    if (jobs==null) jobs=new PageJobs(app);
                    PageGuards.grant(jobs,result);
                }
                else if (test.startsWith("providers") || test.equals("guards") || test.equals("layouts") ||
                         test.equals("tiktokQuality") || test.equals("tiktokFiles")) {
                    if (jobs==null) jobs=new PageJobs(app);
                    new PageProviders(this,jobs).run(test,result);
                }
                else {
                    if (jobs==null) jobs=new PageJobs(app);
                    jobs.exercise(test,result);
                }
                android.util.Log.i("PageCheck","verified "+test);
            }
            finish(Activity.RESULT_OK,result);
        } catch(Throwable ex) {
            result.putString("error",android.util.Log.getStackTraceString(ex));
            finish(Activity.RESULT_CANCELED,result);
        }
    }

    static PageTarget custom(int count) throws Exception {
        PageProfile profile = new PageProfile("gallery","https://fixture\\.invalid/posts/([a-z0-9]+)",
            "fixture.invalid", "media.fixture.invalid", "pva", ".gallery", ".panel", ".fwd", ".back",
            ".end","img,video",".elsewhere","data-master-file");
        return new PageTarget(profile,null,SITE,count,false);
    }

    private void profileCheck(Bundle out) throws Exception {
        runOnMainSync(()->CookieManager.getInstance().setCookie(SITE,"sample=private; Path=/; Secure"));
        for(int i=1;i<=2;i++) {
            long start=SystemClock.elapsedRealtime();
            String page="<html><body><div class=gallery data-post-id=known1></div><script>"+
                "var before=[document.cookie,localStorage.getItem('key')];"+
                "document.cookie='sample=temporary; Path=/; Secure';localStorage.setItem('key','temp');"+
                "var good=!before[0]&&!before[1]&&localStorage.getItem('key')==='temp'&&innerWidth>0&&innerHeight>0;"+
                "if(good){var a=new Image();a.width=800;a.height=600;"+
                "a.src='https://media.fixture.invalid/proof.jpg';document.querySelector('.gallery').appendChild(a)}"+
                "</script></body></html>";
            if (i==1) page+="<!--"+String.join("",Collections.nCopies(4096,"bounded placeholder 0123456789012"))+"-->";
            PageSession view=PageSession.open(app,custom(0),page,"","",start+30000);
            try {
                JSONObject check=view.sample(null);
                require("known1".equals(check.optString("owner"))&&check.getJSONArray("sources").length()>0,
                    "no independently generated proof item");
                if (i==1) {
                    long begin=SystemClock.elapsedRealtime();
                    try (PageSession other=PageSession.open(app,custom(0),page,"","",begin+12000)) {
                        throw new AssertionError("concurrent slot");
                    } catch (java.io.IOException busy) {
                        long wait=SystemClock.elapsedRealtime()-begin;
                        require(wait>=3800 && wait<5000 && !PageSession.idle(),"not bounded "+wait);
                        out.putLong("queueMs",wait);
                    }
                }
            } finally { view.close(); }
            require(view.cleaned()&&PageSession.idle()&&PageSession.empty(app),"cleanup="+view.cleaned()+
                " idle="+PageSession.idle()+" empty="+PageSession.empty(app)+" dataRoot="+app.getDataDir()+
                " canonical="+app.getDataDir().getCanonicalPath());
            out.putLong("isolation"+i+"Ms",SystemClock.elapsedRealtime()-start);
        }
        String[] cookie = new String[1];
        runOnMainSync(()->cookie[0]=CookieManager.getInstance().getCookie(SITE));
        require("sample=private".equals(cookie[0]),"default cookie changed");
        out.putString("privacy","isolated twice, detached and muted, default unchanged, 0 remaining");
    }
}
