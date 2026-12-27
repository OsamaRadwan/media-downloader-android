package com.codex.mediadownloader;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Independent evidence from just the selected Reddit card or viewer. No nodes or caption links. */
final class RedditSelection {
    enum Kind { PHOTO, VIDEO, GALLERY }

    private static final Pattern COMMUNITY = Pattern.compile("(?i)/r/([a-z0-9_]{2,32})/");
    private static final Pattern FEED = Pattern.compile(
        "(?is)^From (?:r/)?([a-z0-9_]{2,32}), Posted ([0-9]{1,3}) (minute|hour|day|week|month|year)s? ago, " +
        "(.{1,600}), ([0-9]{1,9}) upvotes?, [0-9]{1,9} comments?(?:, Reposted [0-9]{1,9} times?)?$");
    private static final Pattern HANDLE = Pattern.compile("(?i)[a-z0-9_-]{2,32}");
    private static final Pattern KEY = Pattern.compile("[0-9a-f]{64}");
    final String community;
    final Kind kind;
    private final String titleKey, creatorKey;
    private final long earliest, latest;
    private final int score, aspect;

    private RedditSelection(String community, Kind kind, String titleKey, String creatorKey,
                            long earliest, long latest, int score, int aspect) {
        this.community = community.toLowerCase(Locale.ROOT);
        this.kind = kind;
        this.titleKey = titleKey;
        this.creatorKey = creatorKey;
        this.earliest = earliest;
        this.latest = latest;
        this.score = score;
        this.aspect = aspect;
    }

    static String community(String link) {
        URI uri = PublicLink.https(link, 4096);
        if (uri == null || !"www.reddit.com".equalsIgnoreCase(uri.getHost()) &&
            !"reddit.com".equalsIgnoreCase(uri.getHost())) return "";
        Matcher match = COMMUNITY.matcher(uri.getRawPath());
        return match.lookingAt() ? match.group(1).toLowerCase(Locale.ROOT) : "";
    }

    static RedditSelection viewer(String community, String title, String creator, Kind kind) {
        if (kind == null || community == null || !community.matches("(?i)[a-z0-9_]{2,32}") ||
            creator == null || !HANDLE.matcher(creator).matches() || "deleted".equalsIgnoreCase(creator) ||
            !complete(title)) return null;
        return new RedditSelection(community, kind, key(title), key(creator.toLowerCase(Locale.ROOT)), 0, 0, -1, 0);
    }

    static RedditSelection feed(String label, Kind kind, long capturedSeconds) {
        return feed(label, kind, capturedSeconds, 0, 0);
    }

    static RedditSelection feed(String label, Kind kind, long capturedSeconds, int width, int height) {
        if (label == null || label.length() > 1024 || capturedSeconds < 1_000_000_000L ||
            capturedSeconds > 9_999_999_999L) return null;
        Matcher m = FEED.matcher(label);
        if (!m.matches()) return null;
        String title = m.group(4);
        if (kind == Kind.GALLERY && title.endsWith(", Image gallery"))
            title = title.substring(0, title.length() - ", Image gallery".length());
        if (title.endsWith(", Video") && (kind == null || kind == Kind.VIDEO)) {
            kind = Kind.VIDEO;
            title = title.substring(0, title.length() - ", Video".length());
        }
        if (kind == null || !complete(title)) return null;
        // A feed card omits the author. Require the complete title, a publication window
        // anchored at capture, the media kind and independent card evidence.
        String unit = m.group(3).toLowerCase(Locale.ROOT);
        int count = Integer.parseInt(m.group(2));
        long earliest, latest;
        if ("month".equals(unit) || "year".equals(unit)) {
            // Anchor the interval at capture, including month ends and leap years.
            ZonedDateTime at = Instant.ofEpochSecond(capturedSeconds).atZone(ZoneOffset.UTC);
            int step = "year".equals(unit) ? 12 : 1;
            latest = at.minusMonths(count * step).toEpochSecond();
            earliest = at.minusMonths((count + 1) * step).toEpochSecond();
        } else {
            int seconds = unit.equals("minute") ? 60 : unit.equals("hour") ? 3600 :
                unit.equals("week") ? 604800 : 86400;
            latest = capturedSeconds - (long) count * seconds;
            earliest = latest - seconds;
        }
        if (earliest < 1_000_000_000L) return null;
        // A cropped portrait or banner does not establish the original aspect ratio.
        int ratio = kind == Kind.PHOTO && width >= 240 && height >= 120 ?
            Math.round(1000f * width / height) : 0;
        return new RedditSelection(m.group(1), kind, key(title), "",
            earliest - 120, latest + 120, Integer.parseInt(m.group(5)),
            ratio > 755 && ratio < 1990 ? ratio : 0);
    }

