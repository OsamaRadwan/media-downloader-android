package com.codex.mediadownloader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import static com.codex.mediadownloader.PageOrigin.require;

/** Read the actual files via their saved URIs. Do not take resolver dimensions as evidence. */
final class PageFiles {
    final Context app;
    final PageOrigin origin;
    PageFiles(PageOrigin site) {app=site.app; origin=site;}

    String photo(String url,int position) throws Exception {
        byte[] bytes=PageOrigin.read(app.getContentResolver().openInputStream(Uri.parse(url)));
        Bitmap decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        require(decoded!=null,"image decoding");
        try {
            int w=decoded.getWidth(),h=decoded.getHeight();
            require(w==origin.size[position][0]&&h==origin.size[position][1]&&
                decoded.getPixel(w/2,h/2)==origin.pixel[position],"wrong photo "+position+" "+w+"x"+h);
            return w+"x"+h;
        } finally { decoded.recycle(); }
    }

    String video(String saved,boolean other,boolean silent) throws Exception {
        Uri uri=Uri.parse(saved);
        MediaMetadataRetriever reader=new MediaMetadataRetriever();
        int w=other?960:1920,h=other?540:1080;
        try {
            reader.setDataSource(app,uri);
            Bitmap frame=reader.getFrameAtTime(500000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            require(frame!=null,"no video frame");
            try {
                require(frame.getWidth()==w&&frame.getHeight()==h,"wrong decoded size "+frame.getWidth()+"x"+frame.getHeight());
                int rgb=frame.getPixel(w/2,h/2);
                require(other?android.graphics.Color.green(rgb)>90:android.graphics.Color.blue(rgb)>180,"neighbor video");
            } finally { frame.recycle(); }
        } finally { reader.release(); }
        String source=other?"other.mp4":silent?"silent.mp4":"high.mp4";
        require(Arrays.equals(known(source,"video/"),samples(uri,null,"video/")),"video bytes changed");
        byte[] audio=samples(uri,null,"audio/");
        if (silent) require(audio==null,"fake audio");
        else require(audio!=null && Arrays.equals(known(other?source:"matching.m4a","audio/"),audio) &&
            !Arrays.equals(known("wrong.m4a","audio/"),audio),"audio sample digest mismatch");
        return w+"x"+h+(silent?" silent":" matched audio");
    }

    String export(String saved) throws Exception {
        Uri uri=Uri.parse(saved);
        MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try {
            reader.setDataSource(app,uri);
            Bitmap frame=reader.getFrameAtTime(500000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            require(frame!=null,"no fallback frame");
            try {
                require(frame.getWidth()==1280 && frame.getHeight()==720 &&
                    android.graphics.Color.red(frame.getPixel(640,360))>180,"wrong export");
            } finally {frame.recycle();}
        } finally {reader.release();}
        for (String type:new String[]{"video/","audio/"})
            require(Arrays.equals(known("low.mp4",type),samples(uri,null,type)),"export sample mismatch");
        return "1280x720 matched audio";
    }

    private byte[] known(String name,String kind) throws Exception {
        File input=new File(app.getCacheDir(),"known-"+name);
        try {
            try(FileOutputStream out=new FileOutputStream(input)){out.write(origin.files.get(name));}
            return samples(null,input,kind);
        } finally {input.delete();}
    }

    private byte[] samples(Uri uri,File path,String kind) throws Exception {
        MediaExtractor reader=new MediaExtractor();
        try {
            if (uri!=null) reader.setDataSource(app,uri,null);else reader.setDataSource(path.getAbsolutePath());
            int selected=-1;
            for(int i=0;i<reader.getTrackCount();i++) {
                String mime=reader.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime!=null&&mime.startsWith(kind)) {require(selected==-1,"duplicate track");selected=i;}
            }
            if(selected==-1)return null;
            reader.selectTrack(selected);
            int n=0;
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            ByteBuffer data=ByteBuffer.allocate(1000000);
            do {
                data.clear();
                int bytes=reader.readSampleData(data,0);
                if(bytes<0) break;
                digest.update(data.array(),0,bytes);n++;
            } while(reader.advance());
            require(n>=40,"missing track samples");
            return digest.digest();
        } finally {reader.release();}
    }

    void remove(DownloadStore.Entry row) {
        if(!row.savedUri.isEmpty()) app.getContentResolver().delete(Uri.parse(row.savedUri),null,null);
        for (DownloadStore.Entry.Photo p:row.photos) if(!p.savedUri.isEmpty())
            app.getContentResolver().delete(Uri.parse(p.savedUri),null,null);
        DownloadStore.delete(app,row.id);
    }
}
