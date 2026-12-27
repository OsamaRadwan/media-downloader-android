package com.codex.mediadownloader;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Emulator-only content transport. This second DEX never goes into the distributed app. */
public final class FlowHook extends BroadcastReceiver {
    static final String TAG="PageFlow";
    private static PageOrigin content;
    private static final ExecutorService setup=Executors.newSingleThreadExecutor();
    private static java.lang.ref.WeakReference<android.app.Activity> visible;
    private static void observeScreen(android.app.Application app) {
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks(){
            public void onActivityResumed(android.app.Activity activity){visible=new java.lang.ref.WeakReference<>(activity);}
            public void onActivityPaused(android.app.Activity activity){visible=null;}
            public void onActivityCreated(android.app.Activity activity,android.os.Bundle saved){}
            public void onActivityStarted(android.app.Activity activity){}
            public void onActivityStopped(android.app.Activity activity){}
            public void onActivitySaveInstanceState(android.app.Activity activity,android.os.Bundle saved){}
            public void onActivityDestroyed(android.app.Activity activity){}
        });
    }
    private static void controls(android.view.View view) {
        if(!view.isShown()) return;
        if(view instanceof android.widget.TextView) {
            String label=((android.widget.TextView)view).getText().toString();
            android.graphics.Rect rect=new android.graphics.Rect();
            if(label.matches("Downloads|Retry download|Open photo|Open in Instagram.*")&&view.getGlobalVisibleRect(rect))
                Log.i(TAG,"visible "+label+" "+rect.centerX()+" "+rect.centerY());
        }
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)controls(group.getChildAt(i));
        }
    }
    private static final AtomicInteger generation=new AtomicInteger();

    @Override public void onReceive(Context context,Intent control) {
        Context app=context.getApplicationContext();
        if(app.checkSelfPermission(android.Manifest.permission.INTERNET)==0 ||
            !android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("sdk"))return;
        String code=control.getStringExtra("code"),mode=control.getStringExtra("mode");
        if("INSPECT".equals(mode)) {
            android.app.Activity screen=visible==null?null:visible.get();
            if(screen instanceof MainActivity) controls(screen.getWindow().getDecorView());
            return;
        }
        if(code==null||!code.matches("DQAtest[0-9]{4}")||mode==null||
            !mode.matches("DIRECT_ALBUM|PHOTOS|SLOW_ALBUM|TIMEOUT|EMPTY|STOP"))return;
        PendingResult hold=goAsync();
        setup.execute(()->{
            try {
                if(content==null) {
                    observeScreen((android.app.Application)app);
                    content=new PageOrigin(app);
                }
                String url="https://www.instagram.com/p/"+code+"/";
                if(mode.equals("STOP")) {
                    if(url.equals(content.url)) {
                        boolean ok=app.stopService(new Intent(app,DownloadService.class));
                        Log.i(TAG,"STOP "+ok);
                    }
                    return;
                }
                int g=generation.incrementAndGet();
                if(mode.equals("EMPTY")) {
                    Set<String> ids=app.getSharedPreferences("offline_flow",0).getStringSet(code,Collections.emptySet());
                    for(String id:ids) {
                        DownloadStore.Entry row=DownloadStore.find(app,Integer.parseInt(id));
                        if(row==null||!url.equals(row.shareUrl))continue;
                        new PageFiles(content).remove(row);
                        NotificationManager manager=app.getSystemService(NotificationManager.class);
                        manager.cancel(row.id);manager.cancel(-row.id);
                    }
                    Log.i(TAG,"cleared fixture "+code);
                    return;
                }
                boolean inspect=control.getBooleanExtra("observeProgress",false);
                content.reset(inspect && mode.equals("PHOTOS")?"SLOW_ALBUM":mode,code);
                // Make the ordinary and recovered resolving stages observable in the shade.
                content.delayMs=mode.equals("DIRECT_ALBUM")?(inspect?14500:4000):0;
                Log.i(TAG,"ready "+code+" "+mode);
                new Thread(()->observe(app,url,code,g),"flow-observer").start();
            } catch(Throwable error) { Log.e(TAG,"fixture setup failed",error); }
            finally {hold.finish();}
        });
    }

    private boolean notice(Context app,int id) {
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        for (android.service.notification.StatusBarNotification item:manager.getActiveNotifications()) {
            if (item.getId()!=id) continue;
            android.app.Notification n=item.getNotification();
            String title=String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE));
            String description=String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT));
            if (!description.equals("Finding post media")) continue;
            android.app.NotificationChannel channel=manager.getNotificationChannel(n.getChannelId());
            Log.i(TAG,"progress "+id+" title="+title+" text="+description+
                " channel="+n.getChannelId()+" icon="+n.getSmallIcon().getResId()+
                " indeterminate="+n.extras.getBoolean(android.app.Notification.EXTRA_PROGRESS_INDETERMINATE)+
                " max="+n.extras.getInt(android.app.Notification.EXTRA_PROGRESS_MAX)+
                " actions="+(n.actions==null?0:n.actions.length)+" ongoing="+item.isOngoing()+
                " silent="+(channel!=null&&channel.getSound()==null&&!channel.shouldVibrate())+
                " opens="+(n.contentIntent!=null&&app.getPackageName().equals(n.contentIntent.getCreatorPackage())));
            return true;
        }
        return false;
    }

    private void observe(Context app,String url,String code,int g) {
        String previous="";
        long end=SystemClock.elapsedRealtime()+110000;
        boolean active=false, progress=false;
        try {
            int id=0;
            while(g==generation.get()&&SystemClock.elapsedRealtime()<end) {
                SystemClock.sleep(140);
                if(id==0) {
                    for(DownloadStore.Entry r:DownloadStore.list(app))
                        if(url.equals(r.shareUrl)) {id=r.id;break;}
                    if(id==0) continue;
                    Set<String> tracked=new HashSet<>(app.getSharedPreferences("offline_flow",0)
                        .getStringSet(code,Collections.emptySet()));
                    tracked.add(String.valueOf(id));
                    app.getSharedPreferences("offline_flow",0).edit().putStringSet(code,tracked).apply();
                }
                DownloadStore.Entry row=DownloadStore.find(app,id);
                if(row==null) continue;
                active|=row.isActive()||content.primary>0;
                if(!active)continue;
                String event="job="+id+" expected="+row.expectedMediaCount+" "+row.state+" "+row.stage;
                if(!event.equals(previous))Log.i(TAG,event);
                previous=event;
                if (!progress && "resolving".equals(row.state)) progress=notice(app,id);
                if(row.isActive())continue;
                List<String> decoded=new ArrayList<>();
                if(row.state.equals("complete")) {
                    PageFiles files=new PageFiles(content);
                    for(int i=0;i<row.photos.size();i++) decoded.add(files.photo(row.photos.get(i).savedUri,i));
                    if(decoded.size()!=3)throw new AssertionError("missing children");
                }
                Log.i(TAG,"end "+id+" "+row.state+" refs="+content.primary+"/"+content.embed+
                    " files="+decoded+" error="+row.error);
                return;
            }
        } catch(Throwable failed) {Log.e(TAG,"verification failed",failed);}
    }
}
