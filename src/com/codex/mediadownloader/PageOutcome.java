package com.codex.mediadownloader;

import java.io.InterruptedIOException;
import java.net.*;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.StreamResolver.*;

/** Eligibility is a property of a lookup and its document. A transfer failure alone is never proof. */
enum PageOutcome {
    COMPLETE, MISSING, PREVIEW, INCOMPLETE, DYNAMIC, ALBUM_ONLY, DENIED, PAUSED, CANCELLED, CONFLICT, UNSUPPORTED;

    private static final Pattern BLOCK=Pattern.compile(
        "(?:\\b(?:401|403|404|407|410|429|451|captcha|challenge|age[ -]restricted|private|removed|"
        +"denied|unauthorized|unpublished|deleted|restricted|forbidden|subscriber|drm|protected|"
        +"password|blocked|duplicate|offline|unreachable|unsupported|unexpected host|encrypted)\\b|"
        +"sign[ -]?in|log[ -]?in|rate limit|too many requests|not public|not available in|"
        +"no space|storage|permission|disk full|network (?:lost|error)|timed? out|cancelled|canceled|"
        +"mismatch|different (?:video|account|story|post|item)|wrong (?:post|item)|"
        +"does not match|did not match|does not belong|ambiguous|invalid (?:id|post|redirect|url)|"
        +"redirected away|another post|changed since|not the selected|did not lead to)");
    private static final Pattern GATE=Pattern.compile(
        "(?i)<(?:input\\b[^>]{0,256}type\\s*=\\s*['\"]?password|form\\b[^>]{0,256}action\\s*=\\s*['\"][^'\"]{0,128}/(?:login|challenge)|"
        +"title\\b[^>]{0,32}>\\s*(?:log[ -]?in|sign[ -]?in|captcha|access denied|page not found|just a moment)|"
        +"(?:main|article|div)\\b[^>]{0,512}data-(?:private|access-denied|login-required|captcha|rate-limited)\\s*=\\s*['\"]?true)"
        +"|\"(?:login_required|challenge_required|require_login|is_private|is_deleted|is_age_restricted)\"\\s*:\\s*true");

    static PageOutcome failure(Throwable ex) {
        if (Thread.currentThread().isInterrupted()) return CANCELLED;
        return classify(ex,new java.util.HashSet<>());
    }

    // ThreadsResolver.parse throws this exact, plain exception for two missing DOM nodes.
    // It has no knowledge of access. A status, denial, cause or suppressed failure takes priority.
    static boolean layoutMiss(String platform,Throwable ex) {
        return "threads".equals(platform) && ex!=null && ex.getClass()==java.io.IOException.class &&
            ex.getCause()==null && ex.getSuppressed().length==0 &&
            "This Threads post is not publicly available".equals(ex.getMessage());
    }

    static boolean exhaustedFile(Throwable ex) {
        if (Thread.currentThread().isInterrupted()) return false;
        boolean expired=false;
        for (int depth=0;ex!=null;ex=ex.getCause(),depth++) {
            if (depth>5 || ex instanceof InterruptedIOException || ex instanceof UnknownHostException ||
                ex instanceof SocketException || ex instanceof javax.net.ssl.SSLException ||
                ex instanceof CancellationException || ex instanceof InterruptedException ||
                ex.getSuppressed().length>0) return false;
            if (ex instanceof PublicRequest.Status) {
                int code=((PublicRequest.Status)ex).code;
                if (code!=403 && code!=404 && code!=410) return false;
                expired=true;
            } else {
                String reason=String.valueOf(ex.getMessage()).toLowerCase(Locale.ROOT);
                if (BLOCK.matcher(reason.replaceAll("\\b(?:403|404|410)\\b","")).find()) return false;
                expired|=reason.matches(".*\\b(?:403|404|410|expired)\\b.*");
            }
        }
        return expired;
    }

    // HttpDeadline closes a live request on expiry. Do not promote arbitrary I/O interruptions,
    // failed DNS, TLS, offline, rate limits or cancelled work into a second network attempt.
    static boolean lookupExpired(Throwable ex) {
        if (!(ex instanceof SocketTimeoutException) ||
            !"Request exceeded its time limit".equals(ex.getMessage()) ||
            Thread.currentThread().isInterrupted()) return false;
        for (int depth=0;ex!=null;ex=ex.getCause(),depth++) {
            if (depth>4 || ex.getSuppressed().length!=0 || ex instanceof UnknownHostException ||
                ex instanceof javax.net.ssl.SSLException || ex instanceof ConnectException ||
                ex instanceof NoRouteToHostException || ex instanceof PublicRequest.Status ||
                ex instanceof ThreadsReadLimit.Limited || !(ex instanceof java.io.IOException) ||
                ex instanceof InterruptedIOException && !(ex instanceof SocketTimeoutException)) return false;
            if (depth>0 && !(ex instanceof SocketTimeoutException) &&
                !String.valueOf(ex.getMessage()).toLowerCase(Locale.ROOT).matches(
                    "(?:socket |connection |stream |already )?closed|socket is closed|connection reset|unexpected end of stream.*"))
                return false;
        }
        return true;
    }

