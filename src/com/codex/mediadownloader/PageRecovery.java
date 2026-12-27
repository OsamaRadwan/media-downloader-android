package com.codex.mediadownloader;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.webkit.WebSettings;
import java.io.IOException;
import java.net.CookieHandler;
import static com.codex.mediadownloader.StreamResolver.*;

/** Resolver decorator only. Never writes to Downloads, touches a notification or submits another request. */
final class PageRecovery implements BrowserFallback.Reader {
    interface Lookup { Result run() throws Exception; }
    private final Context context;
    private final PageEvidence job;
    private final Trace trace;
    private BrowserPageRequest response;
    private String agent="";
    private long deadline;
    private boolean retained;

    private PageRecovery(Context context,PageEvidence scope,Trace trace) {
        this.context=context; this.job=scope; this.trace=trace;
    }

    private boolean connected() {
        try {
            ConnectivityManager manager=context.getSystemService(ConnectivityManager.class);
            NetworkCapabilities network=manager.getNetworkCapabilities(manager.getActiveNetwork());
            return network!=null && network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException unavailable) { return false; }
    }

    static Result lookup(Context app,String link,DownloadStore.Entry row,Trace trace,Lookup resolver)
            throws Exception {
        PageEvidence scope=PageEvidence.current();
        MediaLinks.Resolver type=MediaLinks.resolver(link);
        if (scope==null || type==null || type==MediaLinks.Resolver.SHARED_IMAGE) return resolver.run();
        PageRecovery fallback=new PageRecovery(app,scope,trace);
        Result earlier=null;
        Exception original=null;
        int expected=Math.max(row.expectedMediaCount,row.photos.size());
        scope.expected=expected;
        try {
            scope.observing=true;
            try { earlier=resolver.run(); }
            catch (Exception failed) { original=failed; }
            finally { scope.observing=false; }
            PageOutcome outcome=original==null ? PageOutcome.media(earlier,expected) : PageOutcome.failure(original);
            if (outcome==PageOutcome.COMPLETE) return earlier;
            if (!row.isStory() && row.photos.isEmpty() && row.savedUri.isEmpty() &&
                "resolving".equals(row.state) && !scope.stopped && !scope.attempted && !scope.rendered &&
                !scope.cancelled && !Thread.currentThread().isInterrupted()) {
                boolean layout=type==MediaLinks.Resolver.THREADS && PageOutcome.layoutMiss("threads",original);
                boolean expired=PageOutcome.lookupExpired(original) && fallback.connected();
                if (layout || expired) {
                    outcome=PageOutcome.MISSING;
                    if (trace!=null) trace.event("page.recovery","stage=eligible reason="+
                        (layout?"missing_layout":"lookup_deadline"));
                }
            }
            if (outcome==PageOutcome.CANCELLED && scope.rendered) scope.cancelled=true;
            if (scope.stopped || scope.attempted || scope.rendered || scope.cancelled || outcome==PageOutcome.CONFLICT ||
                outcome==PageOutcome.PAUSED && BrowserReadWindow.delay(original)<=0 ||
                outcome==PageOutcome.CANCELLED || outcome==PageOutcome.DENIED || outcome==PageOutcome.UNSUPPORTED ||
                !"resolving".equals(row.state) || !row.shareUrl.isEmpty() && !row.shareUrl.equals(link)) {
                scope.stopped=true;
                if (original!=null) throw original;
                throw new IOException("The source post no longer matches this download");
            }
            if (original==null) original=new IOException(expected>1 ?
                "The public link did not provide all the visible post items" : "No original media for this post");
            scope.attempted=true;
            fallback.deadline=SystemClock.elapsedRealtime()+PageBrowser.MAX_MS;
            try {
                Result recovered=fallback.complete(link,row,expected,earlier,original,outcome);
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
                return recovered;
            } catch (InterruptedException stopped) {
                scope.cancelled=true; Thread.currentThread().interrupt(); throw stopped;
            } catch (Exception | LinkageError unavailable) {
                if (Thread.currentThread().isInterrupted()) scope.cancelled=true;
                // Keep the original error, including any previous provider-specific access or retry outcome.
                if (!scope.cancelled && earlier!=null &&
                    outcome==PageOutcome.INCOMPLETE && row.expectedMediaCount>1 &&
                    ("instagram".equals(earlier.platform) || "youtube".equals(earlier.platform) ||
                    "facebook".equals(earlier.platform) || PublicSource.platform(earlier.platform)!=null)) return earlier;
                throw original;
            }
        } finally {
            // Keep the exact response by reference only for the existing Instagram quality pass.
            // A transfer that succeeds discards it when this job's lease closes.
            if (earlier==null || earlier.isAlbum() || !"instagram".equals(earlier.platform) ||
                scope.rendered || scope.stopped || scope.cancelled || row.isStory()) scope.forget();
        }
    }

