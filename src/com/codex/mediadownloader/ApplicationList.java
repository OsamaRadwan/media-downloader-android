package com.codex.mediadownloader;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static com.codex.mediadownloader.AppPalette.*;

/** Installed launchers are queried only in the picker. No profile data or icons are
 * loaded en masse. A recycled row resolves the icon for its current app. */
final class ApplicationList extends BaseAdapter {
    static final class Row {
        final String pkg, name, detail;
        final ApplicationInfo info;
        Row(PackageManager pm, String pkg, boolean known, boolean picker) {
            this.pkg = pkg;
            ApplicationInfo app = null;
            String title = SourceControlCatalog.label(pkg);
            try {
                app = pm.getApplicationInfo(pkg, 0);
                title = String.valueOf(pm.getApplicationLabel(app));
            } catch (PackageManager.NameNotFoundException ignored) { }
            info = app;
            name = title;
            String type = SourceControlCatalog.isDraft(pkg) ? "Draft" :
                SourceControlCatalog.supports(pkg) ? "Built in" : known ? "Added" : "";
            detail = picker ? (known ? "Already added  ·  " : "") + pkg :
                type + (app == null || !app.enabled ? "  ·  Unavailable" : "");
        }
    }

    static List<Row> load(Context context, boolean picker) {
        Set<String> known = ApplicationRegistry.get(context).packages();
        Set<String> names = new HashSet<>();
        PackageManager pm = context.getPackageManager();
        if (picker) {
            Intent filter = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo item : pm.queryIntentActivities(filter, 0))
                if (item.activityInfo != null && !context.getPackageName().equals(item.activityInfo.packageName))
                    names.add(item.activityInfo.packageName);
        } else names.addAll(known);
        List<Row> result = new ArrayList<>();
        for (String pkg : names) result.add(new Row(pm, pkg, known.contains(pkg), picker));
        Collections.sort(result, (a, b) -> {
            if (!picker) {
                int order = Boolean.compare(SourceControlCatalog.supports(b.pkg), SourceControlCatalog.supports(a.pkg));
                if (order != 0) return order;
            }
            int name = a.name.compareToIgnoreCase(b.name);
            return name != 0 ? name : a.pkg.compareTo(b.pkg);
        });
        return result;
    }

    private final List<Row> rows;
    private final android.util.LruCache<String, Drawable> icons = new android.util.LruCache<>(20);
    ApplicationList(List<Row> rows) { this.rows = rows; }
    public int getCount() { return rows.size(); }
    public Row getItem(int index) { return rows.get(index); }
    public long getItemId(int index) { return index; }

    public View getView(int index, View recycled, ViewGroup parent) {
        Context context = parent.getContext();
        int pad = OverlaySettings.dp(context, 12);
        LinearLayout row = (LinearLayout) recycled;
        if (row == null) {
            row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(pad, pad, pad, pad);
            row.setBackgroundColor(CARD);
            row.addView(new ImageView(context), pad * 3, pad * 3);
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPaddingRelative(pad, 0, 0, 0);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            TextView name = new TextView(context);
            name.setTextColor(TEXT);
            name.setTextSize(16);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            words.addView(name);
            TextView detail = new TextView(context);
            detail.setTextColor(MUTED);
            detail.setTextSize(13);
            words.addView(detail);
            TextView more = new TextView(context);
            more.setTextColor(ACCENT);
            more.setTextSize(23);
            more.setText(context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ?
                "‹" : "›");
            more.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(more);
        }
        Row app = rows.get(index);
        Drawable image = icons.get(app.pkg);
        if (image == null) {
            PackageManager pm = context.getPackageManager();
            image = app.info == null ? pm.getDefaultActivityIcon() : pm.getApplicationIcon(app.info);
            if (image != null) icons.put(app.pkg, image);
        }
        ((ImageView)row.getChildAt(0)).setImageDrawable(image);
        LinearLayout words = (LinearLayout)row.getChildAt(1);
        ((TextView)words.getChildAt(0)).setText(app.name);
        ((TextView)words.getChildAt(1)).setText(app.detail);
        return row;
    }
}
