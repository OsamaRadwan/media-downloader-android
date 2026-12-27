package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.List;

/** Controlled identifiers only. These URLs are never sent to a real service. */
final class PageExamples {
    static final String DID="did:plc:abcdefghijklmnopqrstuvwx";
    static final String FB="https://video.xx.fbcdn.net/test/";
    static final String IG="https://media.cdninstagram.com/";
    static final String TT="https://v.tiktokcdn.com/";
    final String platform, page, photo, video;
    final boolean story, album;
    private PageExamples(String platform,String page,String photo,String video,boolean album,boolean story) {
        this.platform=platform;this.page="https://"+page;this.photo=photo;this.video=video;
        this.album=album;this.story=story;
    }
    private static PageExamples post(String platform,String page,String photo,String video,boolean album) {
        return new PageExamples(platform,page,photo,video,album,false);
    }
    private static PageExamples story(String platform,String page,String photo,String video) {
        return new PageExamples(platform,page,photo,video,false,true);
    }
    PageTarget target(int count) throws Exception {
        return new PageTarget(story?BrowserPost.exactStory(page):BrowserPost.from(page),count,story);
    }
    static List<PageExamples> all() throws Exception {
        List<PageExamples> cases=new ArrayList<>();
        cases.add(post("tiktok","www.tiktok.com/@sample/video/7312345678901234567","",TT+"high.mp4",false));
        cases.add(post("tiktok","www.tiktok.com/@sample/photo/7312345678901234568",TT+"first.png","",true));
        cases.add(post("instagram","www.instagram.com/p/DQEmdfkkSNE/",IG+"first.png",IG+"high.mp4",true));
        cases.add(post("rednote","www.rednote.com/discovery/item/600000000000000000000001",
            "https://sns.xhscdn.com/first.png","https://sns.xhscdn.com/stream/258/high.mp4",true));
        cases.add(post("facebook","www.facebook.com/Public.Page/posts/123456789123456/",FB+"first.png",FB+"high.mp4",true));
        cases.add(post("youtube","www.youtube.com/shorts/AbcdEFGHijk","","https://media.googlevideo.com/videoplayback?itag=22",false));
        cases.add(post("youtube","www.youtube.com/post/Ugkx0123456789_abcdefghijklmnopq-XYZ",
            "https://yt3.ggpht.com/first123456789abc=s0","",true));
        cases.add(post("kwai","www.kwai.com/@sample/video/5217007328706437239","","https://v.kwai.net/high.mp4",false));
        cases.add(post("likee","likee.video/@author/video/7627102444256621106","","https://video.like.video/high.mp4",false));
        cases.add(post("pinterest","www.pinterest.com/pin/310000000123456789/","https://i.pinimg.com/originals/aa/first.png",
            "https://v1.pinimg.com/videos/high.mp4",false));
        cases.add(post("threads","www.threads.com/@sample/post/DQEmdfkkSNE",IG+"first.png",FB+"high.mp4",true));
        cases.add(post("x","x.com/sample/status/1200000000123456789","https://pbs.twimg.com/media/first.png",
            "https://video.twimg.com/ext/high.mp4",true));
        cases.add(post("douyin","www.douyin.com/video/7100000000123456789","https://p3-sign.douyinpic.com/first.png",
            "https://v.douyinvod.com/high.mp4",true));
        cases.add(post("weibo","m.weibo.cn/detail/5300000123456789","https://wx1.sinaimg.cn/large/first.png",
            "https://clip.weibocdn.com/high.mp4",true));
        cases.add(post("reddit","www.reddit.com/comments/abc123/","https://i.redd.it/first123456.png",
            "https://v.redd.it/source12/high.mp4",true));
        cases.add(post("snapchat","www.snapchat.com/spotlight/W7_OfflineMediaItem_123456789","","https://bolt-gcdn.sc-cdn.net/high.mp4",false));
        cases.add(post("ninegag","9gag.com/gag/abc1234","https://img-9gag-fun.9cache.com/photo/abc1234_700b.png",
            "https://img-9gag-fun.9cache.com/photo/abc1234_460sv.mp4",false));
        cases.add(post("bluesky","bsky.app/profile/"+DID+"/post/3n4purciuxk24",
            BlueskyBlob.url(DID,"bafkreibm6jg3ux5qumhcn2b3flc3tyu6dmlb4xa7u5bf44yegnrjhc4yeq"),
            BlueskyBlob.url(DID,"bafkreignfq7wxqtstmmdjevoaw5jhknlnzx2a2vbka7bk2cmzfbupsknzi"),true));
        cases.add(story("instagram","www.instagram.com/stories/sample/1234567890123456/",IG+"first.png",IG+"high.mp4"));
        cases.add(story("facebook","www.facebook.com/stories/654321/UzpfSVNDOjEyMzQ1Njc4OQ==/",FB+"first.png",FB+"high.mp4"));
        cases.add(story("tiktok","www.tiktok.com/@sample/video/7312345678901234569","",TT+"high.mp4"));
        cases.add(story("tiktok","www.tiktok.com/@sample/photo/7312345678901234570",TT+"first.png",""));
        return cases;
    }
}
