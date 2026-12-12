package com.codex.mediadownloader;

public final class RepresentativeVideoCardPolicyTest {
    public static void main(String[] args) {
        check(card("视频,连续7天暴雨露营！倾盆大雨,,别利切夫在极地", true,
            6, 193, 1074, 1049), "a labeled feed video is a representative post");
        check(card("Video, Camping in rain, Creator", true,
            6, 193, 1074, 1049), "the rule also accepts an English video card");
        check(!card("Video, upload a clip", true, 6, 193, 1074, 1049),
            "a creation action is not a labeled post");
        check(!card("Video, Camping in rain,", true, 6, 193, 1074, 1049),
            "a card without a creator is not a verified representative post");
        check(!card("视频,连续7天暴雨露营！倾盆大雨,,别利切夫在极地", false,
            6, 193, 1074, 1049), "the card must be clickable");
        check(!card("视频,连续7天暴雨露营！倾盆大雨,,别利切夫在极地", true,
            6, 193, 1074, 400), "a small toolbar item is not a feed card");
        check(!card("视频,连续7天暴雨露营！倾盆大雨,,别利切夫在极地", true,
            0, 0, 1080, 2400), "a full-window node is not a card");
        System.out.println("RepresentativeVideoCardPolicyTest passed");
    }

    private static boolean card(String label, boolean clickable,
                                int left, int top, int right, int bottom) {
        return RepresentativeVideoCardPolicy.eligible(label, true, clickable,
            left, top, right, bottom, 0, 0, 1080, 2400);
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
