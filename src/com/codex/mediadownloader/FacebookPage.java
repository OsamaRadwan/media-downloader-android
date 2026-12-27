package com.codex.mediadownloader;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** The selected document and the ordered media owned by its exact primary item. */
final class FacebookPage {
    final FacebookLinks.Link link;
    final List<FacebookMedia> items = new ArrayList<>();
    String profile = "", account = "", caption = "", title = "", cover = "";
    long date;
    private int nodes;
    private int detailNodes;
    private final Map<String, FacebookMedia> members = new HashMap<>();
    private int declared, statedCount;
    private boolean openEnded;
    private String setToken = "", pendingOriginalSet = "";
    private final FacebookOriginal publisher = new FacebookOriginal();
    private int matchedParents, linkedParents, attachmentGroups;
    FacebookAlbum navigation;
    private String conflict;

    FacebookPage(FacebookLinks.Link link) {
        this.link = link;
        if (link.owner.matches("[0-9]+")) account = link.owner;
        else profile = link.owner;
        if (link.kind == FacebookLinks.Kind.VIDEO || link.kind == FacebookLinks.Kind.PHOTO)
            items.add(new FacebookMedia(link.id, link.kind == FacebookLinks.Kind.VIDEO));
    }

    static FacebookPage parse(String html, FacebookLinks.Link requested) throws Exception {
        return parse(html, requested, "");
    }

    static FacebookPage parse(String html, FacebookLinks.Link requested, String set) throws Exception {
        if (html == null || html.length() > FacebookResolver.MAX_CHARS)
            throw new IOException("Facebook public response is too large");
        Map<String, String> head = PublicData.head(html);
        FacebookLinks.Link canonical = FacebookHtml.canonical(head);
        FacebookLinks.Link selected = requested;
        if (requested.kind == FacebookLinks.Kind.SHORT) {
            FacebookLinks.Link alias = FacebookLinks.parse(head.get("canonical"));
            if (canonical == null || alias != null && alias.kind == FacebookLinks.Kind.SHORT &&
                !requested.id.equals(alias.id))
                throw new IOException("Facebook did not identify this shared post");
            selected = FacebookResolver.redirect(requested, canonical.url);
        } else if (canonical != null && (!FacebookLinks.sameOwner(requested, canonical) ||
            (requested.kind == FacebookLinks.Kind.STORY) != (canonical.kind == FacebookLinks.Kind.STORY))) {
            throw new IOException("Facebook returned a different item");
        } else if (canonical != null && !requested.id.equals(canonical.id)) {
            // Facebook assigns multiple opaque permalink tokens to a post. Only the
            // document's canonical POST can translate such a token to its numeric ID.
            if (requested.kind == FacebookLinks.Kind.POST && requested.id.startsWith("pfbid") &&
                canonical.kind == FacebookLinks.Kind.POST && canonical.id.matches("[0-9]+")) selected = canonical;
            else throw new IOException("Facebook returned a different item");
        }
        FacebookPage page = new FacebookPage(selected);
        if (!set.isEmpty()) page.navigation = new FacebookAlbum(set, selected.id);
        if (canonical != null && canonical.id.equals(selected.id) &&
            !canonical.owner.isEmpty() && !canonical.owner.matches("[0-9]+")) page.profile = canonical.owner;
        FacebookHtml.inspect(html, page);
        FacebookLinks.Link og = FacebookLinks.parse(head.get("og:url"));
        if (canonical != null && canonical.id.equals(selected.id) &&
            (og == null || selected.id.equals(og.id) && FacebookLinks.sameOwner(selected, og)))
            FacebookHtml.enrich(page, head);
        if (page.link.kind == FacebookLinks.Kind.STORY && page.items.size() > 1)
            throw new IOException("Facebook did not identify a single Story tab");
        if ("album_limit".equals(page.conflict))
            throw new IOException("This Facebook album exceeds the 100-item limit");
        if (page.conflict != null)
            throw new IOException("Facebook returned conflicting album identities",
                new IOException("Facebook album " + page.conflict + " " + page.resolutionSummary()));
        for (FacebookMedia item : page.items)
            if (item.isLive()) throw new IOException("Facebook live streams are still in progress");
        if ((page.openEnded || page.declared > page.items.size()) && !page.needsContinuation())
            throw new IOException("Facebook exposed only " + page.items.size() + " of " +
                page.declared + " album items");
        return page;
    }

    static String value(JSONObject object, String... fields) {
        if (object != null) for (String f : fields) {
            Object raw = object.opt(f);
            if (raw instanceof Number || raw instanceof String) {
                String text = raw.toString().trim();
                if (!text.isEmpty() && !"null".equalsIgnoreCase(text)) return text;
            }
        }
        return "";
    }

