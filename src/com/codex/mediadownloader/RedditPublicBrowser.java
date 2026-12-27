package com.codex.mediadownloader;

import android.content.Context;
import java.io.IOException;
import java.net.CookieHandler;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** Invoked only where Reddit's existing reader already requests its public-page fallback. */
final class RedditPublicBrowser {
    private RedditPublicBrowser() { }

    static Result load(Context context,PublicLink link,Trace trace) throws Exception {
        PageEvidence job=PageEvidence.current();
        if (job==null || job.attempted || job.rendered || job.stopped || CookieHandler.getDefault()!=null ||
                NetworkRouteStore.usesProxy() || !RedditPage.allowed(link,link.readUrl()))
            throw new IOException("Reddit public page unavailable on this route");
        job.attempted=true;
        PublicRequest client=new PublicRequest(NetworkRouteStore::open);
        PublicLink exact=link;
        if (job.document.isEmpty()) {
            PublicRequest.Page page=client.page(link);
            exact=page.item;
            if (!RedditPage.allowed(link,exact.readUrl()) || exact.unresolved) throw BrowserPost.invalid();
            // A short link may expand to a comment. Never even inspect its parent in that case.
            if (exact.redditComment()) return RedditComment.resolve(exact,client);
        }
        if (job.stopped || job.document.isEmpty() || !RedditPage.allowed(exact,job.address))
            throw new IOException("Reddit did not display the public post. Try a direct Reddit media link.");
        PageTarget target=new PageTarget(BrowserPost.from(job.address),job.expected,false);
        PageOutcome document=PageOutcome.document(target,job.document);
        if (document==PageOutcome.DENIED || document==PageOutcome.CONFLICT)
            throw new IOException("Reddit did not display the public post. Try a direct Reddit media link.");
        // A fully specified static card can be read without creating a WebView.
        try {
            Result parsed=BrowserDocument.read(target.post,job.document,job.expected);
            PublicResolver.validate(link,parsed,job.expected);
            if (PageOutcome.media(parsed,job.expected)==PageOutcome.COMPLETE) return parsed;
        } catch(Exception gap) {
            if (PageOutcome.failure(gap)!=PageOutcome.MISSING) throw gap;
        }
        if(document!=PageOutcome.DYNAMIC) throw new IOException("Reddit did not display the public post. Try a direct Reddit media link.");
        job.rendered=true;
        try {
            Result result=PageBrowser.read(context,target,job.document,job.policy,"",null,trace,
                android.os.SystemClock.elapsedRealtime()+20000);
            PublicResolver.validate(link,result,job.expected);
            job.transferring(result);
            return result;
        } catch(InterruptedException stopped) {
            job.cancelled=true; Thread.currentThread().interrupt(); throw stopped;
        } catch(Exception | LinkageError unavailable) {
            throw new IOException("Reddit did not display the public post. Try a direct Reddit media link.");
        }
    }

    static Result fromCard(PageTarget target, JSONObject card) throws Exception {
        Result result=RedditPage.rendered(target.post.link,card,new PublicRequest(NetworkRouteStore::open));
        PublicResolver.validate(target.post.link,result,target.count);
        return result;
    }
}
