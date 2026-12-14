package com.codex.mediadownloader;

import java.util.UUID;

/** One acquisition. All deadlines except Android clipboard timestamps are monotonic. */
final class ControlRequest {
    enum Step { SELECT, REVEAL, MORE, SHARE, VIA, COPY, RECEIVE, CONFIRM, SUBMIT, ACCEPTED, STOPPED, RESTORE }

    static final class Definition {
        final String app, screen;
        final MediaLinks.Resolver resolver;
        final boolean wantsDestination;
        Definition(String app, String screen, MediaLinks.Resolver resolver, boolean wantsDestination) {
            this.app = app;
            this.screen = screen;
            this.resolver = resolver;
            this.wantsDestination = wantsDestination;
        }
    }

    final String id = UUID.randomUUID().toString();
    final Definition source;
    final long started;
    final int originWindow;
    final String expectedKey;
    private final long expires;
    private Step step = Step.SELECT;
    private int generation;
    private long deadline, copyStarted;
    private boolean dispatched, revealed, restored;
    private String failure = "";
    private String payloadKey = "";
    private int acceptedJob;

    ControlRequest(Definition source, String expectedKey, int originWindow, long now) {
        this.source = source;
        this.originWindow = originWindow;
        this.expectedKey = expectedKey;
        started = now;
        expires = now + 22000;
        deadline = expires;
        if (MediaLinks.AMBIGUOUS.equals(expectedKey)) stop("ambiguous_target");
    }

    Step step() { return step; }
    String failure() { return failure; }
    int generation() { return generation; }
    long deadline() { return deadline; }
    int acceptedJob() { return acceptedJob; }
    String payloadKey() { return payloadKey; }
    boolean active() { return step != Step.ACCEPTED && step != Step.STOPPED; }
    boolean isCurrent(int token) { return active() && generation == token; }

    boolean allowsWindow(String pkg, boolean chooser, boolean downloader, boolean preview) {
        if (!active()) return false;
        if (source.app.equals(pkg)) return true;
        if (preview) return step == Step.COPY || step == Step.CONFIRM || step == Step.SUBMIT;
        if (downloader) return step == Step.RECEIVE || step == Step.SUBMIT || step == Step.COPY;
        return chooser && (step == Step.SHARE || step == Step.VIA ||
            step == Step.RECEIVE || step == Step.COPY);
    }

    /** Install the expected transition before dispatch. A repeated or obsolete
     * callback cannot dispatch that step a second time. */
    boolean arm(Step next, long now, long budget, long wallMillis) {
        if (!active() || now > deadline || budget <= 0 || !permitted(next) ||
            step != Step.SELECT && step != Step.CONFIRM && !dispatched) return false;
        step = next;
        generation++;
        dispatched = false;
        deadline = Math.min(expires, now + budget);
        if (next == Step.COPY) copyStarted = wallMillis;
        return true;
    }

    private boolean permitted(Step next) {
        switch (step) {
            case SELECT: return next == Step.REVEAL || next == Step.MORE || next == Step.SHARE;
            case REVEAL: return next == Step.REVEAL || next == Step.MORE || next == Step.SHARE;
            case MORE: return next == Step.SHARE || next == Step.COPY;
            case SHARE: return next == Step.VIA || next == Step.COPY || next == Step.RECEIVE;
            case VIA: return next == Step.RECEIVE || next == Step.COPY;
            case COPY: return next == Step.CONFIRM;
            case CONFIRM: return next == Step.SHARE;
            default: return false;
        }
    }

    boolean dispatchOnce(int token, long now) {
        if (!isCurrent(token) || dispatched || now > deadline || step == Step.SELECT ||
            step == Step.SUBMIT) return false;
        dispatched = true;
        if (step == Step.REVEAL) revealed = true;
        return true;
    }

    /** Optional UI cleanup only. Never reactivate a terminal request, change
     * its receipt or let a duplicate callback dispatch a second return. */
    boolean restoreOnce(int window, long now) {
        if (!revealed || restored || window != originWindow || now > deadline || payloadKey.isEmpty() ||
            step != Step.ACCEPTED && !(step == Step.STOPPED &&
                ("active".equals(failure) || "saved".equals(failure)))) return false;
        restored = true;
        return true;
    }

    boolean expired(long now) { return now > deadline; }

    boolean fresh(long timestamp) {
        return step == Step.COPY && dispatched && timestamp >= copyStarted && timestamp > 0;
    }

    boolean submit(String link, long timestamp, long now) {
        if (step != Step.COPY && step != Step.RECEIVE || !dispatched) return false;
        if (now > deadline) return stop("timeout");
        if (step == Step.COPY && !fresh(timestamp)) return false;
        MediaLinks.Resolver actual = MediaLinks.resolver(link);
        if (actual == null) return stop("resolver_required");
        if (source.resolver != null && source.resolver != actual) return stop("unsupported_url");
        String key = MediaLinks.key(link);
        if (key.isEmpty() || !expectedKey.isEmpty() && !expectedKey.equals(key))
            return stop("media_changed");
        payloadKey = key;
        step = Step.SUBMIT;
        generation++;
        deadline = Math.min(expires, now + 8000);
        return true;
    }

    boolean accepted(String request, int job) {
        if (!id.equals(request) || step != Step.SUBMIT || job <= 0) return false;
        acceptedJob = job;
        step = Step.ACCEPTED;
        generation++;
        return true;
    }

    boolean stop(String category) {
        if (active()) {
            step = Step.STOPPED;
            failure = category;
            generation++;
        }
        return false;
    }
}
