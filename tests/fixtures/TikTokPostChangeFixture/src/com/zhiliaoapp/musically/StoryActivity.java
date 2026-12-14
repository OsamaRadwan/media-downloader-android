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
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Test-only Story whose tab may change behind the Share sheet. */
public final class StoryActivity extends Activity {
    private static final String TAG = "TikTokStoryFixture";
    private boolean secondTab;
    private boolean arabic;
    private String copyLabel;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        arabic = getIntent().getBooleanExtra("arabic_story", false);
        copyLabel = arabic ? "نسخ الرابط" : "Copy link";
        FrameLayout outer = new FrameLayout(this);
        if (arabic) outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        outer.setId(R.id.viewpager);
        FrameLayout viewer = new FrameLayout(this);
        viewer.setId(R.id.vp_story_immersive_feed);
        outer.addView(viewer, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout collection = new FrameLayout(this);
        collection.setId(R.id.vp_story_collection);
        collection.setBackgroundColor(0xFF263D57);
        viewer.addView(collection, new FrameLayout.LayoutParams(-1, -1));

        TextView title = new TextView(this);
        title.setId(R.id.title);
        title.setText("fixture_account");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        FrameLayout.LayoutParams titlePosition = new FrameLayout.LayoutParams(-2, -2,
            Gravity.LEFT | Gravity.TOP);
        titlePosition.leftMargin = 90;
        titlePosition.topMargin = 100;
        collection.addView(title, titlePosition);

        TextView scene = new TextView(this);
        scene.setText("Story tab one");
        scene.setTextColor(Color.WHITE);
        scene.setTextSize(30);
        scene.setGravity(Gravity.CENTER);
        collection.addView(scene, new FrameLayout.LayoutParams(-1, -1));

        Button share = new Button(this);
        String shareLabel = arabic ? "مشاركة" : "Share";
        share.setText(shareLabel);
        share.setContentDescription(shareLabel);
        FrameLayout.LayoutParams sharePosition = new FrameLayout.LayoutParams(140, 120,
            (arabic ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM);
        if (arabic) sharePosition.leftMargin = 22;
        else sharePosition.rightMargin = 22;
        sharePosition.bottomMargin = 70;
        collection.addView(share, sharePosition);
        share.setOnClickListener(view -> {
            String currentTab = secondTab ? "tab_two" : "tab_one";
            String currentLink = "https://www.tiktok.com/@fixture_account/video/" +
                (secondTab ? "7722222222222222222" : "7711111111111111111");
            Log.i(TAG, "share_clicked=" + currentTab);
            if (arabic) Log.i(TAG, "Arabic share left=" + share.getLeft());
            Runnable moveTab = () -> {
                secondTab = true;
                scene.setText("Story tab two");
                AccessibilityEvent moved = AccessibilityEvent.obtain(
                    AccessibilityEvent.TYPE_VIEW_SCROLLED);
                moved.setPackageName(getPackageName());
                moved.setClassName(FrameLayout.class.getName());
                moved.setSource(collection);
                moved.setScrollDeltaX(500);
                ViewParent parent = collection.getParent();
                boolean sent = parent.requestSendAccessibilityEvent(collection, moved);
                Log.i(TAG, "story_tab_moved=two sent=" + sent);
            };
            Runnable copy = () -> {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("story", currentLink));
                Log.i(TAG, "copied=" + currentTab);
            };
            Runnable openSheet = () -> {
                if (getIntent().getBooleanExtra("direct_tile", false) ||
                    getIntent().getBooleanExtra("expanding_tile", false) ||
                    getIntent().getBooleanExtra("opening_row", false) ||
                    getIntent().getBooleanExtra("covered_row", false) ||
                    getIntent().getBooleanExtra("clipped_tile", false) ||
                    getIntent().getBooleanExtra("competing_tiles", false)) {
                    openTile(copy);
                } else {
                    new AlertDialog.Builder(this).setItems(new String[]{copyLabel},
                        (dialog, which) -> copy.run()).show();
                }
            };
            if (!secondTab && getIntent().getBooleanExtra("move_after_share", false)) {
                collection.postDelayed(moveTab, 200);
                collection.postDelayed(openSheet, 450);
            } else {
                openSheet.run();
                if (!secondTab && getIntent().getBooleanExtra("move_behind_sheet", false))
                    collection.postDelayed(moveTab, 200);
            }
        });
        setContentView(outer);
        Log.i(TAG, "ready moveAfterShare=" +
            getIntent().getBooleanExtra("move_after_share", false));
    }

