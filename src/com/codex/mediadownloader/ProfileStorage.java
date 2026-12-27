package com.codex.mediadownloader;

import android.content.Context;
import android.util.AtomicFile;
import android.util.LruCache;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONException;

/** The directory is the package index. AtomicFile commits the definition and
 * its rollback state as one unit. No second index write can get out of sync. */
final class ProfileStorage {
    private static final int RECORD_LIMIT = 512 * 1024;
    private final File directory;
    private final Set<String> names = new HashSet<>();
    private final LruCache<String, ProfileHistory> cache = new LruCache<>(12);
    private final java.util.Map<String, Boolean> flags = new java.util.HashMap<>();
    private int reads;

    ProfileStorage(Context context) {
        directory = new File(context.getNoBackupFilesDir(), "source-profiles-v1");
        String[] files = directory.list();
        if (files != null) for (String file : files) {
            if (file.endsWith(".bak")) file = file.substring(0, file.length() - 4);
            if (!file.endsWith(".json")) continue;
            String pkg = file.substring(0, file.length() - 5);
            if (ApplicationProfile.packageName(pkg)) names.add(pkg);
        }
    }
    private AtomicFile file(String pkg) {
        if (!ApplicationProfile.packageName(pkg)) throw new IllegalArgumentException("Invalid app");
        return new AtomicFile(new File(directory, pkg + ".json"));
    }
    private AtomicFile legacy(String pkg) {
        return new AtomicFile(new File(file(pkg).getBaseFile().getPath() + ".v1"));
    }
    boolean contains(String pkg) { return names.contains(pkg); }
    Set<String> packages() { return new HashSet<>(names); }
    int reads() { return reads; }

    // Detection's picker needs only the enabled bit. It must never deserialize
    // all workflows or reconcile unrelated pending jobs just to draw one list.
    boolean enabled(String pkg) {
        if (!contains(pkg)) return false;
        if (flags.containsKey(pkg)) return flags.get(pkg);
        try (android.util.JsonReader reader = new android.util.JsonReader(
            new java.io.InputStreamReader(file(pkg).openRead(), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                if ("enabled".equals(reader.nextName())) {
                    boolean value = reader.nextBoolean();
                    flags.put(pkg, value);
                    return value;
                }
                reader.skipValue();
            }
        } catch (IOException | RuntimeException invalid) { return false; }
        return false;
    }

    ProfileHistory get(String pkg) throws IOException, JSONException {
        ProfileHistory found = cache.get(pkg);
        if (found != null) return found;
        if (!contains(pkg)) return new ProfileHistory(pkg);
        AtomicFile file = file(pkg);
        reads++;
        if (file.getBaseFile().length() > RECORD_LIMIT) throw new IOException("Invalid profile size");
        String text = new String(file.readFully(), StandardCharsets.UTF_8);
        if (text.isEmpty()) throw new IOException("Incomplete application profile");
        ProfileHistory result = ProfileHistory.load(pkg, text);
        if (new org.json.JSONObject(text).optInt("store") == 1) {
            // The old document remains authoritative through both atomic writes.
            // A restart between them reads v1 again and repeats the conversion.
            AtomicFile backup = legacy(pkg);
            if (!backup.getBaseFile().exists()) write(backup, text);
            else if (!text.equals(new String(backup.readFully(), StandardCharsets.UTF_8)))
                throw new IOException("Conflicting profile backup");
            save(result);
            return cache.get(pkg);
        }
        cache.put(pkg, result);
        flags.put(pkg, result.enabled);
        return result;
    }

    ProfileHistory edit(String pkg) throws IOException, JSONException {
        // Mutate an isolated copy. A failed write cannot change the active cache.
        return ProfileHistory.load(pkg, get(pkg).encode());
    }
    void save(ProfileHistory record) throws IOException, JSONException {
        String text = record.encode();
        ProfileHistory verified = ProfileHistory.load(record.app, text);
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Profile storage unavailable");
        try {
            write(file(record.app), text);
        } catch (IOException | RuntimeException failure) {
            cache.remove(record.app);
            throw failure;
        }
        flags.put(record.app, record.enabled);
        names.add(record.app);
        cache.put(record.app, verified);
    }
    private static void write(AtomicFile target, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > RECORD_LIMIT) throw new IOException("Profile history is full");
        FileOutputStream stream = target.startWrite();
        try {
            stream.write(bytes);
            target.finishWrite(stream);
        } catch (IOException | RuntimeException failure) {
            target.failWrite(stream);
            throw failure;
        }
        if (!text.equals(new String(target.readFully(), StandardCharsets.UTF_8)))
            throw new IOException("Could not verify the saved profile");
    }
    void delete(String app) throws IOException {
        AtomicFile target = file(app);
        target.delete();
        legacy(app).delete();
        if (target.getBaseFile().exists()) throw new IOException("Could not remove integration");
        cache.remove(app);
        names.remove(app);
        flags.remove(app);
    }
}