    boolean matchesTitle(String title) {
        return complete(title) && titleKey.equals(key(title));
    }

    /** Candidate IDs are useful only with independent evidence from the current tap. */
    boolean matchesPrior(String titleFingerprint, String creatorFingerprint, long published) {
        if (!titleKey.equals(titleFingerprint) || published <= 0) return false;
        return !creatorKey.isEmpty() ? creatorKey.equals(creatorFingerprint) :
            published >= earliest && published <= latest;
    }

    static String creatorFingerprint(String creator) {
        return creator != null && HANDLE.matcher(creator).matches() && !"deleted".equalsIgnoreCase(creator) ?
            key(creator.toLowerCase(Locale.ROOT)) : "";
    }

    boolean matchesDetails(String creator, long published, int votes) {
        if (creator == null || !HANDLE.matcher(creator).matches() || published <= 0) return false;
        if (!creatorKey.isEmpty()) return creatorKey.equals(key(creator.toLowerCase(Locale.ROOT)));
        // Reddit rounds votes independently on the two surfaces. Votes never select a post.
        return published >= earliest && published <= latest && (aspect != 0 || scoreAgrees(votes));
    }

    boolean scoreAgrees(int votes) {
        return !creatorKey.isEmpty() || votes >= 0 && Math.abs((long) score - votes) <= Math.max(4, score / 8);
    }

    boolean shapeAgrees(double ratio) {
        return aspect != 0 && Math.abs(1000 * ratio - aspect) <= Math.max(4, aspect * 0.005);
    }

    boolean applies(PublicLink link) {
        return link != null && link.source == PublicSource.REDDIT && link.needsRedirect() &&
            community.equals(community(link.url));
    }

    String encode() {
        return "1|" + community + "|" + kind + "|" + titleKey + "|" + creatorKey + "|" +
            earliest + "|" + latest + "|" + score + "|" + aspect;
    }

    static RedditSelection decode(String saved) {
        if (saved == null || saved.length() < 70 || saved.length() > 230) return null;
        String[] p = saved.split("\\|", -1);
        if (p.length != 8 && p.length != 9 || !"1".equals(p[0]) || !p[1].matches("[a-z0-9_]{2,32}") ||
            !KEY.matcher(p[3]).matches()) return null;
        try {
            long from = Long.parseLong(p[5]), to = Long.parseLong(p[6]);
            int votes = Integer.parseInt(p[7]);
            if (p[4].isEmpty() ? from <= 0 || to < from || !validInterval(to - from) || votes < 0 :
                !KEY.matcher(p[4]).matches() || from != 0 || to != 0 || votes != -1) return null;
            int ratio = p.length == 8 ? 0 : Integer.parseInt(p[8]);
            if (ratio != 0 && (ratio <= 755 || ratio >= 1990 || !p[4].isEmpty() || !p[2].equals("PHOTO"))) return null;
            return new RedditSelection(p[1], Kind.valueOf(p[2]), p[3], p[4], from, to, votes, ratio);
        } catch (IllegalArgumentException malformed) { return null; }
    }

    private static boolean validInterval(long span) {
        if (span <= 86640) return true; // previously persisted minute, hour and day windows
        long period = span - 240;
        if (period % 86400 != 0) return false;
        long days = period / 86400;
        return days == 7 || (days >= 28 && days <= 31) || days == 365 || days == 366;
    }

    static boolean complete(String title) {
        if (title == null || title.length() > 600) return false;
        String text = title.trim();
        return !text.isEmpty() && !text.endsWith("…") && !text.endsWith("...") &&
            !text.equalsIgnoreCase("[removed]") && !text.equalsIgnoreCase("[deleted]");
    }

    static String key(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
            .replace('\u00a0', ' ').trim().replaceAll("\\s+", " ");
        try {
            byte[] raw = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : raw) out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
