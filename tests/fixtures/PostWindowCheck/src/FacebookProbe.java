package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.app.PendingIntent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline test APK only. Serve deterministic documents and real media to the
 * download service. No production transport, credentials or social app required. */
public final class FacebookProbe extends Instrumentation {
    private static final String CDN = "https://test.fbcdn.net/";
    private static final String SITE = FacebookLinks.ROOT;
    private static final String TAB = SITE + "/stories/78901234/";
    private static final String FILM = TAB + "MovieStory10001/";
    private static final String STILL = TAB + "PhotoStory10002/";
    private static final String MIXED = SITE + "/Telescope/posts/12345678/";
    private static final String SHARED = SITE + "/Telescope/posts/45678765/";
    private static final String SHORT = SITE + "/share/PublicTestAlias/";
    private static final String PARTIAL = SITE + "/Telescope/posts/45678766/";
    private static final String SET = SITE + "/media/set/?set=a.76543210";
    private static volatile FacebookProbe running;

    private Context app;
    private final Map<String, byte[]> replies = new HashMap<>();
    private final List<Integer> jobs = new ArrayList<>();
    private final List<Uri> created = new ArrayList<>();
    private final List<String> transfers = java.util.Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);

    static boolean active() { return running != null; }

    static HttpURLConnection open(URL url) throws Exception {
        FacebookProbe test = running;
        String path = url.toString();
        byte[] data = test.replies.get(path);
        if (data == null) throw new IOException("No test response for " + url.getPath());
        String type = path.endsWith(".mp4") ? "video/mp4" :
            path.endsWith(".jpg") ? "image/jpeg" : "text/html";
        return new HttpURLConnection(url) {
            @Override public void connect() { }
            @Override public void disconnect() { }
            @Override public boolean usingProxy() { return false; }
            @Override public int getResponseCode() { return 200; }
            @Override public String getContentType() { return type; }
            @Override public long getContentLengthLong() { return data.length; }
            @Override public int getContentLength() { return data.length; }
            @Override public InputStream getInputStream() throws IOException {
                if (getRequestProperty("Cookie") != null) throw new IOException("Unexpected cookies");
                if (path.equals(FILM)) {
                    test.started.countDown();
                    try {
                        if (!test.release.await(10, TimeUnit.SECONDS)) throw new IOException("Probe timeout");
                    } catch (InterruptedException e) { throw new IOException(e); }
                }
                if (path.startsWith(CDN)) test.transfers.add(path.substring(CDN.length()));
                return new ByteArrayInputStream(data);
            }
        };
    }

    private static JSONObject media(String id, String name, boolean silent) throws Exception {
        JSONObject item = new JSONObject().put("id", id);
        if (name.endsWith(".jpg"))
            return item.put("__typename", "Photo").put("image", new JSONObject()
                .put("width", 327).put("height", 245).put("uri", CDN + name));
        return item.put("__typename", "Video").put("playable_url", CDN + name)
            .put("has_audio", !silent).put("width", silent ? 192 : 128).put("height", silent ? 144 : 96);
    }

    private static JSONObject post(String id, JSONObject... items) throws Exception {
        JSONArray attachments = new JSONArray();
        for (JSONObject item : items) attachments.put(new JSONObject().put("media", item));
        return new JSONObject().put("id", id).put("attachments", attachments)
            .put("message", new JSONObject().put("text", "A star #Fixture"))
            .put("creation_time", 1700000000)
            .put("owner", new JSONObject().put("id", "1234567").put("username", "Telescope"));
    }

    private void document(String url, Object obj) {
        replies.put(url, ("<script type=\"application/json\">" + obj + "</script>")
            .getBytes(StandardCharsets.UTF_8));
    }

    private static JSONObject reference(JSONObject media) throws Exception {
        return new JSONObject().put("id", media.getString("id"))
            .put("__typename", media.getString("__typename"));
    }

    /** A five-photo preview arrives before the identity of its six-photo original. */
    private void preparePartialReshare() throws Exception {
        String token = "pcb.65432654";
        String setId = java.util.Base64.getEncoder().encodeToString(
            ("mediaset:" + token).getBytes(StandardCharsets.UTF_8));
        JSONArray rows = new JSONArray();
        JSONObject[] photos = new JSONObject[6];
        for (int i = 0; i < photos.length; i++) {
            String name = "set-" + i + ".jpg";
            photos[i] = media(Integer.toString(8900000 + i), name, false);
            Bitmap image = Bitmap.createBitmap(327, 245, Bitmap.Config.ARGB_8888);
            image.eraseColor(android.graphics.Color.rgb(20 + i * 40, 180 - i * 25, 100));
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            check(image.compress(Bitmap.CompressFormat.JPEG, 100, data), "Set image");
            image.recycle();
            replies.put(CDN + name, data.toByteArray());
            if (i < 5) rows.put(new JSONObject().put("node", reference(photos[i])));
            if (i < 4) document(SITE + "/photo/?fbid=" + (8900000 + i), photos[i]);
        }
        for (int i = 4; i < photos.length; i++) {
            JSONObject current = photos[i].put("container_story", new JSONObject().put("post_id", "65432654"));
            JSONObject viewer = new JSONObject().put("currMedia", current)
                .put("mediaset", new JSONObject().put("id", setId))
                .put("__isMediaSet", "MediaContainerMediaSet")
                .put("prevMediaBeforeNodeId", reference(photos[i - 1]))
                .put("nextMediaAfterNodeId", reference(photos[(i + 1) % photos.length]));
            document(SITE + "/photo/?fbid=" + (8900000 + i) + "&set=" + token, viewer);
        }
        JSONObject preview = new JSONObject().put("id", "SetStoryXYZ")
            .put("permalink_url", SITE + "/Orbiter/posts/pfbidAbCdEfGhIjKlXyZ/")
            .put("attachments", new JSONArray().put(new JSONObject().put("mediaset_token", token)
                .put("all_subattachments", new JSONObject().put("count", 6).put("edges", rows))));
        JSONObject identity = new JSONObject().put("id", "SetStoryXYZ").put("post_id", "65432654");
        document(PARTIAL, new JSONArray().put(post("45678766").put("attached_story", preview))
            .put(post("45678766").put("attached_story", identity)));
    }

    private static JSONObject neighbour(JSONObject media) throws Exception {
        JSONArray rows = new JSONArray();
        if (media != null) rows.put(new JSONObject().put("node", reference(media)));
        return new JSONObject().put("edges", rows);
    }

    private void prepareGrid(JSONObject first, JSONObject last) throws Exception {
        JSONObject header = post("76543210").put("__isMediaSet", "Album")
            .put("media", new JSONObject().put("count", 2));
        header.remove("attachments");
        JSONObject grid = new JSONObject().put("id", "76543210").put("__isMediaSet", "Album")
            .put("grid_media", neighbour(first).put("page_info", new JSONObject().put("has_next_page", true)));
        document(SET, new JSONArray().put(grid).put(header));
        for (JSONObject item : new JSONObject[]{first, last}) {
            JSONObject set = new JSONObject().put("id", "76543210").put("__isMediaSet", "Album")
                .put("prevMedia", neighbour(item == first ? null : first))
                .put("nextMedia", neighbour(item == first ? last : null));
            document(SITE + "/photo/?fbid=" + item.getString("id") + "&set=a.76543210",
                new JSONObject().put("currMedia", item).put("mediaset", set));
        }
    }

    private void prepare() throws Exception {
        preparePartialReshare();
        JSONObject film = media("8000001", "movie.mp4", false);
        JSONObject still = media("8000002", "photo.jpg", false);
        // This album member has only an explicitly silent DASH representation.
        JSONObject quiet = media("8000003", "quiet.mp4", true);
        quiet.remove("playable_url");
        quiet.put("dash_manifest", "<MPD><Period><AdaptationSet contentType='video'>" +
            "<Representation width='192' height='144'><BaseURL>" + CDN + "quiet.mp4</BaseURL>" +
            "</Representation></AdaptationSet></Period></MPD>");
        JSONArray tabs = new JSONArray().put(post("OtherStory00000", quiet))
            .put(post("MovieStory10001", reference(film))).put(post("PhotoStory10002", reference(still)))
            .put(post("OtherStory99999", media("8999999", "wrong.jpg", false)));
        // Only the selected tab can authorize membership. Detached assets arrive
        // on either side of the parent. Stories have no secondary detail lookup.
        String stories = "<script>" + still + "</script><script>window.tabs = JSON.parse(" +
            JSONObject.quote(tabs.toString()) + ");</script><script>" + film + "</script>";
        replies.put(FILM, stories.getBytes(StandardCharsets.UTF_8));
        replies.put(STILL, stories.getBytes(StandardCharsets.UTF_8));
        JSONObject muted = reference(quiet).put("has_audio", false);
        JSONObject videoOnly = reference(quiet).put("dash_manifest", quiet.getString("dash_manifest"));
        String mixed = "<script>" + post("12345678", still, film, reference(quiet)) + "</script>" +
            "<script>for (;;);" + videoOnly + "</script><script>" + muted + "</script>";
        replies.put(MIXED, mixed.getBytes(StandardCharsets.UTF_8));
        document(SECOND_PROVIDER, post("98765432", media("8054321", "movie.mp4", false)));
        JSONObject second = media("8000004", "second.jpg", false);
        prepareGrid(second, still);
        String original = SITE + "/Orbiter/posts/pfbidAbCdEfGhIjKlMnOp/";
        JSONObject preview = post("45678765").put("attached_story", new JSONObject()
            .put("id", "StoryObjectXYZ").put("permalink_url", original));
        JSONObject full = post("45678765").put("attached_story", post("65656565", still, second)
            .put("url", original));
        String reshare = "<link rel='canonical' href='" + SHORT + "'>" +
            "<meta property='og:url' content='" + SHARED + "'><script>" +
            new JSONArray().put(preview).put(full) + "</script>";
        replies.put(SHORT, reshare.getBytes(StandardCharsets.UTF_8));
        document(SITE + "/photo/?fbid=8000004", second);
        document(SITE + "/photo/?fbid=8000002", still);
        document(SITE + "/reel/8000001/", film);
        Bitmap image = Bitmap.createBitmap(327, 245, Bitmap.Config.ARGB_8888);
        image.eraseColor(0xff792d8a);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        check(image.compress(Bitmap.CompressFormat.JPEG, 100, jpeg), "JPEG fixture");
        replies.put(CDN + "photo.jpg", jpeg.toByteArray());
        jpeg.reset();
        image.eraseColor(0xff186244);
        check(image.compress(Bitmap.CompressFormat.JPEG, 100, jpeg), "Second JPEG fixture");
        image.recycle();
        replies.put(CDN + "second.jpg", jpeg.toByteArray());
        for (boolean silent : new boolean[]{false, true}) {
            int id = app.getResources().getIdentifier(silent ? "probe_192_silent" : "probe_128_audio",
                "raw", app.getPackageName());
            try (InputStream in = app.getResources().openRawResource(id)) {
                replies.put(CDN + (silent ? "quiet.mp4" : "movie.mp4"), read(in));
            }
        }
    }

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        app = getTargetContext();
        int code = Activity.RESULT_CANCELED;
        try {
            check("com.codex.postcheck".equals(app.getPackageName()), "Test APK only");
            prepare();
            prepareGallery();
            running = this;
            verify(report);
            code = Activity.RESULT_OK;
        } catch (Throwable failure) {
            report.putString("failure", Log.getStackTraceString(failure));
        } finally {
            release.countDown();
            running = null;
            try {
                if ("com.codex.postcheck".equals(app.getPackageName())) new ProfileStorage(app).delete(GALLERY);
            } catch (IOException failure) {
                report.putString("cleanup", failure.toString());
                code = Activity.RESULT_CANCELED;
            }
            for (Integer job : jobs) {
                DownloadStore.Entry e = DownloadStore.find(app, job);
                if (e == null || e.isActive()) continue;
                remember(e);
                DownloadStore.delete(app, job);
            }
            for (Uri uri : created) app.getContentResolver().delete(uri, null, null);
            for (Integer job : jobs) app.getSystemService(NotificationManager.class).cancel(-job);
            finish(code, report);
        }
    }

    private static final String GALLERY = "com.codex.sharefixture";
    private static final String SECOND_PROVIDER = SITE + "/Telescope/posts/98765432/";

    /** Seed only the prior photo evidence. The next video must pass the real
     * guarded queue, resolver, file checks and per-kind completion callback. */
    private void prepareGallery() throws Exception {
        long version = app.getPackageManager().getPackageInfo(GALLERY, 0).getLongVersionCode();
        ProfileStorage storage = new ProfileStorage(app);
        if (storage.contains(GALLERY)) storage.delete(GALLERY);
        ProfileHistory state = storage.edit(GALLERY);
        ApplicationProfile seed = ApplicationProfile.draft(GALLERY, "Test", 1, ApplicationProfile.Screen.VIEWER,
            ApplicationProfile.Kind.AUTO, ControlRoute.SHARE_COPY);
        seed = seed.only(seed.flow().observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE,
            ApplicationProfile.Kind.AUTO, GALLERY + ":id/media", "", java.util.Collections.emptyMap()));
        state.stage(seed, version, true);
        ProfileHistory.Slot slot = state.screens.get("VIEWER");
        slot.bind(seed, "photo", version);
        check(slot.finish("photo", ApplicationProfile.Kind.PHOTO, true, version, System.currentTimeMillis(),
            ControlCalibration.deviceScope(app), ""), "Seed photo");
        storage.save(state);
    }

    private void changedProvider() throws Exception {
        ApplicationRegistry registry = ApplicationRegistry.get(app);
        ApplicationRegistry.Choice pin = registry.choices(GALLERY).get(0);
        check(pin.profile.flow().resolver == MediaLinks.Resolver.SHARED_IMAGE, "Missing previous handler");
        long time = CaptureFlow.now();
        ControlRequest request = new ControlRequest(new ControlRequest.Definition(GALLERY, "VIEWER", null, false),
            MediaLinks.key(SECOND_PROVIDER), 1, time);
        check(request.arm(ControlRequest.Step.SHARE, time, 4000, 0) &&
            request.dispatchOnce(request.generation(), time) &&
            request.arm(ControlRequest.Step.COPY, time, 4000, 1) &&
            request.dispatchOnce(request.generation(), time) && request.submit(SECOND_PROVIDER, 2, time),
            "Second provider link");
        check(registry.bind(new CaptureFlow.Calibration(pin, request, "VIEWER|1|PROFILE",
            "item", java.util.Collections.emptyList())), "Bind second provider");
        CountDownLatch reply = new CountDownLatch(1);
        int[] response = new int[2];
        DownloadIntake.fromCapture(app, request, SECOND_PROVIDER, pin.revision(), false, 0, (status, job) -> {
            response[0] = status;
            response[1] = job;
            reply.countDown();
        });
        check(reply.await(8, TimeUnit.SECONDS) && response[0] == DownloadIntake.ACCEPTED &&
            response[1] > 0, "Changed provider must be admitted once");
        jobs.add(response[1]);
        DownloadStore.Entry film = completed(response[1], SECOND_PROVIDER);
        check(!film.audioMime.isEmpty() && film.width == 128 && film.height == 96 &&
            bytes(film.savedUri, SECOND_PROVIDER).length == film.downloadedBytes, "Second provider video");
        long until = SystemClock.elapsedRealtime() + 3000;
        while (SystemClock.elapsedRealtime() < until) {
            ProfileHistory.Slot slot = registry.details(GALLERY).screens.get("VIEWER");
            if (slot.verified.current(ApplicationProfile.Kind.VIDEO, pin.version, ControlCalibration.deviceScope(app))) {
                check(slot.verified.current(ApplicationProfile.Kind.PHOTO, pin.version, ControlCalibration.deviceScope(app)) &&
                    slot.verified.level(ApplicationProfile.Kind.ALBUM) == WorkflowProgress.Level.NONE &&
                    slot.active.revision == 1, "Changed handler erased or created unrelated evidence");
                return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Video evidence missing");
    }

    private void remember(DownloadStore.Entry entry) {
        if (!entry.savedUri.isEmpty()) remember(entry.savedUri);
        for (DownloadStore.Entry.Photo p : entry.photos) if (!p.savedUri.isEmpty()) remember(p.savedUri);
    }

    private void remember(String saved) {
        Uri uri = Uri.parse(saved);
        if (!created.contains(uri)) created.add(uri);
    }

    private int request(String requestId, String link, int expected) throws Exception {
        CountDownLatch response = new CountDownLatch(1);
        boolean story = link.startsWith(TAB);
        int[] result = new int[2];
        String tracked = link + (link.contains("?") ? "&" : "?") + "mibextid=private";
        int count = story ? 0 : PARTIAL.equals(link) ? 6 : MIXED.equals(link) ? 3 : 2;
        DownloadIntake.start(app, requestId, tracked, SourceControlCatalog.FACEBOOK,
            story ? "FACEBOOK_STORY" : "FACEBOOK_FEED", 0, story, count, (status, job) -> {
                result[0] = status;
                result[1] = job;
                response.countDown();
            });
        check(response.await(8, TimeUnit.SECONDS), "Missing receipt");
        if (result[0] == DownloadIntake.ACCEPTED) jobs.add(result[1]);
        check(result[0] == expected && result[1] > 0, "Receipt " + result[0] + " expected " + expected);
        return result[1];
    }

    private DownloadStore.Entry completed(int job, String link) throws Exception {
        long until = SystemClock.elapsedRealtime() + 24000;
        DownloadStore.Entry entry;
        do {
            SystemClock.sleep(140);
            entry = DownloadStore.find(app, job);
        } while (entry != null && entry.isActive() && SystemClock.elapsedRealtime() < until);
        check(entry != null && entry.state.equals("complete"), "Service " +
            (entry == null ? "missing" : entry.state + " " + entry.stage + " " + entry.error +
                " " + (entry.photos.isEmpty() ? "" : entry.photos.get(0).error)));
        String submitted = SHARED.equals(link) ? SHORT : link;
        check(entry.shareUrl.equals(submitted) && entry.sourceUrl.equals(link) &&
            entry.hashtags.contains("#Fixture") && entry.publishTimeSeconds == 1700000000L,
            "History should contain only the selected item's public metadata");
        remember(entry);
        check(SavedMedia.complete(app, entry), "MediaStore filenames and sizes");
        return entry;
    }

    private PendingIntent notification(int id) {
        NotificationManager service = app.getSystemService(NotificationManager.class);
        for (StatusBarNotification note : service.getActiveNotifications()) {
            if (note.getId() != id) continue;
            NotificationChannel channel = service.getNotificationChannel(note.getNotification().getChannelId());
            check(channel != null && channel.getSound() == null && !channel.shouldVibrate() &&
                note.getNotification().contentIntent != null, "Expected silent, actionable notification");
            return note.getNotification().contentIntent;
        }
        throw new AssertionError("Missing notification " + id);
    }

    private static boolean contains(View v, String value) {
        if (v.getVisibility() != View.VISIBLE) return false;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(value)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++)
                if (contains(group.getChildAt(i), value)) return true;
        }
        return false;
    }

    private void openCompleted(int id, String name) throws Exception {
        // Invoke only this test app's real notification PendingIntent.
        Activity foreground = startActivitySync(new Intent(app, PostTestActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
        Activity opened = null;
        try {
            notification(-id).send();
            opened = monitor.waitForActivityWithTimeout(6000);
            check(opened != null, "Notification did not open Downloads");
            Intent shown = opened.getIntent();
            check(MainActivity.DOWNLOADS_PAGE.equals(shown.getStringExtra(MainActivity.EXTRA_PAGE)) &&
                shown.getIntExtra(MainActivity.EXTRA_JOB_ID, 0) == id, "Notification focused wrong job");
            Activity page = opened;
            boolean[] visible = {false};
            for (int i = 0; !visible[0] && i < 35; i++) {
                SystemClock.sleep(120);
                runOnMainSync(() -> {
                    View view = page.getWindow().getDecorView();
                    visible[0] = contains(view, name) && contains(view, "Open video") &&
                        contains(view, "Open in Facebook");
                });
            }
            check(visible[0], "Focused job should show filename, Open video and Facebook");
        } finally {
            removeMonitor(monitor);
            if (opened != null) runOnMainSync(opened::finish);
            runOnMainSync(foreground::finish);
        }
    }

    private void verify(Bundle report) throws Exception {
        String id = UUID.randomUUID().toString();
        int movie = request(id, FILM, DownloadIntake.ACCEPTED);
        check(started.await(5, TimeUnit.SECONDS), "Video lookup did not start");
        check(request(id, FILM, DownloadIntake.REPLAY) == movie, "Replay");
        check(request(id + "-again", FILM, DownloadIntake.ACTIVE) == movie, "Active duplicate");
        int picture = request(id + "-photo", STILL, DownloadIntake.ACCEPTED);
        int album = request(id + "-album", MIXED, DownloadIntake.ACCEPTED);
        notification(movie);
        release.countDown();

        DownloadStore.Entry film = completed(movie, FILM);
        check(film.isStory() && !film.audioMime.isEmpty() && film.width == 128 && film.height == 96 &&
            film.fileName.contains("StoryID_MovieStory10001"), "Story video with audio");
        check(bytes(film.savedUri, FILM).length == film.downloadedBytes, "Movie length");
        DownloadStore.Entry image = completed(picture, STILL);
        check(image.isStory() && image.photos.size() == 1 &&
            image.photos.get(0).fileName.contains("StoryID_PhotoStory10002"), "One photo Story");
        checkPhoto(image.photos.get(0), STILL);
        DownloadStore.Entry group = completed(album, MIXED);
        check(!group.isStory() && group.photos.size() == 3 && group.photos.get(0).index == 1 &&
            group.photos.get(1).index == 2 && group.photos.get(2).index == 3, "Mixed album order");
        checkPhoto(group.photos.get(0), MIXED);
        for (int index = 1; index < 3; index++) {
            DownloadStore.Entry.Photo row = group.photos.get(index);
            boolean silent = index == 2;
            check(row.width == (silent ? 192 : 128) && row.audioMime.isEmpty() == silent &&
                !row.videoMime.isEmpty() && row.fileName.endsWith("_video_00" + (index + 1) +
                "-of-003.mp4"), "Wrong album child " + index);
            check(bytes(row.savedUri, MIXED).length == row.bytes, "Saved child length");
        }
        check(request(id + "-saved", FILM, DownloadIntake.PRESENT) == movie, "Saved duplicate");
        check(request(id + "-album-saved", MIXED, DownloadIntake.PRESENT) == album, "Album duplicate");
        openCompleted(movie, film.fileName);
        check(transfers.size() == 5 && java.util.Collections.frequency(transfers, "movie.mp4") == 2 &&
            java.util.Collections.frequency(transfers, "quiet.mp4") == 1 &&
            java.util.Collections.frequency(transfers, "photo.jpg") == 2, "Unexpected transfers " + transfers);

        // Remove one URI created in this test-only APK. Keep both other files.
        String retained = group.photos.get(1).savedUri;
        Uri missing = Uri.parse(group.photos.get(0).savedUri);
        check(created.contains(missing) && app.getContentResolver().delete(missing, null, null) == 1,
            "Test-owned member removal");
        created.remove(missing);
        check(!SavedMedia.complete(app, group), "File missing");
        check(request(id + "-repair", MIXED, DownloadIntake.ACCEPTED) == album, "Use original job");
        DownloadStore.Entry repaired = completed(album, MIXED);
        checkPhoto(repaired.photos.get(0), MIXED);
        check(repaired.photos.get(1).savedUri.equals(retained) && transfers.size() == 6 &&
            "photo.jpg".equals(transfers.get(5)), "Restore only the missing file");
        int standalone = request(id + "-set", SET, DownloadIntake.ACCEPTED);
        DownloadStore.Entry set = completed(standalone, SET);
        check(set.photos.size() == 2 && transfers.size() == 8, "Standalone set member count");
        checkPhoto(set.photos.get(0), SET, "second.jpg");
        checkPhoto(set.photos.get(1), SET);
        int shared = request(id + "-reshare", SHORT, DownloadIntake.ACCEPTED);
        DownloadStore.Entry repost = completed(shared, SHARED);
        check(repost.photos.size() == 2 && transfers.size() == 10 &&
            "45678765".equals(repost.videoId), "Reshare retains the outer post identity");
        checkPhoto(repost.photos.get(0), SHARED);
        checkPhoto(repost.photos.get(1), SHARED, "second.jpg");
        check(request(id + "-reshare-direct", SHARED, DownloadIntake.PRESENT) == shared &&
            transfers.size() == 10, "A direct link after a short link must reuse the complete album");
        int expanded = request(id + "-partial", PARTIAL, DownloadIntake.ACCEPTED);
        DownloadStore.Entry six = completed(expanded, PARTIAL);
        check(six.photos.size() == 6 && transfers.size() == 16 && "45678766".equals(six.videoId),
            "Expand a reshared five-photo preview to six unique photos");
        for (int i = 0; i < 6; i++) {
            String name = "set-" + i + ".jpg";
            check(java.util.Collections.frequency(transfers, name) == 1, "One transfer for " + name);
            checkPhoto(six.photos.get(i), PARTIAL, name);
        }
        changedProvider();
        report.putString("result", "passed provider change (photo + video), paginated standalone and reshared albums, 5 to 6 photos with delayed original ID, split Story photo + video, mixed album with audio and late silent declaration, " +
            "3 concurrent requests, active/saved/replayed duplicates, short to canonical duplicate, silent notifications and focused Downloads entry, repair one member");
    }

    private void checkPhoto(DownloadStore.Entry.Photo row, String source) throws Exception {
        checkPhoto(row, source, "photo.jpg");
    }

    private void checkPhoto(DownloadStore.Entry.Photo row, String source, String fileName) throws Exception {
        byte[] file = bytes(row.savedUri, source);
        Bitmap actual = BitmapFactory.decodeByteArray(file, 0, file.length);
        byte[] jpeg = replies.get(CDN + fileName);
        Bitmap expected = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        check(row.width == 327 && row.height == 245 && actual.sameAs(expected), "Decoded image");
        expected.recycle();
        actual.recycle();
    }

    private byte[] bytes(String saved, String link) throws Exception {
        try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(saved))) {
            byte[] data = read(in);
            String content = new String(data, StandardCharsets.ISO_8859_1);
            check(content.contains(link) && !content.contains("mibextid=") &&
                !content.contains("test.fbcdn.net") && !content.contains(SHORT), "Missing or unsafe source metadata");
            return data;
        }
    }

    private static byte[] read(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = input.read(buffer)) != -1) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
