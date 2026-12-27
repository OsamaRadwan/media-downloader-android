package com.codex.mediadownloader;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

/** Browser-only state machine. Nothing is handed off until every position has independent evidence. */
final class PageSequence {
    enum Step { WAIT, PREVIOUS, NEXT, COMPLETE }
    private final PageTarget target;
    private final Result known;
    private final BrowserReplacements.Video replacement;
    private final SortedMap<Integer,PageItem> items = new TreeMap<>();
    private final Map<String,Integer> ids = new HashMap<>();
    private int expected, from, wanted;
    private boolean forward, start, done;
    private String signature;
    private long changedAt, moveAt;
    private JSONObject command;
    private int moves;
    private PageItem collecting;

    PageSequence(PageTarget target) { this.target=target; expected=target.count; known=null; replacement=null; }
    PageSequence(PageTarget target,Result earlier) throws Exception {
        this(target,earlier,null);
    }
    PageSequence(PageTarget target,Result earlier,BrowserReplacements.Video replacement) throws Exception {
        this.target=target; expected=target.count; known=earlier;
        this.replacement=replacement;
        if (earlier!=null) verifyListing(earlier);
    }

    private void verifyListing(Result earlier) throws Exception {
        if (!target.profile.platform.equals(earlier.platform) || !target.mediaId.equals(earlier.videoId) ||
            !target.matches(earlier.pageUrl) || expected>0 && earlier.albumItems.size()>expected)
            throw BrowserPost.invalid();
    }

    int moves() { return moves; }
    int size() { return items.size(); }
    JSONObject command() { return command; }

    void verifyPage(JSONObject f) throws Exception {
        if (!target.matches(f.getString("url"))) throw BrowserPost.invalid();
        JSONArray canon=f.getJSONArray("canon");
        String owner=f.getString("owner");
        for (int i=0;i<canon.length();i++) {
            String address=canon.getString(i);
            if (!target.matches(address) && !(target.post!=null && target.owns(owner) &&
                target.post.unnamedThreadsReference(address))) throw BrowserPost.invalid();
        }
        if (owner.isEmpty() ? canon.length()==0 || target.story : !target.owns(owner)) throw BrowserPost.invalid();
    }

    Step observe(JSONObject f, List<String> seen, long now) throws Exception {
        return observe(f,seen,now,true);
    }

    Step observe(JSONObject f, List<String> seen, long now,boolean settled) throws Exception {
        if (done || f.optBoolean("stop") || wanted!=0 && now-moveAt>3500) throw BrowserPost.invalid();
        if (f.optBoolean("waiting")) { collecting=null; signature=null; return Step.WAIT; }
        verifyPage(f);
        JSONArray canon=f.getJSONArray("canon");
        String owner=f.getString("owner");
        int p=f.getInt("position"), n=f.getInt("count");
        if (n<0 || n>100 || p<1 || p>100 || n>0 && expected>0 && n!=expected ||
            n>0 && n<p || expected>0 && expected<p || !target.profile.albums && (p>1 || n>1))
            throw BrowserPost.invalid();
        if (target.story && (p!=1 || n>1)) throw BrowserPost.invalid();
        if (n>0) expected=n;
        if (f.optBoolean("last") && f.optBoolean("next") ||
             expected>0 && p==expected && f.optBoolean("next")) throw BrowserPost.invalid();
        if (wanted!=0 && p==from) return Step.WAIT;
        if (wanted!=0 && p!=wanted) throw BrowserPost.invalid();
        PageItem item = new PageItem(target,f,seen);
        if (known!=null && !item.child.isEmpty() && p<=known.albumItems.size()) {
            AlbumItem listed=known.albumItems.get(p-1);
            // Ordinal alone cannot make a cover the first slide. Require the independently
            // supplied child and kind before using an earlier source for an empty live player.
            if (item.child.equals(listed.sourceId) &&
                    (listed.photo==null || listed.photo.listing!=PhotoCandidate.Listing.PREVIEWS_ONLY))
                item.merge(listed);
        }
        if (!item.ready()) { collecting=null; signature=null; return Step.WAIT; }
        PageItem last=items.get(from);
        if (last!=null && p!=from && (sameChild(item,last) ||
                (item.child.isEmpty() || last.child.isEmpty()) && !Collections.disjoint(last.assets,item.assets)))
            return Step.WAIT; // Index moved but the old player has not yet been replaced.
        // The player can replace a high-quality source while it buffers a lower
        // one. Carry evidence only across independently matching active items.
        if (item.sameActiveMedia(collecting)) item.include(collecting);
        collecting=item;
        String next=item.fingerprint()+"|"+n+"|"+f.optBoolean("first")+"|"+f.optBoolean("last");
        if (!next.equals(signature)) { changedAt=now; signature=next; return Step.WAIT; }
        if (!settled || now-changedAt < (f.optBoolean("complete")?140:950)) return Step.WAIT;
        // The first usable preview may precede a full stream. Do not finish
        // observation or move to another item while replacing a failed video.
        if (replacement!=null && !replacement.accepts(item.streams)) return Step.WAIT;
        collecting=null;
        wanted=0;
        PageItem prior=items.get(p);
        if (prior!=null && (prior.video!=item.video ||
                !(sameChild(prior,item) || prior.child.isEmpty() && item.child.isEmpty() &&
                    !Collections.disjoint(prior.assets,item.assets)))) throw BrowserPost.invalid();
        if (!item.child.isEmpty()) {
            Integer before=ids.put(item.child,p);
            if (before!=null && before!=p) throw BrowserPost.invalid();
        } else {
            for (PageItem earlier:items.values())
                if (earlier.position!=p && !Collections.disjoint(earlier.assets,item.assets))
                    throw BrowserPost.invalid();
        }
        if (prior!=null) item.merge(prior.build());
        items.put(p,item);
        if (p==1 && f.optBoolean("first")) { start=true; forward=true; }
        if (f.optBoolean("last") && !f.optBoolean("next")) {
            if (expected!=0 && expected!=p || p<items.lastKey()) throw BrowserPost.invalid();
            if (expected==0) expected=p;
        }
        if (start && expected>0 && items.size()==expected && items.lastKey()==expected) {
            done=true;
            return Step.COMPLETE;
        }
        if (target.story || !target.profile.albums || p==1 && !start ||
            forward && (!f.optBoolean("next") || expected!=0 && p>=expected) ||
            !forward && !f.optBoolean("prev") || ++moves>198)
            throw BrowserPost.invalid();
        int direction=forward?1:-1;
        from=p; wanted=p+direction; moveAt=now; signature=null;
        JSONArray sources=f.getJSONArray("sources");
        command=new JSONObject().put("dir",direction).put("id",item.child).put("from",p)
            .put("url",f.getString("url")).put("owner",owner).put("video",item.video).put("canon",canon)
            .put("check",sources.length()==0?"":sources.getJSONObject(0).getString("url"));
        return forward?Step.NEXT:Step.PREVIOUS;
    }

