package com.instagram.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Test-only same-account Story tabs with different exact IDs. */
public final class StoryActivity extends Activity {
    private static final String TAG = "InstagramStoryFixture";
    private boolean secondTab;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        root.setId(R.id.reel_viewer_root);
        root.setBackgroundColor(0xFF273452);
        setContentView(root);

        TextView header = new TextView(this);
        header.setId(R.id.reel_viewer_text_container);
        header.setText("fixture.account");
        header.setContentDescription("fixture.account's story, 22 hours ago");
        header.setTextColor(Color.WHITE);
        header.setTextSize(24);
        FrameLayout.LayoutParams headerPosition = new FrameLayout.LayoutParams(-2, -2,
            Gravity.LEFT | Gravity.TOP);
        headerPosition.leftMargin = 70;
        headerPosition.topMargin = 80;
        root.addView(header, headerPosition);

        TextView scene = new TextView(this);
        scene.setText("Instagram Story tab one");
        scene.setTextColor(Color.WHITE);
        scene.setTextSize(28);
        scene.setGravity(Gravity.CENTER);
        root.addView(scene, new FrameLayout.LayoutParams(-1, -1));

        Button share = new Button(this);
        share.setId(R.id.toolbar_reshare_button);
        share.setText("Share");
        share.setContentDescription("Share");
        FrameLayout.LayoutParams sharePosition = new FrameLayout.LayoutParams(145, 120,
            Gravity.RIGHT | Gravity.BOTTOM);
        sharePosition.rightMargin = 22;
        sharePosition.bottomMargin = 75;
        root.addView(share, sharePosition);
        share.setOnClickListener(view -> {
            String tab = secondTab ? "two" : "one";
            String link = "https://www.instagram.com/stories/fixture.account/" +
                (secondTab ? "4039520695896226267" : "4039520695896226266") +
                "/?igsh=fixture_token";
            Log.i(TAG, "share_clicked=" + tab);
            if (!secondTab && getIntent().getBooleanExtra("move_behind_sheet", false)) {
                root.postDelayed(() -> {
                    secondTab = true;
                    scene.setText("Instagram Story tab two");
                    Log.i(TAG, "tab_moved=two");
                }, 200);
            }
            new AlertDialog.Builder(this).setItems(new String[]{"Copy link"},
                (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                    String result = getIntent().getBooleanExtra("wrong_account", false)
                        ? link.replace("fixture.account", "another.account") : link;
                    clipboard.setPrimaryClip(ClipData.newPlainText("story", result));
                    Log.i(TAG, "copied=" + tab);
                    if (getIntent().getBooleanExtra("scroll_after_copy", false)) {
                        secondTab = true;
                        scene.setText("Instagram Story tab two");
                        Log.i(TAG, "scroll_after_copy=second");
                    }
                }).show();
        });
        Log.i(TAG, "ready moveBehindSheet=" +
            getIntent().getBooleanExtra("move_behind_sheet", false));
    }
}
