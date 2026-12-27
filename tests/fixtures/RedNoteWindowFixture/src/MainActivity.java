package com.xingin.xhs;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Isolated only. Shares the source package name so normal release controls apply. */
public class MainActivity extends Activity {
    private static final String TAG = "RedNoteFixture";
    private String mode;
    private int post;
    private boolean inDetail;
    private TextView title;
    private FrameLayout stack;
    private View zoom;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // API 35 lays out this activity behind the system bars. Keep the
        // controls reachable through every transition. An explicit raw
        // window is still available to test rejection under a system bar.
        if (android.os.Build.VERSION.SDK_INT >= 35 && !getIntent().getBooleanExtra("raw_window", false)) {
            View content = findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((v, window) -> {
                android.graphics.Insets safe = window.getInsets(
                    android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return window;
            });
        }
        mode = getIntent().getStringExtra("mode");
        post = getIntent().getIntExtra("post", 1);
        if (mode == null) mode = "feed";
        if (mode.startsWith("photo") || mode.startsWith("search")) photo(false);
        else if (mode.startsWith("zoom")) zoomDetail();
        else if (this instanceof WideActivity) landscape();
        else detail(mode.startsWith("feed"));
    }

    private int dp(int v) { return Math.round(getResources().getDisplayMetrics().density * v); }
    private TextView label(String s, int id) {
        TextView v = new TextView(this);
        v.setId(id);
        v.setText(s);
        v.setGravity(Gravity.CENTER);
        return v;
    }
    private Button action(String s, int id, Runnable run) {
        Button b = new Button(this);
        b.setId(id);
        b.setText(s);
        b.setContentDescription(s);
        b.setOnClickListener(v -> run.run());
        return b;
    }
    private void wrong() { Log.e(TAG, "WRONG button"); }

    private void detail(boolean feed) {
        inDetail = true;
        LinearLayout layout = new LinearLayout(this);
        layout.setId(feed ? R.id.matrix_video_feed_note_detail_list : R.id.noteDetailRoot);
        layout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        boolean clue = !mode.contains("anonymous");
        bar.addView(label(clue ? "Fixture author" : "", feed ? R.id.matrixNickNameView :
            R.id.nickNameTV), new LinearLayout.LayoutParams(0, -1, 1f));
        if (mode.contains("replaced")) {
            bar.addView(action("Report", R.id.moreOperateIV, this::wrong), dp(98), -1);
        } else if (!feed && !mode.contains("share")) {
            bar.addView(action("More", R.id.moreOperateIV, () -> open("more")), dp(98), -1);
        } else {
            boolean changed = getIntent().getBooleanExtra("changed_button", false);
            bar.addView(action(changed ? "Share this collection" : "Share",
                changed ? R.id.alternate_control : R.id.navBarShareBtn, () -> open("share")), dp(98), -1);
        }
        layout.addView(bar, -1, dp(60));
        title = label(clue ? "Post " + post : "", feed ? R.id.noteContentText : R.id.noteTitleTV);
        layout.addView(title, new LinearLayout.LayoutParams(-1, 0, 1f));
        layout.addView(label("Say something", View.NO_ID), -1, dp(64));
        setContentView(layout);
    }

