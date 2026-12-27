package com.codex.mediadownloader;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import static com.codex.mediadownloader.PublicSourcesTest.*;

public final class RedNotePublicPageTest {
    static final String ID = "6ae306f60000000007038cbf";
    static final String POST = "https://www.rednote.com/discovery/item/" + ID;
    static final String ALIAS = "https://xhslink.com/o/AbCdEf123";
    static final String OTHER = "https://xhslink.cn/o/AbCdEf123";
    static final String PIC = "https://sns-img.rednotecdn.com/photo.jpg";
    static final String DATA = "<script>window.__INITIAL_STATE__={\"noteData\":{\"data\":{\"noteData\":{" +
        "\"noteId\":\"" + ID + "\",\"imageList\":[{\"url\":\"" + PIC + "\"}]}}}}</script>";

    public static void main(String[] args) throws Exception {
        check(RedNoteLinks.cleanShort(ALIAS + "?share_token=private#frag").equals(ALIAS) &&
            RedNoteLinks.otherShortHost(ALIAS).equals(OTHER) && RedNoteLinks.otherShortHost(OTHER).equals(ALIAS),
            "Use only the identical, case-sensitive short code");
        for (String wrong : new String[]{ALIAS.replace("/o/", "/%6f/"), ALIAS.replace(".com", ".com.test"),
                ALIAS.replace("https:", "http:"), ALIAS.replace("xhslink", "user@xhslink"),
                ALIAS.replace(".com", ".com:8443"), ALIAS + "/../../another", POST})
            check(RedNoteLinks.otherShortHost(wrong).isEmpty(), "No alternate host for untrusted input");
        for (boolean com : new boolean[]{true, false}) {
            List<Response> calls = new ArrayList<>();
            StringBuilder events = new StringBuilder();
            String primary = com ? ALIAS : OTHER;
            String secondary = com ? OTHER : ALIAS;
            StreamResolver.Result result = RedNoteResolver.resolve(primary + "?share_token=private",
                (component, detail) -> events.append(detail), "", url -> {
                    int n = calls.size();
                    String dest = POST + "?req=publicNote";
                    check(n < 3 && url.toString().equals(n == 0 ? primary : n == 1 ? secondary : dest),
                        "Same short ID, then the signed destination supplied by the provider");
                    Response response = new Response(url, n == 2 ? 200 : 302, DATA, dest);
                    if (n == 0) response.failure = new SocketTimeoutException("timed out");
                    calls.add(response);
                    return response;
                });
            check(calls.size() == 3 && calls.get(0).getConnectTimeout() < 5000 &&
                calls.get(0).closed && calls.get(1).closed && calls.get(2).closed,
                "Short connections are bounded and closed");
            check(result.videoId.equals(ID) && result.pageUrl.equals(POST) &&
                result.photos.get(0).urls.get(0).equals(PIC), "Exact note after transient failure");
            check(!events.toString().contains("private") && !events.toString().contains("publicNote") &&
                !events.toString().contains("AbCdEf123"), "Diagnostics omit user and redirect parameters");
        }
        int[] attempts = {0};
        StreamResolver.Result retry = RedNoteResolver.resolve(ALIAS, null, ID, url -> {
            if (++attempts[0] < 3) throw new java.net.ConnectException("unreachable");
            check(url.toString().equals(POST), "Use verified identity after both short-link hosts time out");
            return new Response(url, 200, DATA, null);
        });
        check(attempts[0] == 3 && retry.videoId.equals(ID), "Known post survives short-link outage");
        attempts[0] = 0;
        rejects(() -> RedNoteResolver.resolve(ALIAS, null, "", url -> {
            attempts[0]++;
            throw new SocketTimeoutException();
        }));
        check(attempts[0] == 2, "No guessed permalink for a new job");
        for (int status : new int[]{401, 403, 429, 503}) {
            attempts[0] = 0;
            rejects(() -> RedNoteResolver.resolve(ALIAS, null, ID, url -> {
                attempts[0]++;
                return new Response(url, status, "", null);
            }));
            check(attempts[0] == 1, "Never retry an HTTP refusal on another domain");
        }
        for (String location : new String[]{ALIAS, POST.replace(ID, "00112233445566778899aabb"),
                "https://notrednote.test/o/AbCdEf123", "https://www.rednote.com/login"}) {
            attempts[0] = 0;
            rejects(() -> RedNoteResolver.resolve(ALIAS, null, ID, url -> {
                attempts[0]++;
                return new Response(url, 302, "", location);
            }));
            check(attempts[0] == 1, "No loop, unexpected domain, or foreign post");
        }
        attempts[0] = 0;
        rejects(() -> RedNoteResolver.resolve(ALIAS, null, "", url -> {
            if (++attempts[0] == 1) throw new SocketTimeoutException();
            return new Response(url, 200, DATA, null);
        }));
        check(attempts[0] == 2, "Alternate must point to a verified post route");
        System.out.println("RedNotePublicPageTest passed");
    }
}
