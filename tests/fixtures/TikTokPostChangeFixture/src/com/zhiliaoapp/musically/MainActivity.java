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
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Test-only feed whose current post can change behind its Share sheet. */
public final class MainActivity extends Activity {
    private static final String TAG = "TikTokPostChangeFixture";
    private TextView creator;
    private TextView caption;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        FrameLayout pager = new FrameLayout(this);
        pager.setId(R.id.viewpager);
        pager.setBackgroundColor(Color.BLACK);
        FrameLayout post = new FrameLayout(this);
        post.setId(R.id.view_rootview);
        pager.addView(post, new FrameLayout.LayoutParams(-1, -1));

        creator = new TextView(this);
        creator.setId(R.id.title);
        creator.setTextColor(Color.WHITE);
        creator.setTextSize(24);
        creator.setText("fixture_first");
        FrameLayout.LayoutParams creatorPosition = new FrameLayout.LayoutParams(
            width * 2 / 3, height / 12, Gravity.BOTTOM | Gravity.LEFT);
        creatorPosition.leftMargin = width / 20;
        creatorPosition.bottomMargin = height / 6;
        post.addView(creator, creatorPosition);

        caption = new TextView(this);
        caption.setId(R.id.desc);
        caption.setTextColor(Color.WHITE);
        caption.setTextSize(20);
        caption.setText("First visible post caption");
        FrameLayout.LayoutParams captionPosition = new FrameLayout.LayoutParams(
            width * 2 / 3, height / 10, Gravity.BOTTOM | Gravity.LEFT);
        captionPosition.leftMargin = width / 20;
        captionPosition.bottomMargin = height / 12;
        post.addView(caption, captionPosition);

        Button share = new Button(this);
        share.setId(R.id.share_video);
        share.setText("Share video");
        share.setContentDescription("Share video");
        FrameLayout.LayoutParams sharePosition = new FrameLayout.LayoutParams(
            width / 5, height / 12, Gravity.RIGHT | Gravity.BOTTOM);
        sharePosition.rightMargin = width / 30;
        sharePosition.bottomMargin = height / 4;
        post.addView(share, sharePosition);
        share.setOnClickListener(view -> {
            Log.i(TAG, "clicked=first");
            if (getIntent().getBooleanExtra("move_after_share", false)) {
                post.postDelayed(() -> {
                    creator.setText("fixture_second");
                    caption.setText("Second visible post caption");
                    Log.i(TAG, "changed_visible_post=second");
                }, 200);
            }
            new AlertDialog.Builder(this).setItems(new String[]{"Copy link"},
                (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("post",
                        "https://www.tiktok.com/@fixture_first/video/7711111111111111111"));
                    Log.i(TAG, "copied=first");
                }).show();
        });
        setContentView(pager);
        Log.i(TAG, "moveAfterShare=" +
            getIntent().getBooleanExtra("move_after_share", false));
    }
}
