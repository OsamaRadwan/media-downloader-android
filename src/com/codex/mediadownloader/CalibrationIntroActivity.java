package com.codex.mediadownloader;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.icu.text.ListFormatter;
import android.os.Bundle;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.codex.mediadownloader.CalibrationUi.*;

/** A short, opt-in guide before the first supported-app scan. */
public final class CalibrationIntroActivity extends Activity {
    private static final int LAST = 2;
    private CalibrationUi ui;
    private int step;
    private boolean awaitingAccessibility;
    private boolean hasAccess;
    private boolean tight;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new CalibrationUi(this);
        if (state != null) {
            step = Math.max(0, Math.min(LAST, state.getInt("step", 0)));
            awaitingAccessibility = state.getBoolean("awaitingAccessibility", false);
        }
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("step", step);
        state.putBoolean("awaitingAccessibility", awaitingAccessibility);
        super.onSaveInstanceState(state);
    }

    private void later() {
        new CalibrationIntroStore(this).markCompleted();
        finish();
    }

    @Override public void onBackPressed() {
        if (step == 0) later();
        else {
            step--;
            render();
        }
    }

    @Override protected void onDestroy() {
        ui.dismiss();
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (step != LAST) return;
        boolean returning = awaitingAccessibility;
        awaitingAccessibility = false;
        if (returning && ui.accessibilityEnabled() && !supportedNames().isEmpty()) launchScan();
        else if (returning || hasAccess != ui.accessibilityEnabled()) render();
    }

    private void render() {
        Configuration config = getResources().getConfiguration();
        tight = config.screenHeightDp < 630 || config.fontScale > 1.35f ||
            (config.screenHeightDp < 760 && config.fontScale > 1.1f);
        boolean compact = config.screenHeightDp < 740 || config.fontScale > 1.2f;
        boolean scrollActions = config.screenHeightDp < 215 ||
            (config.screenHeightDp < 285 && config.fontScale > 1.5f);
        LinearLayout root = ui.shell();
        LinearLayout page = ui.scrollBody(root);
        header(page);
        List<String> apps = step == LAST ? supportedNames() : Collections.emptyList();
        hasAccess = step == LAST && ui.accessibilityEnabled();

        page.addView(new Space(this), new LinearLayout.LayoutParams(1, 0, 1));
        if (!tight) {
            LinearLayout.LayoutParams art = ui.spaced(20);
            int height = compact ? 176 : 280;
            art.height = ui.dp(step == LAST ? height * 2 / 3 : height);
            page.addView(illustration(), art);
        }

        String heading;
        String message;
        String next;
        if (step == 0) {
            heading = "Save with one tap";
            message = "Tap the floating arrow in a supported app to save the current video or photos.";
            next = "Next";
        } else if (step == 1) {
            heading = "How setup works";
            message = "Share looks different in each app. We’ll open each supported app, " +
                "look for Copy link in its Share menu, then come back here.";
            next = "Next";
        } else if (apps.isEmpty()) {
            heading = "No apps to check yet";
            message = "Install a supported app or enable one in Media Downloader. " +
                "You can use the guide again whenever you’re ready.";
            next = "Done";
        } else if (hasAccess) {
            heading = "Ready to calibrate";
            message = "Accessibility is on. Keep your phone unlocked while we check the apps below.";
            next = "Start calibration";
        } else {
            heading = "Allow access";
            message = "Android Accessibility lets Media Downloader find and tap Share and Copy link for you.";
            next = "Review access";
        }
        LinearLayout intro = ui.row();
        page.addView(intro, ui.spaced(compact ? 16 : 22));
        LinearLayout labels = ui.column();
        intro.addView(labels, new LinearLayout.LayoutParams(0, WRAP, 1));
        labels.addView(ui.text("Step " + (step + 1) + " of " + (LAST + 1), 14, MINT, true));
        TextView title = ui.text(heading, tight ? 23 : compact ? 26 : 30, AppPalette.TEXT, true);
        title.setAccessibilityHeading(true);
        title.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        page.setAccessibilityPaneTitle(heading);
        labels.addView(title, ui.spaced(8));
        if (tight && config.screenWidthDp >= 320 && config.screenHeightDp >= 350 && config.fontScale <= 1.4f) {
            LinearLayout.LayoutParams art = new LinearLayout.LayoutParams(ui.dp(88), ui.dp(82));
            art.setMarginStart(ui.dp(8));
            intro.addView(illustration(), art);
        }
        page.addView(ui.text(message, tight ? 16 : 17, AppPalette.MUTED, false), ui.spaced(12));

        if (step == 0) {
            note(page, "download_arrow_tray", "Open Media Downloader",
                "Press and hold the arrow to come back here.");
        } else if (step == 1) {
            note(page, "ic_settings_access", "No posts are sent or saved",
                "This phone remembers how to find Share for each app version. We check the post again when you tap.");
        } else if (apps.isEmpty()) {
            note(page, "ic_settings_detection", "Come back later",
                "Open Settings → Detection → View calibration guide.");
        } else {
            note(page, "ic_settings_apps", apps.size() == 1 ? "1 app to check" : apps.size() + " apps to check",
                ListFormatter.getInstance().format(apps));
            page.addView(ui.text(hasAccess ?
                "If an app asks you to sign in, you can check it again later." :
                "Android may also ask to show the arrow over other apps or send download notifications.",
                14, AppPalette.MUTED, false), ui.spaced(tight ? 10 : 16));
        }
        page.addView(new Space(this), new LinearLayout.LayoutParams(1, 0, 1.2f));
        footer(scrollActions ? page : root, next, apps);
    }

    private void header(LinearLayout page) {
        LinearLayout bar = ui.row();
        page.addView(bar, ui.spaced(tight ? 6 : 12));
        Configuration config = getResources().getConfiguration();
        boolean small = config.screenHeightDp < 350 || config.screenWidthDp < 265 * config.fontScale;
        if (!small) {
            ImageView mark = ui.icon("download_arrow_tray", INK);
            mark.setBackground(ui.rounded(MINT, 10));
            int pad = ui.dp(6);
            mark.setPadding(pad, pad, pad, pad);
            bar.addView(mark, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        }
        TextView brand = ui.text(small ? "Setup" : "Media Downloader", 16, AppPalette.TEXT, true);
        LinearLayout.LayoutParams name = new LinearLayout.LayoutParams(0, WRAP, 1);
        if (!small) name.setMarginStart(ui.dp(10));
        name.setMarginEnd(ui.dp(8));
        bar.addView(brand, name);
        Button skip = ui.action("Later", false, this::later);
        skip.setContentDescription("Finish setup later");
        bar.addView(skip, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout progress = ui.row();
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        page.addView(progress, ui.spaced(tight ? 8 : 16));
        for (int n = 0; n <= LAST; n++) {
            View track = new View(this);
            track.setBackground(ui.rounded(n <= step ? MINT : AppPalette.BORDER, 3));
            LinearLayout.LayoutParams part = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (n > 0) part.setMarginStart(ui.dp(7));
            progress.addView(track, part);
        }
    }

    private FrameLayout illustration() {
        FrameLayout art = new FrameLayout(this);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (step != LAST) art.addView(ui.icon("setup_post", 0), new FrameLayout.LayoutParams(FULL, FULL));
        String action = step == 0 ? "setup_arrow" : step == 1 ? "setup_share" : "setup_ready";
        art.addView(ui.icon(action, 0), new FrameLayout.LayoutParams(FULL, FULL));
        return art;
    }

    private void note(LinearLayout page, String icon, String heading, String detail) {
        LinearLayout card = ui.row();
        card.setGravity(Gravity.TOP);
        ui.card(card, tight ? 12 : 16);
        card.addView(ui.icon(icon, MINT), new LinearLayout.LayoutParams(ui.dp(23), ui.dp(23)));
        LinearLayout labels = ui.column();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, WRAP, 1);
        params.setMarginStart(ui.dp(12));
        card.addView(labels, params);
        labels.addView(ui.text(heading, 16, AppPalette.TEXT, true));
        labels.addView(ui.text(detail, 15, AppPalette.MUTED, false), ui.spaced(6));
        page.addView(card, ui.spaced(tight ? 14 : 22));
    }

    private void footer(LinearLayout parent, String label, List<String> apps) {
        LinearLayout row = ui.row();
        int pad = ui.dp(tight ? 10 : 18);
        row.setPadding(0, pad, 0, pad);
        parent.addView(row, ui.spaced(0));
        if (step > 0) {
            Button back = ui.action("Back", false, this::onBackPressed);
            back.setMinHeight(ui.dp(56));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, FULL);
            params.setMarginEnd(ui.dp(12));
            back.setMinimumWidth(ui.dp(tight ? 66 : 86));
            row.addView(back, params);
        }
        Button next = ui.action(label, true, () -> {
            if (step < LAST) {
                step++;
                render();
            } else if (apps.isEmpty()) later();
            else if (ui.accessibilityEnabled()) launchScan();
            else ui.reviewAccess(() -> awaitingAccessibility = true);
        });
        row.addView(next, new LinearLayout.LayoutParams(0, WRAP, 1));
    }

    private List<String> supportedNames() {
        List<String> names = new ArrayList<>();
        for (SocialControlCatalog.App app : ApplicationRegistry.get(this).detectionApps()) {
            if (app.supported) names.add(appName(app));
        }
        return names;
    }

    private void launchScan() {
        new CalibrationIntroStore(this).markCompleted();
        Intent intent = new Intent(this, ControlScanActivity.class);
        intent.putExtra(ControlScanActivity.EXTRA_START_SUPPORTED, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        setResult(RESULT_OK);
        startActivity(intent);
        finish();
    }
}
