package com.codex.mediadownloader;

import android.os.Bundle;
import android.os.SharedMemory;
import android.system.OsConstants;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Bounded application-private messages. Large documents never pass through a file or Binder buffer. */
final class PageWire {
    // No URLs, status text or page-provided strings travel back as an error.
    enum Failure { NAVIGATION, SIGN_IN, ERROR_PAGE, ROOT_REDIRECT, UNCONFIRMED, HTTP, LIMIT, CONNECTION,
        SECURITY, RENDERER, DEADLINE }
    static final class Rejected extends java.io.IOException {
        final Failure reason;
        boolean cleaned;
        Rejected(Failure reason) { super("Public page unavailable"); this.reason=reason; }
    }
    static final int OPEN=1, SAMPLE=2, ERROR=3;
    private static final int MAX=BrowserPageRequest.MAX_BYTES;
    private PageWire() { }

    static SharedMemory put(Bundle bundle,String text) throws Exception {
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length<1 || bytes.length>MAX) throw BrowserPost.invalid();
        if(bytes.length<=64000) { bundle.putByteArray("small",bytes); return null; }
        SharedMemory memory=SharedMemory.create("anonymous_document",bytes.length);
        try {
            ByteBuffer out=memory.mapReadWrite();
            try { out.put(bytes); } finally { SharedMemory.unmap(out); }
            if(!memory.setProtect(OsConstants.PROT_READ)) throw BrowserPost.invalid();
            bundle.putParcelable("body",memory);
            return memory;
        } catch(Exception failure) { memory.close(); throw failure; }
    }

    static String read(Bundle bundle) throws Exception {
        byte[] bytes=bundle.getByteArray("small");
        if(bytes!=null&&bytes.length<=64000) return new String(bytes,StandardCharsets.UTF_8);
        try (SharedMemory memory=bundle.getParcelable("body")) {
            if(memory==null||memory.getSize()>MAX) throw BrowserPost.invalid();
            ByteBuffer buffer=memory.mapReadOnly();
            try { return StandardCharsets.UTF_8.decode(buffer).toString(); }
            finally { SharedMemory.unmap(buffer); }
        }
    }

    static void discard(Bundle bundle) {
        if (bundle!=null) {
            SharedMemory memory=bundle.getParcelable("body");
            if (memory!=null) memory.close();
        }
    }

    static Bundle settings(PageTarget target) throws Exception {
        Bundle b=new Bundle();
        b.putString("address",target.page); b.putInt("total",target.count); b.putBoolean("story",target.story);
        PageProfile p=target.profile;
        if (target.post==null) {
            b.putString("platform",p.platform);
            b.putString("match",p.exactPath.pattern());
            b.putString("hosts",String.join(" ",p.resourceHosts));
            b.putString("assets",String.join(" ",p.assetHosts));
            b.putString("kinds",(p.photos?"p":"")+(p.videos?"v":"")+(p.albums?"a":"")+(p.stories?"s":""));
            b.putString("selectors",p.settings().toString());
        }
        return b;
    }

    static PageTarget target(Bundle b) throws Exception {
        String page=b.getString("address");
        int count=b.getInt("total"); boolean story=b.getBoolean("story");
        if (!b.containsKey("match"))
            return new PageTarget(story ? BrowserPost.exactStory(page) : BrowserPost.from(page),count,story);
        JSONObject json=new JSONObject(b.getString("selectors"));
        PageProfile p=new PageProfile(b.getString("platform"),b.getString("match"),b.getString("hosts"),
            b.getString("assets"),b.getString("kinds"),json.getString("root"),json.getString("slide"),
            json.getString("next"),json.getString("prev"),json.getString("last"),json.getString("media"),
            json.getString("omit"),json.getString("originals"));
        return new PageTarget(p,null,page,count,story);
    }
}
