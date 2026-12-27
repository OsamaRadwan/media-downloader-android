package com.codex.mediadownloader;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONObject;
import org.json.JSONArray;

/** Test transport lives only in the offline instrumentation package. No device or system proxy is used. */
final class PageOrigin {
    static void require(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
    final Context app;
    final Map<String,byte[]> files=new HashMap<>();
    final Map<String,String> mapped=new HashMap<>();
    final Map<String,Integer> received=new HashMap<>();
    final List<String> inspected=new ArrayList<>();
    final int[][] size={{4000,3000},{1600,1200},{2048,1536}};
    final int[] pixel={0xff1144aa,0xff883311,0xff22aa66};
    String mode, code, url, template, fixture,attachment;
    boolean interrupt;
    int primary,embed,unrelated,delayMs;
    PageOrigin(Context context) throws Exception {
        app=context;
        template=new String(read(app.getAssets().open("gallery.js")),StandardCharsets.UTF_8);
        for (String name:new String[]{"high.mp4","low.mp4","other.mp4","matching.m4a","wrong.m4a","neighbor.mp4","silent.mp4"})
            files.put(name,read(app.getAssets().open(name)));
        files.put("tiny.png",image(320,240,0xffaaaaaa));
        for(int i=0;i<3;i++) files.put("pic"+(i+1)+".png",image(size[i][0],size[i][1],pixel[i]));
        URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL url) { return new Local(url); }
        }:null);
    }

    static byte[] read(InputStream raw) throws IOException {
        try(InputStream in=raw; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[32768]; int n;
            while((n=in.read(buf))!=-1) out.write(buf,0,n);
            return out.toByteArray();
        }
    }
    static byte[] image(int w,int h,int color) {
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try {
            b.eraseColor(color); ByteArrayOutputStream out=new ByteArrayOutputStream();
            require(b.compress(Bitmap.CompressFormat.PNG,100,out),"generate photo");
            return out.toByteArray();
        } finally { b.recycle(); }
    }
    void reset(String name,String postCode) {
        fixture=null;attachment=null;mapped.clear();inspected.clear();
        mode=name;code=postCode;url="https://www.instagram.com/p/"+code+"/";
        primary=embed=unrelated=0;received.clear();interrupt="RESUME".equals(name);
        if(name.equals("THREADS")) {
            // The page is usable even though the separate native embed is empty. It must be
            // preserved, inspected once and never fetched again by the passive reader.
            url="https://www.threads.com/@fixture/post/"+code;
            fixture="<html><head><link rel='canonical' href='"+url+"'></head><body><script>"+
                "setTimeout(()=>{const a=document.createElement('article');a.dataset.postId=location.pathname.split('/').pop();"+
                "document.body.appendChild(a);const i=new Image(4000,3000);i.dataset.childId='frame1';"+
                "i.src=['https:','','media.'+'cdninstagram.com','pic1.png'].join('/');a.appendChild(i);},125)"+
                "</script></body></html>";
        }
        if(name.startsWith("REDDIT")) {
            url="https://www.reddit.com/comments/"+code+"/";
            mapped.put("https://i.redd.it/albumfirst.png","pic1.png");
            mapped.put("https://i.redd.it/albumsecond.png","pic2.png");
            mapped.put("https://i.redd.it/albumthird.png","pic3.png");
            String id=name.endsWith("WRONG")?"876ds53":code;
            String first="<shreddit-post id='t3_"+id+"' style='display:block;width:360px;height:300px' "+
                "post-type='gallery' permalink='/comments/"+id+"/'><gallery-carousel data-count='3' post-id='t3_"+id+"'>";
            StringBuilder list=new StringBuilder(first);
            int i=0;
            for(String item:new String[]{"first","second","third"})
                list.append("<li slot='page-"+(++i)+"'><img src='https://i.redd.it/album"+item+".png'></li>");
            list.append("</gallery-carousel></shreddit-post>");
            String data=Base64.getEncoder().encodeToString(list.toString().getBytes(StandardCharsets.UTF_8));
            fixture="<html><head><link rel='canonical' href='"+url+"'></head><body><script>"+
                "setTimeout(()=>document.body.innerHTML=atob('"+data+"'),90);</script></body></html>";
        }
    }
    private String direct(boolean album,boolean video) {
        try {
            JSONObject post=new JSONObject().put("pk",InstagramResolver.idFromShortcode(code)).put("code",code);
            if (mode.equals("AUTHOR_ALBUM"))
                post.put("user",new JSONObject().put("username","sample.creator").put("pk","7722"));
            JSONArray all=new JSONArray();
            if(video) {
                post.put("media_type",2).put("original_width",960).put("original_height",540)
                    .put("video_versions",new JSONArray().put(new JSONObject()
                        .put("width",960).put("height",540).put("url","https://media.cdninstagram.com/other.mp4")));
            } else {
                for(int i=0;i<(album?3:1);i++) {
                    JSONObject item=album?new JSONObject().put("pk","374123456789012345"+i):post;
                    item.put("media_type",1).put("original_width",size[i][0]).put("original_height",size[i][1])
                        .put("image_versions2",new JSONObject().put("candidates",new JSONArray().put(new JSONObject()
                            .put("width",size[i][0]).put("height",size[i][1])
                            .put("url","https://media.cdninstagram.com/pic"+(i+1)+".png"))));
                    all.put(item);
                }
                if(album)post.put("media_type",8).put("carousel_media_count",3).put("carousel_media",all);
            }
            return "<script data-sjs>"+new JSONObject().put("xig_polaris_media",
                new JSONObject().put("if_not_gated_logged_out",post))+"</script>";
        } catch(Exception invalid) {throw new AssertionError(invalid);}
    }
    String html() {
        if(fixture!=null) return fixture;
        String head="<html><head><link rel='canonical' href='"+url+"'></head><body>";
        if(mode.equals("AUTHOR_ALBUM")) return head.replace("</head>","<meta property='og:url' content='"+
            url.replace("/p/","/sample.creator/p/")+"'></head>")+direct(true,false)+"</body></html>";
        if(mode.startsWith("DIRECT"))return head+direct(mode.equals("DIRECT_ALBUM"),mode.equals("DIRECT_VIDEO"))+"</body></html>";
        if(mode.equals("PASSIVE")) return head+"<article data-post-id='"+code+"'>"+
            "<img itemprop='contentUrl' width='4000' height='3000' src='https://media.cdninstagram.com/pic1.png'>"+
            "</article><script>document.body.replaceChildren()</script></body></html>";
        if(mode.equals("STREAM_RETRY"))return head+direct(false,true).replace("other.mp4","silent.mp4")+
            "<script>"+template.replace("__CASE__","VIDEO")+"</script></body></html>";
        if (mode.equals("LOGIN")) return head+"<form action='/login'><input type='password'></form></body></html>";
        if (mode.equals("WRONG_PAGE")) return head.replace(code,"BadCode")+"<script>void 0</script></body></html>";
        String document=head+"<script>"+template.replace("__CASE__",mode)+"</script></body></html>";
        require(!document.contains("https://media.")&&!document.contains("<video")&&!document.contains("<img"),"JS-only input");
        return document;
    }

    final class Local extends HttpURLConnection {
        String mime,range,redirect;
        int offset,length;
        byte[] data;
        Local(URL url) { super(url); }
        @Override public synchronized int getResponseCode() {
            if(responseCode!=-1) return responseCode;
            String address=url.toExternalForm();
            if(mode.startsWith("REDDIT") && address.startsWith("https://www.reddit.com/by_id/t3_"+code+".json")) {
                if(mode.equals("REDDIT_DENY")) return responseCode=403;
                if(mode.equals("REDDIT_RATE")||mode.equals("REDDIT_LONG")) return responseCode=429;
                mime="application/json"; data="<html></html>".getBytes(StandardCharsets.UTF_8);length=data.length;
                return responseCode=200;
            }
            boolean child=address.equals(PageOrigin.this.url+(mode.equals("THREADS")?"/embed":"embed/"));
            if (address.equals(PageOrigin.this.url) || child) {
                if (child) embed++; else primary++;
                if(!child && delayMs>0)android.os.SystemClock.sleep(delayMs);
                if(mode.equals("RATE")) return responseCode=429;
                if(mode.equals("SIGNIN")) {
                    redirect="https://www.instagram.com/accounts/login/";
                    return responseCode=302;
                }
                if(mode.equals("DENY")) return responseCode=403;
                mime="text/html"; data=(child?(attachment==null?"<html></html>":attachment):html()).getBytes(StandardCharsets.UTF_8);
                length=data.length;return responseCode=200;
            }
            String name=mapped.get(address);
            if (name!=null) inspected.add(name);
            if ("EXPIRED_PLAY".equals(mode) && "other.mp4".equals(name)) return responseCode=404;
            if ("MIRROR_PLAY".equals(mode) && "expired.mp4".equals(name)) return responseCode=404;
            if(name==null && url.getHost().equals("media.cdninstagram.com")) name=url.getPath().substring(1);
            if(name==null || !files.containsKey(name) ||
                name.equals("wrong.m4a") || name.equals("neighbor.mp4")) {
                ++unrelated;return responseCode=404;
            }
            if(interrupt && (name.equals("pic2.png")||name.equals("pic3.png")||
                (name.equals("tiny.png")&&received.containsKey("pic1.png")))) return responseCode=404;
            mime=name.endsWith(".png")?"image/png":name.endsWith(".m4a")?"audio/mp4":"video/mp4";
            data=files.get(name);length=data.length;
            String bytes=getRequestProperty("Range");
            if(bytes!=null&&bytes.startsWith("bytes=")) {
                String[] limits=bytes.substring(6).split("-",-1);
                offset=limits[0].isEmpty()?Math.max(0,length-Integer.parseInt(limits[1])):Integer.parseInt(limits[0]);
                int last=limits[0].isEmpty()||limits[1].isEmpty()?length-1:Math.min(length-1,Integer.parseInt(limits[1]));
                if (offset>last) return responseCode=416;
                length=last-offset+1;
                range="bytes "+offset+"-"+last+"/"+data.length;
                return responseCode=206;
            }
            if("GET".equals(getRequestMethod())) received.merge(name,1,Integer::sum);
            return responseCode=200;
        }
        @Override public InputStream getInputStream() throws IOException {
            if(getResponseCode()>=300) throw new IOException("fixture denied");
            return new ByteArrayInputStream(data,offset,length);
        }
        @Override public String getHeaderField(String key) {
            if ("retry-after".equalsIgnoreCase(key) && mode.equals("REDDIT_LONG")) return "60";
            if ("content-type".equalsIgnoreCase(key)) return mime;
            if ("content-length".equalsIgnoreCase(key)) return Integer.toString(length);
            if ("content-range".equalsIgnoreCase(key)) return range;
            if ("location".equalsIgnoreCase(key)) return redirect;
            return null;
        }
        @Override public String getContentType() {return mime;}
        @Override public long getContentLengthLong(){return length;}
        @Override public int getContentLength(){return length;}
        @Override public boolean usingProxy(){return false;}
        @Override public void connect(){}
        @Override public void disconnect(){}
    }
}
