package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class KwaiResolver {
    private KwaiResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        PublicRequest.Page page = client.page(item);
        return parse(page.item, page.text);
    }

    static Result parse(PublicLink item, String html) throws IOException {
        String canonical = PublicData.canonical(html);
        if (!canonical.isEmpty()) {
            PublicLink named = PublicLink.parse(canonical);
            if (named == null || !item.key().equals(named.key()))
                throw new IOException("Kwai returned a different video");
            item = named;
        }
        JSONObject row = KwaiData.selected(html, item.id);
        if (row == null) throw new IOException("Kwai did not return the selected public video");
        if (row.optBoolean("private") || row.optBoolean("isPrivate") || row.optBoolean("is_live"))
            throw new IOException("This Kwai item is not a public recording");
        PublicPost post = new PublicPost(item);
        String handle = PublicData.text(row, "kwai_id", "user_name", "userName");
        if (!handle.isEmpty()) post.profile = handle;
        post.account = PublicData.text(row, "user_id_str", "userIdStr", "user_id");
        post.caption = PublicData.text(row, "caption", "description");
        post.published = PublicData.time(PublicData.text(row, "timestamp", "createTime"));
        JSONArray covers = PublicData.list(row, "cover_first_frame_urls", "cover_thumbnail_urls");
        if (covers != null) post.cover = PublicData.text(covers.optJSONObject(0), "url");

        List<Candidate> options = new ArrayList<>();
        JSONObject manifest = row.optJSONObject("transcode_manifest_info");
        JSONArray sets = PublicData.list(manifest, "adaptationSet", "adaptationSets");
        for (int i = 0; sets != null && i < Math.min(16, sets.length()); i++) {
            JSONArray versions = PublicData.list(sets.optJSONObject(i), "representation", "representations");
            for (int n = 0; versions != null && n < Math.min(48, versions.length()); n++) {
                JSONObject v = versions.optJSONObject(n);
                if (v == null || v.has("drm") || v.has("licenseUrl")) continue;
                int w = v.optInt("width"), h = v.optInt("height");
                int rate = Math.min(1000000, Math.max(0, v.optInt("avgBitrate"))) * 1000;
                post.addVideo(options, PublicData.text(v, "url"), w, h, rate, false);
                JSONArray backups = v.optJSONArray("backupUrl");
                for (int j = 0; backups != null && j < Math.min(2, backups.length()); j++)
                    post.addVideo(options, backups.optString(j), w, h, rate, false);
            }
        }
        JSONObject dimensions = row.optJSONObject("ext_params");
        int w = dimensions == null ? 0 : dimensions.optInt("w");
        int h = dimensions == null ? 0 : dimensions.optInt("h");
        JSONArray originals = PublicData.list(row, "main_mv_urls", "mainMvUrls");
        for (int i = 0; originals != null && i < Math.min(4, originals.length()); i++)
            post.addVideo(options, PublicData.text(originals.optJSONObject(i), "url"), w, h, 0, false);
        post.video(item.id, options);
        return post.finish(1);
    }
}