    private static JSONObject child(JSONObject node, String... names) {
        for (String name : names) {
            if (node == null) return null;
            node = node.optJSONObject(name);
        }
        return node;
    }

    boolean grouped() {
        return link.kind == FacebookLinks.Kind.POST || link.kind == FacebookLinks.Kind.ALBUM ||
            link.kind == FacebookLinks.Kind.STORY;
    }

    void inspect(Object node) {
        visit(node, 0, false);
        if (!grouped() || items.isEmpty() || conflict != null) return;
        for (FacebookMedia item : items) members.put(item.id, item);
        // A single response can contain both the parent and separate media records.
        inspectDetails(node);
    }

    boolean referencesMember(String body) {
        if (conflict != null || detailNodes >= 38500) return false;
        for (String id : members.keySet()) if (body.contains(id)) return true;
        return false;
    }

    void inspectDetails(Object node) { visit(node, 0, true); }

    /** Only join standalone, typed records to existing members. Never descend
     * through another post or tab, or let a detail define order or metadata. */
    private boolean detailRecord(JSONObject obj) {
        if (obj.has("post_id") || obj.has("story_id") || obj.has("story_card_id") ||
            obj.has("story_fbid") || obj.has("album_id") || obj.has("attachments")) return true;
        String id = value(obj, "id", "video_id", "photo_id");
        if (id.isEmpty()) return false;
        FacebookMedia member = members.get(id);
        if (member == null) return true;
        String type = value(obj, "__typename", "type", "media_type");
        String explicit = value(obj, member.video ? "video_id" : "photo_id");
        boolean typed = member.video ? "Video".equalsIgnoreCase(type)
            : "Photo".equalsIgnoreCase(type) || "Image".equalsIgnoreCase(type);
        if ((typed || type.isEmpty() && explicit.equals(id)) && (explicit.isEmpty() || explicit.equals(id)) &&
            value(obj, member.video ? "photo_id" : "video_id").isEmpty()) member.read(obj);
        return true;
    }

