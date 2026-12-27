package com.codex.mediadownloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.provider.Settings;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Device-local scan queue and small per-app results; no post or screen content is saved. */
final class ControlScanStore {
    static final String STORE = "control_scan_v1";
    private static final String QUEUE = "queue";
    private static final String INDEX = "index";
    private static final String PENDING = "pending";
    private static final String STARTED = "started";
    private final SharedPreferences preferences;
    private final Context context;
    private final String deviceId;

    ControlScanStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        String id = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        deviceId = id == null ? "" : id;
    }

    SharedPreferences preferences() { return preferences; }

    boolean hasAnyResult() {
        for (String key : preferences.getAll().keySet())
            if (key.startsWith("result|")) return true;
        return false;
    }

    void begin(List<String> packages) {
        JSONArray queue = new JSONArray();
        for (String item : packages) queue.put(item);
        preferences.edit().putString(QUEUE, queue.toString()).putInt(INDEX, 0)
            .remove(PENDING).remove(STARTED).apply();
    }

    String next() {
        if (!pending().isEmpty()) return "";
        List<String> queue = queue();
        int index = preferences.getInt(INDEX, 0);
        if (index >= queue.size()) return "";
        String selected = queue.get(index);
        preferences.edit().putInt(INDEX, index + 1).putLong(STARTED,
            System.currentTimeMillis()).putString(PENDING, selected).apply();
        return selected;
    }

    boolean hasNext() {
        return preferences.getInt(INDEX, 0) < queue().size();
    }

    boolean active() { return !pending().isEmpty() || hasNext(); }

    String pending() { return preferences.getString(PENDING, ""); }

    long startedAt() { return preferences.getLong(STARTED, 0); }

    /** Match only a uniquely named app in this scan, including one already scanned. */
    String queuedAppNamedIn(String title) {
        if (title == null || title.trim().isEmpty()) return "";
        ArrayList<CrashDialogAppMatcher.AppLabel> apps = new ArrayList<>();
        for (String app : queue()) {
            try {
                android.content.pm.ApplicationInfo info = context.getPackageManager()
                    .getApplicationInfo(app, 0);
                String label = String.valueOf(context.getPackageManager()
                    .getApplicationLabel(info)).trim();
                apps.add(new CrashDialogAppMatcher.AppLabel(app, label));
            } catch (Exception ignored) { }
        }
        return CrashDialogAppMatcher.find(title, apps);
    }

    String complete(String app, String status, GenericShareDetector.Result result, long version) {
        if (!app.equals(pending())) return "cancelled";
        if ("verified".equals(status) && (result == null || !result.allActionsLabeled))
            status = "unlabeled";
        if ("verified".equals(status) && (deviceId.isEmpty() || version < 0))
            status = "stale";
        JSONObject record = new JSONObject();
        try {
            record.put("status", status);
            record.put("allActionsLabeled", result != null && result.allActionsLabeled);
            record.put("count", result == null ? 0 : result.count);
            record.put("unverifiedCount", result == null ? 0 : result.unverifiedCount);
            if (!"stale".equals(status) && result != null) {
                record.put("selectorKind", result.selectorKind);
                record.put("selector", result.selector);
            }
            if ("verified".equals(status) && result != null &&
                result.selectorKeys.size() == result.count) {
                JSONArray selectors = new JSONArray();
                for (String key : result.selectorKeys) selectors.put(key);
                record.put("selectors", selectors);
            }
            Rect bounds = result == null ? new Rect() : result.sampleBounds;
            record.put("bounds", bounds.toShortString());
            record.put("appVersion", version);
            record.put("deviceId", deviceId);
            record.put("at", System.currentTimeMillis());
        } catch (Exception ignored) { }
        preferences.edit().putString("result|" + app, record.toString())
            .remove(PENDING).remove(STARTED).apply();
        return status;
    }

    JSONObject result(String app) {
        try {
            JSONObject value = new JSONObject(preferences.getString("result|" + app, "{}"));
            if (!value.has("status")) return value;
            if (deviceId.isEmpty() || !deviceId.equals(value.optString("deviceId", ""))) {
                value.put("status", "stale");
                return value;
            }
            android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(app, 0);
            long current = android.os.Build.VERSION.SDK_INT >= 28 ?
                info.getLongVersionCode() : info.versionCode;
            if (current < 0 || current != value.optLong("appVersion", -1))
                value.put("status", "stale");
            if ("verified".equals(value.optString("status")) &&
                !value.optBoolean("allActionsLabeled", false))
                value.put("status", "needs_label_check");
            return value;
        }
        catch (Exception ignored) {
            try {
                JSONObject value = new JSONObject(preferences.getString("result|" + app, "{}"));
                if (value.has("status")) value.put("status", "stale");
                return value;
            } catch (Exception ignoredAgain) { return new JSONObject(); }
        }
    }

    /** A scan hint is eligible only on this device and this installed app version. */
    List<String> verifiedViewIds(String app) {
        JSONObject value = result(app);
        if (!"verified".equals(value.optString("status")) ||
            value.optInt("count") < 1 ||
            value.optInt("count") > VisibleNodeWalker.MAX_NODES ||
            !deviceId.equals(value.optString("deviceId", "")))
            return java.util.Collections.emptyList();
        JSONArray selectors = value.optJSONArray("selectors");
        if (selectors == null) {
            String id = value.optString("selector", "");
            return "id".equals(value.optString("selectorKind")) &&
                id.length() <= 180 && id.startsWith(app + ":id/") ?
                java.util.Collections.singletonList(id) : java.util.Collections.emptyList();
        }
        if (selectors.length() != value.optInt("count"))
            return java.util.Collections.emptyList();
        ArrayList<String> ids = new ArrayList<>();
        for (int i = 0; i < selectors.length(); i++) {
            String key = selectors.optString(i, "");
            if (!key.startsWith("id:" + app + ":id/")) continue;
            String id = key.substring(3);
            if (id.length() <= 180 && !ids.contains(id)) ids.add(id);
        }
        return ids;
    }

    boolean included(String app) {
        return preferences.getBoolean("include|" + app, true);
    }

    void setIncluded(String app, boolean included) {
        preferences.edit().putBoolean("include|" + app, included).apply();
    }

    void clearResult(String app) {
        if (!ApplicationRegistry.get(context).invalidate(app, "")) return;
        ControlCalibration.reset(context, app, "", "");
        preferences.edit().remove("result|" + app).apply();
    }

    void resetAll() {
        ApplicationRegistry.get(context).resetAllControls();
        preferences.edit().clear().apply();
    }

    void stop() {
        preferences.edit().remove(QUEUE).remove(INDEX).remove(PENDING).remove(STARTED).apply();
    }

    private List<String> queue() {
        ArrayList<String> result = new ArrayList<>();
        try {
            JSONArray values = new JSONArray(preferences.getString(QUEUE, "[]"));
            for (int i = 0; i < values.length(); i++) result.add(values.getString(i));
        } catch (Exception ignored) { }
        return result;
    }
}
