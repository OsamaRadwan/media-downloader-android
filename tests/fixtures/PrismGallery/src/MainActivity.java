package org.example.prismgallery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Independent gallery. No downloader SDK, service or package name is used. */
public final class MainActivity extends Activity {
    private String mode;
    private int item;
    private AlertDialog menu;
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private boolean mode(String feature) { return ("+" + mode + "+").contains("+" + feature + "+"); }
    private String text(String en, String ar) {
        return mode("arabic") || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ?
            ar : en;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        display(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        display(intent);
    }
    private void display(Intent input) {
        if (Intent.ACTION_SEND.equals(input.getAction())) {
            Log.e("Prism", "WRONG destination");
            finish();
            return;
        }
        if (menu != null) menu.dismiss();
        item = input.getIntExtra("item", getPreferences(0).getInt("item", 1));
        if (item <= 0 || item >= 59998) item = 1;
        mode = input.getStringExtra("mode");
        if (mode == null) mode = getPreferences(0).getString("mode", "normal");
        Images.pauseItem = mode("interrupt") ? item : 0;
        getPreferences(0).edit().putInt("item", item).putString("mode", mode).apply();
        LinearLayout root = new LinearLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(0xff132235);
        root.setOrientation(LinearLayout.VERTICAL);
        if (mode("rtl")) root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (mode("story") && !mode("timeline")) root.setId(R.id.story_viewer);
        if (mode("full") && !mode("semantic")) root.setId(R.id.fullscreen_player);
        if (mode("favorites")) root.setId(R.id.gallery_favorites);
        if (mode("local")) root.setId(R.id.gallery_local);
        if (mode("timeline")) {
            LinearLayout tabs = new LinearLayout(this);
            tabs.setContentDescription("Story 2 of 4");
            for (int i = 0; i < 4; i++) {
                android.widget.ProgressBar segment = new android.widget.ProgressBar(
                    this, null, android.R.attr.progressBarStyleHorizontal);
                segment.setProgress(i == 0 ? 100 : i == 1 ? 40 : 0);
                segment.setSelected(i == 1);
                segment.setOnClickListener(v -> Log.e("Prism", "WRONG tab"));
                tabs.addView(segment, new LinearLayout.LayoutParams(0, dp(18), 1f));
            }
            root.addView(tabs, -1, dp(20));
        }
        TextView title = new TextView(this);
        title.setText("Prism Gallery     /     No. " + item);
        title.setTextSize(18);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        root.addView(title, -1, dp(42));
        if (mode("reveal")) {
            android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            int height = getResources().getDisplayMetrics().heightPixels;
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.addView(panel(item), -1, height * 102 / 100);
            scroll.addView(content, -1, -2);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
                if (oldY != 0 || y <= 0) return;
                Log.i("Prism", "reveal item=" + item);
                if (mode("recycled")) scroll.post(() -> switchTo(item + 1, "normal"));
            });
        } else if (mode("scroll") || mode("pinned")) {
            pinned(root);
        } else {
            if (mode("feed")) {
                root.addView(panel(item + 1), new LinearLayout.LayoutParams(-1, 0, mode("scrolled") ? .24f : .36f));
            }
            root.addView(panel(item), new LinearLayout.LayoutParams(-1, 0,
                mode("feed") ? mode("scrolled") ? .76f : .64f : 1f));
            if (mode("competing") || mode("new_owner"))
                root.addView(panel(item + 1), new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        if (mode("keyboard")) {
            EditText field = new EditText(this);
            field.setId(R.id.key_input);
            root.addView(field, -1, dp(48));
            field.postDelayed(() -> {
                field.requestFocus();
                getSystemService(InputMethodManager.class).showSoftInput(field, 0);
            }, 200);
        }
        if (mode("direct")) root.addView(button("Send to Android", v -> send()), -1, dp(50));
        setContentView(root);
        Log.i("Prism", "selected item=" + item + " mode=" + mode);
        if (mode("dialog")) root.postDelayed(() -> menu = new AlertDialog.Builder(this)
            .setMessage("Another window").setPositiveButton("Dismiss", null).show(), 140);
    }

    private void switchTo(int value, String next) {
        display(new Intent().putExtra("item", value).putExtra("mode", next));
    }

    private void pinned(LinearLayout root) {
        boolean pinned = mode("pinned");
        LinearLayout bar = new LinearLayout(this);
        bar.setId(R.id.toolbar);
        bar.setGravity(Gravity.START);
        Button action = button(text("Share", "مشاركة"), v -> {
            if (!pinned) {
                Log.e("Prism", "WRONG toolbar");
                return;
            }
            Log.i("Prism", "share item=" + item);
            show(item);
        });
        action.setId(R.id.pinned_action);
        bar.addView(action, dp(100), -1);
        root.addView(bar, -1, dp(48));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        // A test-only control for rendering during the fixed toolbar benchmark.
        // Leave the scroll position, toolbar and content tree unchanged.
        if (mode("steady")) scroll.setScrollbarFadingEnabled(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows, -1, -2);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        int height = getResources().getDisplayMetrics().heightPixels;
        int rowHeight = height * 55 / 100;
        if (pinned) {
            ImageView photo = new ImageView(this);
            photo.setId(R.id.media);
            photo.setImageBitmap(Images.create(this, item));
            photo.setContentDescription("Picture " + item + " " + Images.uri(item));
            rows.addView(photo, -1, height * 5 / 4);
        } else {
            rows.addView(panel(item + 1), -1, rowHeight);
            rows.addView(panel(item), -1, rowHeight);
            rows.addView(panel(item + 2), -1, rowHeight);
        }
        int position = pinned ? (mode("shift") ? height / 5 : 0) :
            rowHeight - (mode("shift") ? height / 10 : height * 17 / 100);
        if (mode("clip")) position = rowHeight + dp(24);
        int desired = position;
        scroll.post(() -> scroll.scrollTo(0, desired));
    }

    private View panel(int value) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setId(R.id.panel);
        LinearLayout tools = new LinearLayout(this);
        tools.setId(R.id.tools);
        tools.setGravity(Gravity.CENTER_VERTICAL | (mode("moved") ? Gravity.START : Gravity.END));
        if (mode("changed")) tools.setId(R.id.secondary);
        if (mode("removed_anchor")) tools.setId(View.NO_ID);
        boolean overflow = mode("overflow");
        Button share = button(mode("replace") ? "Archive" : overflow ? text("More", "المزيد") :
            text("Share", "مشاركة"), v -> {
                if (mode("replace")) { Log.e("Prism", "WRONG archive"); return; }
                Log.i("Prism", "share item=" + value);
                if (mode("chain") || mode("via_local")) { stepMenu(value); return; }
                if (mode("dest")) { send(); return; }
                if (mode("navigated")) { finish(); return; }
                if (mode("absent") || mode("fake_copy")) return;
                if (mode("delay")) v.postDelayed(() -> show(value), 1200);
                else show(value);
            });
        share.setId(mode("changed") ? R.id.share_new : overflow ? R.id.overflow : R.id.share);
        if (mode("unsafe")) {
            share.setText("Share now");
            share.setOnClickListener(v -> Log.e("Prism", "WRONG publish"));
        }
        if (mode("conflict")) {
            share.setContentDescription("Delete");
            share.setOnClickListener(v -> Log.e("Prism", "WRONG delete"));
        }
        if (mode("enter") || mode("full")) {
            Button toggle = button(mode("full") ? "Exit fullscreen" : "Enter fullscreen", v -> {
                Log.i("Prism", "toggle item=" + value);
                if (!mode("blocked_toggle")) switchTo(mode("recycled") ? value + 1 : value,
                    mode("enter") ? "full+shown" : "normal");
            });
            tools.addView(toggle, dp(160), -1);
        }
        if (!mode("missing") && ((!mode("enter") && !mode("full")) || mode("shown")))
            tools.addView(share, dp(110), -1);
        if (mode("remote_rival")) {
            FrameLayout other = new FrameLayout(this);
            Button rival = button("Share", v -> Log.e("Prism", "WRONG remote"));
            rival.setId(R.id.another_share);
            other.addView(rival, -1, -1);
            panel.addView(other, -1, dp(52));
        }
        if (mode("ambiguous")) {
            Button decoy = button("Share", v -> Log.e("Prism", "WRONG secondary"));
            decoy.setId(R.id.another_share);
            tools.addView(decoy, dp(110), -1);
        }
        if (mode("nested")) {
            FrameLayout other = new FrameLayout(this);
            Button rival = button("Share", v -> Log.e("Prism", "WRONG nested"));
            rival.setId(R.id.another_share);
            other.addView(rival, -1, -1);
            tools.addView(other, dp(110), -1);
        }
        if (!mode("bottom") && !mode("reveal")) panel.addView(tools, -1, dp(mode("resized") ? 74 : 48));
        ImageView photo = new ImageView(this);
        photo.setId(mode("new_owner") && value != item ? R.id.hidden_item : R.id.media);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setImageBitmap(Images.create(this, value));
        photo.setContentDescription("Picture " + value + " " + (mode("web") || mode("dest") ||
            mode("unknown") || mode("via") ? link(value) : Images.uri(value).toString()));
        if (mode("no_ids")) {
            share.setId(View.NO_ID);
            panel.setId(View.NO_ID);
            tools.setId(View.NO_ID);
            photo.setId(View.NO_ID);
        }
        if (mode("id_only")) photo.setContentDescription("Photo ID: " + value);
        if (mode("id_mismatch")) photo.setContentDescription("Photo ID: " + (value + 1) + " " + Images.uri(value));
        panel.addView(photo, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (mode("fake_copy")) {
            Button unrelated = button("Copy link", v -> Log.e("Prism", "WRONG unrelated"));
            unrelated.setId(R.id.copy_link);
            panel.addView(unrelated, -1, dp(52));
        }
        if (mode("caption")) {
            TextView caption = new TextView(this);
            caption.setText("An expanded caption. The visible picture is still the selected item.");
            panel.addView(caption, -1, dp(80));
        }
        if (mode("bottom") || mode("reveal")) panel.addView(tools, -1, dp(48));
        return panel;
    }
    private Button button(String label, View.OnClickListener click) {
        Button result = new Button(this);
        result.setAllCaps(false);
        result.setText(label);
        result.setOnClickListener(click);
        return result;
    }
    private String link(int value) {
        return mode("unknown") ? "https://example.org/gallery/" + value :
            "https://www.tiktok.com/@testfixture/video/7182012484731" + (100000 + value);
    }
    private void send() {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, link(mode("wrong") ? item + 1 : item));
        if (mode("delivery")) intent.setIdentifier("gallery-" + item);
        Intent picker = Intent.createChooser(intent, "Select destination");
        if (mode("prepend")) {
            // Move the regular receivers without asking the tester to reorder them.
            Intent trap = new Intent(intent).setComponent(getComponentName());
            picker.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{trap});
        }
        startActivity(picker);
    }
    // The intermediate action is a separate sheet. Swapping the first row
    // must never activate Bookmark or repeat the original toolbar action.
    private void stepMenu(int value) {
        boolean via = mode("via_local");
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        Button decoy = button("Bookmark", v -> Log.e("Prism", "WRONG intermediate"));
        Button next = button(via ? text("Share via", "مشاركة عبر") : text("Share", "مشاركة"), v -> {
            Log.i("Prism", "intermediate item=" + value);
            menu.dismiss();
            if (mode("dest")) send();
            else show(value);
        });
        next.setId(via ? R.id.copy_link : R.id.share);
        if (mode("reorder")) column.addView(decoy, -1, dp(54));
        if (!mode("no_next")) column.addView(next, -1, dp(54));
        if (!mode("reorder")) column.addView(decoy, -1, dp(54));
        menu = new AlertDialog.Builder(this).setTitle("Post options").setView(column).create();
        menu.show();
    }
    private void show(int value) {
        // The menu retains the chosen item while the gallery advances behind it.
        boolean wrong = mode("wrong");
        if (mode("before_copy")) switchTo(value + 1, "normal");
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        Button decoy = button("Bookmark", v -> Log.e("Prism", "WRONG bookmark"));
        Button copy = button(mode("via") ? text("Share via", "مشاركة عبر") :
                text("Copy link", "نسخ الرابط"), v -> {
            if (mode("via")) { menu.dismiss(); send(); return; }
            int result = wrong ? value + 1 : value;
            if (wrong) Images.create(this, result).recycle();
            Log.i("Prism", "copy item=" + result);
            if (!mode("stale")) {
                ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                ClipData data = mode("web") || mode("unknown") ? ClipData.newPlainText("Web", link(result)) :
                    ClipData.newUri(getContentResolver(), "Shared image", Images.uri(result));
                if (mode("multi")) data.addItem(new ClipData.Item(Images.uri(result + 1)));
                if (mode("missing_file")) Images.file(this, result).delete();
                clipboard.setPrimaryClip(data);
            }
            menu.dismiss();
            if (mode("after_copy")) switchTo(value + 1, "normal");
        });
        if (!mode("no_ids")) copy.setId(R.id.copy_link);
        if (!mode("reorder")) column.addView(decoy, -1, dp(54));
        if (mode("tile")) {
            // A menu may expose both a clickable icon and its enclosing tile's caption.
            LinearLayout tile = new LinearLayout(this);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setOnClickListener(v -> copy.performClick());
            FrameLayout icon = new FrameLayout(this);
            icon.addView(copy, -1, -1);
            tile.addView(icon, dp(62), dp(62));
            TextView caption = new TextView(this);
            caption.setText(text("Copy link", "نسخ الرابط"));
            caption.setGravity(Gravity.CENTER);
            tile.addView(caption, -1, dp(36));
            column.addView(tile, dp(84), dp(104));
            if (mode("growing")) {
                // The tray's own caption starts clipped. Its parent is not a
                // safe click target until both nodes have finished expanding.
                caption.setScaleY(.11f);
                caption.postDelayed(() -> {
                    caption.setScaleY(1f);
                    Log.i("Prism", "caption settled");
                }, 489);
            }
            if (mode("animating")) {
                // A short opening animation temporarily changes the bounds ratio.
                icon.setScaleX(.42f);
                icon.setScaleY(.42f);
                icon.postDelayed(() -> {
                    icon.setScaleX(1f);
                    icon.setScaleY(1f);
                    Log.i("Prism", "menu settled");
                }, 485);
            }
        } else if (!mode("no_copy")) column.addView(copy, -1, dp(54));
        if (mode("reorder")) column.addView(decoy, -1, dp(54));
        if (mode("double_copy")) column.addView(button("Copy link", v -> Log.e("Prism", "WRONG copy")));
        if (mode("mixed_copy")) column.addView(button("نسخ الرابط", v -> Log.e("Prism", "WRONG second copy")));
        menu = new AlertDialog.Builder(this).setTitle("Sharing").setView(column).create();
        menu.show();
    }
}