    private void visit(Object node, int depth, boolean details) {
        if (depth > 38 || (details ? ++detailNodes : ++nodes) > 38500 || conflict != null) return;
        if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length() && i < 600 && (details ? detailNodes : nodes) < 38500; i++)
                visit(arr.opt(i), depth + 1, details);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject obj = (JSONObject) node;
        if (details) {
            if (detailRecord(obj)) return;
        } else primary(obj);
        for (Iterator<String> it = obj.keys(); it.hasNext() && (details ? detailNodes : nodes) < 38500;) {
            String key = it.next();
            String name = key.toLowerCase(Locale.ROOT);
            if (name.contains("feedback") || name.contains("comment") || name.contains("related") ||
                name.contains("suggest") || name.contains("recommend") || name.contains("advert") ||
                name.contains("tracking") || name.contains("default_mediaset") ||
                name.contains("nextmedia") || name.contains("prevmedia") ||
                name.contains("prefetch_uris") || name.equals("extensions")) continue;
            Object next = obj.opt(key);
            if (next instanceof JSONObject || next instanceof JSONArray) visit(next, depth + 1, details);
        }
    }

    private void primary(JSONObject obj) {
        if (navigation != null) navigation.observe(obj);
        String id = value(obj, "id");
        String type = value(obj, "__typename", "type");
        boolean video = link.kind == FacebookLinks.Kind.VIDEO;
        boolean photo = link.kind == FacebookLinks.Kind.PHOTO;
        if (video || photo) {
            String explicit = value(obj, video ? "video_id" : "photo_id");
            if ((explicit.isEmpty() ? id : explicit).equals(link.id) &&
                !(video ? "Photo" : "Video").equalsIgnoreCase(type)) {
                FacebookMedia current = items.get(0);
                current.read(obj);
                if (!current.isLive()) {
                    metadata(obj);
                    metadata(obj.optJSONObject("creation_story"));
                }
            }
        } else if (matches(obj)) {
            matchedParents++;
            metadata(obj);
            collect(obj, link.id);
            if (link.kind == FacebookLinks.Kind.POST) {
                shared(obj.optJSONObject("attached_story"));
                shared(obj.optJSONObject("shared_story"));
                shared(obj.optJSONObject("reshared_story"));
            }
        }
    }

    /** Follow one explicitly embedded post only. The outer post owns the result,
     * while the publisher of the photos owns their continuation token. */
    private void shared(JSONObject original) {
        if (original == null) return;
        linkedParents++;
        JSONObject story = child(original, "comet_sections", "content", "story");
        boolean outer = publisher.include(original);
        if (publisher.conflict()) { reject("multiple_originals"); return; }
        boolean nested = publisher.include(story);
        if (publisher.conflict()) { reject("nested_original"); return; }
        if (publisher.number().equals(link.id)) { reject("recursive_original"); return; }
        if (!pendingOriginalSet.isEmpty() && !publisher.number().isEmpty()) {
            recordSet(publisher.number(), pendingOriginalSet);
            pendingOriginalSet = "";
        }
        if (outer) collect(original, publisher.number());
        if (nested) collect(story, publisher.number());
    }

    private void reject(String reason) {
        if (conflict == null) conflict = reason;
    }

    String resolutionSummary() {
        return "kind=" + link.kind + " matches=" + matchedParents + " attached=" + linkedParents +
            " original=" + publisher.present() + " numbered=" + !publisher.number().isEmpty() +
            " groups=" + attachmentGroups +
            " items=" + items.size() + " declared=" + declared + " set=" + !setToken.isEmpty() +
            " nodes=" + nodes;
    }

    private boolean matches(JSONObject o) {
        String id;
        if (link.kind == FacebookLinks.Kind.STORY)
            id = value(o, "story_card_id", "story_id", "id", "post_id");
        else if (link.kind == FacebookLinks.Kind.ALBUM) id = value(o, "album_id", "id");
        else id = value(o, "post_id", "story_fbid", "legacy_fbid", "id");
        if (link.id.equals(id)) return true;
        if (link.kind == FacebookLinks.Kind.STORY && !id.isEmpty()) return false;
        if (!id.isEmpty() && id.matches("[0-9]+") && link.id.matches("[0-9]+")) return false;
        String url = value(o, "permalink_url", "url");
        FacebookLinks.Link named = url.isEmpty() ? null : FacebookLinks.parse(url);
        return named != null && named.kind == link.kind && named.id.equals(link.id);
    }

    private void metadata(JSONObject node) {
        if (node == null) return;
        String when = value(node, "creation_time", "created_time", "publish_time", "timestamp");
        if (date <= 0 && when.matches("[0-9]{9,10}")) date = Long.parseLong(when);
        JSONObject text = node.optJSONObject("message");
        String words = value(text, "text");
        if (words.isEmpty()) words = value(node, "message", "description", "caption");
        if (words.length() > caption.length()) caption = words;
        if (title.isEmpty()) title = value(node, "title");
        if (title.isEmpty()) title = value(node.optJSONObject("title"), "text");
        JSONObject author = node.optJSONObject("owner");
        if (author == null) author = node.optJSONObject("author");
        JSONArray actors = node.optJSONArray("actors");
        if (author == null && actors != null) author = actors.optJSONObject(0);
        if (author == null) return;
        String user = value(author, "id", "profile_id");
        if (account.isEmpty() && user.matches("[1-9][0-9]{2,24}")) account = user;
        if (profile.isEmpty()) {
            String name = value(author, "username", "vanity");
            if (name.isEmpty()) {
                String url = value(author, "url", "profile_url");
                if (url.matches("https://(?:www\\.)?facebook\\.com/[A-Za-z0-9_.-]{1,80}/?"))
                    name = url.replaceFirst("^https://(?:www\\.)?facebook\\.com/", "").replace("/", "");
            }
            if (name.isEmpty()) name = value(author, "name");
            if (!name.matches("[0-9]+")) profile = name;
        }
    }

    private void collect(JSONObject obj, String owner) {
        JSONObject content = child(obj, "comet_sections", "content", "story");
        if (content != null && matches(content)) metadata(content);
        JSONArray attachments = obj.optJSONArray("attachments");
        if (attachments != null && attachments.length() > 0) {
            attachmentGroups++;
            if (attachments.length() > 1) list(attachments, attachments.length());
            else attachment(attachments.optJSONObject(0), owner);
            return;
        }
        if (link.kind == FacebookLinks.Kind.ALBUM) {
            boolean named = "Album".equals(value(obj, "__isMediaSet", "__typename")) &&
                link.id.equals(value(obj, "id", "album_id"));
            // The album header and the ordered grid can arrive in either order.
            // The number of stories or comments on the same record is unrelated.
            JSONObject stats = obj.optJSONObject("media");
            if (named && stats != null && (!stats.isNull("count") || !stats.isNull("total_count")))
                declareCount(stats, 0, false);
            for (String key : new String[]{"media", "photos", "album_media", "items", "grid_media"}) {
                JSONObject set = obj.optJSONObject(key);
                boolean grid = key.equals("grid_media");
                if (set == null || (grid && !named) || !collection(set)) continue;
                if (named) setToken = "a." + link.id;
                if (grid) {
                    JSONObject info = set.optJSONObject("page_info");
                    Object more = info == null ? null : info.opt("has_next_page");
                    if (Boolean.FALSE.equals(more)) {
                        if (declared != items.size()) reject("grid_end");
                        statedCount = items.size();
                        openEnded = false;
                    } else if (statedCount == 0) openEnded = true;
                }
                return;
            }
        }
        if (link.kind == FacebookLinks.Kind.ALBUM && collection(obj)) return;
        JSONObject card = obj.optJSONObject("story_card_info");
        if (card != null) attachment(card, owner);
        if (obj.has("media") || obj.has("photo") || obj.has("video")) attachment(obj, owner);
    }

    private void recordSet(String owner, String token) {
        if (link.kind != FacebookLinks.Kind.POST || !token.startsWith("pcb.")) return;
        if (owner.isEmpty()) {
            // An embedded post may give its numeric ID in a later projection.
            // Retain only the token. It cannot establish ownership on its own.
            if (!token.matches("pcb\\.[1-9][0-9]{4,24}")) return;
            if (!pendingOriginalSet.isEmpty() && !pendingOriginalSet.equals(token)) reject("multiple_sets");
            pendingOriginalSet = token;
        } else if (token.equals("pcb." + owner)) {
            if (!setToken.isEmpty() && !setToken.equals(token)) reject("multiple_sets");
            setToken = token;
        }
    }

    private void attachment(JSONObject input, String owner) {
        if (input == null) return;
        JSONObject styled = child(input, "styles", "attachment");
        JSONObject source = styled != null ? styled : input;
        String token = value(source, "mediaset_token");
        if (token.isEmpty()) token = value(input, "mediaset_token");
        recordSet(owner, token);
        for (String key : new String[]{"all_subattachments", "subattachments", "album_media", "media_set"}) {
            JSONObject set = source.optJSONObject(key);
            if (set == null) set = input.optJSONObject(key);
            if (set != null && collection(set)) return;
        }
        FacebookMedia media = one(source);
        if (media == null && source != input) media = one(input);
        if (media != null) accept(Collections.singletonList(media));
    }

    private int declareCount(JSONObject obj, int rows, boolean more) {
        int count = obj.optInt("count", obj.optInt("total_count", -1));
        if (count > 100) reject("album_limit");
        else if (count < 1 || count < rows || (more && count <= rows) ||
            (!obj.isNull("total_count") && obj.optInt("total_count", -1) != count) ||
            (statedCount > 0 && statedCount != count) || count < declared) {
            reject("count listed=" + count + " rows=" + rows + " more=" + more);
        } else {
            declared = statedCount = count;
            openEnded = false;
        }
        return count;
    }

    private boolean collection(JSONObject obj) {
        // The collection's shape carries the ordering, irrespective of the wrapper name.
        JSONArray ordered = null;
        for (Iterator<String> it = obj.keys(); it.hasNext();) {
            String key = it.next();
            String name = key.toLowerCase(Locale.ROOT);
            if (name.contains("comment") || name.contains("recommend") || name.contains("related") ||
                name.contains("suggest") || name.contains("reaction") || name.contains("advert") ||
                name.contains("profile") || name.contains("tracking") || name.contains("feedback")) continue;
            JSONArray rows = obj.optJSONArray(key);
            if (rows == null || rows.length() == 0 || rows.optJSONObject(0) == null) continue;
            if (one(rows.optJSONObject(0)) == null) continue;
            if (ordered != null) { reject("ambiguous_lists"); return false; }
            ordered = rows;
        }
        if (ordered == null) return false;
        boolean stated = !obj.isNull("count") || !obj.isNull("total_count");
        int count;
        JSONObject info = obj.optJSONObject("page_info");
        boolean more = info != null && info.optBoolean("has_next_page");
        if (stated) {
            count = declareCount(obj, ordered.length(), more);
            if (conflict != null) return true;
        } else {
            count = ordered.length() + (more ? 1 : 0);
            if (more && statedCount == 0) openEnded = true;
            if (statedCount > 0 && count > statedCount) reject("overflow count=" + count);
        }
        list(ordered, count);
        return true;
    }

    private void list(JSONArray rows, int expected) {
        declared = Math.max(declared, expected);
        if (expected > 100 || rows.length() > expected || rows.length() == 0) {
            reject("invalid_length rows=" + rows.length());
            return;
        }
        List<FacebookMedia> ordered = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); ++i) {
            FacebookMedia item = one(rows.optJSONObject(i));
            if (item == null) { reject("missing_member at=" + i); return; }
            if (!seen.add(item.id)) { reject("duplicate_member at=" + i); return; }
            ordered.add(item);
        }
        accept(ordered);
    }

    private static FacebookMedia one(JSONObject row) {
        if (row == null) return null;
        JSONObject object = row;
        for (String field : new String[]{"node", "styles", "attachment", "media"})
            if (object.optJSONObject(field) != null) object = object.optJSONObject(field);
        boolean byVideo = object.optJSONObject("video") != null;
        boolean byPhoto = object.optJSONObject("photo") != null;
        if (byVideo && byPhoto) return null;
        if (byVideo || byPhoto) object = object.optJSONObject(byVideo ? "video" : "photo");
        String id = value(object, "video_id", "photo_id", "id");
        if (!FacebookLinks.mediaId(id)) return null;
        String type = value(object, "__typename", "type", "media_type");
        boolean video = type.equalsIgnoreCase("Video") || byVideo || object.has("video_id") ||
            object.has("playable_url") || object.has("videoDeliveryLegacyFields");
        boolean photo = type.equalsIgnoreCase("Photo") || byPhoto || object.has("photo_id") ||
            object.has("photo_image") || type.equalsIgnoreCase("Image");
        if (video == photo) return null;
        FacebookMedia result = new FacebookMedia(id, video);
        result.read(object);
        return result;
    }

    private void accept(List<FacebookMedia> ordered) {
        if (items.isEmpty()) { items.addAll(ordered); return; }
        if (items.size() != ordered.size() && setToken.isEmpty()) {
            reject("length_changed rows=" + ordered.size());
            return;
        }
        for (int i = 0; i < Math.min(items.size(), ordered.size()); i++) {
            FacebookMedia item = ordered.get(i);
            if (!items.get(i).id.equals(item.id) || items.get(i).video != item.video) {
                reject("order_changed at=" + i + " rows=" + ordered.size());
                return;
            }
            items.get(i).merge(item);
        }
        if (ordered.size() > items.size()) items.addAll(ordered.subList(items.size(), ordered.size()));
    }

    boolean needsContinuation() {
        return conflict == null && !setToken.isEmpty() && !items.isEmpty() && (openEnded || declared > items.size()) &&
            declared <= 100 && (link.kind == FacebookLinks.Kind.ALBUM ?
                setToken.equals("a." + link.id) : setToken.matches("pcb\\.[1-9][0-9]{4,24}"));
    }

    int expectedSize() { return declared; }
    boolean openEnded() { return openEnded; }
    void finishSet() { declared = items.size(); openEnded = false; }
    String postSet() { return setToken; }

    boolean complete() {
        if (items.isEmpty() || openEnded || items.size() < declared || conflict != null) return false;
        for (FacebookMedia item : items) if (!item.available()) return false;
        return true;
    }

    StreamResolver.Result result() throws IOException {
        if (!complete()) throw new IOException("Facebook did not expose public media for this item");
        List<StreamResolver.Candidate> videos = new ArrayList<>();
        List<StreamResolver.PhotoCandidate> photos = new ArrayList<>();
        List<StreamResolver.AlbumItem> album = new ArrayList<>();
        if (items.size() == 1 && items.get(0).video && link.kind != FacebookLinks.Kind.ALBUM) {
            FacebookMedia item = items.get(0);
            videos.addAll(item.videos());
            if (cover.isEmpty()) cover = item.cover;
        } else {
            for (FacebookMedia item : items) {
                int index = album.size() + 1;
                if (item.video) album.add(StreamResolver.AlbumItem.video(index, item.videos(), item.id));
                else {
                    StreamResolver.PhotoCandidate photo = item.photo(index);
                    photos.add(photo);
                    album.add(StreamResolver.AlbumItem.photo(photo, item.id));
                    if (cover.isEmpty()) cover = photo.urls.get(0);
                }
            }
        }
        String name = profile.replaceAll("[^\\p{L}\\p{M}\\p{N}._-]+", "_").replaceAll("^[._-]+|[._-]+$", "");
        if (name.length() > 36) name = name.substring(0, 36);
        return new StreamResolver.Result(name, account, link.id, cover, link.url,
            PostText.from(title, caption, null), date, videos, photos,
            new CookieManager(null, CookiePolicy.ACCEPT_NONE), "facebook", album);
    }
}
