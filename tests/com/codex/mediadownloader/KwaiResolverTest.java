package com.codex.mediadownloader;

import static com.codex.mediadownloader.PublicSourcesTest.*;
import static com.codex.mediadownloader.PublicSource.KWAI;

public final class KwaiResolverTest {
    static final String ID = "5217007328706437238";
    static final String BASE = "https://www.kwai.com/@sample/video/" + ID;
    static final String URL = "https://v.kwai.net/video/main.mp4?signature=ephemeral";
    static final String PAGE = "<script>window.__NUXT__=(function(a,b,c,d,e,f){" +
        "a[0]={photo_id_str:\"5217007328706437239\",main_mv_urls:[{url:\"https://v.kwai.net/wrong.mp4\"}]};" +
        "a[1]={photo_id:5217007328706437000,photo_id_str:b,user_id_str:\"12345\",kwai_id:\"alpha\"," +
        "timestamp:1700000000123,caption:\"{ #sample }\",private:c,transcode_manifest_info:{adaptationSet:[" +
        "{representation:[{url:\"https://v.kwai.net/low.mp4\",width:360,height:640}," +
        "{url:d,width:720,height:1280,avgBitrate:1530,backupUrl:[\"https://other.test/file\"]}]}]}," +
        "ext_params:{w:720,h:1280},main_mv_urls:[{url:d}]};return {data:a}}(Array(2),\"" + ID + "\",false,\"" +
        URL + "\",.214,void 0));</script>";

    public static void main(String[] args) throws Exception {
        PublicLink post = link(KWAI, BASE + "?token=x#anchor", BASE);
        link(KWAI, "https://www.kwai.com/embed/" + ID, "https://www.kwai.com/video/" + ID);
        PublicLink alias = link(KWAI, "https://k.kwai.com/test11?shareId=123", "https://k.kwai.com/test11");
        PublicRequest client = new PublicRequest(url -> url.getHost().equals("k.kwai.com")
            ? new Response(url, 302, "", BASE + "?uid=123")
            : new Response(url, 200, PAGE, null));
        StreamResolver.Result result = KwaiResolver.resolve(client.expand(alias), client);
        check(result.videoId.equals(ID) && result.pageUrl.equals(BASE) && result.accountId.equals("12345") &&
            result.profileName.equals("alpha") && result.publishTimeSeconds == 1700000000L, "Exact identity and metadata");
        check(result.candidates.size() == 1 && result.candidates.get(0).url.equals(URL) &&
            PublicPost.listedPixels(result.candidates) == 720L * 1280, "Highest listed video, no duplicates");
        PublicResolver.validate(post, result, 1);
        rejects(() -> PublicResolver.validate(post, result, 2));
        rejects(() -> KwaiResolver.parse(PublicLink.parse(BASE.replace(ID, "5217007328706437000")), PAGE));
        rejects(() -> KwaiResolver.parse(post, PAGE.replace(ID, "1234567890123456789")));
        rejects(() -> KwaiResolver.parse(post, PAGE.replace("private:c", "private:true")));
        rejects(() -> KwaiResolver.parse(post, PAGE.replace("v.kwai.net", "v.kwai.net.other.test")));
        rejects(() -> KwaiResolver.parse(post, PAGE.replace("void 0", "run()")));
        rejects(() -> KwaiResolver.parse(post, "<link rel=\"canonical\" href=\"" +
            BASE.replace(ID, "5555555555555555555") + "\">" + PAGE));
        for (String invalid : new String[] {BASE.replace("kwai.com", "kwai.com.unknown.test"),
            BASE.replace("www", "name@www"), BASE.replace(ID, "1"), BASE + "/comment", BASE.replace("https", "http")})
            check(PublicLink.parse(invalid) == null, "Invalid Kwai link");
        System.out.println("KwaiResolverTest passed");
    }
}