    // Prefer replay for a usable page. Only a failed, retained *native* representation is
    // eligible for one new browser navigation. A browser response is never fetched twice.
    static boolean needsNavigation(PageTarget target,String html,Throwable original) {
        if (target.post==null || target.story || html==null || html.isEmpty()) return false;
        if (original instanceof InstagramResolver.AlbumUnavailable) return true;
        if (layoutMiss(target.profile.platform,original) &&
            target.post.unnamedThreadsReference(PublicData.head(html).get("canonical")) &&
            !html.contains("<article") && !html.contains("image_versions2") && !html.contains("video_versions"))
            return true;
        if (!layoutMiss(target.profile.platform,original) &&
            !("instagram".equals(target.profile.platform) && original!=null &&
                "Instagram exposed no usable public media for this post".equals(original.getMessage()))) return false;
        // Retain a document that already builds its own body, even if the response has no
        // static article or image yet. An error shell with no such evidence needs a real load.
        return !html.contains("<article") && !html.contains("role=\"article\"") &&
            !html.contains("role='article'") && !html.contains("<video") && !html.contains("<picture") &&
            !html.contains("\"carousel_media\":[") && !html.contains("\"image_versions2\":{") &&
            !html.contains(".insertAdjacentHTML(") && !html.contains(".innerHTML=") &&
            !html.contains("document.createElement(");
    }

    private static PageOutcome classify(Throwable ex,java.util.Set<Throwable> seen) {
        if(ex==null || !seen.add(ex)) return MISSING;
        if(seen.size()>12 || ex.getSuppressed().length>4) return CONFLICT;
        if(ex instanceof InterruptedException || ex instanceof CancellationException) return CANCELLED;
        if(ex instanceof InterruptedIOException || ex instanceof UnknownHostException ||
                ex instanceof SocketException || ex instanceof javax.net.ssl.SSLException ||
                ex instanceof PublicRequest.Status || ex instanceof ThreadsReadLimit.Limited) return PAUSED;
        if(ex instanceof RuntimeException || ex instanceof InstagramResolver.AgeRestrictedException ||
                ex instanceof InstagramPostPages.PageUnavailable ||
                BLOCK.matcher(String.valueOf(ex.getMessage()).toLowerCase(Locale.ROOT)).find()) return DENIED;
        PageOutcome wrapped=classify(ex.getCause(),seen);
        if(wrapped!=MISSING) return wrapped;
        for(Throwable other:ex.getSuppressed()) {
            wrapped=classify(other,seen);
            if(wrapped!=MISSING) return wrapped;
        }
        return MISSING;
    }

    static PageOutcome media(Result result,int expected) {
        if (result==null) return MISSING;
        int count=result.isAlbum()?result.albumItems.size():result.candidates.isEmpty()?0:1;
        if (count==0) return MISSING;
        if (expected>1 && expected!=count) return expected>count?INCOMPLETE:CONFLICT;
        for(AlbumItem item:result.albumItems) {
            if (item.photo!=null && (item.photo.urls.isEmpty() ||
                item.photo.listing==PhotoCandidate.Listing.PREVIEWS_ONLY)) return PREVIEW;
            if (item.video!=null&&item.video.isEmpty()) return INCOMPLETE;
        }
        return COMPLETE;
    }

    static boolean accessGate(String html) { return GATE.matcher(html).find(); }

    static PageOutcome document(PageTarget target,String html) {
        if (html==null || html.isEmpty() || html.length()>4*1024*1024) return UNSUPPORTED;
        Map<String,String> tags=PublicData.head(html);
        boolean albumOnly=false;
        for(String key:new String[]{"canonical","og:url"}) {
            String url=tags.get(key);
            if (url==null || url.isEmpty()) continue;
            // The canonical link was verified first. Only the passive reader can
            // corroborate the extra handle with the complete album's owner.
            if ("og:url".equals(key) && !tags.getOrDefault("canonical","").isEmpty() &&
                target.post!=null && !target.post.instagramAlbumAuthor(url).isEmpty()) {
                albumOnly=true;
                continue;
            }
            if (target.post!=null && target.post.unnamedThreadsReference(url)) continue;
            try { if(!target.matches(URI.create(target.page).resolve(url).toString())) return CONFLICT; }
            catch(IllegalArgumentException invalid) { return CONFLICT; }
        }
        if(accessGate(html)) return DENIED;
        if(albumOnly) return ALBUM_ONLY;
        return html.contains("<script") || html.contains("<video") || html.contains("<picture") ||
            html.contains("<img") ? DYNAMIC : UNSUPPORTED;
    }
}
