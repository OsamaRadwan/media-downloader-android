package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.Process;

/** Test-only lifecycle probe. Run before, then after, then verify in separate processes. */
public final class AcceptanceProbe extends Instrumentation {
    private String phase;
    private static final String REQUEST = "independent-delivery";

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        phase = args.getString("phase", "verify");
        start();
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            Context context = getTargetContext();
            check("com.codex.postcheck".equals(context.getPackageName()), "Fixture package required");
            DownloadStore.Entry entry = new DownloadStore.Entry(6700);
            entry.requestId = REQUEST;
            if ("before".equals(phase)) {
                check(context.getSharedPreferences("download_history", Context.MODE_PRIVATE)
                    .edit().clear().commit(), "Setup");
                terminate("before_commit");
                return;
            }
            if ("after".equals(phase)) {
                check(DownloadStore.acceptedJob(context, REQUEST) == 0 &&
                    DownloadStore.find(context, 6700) == null, "Premature acceptance");
                check(DownloadStore.accept(context, entry) == DownloadStore.ACCEPTED_NEW, "Acceptance failed");
                terminate("after_commit_before_ack");
                return;
            }
            DownloadStore.interruptStale(context);
            DownloadStore.Entry recovered = DownloadStore.find(context, 6700);
            check(recovered != null && REQUEST.equals(recovered.requestId), "Missing persisted request");
            check("interrupted".equals(recovered.state), "Interrupted work must be retryable");
            int transfers = 0;
            for (int i = 1; i <= 3; i++) {
                DownloadStore.Entry replay = new DownloadStore.Entry(6700 + i);
                replay.requestId = REQUEST;
                int result = DownloadStore.accept(context, replay);
                if (result == DownloadStore.ACCEPTED_NEW) transfers++;
                check(result == 6700, "Replay did not return the first job");
            }
            check(DownloadStore.list(context).size() == 1 && transfers == 0, "Duplicate transfer");
            entry.requestId = "intentional-retry";
            check(DownloadStore.accept(context, entry) == DownloadStore.ACCEPTED_NEW, "Retry rejected");
            check(DownloadStore.acceptedJob(context, REQUEST) == 6700 &&
                DownloadStore.acceptedJob(context, entry.requestId) == 6700, "Lost earlier receipt");
            report.putString("result", "passed job=6700 replays=3 extraTransfers=0");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            report.putString("error", failure.toString());
            finish(Activity.RESULT_CANCELED, report);
        }
    }

    private void terminate(String point) {
        Bundle state = new Bundle();
        state.putString("boundary", point);
        sendStatus(1, state);
        Process.killProcess(Process.myPid());
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