    private Result complete(String link,DownloadStore.Entry row,int expected,Result earlier,
                            Exception original,PageOutcome outcome) throws Exception {
        boolean story=row.isStory();
        BrowserPost post=story?BrowserPost.exactStory(link):BrowserPost.from(link);
        if (earlier!=null) {
            if (!post.platform.equals(earlier.platform) || !post.alias() &&
                    (!post.mediaId().equals(earlier.videoId) ||
                     !(story?post.url.equals(earlier.pageUrl):post.matches(earlier.pageUrl))))
                throw BrowserPost.invalid();
        }
        boolean retry=!row.photos.isEmpty();
        if (story || retry) {
            // A Story has no generic article fallback. Retained files require an exact item list.
            if (outcome==PageOutcome.PAUSED || !BrowserFallback.permitted(original,false,0) ||
                story && (expected>1 || post.alias()) || retry && row.videoId.isEmpty()) throw original;
            response=load(post);
        } else {
            // Both eligibility checks must see a structural gap. Keep the original for the job's
            // error path and never replace an actual status, access denial or nested exception.
            Exception gap=PageOutcome.layoutMiss(post.platform,original)?
                new IOException("Missing post container"):original;
            try {
                Result staticMedia=BrowserFallback.recover(link,row,null,trace,gap,this);
                PageOutcome staticState=PageOutcome.media(staticMedia,expected);
                if (staticState==PageOutcome.COMPLETE) {
                    verify(post,staticMedia,row,expected);
                    return staticMedia;
                }
                if (staticState==PageOutcome.CONFLICT) throw BrowserPost.invalid();
                if (earlier==null) earlier=staticMedia;
            } catch (Exception noStaticAnswer) {
                if (noStaticAnswer!=gap || response==null) throw noStaticAnswer;
            }
        }
        if (outcome==PageOutcome.PAUSED || job.rendered || job.stopped || response==null ||
            !response.canRender() || Thread.currentThread().isInterrupted()) throw original;
        if (!post.platform.equals(response.post.platform) || response.post.alias() ||
            !post.alias() && !post.key.equals(response.post.key)) throw BrowserPost.invalid();
        PageTarget target=new PageTarget(response.post,expected,story);
        if (!row.videoId.isEmpty() && !row.videoId.equals(target.mediaId)) throw BrowserPost.invalid();
        if (earlier!=null && !earlier.videoId.equals(target.mediaId)) throw BrowserPost.invalid();
        PageOutcome document=PageOutcome.document(target,response.html);
        if (document!=PageOutcome.DYNAMIC && document!=PageOutcome.ALBUM_ONLY) throw original;
        if (retry && !story) {
            Result cached=null;
            try { cached=response.media(expected); } catch (Exception gap) { /* same document below */ }
            if (cached!=null && PageOutcome.media(cached,expected)==PageOutcome.COMPLETE) {
                verify(post,cached,row,expected);
                return cached;
            }
        }
        if (document==PageOutcome.ALBUM_ONLY) throw original;
        if (!story && earlier==null && !job.embedded.isEmpty()) {
            PageOutcome embed=PageOutcome.document(target,job.embedded);
            if (embed==PageOutcome.DENIED || embed==PageOutcome.CONFLICT) throw original;
            Result attached=null;
            try { attached=BrowserDocument.embedded(response.post,job.embedded,expected); }
            catch (Exception noRecord) { /* No standalone, complete record in the embed. */ }
            if (trace!=null) trace.event("browser.fallback","stage=embed result="+
                (attached==null?"empty":"record")+" items="+(attached==null?0:attached.albumItems.size()));
            if (PageOutcome.media(attached,expected)==PageOutcome.COMPLETE) {
                verify(post,attached,row,expected);
                job.transferring(attached);
                return attached;
            }
        }
        if (earlier==null && !story && expected>1) {
            // A verified partial listing can supply variants but can never satisfy the count on its own.
            try { earlier=response.media(0); } catch (Exception noPartial) { /* A JS-only shell. */ }
            if (earlier!=null && earlier.albumItems.size()>expected) throw BrowserPost.invalid();
        }
        boolean navigate=earlier==null && retained &&
            PageOutcome.needsNavigation(target,response.html,original);
        Result result=render(target,earlier,deadline,navigate,null);
        verify(post,result,row,expected);
        job.transferring(result);
        return result;
    }

