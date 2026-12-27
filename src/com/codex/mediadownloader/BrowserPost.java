package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;

/** Immutable identity for one public document. Never use a player URL as a post identity. */
final class BrowserPost {
    final String url, key, platform, id;
    final PublicLink link;

    private BrowserPost(String url, String key, PublicLink link) {
        this.url = url;
        this.key = key;
        this.link = link;
        platform = key.substring(0, key.indexOf(':'));
        id = key.substring(key.lastIndexOf(':') + 1);
    }

    static BrowserPost from(String input) throws IOException {
        URI uri = PublicLink.https(input, 8192);
        if (uri == null) throw invalid();
        PublicLink post = PublicLink.parse(input);
        if (post != null) {
            if (post.unresolved && !post.needsRedirect() || post.redditComment() ||
                post.source == PublicSource.REDDIT && post.id.contains("_")) throw invalid();
            return new BrowserPost(post.readUrl(), post.key(), post);
        }
        FacebookLinks.Link fb = FacebookLinks.parse(input);
        if (fb != null && fb.kind == FacebookLinks.Kind.SHORT)
            return new BrowserPost(fb.url, fb.key(), null);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        // A metadata permalink can point at a different front end. Retain the actual
        // verified public read origin and route. Never carry the share query into a read.
        if (!RedNoteLinks.postId(input).isEmpty()) {
            String address="https://"+host+path;
            return new BrowserPost(address,DownloadIdentity.fromUrl(address),null);
        }
        if (RedNoteLinks.isShortLink(input) ||
            (host.equals("vm.tiktok.com") || host.equals("vt.tiktok.com")) &&
                path.matches("/[A-Za-z0-9_-]{5,64}/?") ||
            host.equals("www.tiktok.com") && path.matches("/t/[A-Za-z0-9_-]{5,64}/?")) {
            String shortLink = "https://" + host + path;
            return new BrowserPost(shortLink, DownloadIdentity.fromUrl(shortLink), null);
        }
        String clean = SourcePostUrl.forMetadata(input);
        String key = DownloadIdentity.fromUrl(clean);
        if ("m.youtube.com".equals(host) && key.startsWith("youtube:id:"))
            clean=clean.replace("https://www.youtube.com/","https://m.youtube.com/");
        if ((!key.contains(":id:") && !key.startsWith("instagram:post:")) ||
            FacebookLinks.isStory(clean)) throw invalid();
        return new BrowserPost(clean, key, null);
    }

    boolean alias() { return key.contains(":link:"); }

    // Only the one explicitly shared Story is eligible for a rendered lookup.
    static BrowserPost exactStory(String input) throws IOException {
        String clean = SourcePostUrl.forMetadata(input);
        String key = DownloadIdentity.fromUrl(clean);
        if (key.startsWith("instagram:story:") || FacebookLinks.isStory(clean) ||
                key.startsWith("tiktok:id:")) return new BrowserPost(clean, key, null);
        throw invalid();
    }

    BrowserPost redirect(String location) throws IOException {
        if (location == null || location.isEmpty() || location.length() > 8192) throw invalid();
        BrowserPost next;
        try { next = from(URI.create(url).resolve(location).toString()); }
        catch (IllegalArgumentException bad) { throw invalid(); }
        // A RedNote short hostname can change during canonicalization. Its complete
        // opaque path must stay identical. No other intermediate alias is evidence.
        boolean sameShort=alias() && next.alias() && "rednote".equals(platform) && key.equals(next.key);
        if (!platform.equals(next.platform) || next.alias() && !sameShort || !alias() && !matches(next.url))
            throw invalid();
        return next;
    }

    boolean matches(String other) {
        if (alias() || other == null || other.isEmpty() || other.length() > 8192) return false;
        try {
            BrowserPost actual = from(URI.create(url).resolve(other).toString());
            if (!key.equals(actual.key)) return false;
            if (link != null && link.source == PublicSource.THREADS && !link.author.isEmpty() &&
                !actual.link.author.isEmpty() && !link.author.equalsIgnoreCase(actual.link.author)) return false;
            return true;
        } catch (IllegalArgumentException | IOException bad) { return false; }
    }

