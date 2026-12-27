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
import android.view.accessibility.AccessibilityNodeInfo;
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

        int example = getIntent().getIntExtra("button_case", 0);
        int item = getIntent().getIntExtra("button_item", 0);
        String copy = example == 3 ? "نسخ الرابط" : example == 8 ? "复制链接" : "Copy link";
        boolean moved = example >= 4 && example <= 6;
        boolean returned = example >= 17 && example <= 19;
        Button share = new Button(this);
        if (example == 0) {
            share.setId(R.id.share_video);
            share.setText("Share video");
            share.setContentDescription("Share video");
        } else {
            caption.setText("Visible selection " + item);
            Button other = new Button(this);
            other.setId(R.id.g65);
            other.setContentDescription(example == 13 ? "Share clip" : "Like video. 19 likes");
            other.setOnClickListener(v -> Log.e(TAG, "WRONG other action"));
            post.addView(other, actionPosition(width, height, !moved));
            share.setId(moved || returned ? R.id.k91 : R.id.g65);
            switch (example) {
                case 1: share.setContentDescription("Share video. 127 shares"); break;
                case 2: share.setContentDescription("Share this recording • 18.9K shares"); break;
                case 3: share.setContentDescription("مشاركة هذا المقطع، ١٢ مشاركة"); break;
                case 4: case 5: case 6: case 17: case 18: case 19:
                    share.setContentDescription("Share highlight. " + item + " shares"); break;
                case 7: share.setId(R.id.share_video); share.setText("1.8K"); break;
                case 8: share.setContentDescription("分享视频，17次分享"); break;
                case 9: share.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_CLICK, "Share this clip"));
                    }
                }); break;
                case 10: share.setTooltipText("Share highlight"); break;
                case 11: share.setContentDescription("Share recording with friends"); break;
                case 12: share.setId(R.id.share_video); share.setContentDescription("Publish"); break;
                case 13: share.setContentDescription("Share clip"); break;
                case 14: share.setText("95"); break;
                case 15: share.setText("Archive"); share.setContentDescription("Share"); break;
                case 16: share.setId(View.NO_ID); share.setContentDescription("Share clip"); break;
                default: throw new IllegalArgumentException("Unexpected case");
            }
        }
        post.addView(share, actionPosition(width, height, moved));
        share.setOnClickListener(view -> {
            if (example >= 11 && example <= 15) {
                Log.e(TAG, "WRONG invalid share"); return;
            }
            Log.i(TAG, "clicked=first");
            if (example != 0) Log.i(TAG, "openedItem=" + item);
            if (getIntent().getBooleanExtra("move_after_share", false)) {
                creator.setText("fixture_second");
                caption.setText("Second visible post caption");
                Log.i(TAG, "changed_visible_post=second");
            }
            AlertDialog sheet = new AlertDialog.Builder(this).setItems(new String[]{copy},
                (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText("post",
                        "https://www.tiktok.com/@fixture_first/video/" + (7711111111111111111L + item)));
                    if (example != 0) Log.i(TAG, "copiedItem=" + item);
                    Log.i(TAG, "copied=first");
                    if (getIntent().getBooleanExtra("scroll_after_copy", false)) {
                        creator.setText("fixture_second");
                        caption.setText("Second visible post caption");
                        android.view.accessibility.AccessibilityEvent scroll =
                            android.view.accessibility.AccessibilityEvent.obtain(
                                android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED);
                        scroll.setScrollDeltaY(720);
                        pager.sendAccessibilityEventUnchecked(scroll);
                        Log.i(TAG, "scroll_after_copy=second");
                    }
                }).create();
            if (getIntent().getBooleanExtra("expose_change", false)) pager.postDelayed(sheet::show, 300);
            else sheet.show();
        });
        setContentView(pager);
        if (example != 0) Log.i(TAG, "selectedItem=" + item);
        Log.i(TAG, "moveAfterShare=" +
            getIntent().getBooleanExtra("move_after_share", false));
    }

    private static FrameLayout.LayoutParams actionPosition(int width, int height, boolean raised) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            width / 5, height / 12, Gravity.RIGHT | Gravity.BOTTOM);
        params.rightMargin = width / 30;
        params.bottomMargin = raised ? height / 2 : height / 4;
        return params;
    }
}