    private static void verify(BrowserPost post,Result result,DownloadStore.Entry row,int count) throws Exception {
        if (!post.platform.equals(result.platform) || !post.alias() && !post.mediaId().equals(result.videoId) ||
            !row.videoId.isEmpty() && !row.videoId.equals(result.videoId) ||
            count>1 && result.albumItems.size()!=count || row.isStory() &&
            (result.albumItems.size()>1 || !post.url.equals(result.pageUrl))) throw BrowserPost.invalid();
        if (post.link!=null) PublicResolver.validate(post.link,result,count);
        if (!row.photos.isEmpty()) {
            if (row.photos.size()!=result.albumItems.size()) throw BrowserPost.invalid();
            for (int i=0;i<row.photos.size();i++) {
                DownloadStore.Entry.Photo saved=row.photos.get(i);
                AlbumItemIdentity.validate(result.albumItems.get(i),saved.index,saved.kind,saved.sourceId);
            }
        }
    }

    @Override public BrowserPageRequest load(BrowserPost selected) throws Exception {
        if (response!=null || CookieHandler.getDefault()!=null) throw BrowserPost.invalid();
        if (!job.document.isEmpty()) {
            BrowserPost address = selected.key.startsWith("instagram:story:") || FacebookLinks.isStory(selected.url) ?
                BrowserPost.exactStory(job.address):BrowserPost.from(job.address);
            if (!selected.platform.equals(address.platform) || address.alias() ||
                !selected.alias() && !selected.key.equals(address.key)) throw BrowserPost.invalid();
            retained=true;
            return checked(new BrowserPageRequest(address,job.document,job.policy,null));
        }
        try { agent=WebSettings.getDefaultUserAgent(context.getApplicationContext()); }
        catch(RuntimeException unavailable) { agent=StreamResolver.USER_AGENT; }
        return checked(BrowserPageRequest.load(selected,agent,NetworkRouteStore::open));
    }

    private BrowserPageRequest checked(BrowserPageRequest page) throws Exception {
        boolean exactStory=page.post.key.startsWith("instagram:story:") || FacebookLinks.isStory(page.post.url);
        PageOutcome doc=PageOutcome.document(new PageTarget(page.post,0,exactStory),page.html);
        if(doc==PageOutcome.DENIED || doc==PageOutcome.CONFLICT) throw BrowserPost.invalid();
        return response=page;
    }

    private Result render(PageTarget target,Result previous,long until,boolean navigate,
                          BrowserReplacements.Video replacement) throws Exception {
        if (job.rendered || job.stopped || job.cancelled || NetworkRouteStore.usesProxy() ||
            Thread.currentThread().isInterrupted() || SystemClock.elapsedRealtime()>=until)
            throw BrowserPost.invalid();
        job.rendered=true;
        return PageBrowser.read(context,target,navigate?null:response.html,navigate?"":response.policy,
            agent,previous,trace,until,replacement);
    }

