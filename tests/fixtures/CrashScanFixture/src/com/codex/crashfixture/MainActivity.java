package com.codex.crashfixture;

import android.app.Activity;
import android.os.Bundle;

/** Deterministic failure for checking scan-queue recovery after an app crash. */
public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        throw new IllegalStateException("Intentional test-app startup crash");
    }
}
