package com.codex.mediadownloader;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.webkit.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Anonymous off-screen document. All callbacks are scoped to this one view and one worker. */
final class PageViewport implements AutoCloseable {
    // One bound worker process serves a single document. Retain ownership during startup too.
    private static final AtomicReference<PageViewport> ACTIVE = new AtomicReference<>();
    private static final int MAX_REQUESTS = 480, MAX_OBSERVED = 160;
    final long deadline;
    private final PageTarget target;
    private final Context app;
    private final PageIsolation isolated = new PageIsolation();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicBoolean stopped = new AtomicBoolean(), closed = new AtomicBoolean();
    private final AtomicBoolean served = new AtomicBoolean();
    private final AtomicInteger requests = new AtomicInteger();
    private final Set<String> urls = new LinkedHashSet<>();
    private final BlockingQueue<String> answers = new ArrayBlockingQueue<>(2);
    private final CountDownLatch disposed = new CountDownLatch(1);
    private final Map<String, String> headers;
    private final byte[] html;
    private WebView view;
    private volatile boolean lost, cleaned;
    private volatile PageWire.Failure rejection;
    private boolean committed;
    private final String userAgent;
    private static final String STOP = "";

    static void closeActive() {
        PageViewport active=ACTIVE.get();
        if (active!=null) active.close();
    }
    boolean cleaned() { return cleaned; }
    boolean detachedAndMuted() {
        return Looper.myLooper() == Looper.getMainLooper() && view != null &&
            !view.isAttachedToWindow() && !view.hasWindowFocus() && !view.hasFocus() &&
            !view.isFocusable() && androidx.webkit.WebViewCompat.isAudioMuted(view);
    }
    int requests() { return requests.get(); }
    long remaining() { return deadline - SystemClock.elapsedRealtime(); }

    private PageViewport(Context context, PageTarget target, String body, Map<String,String> headers,
                         String agent, long deadline) {
        this.app = context.getApplicationContext(); this.target = target;
        this.deadline = deadline; this.userAgent = agent;
        this.html = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        this.headers = headers;
    }

