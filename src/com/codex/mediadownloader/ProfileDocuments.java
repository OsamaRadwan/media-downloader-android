package com.codex.mediadownloader;

import android.content.ContentResolver;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Read a single user-selected document. Never keep a grant or read a filesystem path. */
final class ProfileDocuments {
    private ProfileDocuments() { }
    private static void check(Uri uri) throws IOException {
        if (uri == null || !"content".equals(uri.getScheme())) throw new IOException("Choose a document");
    }
    static String read(ContentResolver resolver, Uri uri) throws IOException {
        check(uri);
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IOException("Could not open document");
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = input.read(buffer)) != -1;) {
                if (data.size() + n > ProfileJson.MAX_BYTES) throw new IOException("Profile exceeds 64 KB");
                data.write(buffer, 0, n);
            }
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data.toByteArray())).toString();
        }
    }
    static void write(ContentResolver resolver, Uri uri, String json) throws IOException {
        check(uri);
        try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Cannot write document");
            output.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }
    static String problem(Exception error) {
        String text = error.getMessage();
        if (text == null) return "The profile could not be read. Check the document and try again.";
        switch (text) {
            case ApplicationProfile.MISSING_RESOLVER:
                return "Media resolver required. This profile needs an extractor that isn’t installed.";
            case ApplicationProfile.UNSUPPORTED: case "Unsupported engine capability":
            case "Invalid workflow transition":
                return "Unsupported workflow. This profile needs a different sharing operation.";
            case ProfileSchema.INCOMPLETE: case ProfileSchema.CONFLICT:
            case "Invalid workflow ID": case "Invalid application identity": case "Invalid version range":
            case "Invalid selector": case "Too many workflows": return text + ".";
            case "Application ownership conflict":
                return "This profile conflicts with a built-in app.";
            case "This revision is already installed or under test":
            case "Profile exceeds 64 KB": case "Choose an installed application":
            case "Unsupported profile version": case "Incompatible application version":
            case "Complete a test before exporting": case "No compatible previous setup":
            case "Enable this application first": case "Finish the current test first":
            case "Another verification is active":
                return text + ".";
            default: return error instanceof org.json.JSONException ? "Invalid profile. Choose a valid JSON file." :
                "We couldn’t complete that step. Check app access and try again.";
        }
    }
}
