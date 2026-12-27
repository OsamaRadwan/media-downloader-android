package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import static com.codex.mediadownloader.PublicData.*;

/** Resolve a live selection from Reddit's public community listing. Never use its thumbnails. */
final class RedditCommunity {
    private static final Pattern HEADER = Pattern.compile("(?i)<embed-event-handler\\b([^>]{1,4096})>");
    private static final Pattern CARD = Pattern.compile(
        "(?i)<div\\s+([^>]{0,2048}?\\bid=[\"']embed-feed-post-(t3_[a-z0-9]{4,12})[\"'][^>]{0,8192})>");
    private static final Pattern LINK = Pattern.compile("(?i)<a\\s+([^>]{1,4096})>");
    private static final Pattern USER = Pattern.compile("(?i)/(?:user|u)/([a-z0-9_-]{2,32})/?");
    private static final Pattern NUMBER = Pattern.compile("(?i)<faceplate-number\\s+([^>]{1,512})>");
    private static final Pattern ASPECT = Pattern.compile(
        "(?i)<shreddit-aspect-ratio\\b[^>]{0,1536}?--aspect-ratio:\\s*([0-9]{1,3}(?:\\.[0-9]{1,22})?)\\s*;");
    private static final String EMBED = "https://embed.reddit.com";

    private RedditCommunity() { }

    static final class Match {
        final RedditSelection selection;
        final PublicLink post;
        final String creator, title;
        final long published;
        final boolean checkShape, remembered, fromHistory;

        Match(RedditSelection selection, PublicLink post, String creator, String title, long published, int votes) {
            this.selection = selection;
            this.post = post;
            this.creator = creator;
            this.title = title;
            this.published = published;
            this.checkShape = !selection.scoreAgrees(votes);
            this.remembered = false;
            this.fromHistory = false;
        }

        private Match(RedditSelection selection, PublicLink post, RedditPostIndex.Matches matches) {
            RedditPostIndex.Row prior = matches.candidate;
            this.selection = selection;
            this.post = post;
            this.creator = prior.authorKey;
            this.title = "";
            this.published = prior.published;
            this.checkShape = !selection.scoreAgrees(-1);
            this.remembered = true;
            this.fromHistory = matches.fromHistory;
        }

        boolean confirms(String handlerId, String address, String kind, PublicPost item,
                         boolean translated, String page) {
            if (!("t3_" + post.id).equals(handlerId) ||
                !selection.community.equals(RedditSelection.community(address)) ||
                !(translated && !remembered || selection.matchesTitle(item.title)) ||
                !(remembered ? creator.equals(RedditSelection.creatorFingerprint(item.profile)) :
                    creator.equalsIgnoreCase(item.profile)) ||
                published != item.published) return false;
            if (checkShape && !(remembered && selection.scoreAgrees(currentScore(page, post.id)))) {
                Matcher ratio = ASPECT.matcher(page);
                if (!ratio.find() || !selection.shapeAgrees(Double.parseDouble(ratio.group(1))) ||
                    ratio.find()) return false;
            }
            switch (selection.kind) {
                case PHOTO: return "image".equals(kind);
                case GALLERY: return "gallery".equals(kind);
                case VIDEO: return "video".equals(kind) || "gif".equals(kind);
                default: return false;
            }
        }
    }

    /** A retained row never supplies a historical score. Check the post's own vote control. */
    private static int currentScore(String html, String postId) {
        int score = -1;
        Matcher link = LINK.matcher(html);
        while (link.find()) {
            String attrs = link.group(1);
            if (!"upvote".equals(attribute(attrs, "data-testid"))) continue;
            PublicLink post = PublicLink.parse(attribute(attrs, "href"));
            int end = html.indexOf("</a>", link.end());
            if (score >= 0 || post == null || post.source != PublicSource.REDDIT || !postId.equals(post.id) ||
                end <= link.end() || end - link.end() > 16 * 1024) return -1;
            Matcher number = NUMBER.matcher(html).region(link.end(), end);
            if (!number.find()) return -1;
            String value = attribute(number.group(1), "number");
            if (!value.matches("[0-9]{1,9}") || number.find()) return -1;
            score = Integer.parseInt(value);
        }
        return score;
    }

    static StreamResolver.Result resolve(PublicLink share, RedditSelection selection, PublicRequest client,
                                         RedditPostIndex index)
            throws Exception {
        if (selection == null || !selection.applies(share)) return null;
        String listing;
        try {
            listing = client.document(EMBED + "/r/" + selection.community + "/");
        } catch (IOException missing) {
            if (Thread.currentThread().isInterrupted() || HttpDeadline.nameLookupFailed(missing) ||
                missing instanceof PublicRequest.Status && ((PublicRequest.Status) missing).code == 429)
                throw missing;
            client.redditSelection("unavailable");
            return null;
        }
        Match found = find(selection, listing, index, System.currentTimeMillis() / 1000);
        if (found == null) {
            client.redditSelection("no_unique_match");
            return null;
        }
        client.redditSelection(found.fromHistory ? "saved_post" : found.remembered ? "prior_listing" : "matched");
        String page = client.document(EMBED + found.post.redditPath);
        StreamResolver.Result result = RedditPage.embedded(found.post, page, client, found);
        if (result == null) throw new IOException("Unverified Reddit original. Open the post in full screen and try again.");
        client.redditSelection("verified");
        return result;
    }

