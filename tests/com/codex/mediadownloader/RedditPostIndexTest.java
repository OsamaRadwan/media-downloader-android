package com.codex.mediadownloader;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.RedditResolverTest.*;
import static com.codex.mediadownloader.RedditCommunityTest.card;
import static com.codex.mediadownloader.RedditCommunityTest.page;
import static com.codex.mediadownloader.RedditSelection.Kind;

/** Test a real change of community listing, with no cached HTML or saved media. */
public final class RedditPostIndexTest {
    private static final long POSTED = 1700000000L;
    private static final String SITE = "https://www.reddit.com";
    static final String SOURCE = "https://embed.reddit.com/r/example/";
    static final String DETAIL = SOURCE + "comments/1abcd23/";
    static final String SHORT = SITE + "/r/Example/s/AbCdEf2345";
    private static final String PATH = "/r/example/comments/1abcd23/a_photo/";
    private static final String HEADING = "<embed-event-handler link='" + SITE + "/r/Example/' id='t5_abc'>";
    private static final String LABEL = "From Example, Posted 5 days ago, Photo, A & B, 1075 upvotes, 6 comments";

    static String current() throws Exception {
        return HEADING + card(PATH.replace("1abcd23", "2abcd34"), "Only new post", "newposter", 100);
    }

    static String older() throws Exception {
        return card(PATH, "Photo, A &amp; B", "sample", 64);
    }

    static RedditSelection feed() {
        return RedditSelection.feed(LABEL, Kind.PHOTO, POSTED + 5 * 86400 + 3600);
    }

    static String original() throws Exception {
        return page("image", PIC) + "<a data-testid='upvote' href='" + SITE + PATH +
            "'><faceplate-number number='1079'></faceplate-number></a>";
    }

    static void remember(File cache, String listing) throws Exception {
        RedditSelection selected = RedditSelection.viewer("Example", "Only new post", "newposter", Kind.PHOTO);
        RedditCommunity.Match match = RedditCommunity.find(selected, listing, new RedditPostIndex(cache),
            System.currentTimeMillis() / 1000);
        check(match != null && "2abcd34".equals(match.post.id) && !match.remembered,
            "First tap selected a different live post");
    }

    private static StreamResolver.Result restored(File cache, RedditSelection selection, String detail)
            throws Exception {
        return restored(new RedditPostIndex(cache), selection, detail);
    }

    private static StreamResolver.Result restored(RedditPostIndex index, RedditSelection selection, String detail)
            throws Exception {
        String list = current();
        List<String> calls = new ArrayList<>();
        PublicRequest http = new PublicRequest(url -> {
            String path = url.toString();
            calls.add(path);
            if (SOURCE.equals(path)) return new Response(url, 200, list, null);
            if (DETAIL.equals(path)) return new Response(url, 200, detail, null);
            if ((BASE + "/DASHPlaylist.mpd").equals(path)) return new Response(url, 200, MPD, null);
            throw new AssertionError("Unexpected network destination after a saved ID");
        });
        StreamResolver.Result result = RedditResolver.resolve(PublicLink.parse(SHORT), http, ignored -> {
            throw new AssertionError("A saved ID requires no browser");
        }, RedditSelection.decode(selection.encode()), index);
        check(calls.size() == (selection.kind == Kind.VIDEO ? 3 : 2) && SOURCE.equals(calls.get(0)) &&
            DETAIL.equals(calls.get(1)), "Current list and fresh verification of exactly one post");
        return result;
    }

    private static void history(File directory, long now, String current, String detail) throws Exception {
        RedditSelection card = feed();
        String title = "Photo, A & B";
        RedditPostIndex.Row record = RedditPostIndex.Row.saved(card, SITE + PATH, LINK, "1abcd23",
            title, "sample", POSTED, now);
        check(record != null, "A completed job identifies a community permalink");
        for (String share : new String[]{SHORT, LINK, SITE + PATH + "reply1/", SITE + PATH.replace("example", "other"),
                SITE + PATH.replace("1abcd23", "3abcd45"), PIC})
            check(RedditPostIndex.Row.saved(card, share, LINK, "1abcd23", title, "sample", POSTED, now) == null,
                "Never infer a parent or use an uncorroborated job");
        check(RedditPostIndex.Row.saved(card, SITE + PATH, LINK.replace("1abcd23", "2abcd34"),
            "1abcd23", title, "sample", POSTED, now) == null, "Reject a different original ID");
        check(RedditPostIndex.Row.saved(card, SITE + PATH, LINK, "1abcd23", title, "sample",
            POSTED - 86400L, now) == null, "Reject a historical title outside the age window");
        check(RedditPostIndex.Row.saved(card, SITE + PATH, LINK, "1abcd23", "Another", "sample",
            POSTED, now) == null, "Reject a changed title");
        RedditPostIndex saved = new RedditPostIndex(directory, (s, t) -> Collections.singletonList(record));
        check(restored(saved, card, detail).videoId.equals("1abcd23"), "Verify a history match on an empty cache");
        rejects(() -> restored(saved, card, detail.replace("sample", "different")));
        check(RedditCommunity.find(card, current, new RedditPostIndex(directory), now) == null,
            "Removing history removes its evidence");
        RedditPostIndex.Row other = RedditPostIndex.Row.from("3abcd45", title, "sample", POSTED, now);
        RedditPostIndex ambiguous = new RedditPostIndex(directory, (s, t) -> Arrays.asList(record, other));
        check(RedditCommunity.find(card, current, ambiguous, now) == null, "No choice between saved jobs");
        RedditPostIndex noRead = new RedditPostIndex(directory, (s, t) -> {
            throw new AssertionError("No history lookup for a matching live post");
        });
        check(RedditCommunity.find(card, current + older().replace("number='64'", "number='1077'"),
            noRead, now) != null, "Current match remains fast");
        check(RedditCommunity.find(card, current, new RedditPostIndex(directory,
            (s, t) -> Collections.singletonList(other)), now) == null, "History and prior listing disagree");
    }

