package com.codex.mediadownloader;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;

/** Bounded, passive HTML reader. Never run page scripts or collect arbitrary network traffic. */
final class BrowserDocument {
    private static final Pattern TAG = Pattern.compile("<!--|<(/?)([A-Za-z][A-Za-z0-9:_-]*)\\b");
    private static final int MAX_TAGS = 20000;
    private final BrowserPost page;
    private final BrowserMedia body;
    private final BrowserInstagram instagram;
    private final String html;
    private BrowserMedia.Video player;
    private JSONObject schema;
    private StreamResolver.Result structured;
    private String redditCard;
    private boolean exactHead, inBody, selected, foundArticle, canonical;
    private String albumAuthor = "";
    private int articles;
    private String video = "", mime = "";
    private int width, height;

    private BrowserDocument(BrowserPost page, String html, int expected) throws Exception {
        this.page = page;
        this.html = html;
        body = new BrowserMedia(page);
        instagram = "instagram".equals(page.platform) ? new BrowserInstagram(page, expected) : null;
    }

    static StreamResolver.Result read(BrowserPost page, String html, int expected) throws Exception {
        if (page.alias() || html == null || html.isEmpty() || html.length() > BrowserPageRequest.MAX_BYTES)
            throw BrowserPost.invalid();
        BrowserDocument doc = new BrowserDocument(page, html, expected);
        doc.scan();
        return doc.result(expected,false);
    }

    // Embeds may include a cover and links to unrelated posts. Only an independently
    // identified structured record can fill a gap. Never accept the surrounding markup.
    static StreamResolver.Result embedded(BrowserPost page,String html,int expected) throws Exception {
        if (page.alias() || html.isEmpty() || html.length()>BrowserPageRequest.MAX_BYTES ||
            !("instagram".equals(page.platform) || "threads".equals(page.platform))) return null;
        BrowserDocument doc=new BrowserDocument(page,html,expected);
        doc.scan();
        return doc.result(expected,true);
    }

    private StreamResolver.Result result(int expected,boolean recordOnly) throws Exception {
        if (selected || player != null) throw BrowserPost.invalid();
        if (instagram != null) {
            StreamResolver.Result album = instagram.result();
            if (!albumAuthor.isEmpty() && (!canonical || album == null ||
                !albumAuthor.equalsIgnoreCase(album.profileName))) throw BrowserPost.invalid();
            if (album != null) return album;
        }
        if (recordOnly && structured==null) return null;
        // Reuse the exact-post decoders on a document that the normal client never received.
        if (redditCard != null) structured = RedditPage.parse(page.link, redditCard,
            new PublicRequest(NetworkRouteStore::open));
        if (structured != null) {
            PublicResolver.validate(page.link, structured, expected);
            if (!page.matches(structured.pageUrl)) throw BrowserPost.invalid();
            return structured;
        }
        if (schema != null) {
            BrowserMedia media = BrowserSchema.read(page, schema);
            if (body.count() > 0 && media.count() != body.count()) throw BrowserPost.invalid();
            return media.finish(expected);
        }
        if (body.count() == 0) {
            if (!exactHead || video.isEmpty() || foundArticle) throw BrowserPost.invalid();
            BrowserMedia.Video stream = new BrowserMedia.Video();
            stream.add(page, video, mime, width, height);
            body.video(stream);
        }
        return body.finish(expected);
    }

