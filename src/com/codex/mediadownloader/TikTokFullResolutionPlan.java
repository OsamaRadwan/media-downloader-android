package com.codex.mediadownloader;

import java.net.CookieManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.codex.mediadownloader.StreamResolver.Candidate;
import static com.codex.mediadownloader.VideoStreamProbe.Choice;
import static com.codex.mediadownloader.VideoStreamProbe.Plan;

/** One opt-in TikTok video request. The default probe and source policy are unchanged.
 * A picture-only track stays private to this plan and can never win a normal download. */
final class TikTokFullResolutionPlan {
    final Plan playback;
    private final List<Choice> pictures;
    private final TikTokVideoPolicy.Options options;

    private TikTokFullResolutionPlan(Plan playback, List<Choice> pictures, TikTokVideoPolicy.Options options) {
        this.playback = playback;
        this.pictures = pictures;
        this.options = options;
    }

    static TikTokFullResolutionPlan scan(List<Candidate> candidates, String referer, CookieManager cookies,
                                        VideoStreamProbe.ConnectionFactory network) {
        TikTokVideoPolicy.Options options = new TikTokVideoPolicy.Options(candidates);
        List<Candidate> probeOnly = new ArrayList<>();
        Map<String, Candidate> originals = new HashMap<>();
        for (Candidate item : options.playback) {
            originals.put(item.url, item);
            // Ask the existing range reader to report both kinds of track.
            // These temporary probe descriptors must never reach the transfer or validation code.
            probeOnly.add(new Candidate(item.url, item.width, item.height, item.bitrate,
                item.variant, true, "", item.shortSourceAudioMs));
        }
        Plan inspected = VideoStreamProbe.plan(probeOnly, "tiktok", referer, cookies, network);
        List<Choice> playable = new ArrayList<>(), pictures = new ArrayList<>();
        for (Choice probe : inspected.choices) {
            Candidate original = originals.get(probe.candidate.url);
            if (original == null) continue;
            Choice choice = new Choice(original, probe.header, probe.bytes);
            if (choice.header != null && !choice.header.audio) pictures.add(choice);
            else playable.add(choice);
        }
        int probes = inspected.rangedRequests, silent = pictures.size();
        long bytes = inspected.probeBytes;
        if (playable.isEmpty()) {
            Plan reserve = VideoStreamProbe.plan(options.fallback, "tiktok", referer, cookies, network);
            playable.addAll(reserve.choices);
            probes += reserve.rangedRequests;
            bytes += reserve.probeBytes;
            silent += reserve.skippedNoAudio;
        } else {
            // Hold back export requests until every real playback attempt has failed.
            for (Candidate fallback : options.fallback) playable.add(new Choice(fallback, null, -1));
        }
        return new TikTokFullResolutionPlan(new Plan(playable, silent, probes, bytes, "tiktok"),
            pictures, options);
    }

    void retireExports(Candidate selected) {
        if (!TikTokVideoPolicy.reserve(selected.variant))
            playback.choices.removeIf(choice -> TikTokVideoPolicy.reserve(choice.candidate.variant));
    }

    List<Choice> pictureUpgrades(Candidate sound, int width, int height) {
        List<Choice> better = new ArrayList<>();
        if (sound == null || sound.sourceSilent || TikTokVideoPolicy.reserve(sound.variant)) return better;
        boolean sameRequest = false;
        for (Choice item : playback.choices) if (item.candidate == sound) sameRequest = true;
        if (!sameRequest) return better;
        // The range reader already ordered these by actual dimensions and bytes.
        for (Choice picture : pictures)
            if (largerPicture(width, height, picture.width(), picture.height())) better.add(picture);
        return better;
    }

    static boolean largerPicture(int width, int height, int newWidth, int newHeight) {
        if (width < 1 || height < 1 || newWidth <= width || newHeight <= height) return false;
        long a = (long) newWidth * height, b = (long) newHeight * width;
        return Math.abs(a - b) <= Math.max(a, b) / 50;
    }

    static boolean sameTimeline(long playbackMs, long pictureMs) {
        if (playbackMs <= 0 || pictureMs <= 0) return false;
        long tolerance = Math.min(350, Math.max(80, playbackMs / 200));
        return Math.abs(playbackMs - pictureMs) <= tolerance;
    }

    String summary() {
        int listedWidth = 0, listedHeight = 0, soundWidth = 0, soundHeight = 0;
        for (Candidate candidate : options.playback) {
            if ((long) candidate.width * candidate.height > (long) listedWidth * listedHeight) {
                listedWidth = candidate.width;
                listedHeight = candidate.height;
            }
        }
        for (Choice choice : playback.choices) {
            if (choice.header != null && choice.header.audio && !TikTokVideoPolicy.reserve(choice.candidate.variant) &&
                    (long) choice.width() * choice.height() > (long) soundWidth * soundHeight) {
                soundWidth = choice.width();
                soundHeight = choice.height();
            }
        }
        return " listedMax=" + listedWidth + "x" + listedHeight +
            " withAudioMax=" + soundWidth + "x" + soundHeight +
            " silentMax=" + (pictures.isEmpty() ? "0x0" : pictures.get(0).width() + "x" + pictures.get(0).height()) +
            " reserved=" + options.fallback.size();
    }
}
