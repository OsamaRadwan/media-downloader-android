package com.codex.mediadownloader;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** A small private index of Reddit listing rows. A hit is a candidate, never permission to transfer. */
final class RedditPostIndex {
    private static final long KEEP_SECONDS = 14L * 86400;
    private static final int MAX_COMMUNITIES = 32, MAX_POSTS = 192;
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern POST = Pattern.compile("[a-z0-9]{4,12}");
    private final File directory;
    private final History history;

    interface History {
        List<Row> matches(RedditSelection selection, long now);
    }

    RedditPostIndex(File cache) {
        this(cache, null);
    }

    RedditPostIndex(File cache, History history) {
        directory = new File(cache, "reddit-post-ids-v1");
        this.history = history;
    }

    static final class Row {
        final String id, titleKey, authorKey;
        final long published, seen;

        private Row(String id, String titleKey, String authorKey, long published, long seen) {
            this.id = id;
            this.titleKey = titleKey;
            this.authorKey = authorKey;
            this.published = published;
            this.seen = seen;
        }

        static Row from(String id, String title, String author, long published, long now) {
            if (id == null || !POST.matcher(id).matches() || !RedditSelection.complete(title) ||
                published < 1_000_000_000L || published > now + 120) return null;
            String hash = RedditSelection.creatorFingerprint(author);
            return hash.isEmpty() ? null : new Row(id, RedditSelection.key(title), hash, published, now);
        }

        /** A successful job must have two consistent post links. A past short link proves nothing. */
        static Row saved(RedditSelection selection, String shareUrl, String sourceUrl, String id,
                         String title, String author, long published, long now) {
            if (!selection.matchesTitle(title)) return null;
            PublicLink post = PublicLink.parse(shareUrl);
            if (post == null || post.source != PublicSource.REDDIT || post.needsRedirect() ||
                post.redditComment() || !post.id.equals(id) || !post.url.equals(sourceUrl) ||
                !selection.community.equals(RedditSelection.community(post.readUrl()))) return null;
            Row row = from(id, title, author, published, now);
            return row != null && selection.matchesPrior(row.titleKey, row.authorKey, published) ? row : null;
        }

        String line() {
            return id + "|" + titleKey + "|" + authorKey + "|" + published + "|" + seen;
        }

        static Row parse(String line, long now) {
            if (line.length() > 180) return null;
            String[] parts = line.split("\\|", -1);
            if (parts.length != 5 || !POST.matcher(parts[0]).matches() ||
                !HASH.matcher(parts[1]).matches() || !HASH.matcher(parts[2]).matches() ||
                !parts[3].matches("[0-9]{10}") || !parts[4].matches("[0-9]{10}")) return null;
            long published = Long.parseLong(parts[3]), seen = Long.parseLong(parts[4]);
            return published < 1_000_000_000L || published > seen + 120 || seen > now + 120 ||
                now - seen >= KEEP_SECONDS ? null : new Row(parts[0], parts[1], parts[2], published, seen);
        }
    }

    static final class Matches {
        Row candidate;
        boolean conflict, fromHistory;

        void add(Row row, boolean saved) {
            if (candidate == null) {
                candidate = row;
                fromHistory = saved;
            } else if (!candidate.id.equals(row.id) || !candidate.authorKey.equals(row.authorKey) ||
                       candidate.published != row.published) conflict = true;
        }
    }

    /** Only rows from one complete, validated listing enter the index. Never keep URLs or raw text. */
    Matches observe(RedditSelection selection, List<Row> fresh, List<String> visibleIds,
                    long now, boolean missing) {
        Matches matches = new Matches();
        synchronized (RedditPostIndex.class) {
            try {
                File file = new File(directory, RedditSelection.key(selection.community));
                Map<String, Row> merged = new LinkedHashMap<>();
                for (Row row : fresh) merged.put(row.id, row);
                for (Row row : read(file, now)) {
                    // A newer listing can retract a post or change its title. Never resurrect that ID.
                    if (visibleIds.contains(row.id)) continue;
                    if (selection.matchesPrior(row.titleKey, row.authorKey, row.published)) matches.add(row, false);
                    if (merged.size() < MAX_POSTS) merged.put(row.id, row);
                }
                if (directory.isDirectory() || directory.mkdirs()) save(file, merged.values(), now);
            } catch (IOException | SecurityException unavailable) {
                // Cache eviction, read-only storage and low space never prevent ordinary resolution.
            }
        }
        // Read existing records only on a listing miss, off the UI thread and outside the cache lock.
        // Never copy history into the cache. Clearing history must also clear this source of evidence.
        if (missing && history != null && !matches.conflict) {
            for (Row row : history.matches(selection, now)) {
                if (!visibleIds.contains(row.id)) matches.add(row, true);
                if (matches.conflict) break;
            }
        }
        return matches;
    }

    private static List<Row> read(File file, long now) throws IOException {
        ArrayList<Row> rows = new ArrayList<>();
        if (!file.isFile() || file.length() > MAX_POSTS * 182L) return rows;
        try (BufferedReader in = Files.newBufferedReader(file.toPath(), StandardCharsets.US_ASCII)) {
            String line;
            while ((line = in.readLine()) != null && rows.size() < MAX_POSTS) {
                Row row = Row.parse(line, now);
                if (row != null) rows.add(row);
            }
        }
        return rows;
    }

    private void save(File file, Iterable<Row> rows, long now) throws IOException {
        File temp = new File(directory, "writing");
        try {
            try (BufferedWriter out = Files.newBufferedWriter(temp.toPath(), StandardCharsets.US_ASCII)) {
                for (Row row : rows) {
                    out.write(row.line());
                    out.newLine();
                }
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            temp.delete();
        }
        File[] files = directory.listFiles(f -> HASH.matcher(f.getName()).matches() && f.isFile());
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = 0; i < files.length; i++) {
            if (i >= MAX_COMMUNITIES || now - files[i].lastModified() / 1000 >= KEEP_SECONDS) files[i].delete();
        }
    }
}
