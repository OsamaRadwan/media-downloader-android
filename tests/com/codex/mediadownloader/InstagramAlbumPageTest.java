package com.codex.mediadownloader;

public final class InstagramAlbumPageTest {
    public static void main(String[] args) throws Exception {
        InstagramAlbumPage.requireComplete(20, -1, false); // Legacy embed without a total.
        InstagramAlbumPage.requireComplete(4, 4, false);
        rejects(3, 4, false, "reported fourth item missing");
        rejects(3, 3, true, "pagination still has another page");
        rejects(0, -1, false, "empty carousel");
        rejects(101, -1, false, "oversized carousel");
        check(InstagramVisibleAlbum.count("1/10") == 10, "visible index total");
        check(InstagramVisibleAlbum.count("Photo 2 of 10 by Cart") == 10,
            "visible image description total");
        check(InstagramVisibleAlbum.count("Photo 1 of 3 by Creator, Liked by others, 9 comments") == 3,
            "nested carousel on the HMD");
        check(InstagramVisibleAlbum.count("Video 2 of 3 by Creator\n" +
            new String(new char[240]).replace('\0', 'x')) == 3,
            "long description after an exact count");
        check(InstagramVisibleAlbum.count("Photo 1 of 303 by Creator") == 0,
            "do not take the leading digits of an invalid count");
        check(InstagramVisibleAlbum.count("Photo 1 of 3rd") == 0, "not a complete number");
        check(InstagramVisibleAlbum.count("100/100") == 100, "bounded future total");
        check(InstagramVisibleAlbum.count("11/10") == 0, "impossible index");
        check(InstagramVisibleAlbum.count("1/101") == 0, "oversized total");
        check(InstagramVisibleAlbum.count("Liked by 1/10") == 0, "unrelated text");
        check(!InstagramVisibleAlbum.matchesResolved(10, 1), "public single is incomplete");
        check(InstagramVisibleAlbum.matchesResolved(10, 10), "complete public carousel");
        check(InstagramVisibleAlbum.matchesResolved(0, 1), "unobserved total");
        System.out.println("Instagram album page tests passed");
    }

    private static void check(boolean success, String caseName) {
        if (!success) throw new AssertionError(caseName);
    }

    private static void rejects(int received, int reported, boolean more, String caseName) {
        try { InstagramAlbumPage.requireComplete(received, reported, more); }
        catch (Exception expected) { return; }
        throw new AssertionError(caseName);
    }
}