    // One named clickable parent and a second, non-clickable label inside it.
    // Reproduce the bounds of a compact share tile without a source resource ID.
    private void openTile(Runnable copy) {
        FrameLayout row = new FrameLayout(this);
        if (arabic) row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int copySide = arabic ? Gravity.RIGHT : Gravity.LEFT;
        int otherSide = arabic ? Gravity.LEFT : Gravity.RIGHT;
        FrameLayout tile = new FrameLayout(this);
        if (!getIntent().getBooleanExtra("caption_only", false)) tile.setContentDescription(copyLabel);
        TextView caption = new TextView(this);
        caption.setId(android.R.id.text1);
        caption.setText(copyLabel);
        caption.setGravity(Gravity.CENTER);
        if (getIntent().getBooleanExtra("panel_only", false)) {
            // The action has no ID. Only its physical group can be addressed.
            row.setId(R.id.share_actions);
            row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        } else if (getIntent().getBooleanExtra("single_label", false)) {
            // One independently named, addressable button. No caption alias.
            tile.setId(android.R.id.button1);
        } else tile.addView(caption, new FrameLayout.LayoutParams(160, 70, Gravity.BOTTOM));
        row.addView(tile, new FrameLayout.LayoutParams(160, 210, copySide));
        AlertDialog sheet = new AlertDialog.Builder(this).setTitle(arabic ? "مشاركة" : "Share").setView(row).create();
        tile.setOnClickListener(v -> {
            if (arabic && (tile.getLeft() < row.getWidth() / 2 ||
                    row.getLayoutDirection() != View.LAYOUT_DIRECTION_RTL)) {
                Log.e(TAG, "WRONG unmirrored tile");
            }
            copy.run();
            sheet.dismiss();
        });
        if (getIntent().getBooleanExtra("competing_tiles", false)) {
            Button wrong = new Button(this);
            wrong.setText(copyLabel);
            wrong.setOnClickListener(v -> Log.e(TAG, "WRONG second tile"));
            row.addView(wrong, new FrameLayout.LayoutParams(160, 210, otherSide));
        }
        boolean growing = getIntent().getBooleanExtra("expanding_tile", false);
        if (growing || getIntent().getBooleanExtra("clipped_tile", false)) caption.setScaleY(.15f);
        // Sibling tiles may occupy the same bounds at the start of a menu animation.
        boolean opening = getIntent().getBooleanExtra("opening_row", false);
        if (opening || getIntent().getBooleanExtra("covered_row", false)) {
            Button neighbour = new Button(this);
            neighbour.setText("Other");
            neighbour.setOnClickListener(v -> Log.e(TAG, "WRONG overlapping tile"));
            boolean partial = getIntent().getBooleanExtra("partial_cover", false);
            row.addView(neighbour, new FrameLayout.LayoutParams(partial ? 112 : 160, 210, copySide));
            if (opening) neighbour.postDelayed(() -> {
                neighbour.setLayoutParams(new FrameLayout.LayoutParams(160, 210, otherSide));
                Log.i(TAG, "tile settled");
            }, 490);
        }
        sheet.show();
        if (growing) caption.postDelayed(() -> {
            caption.setScaleY(1f);
            Log.i(TAG, "tile settled");
        }, 490);
    }
}
