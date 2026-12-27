package com.codex.mediadownloader;

import android.app.Application;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** Non-exported, single-use, bound service. No UI, intake, records, notifications or file transfer. */
public final class PageHost extends Service {
    static final String SUFFIX="md_recovery_v1";
    static volatile boolean isolated;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final AtomicBoolean ended=new AtomicBoolean();
    private volatile PageViewport viewport;
    private volatile Messenger client;
    private String program;
    private int cursor;

    static boolean isPageProcess(Context app) {
        return (app.getPackageName()+":md_page").equals(Application.getProcessName());
    }

    @Override public void onCreate() {
        super.onCreate();
        if (!isPageProcess(this)) return;
        try {
            // This process has no startup providers and has not initialized WebView.
            WebView.setDataDirectorySuffix(SUFFIX);
            isolated=true;
        } catch(RuntimeException | LinkageError failed) { isolated=false; }
    }

    @Override public IBinder onBind(Intent intent) {
        if (!isolated || ended.get()) return null;
        return new Messenger(new Handler(Looper.getMainLooper(),message->{
            if (message.sendingUid!=android.os.Process.myUid() || message.replyTo==null || ended.get()) return true;
            if (client==null) client=message.replyTo;
            if (!client.getBinder().equals(message.replyTo.getBinder())) return true;
            int what=message.what;
            Bundle data=message.getData();
            worker.execute(()->receive(what,data));
            return true;
        })).getBinder();
    }

    private void receive(int what,Bundle data) {
        if (ended.get()) { PageWire.discard(data); return; }
        try {
            if (what==PageWire.OPEN && viewport==null) {
                String body=data.getBoolean("navigate")?null:PageWire.read(data);
                PageTarget target=PageWire.target(data);
                long deadline=Math.min(data.getLong("deadline"),SystemClock.elapsedRealtime()+30000);
                if (deadline<=SystemClock.elapsedRealtime()) throw BrowserPost.invalid();
                Map<String,String> headers=new HashMap<>();
                headers.put("Cache-Control","no-store");
                headers.put("Referrer-Policy","no-referrer");
                headers.put("Permissions-Policy","autoplay=(), camera=(), microphone=(), geolocation=()");
                String csp=data.getString("policy","");
                headers.put("Content-Security-Policy",target.profile.policy(csp));
                program=script()+"("+target.settings().put("records",data.getBoolean("records")).toString()+",";
                viewport=PageViewport.open(this,target,body,headers,data.getString("agent",""),deadline);
                PageViewport v=viewport;
                ui.post(()->{
                    if (ended.get()) return;
                    if(!v.detachedAndMuted()) { reply(PageWire.ERROR,null); return; }
                    reply(PageWire.OPEN,null);
                });
                return;
            }
            if (what!=PageWire.SAMPLE || viewport==null) throw BrowserPost.invalid();
            String command=data.getString("action","");
            if (command.length()>32768) throw BrowserPost.invalid();
            String answer=viewport.evaluate(program+(command.isEmpty()?"null":new JSONObject(command).toString())+
                ","+cursor+")");
            JSONObject frame=new JSONObject(answer);
            // A move is checked immediately. Keep any requests it generated until
            // the following observation, together with the destination's evidence.
            JSONArray fresh=new JSONArray();
            if (command.isEmpty()) {
                cursor=frame.getJSONObject("load").getInt("cursor");
                if (cursor<0 || cursor>100000) throw BrowserPost.invalid();
                for (String url:viewport.takeRequests()) fresh.put(url);
            }
            String response=new JSONObject().put("frame",frame).put("requests",fresh)
                .put("observations",viewport.requests()).toString();
            reply(PageWire.SAMPLE,response);
        } catch (PageWire.Rejected failure) { reply(PageWire.ERROR,failure.reason.name()); }
        catch (Exception | LinkageError failure) { reply(PageWire.ERROR,null); }
    }

    private String script() throws Exception {
        try (InputStream in=getAssets().open("recovery.js");
             ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            int n; byte[] chunk=new byte[8192];
            while((n=in.read(chunk))!=-1) {
                if (bytes.size()+n>64000) throw BrowserPost.invalid();
                bytes.write(chunk,0,n);
            }
            return new String(bytes.toByteArray(),StandardCharsets.UTF_8).trim();
        }
    }

    private void reply(int what,String value) {
        if (ended.get()) return;
        Message result=Message.obtain(null,what);
        Bundle data=new Bundle();
        try (SharedMemory memory=value==null?null:PageWire.put(data,value)) {
            result.setData(data);
            client.send(result);
        } catch(Exception refused) { ui.post(this::finish); }
    }

    @Override public boolean onUnbind(Intent intent) { finish(); return false; }
    @Override public void onDestroy() { super.onDestroy(); finish(); }

    private void finish() {
        if (!ended.compareAndSet(false,true)) return;
        worker.shutdownNow();
        PageViewport.closeActive();
        viewport=null;
        ui.removeCallbacksAndMessages(null);
        // Chromium retains loaded contexts until process exit. Only terminate this private, unbound worker.
        // The parent waits for Binder death before removing exactly this suffix's directories.
        if (isPageProcess(this)) android.os.Process.killProcess(android.os.Process.myPid());
    }
}
