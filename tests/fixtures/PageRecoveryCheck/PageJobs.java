package com.codex.mediadownloader;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import static com.codex.mediadownloader.PageCheck.require;

final class PageJobs {
    final Context app;
    final PageOrigin site;
    final PageFiles files;
    private long initialOpenings;
    PageJobs(Context context) throws Exception {
        app=context;site=new PageOrigin(app);files=new PageFiles(site);
    }
    private int send(String request,int expected,int status,int retry) throws Exception {
        CountDownLatch ack=new CountDownLatch(1);
        int[] receipt=new int[2];
        Intent start=new Intent(app,PageCheck.LocalService.class).putExtra("shareUrl",site.url)
            .putExtra("expectedMediaCount",expected).putExtra("retryJobId",retry)
            .putExtra(DownloadIntake.REQUEST,request)
            .putExtra("capture.result",new ResultReceiver(new Handler(Looper.getMainLooper())) {
                @Override protected void onReceiveResult(int code,Bundle data) {
                    receipt[0]=code;receipt[1]=data.getInt("job");ack.countDown();
                }
            });
        app.startForegroundService(start);
        require(ack.await(12,TimeUnit.SECONDS)&&receipt[0]==status,"receipt "+receipt[0]+" expected "+status);
        return receipt[1];
    }

    private DownloadStore.Entry finished(int id) {
        long until=SystemClock.elapsedRealtime()+63000;
        DownloadStore.Entry row;
        do {
            SystemClock.sleep(140);
            row=DownloadStore.find(app,id);
        }while((row==null||row.isActive())&&SystemClock.elapsedRealtime()<until);
        require(row!=null && !row.isActive(),"job timeout "+id);
        return row;
    }

    private int starts(int id) throws Exception {
        File current=DiagnosticsDailyLog.file(app.getFilesDir(),DiagnosticsDailyLog.OPERATION,System.currentTimeMillis());
        int starts=0;
        for (String line:Files.readAllLines(current.toPath())) {
            require(!line.contains("test_not_for_logs"),"raw media token logged");
            if(line.contains("page.recovery")&&line.contains("job="+id+" ")&&line.contains("stage=start")) starts++;
        }
        int actual=(int)(new File(app.getFilesDir(),"test-page-openings").length()-initialOpenings);
        if (!new File(current.getPath()+".full").isFile())
            require(starts==actual,"attempts "+starts+" disagree with worker launches "+actual);
        return actual;
    }