    // Skip quoted '>' characters and reject truncated tags rather than joining neighbouring records.
    private int end(int start) throws IOException {
        char quote = 0;
        for (int i = start; i < Math.min(html.length(), start + 20000); ++i) {
            char c = html.charAt(i);
            if (quote != 0) {
                if (quote == c) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return i + 1;
        }
        throw BrowserPost.invalid();
    }

    private void scan() throws Exception {
        Matcher token = TAG.matcher(html);
        int cursor = 0, tags = 0, jsonBytes = 0;
        while (token.find(cursor)) {
            if (++tags > MAX_TAGS) throw BrowserPost.invalid();
            if (token.group(1) == null) {
                int close = html.indexOf("-->", token.end());
                if (close < 0) throw BrowserPost.invalid();
                cursor = close + 3;
                continue;
            }
            boolean closing = !token.group(1).isEmpty();
            String name = token.group(2).toLowerCase(Locale.ROOT);
            cursor = end(token.end());
            String tag = html.substring(token.start(), cursor);
            if (!closing && (name.equals("script") || name.equals("style") || name.equals("template") ||
                name.equals("textarea") || name.equals("noscript") || name.equals("iframe") || name.equals("title"))) {
                Matcher close = Pattern.compile("(?i)</" + name + "\\s*>").matcher(html);
                if (!close.find(cursor)) throw BrowserPost.invalid();
                String type = name.equals("script") ? attribute(tag, "type") : "";
                if (instagram != null && name.equals("script") &&
                    (type.isEmpty() || "application/json".equalsIgnoreCase(type) ||
                        "text/javascript".equalsIgnoreCase(type) || "application/javascript".equalsIgnoreCase(type))) {
                    instagram.inspect(html.substring(cursor, close.start()));
                } else if ("application/json".equalsIgnoreCase(type) && "threads".equals(page.platform)) {
                    String json = html.substring(cursor, close.start());
                    if (json.contains(page.id) && json.contains("media_type")) {
                        StreamResolver.Result match = BrowserThreads.read(page, json);
                        if (match != null) {
                            if (structured != null) throw BrowserPost.invalid();
                            structured = match;
                        }
                    }
                } else if ("application/ld+json".equalsIgnoreCase(type)) {
                    jsonBytes += close.start() - cursor;
                    if (jsonBytes > 524288) throw BrowserPost.invalid();
                    JSONObject match = BrowserSchema.selected(page, html.substring(cursor, close.start()));
                    if (match != null) {
                        if (schema != null) throw BrowserPost.invalid();
                        schema = match;
                    }
                }
                cursor = close.end();
                continue;
            }
            if (name.equals("body") || name.equals("article") || name.equals("main") ||
                closing && name.equals("head")) inBody = true;
            if (!closing && !inBody && (name.equals("meta") || name.equals("link"))) header(tag, name);
            if (name.equals("shreddit-post") && !closing && "reddit".equals(page.platform)) {
                String id = attribute(tag, "id");
                if (id.isEmpty()) id = attribute(tag, "thingid");
                if (id.equals("t3_" + page.id)) {
                    String permalink = attribute(tag, "permalink");
                    if (redditCard != null || !permalink.isEmpty() && !page.matches(permalink))
                        throw BrowserPost.invalid();
                    redditCard = tag;
                }
            }
            if (name.equals("article")) {
                if (closing) {
                    if (--articles < 0) throw BrowserPost.invalid();
                    if (articles == 0) selected = false;
                } else {
                    ++articles;
                    String id = attribute(tag, "data-post-id");
                    String url = attribute(tag, "itemid");
                    if (page.id.equals(id) || page.matches(url)) {
                        if (foundArticle || articles != 1 || !id.isEmpty() && !page.id.equals(id) ||
                            !url.isEmpty() && !page.matches(url)) throw BrowserPost.invalid();
                        selected = foundArticle = true;
                    }
                }
            } else if (selected && articles == 1) media(tag, name, closing);
        }
    }

    private void header(String tag, String name) throws IOException {
        if (name.equals("link")) {
            if ("canonical".equalsIgnoreCase(attribute(tag, "rel"))) {
                verify(attribute(tag, "href"));
                canonical = true;
            }
            return;
        }
        String property = attribute(tag, "property");
        if (property.isEmpty()) property = attribute(tag, "name");
        String value = attribute(tag, "content");
        switch (property.toLowerCase(Locale.ROOT)) {
            case "og:url":
                String author = page.instagramAlbumAuthor(value);
                if (author.isEmpty()) verify(value);
                else if (!albumAuthor.isEmpty() && !albumAuthor.equalsIgnoreCase(author))
                    throw BrowserPost.invalid();
                else albumAuthor = author;
                break;
            case "og:video": case "og:video:url": case "og:video:secure_url": case "twitter:player:stream":
                if (!page.permits(value, true)) break;
                if (!video.isEmpty() && !value.equals(video)) throw BrowserPost.invalid();
                video = value;
                break;
            case "og:video:type": case "twitter:player:stream:content_type": mime = value; break;
            case "og:video:width": width = BrowserMedia.dimension(value); break;
            case "og:video:height": height = BrowserMedia.dimension(value); break;
            case "og:title": body.title = value; break;
            case "og:description": body.caption = value; break;
            case "article:published_time": body.date = time(value); break;
        }
    }

    private void verify(String value) throws IOException {
        if (page.unnamedThreadsReference(value)) return;
        if (!page.matches(value)) throw BrowserPost.invalid();
        exactHead = true;
    }

    private void media(String tag, String name, boolean closing) throws IOException {
        if (name.equals("video")) {
            if (closing) {
                if (player == null) throw BrowserPost.invalid();
                body.video(player);
                player = null;
                return;
            }
            if (player != null) throw BrowserPost.invalid();
            player = new BrowserMedia.Video();
        }
        if (closing || !name.equals("video") && !name.equals("source") && !name.equals("img")) return;
        int w = dimension(tag, "width"), h = dimension(tag, "height");
        if (player != null && (name.equals("video") || name.equals("source"))) {
            player.add(page, attribute(tag, "src"), attribute(tag, "type"), w, h,
                "tiktok".equals(page.platform) && TikTokVideoPolicy.markedTag(tag));
        } else if (name.equals("img") && "contentUrl".equals(attribute(tag, "itemprop"))) {
            body.photo(attribute(tag, "src"), w, h);
        }
    }

    private static int dimension(String tag, String key) {
        String value = attribute(tag, "data-" + key);
        return BrowserMedia.dimension(value.isEmpty() ? attribute(tag, key) : value);
    }
}
