package com.codex.mediadownloader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

/** Continue a partial photo list only in the selected album or the post's
 * explicit media set. The profile's default gallery is never a fallback. */
final class FacebookAlbum {
    interface Viewer {
        FacebookPage read(FacebookLinks.Link photo, String set) throws Exception;
    }

    private final String token, current;
    private String previous, next;
    private boolean owned, inconsistent;

    FacebookAlbum(String token, String current) {
        this.token = token;
        this.current = current;
    }

    static boolean navigationScript(String body) {
        return body.contains("\"prevMediaBeforeNodeId\"") || body.contains("\"nextMediaAfterNodeId\"");
    }

    void observe(JSONObject object) {
        JSONObject photo = object.optJSONObject("currMedia");
        JSONObject set = object.optJSONObject("mediaset");
        if (token.startsWith("a.")) {
            if (photo == null || set == null || !current.equals(FacebookPage.value(photo, "id"))) return;
            if (!"Album".equals(FacebookPage.value(set, "__isMediaSet", "__typename")) ||
                !token.equals("a." + FacebookPage.value(set, "id"))) {
                inconsistent = true;
                return;
            }
            owned = true;
            previous = albumNeighbour(set, "prevMedia", previous);
            next = albumNeighbour(set, "nextMedia", next);
            return;
        }
        if (photo != null && set != null && current.equals(FacebookPage.value(photo, "id"))) {
            JSONObject parent = photo.optJSONObject("container_story");
            String id = FacebookPage.value(set, "id");
            if (id.length() > 120 || !("pcb." + FacebookPage.value(parent, "post_id")).equals(token)) {
                inconsistent = true;
                return;
            }
            try {
                String decoded = new String(Base64.getDecoder().decode(id), StandardCharsets.UTF_8);
                if (("mediaset:" + token).equals(decoded)) owned = true;
                else inconsistent = true;
            } catch (IllegalArgumentException ignored) { inconsistent = true; }
        }
        if (!"MediaContainerMediaSet".equals(object.optString("__isMediaSet"))) return;
        previous = adjacent(object, "prevMediaBeforeNodeId", previous);
        next = adjacent(object, "nextMediaAfterNodeId", next);
    }

    private String albumNeighbour(JSONObject set, String key, String prior) {
        JSONObject side = set.optJSONObject(key);
        JSONArray rows = side == null ? null : side.optJSONArray("edges");
        if (rows == null || rows.length() > 1) { inconsistent = true; return prior; }
        if (rows.length() == 0) {
            if (prior != null && !prior.isEmpty()) inconsistent = true;
            return "";
        }
        JSONObject row = rows.optJSONObject(0);
        if (row == null || row.isNull("node")) { inconsistent = true; return prior; }
        return adjacent(row, "node", prior);
    }

    private String adjacent(JSONObject object, String key, String prior) {
        if (!object.has(key)) return prior;
        JSONObject media = object.optJSONObject(key);
        String id = FacebookPage.value(media, "id");
        if (!object.isNull(key) && (media == null || !"Photo".equals(media.optString("__typename")) ||
                !id.matches("[1-9][0-9]{4,24}")) ||
                prior != null && !prior.equals(id)) inconsistent = true;
        return id;
    }

    /** Return the prefix length still needing its ordinary detail lookup. The
     * navigation documents double as the photo lookups for the remaining rows. */
    static int complete(FacebookPage page, Viewer viewer) throws Exception {
        if (!page.needsContinuation()) return page.items.size();
        int prefix = page.items.size() - 1;
        String set = page.postSet();
        for (int i = prefix; i < 100 && (page.openEnded() || i < page.expectedSize()); i++) {
            FacebookMedia item = page.items.get(i);
            if (item.video || !item.id.matches("[1-9][0-9]{4,24}")) throw incomplete();
            FacebookLinks.Link photo = FacebookLinks.parse(FacebookLinks.ROOT + "/photo/?fbid=" + item.id);
            FacebookPage detail = viewer.read(photo, set);
            FacebookAlbum nav = detail.navigation;
            if (nav == null || !nav.owned || nav.inconsistent || !nav.current.equals(item.id) ||
                !nav.token.equals(set) || detail.items.size() != 1 || !detail.complete() ||
                !item.id.equals(detail.items.get(0).id) || i > 0 &&
                !page.items.get(i - 1).id.equals(nav.previous)) throw incomplete();
            item.merge(detail.items.get(0));
            boolean end = nav.next != null && (nav.next.isEmpty() || nav.next.equals(page.items.get(0).id));
            if (page.openEnded() && end && i + 1 >= page.expectedSize()) {
                // Without a count only an explicit end or wrap confirms completeness.
                page.finishSet();
                break;
            }
            if (!page.openEnded() && i + 1 == page.expectedSize()) {
                if (nav.next != null && !end) throw incomplete();
                break;
            }
            if (nav.next == null || end || i >= 99) throw incomplete();
            for (FacebookMedia existing : page.items) if (existing.id.equals(nav.next)) throw incomplete();
            page.items.add(new FacebookMedia(nav.next, false));
        }
        return prefix;
    }

    private static IOException incomplete() {
        return new IOException("Facebook did not confirm every photo in this post's album");
    }
}
