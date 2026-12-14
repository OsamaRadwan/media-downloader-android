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
    private final File directory;
    private final Set<String> names = new HashSet<>();
    private final LruCache<String, ProfileHistory> cache = new LruCache<>(12);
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
    boolean contains(String pkg) { return names.contains(pkg); }
    Set<String> packages() { return new HashSet<>(names); }
    int reads() { return reads; }

    ProfileHistory get(String pkg) throws IOException, JSONException {
        ProfileHistory found = cache.get(pkg);
        if (found != null) return found;
        if (!contains(pkg)) return new ProfileHistory(pkg);
        AtomicFile file = file(pkg);
        reads++;
        if (file.getBaseFile().length() > 512 * 1024) throw new IOException("Invalid profile size");
        String text = new String(file.readFully(), StandardCharsets.UTF_8);
        if (text.isEmpty()) throw new IOException("Incomplete application profile");
        ProfileHistory result = ProfileHistory.load(pkg, text);
        cache.put(pkg, result);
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
        AtomicFile target = file(record.app);
        FileOutputStream stream = target.startWrite();
        try {
            stream.write(text.getBytes(StandardCharsets.UTF_8));
            target.finishWrite(stream);
        } catch (IOException | RuntimeException failure) {
            target.failWrite(stream);
            throw failure;
        }
        if (!text.equals(new String(target.readFully(), StandardCharsets.UTF_8))) {
            cache.remove(record.app);
            throw new IOException("Could not verify the saved profile");
        }
        names.add(record.app);
        cache.put(record.app, verified);
    }
    void delete(String app) throws IOException {
        AtomicFile target = file(app);
        target.delete();
        if (target.getBaseFile().exists()) throw new IOException("Could not remove integration");
        cache.remove(app);
        names.remove(app);
    }
}
