package com.codex.mediadownloader;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

/** Owned and destroyed only by the main looper. Never touch a default profile's storage. */
final class PageIsolation {
    private WebView web;

    static boolean supported() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO);
    }

    WebView open(Context app) throws Exception {
        if (!PageHost.isPageProcess(app) || !PageHost.isolated || Looper.myLooper() != Looper.getMainLooper() ||
                web != null || !supported())
            throw BrowserPost.invalid();
        web = new WebView(app.getApplicationContext());
        WebViewCompat.setAudioMuted(web, true);
        if (!WebViewCompat.isAudioMuted(web)) throw BrowserPost.invalid();
        web.setFocusable(false);
        web.setFocusableInTouchMode(false);
        web.setClickable(false);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        web.setSoundEffectsEnabled(false);
        web.setHapticFeedbackEnabled(false);
        web.setSaveEnabled(false);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        web.setDownloadListener((url, agent, disposition, mime, bytes) -> {});
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(true);
        settings.setGeolocationEnabled(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        // Do not add this view to any Activity, WindowManager or accessibility tree.
        int width = Math.max(720, Math.min(1600, app.getResources().getDisplayMetrics().widthPixels));
        web.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(width * 2, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, width, width * 2);
        web.clearFocus();
        if (web.hasFocus() || web.hasWindowFocus() || web.isAttachedToWindow()) throw BrowserPost.invalid();
        return web;
    }

    boolean close(boolean lost) {
        WebView old = web;
        web = null;
        if (old != null) {
            if (!lost) {
                try { old.stopLoading(); } catch (RuntimeException ignored) { }
            }
            try { old.destroy(); } catch (RuntimeException ignored) { }
        }
        return true;
    }
}
