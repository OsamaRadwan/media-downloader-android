package com.codex.mediadownloader;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

final class DownloadStore {
    private static final String FILE = "download_history";
    private static final String PREFIX = "job_";
    private static final String RECEIPT = "receipt_";
    static final int ACCEPTED_NEW = -1;
    private static boolean importRunning;
    private static final Pattern CURRENT_NAME = Pattern.compile("^(.+)_profile_(\\d+)_VideoID_(\\d+)(?:_|\\.)");
    private static final Pattern PRIOR_NAME = Pattern.compile("^profile_(\\d+)_VideoID_(\\d+)_");
    private static final Pattern OLD_NAME = Pattern.compile("^TikTok-(\\d+)-(\\d+)-");

    private DownloadStore() { }

    static final class Entry {
        static final class Photo {
            final int index;
            String fileName = "", savedUri = "", error = "", mime = "", thumbnailPath = "";
            String kind = "photo", videoMime = "", audioMime = "", sourceId = "";
            long bytes;
            long durationMs;
            int width, height, sourceWidth, sourceHeight;
            Photo(int index) { this.index = index; }
            JSONObject toJson() throws JSONException {
                JSONObject json = new JSONObject();
                json.put("index", index); json.put("fileName", fileName); json.put("savedUri", savedUri);
                json.put("error", error); json.put("mime", mime); json.put("bytes", bytes);
                json.put("kind", kind); json.put("videoMime", videoMime);
                json.put("audioMime", audioMime); json.put("durationMs", durationMs);
                if (!sourceId.isEmpty()) json.put("sourceId", sourceId);
                json.put("thumbnailPath", thumbnailPath);
                json.put("width", width); json.put("height", height);
                json.put("sourceWidth", sourceWidth); json.put("sourceHeight", sourceHeight);
                return json;
            }
            static Photo fromJson(JSONObject json) {
                Photo photo = new Photo(json.optInt("index", 0));
                photo.fileName = json.optString("fileName", "");
                photo.savedUri = json.optString("savedUri", "");
                photo.error = json.optString("error", "");
                photo.mime = json.optString("mime", "");
                photo.kind = "video".equals(json.optString("kind", "photo")) ? "video" : "photo";
                photo.videoMime = json.optString("videoMime", "");
                photo.audioMime = json.optString("audioMime", "");
                photo.sourceId = json.optString("sourceId", "");
                photo.durationMs = json.optLong("durationMs", 0);
                photo.thumbnailPath = json.optString("thumbnailPath", "");
                photo.bytes = json.optLong("bytes", 0);
                photo.width = json.optInt("width", 0);
                photo.height = json.optInt("height", 0);
                photo.sourceWidth = json.optInt("sourceWidth", 0);
                photo.sourceHeight = json.optInt("sourceHeight", 0);
                return photo;
            }
        }
        final int id;
        long createdAt;
        long updatedAt;
        long finishedAt;
        String state = "queued";
        String stage = "Waiting to start";
        String shareUrl = "";
        String requestId = "", sourcePackage = "", captureScreen = "";
        String redditSelection = "";
        int profileRevision;
        String profileName = "";
        String accountId = "";
        String videoId = "";
        String fileName = "";
        String thumbnailPath = "";
        String savedUri = "";
        String error = "";
        String videoMime = "";
        String audioMime = "";
        long publishTimeSeconds;
        long downloadedBytes;
        long totalBytes = -1;
        long speedBytesPerSecond;
        long durationMs;
        int width;
        int height;
        int streamOption;
        int expectedMediaCount;
        String mediaType = "video", sourceUrl = "", postTitle = "", caption = "", hashtags = "";
        // Only a running, explicitly confirmed replacement carries a recovery snapshot.
        Entry originalVideo;
        VideoRefresh videoRefresh;
        // Resolved once for this transfer. An intentional retry reads Settings again.
        transient boolean fullResolutionTikTok;
        boolean story;
        final List<Photo> photos = new ArrayList<>();

        Entry(int id) {
            this.id = id;
            createdAt = System.currentTimeMillis();
            updatedAt = createdAt;
        }

        boolean isActive() {
            return !"complete".equals(state) && !"failed".equals(state) && !"partial".equals(state) && !"interrupted".equals(state);
        }