    // Some Threads pages name the exact post in metadata but omit the handle. This
    // metadata cannot be navigated or authorize a loose preview. A separate item ID is required.
    boolean unnamedThreadsReference(String value) {
        if (link==null || link.source!=PublicSource.THREADS || value==null) return false;
        URI ref=PublicLink.https(value,512);
        if (ref==null || ref.getRawQuery()!=null || ref.getRawFragment()!=null ||
            !ref.getHost().matches("(?i)(?:www\\.)?threads\\.(?:net|com)")) return false;
        String path="/@/post/"+id;
        return path.equals(ref.getRawPath()) || (path+"/").equals(ref.getRawPath());
    }

    // Instagram can repeat a canonical album address in og:url with its owner's
    // handle prefixed. This is a claim to check against the embedded album,
    // never an accepted URL for requests, redirects, Stories or navigation.
    String instagramAlbumAuthor(String address) {
        if (!key.startsWith("instagram:post:")) return "";
        URI meta = PublicLink.https(address, 512);
        URI canonical = URI.create(url);
        if (meta == null || meta.getRawQuery() != null || meta.getRawFragment() != null ||
            !canonical.getHost().equalsIgnoreCase(meta.getHost())) return "";
        String path = meta.getRawPath();
        int split = path.indexOf('/', 1);
        if (split < 2 || split > 31 || !path.substring(split).equals(canonical.getRawPath())) return "";
        String author = path.substring(1, split);
        if (author.startsWith(".") || author.endsWith(".") || author.contains("..") ||
            !author.matches("[A-Za-z0-9._]+")) return "";
        return author;
    }

    String mediaId() throws Exception {
        return "instagram".equals(platform) && key.startsWith("instagram:post:") ?
            InstagramResolver.idFromShortcode(id) : id;
    }

    boolean permits(String address, boolean video) {
        URI uri = PublicLink.https(address, 16384);
        if (uri == null || alias() || uri.getRawFragment() != null || uri.getRawPath().length() < 2)
            return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath().toLowerCase(Locale.ROOT);
        if (path.endsWith(".m3u8") || path.endsWith(".mpd") || path.endsWith(".ts") ||
            path.endsWith(".m4s") || path.endsWith(".html") || path.endsWith(".svg")) return false;
        if (link != null) {
            if (!link.permitsMedia(address)) return false;
            switch (link.source) {
                case BLUESKY: return BlueskyBlob.identity(uri).startsWith(link.author + "/");
                case NINEGAG: return id.equals(NineGagResolver.assetId(uri));
                case REDDIT: return host.equals(video ? "v.redd.it" : "i.redd.it");
                case X: return host.equals(video ? "video.twimg.com" : "pbs.twimg.com");
                case SNAPCHAT: return video;
                default: return true;
            }
        }
        switch (platform) {
            case "facebook": return FacebookLinks.mediaHost(address);
            case "instagram": return host.endsWith(".cdninstagram.com") || host.endsWith(".fbcdn.net");
            case "tiktok": return host.endsWith(".tiktokcdn.com") || host.endsWith(".tiktokcdn-us.com") ||
                host.endsWith(".tiktokv.com") || host.endsWith(".tiktokcdn-eu.com");
            case "rednote": return host.endsWith(".rednotecdn.com") || host.endsWith(".xhscdn.com");
            case "youtube":
                YouTubeLinks page = YouTubeLinks.parse(url);
                return page != null && (video ? !page.post && YouTubeVideo.streamUrl(address) :
                    page.post && (host.equals("yt3.ggpht.com") || host.equals("yt3.googleusercontent.com") ||
                        host.equals("lh3.googleusercontent.com")) && uri.getRawQuery() == null &&
                        uri.getRawPath().matches("/[A-Za-z0-9_-]{12,2048}=s0"));
            default: return false;
        }
    }

    static IOException invalid() { return new IOException("No verified public post for browser recovery"); }
}
