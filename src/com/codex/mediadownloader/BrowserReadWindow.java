package com.codex.mediadownloader;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A short server wait can precede one public document read. Never race two recovery probes. */
final class BrowserReadWindow {
    private static final Map<String, BrowserReadWindow> WINDOWS = new HashMap<>();
    private long until;
    private boolean probing;

    private BrowserReadWindow() { }
    private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }

    static synchronized BrowserReadWindow forPlatform(String platform) {
        return WINDOWS.computeIfAbsent(platform, key -> new BrowserReadWindow());
    }

    static long delay(Throwable failure) {
        for (int i = 0; failure != null && i < 6; ++i, failure = failure.getCause()) {
            if (failure instanceof ThreadsReadLimit.Limited)
                return failure.getCause() == null ? 0 : ((ThreadsReadLimit.Limited) failure).delayMs;
            if (failure instanceof PublicRequest.Status && ((PublicRequest.Status) failure).code == 429)
                return ((PublicRequest.Status) failure).delayMs;
        }
        return 0;
    }

    private synchronized void limited(long ms) {
        if (ms > 0 && ms < 86_400_000L) until = Math.max(until, now() + ms);
    }

    BrowserPageRequest read(BrowserPost page, BrowserFallback.Reader reader, long wait) throws Exception {
        long start = now();
        boolean check;
        synchronized (this) {
            limited(wait);
            check = until != 0;
            if (probing || until - start > PublicRequest.Status.MAX_WAIT_MS)
                throw new IOException("Public browser request deferred");
            if (check) probing = true;
        }
        try {
            while (check) {
                long pause;
                synchronized (this) {
                    if (until - start > PublicRequest.Status.MAX_WAIT_MS)
                        throw new IOException("Public browser wait extended");
                    pause = until - now();
                }
                if (pause <= 0) break;
                TransferPool.waitForNetwork(() -> Thread.sleep(pause));
            }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
            BrowserPageRequest result = reader.load(page);
            synchronized (this) { if (check && until <= now()) until = 0; }
            return result;
        } catch (PublicRequest.Status error) {
            if (error.code == 429) limited(error.delayMs);
            throw error;
        } finally {
            if (check) synchronized (this) { probing = false; }
        }
    }
}