        boolean isStory() {
            return story || sourceUrl.contains("/stories/") || shareUrl.contains("/stories/");
        }

        JSONObject toJson() throws JSONException {
            JSONObject data = new JSONObject();
            data.put("id", id);
            if (originalVideo != null) data.put("originalVideo", originalVideo.toJson());
            if (videoRefresh != null) data.put("videoRefresh", new JSONObject()
                .put("startedAt", videoRefresh.startedAt)
                .put("width", videoRefresh.previousWidth).put("height", videoRefresh.previousHeight)
                .put("bytes", videoRefresh.previousBytes).put("mime", videoRefresh.previousMime));
            data.put("createdAt", createdAt);
            data.put("updatedAt", updatedAt);
            data.put("finishedAt", finishedAt);
            data.put("state", state);
            data.put("stage", stage);
            data.put("shareUrl", shareUrl);
            if (!requestId.isEmpty()) data.put("requestId", requestId);
            if (!sourcePackage.isEmpty()) data.put("sourcePackage", sourcePackage);
            if (!captureScreen.isEmpty()) data.put("captureScreen", captureScreen);
            if (!redditSelection.isEmpty()) data.put("redditSelection", redditSelection);
            if (profileRevision > 0) data.put("profileRevision", profileRevision);
            data.put("profileName", profileName);
            data.put("accountId", accountId);
            data.put("videoId", videoId);
            data.put("fileName", fileName);
            data.put("thumbnailPath", thumbnailPath);
            data.put("savedUri", savedUri);
            data.put("error", error);
            data.put("videoMime", videoMime);
            data.put("audioMime", audioMime);
            data.put("publishTimeSeconds", publishTimeSeconds);
            data.put("downloadedBytes", downloadedBytes);
            data.put("totalBytes", totalBytes);
            data.put("speedBytesPerSecond", speedBytesPerSecond);
            data.put("durationMs", durationMs);
            data.put("width", width);
            data.put("height", height);
            data.put("streamOption", streamOption);
            if (expectedMediaCount > 1) data.put("expectedMediaCount", expectedMediaCount);
            data.put("mediaType", mediaType);
            data.put("sourceUrl", sourceUrl);
            data.put("postTitle", postTitle);
            data.put("caption", caption);
            data.put("hashtags", hashtags);
            if (story) data.put("story", true);
            JSONArray album = new JSONArray();
            for (Photo photo : photos) album.put(photo.toJson());
            data.put("photos", album);
            return data;
        }

        static Entry fromJson(String source) throws JSONException {
            return fromJson(new JSONObject(source));
        }

