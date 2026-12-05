package com.codex.mediadownloader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

/** Anonymous public-page fallback when static Instagram HTML omits the current video. */
final class InstagramPublicBrowser {
    private static final Semaphore SLOTS = new Semaphore(2);
    private static final String AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36";
    private InstagramPublicBrowser() { }

    static StreamResolver.Result resolve(Context context, String link,
            StreamResolver.Trace trace) throws Exception {
        return resolve(context, link, trace, 22_000);
    }

    static StreamResolver.Result resolve(Context context, String link,
            StreamResolver.Trace trace, long timeoutMs) throws Exception {
        String clean = SourcePostUrl.forMetadata(link);
        URI uri = new URI(clean);
        String path = uri.getPath();
        if (!path.matches("/(p|reel|tv)/[A-Za-z0-9_-]{5,20}/"))
            throw new Exception("Instagram browser requires one exact post");
        if (!SLOTS.tryAcquire(25, TimeUnit.SECONDS))
            throw new Exception("Instagram public browser is busy");
        try {
            Session session = new Session(context.getApplicationContext(), clean, path);
            List<StreamResolver.Candidate> media = session.run(timeoutMs);
            String code = path.split("/")[2];
            String id = InstagramResolver.idFromShortcode(code);
            if (trace != null) trace.event("instagram.public_browser",
                "post=" + id + " paired_tracks=" + media.size());
            return new StreamResolver.Result("", "", id, "", clean,
                PostText.from("", "", Collections.emptyList()), 0, media,
                Collections.emptyList(), new CookieManager(null, CookiePolicy.ACCEPT_NONE),
                "instagram");
        } finally {
            SLOTS.release();
        }
    }

    private static final class Session {
        final Context context;
        final String url, path;
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean completed = new AtomicBoolean();
        final AtomicInteger requestCount = new AtomicInteger();
        final ConcurrentHashMap<String, InstagramBrowserMedia.Track> tracks =
            new ConcurrentHashMap<>();
        volatile List<StreamResolver.Candidate> result;
        volatile WebView browser;
        volatile String state = "not_started";
        volatile String validation = "not_checked";

        Session(Context context, String url, String path) {
            this.context = context; this.url = url; this.path = path;
        }

        List<StreamResolver.Candidate> run(long timeoutMs) throws Exception {
            main.post(this::start);
            try {
                if (!done.await(timeoutMs, TimeUnit.MILLISECONDS) || result == null)
                    throw new Exception("Instagram exact public video unavailable: " + state +
                        " tracks=" + tracks.size() + " requests=" + requestCount.get() +
                        " check=" + validation);
                return result;
            } finally {
                completed.set(true);
                main.post(this::stop);
            }
        }

        void start() {
            if (completed.get()) return;
            try {
                browser = new WebView(context);
                browser.getSettings().setJavaScriptEnabled(true);
                browser.getSettings().setDomStorageEnabled(true);
                browser.getSettings().setMediaPlaybackRequiresUserGesture(false);
                browser.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
                browser.getSettings().setUserAgentString(AGENT);
                browser.setWebViewClient(new WebViewClient() {
                    @Override public WebResourceResponse shouldInterceptRequest(
                            WebView view, WebResourceRequest request) {
                        if (requestCount.incrementAndGet() > 1000) return null;
                        InstagramBrowserMedia.Track track = InstagramBrowserMedia.track(
                            request.getUrl().toString());
                        if (track != null && tracks.size() < 64)
                            tracks.putIfAbsent(track.url, track);
                        return null;
                    }
                    @Override public void onPageFinished(WebView view, String loaded) {
                        state = "page_finished";
                    }
                });
                browser.loadUrl(url);
                state = "loading";
                main.postDelayed(this::check, 1500);
            } catch (Exception error) {
                state = "start_failed_" + error.getClass().getSimpleName();
                done.countDown();
            }
        }

        void check() {
            if (completed.get() || browser == null) return;
            browser.evaluateJavascript("(function(){let v=document.querySelector('video');" +
                "return JSON.stringify({path:location.pathname,videos:document.querySelectorAll('video').length," +
                "width:v?v.videoWidth:0,height:v?v.videoHeight:0});})()", value -> {
                    if (completed.get()) return;
                    try {
                        JSONObject state = new JSONObject(new JSONArray("[" + value + "]").getString(0));
                        this.state = "path=" + state.optString("path", "").replaceAll("[^A-Za-z0-9/_-]", "") +
                            " videos=" + state.optInt("videos", 0) +
                            " dimensions=" + state.optInt("width", 0) + "x" + state.optInt("height", 0);
                        List<InstagramBrowserMedia.Track> snapshot = new ArrayList<>(tracks.values());
                        result = InstagramBrowserMedia.candidates(path,
                            state.optString("path", ""), state.optInt("videos", 0),
                            state.optInt("width", 0), state.optInt("height", 0), snapshot);
                        done.countDown();
                    } catch (Exception notReady) {
                        validation = notReady.getMessage() == null ?
                            notReady.getClass().getSimpleName() : notReady.getMessage();
                        main.postDelayed(this::check, 1200);
                    }
                });
        }

        void stop() {
            if (browser == null) return;
            browser.stopLoading();
            browser.destroy();
            browser = null;
        }
    }
}
