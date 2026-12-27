package com.codex.mediadownloader;

import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Caps the entire request, including TLS handshakes that outlive read timeouts. */
final class HttpDeadline implements AutoCloseable {
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "media-http-deadline");
        thread.setDaemon(true);
        return thread;
    });

    private final AtomicBoolean expired = new AtomicBoolean();
    private final ScheduledFuture<?> timer;

    HttpDeadline(HttpURLConnection connection, int seconds) {
        timer = TIMER.schedule(() -> {
            expired.set(true);
            connection.disconnect();
        }, seconds, TimeUnit.SECONDS);
    }

    // Android can finish a DNS lookup after the HTTP timer has fired. Retain the
    // reason without showing a raw host, URL, or OS error in the notification.
    static boolean nameLookupFailed(Throwable failure) {
        for (int i = 0; i < 8 && failure != null; i++, failure = failure.getCause())
            if (failure instanceof java.net.UnknownHostException) return true;
        return false;
    }

    Exception translate(Exception error) {
        if (nameLookupFailed(error)) {
            java.net.UnknownHostException lookup = new java.net.UnknownHostException(
                "Could not reach the media server. DNS lookup failed. Retry when connected.");
            lookup.initCause(error);
            return lookup;
        }
        if (!expired.get()) return error;
        SocketTimeoutException timeout = new SocketTimeoutException("Request exceeded its time limit");
        timeout.initCause(error);
        return timeout;
    }

    @Override public void close() { timer.cancel(false); }
}
