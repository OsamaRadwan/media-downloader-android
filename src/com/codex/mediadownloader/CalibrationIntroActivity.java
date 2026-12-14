package com.codex.mediadownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A short, opt-in guide before the first supported-app scan. */
public final class CalibrationIntroActivity extends Activity {
    private static final String[] TITLES = {
        "Find Share on this phone", "Watch the calibration", "Save setup for later"
    };
    private static final String[] BODY = {
        "Media Downloader checks the Share button in each installed supported app. " +
            "Its position and accessible label can differ by app, screen, and phone.",
        "The scan briefly opens each app and its Share menu, looks for Copy link, " +
            "then returns here. It does not download a post during setup. " +
            "A login screen or app dialog may need your attention afterward.",
        "A confirmed Share selector is saved on this phone with that app's version. " +
            "Future downloads still check the current screen before using it. " +
            "Android may ask about Accessibility, display over other apps, or notifications; " +
            "review each prompt yourself. The scan does not choose permissions for you."
    };
    private static final String[] ICONS = {
        "ic_settings_detection", "ic_settings_feed", "ic_settings_access"
    };
    private int step;
    private boolean awaitingAccessibility;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(AppPalette.PAGE);
        getWindow().setNavigationBarColor(AppPalette.PAGE);
        if (state != null) {
            step = Math.max(0, Math.min(2, state.getInt("step", 0)));
            awaitingAccessibility = state.getBoolean("awaitingAccessibility", false);
        }
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("step", step);
        state.putBoolean("awaitingAccessibility", awaitingAccessibility);
        super.onSaveInstanceState(state);
    }

    @Override public void onBackPressed() {
        if (step > 0) {
            step--;
            render();
        } else {
            new CalibrationIntroStore(this).markCompleted();
            finish();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (awaitingAccessibility && accessibilityEnabled()) {
            awaitingAccessibility = false;
            launchScan();
        } else if (awaitingAccessibility) render();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(24), dp(24), dp(24));
        page.setBackgroundColor(AppPalette.PAGE);
        scroll.addView(page);
        setContentView(scroll);

        text(page, "Calibration setup", 26, AppPalette.TEXT);
        text(page, "Step " + (step + 1) + " of 3", 14, AppPalette.ACCENT);

        LinearLayout illustration = new LinearLayout(this);
        illustration.setGravity(Gravity.CENTER);
        GradientDrawable card = new GradientDrawable();
        card.setColor(AppPalette.CARD);
        card.setCornerRadius(dp(24));
        card.setStroke(dp(1), AppPalette.BORDER);
        illustration.setBackground(card);
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(-1, dp(170));
        artParams.topMargin = dp(24);
        artParams.bottomMargin = dp(26);
        page.addView(illustration, artParams);
        ImageView icon = new ImageView(this);
        int resource = getResources().getIdentifier(ICONS[step], "drawable", getPackageName());
        if (resource != 0) icon.setImageResource(resource);
        icon.setImageTintList(ColorStateList.valueOf(AppPalette.ACCENT));
        illustration.addView(icon, new LinearLayout.LayoutParams(dp(92), dp(92)));

        text(page, TITLES[step], 23, AppPalette.TEXT);
        text(page, BODY[step], 16, AppPalette.MUTED);
        if (step == 2) {
            int count = 0;
            for (SocialControlCatalog.App app : ApplicationRegistry.get(this).detectionApps())
                if (app.supported) count++;
            text(page, count == 0 ? "No supported apps are installed yet. You can return to setup later." :
                count + " supported app" + (count == 1 ? " is" : "s are") +
                " ready to check.", 14, AppPalette.ACCENT);
            if (!accessibilityEnabled()) text(page,
                "Accessibility service is off. Start will open Android settings; " +
                "the scan begins only after you enable Media Downloader and return.",
                14, AppPalette.MUTED);
        }

        View space = new View(this);
        page.addView(space, new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams buttonRow = new LinearLayout.LayoutParams(-1, -2);
        buttonRow.topMargin = dp(20);
        page.addView(buttons, buttonRow);
        Button back = button(buttons, step == 0 ? "Later" : "Back");
        back.setOnClickListener(view -> {
            if (step == 0) {
                new CalibrationIntroStore(this).markCompleted();
                finish();
            }
            else { step--; render(); }
        });
        Button next = button(buttons, step == 2 ? "Start calibration" : "Next");
        next.setOnClickListener(view -> {
            if (step < 2) { step++; render(); return; }
            if (accessibilityEnabled()) launchScan();
            else new AlertDialog.Builder(this)
                .setTitle("Enable Accessibility for calibration")
                .setMessage("Media Downloader needs its Accessibility service to inspect Share controls. " +
                    "Android will ask you to review this access. Enable the service in Settings, " +
                    "then return here to start the scan.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open settings", (dialog, which) -> {
                    awaitingAccessibility = true;
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }).show();
        });
    }

    private boolean accessibilityEnabled() {
        String services = Settings.Secure.getString(getContentResolver(),
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;
        ComponentName wanted = new ComponentName(this, OverlayAccessibilityService.class);
        for (String service : services.split(":"))
            if (wanted.equals(ComponentName.unflattenFromString(service))) return true;
        return false;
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

    private Button button(LinearLayout parent, String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        parent.addView(button, new LinearLayout.LayoutParams(0, dp(52), 1));
        return button;
    }

    private void text(LinearLayout page, String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(5), 0, dp(7));
        page.addView(view);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
