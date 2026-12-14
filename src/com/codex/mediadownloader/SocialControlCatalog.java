package com.codex.mediadownloader;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Finds launchable social apps without coupling detection to download support. */
final class SocialControlCatalog {
    static final class App {
        final String packageName;
        final String label;
        final boolean supported;
        App(String packageName, String label, boolean supported) {
            this.packageName = packageName;
            this.label = label;
            this.supported = supported;
        }
    }

    private SocialControlCatalog() { }

    static List<App> installed(Context context, Set<String> registered, Set<String> disabled) {
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launchers = manager.queryIntentActivities(launcher, 0);
        ArrayList<App> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo entry : launchers) {
            if (entry.activityInfo == null || entry.activityInfo.applicationInfo == null) continue;
            ApplicationInfo info = entry.activityInfo.applicationInfo;
            String pkg = info.packageName;
            if (pkg.equals(context.getPackageName()) || !seen.add(pkg)) continue;
            CharSequence label = info.loadLabel(manager);
            String name = label == null ? pkg : label.toString();
            if (disabled.contains(pkg) || !registered.contains(pkg) && !eligible(pkg, info.category, name)) continue;
            apps.add(new App(pkg, name, registered.contains(pkg)));
        }
        // A supported package still gets a Detection row if Android omits its launcher
        // from the general query. Its row will report not launchable if no launch intent exists.
        for (SourceControlCatalog.Source source : SourceControlCatalog.sources()) {
            if (seen.contains(source.packageName) || disabled.contains(source.packageName)) continue;
            try {
                ApplicationInfo info = manager.getApplicationInfo(source.packageName, 0);
                CharSequence label = info.loadLabel(manager);
                apps.add(new App(source.packageName,
                    label == null ? source.packageName : label.toString(), true));
                seen.add(source.packageName);
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        Collections.sort(apps, Comparator
            .comparing((App app) -> !app.supported)
            .thenComparing(app -> app.label.toLowerCase(java.util.Locale.ROOT)));
        return apps;
    }

    static boolean eligible(String pkg, int category, String label) {
        if (SourceControlCatalog.supports(pkg)) return true;
        return !privateCommunicationOrBrowser(pkg) &&
            (category == ApplicationInfo.CATEGORY_SOCIAL || knownPublicSocial(pkg) ||
             nameSuggestsSocial(pkg, label));
    }

    private static boolean nameSuggestsSocial(String pkg, String label) {
        String packageName = pkg.toLowerCase(Locale.ROOT);
        String name = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return packageName.contains(".social") || packageName.startsWith("social.") ||
            name.contains("social");
    }

    private static boolean knownPublicSocial(String pkg) {
        return pkg.equals("com.reddit.frontpage") || pkg.equals("com.instagram.barcelona") ||
            pkg.equals("com.ninegag.android.app") || pkg.equals("com.twitter.android") ||
            pkg.equals("com.bilibili.app.in") || pkg.equals("com.linkedin.android") ||
            pkg.equals("com.facebook.katana");
    }

    private static boolean privateCommunicationOrBrowser(String pkg) {
        return pkg.equals("com.android.chrome") || pkg.equals("com.brave.browser") ||
            pkg.equals("com.google.android.gm") || pkg.equals("com.google.android.apps.messaging") ||
            pkg.equals("com.google.android.contacts") || pkg.equals("com.facebook.orca") ||
            pkg.equals("com.discord") || pkg.equals("org.telegram.messenger") ||
            pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b") ||
            pkg.equals("io.keybase.ossifrage") || pkg.equals("ru.lithiums.autodialer") ||
            pkg.equals("com.truecaller");
    }
}