    static Match find(RedditSelection selection, String page) {
        return find(selection, page, null, 0);
    }

    static Match find(RedditSelection selection, String page, RedditPostIndex index, long now) {
        if (selection == null || page == null || page.length() > 6 * 1024 * 1024) return null;
        Matcher header = HEADER.matcher(page);
        if (!header.find()) return null;
        String destination = attribute(header.group(1), "link");
        if (!("https://www.reddit.com/r/" + selection.community + "/").equalsIgnoreCase(destination) ||
            !attribute(header.group(1), "id").matches("t5_[a-z0-9]{2,16}") || header.find()) return null;
        Matcher cards = CARD.matcher(page);
        if (!cards.find()) return null;
        ArrayList<RedditPostIndex.Row> updates = new ArrayList<>();
        ArrayList<String> visible = new ArrayList<>();
        Match result = null;
        for (int count = 0; count < 64; count++) {
            String id = cards.group(2), attrs = cards.group(1);
            int start = cards.end();
            boolean more = cards.find();
            int end = more ? cards.start() : page.length();
            int limit = Math.min(start + 96 * 1024, end);
            // Only headings within a single numbered card can participate. A title in a
            // caption, suggested link, comment, or adjacent card is never a candidate.
            Matcher links = LINK.matcher(page).region(start, limit);
            String author = "", title = "", href = "";
            int votes = -1;
            boolean duplicate = false;
            while (links.find()) {
                String tag = links.group(1);
                String role = attribute(tag, "data-testid");
                if ("user-name".equals(role)) {
                    if (!author.isEmpty()) duplicate = true;
                    author = author(attribute(tag, "href"));
                } else if ("post-title".equals(role)) {
                    int close = page.indexOf("</a>", links.end());
                    if (close < 0 || close > limit || close - links.end() > 4096) return null;
                    if (!title.isEmpty()) duplicate = true;
                    title = entity(page.substring(links.end(), close).replaceAll("<[^>]*>", "")).trim();
                    href = attribute(tag, "href");
                } else if ("upvote".equals(role)) {
                    int close = page.indexOf("</a>", links.end());
                    if (close > 0 && close <= limit) {
                        Matcher number = NUMBER.matcher(page).region(links.end(), close);
                        if (number.find()) {
                            String n = attribute(number.group(1), "number");
                            if (n.matches("[0-9]{1,9}")) votes = Integer.parseInt(n);
                        }
                    }
                }
            }
            boolean selected = selection.matchesTitle(title);
            if (index != null || selected) {
                visible.add(id.substring(3));
                JSONObject row = object(attribute(attrs, "data-postdata"));
                PublicLink post = duplicate ? null : verifiedCard(row, selection.community, id, href);
                if (selected && (post == null || result != null)) return null;
                if (post != null) {
                    long when = time(text(row, "created_timestamp", "created_utc"));
                    if (selected) {
                        if (!selection.matchesDetails(author, when, votes)) return null;
                        result = new Match(selection, post, author, title, when, votes);
                    }
                    if (index != null) {
                        RedditPostIndex.Row update = RedditPostIndex.Row.from(post.id, title, author, when, now);
                        if (update != null) updates.add(update);
                    }
                }
            }
            if (!more) {
                if (index == null) return result;
                RedditPostIndex.Matches matches = index.observe(selection, updates, visible, now, result == null);
                if (matches.conflict) return null;
                if (matches.candidate == null) return result;
                // Never choose between a different visible ID and a retained candidate.
                if (result != null) return null;
                PublicLink post = PublicLink.parse("https://www.reddit.com/r/" + selection.community +
                    "/comments/" + matches.candidate.id + "/");
                return post == null ? null : new Match(selection, post, matches);
            }
        }
        return null;
    }

    private static PublicLink verifiedCard(JSONObject row, String community, String id, String href) {
        if (row == null || !id.equals(text(row, "id")) || row.optBoolean("promoted", true) ||
            row.optBoolean("private") || row.optBoolean("removed") || row.optBoolean("quarantine")) return null;
        PublicLink post = PublicLink.parse(text(row, "url")), heading = PublicLink.parse(href);
        if (post == null || heading == null || post.redditPath.isEmpty() || post.redditComment() ||
            !id.equals("t3_" + post.id) || !post.readUrl().equals(heading.readUrl()) ||
            !community.equals(RedditSelection.community(post.readUrl()))) return null;
        return post;
    }

    private static String author(String address) {
        URI uri = PublicLink.https(address, 4096);
        if (uri == null || !"www.reddit.com".equalsIgnoreCase(uri.getHost())) return "";
        Matcher user = USER.matcher(uri.getRawPath());
        return user.matches() ? user.group(1) : "";
    }
}