    // A full viewer can cover the detail without making its More node invisible.
    private void zoomDetail() {
        stack = new FrameLayout(this);
        LinearLayout detail = new LinearLayout(this);
        detail.setId(R.id.noteDetailRoot);
        detail.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        boolean anonymous = mode.contains("anonymous");
        bar.addView(label(anonymous ? "" : "Fixture author", R.id.nickNameTV),
            new LinearLayout.LayoutParams(0, -1, 1f));
        bar.addView(action("More", R.id.moreOperateIV, () -> {
            if (zoom != null) wrong();
            else open("more");
        }), dp(98), -1);
        detail.addView(bar, -1, dp(60));
        FrameLayout list = new FrameLayout(this);
        list.setId(R.id.imageListView);
        FrameLayout slot = new FrameLayout(this);
        slot.setId(R.id.photoImageViewLayout);
        TextView image = label("Photo " + post, R.id.photoImageView);
        image.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                Log.i(TAG, "reopened zoom");
                if (mode.equals("zoom_slow")) stack.postDelayed(this::showZoom, 570);
                else showZoom();
            }
            return true;
        });
        boolean sticker = mode.startsWith("zoom_sticker");
        if (sticker) {
            FrameLayout media = new FrameLayout(this);
            media.setId(R.id.mediaContainer);
            media.addView(image);
            slot.addView(media);
            FrameLayout overlay = new FrameLayout(this);
            overlay.setId(R.id.floatingStickerViewV2);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            if (mode.endsWith("_action")) overlay.setOnClickListener(v -> wrong());
            if (mode.endsWith("_badge")) overlay.addView(action("Report", View.NO_ID, this::wrong));
            if (mode.endsWith("_label")) overlay.setContentDescription("Sticker");
            if (mode.endsWith("_inset")) {
                FrameLayout.LayoutParams inset = new FrameLayout.LayoutParams(-1, -1);
                inset.setMargins(dp(10), dp(10), dp(10), dp(10));
                slot.addView(overlay, inset);
            } else slot.addView(overlay);
        } else slot.addView(image);
        list.addView(slot);
        FrameLayout photoArea = new FrameLayout(this);
        photoArea.addView(list);
        if (mode.startsWith("zoom_slot") || sticker) {
            FrameLayout overlay = new FrameLayout(this);
            overlay.setId(R.id.floatContainer);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            if (!sticker && mode.endsWith("_action")) overlay.setOnClickListener(v -> wrong());
            if (!sticker && mode.endsWith("_badge")) overlay.addView(action("Report", View.NO_ID, this::wrong));
            photoArea.addView(overlay);
        }
        detail.addView(photoArea, new LinearLayout.LayoutParams(-1, 0, 1f));
        title = label(anonymous ? "" : "Post " + post, R.id.noteTitleTV);
        detail.addView(title, -1, dp(52));
        detail.addView(label("Say something", View.NO_ID), -1, dp(58));
        stack.addView(detail);
        setContentView(stack);
        showZoom();
        if (mode.equals("zoom_blocked")) coverImage();
    }

    private void coverImage() {
        TextView cover = label("Cover", View.NO_ID);
        cover.setBackgroundColor(0xff454565);
        cover.setOnClickListener(v -> wrong());
        stack.addView(cover);
    }

    private void showZoom() {
        FrameLayout layer = new FrameLayout(this);
        layer.setId(R.id.recyclerView);
        FrameLayout pane = new FrameLayout(this);
        pane.setId(R.id.photoImageViewLayout);
        pane.setBackgroundColor(0xffebf5ff);
        pane.addView(label("Zoom " + post, R.id.photoImageView),
            new FrameLayout.LayoutParams(-1, dp(216), Gravity.CENTER));
        pane.setOnClickListener(v -> {
            Log.i(TAG, "closed zoom");
            if (mode.equals("zoom_stuck")) return;
            stack.removeView(layer);
            zoom = null;
            if (mode.equals("zoom_changed")) title.setText("A different post");
            if (mode.startsWith("zoom_late")) {
                title.setText("");
                stack.postDelayed(() -> title.setText(mode.endsWith("_changed") ?
                    "A different post" : "Post " + post), 480);
            }
        });
        layer.addView(pane);
        zoom = layer;
        stack.addView(layer);
    }

    private void landscape() {
        FrameLayout outer = new FrameLayout(this);
        outer.setId(R.id.landscapeViewPager);
        FrameLayout player = new FrameLayout(this);
        player.setId(R.id.videoViewV2Wrapper);
        player.addView(label("Video " + post, View.NO_ID));
        boolean hidden = mode.contains("missing");
        player.addView(action(hidden ? "Report" : "Share", R.id.navBarShareBtn, () -> {
            if (hidden) wrong(); else open("player");
        }), new FrameLayout.LayoutParams(dp(100), dp(56), Gravity.TOP |
            (mode.contains("shift") ? Gravity.START : Gravity.END)));
        outer.addView(player);
        setContentView(outer);
    }

    private void photo(boolean visible) {
        inDetail = false;
        FrameLayout image = new FrameLayout(this);
        image.setId(R.id.section_image);
        TextView content = label("Photo " + post, R.id.iv_large_image);
        content.setBackgroundColor(0xffe8e4f7);
        content.setOnClickListener(v -> {
            Log.i(TAG, "revealed");
            if (visible) wrong();
            else if (!mode.contains("missing")) photo(true);
        });
        image.addView(content);
        if (mode.startsWith("search")) {
            image.addView(action("View note", R.id.tv_view_note, () -> {
                Log.i(TAG, "opened detail");
                detail(false);
            }), new FrameLayout.LayoutParams(dp(142), dp(60), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        } else if (visible || mode.contains("ready")) {
            image.addView(action("Share", R.id.section_share, () -> open("photo")),
                new FrameLayout.LayoutParams(dp(100), dp(60), Gravity.TOP | Gravity.END));
        }
        if (mode.contains("covered")) {
            TextView covering = label("Cover", View.NO_ID);
            // A Material button has elevation. An ordinary later child still
            // draws behind it. This control must actually intercept a touch.
            covering.setElevation(dp(20));
            covering.setBackgroundColor(0xff484856);
            covering.setOnClickListener(v -> Log.e(TAG, "WRONG cover"));
            image.addView(covering);
        }
        setContentView(image);
    }

    @Override public void onBackPressed() {
        if (mode.startsWith("search") && inDetail) {
            photo(false);
            Log.i(TAG, "returned to photo");
        } else {
            Log.e(TAG, "WRONG back");
            super.onBackPressed();
        }
    }

    private void open(String role) {
        Log.i(TAG, "opened=" + role);
        Dialog menu = new Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setId(R.id.shareRootContainer);
        panel.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.addView(label("Share", R.id.shareTitle), dp(180), dp(54));
        bar.addView(action("Close", R.id.cancel, () -> {
            Log.i(TAG, "closed once");
            if (mode.contains("transition")) {
                int mask = android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                        android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                getWindow().addFlags(mask);
                Log.i(TAG, "source window not interactive");
                getWindow().getDecorView().postDelayed(() -> {
                    getWindow().clearFlags(mask);
                    Log.i(TAG, "source interactive again");
                }, 380);
            }
            menu.dismiss();
        }), dp(100), dp(54));
        panel.addView(bar);
        panel.addView(action("Bookmark", View.NO_ID, this::wrong));
        panel.addView(action("Copy link", View.NO_ID, () -> {
            Runnable copy = () -> {
                Log.i(TAG, "copied=" + post);
                String key = String.format(Locale.ROOT, "%024x", post);
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(
                    "Test", "https://www.xiaohongshu.com/explore/" + key));
                if (mode.contains("changed")) title.setText("A different post");
                if (mode.equals("zoom_dialog")) coverImage();
                if (!mode.contains("sticky")) menu.dismiss();
                if (mode.endsWith("_scroll_after_copy")) {
                    // The next photo can have the same title and author. A real scroll
                    // must suppress the late Back or reopen, even with identical labels.
                    View list = findViewById(mode.startsWith("feed")
                        ? R.id.matrix_video_feed_note_detail_list : R.id.noteDetailRoot);
                    list.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                    AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_SCROLLED);
                    event.setScrollDeltaY(dp(240));
                    event.setScrollY(dp(240));
                    list.sendAccessibilityEventUnchecked(event);
                    Log.i(TAG, "scrolled after copy");
                }
            };
            if (mode.contains("delayed")) panel.postDelayed(copy, 1400);
            else copy.run();
        }));
        menu.setContentView(panel);
        menu.show();
    }
}
