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
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Test-only two-column feed with two Share rows at the same height. */
public final class MainActivity extends Activity {
    private static final String TAG = "InstagramColumnsFixture";
    private ScrollView leftScroll;
    private boolean moveAfterShare;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        showPosts();
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        showPosts();
    }

    private void showPosts() {
        boolean omitLeft = getIntent().getBooleanExtra("omit_left", false);
        boolean omitRight = getIntent().getBooleanExtra("omit_right", false);
        boolean scrollLeft = getIntent().getBooleanExtra("scroll_left", false);
        moveAfterShare = getIntent().getBooleanExtra("move_after_share", false);
        leftScroll = null;
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setBackgroundColor(Color.WHITE);
        int statusBarId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (statusBarId != 0)
            columns.setPadding(0, getResources().getDimensionPixelSize(statusBarId), 0, 0);
        View left = omitLeft ? blankColumn() :
            scrollLeft ? scrollingLeftColumn(height) : column("left", height);
        columns.addView(left,
            new LinearLayout.LayoutParams(width / 2, -1));
        if (omitRight) {
            columns.addView(blankColumn(),
                new LinearLayout.LayoutParams(width / 2, -1));
        } else {
            columns.addView(column("right", height),
                new LinearLayout.LayoutParams(width / 2, -1));
        }
        setContentView(columns);
        Log.i(TAG, "showPosts omitLeft=" + omitLeft + " omitRight=" +
            omitRight + " scrollLeft=" + scrollLeft +
            " moveAfterShare=" + moveAfterShare +
            " size=" + width + "x" + height);
    }

    private FrameLayout blankColumn() {
        FrameLayout blank = new FrameLayout(this);
        blank.setBackgroundColor(Color.rgb(224, 224, 224));
        return blank;
    }

    private LinearLayout column(String side, int height) {
        return post(side, height, height * 3 / 4);
    }

    private ScrollView scrollingLeftColumn(int height) {
        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);
        leftScroll = scroll;
        LinearLayout feed = new LinearLayout(this);
        feed.setOrientation(LinearLayout.VERTICAL);
        feed.addView(post("left1", height, height * 11 / 20));
        feed.addView(post("left2", height, height * 11 / 20));
        scroll.addView(feed);
        return scroll;
    }

    private LinearLayout post(String side, int height, int mediaHeight) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(12, 0, 12, 0);
        TextView header = new TextView(this);
        header.setId(R.id.row_feed_profile_header);
        header.setContentDescription(side + " account");
        header.setText(side + " account");
        header.setTextSize(22);
        header.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(header, new LinearLayout.LayoutParams(-1, height / 16));

        FrameLayout media = new FrameLayout(this);
        media.setId(R.id.media_group);
        media.setContentDescription(side + " post media");
        media.setBackgroundColor(side.startsWith("left") ?
            Color.rgb(165, 204, 249) : Color.rgb(249, 185, 165));
        TextView title = new TextView(this);
        title.setText(side.toUpperCase() + " POST");
        title.setTextSize(36);
        title.setGravity(Gravity.CENTER);
        media.addView(title, new FrameLayout.LayoutParams(-1, -1));
        column.addView(media, new LinearLayout.LayoutParams(-1, mediaHeight));

        Button share = new Button(this);
        share.setId(R.id.row_feed_button_share);
        share.setText("Share " + side);
        share.setContentDescription("Send post. " + side);
        share.setOnClickListener(view -> {
            Log.i(TAG, "clicked=" + side);
            if (moveAfterShare && leftScroll != null && side.startsWith("left"))
                leftScroll.postDelayed(() -> {
                    leftScroll.scrollTo(0, height / 2);
                    Log.i(TAG, "movedLeftAfterShare scrollY=" + leftScroll.getScrollY());
                }, 200);
            new AlertDialog.Builder(this).setItems(new String[]{"Copy link"},
                (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("post",
                        "https://www.instagram.com/p/" + side + "12345/"));
                    Log.i(TAG, "copied=" + side);
                }).show();
        });
        column.addView(share, new LinearLayout.LayoutParams(
            getResources().getDisplayMetrics().widthPixels / 6, height / 10));
        return column;
    }
}
