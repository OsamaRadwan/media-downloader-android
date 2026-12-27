package com.codex.mediadownloader;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.WebView;
import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

/** Fixture-only fault injection. No such application, switch, or reflection ships in Media Downloader. */
public final class PageTestApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        if (!PageHost.isPageProcess(this)) return;
        // Count actual disposable processes even if the production diagnostics limit was reached.
        try (java.io.FileOutputStream out=openFileOutput("test-page-openings",MODE_APPEND)) {
            out.write(1);
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        File flag=new File(getFilesDir(),"test-terminate-renderer");
        if (!flag.exists()) return;
        long end=SystemClock.elapsedRealtime()+12000;
        Handler ui=new Handler(Looper.getMainLooper());
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    if (!flag.exists() || SystemClock.elapsedRealtime()>end) return;
                    Field owner=PageViewport.class.getDeclaredField("ACTIVE");owner.setAccessible(true);
                    PageViewport session=(PageViewport)((AtomicReference<?>)owner.get(null)).get();
                    Field field=PageViewport.class.getDeclaredField("view");field.setAccessible(true);
                    WebView view=session==null?null:(WebView)field.get(session);
                    if(view==null || view.getProgress()!=100 || view.getUrl()==null ||
                            view.getWebViewRenderProcess()==null) {
                        ui.postDelayed(this,100);
                        return;
                    }
                    if(view.getWebViewRenderProcess().terminate()) {
                        new File(getFilesDir(),"test-lost").createNewFile();
                        flag.delete();
                    }
                } catch(Exception e) {android.util.Log.e("PageCheck","fault injection failed",e);}
            }
        },200);
    }
}