    void exercise(String test,Bundle results) throws Exception {
        initialOpenings=new File(app.getFilesDir(),"test-page-openings").length();
        String key="DQE"+UUID.randomUUID().toString().replace("-","").substring(0,8);
        boolean reddit=test.startsWith("REDDIT");
        if(reddit) key="1"+key.substring(3,9);
        site.reset(test,key);
        boolean direct=test.startsWith("DIRECT");
        boolean passive=test.equals("PASSIVE");
        boolean album=reddit || test.matches("MIXED|PHOTOS|VIDEOS|RESUME|STALLED|DUPLICATES|DIRECT_ALBUM");
        boolean denied=test.matches("RATE|DENY|LOGIN|SIGNIN|WRONG_PAGE|REDDIT_DENY|REDDIT_RATE|REDDIT_LONG");
        boolean fail=denied||test.matches("WRONG|CHANGE|STALLED|LOOP|OPENEND|LOGIN_JS|BLOB|TIMEOUT|RENDERER|REDDIT_WRONG|NO_MUTE|CONFLICT|LATE_CONFLICT");
        File terminate=new File(app.getFilesDir(),"test-terminate-renderer");
        File lost=new File(app.getFilesDir(),"test-lost");
        if(test.equals("RENDERER")) {
            lost.delete();terminate.delete();
            require(terminate.createNewFile(),"cannot arm renderer loss");
        }
        int expected=album?3:0;
        String request=UUID.randomUUID().toString();
        long start=SystemClock.elapsedRealtime();
        int job=send(request,expected,DownloadIntake.ACCEPTED,0);
        require(job>0,"missing accepted ID");
        if(test.equals("CANCEL")) {
            long until=start+11000;
            while(PageSession.idle()&&SystemClock.elapsedRealtime()<until) SystemClock.sleep(50);
            require(!PageSession.idle(),"no active browser");
            SystemClock.sleep(1650);
            require(app.stopService(new Intent(app,PageCheck.LocalService.class)),"no service");
            until=SystemClock.elapsedRealtime()+6000;
            while(!PageSession.idle()&&SystemClock.elapsedRealtime()<until) SystemClock.sleep(50);
            require(PageSession.idle() && PageSession.empty(app),"active after stop");
            DownloadStore.Entry stopped=finished(job);
            String state=stopped.state;
            SystemClock.sleep(5200);
            DownloadStore.Entry after=DownloadStore.find(app,job);
            require(state.equals(after.state) && after.savedUri.isEmpty() && after.photos.isEmpty() &&
                after.downloadedBytes==0 && site.received.isEmpty() && state.equals("interrupted") && starts(job)==1,
                "late event after service stop "+state+" "+after.state);
            File log=DiagnosticsDailyLog.file(app.getFilesDir(),DiagnosticsDailyLog.OPERATION,System.currentTimeMillis());
            if (!new File(log.getPath()+".full").isFile()) {
                boolean timing=false;
                for (String line:Files.readAllLines(log.toPath())) {
                    if (line.contains("download.timing") && line.contains("job="+job+" state=interrupted")) timing=true;
                }
                require(timing,"interrupted job logged with stale state");
            }
            results.putString(test,"stopped, idle, 0 transfers, no late result, browser=1");
            return;
        }
        if(test.equals("RESUME")) {
            require(send(request,expected,DownloadIntake.REPLAY,0)==job,"receipt replay");
            require(send(UUID.randomUUID().toString(),expected,DownloadIntake.ACTIVE,0)==job,"double tap");
        }
        DownloadStore.Entry row=finished(job);
        try {
            int sessions=starts(job);
            if(test.equals("RESUME")) {
                require(row.state.equals("partial")&&row.photos.size()==3&&!row.photos.get(0).savedUri.isEmpty(),
                    "preserve first saved item "+row.state+" "+row.error);
                String first=row.photos.get(0).savedUri;
                require(files.photo(first,0).equals("4000x3000"),"first saved photo");
                site.interrupt=false;
                require(send(UUID.randomUUID().toString(),expected,DownloadIntake.ACCEPTED,job)==job,"same retry job");
                row=finished(job);
                require(row.photos.get(0).savedUri.equals(first)&&site.received.get("pic1.png")==1,"repeated saved item");
                sessions=starts(job);
            }
            long elapsed=SystemClock.elapsedRealtime()-start;
            String status=test+" "+row.state+" page="+site.primary+" embed="+site.embed+
                " browser="+sessions+" elapsed="+elapsed+"ms files="+site.received;
            results.putString(test,status);
            require(PageSession.idle() && PageSession.empty(app),"not cleaned "+status);
            require(site.unrelated==0,"unexpected asset "+status);
            if(fail) {
                if(test.equals("RENDERER")) {
                    require(lost.isFile() && !terminate.exists() && elapsed<18000,"renderer not terminated");
                    lost.delete();
                }
                if(test.equals("LOGIN")) require(site.primary==1,"second document fetch on login");
                if(test.equals("NO_MUTE")) require(elapsed<12000 &&
                    row.error.contains("Instagram exposed no usable public media"),"unsupported WebView changed outcome");
                if (test.equals("REDDIT_RATE")) {
                    // With no header BrowserReadWindow retains the pre-existing 2s passive retry.
                    require(elapsed>=2000 && site.primary==1,"passive retry changed "+status);
                } else if (reddit && denied) require(site.primary==0,"document fetch after refusal");
                require(row.state.equals("failed") && row.savedUri.isEmpty() && row.photos.isEmpty() &&
                    site.received.isEmpty() && sessions==(denied?0:1),"unexpected failure behavior "+status+" "+row.error);
                require(!row.error.toLowerCase(Locale.ROOT).contains("browser"),"new UI text");
                return;
            }
            String expectedId=reddit||test.equals("THREADS")?key:InstagramResolver.idFromShortcode(key);
            require(row.state.equals("complete") && row.sourceUrl.equals(site.url) &&
                row.videoId.equals(expectedId),status+" "+row.stage+" "+row.error);
            require(sessions == (direct||passive?0:test.equals("RESUME")?2:1) && site.primary==(direct||passive?1:sessions) &&
                site.embed==(direct||reddit||test.equals("STREAM_RETRY")?0:passive?1:sessions),
                "repeated lookup "+status);
            List<String> saved=new ArrayList<>();
            if (test.matches("VIDEO|SILENT|STREAM_RETRY|DIRECT_VIDEO|OBSERVED|MANIFEST|LATE_PAIR")) {
                saved.add(files.video(row.savedUri,test.equals("DIRECT_VIDEO"),test.equals("SILENT")));
            } else {
                require(row.photos.size()==(album||test.equals("UNKNOWN")||test.equals("NUMBERED")?3:1),"saved item count");
                Set<String> uris=new HashSet<>();
                for(int i=0;i<row.photos.size();i++) {
                    DownloadStore.Entry.Photo p=row.photos.get(i);
                    require(p.index==i+1 && uris.add(p.savedUri) && (direct||passive||reddit||p.sourceId.equals("frame"+(i+1))),
                        "saved child order "+i+" "+p.sourceId);
                    boolean video=test.equals("VIDEOS")||test.equals("MIXED")&&i==1;
                    saved.add(video? files.video(p.savedUri,test.equals("VIDEOS")&&i==1,false):
                        files.photo(p.savedUri,test.equals("DUPLICATES")?0:i));
                }
            }
            require(!site.received.containsKey("tiny.png")&&!site.received.containsKey("low.mp4"),
                "unnecessary full transfer "+status);
            if(test.equals("RESUME")) {
                int reads=site.primary;
                require(send(UUID.randomUUID().toString(),expected,DownloadIntake.PRESENT,0)==job,"saved duplicate");
                require(send(request,expected,DownloadIntake.REPLAY,0)==job,"original receipt after retry");
                require(site.primary==reads && starts(job)==2,"duplicate restarted transfer");
            }
            results.putString(test,status+" ordered="+saved);
        } finally {files.remove(row);}
    }
}