    private static void ages() {
        long now = 1735689600L; // 1 January 2025 UTC
        String[] units = {"2 weeks", "1 month", "1 year"};
        int[] days = {16, 40, 500};
        for (int i = 0; i < units.length; i++) {
            RedditSelection card = RedditSelection.feed(LABEL.replace("5 days", units[i]), Kind.PHOTO, now);
            check(card != null, "Older Home label " + units[i]);
            RedditSelection restored = RedditSelection.decode(card.encode());
            check(restored != null && restored.matchesDetails("sample", now - days[i] * 86400L, 1075) &&
                !restored.matchesDetails("sample", now - 2 * 86400L, 1075) &&
                !restored.matchesDetails("sample", now - 800 * 86400L, 1075),
                "Capture-relative age, retained after restart");
        }
        check(RedditSelection.feed(LABEL.replace("5 days", "999 years"), Kind.PHOTO, now) == null,
            "Reject a nonsensical year");
    }

    public static void main(String[] args) throws Exception {
        File folder = Files.createTempDirectory("reddit-post-check").toFile();
        File directory = new File(folder, "reddit-post-ids-v1");
        File file = new File(directory, RedditSelection.key("example"));
        long now = System.currentTimeMillis() / 1000;
        RedditPostIndex index = new RedditPostIndex(folder);
        String current = current(), detail = original();
        RedditSelection viewer = RedditSelection.viewer("example", "Photo, A & B", "sample", Kind.PHOTO);
        try {
            check(RedditCommunity.find(feed(), current, index, now) == null, "Unseen post stays unresolved");
            remember(folder, current + older());
            String contents = new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII);
            check(contents.contains("1abcd23") && !contents.contains("Photo") && !contents.contains("sample") &&
                !contents.contains("example") && !contents.contains("https") && !contents.contains("AbCdEf"),
                "Persist only IDs, fingerprints and times");
            StreamResolver.Result saved = restored(folder, feed(), detail);
            check(saved.photos.size() == 1 && PIC.equals(saved.photos.get(0).urls.get(0)) &&
                LINK.equals(saved.pageUrl) && "Photo, A & B".equals(saved.postText.title),
                "Older feed photo is verified against the live score, permalink and caption");
            check(restored(folder, viewer, detail).videoId.equals("1abcd23"), "Viewer creator after restart");
            rejects(() -> restored(folder, feed(), detail.replace("1079", "7")));
            rejects(() -> restored(folder, feed(), detail.replace("upvote", "unrelated")));
            rejects(() -> restored(folder, feed(), detail.replace("Photo, A", "Changed, A")));
            rejects(() -> restored(folder, feed(), detail.replace("sample", "another")));
            rejects(() -> restored(folder, viewer, detail.replace("1abcd23", "3other99")));
            rejects(() -> restored(folder, viewer, detail.replace("1700000000000", "1710000000000")));
            rejects(() -> restored(folder, viewer, detail.replace("&quot;image&quot;",
                "&quot;image&quot;,&quot;removed&quot;:true")));
            rejects(() -> restored(folder, viewer, page("video", BASE)));
            RedditSelection video = RedditSelection.viewer("example", "Photo, A & B", "sample", Kind.VIDEO);
            check(restored(folder, video, page("video", BASE)).candidates.get(0).height == 1080,
                "Retained ID uses the fresh clip manifest");
            check(RedditCommunity.find(viewer, current.replace("/r/Example/", "/r/Other/"), index, now) == null,
                "A different community cannot use this index");
            RedditSelection outside = RedditSelection.feed(LABEL.replace("5 days", "4 days"), Kind.PHOTO,
                POSTED + 5 * 86400 + 3600);
            check(RedditCommunity.find(outside, current, index, now) == null, "Check publication window");
            String twin = older().replace("1abcd23", "3abcd45");
            remember(folder, current + twin);
            check(RedditCommunity.find(viewer, current, index, now) == null, "No choice between stored twins");
            check(RedditCommunity.find(viewer, current + older() + twin, index, now) == null,
                "No choice between visible twins");
            String removed = older().replace("&quot;promoted&quot;:false", "&quot;promoted&quot;:true");
            remember(folder, current + removed + removed.replace("1abcd23", "3abcd45"));
            check(RedditCommunity.find(viewer, current, index, now) == null, "Removed IDs are evicted");
            remember(folder, current + older());
            check(RedditCommunity.find(viewer, current, index, now + 15 * 86400) == null, "Expired ID");
            Files.write(file.toPath(), "broken|metadata\n".getBytes(StandardCharsets.US_ASCII));
            check(RedditCommunity.find(viewer, current, index, now) == null, "Damaged metadata");
            check(RedditCommunity.find(viewer, current + older(), new RedditPostIndex(file), now) != null,
                "No storage still permits a live match");
            history(folder, now, current, detail);
            ages();
            System.out.println("RedditPostIndexTest passed");
        } finally {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(directory.toPath());
            Files.deleteIfExists(folder.toPath());
        }
    }
}
