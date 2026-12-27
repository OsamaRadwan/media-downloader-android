package com.codex.mediadownloader;

import java.io.IOException;

final class PublicResolver {
    private PublicResolver() { }

    static StreamResolver.Result resolve(String link, StreamResolver.Trace trace) throws Exception {
        return resolve(link, trace, null);
    }

    static StreamResolver.Result resolve(String link, StreamResolver.Trace trace,
                                         RedditResolver.Renderer browser) throws Exception {
        return resolve(link, trace, browser, null, null);
    }

    static StreamResolver.Result resolve(String link, StreamResolver.Trace trace,
                                         RedditResolver.Renderer browser, RedditSelection selection,
                                         RedditPostIndex redditIndex) throws Exception {
        PublicLink item = PublicLink.parse(link);
        if (item == null) throw new IOException("Unsupported public post link");
        PublicRequest client = new PublicRequest(NetworkRouteStore::open);
        client.traceTo(trace);
        if (item.source != PublicSource.REDDIT) item = client.expand(item);
        StreamResolver.Result result;
        switch (item.source) {
            case KWAI: result = KwaiResolver.resolve(item, client); break;
            case LIKEE: result = LikeeResolver.resolve(item, client); break;
            case PINTEREST: result = PinterestResolver.resolve(item, client); break;
            case THREADS: result = ThreadsResolver.resolve(item, client); break;
            case X: result = XResolver.resolve(item, client); break;
            case DOUYIN: result = DouyinResolver.resolve(item, client); break;
            case WEIBO: result = WeiboResolver.resolve(item, client); break;
            case BLUESKY: result = BlueskyResolver.resolve(item, client); break;
            case REDDIT: result = RedditResolver.resolve(item, client, browser, selection, redditIndex); break;
            case SNAPCHAT: result = SpotlightResolver.resolve(item, client); break;
            case NINEGAG: result = NineGagResolver.resolve(item, client); break;
            default: throw new IOException("Unsupported public post source");
        }
        validate(item, result, 0);
        if (trace != null) trace.event(item.source.platform + ".resolved",
            "items=" + Math.max(1, result.albumItems.size()) + " streams=" + result.candidates.size() +
            " dated=" + (result.publishTimeSeconds > 0));
        return result;
    }

    static void validate(PublicLink item, StreamResolver.Result result, int expected) throws IOException {
        PublicLink page = PublicLink.parse(result.pageUrl);
        if (item == null || page == null || page.unresolved || item.source != page.source ||
            !item.source.platform.equals(result.platform) || !page.id.equals(result.videoId) ||
            !item.unresolved && !item.id.equals(page.id) ||
            item.source == PublicSource.BLUESKY && item.unresolved &&
                (!item.author.equalsIgnoreCase(result.profileName) || !page.url.endsWith("/post/" + item.id)))
            throw new IOException("The resolved media does not match the selected post");
        if (expected > 1 && expected != result.albumItems.size())
            throw new IOException(item.source.name + " did not provide all the visible post items");
    }
}
