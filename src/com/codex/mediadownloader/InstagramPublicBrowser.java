package com.codex.mediadownloader;

import android.content.Context;
/** Instagram keeps its stream/audio retry. The shared worker owns the only browser and
 * InstagramBrowserMedia still verifies provider-specific matching audio/video pairs. */
final class InstagramPublicBrowser {
    private InstagramPublicBrowser() { }

    static StreamResolver.Result resolve(Context context, String link, StreamResolver.Trace trace)
            throws Exception {
        return resolve(context, link, trace, 22000);
    }

    static StreamResolver.Result resolve(Context context, String link, StreamResolver.Trace trace, long timeoutMs)
            throws Exception {
        return PageRecovery.retryVideo(context, link, trace, timeoutMs);
    }
}
