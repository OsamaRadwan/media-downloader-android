package com.codex.mediadownloader;

import android.content.Context;
import android.os.SystemClock;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** Coordinates one worker-side attempt. No UI side effects, downloads, logging of page data or retries. */
final class PageBrowser {
    static final long MAX_MS=26000;
    private PageBrowser() { }

    static Result read(Context context,PageTarget target,String document,String policy,String agent,
                       Result earlier,Trace trace,long deadline) throws Exception {
        return read(context,target,document,policy,agent,earlier,trace,deadline,null);
    }

    static Result read(Context context,PageTarget target,String document,String policy,String agent,
                       Result earlier,Trace trace,long deadline,BrowserReplacements.Video replacement) throws Exception {
        long began=SystemClock.elapsedRealtime();
        PageSequence sequence=new PageSequence(target,earlier,replacement);
        PageSession session=null;
        boolean handedOff=false,cleaned=false;
        int count=0,samples=0;
        String reason="open";
        if (trace!=null) trace.event("page.recovery","source="+target.profile.platform+
            " stage=start expected="+target.count+" mode="+(document==null?"navigate":"replay"));
        try {
            session=PageSession.open(context,target,document,policy,agent,Math.min(deadline,began+MAX_MS),earlier==null);
            Result verified=null;
            JSONObject card=null;
            String priorRecord="";
            boolean waitingForStream=false;
            long firstCard=0;
            while (session.remaining()>0 && ++samples<=200) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
                JSONObject frame=session.sample(null);
                reason=category(frame);
                // A server shell can report an empty post long before the page
                // asynchronously fills it. Keep the original global deadline.
                if (frame.optBoolean("stop")) throw BrowserPost.invalid();
                if (!session.load.ready()) {
                    priorRecord=""; card=null;
                    reason="loading";
                    Thread.sleep(Math.min(180,Math.max(0,session.remaining())));
                    continue;
                }
                boolean settled=session.load.settled();
                if (frame.has("record") && target.post!=null && !target.story && earlier==null &&
                    sequence.size()==0 && !frame.optBoolean("stop")) {
                    sequence.verifyPage(frame);
                    String current=frame.getJSONObject("record").toString();
                    if (!current.equals(priorRecord)) {
                        waitingForStream=false;
                        priorRecord=current; firstCard=SystemClock.elapsedRealtime();
                    } else if (waitingForStream) {
                        reason="quality";
                    } else if (settled && SystemClock.elapsedRealtime()-firstCard>=950) {
                        Result result=readRecord(target,frame.getJSONObject("record"));
                        if (replacement==null || replacement.accepts(result.candidates)) {
                            verified=result;
                            break;
                        }
                        // Keep the same view and deadline. Re-parse only if its listing changes.
                        waitingForStream=true;
                        reason="quality";
                    }
                    Thread.sleep(Math.min(180,Math.max(0,session.remaining())));
                    continue;
                }
                priorRecord="";
                if (target.post!=null && target.post.link!=null && target.post.link.source==PublicSource.REDDIT &&
                        frame.has("card") && sequence.size()==0) {
                    sequence.verifyPage(frame);
                    JSONObject current=frame.getJSONObject("card");
                    if(card==null || !card.toString().equals(current.toString())){
                        card=current; firstCard=SystemClock.elapsedRealtime();
                    } else if (settled && SystemClock.elapsedRealtime()-firstCard>=950) break;
                    Thread.sleep(Math.min(180,Math.max(0,session.remaining())));
                    continue;
                }
                card=null;
                PageSequence.Step step=sequence.observe(frame,session.observed(),SystemClock.elapsedRealtime(),settled);
                if (step==PageSequence.Step.COMPLETE) {
                    verified=sequence.finish(earlier);
                    break;
                }
                if (step!=PageSequence.Step.WAIT &&
                    !session.sample(sequence.command()).optBoolean("moved")) throw BrowserPost.invalid();
                long left=session.remaining();
                if (left>0) Thread.sleep(Math.min(180,left));
            }
            if ((verified==null && (card==null || samples>200)) || session.remaining()<=0) throw BrowserPost.invalid();
            session.close();
            if (!session.cleaned() || Thread.currentThread().isInterrupted()) throw BrowserPost.invalid();
            if (card!=null) verified=RedditPublicBrowser.fromCard(target,card);
            count=verified.isAlbum()?verified.albumItems.size():1;
            handedOff=true;
            return verified;
        } catch (PageWire.Rejected failed) {
            reason=failed.reason.name().toLowerCase(java.util.Locale.ROOT);
            cleaned=failed.cleaned;
            throw failed;
        } finally {
            if (session!=null) session.close();
            if (trace!=null) trace.event("page.recovery","source="+target.profile.platform+
                " stage="+(handedOff?"matched":"unavailable")+" items="+(handedOff?count:sequence.size())+
                " moves="+sequence.moves()+" requests="+(session==null?0:session.requests())+
                " cleaned="+(session!=null?session.cleaned():cleaned)+" elapsedMs="+(SystemClock.elapsedRealtime()-began)+
                " samples="+samples+" reason="+(handedOff?"complete":reason)+
                (session==null?"":session.load.timing(began)));
            if (trace!=null && session!=null) trace.event("page.streams",
                "source="+target.profile.platform+" "+session.load.summary()+
                (replacement==null?"":replacement.summary()));
        }
    }

    private static String category(JSONObject frame) {
        switch (frame.optString("reason")) {
            case "access": return "access";
            case "unavailable": return "unavailable";
            case "root": return "root";
            case "position": return "position";
            case "loading": return "loading";
            case "ambiguous": return "ambiguous";
            case "media": return "media";
            default: return frame.has("record")?"record":frame.optBoolean("stop")?"conflict":"validation";
        }
    }

    // Only structured data explicitly supplied by the current player/post may supplement
    // the live DOM. The existing strict media parsers are read-only here.
    static Result readRecord(PageTarget target,JSONObject record) throws Exception {
        if (target.post==null || target.story) throw BrowserPost.invalid();
        Result result;
        switch(target.profile.platform) {
            case "youtube":
                if (!target.supports(true)) throw BrowserPost.invalid();
                result=YouTubeVideo.parse(YouTubeLinks.parse(target.page),record).result(0);
                break;
            case "instagram":
                BrowserInstagram album=new BrowserInstagram(target.post,target.count);
                album.inspect(record.toString());
                result=album.result();
                break;
            case "threads":
                result=BrowserThreads.read(target.post,record.toString());
                break;
            default: throw BrowserPost.invalid();
        }
        if (PageOutcome.media(result,target.count)!=PageOutcome.COMPLETE ||
            !target.profile.platform.equals(result.platform) || !target.mediaId.equals(result.videoId) ||
            !target.matches(result.pageUrl)) throw BrowserPost.invalid();
        for (Candidate c:result.candidates) if (!target.permits(c.url,true) ||
            !c.audioUrl.isEmpty() && !target.permits(c.audioUrl,true)) throw BrowserPost.invalid();
        return result;
    }
}