    static PageViewport open(Context app, PageTarget target, String body, Map<String,String> headers,
                             String agent, long deadline) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper() || NetworkRouteStore.usesProxy() ||
            (body==null ? target.post==null || target.story || !agent.isEmpty() :
                body.isEmpty() || body.length() > BrowserPageRequest.MAX_BYTES))
            throw BrowserPost.invalid();
        PageViewport task = new PageViewport(app, target, body, headers, agent, deadline);
        if (task.remaining() <= 0 || !ACTIVE.compareAndSet(null, task)) throw BrowserPost.invalid();
        try {
            if (!task.ui.post(task::start)) throw BrowserPost.invalid();
            if (!"ready".equals(task.take())) throw BrowserPost.invalid();
            return task;
        } catch (Exception failed) {
            task.close();
            throw failed;
        }
    }

    private void start() {
        if (stopped.get() || remaining() <= 0) { abort(); return; }
        ui.postDelayed(()->reject(PageWire.Failure.DEADLINE), remaining());
        try {
            view = isolated.open(app);
            if (!userAgent.isEmpty()) view.getSettings().setUserAgentString(userAgent);
            view.setWebChromeClient(new Quiet());
            view.setWebViewClient(new Reader());
            view.loadUrl(target.page);
        } catch (Exception | LinkageError refused) { abort(); }
    }

    private void abort() {
        stopped.set(true);
        answers.clear();
        answers.offer(STOP);
        if (Looper.myLooper() == Looper.getMainLooper()) dispose();
        else ui.post(this::dispose);
    }

    private void reject(PageWire.Failure reason) {
        if (rejection==null) rejection=reason;
        abort();
    }

    private void dispose() {
        if (!closed.compareAndSet(false, true)) return;
        ui.removeCallbacksAndMessages(null);
        view = null;
        try { cleaned = isolated.close(lost); }
        finally {
            synchronized (urls) { urls.clear(); }
            ACTIVE.compareAndSet(this,null);
            disposed.countDown();
        }
    }

    private String take() throws Exception {
        long left = remaining();
        String answer = left > 0 ? answers.poll(left, TimeUnit.MILLISECONDS) : null;
        if (rejection!=null) throw new PageWire.Rejected(rejection);
        if (answer==null) throw new PageWire.Rejected(PageWire.Failure.DEADLINE);
        if (stopped.get() || answer == null || answer.isEmpty() || answer.length() > 300000)
            throw BrowserPost.invalid();
        return answer;
    }

    String evaluate(String expression) throws Exception {
        if (stopped.get() || !ui.post(() -> {
            if (stopped.get() || view == null) return;
            try {
                if (!target.matches(view.getUrl())) { abort(); return; }
                view.evaluateJavascript(expression, answer -> {
                    if (stopped.get()) return;
                    if (answer == null || !target.matches(view.getUrl()) || !answers.offer(answer)) abort();
                });
            } catch (RuntimeException error) { abort(); }
        })) throw BrowserPost.invalid();
        return take();
    }

    List<String> takeRequests() {
        synchronized (urls) {
            List<String> copy=new ArrayList<>(urls);
            urls.clear();
            return copy;
        }
    }

    @Override public void close() {
        abort();
        if (Looper.myLooper() == Looper.getMainLooper()) return;
        boolean interrupted = Thread.interrupted();
        try {
            // Never return the slot from the worker. A delayed main looper still owns the view.
            long until = SystemClock.elapsedRealtime() + 1500;
            while (disposed.getCount() != 0 && SystemClock.elapsedRealtime() < until) {
                try { disposed.await(Math.max(1, until - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS); }
                catch (InterruptedException stopped) { interrupted = true; }
            }
        } finally { if (interrupted) Thread.currentThread().interrupt(); }
    }

    private static WebResourceResponse refuse() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Refused",
            Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private final class Reader extends WebViewClient {
        private int redirects;
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (stopped.get()) return refuse();
            if (requests.incrementAndGet() > MAX_REQUESTS) { reject(PageWire.Failure.LIMIT); return refuse(); }
            String address = r.getUrl().toString();
            if (r.isForMainFrame()) {
                // A retained native error shell is not a browser response. In navigation mode let
                // this clean WebView request the exact HTTPS document once, under its own policy.
                if (!"GET".equals(r.getMethod()) || !target.matches(address) ||
                    !served.compareAndSet(false, true)) { reject(PageWire.Failure.NAVIGATION); return refuse(); }
                if (html==null) {
                    if (!target.page.equals(address)) { reject(PageWire.Failure.NAVIGATION); return refuse(); }
                    return null;
                }
                return new WebResourceResponse("text/html", "UTF-8", 200, "OK", headers,
                    new ByteArrayInputStream(html));
            }
            if (!"GET".equals(r.getMethod()) && !"HEAD".equals(r.getMethod()) ||
                !PageProfile.allowed(target.profile.resourceHosts, address)) return refuse();
            // No decoding, parsing of manifests, URL probes or WebView operations on this callback.
            if ("GET".equals(r.getMethod()) && PageLoad.useful(address)) synchronized (urls) {
                if (urls.size()==MAX_OBSERVED && !urls.contains(address)) urls.remove(urls.iterator().next());
                urls.add(address);
            }
            return null;
        }

        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (r.isForMainFrame()) {
                String address=r.getUrl().toString();
                String scheme=r.getUrl().getScheme();
                // Decline optional "open in app" intents without leaving the verified document.
                // A new web document still requires the original ID and the supported HTTPS host.
                if (scheme!=null && scheme.matches("(?i)[a-z][a-z0-9.+-]{1,31}") &&
                    !scheme.matches("(?i)https?|file|content|data|about|javascript|blob")) return true;
                if (html==null && !committed && r.isRedirect() && "GET".equals(r.getMethod()) &&
                    ++redirects<=2 && target.matches(address)) return false;
                if (!r.isRedirect() && target.matches(address) && target.matches(v.getUrl())) return true;
                reject(destination(r.getUrl()));
            }
            return true;
        }
        private PageWire.Failure destination(android.net.Uri address) {
            String path=address.getPath();
            if (path!=null && path.matches("(?i).*/(?:login|signin|sign_in|challenge|checkpoint|auth)(?:/.*)?"))
                return PageWire.Failure.SIGN_IN;
            if (path!=null && path.matches("(?i).*/(?:error|404|not-found|unavailable)(?:/.*)?"))
                return PageWire.Failure.ERROR_PAGE;
            if ("/".equals(path)) return PageWire.Failure.ROOT_REDIRECT;
            if (target.post!=null && target.post.unnamedThreadsReference(address.toString()))
                return PageWire.Failure.UNCONFIRMED;
            return PageWire.Failure.NAVIGATION;
        }
        @Override public void onPageStarted(WebView v, String url, Bitmap icon) {
            if (!target.matches(url)) reject(url==null?PageWire.Failure.NAVIGATION:destination(android.net.Uri.parse(url)));
        }
        @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            if (!target.matches(url)) reject(url==null?PageWire.Failure.NAVIGATION:destination(android.net.Uri.parse(url)));
        }
        @Override public void onPageFinished(WebView v, String url) {
            if (stopped.get()) return;
            if (!served.get() || !target.matches(url)) { abort(); return; }
            if (!committed) { committed = true; answers.offer("ready"); }
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError error) {
            if (r.isForMainFrame()) reject(PageWire.Failure.CONNECTION);
        }
        @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse res) {
            int status = res.getStatusCode();
            if (r.isForMainFrame() || status == 429 || status == 401)
                reject(status==429?PageWire.Failure.LIMIT:PageWire.Failure.HTTP);
        }
        @Override public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
            handler.cancel(); reject(PageWire.Failure.SECURITY);
        }
        @Override public void onReceivedHttpAuthRequest(WebView v, HttpAuthHandler h, String host, String realm) {
            h.cancel(); abort();
        }
        @Override public void onReceivedClientCertRequest(WebView v, ClientCertRequest request) {
            request.cancel(); abort();
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            lost = true; reject(PageWire.Failure.RENDERER); return true;
        }
        @Override public void onSafeBrowsingHit(WebView v, WebResourceRequest r, int threat, SafeBrowsingResponse response) {
            response.backToSafety(false); abort();
        }
    }

    private static final class Quiet extends WebChromeClient {
        @Override public boolean onConsoleMessage(ConsoleMessage message) { return true; }
        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) { return false; }
        @Override public void onPermissionRequest(PermissionRequest request) { request.deny(); }
        @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
            cb.invoke(origin, false, false);
        }
        @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsConfirm(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsBeforeUnload(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
        @Override public boolean onJsPrompt(WebView v, String u, String m, String d, JsPromptResult r) {
            r.cancel(); return true;
        }
    }
}
