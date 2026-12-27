package com.codex.mediadownloader;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.Process;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;

/** Exercise the device's real AtomicFile behavior. Only runs in this offline test package. */
public final class MigrationProbe extends Instrumentation {
    private static final String SOURCE = "org.example.legacyviewer";
    private String phase;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        phase = args.getString("phase", "check");
        start();
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static JSONObject definition(int rev) throws Exception {
        return new JSONObject("{\"schema\":1,\"profileId\":\"media." + SOURCE + "\",\"name\":\"Legacy\"," +
            "\"package\":\"" + SOURCE + "\",\"revision\":" + rev + ",\"minVersion\":0,\"maxVersion\":0," +
            "\"capabilities\":[\"ACCESSIBLE_CONTROLS\",\"COPY_LINK\",\"READ_GRANT\"],\"screens\":[" +
            "{\"screen\":\"VIEWER\",\"layout\":\"FIXED_VIEWER\",\"route\":\"SHARE_COPY\",\"media\":\"\"," +
            "\"mediaType\":\"PHOTO\",\"resolver\":\"SHARED_IMAGE\",\"payload\":\"GRANTED_IMAGE\"," +
            "\"validation\":\"CURRENT_ITEM\",\"recovery\":\"LIVE_OR_REPAIR\",\"container\":\"\"," +
            "\"controls\":[{\"role\":\"SHARE\",\"resource\":\"\",\"parent\":\"\",\"method\":\"STATIC\"," +
            "\"fallback\":\"DYNAMIC\",\"expect\":\"COPY\"},{\"role\":\"COPY\",\"resource\":\"\",\"parent\":\"\"," +
            "\"method\":\"DYNAMIC\",\"fallback\":\"DYNAMIC\",\"expect\":\"PAYLOAD\"}]}]}");
    }
    private static void write(AtomicFile file, byte[] data) throws Exception {
        FileOutputStream out = file.startWrite();
        out.write(data);
        file.finishWrite(out);
    }
    private void interrupt(AtomicFile file) throws Exception {
        FileOutputStream out = file.startWrite();
        out.write(123);
        out.getFD().sync();
        Bundle status = new Bundle();
        status.putString("boundary", "profile_migration");
        sendStatus(1, status);
        Process.killProcess(Process.myPid());
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context ctx = getTargetContext();
            require("com.codex.postcheck".equals(ctx.getPackageName()), "Offline test only");
            AtomicFile record = new AtomicFile(new File(ctx.getNoBackupFilesDir(),
                "source-profiles-v1/" + SOURCE + ".json"));
            AtomicFile backup = new AtomicFile(new File(record.getBaseFile().getPath() + ".v1"));
            JSONObject slot = new JSONObject().put("active", definition(3)).put("candidate", definition(4))
                .put("previous", definition(1)).put("device", "old-phone").put("sourceVersion", 5)
                .put("verified", 1009);
            String before = new JSONObject().put("store", 1).put("app", SOURCE).put("enabled", false)
                .put("screens", new JSONObject().put("VIEWER", slot)).toString();
            if ("prepare".equals(phase)) {
                new ProfileStorage(ctx).delete(SOURCE);
                write(record, before.getBytes(StandardCharsets.UTF_8));
                interrupt(record);
                return;
            }
            ProfileStorage store = new ProfileStorage(ctx);
            require(store.contains(SOURCE) && store.reads() == 0, "Index loaded eagerly");
            ProfileHistory history = store.get(SOURCE);
            require(!history.enabled && store.reads() == 1 && history.screens.size() == 1, "Record");
            ProfileHistory.Slot row = history.screens.get("VIEWER");
            require(row.active.revision == 3 && row.previous.revision == 1 && row.candidate.revision == 4 &&
                row.active.flow().kind == Kind.PHOTO && "old-phone".equals(row.device) &&
                row.sourceVersion == 5 && row.verifiedAt == 1009, "Slot");
            require(before.equals(new String(backup.readFully(), StandardCharsets.UTF_8)), "Backup");
            require(new JSONObject(new String(record.readFully(), StandardCharsets.UTF_8)).getInt("store") == 2,
                "Upgrade");
            if ("committed".equals(phase)) {
                interrupt(record);
                return;
            }
            store.delete(SOURCE);
            require(!backup.getBaseFile().exists() && !new ProfileStorage(ctx).contains(SOURCE), "Removal");
            result.putString("result", "passed upgrade, two interruptions, rollback, exact backup and removal");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("error", android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
