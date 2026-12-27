package com.codex.mediadownloader;

import java.io.IOException;
import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;

/** Prepare the exact browser record for the existing Threads decoder. */
final class BrowserThreads {
    private final BrowserPost page;
    private int remaining = 30000;
    private JSONObject selected;

    private BrowserThreads(BrowserPost page) { this.page = page; }

    static StreamResolver.Result read(BrowserPost page, String data) throws Exception {
        BrowserSchema.guardDepth(data);
        BrowserThreads input = new BrowserThreads(page);
        input.find(PublicData.object(data), 0);
        JSONObject record = input.selected;
        if (record == null) return null;
        JSONArray rows = record.optJSONArray("carousel_media");
        if (rows != null && rows.length() > 100) throw BrowserPost.invalid();
        if (rows == null) input.originalFirst(record);
        else for (int i = 0; i < rows.length(); i++) input.originalFirst(rows.optJSONObject(i));

        // Preserve the normal decoder's post, owner, privacy, item-count, ID and stream checks.
        String json = record.toString().replace("</", "<\\/");
        return ThreadsMedia.read(page.link, "<script type=\"application/json\">" + json + "</script>");
    }

    private void find(Object value, int depth) throws IOException {
        if (--remaining < 0 || depth > 48) throw BrowserPost.invalid();
        if (value instanceof JSONObject) {
            JSONObject row = (JSONObject) value;
            if (page.id.equals(row.optString("code")) && row.has("media_type")) {
                if (selected != null) throw BrowserPost.invalid();
                selected = row;
                return;
            }
            Iterator<String> keys = row.keys();
            while (keys.hasNext()) find(row.opt(keys.next()), depth + 1);
        } else if (value instanceof JSONArray) {
            JSONArray rows = (JSONArray) value;
            for (int i = 0; i < rows.length(); ++i) find(rows.opt(i), depth + 1);
        }
    }

    private void originalFirst(JSONObject row) throws Exception {
        if (row == null || row.optInt("media_type") != 1 ||
            row.optInt("original_width") > 0 && row.optInt("original_height") > 0) return;
        JSONArray options = PublicData.list(row.optJSONObject("image_versions2"), "candidates");
        if (options == null) return;
        // With no declared size, the first picture establishes the aspect in ThreadsMedia.
        // A cropped preview can precede the original. Put the largest valid rendition first.
        long best = 0;
        int index = -1;
        for (int i = 0; i < Math.min(options.length(), 48); ++i) {
            JSONObject option = options.optJSONObject(i);
            if (option == null || !page.permits(PublicData.text(option, "url"), false)) continue;
            int w = BrowserMedia.dimension(PublicData.text(option, "width"));
            int h = BrowserMedia.dimension(PublicData.text(option, "height"));
            long pixels = (long) w * h;
            if (pixels > best) { index = i; best = pixels; }
        }
        if (index < 0) throw BrowserPost.invalid();
        if (index > 0) {
            Object first = options.get(0);
            options.put(0, options.get(index));
            options.put(index, first);
        }
    }
}
