package com.codex.mediadownloader;

import java.util.Collections;
import java.util.EnumMap;
import org.json.JSONException;
import org.json.JSONObject;
import static com.codex.mediadownloader.ApplicationProfile.*;
import static com.codex.mediadownloader.ControlRequest.Step;

public final class ApplicationProfileTest {
    static final String SOURCE = "org.example.camera";
    static ApplicationProfile profile(String app, int revision, Screen screen) {
        ApplicationProfile base = draft(app, "Camera", revision, screen, Kind.PHOTO, ControlRoute.SHARE_COPY);
        EnumMap<Step, Selector> selectors = new EnumMap<>(Step.class);
        selectors.put(Step.SHARE, new Selector(app + ":id/share", app + ":id/toolbar"));
        return base.only(base.flow().observed(ControlRoute.SHARE_COPY, MediaLinks.Resolver.SHARED_IMAGE,
            Kind.PHOTO, app + ":id/photo", "", selectors));
    }
    static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
    private static void rejects(String input, String category) throws Exception {
        try {
            ApplicationProfile.parse(input);
            throw new AssertionError("Accepted invalid configuration " + category);
        } catch (JSONException expected) {
            if (!category.isEmpty()) check(expected.getMessage().equals(category), expected.getMessage());
        }
    }
    public static void main(String[] args) throws Exception {
        String good = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
            "tests/fixtures/PrismGallery/meadow-v1.json")), java.nio.charset.StandardCharsets.UTF_8);
        good = new JSONObject(good.replace("org.meadow.frames", SOURCE)
            .replace("Meadow Frames", "Camera")).toString();
        ApplicationProfile parsed = ApplicationProfile.parse(good);
        check(parsed.revision == 1 && parsed.flow().route == ControlRoute.SHARE_COPY &&
            parsed.flow().resolver == MediaLinks.Resolver.SHARED_IMAGE, "portable");
        check(!good.contains("coordinate") && !good.contains("request") &&
            !good.contains("image:") && !good.contains("stats"), "portable fields");
        rejects("{bad", "");
        rejects("/*comment*/" + good, "");
        rejects(good.replace("\"revision\":1", "\"revision\":2,\"revision\":1"), "");
        rejects(good.replace("\"revision\":1", "\"revision\":\"2\""), "");
        rejects(good.replace("\"revision\":1", "\"revision\":2.1"), "");
        rejects(good.replace("\"schema\":1", "\"schema\":44"), "Unsupported profile version");
        rejects(good.replace("\"SHARED_IMAGE\"", "\"OUTSIDE\""), MISSING_RESOLVER);
        rejects(good.replace("SHARE_COPY", "RUN_SCRIPT"), UNSUPPORTED);
        rejects(good.replace("READ_GRANT", "SCREENSHOT"), "");
        rejects(good.replace("PAYLOAD", "SHARE"), "");
        rejects(good.replace("CURRENT_ITEM", "ANYTHING"), "");
        rejects(good.replace("SHARE_COPY", "SHARE_RECEIVE"), "");
        rejects(good.replace("org.example.camera:id", "other.app:id"), "");
        rejects(good.replace("Camera", "https://private.example/"), "");
        rejects(good.replace("FIXED_VIEWER", "EXECUTE"), "");
        rejects(good.replace("VIEWER", "FEED"), "");
        rejects(new JSONObject(good).put("script", "external").toString(), "");
        rejects(new String(new char[65537]).replace('\0', 'x'), "");
        rejects("[[[[[[[[[[[[[[[[]]]]]]]]]]]]]]]]", "");
        JSONObject doubled = new JSONObject(good);
        doubled.getJSONArray("screens").put(doubled.getJSONArray("screens").get(0));
        rejects(doubled.toString(), "");
        check(!packageName("../bad") && !resource(SOURCE, "https://invalid"), "path guards");
        System.out.println("ApplicationProfileTest passed");
    }
}
