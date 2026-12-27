package org.example.sourcefixture;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Source windows for offline, disposable emulators. No app code, accounts or networking. */
public final class PublicWindow extends Activity {
    private static final String TAG = "PublicWindowTest";
    private String mode;
    private int item;
    private String[] urls;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode = getIntent().getStringExtra("mode");
        item = getIntent().getIntExtra("item", 0);
        urls = getIntent().getStringArrayExtra("urls");
        if (mode == null || urls == null || urls.length != 3) { finish(); return; }
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            View content = findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets margin = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(margin.left, margin.top, margin.right, margin.bottom);
                return insets;
            });
        }
        if (mode.startsWith("reply")) {
            replyMenu();
        } else if (mode.startsWith("pager")) {
            pager();
        } else if (mode.startsWith("feed")) {
            ScrollView list = new ScrollView(this);
            LinearLayout column = column();
            list.addView(column);
            if (mode.startsWith("feedMarker")) {
                LinearLayout scaffold = tag(column(), "scaffold_home_tabbed");
                scaffold.addView(list, -1, -1);
                tag(column, "virtualFeed");
                setContentView(scaffold);
            } else if (getPackageName().equals("com.google.android.youtube")) {
                LinearLayout box = column();
                TextView selected = label("Posts");
                selected.setSelected(true);
                selected.setFocusable(true);
                box.addView(selected, dp(120), dp(40));
                box.addView(list, -1, -1);
                setContentView(box);
            } else setContentView(list);
            list.post(() -> {
                int height = list.getHeight() * (mode.equals("feedTall") ? 100 : 66) / 100;
                if (mode.startsWith("feedMarker")) {
                    for (int i = 0; i < 2; ++i) column.addView(markedPost(i), -1, height);
                } else if (mode.startsWith("feedSplit")) {
                    tag(column, "IgLazyColumn");
                    for (int i = 0; i < 2; ++i) splitPost(column, i, height);
                } else if (mode.startsWith("feedFooter")) {
                    tag(column, "feed_lazy_column");
                    if (mode.startsWith("feedFooterCompact")) {
                        int first = list.getHeight() * 34 / 100;
                        int small = list.getHeight() * 31 / 100;
                        column.addView(footerPost(0), -1, first);
                        column.addView(footerPost(1), -1, small);
                        column.addView(footerPost(2), -1, height);
                    } else for (int i = 0; i < 2; ++i) column.addView(footerPost(i), -1, height);
                } else {
                    column.addView(card(0), -1, height);
                    column.addView(card(1), -1, height);
                }
            });
        } else viewer();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        return box;
    }

    private TextView label(String name) {
        TextView text = new TextView(this);
        text.setText(name);
        text.setTextSize(14);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private Button action(String name, int id, View.OnClickListener click) {
        Button view = new Button(this);
        if (id != 0) view.setId(id);
        view.setText(name);
        view.setContentDescription(name);
        view.setOnClickListener(click);
        return view;
    }

    private Button other(String text) {
        return action(text, 0, v -> Log.e(TAG, "WRONG action"));
    }

    private TextView identity(int index) {
        TextView text = label("Test item " + (item + index));
        text.setId(R.id.post_permalink);
        text.setContentDescription("Current post link: " + urls[index]);
        return text;
    }

    // Compose exposes these tags as virtual IDs outside the ordinary resource index.
    private static <T extends View> T tag(T view, String id) {
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                info.setViewIdResourceName(id);
                if (id.equals("virtualFeed")) info.setScrollable(true);
                if (id.equals("virtualGlyph")) info.setContentDescription("Share");
            }
        });
        return view;
    }

    private LinearLayout markedPost(int index) {
        LinearLayout post = column();
        post.setOnClickListener(v -> Log.e(TAG, "WRONG post body"));
        post.addView(tag(label("Test account " + index), "timeline_post"), -1, dp(40));
        post.addView(identity(index), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout button = column();
        button.setOnClickListener(v -> sheet(index));
        button.addView(tag(new View(this), "virtualGlyph"), dp(22), dp(22));
        post.addView(button, dp(64), dp(48));
        return post;
    }

    private void splitPost(LinearLayout list, int index, int height) {
        LinearLayout header = tag(column(), "FeedPostRow");
        header.addView(tag(label("Account " + (item + index)), "feed_post_header"), -1, -1);
        LinearLayout media = tag(column(), "FeedPostRow");
        media.addView(identity(index), -1, dp(42));
        media.addView(label("Newsfeed attachment " + index), -1, -1);
        LinearLayout actions = tag(column(), "FeedPostRow");
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(other("Like"), dp(70), dp(42));
        actions.addView(other("Repost"), dp(84), dp(42));
        actions.addView(tag(action("Share " + (index + 1), 0, v -> sheet(index)),
            "feed_post_ufi_share_button"), dp(100), dp(42));
        list.addView(header, -1, dp(38));
        list.addView(media, -1, height - dp(90));
        list.addView(actions, -1, dp(52));
    }

    private LinearLayout footerPost(int index) {
        LinearLayout post = tag(column(), "post_unit");
        TextView summary = label("Gallery " + (item + index));
        summary.setContentDescription("Newsfeed example " + (item + index) + ", 12 comments");
        post.addView(summary, -1, dp(42));
        TextView body = identity(index);
        if (index == 1 && mode.startsWith("feedFooterCompact") && !mode.endsWith("Text"))
            tag(body, "post_self_image");
        post.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = tag(column(), "post_footer");
        footer.setOrientation(LinearLayout.HORIZONTAL);
        for (int position = 0; position < 4; position++) {
            View glyph = new View(this);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            glyph.setBackgroundColor(0xffc3d3e2 + position * 0x070707);
            final boolean last = position == 3;
            if (last && mode.equals("feedFooterUnsafe")) glyph.setContentDescription("Comment");
            glyph.setOnTouchListener((v, event) -> {
                if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    if (!last || mode.equals("feedFooterUnsafe")) Log.e(TAG, "WRONG action");
                    else sheet(index);
                }
                return true;
            });
            footer.addView(glyph, new LinearLayout.LayoutParams(0, dp(44), last ? 1 : 2));
        }
        post.addView(footer, -1, dp(48));
        return post;
    }

    private LinearLayout card(int n) {
        LinearLayout card = column();
        card.setBackgroundColor(n == 0 ? 0xffe4eef8 : 0xfff7e3de);
        card.addView(label("@sample" + (item + n)), dp(155), dp(34));
        card.addView(mode.equals("feedBare") ? label("Sample post " + (item + n)) : identity(n), -1, dp(44));
        card.addView(label(mode.equals("feedTall") ? "Image" : "Attached picture"),
            new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout row = column();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setId(R.id.actions);
        row.setGravity(Gravity.CENTER);
        row.addView(other("Comment"), dp(94), dp(46));
        boolean icon = mode.equals("feedId") || mode.equals("feedMixed") && n == 1;
        String name = mode.equals("feedMenu") ? "Open share menu" :
            mode.equals("feedArabic") ? "مشاركة" : "Share";
        row.addView(action(icon ? "" : name,
            icon ? R.id.share_button : R.id.post_share, v -> sheet(n)), dp(110), dp(46));
        row.addView(other("Repost"), dp(78), dp(46));
        card.addView(row, -1, dp(56));
        return card;
    }

    // Two consecutive virtual sheets under the same Activity, followed by the
    // real Android chooser. The opaque URL deliberately carries no asset ID.
    private void replyMenu() {
        LinearLayout root = tag(column(), "bottom_sheet_layout");
        root.addView(other("Close sheet"), -1, dp(54));
        LinearLayout preview = column();
        TextView summary = label("Selected reply");
        String body = mode.equals("replyText") ? "A text reply" :
            mode.equals("replyGif") ? "![gif](giphy|Gif" + item + ")" : "![img](picture" + item + ")";
        summary.setContentDescription("Comment by sample, 6 days ago, " + body);
        preview.addView(summary, -1, dp(140));
        root.addView(preview, -1, dp(150));
        LinearLayout sheet = column();
        LinearLayout list = tag(column(), "action_item_list");
        list.addView(action("Share reply", 0, view -> {
            if (mode.equals("replyCancelled")) {
                LinearLayout post = column();
                post.addView(action("Different post", 0, other -> replyPanel()), -1, dp(64));
                setContentView(post);
            } else replyPanel();
        }), -1, dp(64));
        list.addView(other("Share as post"), -1, dp(64));
        sheet.addView(list, -1, -2);
        root.addView(sheet, -1, -2);
        setContentView(root);
    }

    private void replyPanel() {
        LinearLayout root = tag(column(), "bottom_sheet_layout");
        LinearLayout panel = tag(column(), "share_bottom_sheet");
        panel.addView(action("Share via", 0, v -> {
            Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, "https://www.reddit.com/r/fixture/s/alias" + item);
            startActivity(Intent.createChooser(share, "Choose test destination"));
        }), -1, dp(62));
        root.addView(panel, -1, -2);
        setContentView(root);
    }

    private void pager() {
        LinearLayout pager = tag(column(), "fbp_vertical_pager");
        LinearLayout page = tag(column(), "fbp_image_screen");
        page.addView(label("Photo"), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout metadata = tag(column(), "video_metadata");
        metadata.addView(label("Post title, " + item), -1, dp(50));
        LinearLayout toolbar = tag(column(), "action_bar");
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout votes = column();
        for (int i = 0; i < 52; ++i) votes.addView(label("Vote count"), -1, dp(1));
        toolbar.addView(votes, dp(62), dp(60));
        if (!mode.equals("pagerHidden"))
            toolbar.addView(action("Share", R.id.share_button, v -> sheet(0)), dp(104), dp(58));
        if (mode.equals("pagerAmbiguous")) toolbar.addView(other("Share"), dp(100), dp(58));
        metadata.addView(toolbar, -1, dp(64));
        page.addView(metadata, -1, dp(130));
        pager.addView(page, -1, -1);
        setContentView(pager);
    }

    private void viewer() {
        LinearLayout root = column();
        if (getPackageName().equals("com.snapchat.android")) {
            TextView tab = label(mode.equals("spotlightArabic") ? "منصة الأضواء" : "Spotlight");
            tab.setSelected(!mode.equals("otherTab"));
            tab.setFocusable(true);
            root.addView(tab, dp(190), dp(42));
        } else root.addView(label("Close media viewer"), dp(190), dp(42));
        root.addView(mode.equals("unnamed") ? label("@media" + item) : identity(0), -1, dp(42));
        boolean shortVideo = getPackageName().equals("com.google.android.youtube");
        root.addView(label(shortVideo ? "Video progress" : "Video player"),
            new LinearLayout.LayoutParams(-1, 0, 1f));
        boolean changed = mode.equals("moved");
        if (mode.equals("ambiguous")) root.addView(other("Share"), dp(100), dp(50));
        if (mode.equals("ambiguousId")) root.addView(action("", R.id.share_button,
            v -> Log.e(TAG, "WRONG action")), dp(100), dp(50));
        boolean icon = mode.equals("viewerId");
        String name = mode.equals("viewerMenu") ? "Open share menu" : mode.equals("chinese") ? "分享" :
            shortVideo ? "Share this video" : "Share";
        Button button = action(icon ? "" : name,
            icon ? R.id.share_button : changed ? R.id.alternate_control : R.id.post_share, v -> sheet(0));
        if (changed) button.setTranslationX(dp(80));
        root.addView(button, dp(94), dp(52));
        root.addView(other("Share now"), dp(148), dp(54));
        setContentView(root);
    }

    private void sheet(int n) {
        Log.i(TAG, "opened=" + (item + n));
        if (!mode.startsWith("via")) { copyMenu(n); return; }
        Dialog more = new Dialog(this);
        LinearLayout box = column();
        box.addView(other("Share now"), dp(175), dp(50));
        box.addView(action("Share via", 0, v -> {
            Log.i(TAG, "via=" + (item + n));
            more.dismiss();
            if (mode.equals("viaSystem")) {
                Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, urls[n] + "?share_token=discard");
                startActivity(Intent.createChooser(share, "Choose test destination"));
            } else copyMenu(n);
        }), dp(175), dp(52));
        if (mode.equals("viaAmbiguous")) box.addView(other("Share via"), dp(172), dp(52));
        more.setContentView(box);
        more.show();
        more.getWindow().setLayout(dp(278), -2);
    }

    private void advance(int next, boolean afterCopy) {
        TextView replacement = label("Next post " + (item + next));
        replacement.setContentDescription(urls[next]);
        if (afterCopy && mode.startsWith("copyChannel")) {
            // A delayed clipboard reader may find a new window for the next item.
            Dialog viewer = new Dialog(this);
            viewer.setContentView(replacement);
            viewer.show();
            Log.i(TAG, "nextWindow");
        } else setContentView(replacement);
        replacement.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED);
        Log.i(TAG, (afterCopy ? "scrolledAfterCopy=" : "scrolledBeforeCopy=") + (item + next));
    }

    private void copyMenu(int n) {
        boolean before = getIntent().getBooleanExtra("scroll_before_copy", false);
        if (before) advance((n + 1) % urls.length, false);
        Dialog sheet = new Dialog(this);
        LinearLayout body = column();
        boolean reverse = ((item + n) & 1) == 1;
        if (reverse) body.addView(other("Send"), dp(160), dp(54));
        if (mode.equals("both")) body.addView(other("Share via"), dp(160), dp(54));
        String copyText = mode.equals("feedArabic") ? "نسخ الرابط" : mode.equals("chinese") ? "复制链接" : "Copy link";
        View.OnClickListener copy = v -> {
            int copied = mode.endsWith("Wrong") ? 2 : n;
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                ClipData.newPlainText("Test post", urls[copied] + "?share_token=discard"));
            Log.i(TAG, "copied=" + (item + copied));
            sheet.dismiss();
            if (getIntent().getBooleanExtra("scroll_after_copy", false))
                advance((n + (before ? 2 : 1)) % urls.length, true);
        };
        if (mode.startsWith("feedSplitIcon")) {
            // A single tile repeats the same virtual ID on an icon under a
            // passive wrapper. Small bounds during entry hide its click owner.
            String id = "post_share_sheet_copy_link_button";
            LinearLayout tile = tag(column(), id);
            tile.setOnClickListener(copy);
            LinearLayout wrapper = column();
            View icon = tag(new View(this), id);
            wrapper.addView(icon, dp(32), dp(5));
            tile.addView(wrapper, dp(44), dp(38));
            tile.addView(label("Link"), dp(80), dp(38));
            body.addView(tile, dp(128), dp(108));
            if (mode.equals("feedSplitIconDuplicate")) {
                body.addView(tag(other(""), id), dp(128), dp(56));
            } else if (mode.equals("feedSplitIcon")) {
                icon.postDelayed(() -> {
                    icon.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
                    Log.i(TAG, "iconReady");
                }, 515);
            }
        } else body.addView(action(copyText, mode.startsWith("copyChannel") ?
            R.id.ll_channel_copy_link : R.id.copy_link, copy), dp(164), dp(56));
        if (!reverse) body.addView(other("Send"), dp(160), dp(54));
        body.addView(other("Share now"), dp(160), dp(54));
        sheet.setContentView(body);
        sheet.show();
        sheet.getWindow().setLayout(dp(278), -2);
    }
}