        private static Entry fromJson(JSONObject data) throws JSONException {
            Entry entry = new Entry(data.getInt("id"));
            JSONObject original = data.optJSONObject("originalVideo");
            if (original != null && !original.has("originalVideo") && original.optInt("id") == entry.id &&
                "complete".equals(original.optString("state")))
                entry.originalVideo = fromJson(original);
            JSONObject refresh = data.optJSONObject("videoRefresh");
            if (refresh != null && refresh.optLong("startedAt") > 0 && refresh.optLong("bytes") > 0)
                entry.videoRefresh = new VideoRefresh(refresh.optLong("startedAt"), refresh.optInt("width"),
                    refresh.optInt("height"), refresh.optLong("bytes"), refresh.optString("mime", ""));
            entry.createdAt = data.optLong("createdAt", entry.createdAt);
            entry.updatedAt = data.optLong("updatedAt", entry.createdAt);
            entry.finishedAt = data.optLong("finishedAt", 0);
            entry.state = data.optString("state", "queued");
            entry.stage = data.optString("stage", "");
            entry.shareUrl = data.optString("shareUrl", "");
            entry.requestId = data.optString("requestId", "");
            entry.sourcePackage = data.optString("sourcePackage", "");
            entry.captureScreen = data.optString("captureScreen", "");
            entry.redditSelection = data.optString("redditSelection", "");
            entry.profileRevision = data.optInt("profileRevision", 0);
            entry.profileName = data.optString("profileName", "");
            entry.accountId = data.optString("accountId", "");
            entry.videoId = data.optString("videoId", "");
            entry.fileName = data.optString("fileName", "");
            entry.thumbnailPath = data.optString("thumbnailPath", "");
            entry.savedUri = data.optString("savedUri", "");
            entry.error = data.optString("error", "");
            entry.videoMime = data.optString("videoMime", "");
            entry.audioMime = data.optString("audioMime", "");
            entry.publishTimeSeconds = data.optLong("publishTimeSeconds", 0);
            entry.downloadedBytes = data.optLong("downloadedBytes", 0);
            entry.totalBytes = data.optLong("totalBytes", -1);
            entry.speedBytesPerSecond = data.optLong("speedBytesPerSecond", 0);
            entry.durationMs = data.optLong("durationMs", 0);
            entry.width = data.optInt("width", 0);
            entry.height = data.optInt("height", 0);
            entry.streamOption = data.optInt("streamOption", 0);
            entry.expectedMediaCount = Math.max(0, Math.min(100,
                data.optInt("expectedMediaCount", 0)));
            entry.mediaType = data.optString("mediaType", "video");
            entry.sourceUrl = data.optString("sourceUrl", "");
            entry.postTitle = data.optString("postTitle", "");
            entry.caption = data.optString("caption", "");
            entry.hashtags = data.optString("hashtags", "");
            entry.story = data.optBoolean("story", false);
            JSONArray album = data.optJSONArray("photos");
            if (album != null) for (int i = 0; i < album.length(); i++) {
                JSONObject photo = album.optJSONObject(i);
                if (photo != null) entry.photos.add(Photo.fromJson(photo));
            }
            return entry;
        }
    }

    static synchronized int acceptedJob(Context context, String request) {
        if (request == null || request.isEmpty()) return 0;
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(RECEIPT + request, 0);
    }

    /** A receipt and the first version of its job share one atomic preference file
     * replacement. A retry can reuse a job, but cannot erase its earlier receipt. */
    static synchronized int accept(Context context, Entry entry) {
        if (entry.requestId.isEmpty()) throw new IllegalArgumentException("Missing request ID");
        int previous = acceptedJob(context, entry.requestId);
        if (previous > 0) return previous;
        return persist(context, entry, true, true) ? ACCEPTED_NEW : 0;
    }

    static synchronized boolean save(Context context, Entry entry, boolean durable) {
        return persist(context, entry, durable, false);
    }

    /** Remove the recovery snapshot only in the same commit as the final record. */
    static synchronized boolean finishVideo(Context context, Entry active, Entry result) {
        Entry saved = find(context, active.id);
        if (saved == null || saved.originalVideo == null || !active.requestId.equals(saved.requestId))
            return false;
        Entry original = active.originalVideo;
        result.originalVideo = null;
        if (save(context, result, true)) return true;
        active.originalVideo = original;
        // A failed commit can still have changed SharedPreferences in memory.
        save(context, saved, true);
        return false;
    }

