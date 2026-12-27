package com.zhiliaoapp.musically;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Test-only rotated player that can advance while its Share sheet is open. */
public final class LandscapeActivity extends Activity {
    private static final String TAG = "TikTokLandscapeFixture";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout pager = new FrameLayout(this);
        pager.setId(R.id.viewpager);
        pager.setBackgroundColor(Color.BLACK);
        FrameLayout post = new FrameLayout(this);
        post.setId(R.id.view_rootview);
        pager.addView(post, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout player = new FrameLayout(this);
        player.setId(R.id.player_view);
        post.addView(player, new FrameLayout.LayoutParams(-1, -1));
        setContentView(pager);

        pager.post(() -> {
            int width = pager.getWidth();
            int height = pager.getHeight();
            FrameLayout video = new FrameLayout(this);
            video.setBackgroundColor(0xFF225588);
            player.addView(video, new FrameLayout.LayoutParams(width * 3 / 4, height,
                Gravity.LEFT | Gravity.TOP));
            TextView scene = new TextView(this);
            scene.setText("First rotated post");
            scene.setTextColor(Color.WHITE);
            scene.setTextSize(28);
            scene.setGravity(Gravity.CENTER);
            video.addView(scene, new FrameLayout.LayoutParams(-1, -1));

            Button share = new Button(this);
            share.setText("Share");
            share.setContentDescription("Fixture rotated Share");
            int size = Math.max(60, height / 10);
            FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(size, size,
                Gravity.LEFT | Gravity.TOP);
            position.leftMargin = width * 5 / 6 - size / 2;
            position.topMargin = height * 9 / 100 - size / 2;
            post.addView(share, position);
            share.setOnClickListener(view -> {
                Log.i(TAG, "share_clicked=first");
                Runnable advance = () -> {
                    scene.setText("Second rotated post");
                    AccessibilityEvent moved = AccessibilityEvent.obtain(
                        AccessibilityEvent.TYPE_VIEW_SCROLLED);
                    moved.setPackageName(getPackageName());
                    moved.setClassName(FrameLayout.class.getName());
                    moved.setSource(pager);
                    moved.setScrollDeltaX(width / 2);
                    ViewParent parent = pager.getParent();
                    boolean sent = parent.requestSendAccessibilityEvent(pager, moved);
                    Log.i(TAG, "pager_moved=second sent=" + sent);
                };
                if (getIntent().getBooleanExtra("move_after_share", false)) advance.run();
                AlertDialog sheet = new AlertDialog.Builder(this).setItems(new String[]{"Copy link"},
                    (dialog, which) -> {
                        ClipboardManager clipboard = (ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                        clipboard.setPrimaryClip(ClipData.newPlainText("post",
                            "https://www.tiktok.com/@fixture_first/video/7711111111111111111"));
                        Log.i(TAG, "copied=first");
                        if (getIntent().getBooleanExtra("scroll_after_copy", false)) {
                            advance.run();
                            Log.i(TAG, "scroll_after_copy=second");
                        }
                    }).create();
                if (getIntent().getBooleanExtra("expose_change", false)) pager.postDelayed(sheet::show, 300);
                else sheet.show();
            });
            Log.i(TAG, "ready moveAfterShare=" +
                getIntent().getBooleanExtra("move_after_share", false));
        });
    }
}
