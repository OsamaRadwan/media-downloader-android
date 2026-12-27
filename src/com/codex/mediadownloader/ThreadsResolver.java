package com.codex.mediadownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.codex.mediadownloader.StreamResolver.*;

/** Inspect only the selected body inside a public Threads embed. Never scan the page for loose URLs. */
final class ThreadsResolver {
    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b.*?</script\\s*>");
    private static final Pattern DIV = Pattern.compile("(?i)</?div\\b[^>]{0,4096}>");
    private static final Pattern LINK = Pattern.compile("(?i)<a\\b[^>]{1,8192}>");
    private static final Pattern MEDIA = Pattern.compile("(?i)<(img|video|source)\\b[^>]{0,20000}>");
    private static final Pattern CAPTION = Pattern.compile(
        "(?i)<span\\b[^>]{0,512}\\bclass=[\"']BodyTextContainer[\"'][^>]*>");
    private static final Pattern TEXT_END = Pattern.compile("(?i)<div\\b|</div>");
    private static final Pattern TAG = Pattern.compile("<[^>]{1,4096}>");

    private static final ThreadsReadLimit PUBLIC_READS = new ThreadsReadLimit();

    private ThreadsResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        return resolve(item, client, PUBLIC_READS);
    }

    static Result resolve(PublicLink selected, PublicRequest client, ThreadsReadLimit reads) throws Exception {
        try {
            return read(selected, client, reads);
        } catch (PublicRequest.Status error) {
            if (error.code == 429) throw ThreadsReadLimit.unavailable(error.delayMs, error);
            throw error;
        }
    }

    private static Result read(PublicLink selected, PublicRequest client, ThreadsReadLimit reads) throws Exception {
        PublicRequest.Page page = null;
        PublicRequest.Status first = null;
        try {
            page = reads.read(() -> client.page(selected));
        } catch (PublicRequest.Status limited) {
            // A short 429 wait belongs to the next eligible read across all
            // Threads jobs. Other transient errors still use the local pause.
            if (limited.code != 429 || limited.delayMs > PublicRequest.Status.MAX_WAIT_MS)
                limited.beforeAlternative();
            first = limited;
        }
        PublicLink item = page == null ? selected : page.item;
        if (page != null) {
            Result result = ThreadsMedia.read(item, page.text);
            if (result != null) return result;
            if (hasEmbedMarkup(page.text)) return parse(item, page.text);
            client.threadsMissing(item, page.text, false);
        }
        try {
            String embed = reads.read(() -> client.document(item.url + "/embed"));
            Result structured = ThreadsMedia.read(item, embed);
            if (structured != null) return structured;
            if (!hasEmbedMarkup(embed)) client.threadsMissing(item, embed, true);
            return parse(item, embed);
        } catch (IOException unavailable) {
            if (first != null) unavailable.addSuppressed(first);
            throw unavailable;
        }
    }

    private static boolean hasEmbedMarkup(String html) {
        if (!html.contains("LinkContainer") || !html.contains("BodyContainer")) return false;
        int start = html.indexOf("<body");
        if (start < 0 || html.length() - start > 1200000) return false;
        Matcher tags = DIV.matcher(SCRIPT.matcher(html.substring(start)).replaceAll(""));
        boolean link = false, body = false;
        for (int i = 0; i < 3000 && tags.find(); i++) {
            String classes = " " + PublicData.attribute(tags.group(), "class") + " ";
            link |= classes.contains(" LinkContainer ");
            body |= classes.contains(" BodyContainerNoThreadLine ") || classes.contains(" BodyContainer ");
            if (link && body) return true;
        }
        return false;
    }

    static Result parse(PublicLink selected, String document) throws IOException {
        int start = document.indexOf("<body");
        // The embed may omit closing body and html tags.
        int end = document.lastIndexOf("</body>");
        if (end < 0) end = document.length();
        if (start < 0 || end <= start || end - start > 1200000)
            throw new IOException("Threads returned no public embed");
        String page = SCRIPT.matcher(document.substring(start, end)).replaceAll("");
        PublicLink postLink = null;
        String body = null;
        Matcher divs = DIV.matcher(page);
        int budget = 3000;
        while (divs.find()) {
            if (--budget < 0) throw new IOException("Threads post layout is too complex");
            String tag = divs.group();
            if (tag.charAt(1) == '/') continue;
            String classes = " " + PublicData.attribute(tag, "class") + " ";
            if (classes.contains(" LinkContainer ")) {
                Matcher anchor = LINK.matcher(contents(page, divs.end()));
                if (!anchor.find() || postLink != null) throw new IOException("Unclear Threads permalink");
                postLink = PublicLink.parse(PublicData.attribute(anchor.group(), "href"));
                if (postLink == null || !postLink.key().equals(selected.key()))
                    throw new IOException("The Threads embed belongs to another post");
            }
            // A reply's parent may have its own gallery. Never borrow those attachments.
            if (classes.contains(" BodyContainerNoThreadLine ") ||
                classes.contains(" BodyContainer ") && !classes.contains(" BodyContainerParent ")) {
                if (body != null) throw new IOException("More than one Threads post is visible");
                body = contents(page, divs.end());
            }
        }
        if (postLink == null || body == null) throw new IOException("This Threads post is not publicly available");
        PublicPost post = new PublicPost(postLink);
        post.caption = caption(body);
        try {
            long numericId = Long.parseLong(InstagramResolver.idFromShortcode(postLink.id));
            post.published = InstagramResolver.legacyPublishTimeSeconds(numericId);
        } catch (Exception absent) { /* Optional timestamp, never used for identity. */ }
        Matcher blocks = DIV.matcher(body);
        int count = 0;
        while (blocks.find()) {
            String tag = blocks.group();
            if (tag.charAt(1) == '/') continue;
            String classes = " " + PublicData.attribute(tag, "class") + " ";
            if (classes.contains("Quote") || classes.contains("LinkAttachment") || classes.contains("Repost")) {
                int skip = closing(body, blocks.end());
                blocks.region(skip, body.length());
                continue;
            }
            if (!classes.contains(" MediaScrollImageContainer ") && !classes.contains(" SingleInnerMediaContainer "))
                continue;
            if (++count > 100) throw new IOException("Too many Threads attachments");
            int close = closing(body, blocks.end());
            attachment(post, body.substring(blocks.end(), close), count);
            blocks.region(close, body.length());
        }
        return post.finish(count);
    }

    private static String caption(String body) {
        Matcher start = CAPTION.matcher(body);
        if (!start.find()) return "";
        Matcher end = TEXT_END.matcher(body);
        int limit = end.find(start.end()) ? end.start() : body.length();
        String raw = body.substring(start.end(), Math.min(limit, start.end() + 30000));
        return PublicData.entity(TAG.matcher(raw).replaceAll("")).trim();
    }

    private static String contents(String html, int from) throws IOException {
        return html.substring(from, closing(html, from));
    }

    private static int closing(String html, int from) throws IOException {
        Matcher tags = DIV.matcher(html).region(from, html.length());
        int level = 1;
        while (tags.find()) {
            if (tags.group().charAt(1) == '/') {
                if (--level == 0) return tags.start();
            } else if (++level > 64) break;
        }
        throw new IOException("Incomplete Threads embed");
    }

    private static void attachment(PublicPost post, String body, int index) throws IOException {
        Matcher tags = MEDIA.matcher(body);
        List<Candidate> videos = new ArrayList<>();
        boolean clip = false;
        String image = "";
        int count = 0;
        while (tags.find()) {
            if (++count > 32) throw new IOException("Unclear Threads attachment");
            String tag = tags.group();
            String url = post.asset(PublicData.attribute(tag, "src"));
            if ("video".equalsIgnoreCase(tags.group(1))) {
                if (clip) throw new IOException("Ambiguous Threads video");
                clip = true;
                if (index == 1) post.cover = PublicData.attribute(tag, "poster");
            }
            if (url.isEmpty()) continue;
            if ("img".equalsIgnoreCase(tags.group(1))) {
                if (!image.isEmpty() && !image.equals(url)) throw new IOException("Ambiguous Threads image");
                image = url;
            } else if (clip) {
                post.addVideo(videos, url, 0, 0, 0, false);
            }
        }
        // Width and height in the embed are presentation sizes. Inspect the original bytes.
        String key = post.link.id + "/" + index;
        if (clip) post.video(key, videos);
        else {
            if (index == 1) post.cover = image;
            post.photo(key, 0, 0, image);
        }
    }
}