    private static boolean persist(Context context, Entry entry, boolean durable, boolean accepting) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            String old = prefs.getString(PREFIX + entry.id, null);
            if (old != null) {
                Entry previous = Entry.fromJson(old);
                if (entry.thumbnailPath.isEmpty()) entry.thumbnailPath = previous.thumbnailPath;
                for (int i = 0; i < entry.photos.size() && i < previous.photos.size(); i++)
                    if (entry.photos.get(i).thumbnailPath.isEmpty())
                        entry.photos.get(i).thumbnailPath = previous.photos.get(i).thumbnailPath;
            }
            entry.updatedAt = System.currentTimeMillis();
            SharedPreferences.Editor editor = prefs.edit().putString(PREFIX + entry.id, entry.toJson().toString());
            if (accepting) editor.putInt(RECEIPT + entry.requestId, entry.id);
            if (!durable) editor.apply();
            else if (!editor.commit()) {
                // SharedPreferences updates RAM before it reports a failed disk write.
                if (accepting) {
                    SharedPreferences.Editor rollback = prefs.edit().remove(RECEIPT + entry.requestId);
                    if (old == null) rollback.remove(PREFIX + entry.id);
                    else rollback.putString(PREFIX + entry.id, old);
                    rollback.commit();
                }
                DiagnosticsStore.record(context, "history.commit", "Download history commit returned false");
                return false;
            }
            return true;
        } catch (JSONException error) {
            DiagnosticsStore.record(context, "history.save", error);
            Log.e("TikTokStream", "Could not save download details", error);
            return false;
        }
    }

    static synchronized void setThumbnail(Context context, int id, String path) {
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String saved = prefs.getString(PREFIX + id, null);
        if (saved == null) return;
        try {
            Entry entry = Entry.fromJson(saved);
            if (!entry.thumbnailPath.isEmpty()) return;
            entry.thumbnailPath = path;
            save(context, entry, true);
        } catch (JSONException error) {
            DiagnosticsStore.record(context, "history.thumbnail", error);
            Log.e("TikTokStream", "Could not save thumbnail", error);
        }
    }

    static synchronized void setPhotoThumbnail(Context context, int id, int index, String path) {
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String saved = prefs.getString(PREFIX + id, null);
        if (saved == null) return;
        try {
            Entry entry = Entry.fromJson(saved);
            if (index < 1 || index > entry.photos.size()) return;
            Entry.Photo photo = entry.photos.get(index - 1);
            if (!photo.thumbnailPath.isEmpty()) return;
            photo.thumbnailPath = path;
            save(context, entry, true);
        } catch (JSONException error) {
            DiagnosticsStore.record(context, "history.photo_thumbnail", error);
            Log.e("MediaDownloader", "Could not save photo thumbnail", error);
        }
    }

    static synchronized boolean hasThumbnail(Context context, int id) {
        String saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(PREFIX + id, null);
        if (saved == null) return false;
        try { return !Entry.fromJson(saved).thumbnailPath.isEmpty(); }
        catch (JSONException error) { return false; }
    }

    /** Called by the worker only after a Reddit card has left its community listing. */
    static List<RedditPostIndex.Row> redditPosts(Context context, RedditSelection selection, long now) {
        List<RedditPostIndex.Row> matches = new ArrayList<>();
        Map<String, ?> all = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> item : all.entrySet()) {
            if (!item.getKey().startsWith(PREFIX) || !(item.getValue() instanceof String)) continue;
            String raw = (String) item.getValue();
            if (!raw.contains("reddit.com") || !raw.contains("comments") || !raw.contains("complete")) continue;
            try {
                JSONObject data = new JSONObject(raw);
                if (!"complete".equals(data.optString("state"))) continue;
                RedditPostIndex.Row row = RedditPostIndex.Row.saved(selection, data.optString("shareUrl"),
                    data.optString("sourceUrl"), data.optString("videoId"), data.optString("postTitle"),
                    data.optString("profileName"), data.optLong("publishTimeSeconds"), now);
                if (row != null) matches.add(row);
            } catch (JSONException ignored) {
                // A damaged record cannot supply a public post identifier.
            }
        }
        return matches;
    }

    static List<Entry> list(Context context) {
        Map<String, ?> all = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getAll();
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<String, ?> item : all.entrySet()) {
            if (!item.getKey().startsWith(PREFIX) || !(item.getValue() instanceof String)) continue;
            try { entries.add(Entry.fromJson((String) item.getValue())); }
            catch (JSONException error) {
                DiagnosticsStore.record(context, "history.damaged_record", error);
                Log.w("TikTokStream", "Skipping damaged download record", error);
            }
        }
        Collections.sort(entries, (a, b) -> Long.compare(b.createdAt, a.createdAt));
        return entries;
    }

    static synchronized Entry find(Context context, int id) {
        String saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(PREFIX + id, null);
        if (saved == null) return null;
        try { return Entry.fromJson(saved); }
        catch (JSONException error) { return null; }
    }

    static synchronized void delete(Context context, int id) {
        if (!context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(PREFIX + id).commit())
            DiagnosticsStore.record(context, "history.delete", "Could not remove duplicate placeholder");
    }

    static void interruptStale(Context context) {
        VideoReplacement.cleanUp(context);
        for (Entry entry : list(context)) markInterrupted(context,entry);
    }

    static synchronized void interrupt(Context context, Entry entry) {
        // Update the worker's own entry for its final timing event. A late stop must not
        // recreate a deleted job or overwrite a different request that is already active.
        Entry saved=find(context,entry.id);
        if (saved!=null && saved.isActive() && saved.requestId.equals(entry.requestId))
            markInterrupted(context,entry);
    }

    private static void markInterrupted(Context context, Entry entry) {
        if (!entry.isActive()) return;
        if (entry.originalVideo != null) {
            VideoReplacement.interrupted(context, entry);
            return;
        }
        entry.state = "interrupted";
        entry.stage = "Interrupted";
        entry.error = "Download stopped before completion";
        entry.speedBytesPerSecond = 0;
        entry.finishedAt = System.currentTimeMillis();
        save(context, entry, true);
    }

    static synchronized void importExistingAsync(Context context) {
        Context app = context.getApplicationContext();
        if (importRunning || app.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("legacy_imported", false)) return;
        importRunning = true;
        new Thread(() -> {
            try {
                importExisting(app);
                app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("legacy_imported", true).commit();
            } catch (Exception error) {
                DiagnosticsStore.record(app, "history.import", error);
                Log.w("TikTokStream", "Could not import earlier downloads", error);
            } finally {
                synchronized (DownloadStore.class) { importRunning = false; }
            }
        }, "TikTokDownloadImport").start();
    }

    private static void importExisting(Context context) throws Exception {
        Set<String> known = new HashSet<>();
        for (Entry entry : list(context)) {
            if (!entry.savedUri.isEmpty()) known.add(entry.savedUri);
            for (Entry.Photo item : entry.photos)
                if (!item.savedUri.isEmpty()) known.add(item.savedUri);
        }
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String[] columns = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.OWNER_PACKAGE_NAME};
        try (Cursor cursor = context.getContentResolver().query(collection, columns,
            MediaStore.MediaColumns.MIME_TYPE + "=?", new String[]{"video/mp4"}, null)) {
            if (cursor == null) throw new Exception("Downloads database unavailable");
            int idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
            int dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED);
            int ownerColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.OWNER_PACKAGE_NAME);
            while (cursor.moveToNext()) {
                if (!context.getPackageName().equals(cursor.getString(ownerColumn))) continue;
                long mediaId = cursor.getLong(idColumn);
                Uri uri = ContentUris.withAppendedId(collection, mediaId);
                if (known.contains(uri.toString())) continue;
                String name = cursor.getString(nameColumn);
                if (name == null) continue;
                int jobId = -((int) (mediaId % 1_000_000_000L) + 1);
                Entry entry = new Entry(jobId);
                entry.createdAt = cursor.getLong(dateColumn) * 1000L;
                if (entry.createdAt <= 0) entry.createdAt = System.currentTimeMillis();
                entry.finishedAt = entry.createdAt;
                entry.state = "complete";
                entry.stage = "Complete";
                entry.fileName = name;
                entry.savedUri = uri.toString();
                entry.downloadedBytes = cursor.getLong(sizeColumn);
                entry.totalBytes = entry.downloadedBytes;
                parseName(entry, name);
                try {
                    MediaMux.Tracks tracks = MediaMux.inspectMuxed(context, uri);
                    entry.width = tracks.width;
                    entry.height = tracks.height;
                    entry.videoMime = tracks.videoMime;
                    entry.audioMime = tracks.audioMime;
                    entry.durationMs = tracks.durationMs;
                } catch (Exception error) {
                    Log.d("TikTokStream", "Could not inspect earlier video " + name, error);
                }
                save(context, entry, true);
                DownloadThumbnail.fromUri(context, jobId, uri);
                known.add(uri.toString());
            }
        }
    }

    private static void parseName(Entry entry, String name) {
        Matcher current = CURRENT_NAME.matcher(name);
        if (current.find()) {
            entry.profileName = current.group(1);
            entry.accountId = current.group(2);
            entry.videoId = current.group(3);
            return;
        }
        Matcher prior = PRIOR_NAME.matcher(name);
        if (prior.find()) {
            entry.accountId = prior.group(1);
            entry.videoId = prior.group(2);
            return;
        }
        Matcher old = OLD_NAME.matcher(name);
        if (old.find()) {
            entry.accountId = old.group(1);
            entry.videoId = old.group(2);
        }
    }
}
