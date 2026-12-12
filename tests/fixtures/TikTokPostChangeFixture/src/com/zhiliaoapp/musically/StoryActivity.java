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
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Test-only Story whose tab may change behind the Share sheet. */
public final class StoryActivity extends Activity {
    private static final String TAG = "TikTokStoryFixture";
    private boolean secondTab;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout outer = new FrameLayout(this);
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
        share.setText("Share");
        share.setContentDescription("Share");
        FrameLayout.LayoutParams sharePosition = new FrameLayout.LayoutParams(140, 120,
            Gravity.RIGHT | Gravity.BOTTOM);
        sharePosition.rightMargin = 22;
        sharePosition.bottomMargin = 70;
        collection.addView(share, sharePosition);
        share.setOnClickListener(view -> {
            String currentTab = secondTab ? "tab_two" : "tab_one";
            String currentLink = "https://www.tiktok.com/@fixture_account/video/" +
                (secondTab ? "7722222222222222222" : "7711111111111111111");
            Log.i(TAG, "share_clicked=" + currentTab);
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
            Runnable openSheet = () -> new AlertDialog.Builder(this).setItems(new String[]{"Copy link"},
                (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("story", currentLink));
                    Log.i(TAG, "copied=" + currentTab);
                }).show();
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
}
