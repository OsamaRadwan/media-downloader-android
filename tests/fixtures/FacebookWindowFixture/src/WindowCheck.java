package com.facebook.katana;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Offline emulator test windows. All non-Copy actions only open a test dialog
 * or record a failure. This APK has no permissions, web content or accounts. */
public class WindowCheck extends Activity {
    public static final class Wide extends WindowCheck { }

    private static final String TAG = "OfflineWindow";
    private static final String BASE = "https://www.facebook.com/";
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    private String mode;
    private int item;
    private TextView story;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // Keep the Story position and its menu inside the usable window on
        // Android 15. Retain raw_window to reproduce the obscured layout.
        if (android.os.Build.VERSION.SDK_INT >= 35 && !getIntent().getBooleanExtra("raw_window", false)) {
            View content = findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = "feed";
        item = getIntent().getIntExtra("post", 8810010);
        if (mode.startsWith("feed")) {
            ScrollView list = new ScrollView(this);
            LinearLayout body = column();
            list.addView(body);
            setContentView(list);
            list.post(() -> {
                int height = list.getHeight() * 66 / 100;
                body.addView(card(item), FILL, height);
                body.addView(card(item + 1), FILL, height);
            });
        } else showViewer();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        return view;
    }

    private TextView label(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(13);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private Button button(int id, String name, View.OnClickListener click) {
        Button b = new Button(this);
        if (id != 0) b.setId(id);
        b.setContentDescription(name);
        b.setOnClickListener(click);
        return b;
    }

    private Button forbidden(String name) {
        return button(0, name, v -> Log.e(TAG, "WRONG action"));
    }

    private String link(int id) {
        if (mode.startsWith("feed")) return BASE + "Fixture/posts/" + id + "/";
        if (mode.startsWith("story")) return BASE + "stories/838380/FixtureCard" + id + "/";
        if (mode.startsWith("photo")) return BASE + "photo/?fbid=" + id;
        if (mode.startsWith("video") || mode.startsWith("wide")) return BASE + "watch/?v=" + id;
        return BASE + "reel/" + id + "/";
    }

    private LinearLayout card(int id) {
        LinearLayout box = column();
        box.setBackgroundColor((id & 1) == 0 ? 0xffdae3f1 : 0xfff5e3d9);
        box.addView(label("Author " + id), dp(152), dp(38));
        TextView content = label("Independently labeled test post " + id);
        if (!mode.equals("feed")) content.setContentDescription("Current post link: " + link(id));
        box.addView(content, FILL, dp(50));
        if (mode.equals("feedAmbiguous")) {
            TextView other = label(link(id + 2));
            other.setId(R.id.post_permalink);
            box.addView(other, FILL, dp(22));
        }
        box.addView(label("Photo 1 of 3"), new LinearLayout.LayoutParams(FILL, 0, 1f));
        LinearLayout row = column();
        row.setId(R.id.post_actions);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(forbidden("Share with friends"), dp(78), dp(48));
        String name = mode.equals("feedArabic") ? "مشاركة المنشور" :
            "Share button. Double tap to share the post.";
        row.addView(button(R.id.post_share, name, v -> sheet(id)), dp(110), dp(48));
        row.addView(forbidden("Share button. Double tap to share the post now."), dp(66), dp(48));
        box.addView(row, FILL, dp(56));
        return box;
    }

    private void showViewer() {
        LinearLayout box = column();
        boolean tab = mode.startsWith("story"), video = mode.startsWith("video") || mode.startsWith("wide");
        if (tab) {
            story = label("Story 2 of 5");
            box.addView(story, FILL, dp(36));
            box.addView(label("Story by Fixture Publisher"), FILL, dp(40));
        }
        if (mode.startsWith("reel")) box.addView(label("Reel details"), FILL, dp(30));
        if (mode.equals("reelAmbiguous")) box.addView(button(0, "Share", v -> Log.e(TAG, "WRONG second")), dp(86), dp(46));
        TextView current = label("Selected item " + item);
        if (mode.startsWith("reel") && !mode.equals("reel")) {
            current.setContentDescription("Current reel link: " + link(item));
            current.setId(R.id.post_permalink);
        }
        if (mode.startsWith("photo")) current.setContentDescription("Photo");
        if (video) current.setContentDescription("Video player");
        box.addView(current, new LinearLayout.LayoutParams(FILL, 0, 1f));
        if (tab && !mode.equals("storyDirect")) {
            box.addView(button(R.id.more_options, "More options for this item",
                v -> more()), dp(122), dp(52));
        } else {
            String action = mode.startsWith("reel") ? "Share, 1.4K shares" : "Share";
            boolean changed = getIntent().getBooleanExtra("changed_button", false);
            Button share = button(changed ? R.id.alternate_control : R.id.post_share,
                changed ? "Share this recording" : action, v -> sheet(item));
            if (mode.equals("reelPublish")) {
                share.setText("Share now");
                share.setOnClickListener(v -> Log.e(TAG, "WRONG publish"));
            }
            if (mode.equals("reelMoved")) share.setTranslationX(dp(48));
            box.addView(share, dp(125), dp(52));
        }
        if (video) box.addView(label("More like this"), FILL, dp(34));
        setContentView(box);
    }

    private void show(Dialog dialog, LinearLayout content) {
        dialog.setContentView(content);
        dialog.show();
        dialog.getWindow().setLayout(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void more() {
        Log.i(TAG, "more=" + item);
        Dialog dialog = new Dialog(this);
        LinearLayout content = column();
        content.addView(forbidden("Reshare to your story"), dp(180), dp(56));
        content.addView(button(R.id.share_story, "Share this story", v -> {
            dialog.dismiss();
            sheet(item);
        }), dp(180), dp(56));
        show(dialog, content);
    }

    private void sheet(int id) {
        Log.i(TAG, "opened=" + id);
        Dialog dialog = new Dialog(this);
        LinearLayout content = column();
        Button unsafe = forbidden("Share now");
        Button copy = button(R.id.copy_link, mode.equals("feedArabic") ? "نسخ الرابط" : "Copy link", v -> {
            int copied = mode.equals("feedWrong") ? id + 2 : id;
            String link = mode.equals("storyPost") ? BASE + "Fixture/posts/" + id + "/" : link(copied);
            String value = link + (link.contains("?") ? "&" : "?") + "fbclid=fixture";
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Fixture", value));
            Log.i(TAG, "copied=" + copied);
            dialog.dismiss();
            if (mode.equals("storyChanged")) {
                story.setText("Story 3 of 5");
                Log.i(TAG, "scroll_after_copy=second");
            } else if (mode.equals("reelScrollAfterCopy") || mode.equals("feedScrollAfterCopy")) {
                TextView next = label("Another post " + (id + 1));
                next.setContentDescription(link(id + 1));
                setContentView(next);
                next.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED);
                Log.i(TAG, "scroll_after_copy=second");
            }
        });
        if ((id & 1) == 0) content.addView(unsafe, dp(180), dp(52));
        content.addView(copy, dp(180), dp(52));
        if ((id & 1) != 0) content.addView(unsafe, dp(180), dp(52));
        if (mode.equals("reelDuplicateCopy"))
            content.addView(forbidden("Copy link"), dp(180), dp(52));
        show(dialog, content);
    }
}
