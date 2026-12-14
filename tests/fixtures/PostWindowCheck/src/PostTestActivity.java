package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Dialog;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

public final class PostTestActivity extends Activity {
    FrameLayout page;
    Dialog sheet, cover;
    ImageView arrow;
    volatile int closes, shares, copies;
    volatile String selected = "";
    int width, height;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        width = getResources().getDisplayMetrics().widthPixels;
        height = getResources().getDisplayMetrics().heightPixels;
        page = new FrameLayout(this);
        setContentView(page);
        page.setId(id("noteDetailRoot"));
        label(page, "nickNameTV", "Test creator", 20, 120, width / 2, 120);
        label(page, "noteTitleTV", "Test title", 20, 300, width / 2, 120);
    }

    int id(String name) { return getResources().getIdentifier(name, "id", getPackageName()); }

    TextView label(FrameLayout parent, String name, String text, int x, int y, int w, int h) {
        TextView view = new TextView(this);
        if (name != null) view.setId(id(name));
        view.setText(text);
        view.setContentDescription(text);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.leftMargin = x;
        p.topMargin = y;
        parent.addView(view, p);
        return view;
    }

    void showSheet() {
        sheet = new Dialog(this);
        FrameLayout panel = new FrameLayout(this);
        label(panel, "shareTitle", "Share to", 20, 10, width / 2, 110);
        label(panel, "cancel", "Close", width - 205, 10, 140, 110)
            .setOnClickListener(v -> { closes++; sheet.dismiss(); });
        label(panel, null, "Copy link", 70, 160, 240, 125)
            .setOnClickListener(v -> copies++); // Intentionally keep this window open.
        sheet.setContentView(panel);
        sheet.getWindow().setGravity(Gravity.BOTTOM);
        sheet.show();
        sheet.getWindow().setLayout(width, height / 4);
    }

    void showCover() {
        cover = new Dialog(this);
        TextView text = new TextView(this);
        text.setText("Unrelated dialog");
        cover.setContentView(text);
        cover.show();
    }

    void portrait() {
        page.removeAllViews();
        page.setId(id("matrix_video_feed_note_detail_list"));
        label(page, "navBarShareBtn", "Share", width - 150, 105, 120, 90)
            .setOnClickListener(v -> { shares++; showSheet(); });
    }

    void columns() {
        page.removeAllViews();
        page.setId(android.view.View.NO_ID);
        for (int i = 0; i < 2; i++) {
            int left = i * width / 2;
            String side = i == 0 ? "left" : "right";
            label(page, "row_feed_profile_header", "Same account", left, 120, width / 2, 100);
            TextView media = label(page, "media_group", "Same media description", left,
                220, width / 2, height / 2);
            media.setBackgroundColor(i == 0 ? 0xffcde5ff : 0xffffddbb);
            label(page, "row_feed_button_share", "Send post.", left + 30,
                220 + height / 2, width / 6, 120).setOnClickListener(v -> selected = side);
        }
        arrow = new ImageView(this);
        arrow.setImageResource(android.R.drawable.stat_sys_download);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(90, 90);
        p.topMargin = height / 3;
        page.addView(arrow, p);
    }

    void recommendation(boolean listVisible) {
        page.removeAllViews();
        page.setId(listVisible ? id("sticky_header_list") : android.view.View.NO_ID);
        page.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (!listVisible) label(page, "media_group", "Clipped post", 0, 0, width, 150);
        label(page, null, "Share", width / 2, height / 2, 140, 105)
            .setOnClickListener(v -> selected = "external");
    }

    void feed(String mode) {
        page.removeAllViews();
        page.setId(android.view.View.NO_ID);
        android.widget.ScrollView pager = new android.widget.ScrollView(this);
        pager.setId(id("viewpager"));
        FrameLayout post = new FrameLayout(this);
        post.setId(id("view_rootview"));
        post.setMinimumHeight(height * 2);
        post.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        pager.addView(post, width, height * 2);
        page.addView(pager);
        // On Android 15 the activity may start under the status bar. Place
        // the test tab inside the visible area on both full and inset pages.
        int[] origin = new int[2];
        page.getLocationOnScreen(origin);
        android.view.WindowInsets insets = page.getRootWindowInsets();
        int top = insets == null ? 0 : insets.getSystemWindowInsetTop();
        int tabY = Math.max(0, top - origin[1]) + 20;
        label(page, null, "For You", 40, tabY, width / 2, 100).setId(android.R.id.text1);
        page.findViewById(android.R.id.text1).setSelected(!"other".equals(mode));
        label(post, "long_press_layout", "LIVE", 25, 220, 150, 90);
        if (!"ordinary".equals(mode))
            label(post, "tv_live_tips", "Tap to watch LIVE", 30, height / 2, width / 2, 90);
        if ("overlap".equals(mode))
            label(page, "view_rootview", "Second post", 25, 360, width / 2, 90);
    }

    void competingShare() {
        label(page, "row_feed_button_share", "Send post.", width / 2 + width / 4,
            220 + height / 2, width / 6, 120).setOnClickListener(v -> selected = "other");
    }
}
