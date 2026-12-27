package com.codex.mediadownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only the identity-bearing parts of a Facebook URL may leave the resolver. */
final class FacebookLinks {
    static final String ROOT = "https://www.facebook.com";
    enum Kind { VIDEO, PHOTO, POST, ALBUM, STORY, SHORT }

    private static final String NUMBER = "[1-9][0-9]{4,24}";
    private static final String POST = "(?:" + NUMBER + "|pfbid[A-Za-z0-9]{12,140})";
    private static final String OWNER = "[A-Za-z0-9_][A-Za-z0-9._-]{0,99}";
    private static final String TOKEN = "[A-Za-z0-9_-]{5,160}";
    private static final Pattern SHARE = Pattern.compile("/share/(?:[vrps]/)?" + TOKEN + "/?");
    private static final Pattern VIDEO = Pattern.compile("/(?:reels?|watch|(?:(" + OWNER +
        ")/)?videos(?:/[A-Za-z0-9._%~-]{1,300})?)/(" + NUMBER + ")/?");
    private static final Pattern PHOTO = Pattern.compile("/(?:(" + OWNER +
        ")/)?photos(?:/[A-Za-z0-9._%~-]{1,300})?/(" + NUMBER + ")/?");
    private static final Pattern POST_PATH = Pattern.compile("/(" + OWNER +
        ")/posts/(?:[A-Za-z0-9._%~-]{1,300}/)?(" + POST + ")/?");
    private static final Pattern GROUP = Pattern.compile("/groups/(" + OWNER +
        ")/(?:posts|permalink)/(" + POST + ")/?");
    private static final Pattern STORY = Pattern.compile("/stories/(" + OWNER +
        ")/(" + TOKEN + "={0,2})/?");
    private static final Pattern ALBUM = Pattern.compile("/(?:(" + OWNER +
        ")/)?(?:albums/|photos/a\\.)([1-9][0-9]{4,24})/?");

    static final class Link {
        final Kind kind;
        final String id, owner, url;
        Link(Kind kind, String id, String owner, String url) {
            this.kind = kind;
            this.id = id;
            this.owner = owner == null ? "" : owner;
            this.url = url;
        }
        String key() {
            return kind == Kind.SHORT ? "facebook:link:" + id : "facebook:id:" + id;
        }
    }

    private FacebookLinks() { }

    static boolean host(String host) {
        return "facebook.com".equalsIgnoreCase(host) || "www.facebook.com".equalsIgnoreCase(host) ||
            "m.facebook.com".equalsIgnoreCase(host) || "web.facebook.com".equalsIgnoreCase(host) ||
            "mobile.facebook.com".equalsIgnoreCase(host) || "fb.watch".equalsIgnoreCase(host) ||
            "www.fb.watch".equalsIgnoreCase(host);
    }

    static boolean mediaHost(String value) {
        if (value == null || value.length() > 16384) return false;
        try {
            URI u = new URI(value);
            if (!safe(u) || u.getRawFragment() != null || u.getRawPath().length() < 2) return false;
            String host = u.getHost().toLowerCase(Locale.ROOT);
            return host.endsWith(".fbcdn.net") || host.endsWith(".fbsbx.com");
        } catch (Exception ignored) { return false; }
    }

    private static boolean safe(URI u) {
        return "https".equalsIgnoreCase(u.getScheme()) && u.getRawUserInfo() == null &&
            u.getPort() == -1 && u.getHost() != null && u.getRawPath() != null;
    }

    static boolean accepts(String input) { return parse(input) != null; }
    static String clean(String input) {
        Link link = parse(input);
        return link == null ? "" : link.url;
    }
    static boolean isStory(String input) {
        Link link = parse(input);
        return link != null && (link.kind == Kind.STORY || link.url.startsWith(ROOT + "/share/s/"));
    }
    static boolean sameOwner(Link left, Link right) {
        // Facebook can switch between a profile's numeric ID and its name.
        if (left.owner.isEmpty() || right.owner.isEmpty() ||
            left.owner.equalsIgnoreCase(right.owner)) return true;
        return left.owner.matches("[0-9]+") != right.owner.matches("[0-9]+");
    }

    static boolean permitsDestination(Link source, Link next) {
        if (source.kind != Kind.SHORT) return false;
        if (source.id.startsWith("share/s/")) return next.kind == Kind.STORY;
        if (source.id.startsWith("share/p/"))
            return next.kind != Kind.STORY && next.kind != Kind.SHORT;
        if (source.id.startsWith("share/r/") || source.id.startsWith("share/v/") ||
            source.id.startsWith("watch/")) return next.kind == Kind.VIDEO ||
                next.kind == Kind.SHORT && (next.id.startsWith("share/r/") ||
                    next.id.startsWith("share/v/") || next.id.startsWith("watch/"));
        return true;
    }

