package com.codex.mediadownloader;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.*;
import java.net.*;
import java.util.*;
import static com.codex.mediadownloader.PageCheck.require;

/** Negative controls use the same genuine renderer or the normal no-session lookup as appropriate. */
final class PageGuards {
    static void run(PageJobs jobs,Bundle out) throws Exception {
        int count=0;
        for (PageExamples example:PageExamples.all()) {
            if (!example.story) continue;
            PageTarget target=example.target(1);
            boolean video=example.video!=null&&!example.video.isEmpty();
            String document=PageProviders.document(target,Collections.singletonList(video?example.video:example.photo),video);
            for (String invalid:Arrays.asList(document.replace("root.dataset.storyId=", "root.dataset.postId="),
                    document.replace("root.dataset.storyId=", "root.dataset.storyId='different';const ignored="))) {
                long began=SystemClock.elapsedRealtime();
                try {
                    PageBrowser.read(jobs.app,target,invalid,"","",null,null,began+12000);
                    throw new AssertionError("wrong Story "+target.profile.platform);
                } catch (IOException expected) {
                    require(SystemClock.elapsedRealtime()-began<11000,"wrong Story timed out");
                    require(PageSession.empty(jobs.app)&&PageSession.idle(),"worker retained");
                    count++;
                }
            }
        }
        require(count==8,"missing Story control "+count);
        out.putString("stories",count+" rejected, including feed with same ID and another Story on each source");
        jobs.site.reset("CONTROLLED","DQAmwC00001");
        DownloadStore.Entry row=new DownloadStore.Entry(71001);
        row.shareUrl=jobs.site.url;row.state="resolving";
        int blocked=0;
        for(Exception failure:Arrays.asList(new UnknownHostException("offline"),new SocketTimeoutException(),
                new SocketException("interrupted transfer"),new javax.net.ssl.SSLException("TLS"),
                new IOException("no space"),new IOException("duplicate"),new IOException("wrong post"),
                new IOException("challenge"),new IOException("private"),new InterruptedException())) {
            try(PageEvidence evidence=new PageEvidence(row.shareUrl)) {
                try {
                    PageRecovery.lookup(jobs.app,row.shareUrl,row,null,()->{throw failure;});
                    throw new AssertionError("unexpected automatic success");
                } catch(Exception expected) {
                    require(expected==failure && !evidence.rendered && !evidence.attempted,"changed original failure");
                    blocked++;
                }
            }
        }
        require(jobs.site.primary==0 && jobs.site.embed==0 && jobs.site.received.isEmpty(),"unexpected HTML read");
        out.putString("unavailable",blocked+" preserved original failures, 0 reads, 0 sessions");
    }

    static void grant(PageJobs jobs,Bundle out) throws Exception {
        Context app=jobs.app;
        ContentResolver resolver=app.getContentResolver();
        ContentValues values=new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,"page-guard-"+UUID.randomUUID()+".png");
        values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
        Uri uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        require(uri!=null,"test image insert");
        File scratch=File.createTempFile("local-image-",".png",app.getCacheDir());
        try {
            byte[] known=jobs.site.files.get("pic1.png");
            try(OutputStream dest=resolver.openOutputStream(uri)) {dest.write(known);}
            app.grantUriPermission(app.getPackageName(),uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            DownloadStore.Entry row=new DownloadStore.Entry(71002);
            row.shareUrl=uri.toString();row.state="resolving";
            row.sourcePackage=app.getPackageManager().resolveContentProvider(uri.getAuthority(),0).packageName;
            require(SharedImageAccess.allowed(app,row.sourcePackage,uri),"grant not active");
            require(!SharedImageAccess.allowed(app,"unrelated.app",uri),"wrong source app");
            try(PageEvidence evidence=new PageEvidence(row.shareUrl)) {
                StreamResolver.Result result=PageRecovery.lookup(app,row.shareUrl,row,null,()->SharedImageAccess.resolve(app,row));
                require(result.platform.equals(SharedImageAccess.PLATFORM)&&!evidence.attempted&&!evidence.rendered,
                    "local image used recovery");
                AlbumTransfer.Selection local=SharedImageAccess.read(app,row,scratch,(r,i,n,d)->{});
                require(local.image.width==4000&&local.image.height==3000&&
                    Arrays.equals(known,java.nio.file.Files.readAllBytes(scratch.toPath())),"wrong local image");
                out.putString("grant","Android content grant, unchanged 4000x3000 original, 0 sessions");
            }
        } finally {
            app.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            resolver.delete(uri,null,null);scratch.delete();
        }
    }
}
