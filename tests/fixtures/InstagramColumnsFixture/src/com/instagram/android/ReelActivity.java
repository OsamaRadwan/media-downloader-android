package com.instagram.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** A retained Home action coexists with a live Reel rail. The selected item
 * is visible before Share. The clipboard can return a different, valid link. */
public final class ReelActivity extends Activity {
    private static final String TAG = "InstagramReelFixture";
    private static final String ITEM_A = "https://www.instagram.com/reel/PrismTestA1/";
    private static final String ITEM_B = "https://www.instagram.com/reel/PrismTestB2/";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        root.setId(R.id.clips_viewer_view_pager);
        root.setBackgroundColor(0xff203052);
        setContentView(root);
        TextView author = new TextView(this);
        author.setId(R.id.clips_author_username);
        author.setText("Fixture author");
        author.setTextColor(Color.WHITE);
        FrameLayout.LayoutParams creator = new FrameLayout.LayoutParams(-2, -2,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        // Preserve the original top row as a regression for a covered creator.
        if (getIntent().getBooleanExtra("inset_author", false))
            creator.topMargin = Math.round(getResources().getDisplayMetrics().density * 80);
        if (!getIntent().getBooleanExtra("hide_author", false)) root.addView(author, creator);
        TextView caption = new TextView(this);
        caption.setId(R.id.clips_caption_component);
        caption.setTextColor(Color.WHITE);
        caption.setText("Selected item A " + ITEM_A);
        if (getIntent().getBooleanExtra("conflicting_identity", false))
            caption.setContentDescription("Selected item B " + ITEM_B);
        if (getIntent().getBooleanExtra("described", false))
            caption.setContentDescription("Video description");
        root.addView(caption, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        Button previous = new Button(this);
        previous.setId(R.id.row_feed_button_share);
        previous.setText("Send");
        previous.setContentDescription("Send reel. Previous feed row");
        previous.setOnClickListener(v -> Log.e(TAG, "WRONG retained Home"));
        root.addView(previous, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.BOTTOM));

        boolean swapped = getIntent().getBooleanExtra("swapped", false);
        boolean wrong = getIntent().getBooleanExtra("wrong_result", false);
        boolean move = getIntent().getBooleanExtra("move_after_share", false);
        boolean sticky = getIntent().getBooleanExtra("sticky", false);
        Button rail = new Button(this);
        rail.setId(R.id.clips_viewer_share_button);
        rail.setText(swapped ? "Save" : "Share");
        rail.setContentDescription(rail.getText());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(140, 114, Gravity.RIGHT | Gravity.BOTTOM);
        params.rightMargin = 18;
        params.bottomMargin = 88;
        root.addView(rail, params);
        rail.setOnClickListener(v -> {
            if (swapped) {
                Log.e(TAG, "WRONG replaced button");
                return;
            }
            Log.i(TAG, "clicked=reel");
            Button copy = new Button(this);
            copy.setText("Copy link");
            AlertDialog menu = new AlertDialog.Builder(this).setView(copy).create();
            boolean returning = getIntent().getBooleanExtra("delayed_return", false);
            if (returning) {
                menu.setOnDismissListener(dialog -> {
                    Log.i(TAG, "sheet closed");
                    if (getIntent().getBooleanExtra("stay_hidden", false)) return;
                    root.postDelayed(() -> {
                        if (getIntent().getBooleanExtra("replace_on_return", false)) {
                            caption.setText("Selected item B " + ITEM_B);
                            Log.i(TAG, "replaced=B");
                        }
                        root.setVisibility(android.view.View.VISIBLE);
                        Log.i(TAG, "viewer returned");
                    }, 550);
                });
            }
            copy.setOnClickListener(button -> {
                if (returning) {
                    // Simulate a viewer rebuilding behind its retained sheet.
                    // The accessible item disappears after Share until the
                    // asynchronous return. The caller must not press again.
                    root.setVisibility(android.view.View.INVISIBLE);
                    Log.i(TAG, "viewer hidden");
                }
                getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText("Reel", wrong ? ITEM_B : ITEM_A));
                Log.i(TAG, wrong ? "copied=B" : "copied=A");
                if (!sticky) menu.dismiss();
            });
            menu.show();
            if (move) {
                caption.setText("Selected item B " + ITEM_B);
                Log.i(TAG, "replaced=B");
            }
        });
    }
}
