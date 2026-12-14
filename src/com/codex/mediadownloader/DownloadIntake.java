package com.codex.mediadownloader;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import java.util.UUID;

/** Internal handoff. ONLY the non-exported DownloadService can acknowledge a request. */
final class DownloadIntake {
    static final String REQUEST = "capture.request";
    static final String SOURCE = "capture.package";
    static final String SCREEN = "capture.screen";
    static final String REVISION = "capture.revision";
    private static final String RESULT = "capture.result";
    static final int ACCEPTED = 1, REPLAY = 2, ACTIVE = 3, PRESENT = 4, FAILED = 5;

    interface Reply { void result(int status, int jobId); }

    private DownloadIntake() { }

    static void start(Context context, String request, String link, String app, String screen,
                      int revision, boolean story, int count, Reply reply) {
        Intent intent = new Intent(context, DownloadService.class)
            .putExtra(REQUEST, request).putExtra("shareUrl", link)
            .putExtra(SOURCE, app).putExtra(SCREEN, screen).putExtra(REVISION, revision)
            .putExtra("story", story).putExtra("expectedMediaCount", count);
        if (reply != null) {
            intent.putExtra(RESULT, new ResultReceiver(new Handler(Looper.getMainLooper())) {
                @Override protected void onReceiveResult(int status, Bundle result) {
                    reply.result(status, result.getInt("job"));
                }
            });
        }
        context.startForegroundService(intent);
    }

    static String request(Intent intent) {
        String id = intent == null ? null : intent.getStringExtra(REQUEST);
        return id == null || id.isEmpty() ? UUID.randomUUID().toString() : id;
    }

    static void reply(Intent intent, int status, int id) {
        if (intent == null) return;
        ResultReceiver receiver = intent.getParcelableExtra(RESULT);
        if (receiver != null) {
            Bundle result = new Bundle();
            result.putInt("job", id);
            receiver.send(status, result);
        }
    }
}
