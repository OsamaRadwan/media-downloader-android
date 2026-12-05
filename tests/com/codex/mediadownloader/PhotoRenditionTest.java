package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class PhotoRenditionTest {
    public static void main(String[] args) {
        String postId = "7667319413741276449";
        check(StreamResolver.directPostUrl(
            "https://www.tiktok.com/@creator/photo/" + postId + "?share_token=private",
            postId, true).equals("https://www.tiktok.com/@creator/photo/" + postId),
            "A direct photo link must stay on the photo route without share tokens");
        check(StreamResolver.directPostUrl(
            "https://vt.tiktok.com/shortcode/", postId, true).equals(
                "https://www.tiktok.com/@_/photo/" + postId),
            "A shortened photo link must use the photo route after its redirect is identified");
        check(StreamResolver.directPostUrl(
            "https://www.tiktok.com/@creator/video/" + postId, postId, false).equals(
                "https://www.tiktok.com/@creator/video/" + postId),
            "Video links must preserve their existing route");
        check(StreamResolver.directPostUrl(
            "https://www.tiktok.com/@creator/photo/7000000000000000000", postId, true).equals(
                "https://www.tiktok.com/@_/photo/" + postId),
            "A different post ID must not be used for follow-up page requests");
        String asset = "https://p16-sign.tiktokcdn.com/tos-useast5/photo123";
        List<StreamResolver.PhotoCandidate> baseline = new ArrayList<>();
        baseline.add(new StreamResolver.PhotoCandidate(1, 1080, 2140, Arrays.asList(
            asset + "~tplv-small.jpeg?x-signature=a&x-expires=1",
            asset + "~tplv-small.jpeg?x-signature=b&x-expires=1")));
        List<StreamResolver.PhotoCandidate> wide = Arrays.asList(
            new StreamResolver.PhotoCandidate(1, 2160, 4280, Arrays.asList(
                asset + "~tplv-large.jpeg?x-signature=c&x-expires=2",
                asset + "~tplv-large.jpeg?x-signature=d&x-expires=2")));
        check(StreamResolver.mergePhotoCandidates(baseline, wide) == 1,
            "A larger signed template must be counted once");
        check(baseline.get(0).urls.size() == 4 && baseline.get(0).width == 2160,
            "Both large mirrors and their listed dimensions must remain available");
        check(PhotoQuality.better(1500, 1500, 500000, 1080, 1350, 400000) &&
            !PhotoQuality.matchesAspect(1500, 1500, 1080, 1350) &&
            !PhotoQuality.matchesAspect(1080, 1440, 1080, 1350),
            "Square and 3:4 crops must not replace a listed 4:5 portrait photo");
        check(PhotoQuality.matchesAspect(1000, 1249, 1000, 1250) &&
            PhotoQuality.matchesAspect(1000, 1249, 1080, 1350) &&
            PhotoQuality.matchesAspect(4284, 5712, 1080, 1440) &&
            PhotoQuality.matchesAspect(1350, 1080, 1080, 1350) &&
            PhotoQuality.matchesAspect(1500, 1500, 0, 0),
            "Equivalent shapes, stored rotation, and missing listed dimensions remain eligible");
        check(PhotoQuality.matchesListed(1350, 1080, 1080, 1350) &&
            PhotoQuality.matchesListed(1001, 1249, 1000, 1250) &&
            !PhotoQuality.matchesListed(1080, 1349, 1080, 1350) &&
            !PhotoQuality.matchesListed(1500, 1500, 1080, 1350) &&
            !PhotoQuality.matchesListed(1500, 1500, 0, 0),
            "Downloads resolution label must use eligible aspect and total pixels");
        String redNoteAsset = "notes_pre_post/0123456789abcdef0123456789abcdef01234567";
        String redNoteUltraAsset = "note_pre_post_uhdr/0123456789abcdef0123456789abcdef01234567";
        String redNoteSpectrumAsset = "spectrum/0123456789abcdef0123456789abcdef01234567";
        check(RedNotePhotoPath.valid(redNoteAsset) &&
            RedNotePhotoPath.originalUrl(redNoteAsset).equals(
                "https://sns-img-hw.xhscdn.com/" + redNoteAsset) &&
            RedNotePhotoPath.valid(redNoteUltraAsset) &&
            RedNotePhotoPath.originalUrl(redNoteUltraAsset).equals(
                "https://sns-img-hw.xhscdn.com/" + redNoteUltraAsset) &&
            RedNotePhotoPath.valid(redNoteSpectrumAsset) &&
            RedNotePhotoPath.originalUrl(redNoteSpectrumAsset).equals(
                "https://sns-img-hw.xhscdn.com/" + redNoteSpectrumAsset) &&
            RedNotePhotoPath.valid("0123456789abcdef0123456789abcdef") &&
            !RedNotePhotoPath.valid("notes_pre_post/../outside") &&
            !RedNotePhotoPath.valid("note_pre_post_uhdr/../outside") &&
            !RedNotePhotoPath.valid("spectrum/../outside") &&
            !RedNotePhotoPath.valid(redNoteSpectrumAsset + "?token=secret") &&
            !RedNotePhotoPath.valid("spectrum/short") &&
            !RedNotePhotoPath.valid(redNoteUltraAsset + "?token=secret") &&
            !RedNotePhotoPath.valid(redNoteAsset + "?token=secret") &&
            !RedNotePhotoPath.valid("notes_pre_post/short"),
            "RedNote original paths must admit observed assets without unsafe suffixes");
        String imagePath = "/tos-useast5-i-photomode-tx/f7cf550d212e450e8db0190589ba292e";
        String firstId = StreamResolver.photoSourceId(Arrays.asList(
            "https://p19-sign.tiktokcdn-us.com" + imagePath + "~tplv-photomode-image.jpeg?x-signature=secret-a",
            "https://p16-sign.tiktokcdn-us.com" + imagePath + "~tplv-photomode-image.jpeg?x-signature=secret-b"));
        String refreshedId = StreamResolver.photoSourceId(Arrays.asList(
            "https://p77-sign.tiktokcdn-us.com" + imagePath + "~tplv-photomode-image.jpeg?x-signature=secret-c"));
        check(firstId.startsWith("tt:") && firstId.equals(refreshedId) &&
            !firstId.contains("secret") && !firstId.contains("tos-useast"),
            "A photo ID must ignore mirror hosts and signed query values");
        check(!firstId.equals(StreamResolver.photoSourceId(Arrays.asList(
            "https://p16-sign.tiktokcdn-us.com/tos-useast5-i-photomode-tx/another-photo-asset-1234567890~tplv-photomode-image.jpeg"))),
            "Different photo assets must have different IDs");
        check(StreamResolver.photoSourceId(Arrays.asList(
            "https://p16-sign.tiktokcdn-us.com" + imagePath + "~tplv-photomode-image.jpeg",
            "https://p16-sign.tiktokcdn-us.com/tos-useast5-i-photomode-tx/another-photo-asset-1234567890~tplv-photomode-image.jpeg")).isEmpty(),
            "Conflicting asset paths must not create a durable ID");
        String renamedToken = "f7cf550d212e450e8db0190589ba292e";
        String renamedId = StreamResolver.photoSourceId(Arrays.asList(
            "https://p19-sign.tiktokcdn-us.com/gallery-v2/assets/" + renamedToken +
                "~tplv-small.jpeg?x-signature=private",
            "https://p77-sign.tiktokcdn-us.com/new-images/" + renamedToken +
                "~tplv-large.jpeg?x-signature=renewed"));
        check(renamedId.startsWith("tt:") && !renamedId.contains(renamedToken) &&
            renamedId.equals(StreamResolver.photoSourceId(Arrays.asList(
                "https://p16-sign.tiktokcdn-us.com/renamed/photo/" + renamedToken +
                    "~tplv-large.jpeg?x-signature=next"))),
            "A renamed photo namespace must retain an opaque asset identity across mirrors");
        check(StreamResolver.photoSourceId(Arrays.asList(
            "https://p19-sign.tiktokcdn-us.com/gallery-v2/assets/" + renamedToken,
            "https://p19-sign.tiktokcdn-us.com/gallery-v2/assets/another-photo-asset-1234567890")).isEmpty() &&
            StreamResolver.photoSourceId(Arrays.asList(
                "https://p19-sign.tiktokcdn-us.com/gallery-v2/assets/short")).isEmpty(),
            "A renamed namespace must reject conflicting or non-unique asset identities");
        List<StreamResolver.PhotoCandidate> renamedBase = new ArrayList<>();
        renamedBase.add(new StreamResolver.PhotoCandidate(1, 1080, 1350, Arrays.asList(
            "https://p19-sign.tiktokcdn-us.com/gallery-v2/assets/" + renamedToken +
                "~tplv-small.jpeg"), renamedId));
        List<StreamResolver.PhotoCandidate> renamedWide = Arrays.asList(
            new StreamResolver.PhotoCandidate(1, 2160, 2700, Arrays.asList(
                "https://p77-sign.tiktokcdn-us.com/new-images/" + renamedToken +
                    "~tplv-large.jpeg"), renamedId));
        check(StreamResolver.mergePhotoCandidates(renamedBase, renamedWide) == 1 &&
            renamedBase.get(0).width == 2160 && renamedBase.get(0).urls.size() == 2,
            "Renamed asset paths with the same validated token must merge larger renditions");
        check(StreamResolver.mergePhotoCandidates(baseline, wide) == 0,
            "Repeated signatures must not create duplicate renditions");
        List<StreamResolver.PhotoCandidate> unrelated = Arrays.asList(
            new StreamResolver.PhotoCandidate(1, 4000, 4000, Arrays.asList(
                "https://p16-sign.tiktokcdn.com/tos-useast5/other-photo~tplv-large.jpeg")));
        check(StreamResolver.mergePhotoCandidates(baseline, unrelated) == 0,
            "A different image asset must not be substituted at the same album index");
        check(baseline.get(0).urls.size() == 4 && baseline.get(0).width == 2160,
            "An unrelated image must leave the chosen candidates unchanged");
        List<StreamResolver.PhotoCandidate> identified = new ArrayList<>();
        identified.add(new StreamResolver.PhotoCandidate(1, 1080, 1080,
            Arrays.asList("https://p16-sign.tiktokcdn-us.com" + imagePath + "~tplv-small.jpeg"), firstId));
        List<StreamResolver.PhotoCandidate> larger = Arrays.asList(new StreamResolver.PhotoCandidate(1,
            2160, 2160, Arrays.asList("https://p77-sign.tiktokcdn-us.com" + imagePath +
                "~tplv-large.jpeg"), refreshedId));
        check(StreamResolver.mergePhotoCandidates(identified, larger) == 1 &&
            firstId.equals(identified.get(0).sourceId),
            "Rendition merging must retain the photo source ID");
        System.out.println("PhotoRenditionTest passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
