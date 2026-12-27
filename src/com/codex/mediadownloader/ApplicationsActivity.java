package com.codex.mediadownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import static com.codex.mediadownloader.AppPalette.*;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Settings > Applications. Only the selected app is opened, tested or changed. */
public final class ApplicationsActivity extends Activity {
    private static final int IMPORT = 101, EXPORT = 102;
    private ApplicationRegistry registry;
    private SetupChecks checks;
    private LinearLayout root, body;
    private String app = "", screen = "", exportApp = "";
    private boolean picking, resumed;
    private int generation;
    private final Runnable changed = () -> { if (resumed && !app.isEmpty()) render(); };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        registry = ApplicationRegistry.get(this);
        if (state != null) {
            app = state.getString("app", "");
            screen = state.getString("screen", "");
            picking = state.getBoolean("picking");
            exportApp = state.getString("export", "");
        }
    }

    @Override public void onSaveInstanceState(Bundle state) {
        state.putString("app", app);
        state.putString("screen", screen);
        state.putString("export", exportApp);
        state.putBoolean("picking", picking);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        registry.observe(changed);
        render();
    }
    @Override protected void onPause() {
        resumed = false;
        registry.removeObserver(changed);
        super.onPause();
    }
    @Override public void onBackPressed() {
        if (picking) picking = false;
        else if (!screen.isEmpty()) screen = "";
        else if (!app.isEmpty()) app = "";
        else { finish(); return; }
        render();
    }

    private void render() {
        generation++;
        checks = new SetupChecks(this);
        root = column();
        root.setBackgroundColor(PAGE);
        root.setFitsSystemWindows(true);
        setContentView(root);
        if (app.isEmpty()) {
            listApps();
            return;
        }
        ProfileHistory state = registry.details(app);
        ApplicationList.Row row = new ApplicationList.Row(getPackageManager(), app, true, false);
        String name = row.info == null && state != null ? state.name : row.name;
        header(screen.isEmpty() ? "Applications" : name);
        ScrollView scroll = new ScrollView(this);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        body = column();
        body.setPadding(dp(18), 0, dp(18), dp(30));
        scroll.addView(body);
        text(body, screen.isEmpty() ? name : screenTitle(state, screen), 26, TEXT, true);
        text(body, screen.isEmpty() ? app : name, 13, MUTED, false);
        boolean builtIn = SourceControlCatalog.supports(app);
        if (state == null) {
            text(body, "We couldn’t read this setup. Choose a saved profile or remove the damaged setup.", 15, ERROR, false);
            if (!builtIn) removeButton();
            return;
        }
        long version = registry.version(app);
        if (screen.isEmpty()) details(state, builtIn, version);
        else workflow(state, builtIn, version);
    }

    private void listApps() {
        header(picking ? "Applications" : "Settings");
        LinearLayout top = column();
        top.setPadding(dp(18), 0, dp(18), dp(12));
        root.addView(top);
        text(top, picking ? "Choose an app" : "Applications", 26, TEXT, true);
        if (picking) text(top, "Choose an installed app that shares a supported link or image.", 14, MUTED, false);
        else {
            button(top, "Add application", true, () -> { picking = true; render(); });
            button(top, "Import profile", false, this::chooseProfile);
        }
        ListView list = new ListView(this);
        list.setPadding(dp(18), dp(4), dp(18), dp(20));
        list.setClipToPadding(false);
        list.setDivider(new android.graphics.drawable.ColorDrawable(PAGE));
        list.setDividerHeight(dp(3));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        int token = generation;
        boolean picker = picking;
        new Thread(() -> {
            try {
                List<ApplicationList.Row> rows = ApplicationList.load(getApplicationContext(), picker);
                runOnUiThread(() -> {
                    if (!resumed || generation != token) return;
                    list.setAdapter(new ApplicationList(rows));
                    list.setOnItemClickListener((parent, ignored, index, id) -> {
                        String selected = rows.get(index).pkg;
                        perform(() -> {
                            if (!registry.registered(selected)) registry.register(selected);
                            picking = false;
                            app = selected;
                            screen = "";
                            render();
                        });
                    });
                });
            } catch (RuntimeException failure) {
                runOnUiThread(() -> toast("Unable to load installed apps."));
            }
        }, "application-choices").start();
    }

    private static String screenTitle(ProfileHistory state, String id) {
        if (state == null || !state.screens.containsKey(id)) return title(id);
        Screen family = state.family(id);
        String name = family == Screen.UNKNOWN ? "Media screen" : title(family.name());
        return id.equals(family.name()) ? name : name + " · " + id.replace('_', ' ');
    }

    private void details(ProfileHistory state, boolean builtIn, long version) {
        if (SourceControlCatalog.isDraft(app))
            text(body, "Draft profile · Automatic downloads are still under test.", 15, MUTED, false);
        if (!builtIn) {
            String type = state.type == Type.MINIMAL ? "Minimal" :
                state.type == Type.PARTIAL ? "Partial" : "Complete";
            text(body, type + " profile", 15, MUTED, false);
            if (state.enabled && version >= 0) {
                if (state.screens.isEmpty())
                    text(body, "Needs observation", 17, ACCENT, true);
                text(body, "Open a photo, video or Story and tap Download. Each new screen is checked when you use it.",
                    15, TEXT, false);
                if (!state.lastIssue.isEmpty()) text(body, state.lastIssue.equals("excluded") ?
                    "Discovery is off for this screen." :
                    "Show one media item or move the download button over the post you want.", 14, ERROR, false);
                if (checks.access && checks.overlay) button(body, "Open app", true, () -> {
                    if (registry.testScreen(app) != null) registry.cancelTest();
                    start(null, null);
                });
            }
        }
        if (version < 0) text(body, "Temporarily unavailable. Install or enable this app.", 15, ERROR, false);
        text(body, !state.enabled ? "Disabled" : builtIn ? "Built-in integration" : "Added on this device",
            15, ACCENT, true);
        button(body, state.enabled ? "Disable integration" : "Enable integration", !state.enabled,
            () -> perform(() -> registry.enable(app, !state.enabled)));
        if (state.enabled) access();
        List<String> screens = new ArrayList<>();
        if (builtIn) screens.addAll(SourceControlCatalog.workflows(app));
        else screens.addAll(state.screens.keySet());
        text(body, "Screens", 18, TEXT, true);
        for (String name : screens) {
            ProfileHistory.Slot slot = builtIn ? null : state.screens.get(name);
            SetupStatus status = checks.status(app, name, state.enabled, version, slot);
            boolean excluded = !builtIn && state.excluded(name, state.family(name));
            List<String> kinds = confirmedKinds(name, slot, version);
            String verified = kinds.isEmpty() ? "" : "  ·  " + String.join(", ", kinds);
            button(body, screenTitle(state, name) + "\n" + (excluded ? "Excluded" : status.title + verified),
                false, () -> { screen = name; render(); });
        }
        if (!builtIn) {
            if (state.enabled) button(body, "Set up another screen", false, this::pickScreen);
            button(body, "Export profile", false, this::exportProfile);
            button(body, "Import update", false, this::chooseProfile);
            removeButton();
        }
    }

    private void access() {
        if (!checks.access) button(body, "Enable Accessibility", false, () ->
            launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        if (!checks.overlay) button(body, "Allow display over other apps", false, () ->
            launch(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
    }

    private List<String> confirmedKinds(String workflow, ProfileHistory.Slot slot, long version) {
        List<String> names = new ArrayList<>();
        for (Kind kind : Kind.values())
            if (checks.current(app, workflow, kind, version, slot)) names.add(mediaTitle(kind));
        return names;
    }

    private void workflow(ProfileHistory state, boolean builtIn, long version) {
        String type = builtIn ? null : screen;
        ProfileHistory.Slot slot = builtIn ? null : state.screens.get(type);
        if (slot != null && state.excluded(screen, state.family(screen))) {
            text(body, "Excluded by this profile", 17, MUTED, true);
            return;
        }
        SetupStatus status = checks.status(app, screen, state.enabled, version, slot);
        text(body, status.title, 17, ACCENT, true);
        text(body, status.action, 15, TEXT, false);
        List<String> verified = confirmedKinds(screen, slot, version);
        if (!verified.isEmpty()) {
            String revision = slot == null ? "" : " revision " + slot.active.revision;
            text(body, "Verified" + revision + "  ·  " + String.join(", ", verified), 14, MUTED, false);
        }
        if (slot != null) {
            if (slot.active != null) {
                Flow flow = slot.active.flow();
                text(body, ControlCalibration.hasSavedLayout(this, app, screen, slot.active.revision,
                    flow.route.first(), version) ?
                    "Saved layout on this device. Controls are checked again on every tap." :
                    "Controls are located on the current screen.", 14, MUTED, false);
            }
            WorkflowProgress data = slot.progress(slot.candidate != null);
            String progress;
            switch (data.highest()) {
                case VERIFIED: progress = verified.isEmpty() ? "Verify again on this device" : ""; break;
                case PAYLOAD: progress = "Link or shared image confirmed"; break;
                case ACTION: progress = "Sharing action confirmed"; break;
                case OBSERVED: progress = "Media screen observed"; break;
                default: progress = "Needs observation";
            }
            if (!progress.isEmpty()) text(body, progress, 14, MUTED, false);
        }
        if (slot != null && slot.candidate != null) text(body, "Awaiting test  ·  Revision " +
            slot.candidate.revision, 14, MUTED, false);
        if (!state.enabled) {
            button(body, "Enable integration", true, () -> perform(() -> registry.enable(app, true)));
            return;
        }
        access();
        if (!builtIn && slot == null) button(body, "Change screen", false, this::pickScreen);
        boolean available = version >= 0 && checks.access && checks.overlay;
        boolean waiting = slot != null && !slot.request.isEmpty();
        if (available && !waiting) {
            text(body, "Open a new item. Tap the download arrow when it’s ready. The test saves a file to Downloads.",
                15, MUTED, false);
            button(body, builtIn || slot != null && slot.working() && slot.candidate == null ?
                "Test download" : slot == null ? "Start setup" : "Resume setup", true, () -> start(type, null));
            if (!builtIn) {
                button(body, "Change sharing route", false, () -> chooseRoute(type));
                if (slot == null || slot.candidate != null)
                    button(body, "Later", false, () -> perform(() -> {
                    ensureDraft(type);
                    if (type.equals(registry.testScreen(app))) registry.cancelTest();
                    screen = "";
                    render();
                }));
            }
        }
        button(body, "View checks", false, () -> new AlertDialog.Builder(this).setTitle(title(screen))
            .setMessage(checks.summary(app, screen, version >= 0)).setPositiveButton("Done", null).show());
        if (available && !waiting && (builtIn || slot != null)) {
            button(body, "Repair a control", false, () -> repair(type));
            button(body, "Reset this screen", false, () -> new AlertDialog.Builder(this)
                .setTitle("Reset " + title(screen) + "?")
                .setMessage("The next test will find its controls again. Other screens and downloads stay saved.")
                .setNegativeButton("Cancel", null).setPositiveButton("Reset", (d, i) -> {
                    toast(registry.reset(app, screen, "") ? "Screen calibration cleared" : "Could not reset this screen");
                }).show());
            if (slot != null && slot.previous != null)
                button(body, "Restore revision " + slot.previous.revision, false, () -> perform(() -> {
                    registry.restore(app, type);
                    start(type, null);
                }));
        }
    }

    private void ensureDraft(String type) throws Exception {
        if (type != null && !registry.details(app).screens.containsKey(type))
            registry.draft(app, type, Kind.AUTO, ControlRoute.AUTO);
    }
    private void start(String type, Step mark) {
        perform(() -> {
            Intent intent = getPackageManager().getLaunchIntentForPackage(app);
            if (intent == null) { toast("Open the application first."); return; }
            if (type != null) {
                ensureDraft(type);
                if (mark != null) registry.mark(app, type, mark);
                else registry.startTest(app, type);
            }
            launch(intent);
            if (mark != null) toast("Show " + stepTitle(mark) + ", then tap the download arrow to identify it.");
        });
    }

    private void repair(String type) {
        boolean custom = type != null;
        Step[] choices = custom ? new Step[]{Step.SHARE, Step.MORE, Step.COPY, Step.VIA} :
            new Step[]{Step.SHARE, Step.COPY};
        String[] names = new String[choices.length];
        for (int i = 0; i < choices.length; i++) names[i] = stepTitle(choices[i]);
        new AlertDialog.Builder(this).setTitle("Which control changed?").setItems(names, (dialog, index) -> {
            Step step = choices[index];
            if (!custom) {
                if (registry.reset(app, screen, step.name())) start(null, null);
                else toast("Could not reset this control");
                return;
            }
            new AlertDialog.Builder(this).setTitle("Identify " + names[index])
                .setMessage("Show " + names[index] + " and tap the download arrow while the button is visible. " +
                    "This first tap only identifies the control. Return to the item and tap the arrow again " +
                    "to save a test file.")
                .setNegativeButton("Cancel", null).setPositiveButton("Open app", (d, i) -> start(type, step)).show();
        }).show();
    }

    private void chooseRoute(String type) {
        ControlRoute[] routes = ControlRoute.values();
        String[] names = new String[routes.length];
        for (int i = 0; i < routes.length; ++i) {
            ControlRoute route = routes[i];
            List<String> steps = new ArrayList<>();
            if (route == ControlRoute.AUTO) steps.add("Find automatically");
            else for (Step step = route.first(); step != null; step = route.next(step))
                steps.add(stepTitle(step));
            names[i] = String.join(" → ", steps);
        }
        new AlertDialog.Builder(this).setTitle("Sharing route").setItems(names, (d, i) ->
            perform(() -> registry.draft(app, type, Kind.AUTO, routes[i]))).show();
    }

    private void pickScreen() {
        Screen[] types = { Screen.VIEWER, Screen.FEED, Screen.STORY, Screen.PLAYER };
        String[] names = new String[types.length];
        for (int i = 0; i < types.length; ++i) names[i] = title(types[i].name());
        new AlertDialog.Builder(this).setTitle("Where is the media?")
            .setItems(names, (d, i) -> { screen = types[i].name(); render(); }).show();
    }

    private void removeButton() {
        Button remove = button(body, "Remove integration", false, () -> new AlertDialog.Builder(this)
            .setTitle("Remove this integration?")
            .setMessage("Setup and calibration for this app will be removed. Your files and download history will stay.")
            .setNegativeButton("Cancel", null).setPositiveButton("Remove", (d, i) -> perform(() -> {
                registry.remove(app);
                screen = app = "";
                render();
            })).show());
        remove.setTextColor(ERROR);
    }

    private void chooseProfile() {
        perform(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain",
                "application/octet-stream"}), IMPORT));
    }
    private void exportProfile() {
        exportApp = app;
        perform(() -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, app + ".json"), EXPORT));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null ||
                request != IMPORT && request != EXPORT) return;
        Uri document = data.getData();
        String selected = request == IMPORT ? app : exportApp;
        new Thread(() -> {
            try {
                if (request == IMPORT) {
                    String text = ProfileDocuments.read(getContentResolver(), document);
                    ApplicationProfile profile = ApplicationProfile.parse(text);
                    if (!selected.isEmpty() && !selected.equals(profile.app))
                        throw new org.json.JSONException("Application ownership conflict");
                    String imported = registry.importProfile(text);
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        app = imported;
                        screen = profile.flows.size() == 1 ? profile.flow().id : "";
                        picking = false;
                        toast("Profile imported. Open a new item and tap Download.");
                        if (resumed) render();
                    });
                } else {
                    ProfileDocuments.write(getContentResolver(), document, registry.exportProfile(selected));
                    runOnUiThread(() -> toast("Profile exported"));
                }
            } catch (Exception error) {
                String problem = ProfileDocuments.problem(error);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this).setTitle(request == IMPORT ?
                        "Couldn’t import profile" : "Couldn’t export profile")
                        .setMessage(problem).setPositiveButton("OK", null).show();
                });
            }
        }, "profile-document").start();
    }

    private interface Operation { void run() throws Exception; }
    private void perform(Operation action) {
        try { action.run(); }
        catch (Exception error) { toast(ProfileDocuments.problem(error)); }
    }
    private void launch(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException missing) {
            if (registry.testScreen(app) != null) registry.cancelTest();
            toast("This screen is unavailable on your device.");
        }
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    static String title(String screen) {
        for (PublicSource provider : PublicSource.values()) {
            if (provider.feed != null && provider.feed.name().equals(screen)) return "Scrolling posts";
            if (provider.viewer != null && provider.viewer.name().equals(screen)) return "Opened media";
        }
        switch (screen) {
            case "VIEWER": return "Single item";
            case "FEED": case "FACEBOOK_FEED": case "INSTAGRAM_FEED": return "Scrolling feed";
            case "STORY": case "FACEBOOK_STORY": case "INSTAGRAM_STORY": case "TIKTOK_STORY": return "Story";
            case "PLAYER": return "Full-screen player";
            case "FACEBOOK_PLAYER": case "TIKTOK_PLAYER": case "REDNOTE_PLAYER": return "Landscape player";
            case "TIKTOK_POST": return "Videos and photos";
            case "YOUTUBE_SHORTS": return "Shorts";
            case "YOUTUBE_POST": return "Photo posts and albums";
            case "FACEBOOK_REEL": case "INSTAGRAM_REEL": return "Full-screen Reels";
            case "FACEBOOK_PHOTO": case "REDNOTE_PHOTO": return "Full-screen photos";
            case "FACEBOOK_VIDEO": case "REDNOTE_VIDEO": return "Full-screen video";
            default: return "Post details";
        }
    }
    private String mediaTitle(Kind kind) {
        switch (kind) {
            case VIDEO: return "Video";
            case PHOTO: return "Photo";
            case ALBUM: return "Album";
            default: return "Media";
        }
    }
    private static String stepTitle(Step step) {
        switch (step) {
            case SHARE: return "Share";
            case COPY: return "Copy link";
            case MORE: return "More";
            case VIA: return "Share via";
            default: return "Android sharing";
        }
    }

    private int dp(int value) { return OverlaySettings.dp(this, value); }
    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    private void header(String name) {
        TextView back = new TextView(this);
        back.setText((getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ?
            "›  " : "‹  ") + name);
        back.setContentDescription("Back to " + name);
        back.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        back.setTextSize(16);
        back.setTextColor(ACCENT);
        back.setPadding(dp(18), dp(10), dp(18), dp(6));
        back.setMinHeight(dp(48));
        back.setOnClickListener(v -> onBackPressed());
        root.addView(back, -1, -2);
    }
    private void text(LinearLayout page, String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setPadding(0, dp(size >= 17 ? 14 : 6), 0, dp(4));
        page.addView(view, -1, -2);
    }
    private Button button(LinearLayout page, String name, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(name);
        button.setTextSize(15);
        button.setSingleLine(false);
        button.setAllCaps(false);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setMinHeight(dp(49));
        button.setPaddingRelative(dp(16), dp(10), dp(14), dp(10));
        button.setTextColor(primary ? PAGE : TEXT);
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(primary ? ACCENT : CARD);
        frame.setCornerRadius(dp(13));
        if (!primary) frame.setStroke(dp(1), BORDER);
        button.setBackgroundTintList(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x4491baff), frame, null));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(9);
        page.addView(button, params);
        button.setOnClickListener(v -> action.run());
        return button;
    }
}