    private static boolean sameChild(PageItem a,PageItem b) {
        return !a.child.isEmpty() && a.child.equals(b.child);
    }

    Result finish(Result earlier) throws Exception {
        if (!done || expected<1 || items.size()!=expected || !start) throw BrowserPost.invalid();
        if (earlier!=null) {
            verifyListing(earlier);
            if (!earlier.candidates.isEmpty() && expected==1) {
                if (!items.get(1).video) throw BrowserPost.invalid();
                items.get(1).merge(AlbumItem.video(1,earlier.candidates));
            }
            for (AlbumItem part:earlier.albumItems) {
                PageItem found=items.get(part.index);
                if (found==null) throw BrowserPost.invalid();
                // An unnumbered cover is not proof that it belongs to the first slide.
                boolean bound=!found.child.isEmpty()&&found.child.equals(part.sourceId);
                if (!bound) {
                    if (!part.sourceId.isEmpty() && !found.child.isEmpty()) throw BrowserPost.invalid();
                    if (part.photo!=null) for (String u:part.photo.urls)
                        bound|=found.assets.contains(u);
                    else for(Candidate c:part.video) bound|=found.assets.contains(c.url);
                }
                if ((bound || expected==1) && (part.photo==null ||
                    part.photo.listing!=PhotoCandidate.Listing.PREVIEWS_ONLY)) found.merge(part);
            }
        }
        List<PhotoCandidate> photos=new ArrayList<>();
        List<AlbumItem> album=new ArrayList<>();
        List<Candidate> streams=Collections.emptyList();
        int index=0;
        for (PageItem value:items.values()) {
            AlbumItem item=value.build();
            if (++index!=item.index) throw BrowserPost.invalid();
            if (expected==1 && item.video!=null) streams=item.video;
            else {
                if (item.photo!=null) photos.add(item.photo);
                album.add(item);
            }
        }
        String address=target.post!=null && target.post.link!=null ? target.post.link.url : target.page;
        String profile=earlier==null?"":earlier.profileName;
        if (profile.isEmpty() && "tiktok".equals(target.profile.platform))
            profile=URI.create(target.page).getPath().split("/")[1].substring(1);
        return new Result(profile,earlier==null?"":earlier.accountId,target.mediaId,"",address,
            earlier==null?PostText.from("","",Collections.emptyList()):earlier.postText,
            earlier==null?0:earlier.publishTimeSeconds,streams,photos,
            new CookieManager(null,CookiePolicy.ACCEPT_NONE),target.profile.platform,album,target.page);
    }
}