    // A failed file URL does not authorize a second request to that file. Only consider
    // independent public options for the verified post, before any part has been saved.
    static Result transfer(Context context,String link,DownloadStore.Entry row,Result previous,
                           Trace trace,Exception failure) throws Exception {
        PageEvidence scope=PageEvidence.current();
        if (scope==null || previous==null || scope.rendered || scope.attempted || scope.stopped ||
            scope.cancelled || !BrowserFallback.eligible(row,previous,failure)) throw failure;
        scope.attempted=true;
        // This listing supplied the failed asset. Preserve the existing single fresh public
        // document request for replacements. A rendered pass can then use only that response.
        scope.forget();
        PageRecovery fallback=new PageRecovery(context,scope,trace);
        long until=SystemClock.elapsedRealtime()+PageBrowser.MAX_MS;
        try {
            Result fresh;
            try {
                fresh=BrowserFallback.recover(link,row,previous,trace,failure,fallback);
            } catch (Exception unavailable) {
                BrowserPageRequest page=fallback.response;
                if (unavailable!=failure || page==null || !page.canRender() || row.downloadedBytes>0 ||
                    !PageOutcome.exhaustedFile(failure) || previous.isAlbum() ||
                    !previous.platform.equals(page.post.platform) || !previous.videoId.equals(page.post.mediaId()) ||
                    !page.post.matches(previous.pageUrl)) throw unavailable;
                PageTarget target=new PageTarget(page.post,1,false);
                if (PageOutcome.document(target,page.html)!=PageOutcome.DYNAMIC) throw unavailable;
                BrowserReplacements.Video requirement=new BrowserReplacements.Video(previous.candidates,previous.platform);
                Result candidate=fallback.render(target,null,until,false,requirement);
                verify(page.post,candidate,row,row.expectedMediaCount);
                if (trace!=null) trace.event("browser.fallback","stage=alternatives source="+previous.platform+
                    requirement.summary()+" streams="+candidate.candidates.size());
                fresh=BrowserReplacements.forFailedTransfer(previous,candidate);
                if (trace!=null) trace.event("browser.fallback","stage=handoff streams="+fresh.candidates.size());
            }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
            scope.transferring(fresh);
            return fresh;
        } catch (InterruptedException stopped) {
            scope.cancelled=true;
            Thread.currentThread().interrupt();
            throw stopped;
        } finally { scope.forget(); }
    }

    static Result retryVideo(Context app,String url,Trace trace,long timeoutMs) throws Exception {
        PageEvidence scope=PageEvidence.current();
        if (scope==null || scope.rendered || scope.attempted || scope.stopped) throw BrowserPost.invalid();
        BrowserPost post=BrowserPost.from(url);
        if (!"instagram".equals(post.platform) || post.alias()) throw BrowserPost.invalid();
        scope.attempted=true;
        PageRecovery recovery=new PageRecovery(app,scope,trace);
        BrowserPageRequest answer=recovery.load(post);
        PageTarget target=new PageTarget(answer.post,1,false);
        if (!answer.canRender() || PageOutcome.document(target,answer.html)!=PageOutcome.DYNAMIC)
            throw BrowserPost.invalid();
        try {
            Result result=recovery.render(target,null,SystemClock.elapsedRealtime()+Math.min(timeoutMs,PageBrowser.MAX_MS),false,null);
            if (result.isAlbum() || result.candidates.isEmpty() || !post.mediaId().equals(result.videoId))
                throw BrowserPost.invalid();
            scope.transferring(result);
            return result;
        } catch (InterruptedException stopped) {
            scope.cancelled=true; Thread.currentThread().interrupt(); throw stopped;
        } finally { scope.forget(); }
    }
}
