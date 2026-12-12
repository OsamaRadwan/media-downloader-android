package com.codex.sharefixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Deterministic social-app screen for multi-selector and nested-action scans. */
public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(48, 96, 48, 48);
        TextView heading = new TextView(this);
        heading.setText("Six Share actions with nested and unlabeled parents");
        heading.setTextSize(22);
        page.addView(heading);
        boolean overlap = getPreferences(MODE_PRIVATE).getBoolean("overlap", false);
        if (getIntent().hasExtra("overlap")) {
            overlap = getIntent().getBooleanExtra("overlap", false);
            getPreferences(MODE_PRIVATE).edit().putBoolean("overlap", overlap).apply();
        }
        if (overlap) {
            heading.setText("Two distinct Share actions at the same bounds");
            FrameLayout stack = new FrameLayout(this);
            for (int id : new int[]{R.id.first_share_button, R.id.second_share_button}) {
                Button share = new Button(this);
                share.setId(id);
                share.setText("Share");
                share.setContentDescription("Share");
                share.setOnClickListener(view -> new AlertDialog.Builder(this)
                    .setItems(new String[]{"Copy link"}, (dialog, which) -> { })
                    .show());
                stack.addView(share, new FrameLayout.LayoutParams(320, 120));
            }
            page.addView(stack, new LinearLayout.LayoutParams(320, 120));
            setContentView(page);
            return;
        }
        addPost(page, "Fixture post A", R.id.first_share_button, "Share");
        addPost(page, "Fixture post B", R.id.second_share_button, "Share 2");
        addPost(page, "Fixture post C", R.id.third_share_button, "Share 3");
        addPost(page, "Fixture post D", R.id.fourth_share_button, "Share 4");
        addPost(page, "Fixture post E", R.id.fifth_share_button, "Share 5");
        addPost(page, "Fixture post F", R.id.sixth_share_button, "Share 6");
        setContentView(page);
    }

    private void addPost(LinearLayout page, String title, int shareId, String shareLabel) {
        TextView post = new TextView(this);
        post.setText(title);
        post.setTextSize(20);
        post.setPadding(0, 80, 0, 24);
        page.addView(post);
        View.OnClickListener openShare = (View view) -> new AlertDialog.Builder(this)
            .setItems(new String[] { "Copy link" }, (dialog, which) -> { })
            .show();
        if (shareId == R.id.first_share_button) {
            LinearLayout share = new LinearLayout(this);
            share.setId(shareId);
            share.setContentDescription(shareLabel);
            share.setOnClickListener(openShare);
            TextView label = new TextView(this);
            label.setText(shareLabel);
            label.setTextSize(20);
            label.setOnClickListener(openShare);
            share.addView(label, new LinearLayout.LayoutParams(240, 80));
            page.addView(share, new LinearLayout.LayoutParams(320, 120));
        } else if (shareId == R.id.second_share_button) {
            LinearLayout share = new LinearLayout(this);
            share.setOnClickListener(openShare);
            TextView label = new TextView(this);
            label.setText(shareLabel);
            label.setTextSize(20);
            share.addView(label, new LinearLayout.LayoutParams(240, 80));
            page.addView(share, new LinearLayout.LayoutParams(320, 120));
        } else {
            Button share = new Button(this);
            share.setId(shareId);
            share.setText(shareLabel);
            share.setContentDescription(shareLabel);
            share.setOnClickListener(openShare);
            page.addView(share, new LinearLayout.LayoutParams(320, 120));
        }
    }
}