    static boolean mediaId(String id) {
        return id != null && id.matches(TOKEN + "={0,2}");
    }

    static Link parse(String input) {
        if (input == null || input.length() > 8192) return null;
        try {
            URI u = new URI(input);
            if (!safe(u) || !host(u.getHost())) return null;
            String path = u.getRawPath();
            if (path.contains("..") || path.matches("(?i).*%(2f|5c|00|2e|25).*")) return null;
            if (u.getHost().toLowerCase(Locale.ROOT).endsWith("fb.watch")) {
                if (!path.matches("/" + TOKEN + "/?")) return null;
                String slug = path.replace("/", "");
                return new Link(Kind.SHORT, "watch/" + slug, "", "https://fb.watch/" + slug + "/");
            }
            if (SHARE.matcher(path).matches()) {
                path = path.replaceFirst("/$", "");
                return new Link(Kind.SHORT, path.substring(1), "", ROOT + path + "/");
            }
            Matcher m = VIDEO.matcher(path);
            if (m.matches()) return new Link(Kind.VIDEO, m.group(2), m.group(1),
                ROOT + path.replaceFirst("/$", "") + "/");
            if (path.matches("/(?:watch/?|video\\.php|watch/live/?)")) {
                String id = query(u, "v");
                if (id.matches(NUMBER)) return new Link(Kind.VIDEO, id, "", ROOT + "/watch/?v=" + id);
            }
            m = PHOTO.matcher(path);
            if (m.matches()) return photo(m.group(2), m.group(1));
            if (path.matches("/(?:photo/?|photo\\.php)")) {
                String id = query(u, "fbid");
                if (id.matches(NUMBER)) return photo(id, "");
            }
            m = POST_PATH.matcher(path);
            if (m.matches()) return post(m.group(1), m.group(2));
            m = GROUP.matcher(path);
            if (m.matches()) return new Link(Kind.POST, m.group(2), "",
                ROOT + "/groups/" + m.group(1) + "/posts/" + m.group(2) + "/");
            if (path.equals("/permalink.php") || path.equals("/story.php")) {
                String id = query(u, "story_fbid"), owner = query(u, "id");
                if (id.matches(POST) && owner.matches(OWNER)) return post(owner, id);
            }
            m = ALBUM.matcher(path);
            if (m.matches()) return album(m.group(2), m.group(1));
            if (path.matches("/media/set/?")) {
                String set = query(u, "set");
                if (set.matches("a\\." + NUMBER)) return album(set.substring(2), "");
            }
            m = STORY.matcher(path.replaceAll("(?i)%3d", "="));
            if (m.matches()) return new Link(Kind.STORY, m.group(2), m.group(1),
                ROOT + "/stories/" + m.group(1) + "/" + m.group(2) + "/");
        } catch (Exception ignored) { }
        return null;
    }

    /** Classify unsupported capture paths without logging URLs or user data. */
    static String describe(String input) {
        Link link = parse(input);
        if (link != null) return "kind=" + link.kind;
        try {
            URI uri = new URI(input);
            if (!host(uri.getHost())) return "outside_source";
            String[] paths = uri.getRawPath().split("/");
            String prefix = paths.length > 1 && paths[1].matches("stories|share|story\\.php|watch|reel|photo")
                ? paths[1] : "other";
            return "path=" + prefix + " segments=" + Math.max(0, paths.length - 1) +
                " query=" + (uri.getRawQuery() != null);
        } catch (Exception invalid) { return "invalid"; }
    }

    private static Link photo(String id, String owner) {
        return new Link(Kind.PHOTO, id, owner, ROOT + "/photo/?fbid=" + id);
    }

    private static Link post(String owner, String id) {
        return new Link(Kind.POST, id, owner, ROOT + "/" + owner + "/posts/" + id + "/");
    }

    private static Link album(String id, String owner) {
        return new Link(Kind.ALBUM, id, owner, ROOT + "/media/set/?set=a." + id);
    }

    /** Repeated identity parameters or encoded delimiters must never select a different item. */
    private static String query(URI uri, String name) {
        String value = "";
        if (uri.getRawQuery() == null) return value;
        boolean found = false;
        for (String pair : uri.getRawQuery().split("&")) {
            if (!pair.startsWith(name + "=")) continue;
            if (found) return "";
            found = true;
            value = pair.substring(name.length() + 1);
        }
        return value;
    }
}
