package com.codex.mediadownloader;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

/** Process-local backoff for public Threads documents. No post data or URLs are retained. */
final class ThreadsReadLimit {
    private static final long UNSPECIFIED_LIMIT_MS = 30_000;

    static long waitMillis(PublicRequest.Status error) {
        return error.serverDelay ? error.delayMs : UNSPECIFIED_LIMIT_MS;
    }
    interface Read<T> { T run() throws Exception; }
    interface Pause { void sleep(long millis) throws InterruptedException; }

    private final LongSupplier clock;
    private final Pause pause;
    private final ReentrantLock recovery = new ReentrantLock(true);
    private volatile long resumeAt;

    ThreadsReadLimit() {
        this(() -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), Thread::sleep);
    }

    ThreadsReadLimit(LongSupplier clock, Pause pause) {
        this.clock = clock;
        this.pause = pause;
    }

    private synchronized void limited(long delay) {
        // An invalid or unrepresentable header must not disable future downloads.
        if (delay <= 0 || delay >= Long.MAX_VALUE / 2) return;
        long next = clock.getAsLong() + delay;
        if (resumeAt == 0 || next > resumeAt) resumeAt = next;
    }

    private synchronized void recovered(long observed) {
        // A late success cannot clear another worker's newer Retry-After.
        if (observed == resumeAt) resumeAt = 0;
    }

    static final class Limited extends IOException {
        final long delayMs;
        Limited(String message, long delayMs, Throwable cause) {
            super(message, cause);
            this.delayMs = delayMs;
        }
    }

    static IOException unavailable(long millis, Throwable cause) {
        long seconds = millis > 0 && millis < 86_400_000L ? (millis + 999) / 1000 : 0;
        String retry = seconds > 0 ? " Retry after " + seconds +
            (seconds == 1 ? " second." : " seconds.") : " Retry later.";
        return new Limited("Threads limited public requests (HTTP 429)." + retry, millis, cause);
    }

    <T> T read(Read<T> request) throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Stopped");
        // Ordinary posts and all actual media downloads stay concurrent. After a
        // 429 only one worker should check whether the service has recovered.
        long prior = resumeAt;
        if (prior == 0) return send(request, 0);
        long start = clock.getAsLong();
        long budget = PublicRequest.Status.MAX_WAIT_MS;
        if (prior - start > budget) throw unavailable(prior - start, null);
        try {
            TransferPool.waitForNetwork(() -> {
                if (!recovery.tryLock(budget, TimeUnit.MILLISECONDS)) return;
                long retryAt = resumeAt;
                long delay = retryAt - clock.getAsLong();
                if (retryAt != 0 && delay > 0 && retryAt <= start + budget) pause.sleep(delay);
            });
            if (!recovery.isHeldByCurrentThread()) throw unavailable(0, null);
            long deadline = resumeAt;
            long remaining = deadline - clock.getAsLong();
            if (deadline != 0 && remaining > 0) throw unavailable(remaining, null);
            if (deadline == 0) recovery.unlock();
            return send(request, deadline);
        } finally {
            if (recovery.isHeldByCurrentThread()) recovery.unlock();
        }
    }

    private <T> T send(Read<T> request, long observed) throws Exception {
        try {
            T response = request.run();
            if (observed != 0) recovered(observed);
            return response;
        } catch (PublicRequest.Status error) {
            if (error.code == 429) {
                // No Retry-After means there is no evidence that a second
                // document read would help. Cool down on the first refusal.
                long wait = waitMillis(error);
                limited(wait);
                if (!error.serverDelay) throw unavailable(wait, error);
            } else if (observed != 0) recovered(observed);
            throw error;
        }
    }
}
