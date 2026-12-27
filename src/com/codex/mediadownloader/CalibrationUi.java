package com.codex.mediadownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** View styling shared by the optional walkthrough and its Detection screen. */
final class CalibrationUi {
    static final int MINT = 0xff62e2ca;
    static final int INK = 0xff09272a;
    static final int FULL = LinearLayout.LayoutParams.MATCH_PARENT;
    static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private final Activity activity;
    private AlertDialog dialog;

    CalibrationUi(Activity activity) { this.activity = activity; }

    static String appName(SocialControlCatalog.App app) {
        return app.supported && SourceControlCatalog.supports(app.packageName)
            ? SourceControlCatalog.label(app.packageName) : app.label;
    }

    boolean accessibilityEnabled() {
        String services = Settings.Secure.getString(activity.getContentResolver(),
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;
        ComponentName wanted = new ComponentName(activity, OverlayAccessibilityService.class);
        for (String service : services.split(":"))
            if (wanted.equals(ComponentName.unflattenFromString(service))) return true;
        return false;
    }

    /** Only the guide continues automatically after an explicit opt-in. */
    void reviewAccess(Runnable onSettingsOpened) {
        String lastStep = onSettingsOpened != null ?
            "If you allow access, return here to start calibration automatically." :
            "If you allow access, return here and choose Recalibrate again.";
        confirm("Turn on Media Downloader",
            "1. Open Accessibility settings.\n\n" +
            "2. Choose Media Downloader and review Android’s permission request.\n\n" +
            "3. " + lastStep, "Open settings", false, () -> {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    if (onSettingsOpened != null) onSettingsOpened.run();
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    Toast.makeText(activity, "Open Accessibility in Android settings, then return here.",
                        Toast.LENGTH_LONG).show();
                }
            });
    }

    /** Let very large text scroll with the actions instead of clipping Android's dialog button bar. */
    void confirm(String title, String message, String positive, boolean destructive, Runnable accept) {
        if (dialog != null && dialog.isShowing()) return;
        ScrollView scroll = new ScrollView(activity);
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout panel = column();
        int pad = dp(20);
        panel.setPadding(pad, pad, pad, pad);
        scroll.addView(panel, new ScrollView.LayoutParams(FULL, WRAP));
        TextView heading = text(title, 22, AppPalette.TEXT, true);
        heading.setAccessibilityHeading(true);
        panel.addView(heading, spaced(0));
        panel.addView(text(message, 16, AppPalette.MUTED, false), spaced(16));
        dialog = new AlertDialog.Builder(activity).setView(scroll).create();
        Button proceed = action(positive, !destructive, () -> {
            dismiss();
            accept.run();
        });
        if (destructive) proceed.setTextColor(AppPalette.ERROR);
        panel.addView(proceed, spaced(22));
        panel.addView(action("Cancel", false, this::dismiss), spaced(10));
        dialog.setOnDismissListener(closed -> {
            if (closed == dialog) dialog = null;
        });
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(rounded(AppPalette.CARD, 22));
        int width = activity.getResources().getConfiguration().screenWidthDp;
        dialog.getWindow().setLayout(dp(Math.min(440, width - 32)), WRAP);
    }

    void dismiss() {
        if (dialog != null) dialog.dismiss();
    }

    int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setBaselineAligned(false);
        return layout;
    }

    LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FULL, WRAP);
        params.topMargin = dp(top);
        return params;
    }

    /** Let Android fit system bars and keep lines readable on a wide device. */
    LinearLayout shell() {
        FrameLayout frame = new FrameLayout(activity);
        frame.setBackgroundColor(AppPalette.PAGE);
        frame.setFitsSystemWindows(true);
        frame.setLayoutDirection(activity.getResources().getConfiguration().getLayoutDirection());
        LinearLayout column = column();
        int width = activity.getResources().getConfiguration().screenWidthDp;
        int inset = dp(width < 365 ? 18 : 24);
        column.setPadding(inset, 0, inset, 0);
        frame.addView(column, new FrameLayout.LayoutParams(width > 580 ? dp(580) : FULL,
            FULL, Gravity.CENTER_HORIZONTAL));
        activity.setContentView(frame);
        return column;
    }

    LinearLayout scrollBody(LinearLayout parent) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout content = column();
        scroll.addView(content, new ScrollView.LayoutParams(FULL, WRAP));
        parent.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
        return content;
    }

    void card(LinearLayout layout, int padding) {
        layout.setBackground(rounded(AppPalette.CARD, 20));
        int pad = dp(padding);
        layout.setPadding(pad, pad, pad, pad);
    }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(color);
        return shape;
    }

    TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.START);
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(size >= 17 ? 4 : 3), 1);
        if (bold) text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return text;
    }

    ImageView icon(String name, int tint) {
        ImageView image = new ImageView(activity);
        int resource = activity.getResources().getIdentifier(name, "drawable", activity.getPackageName());
        image.setImageResource(resource);
        if (tint != 0) image.setImageTintList(ColorStateList.valueOf(tint));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    Button action(String label, boolean primary, Runnable click) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextSize(primary ? 17 : 15);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setMinHeight(dp(primary ? 56 : 48));
        button.setPadding(dp(12), dp(11), dp(12), dp(11));
        button.setStateListAnimator(null);
        int[][] states = {{-android.R.attr.state_enabled}, {}};
        button.setTextColor(new ColorStateList(states,
            new int[]{AppPalette.MUTED, primary ? INK : AppPalette.TEXT}));
        GradientDrawable surface = rounded(0, 16);
        surface.setColor(new ColorStateList(states,
            new int[]{AppPalette.CARD, primary ? MINT : AppPalette.CARD_TOP}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(
            primary ? 0x29213245 : 0x33ffffff), surface, null));
        button.setOnClickListener(v -> click.run());
        return button;
    }
}
