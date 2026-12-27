package com.codex.mediadownloader;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.File;

final class MediaMux {
    private MediaMux() { }

    static final class Tracks {
        final int width;
        final int height;
        final String videoMime;
        final String audioMime;
        final long durationMs;

        Tracks(int width, int height, String videoMime, String audioMime, long durationMs) {
            this.width = width;
            this.height = height;
            this.videoMime = videoMime;
            this.audioMime = audioMime;
            this.durationMs = durationMs;
        }
    }

    static Tracks inspectMuxed(File file) throws Exception {
        return inspectMuxed(file, false);
    }

    static Tracks inspectMuxed(File file, boolean sourceSilent) throws Exception {
        return inspectMuxed(file, sourceSilent, false, 0);
    }

    static Tracks inspectMuxedCompleteAudio(File file, boolean sourceSilent) throws Exception {
        return inspectMuxedCompleteAudio(file, sourceSilent, 0);
    }

    static Tracks inspectMuxedCompleteAudio(File file, boolean sourceSilent,
            long shortSourceAudioMs) throws Exception {
        return inspectMuxed(file, sourceSilent, true, shortSourceAudioMs);
    }

    /** Only for the local MP4 made by joining a verified VP9 WebM track with AAC. */
    static Tracks inspectJoinedVp9(File file) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            Tracks t = inspect(extractor, false, true, 0, false, file);
            if (!"video/x-vnd.on2.vp9".equals(t.videoMime) || !"audio/mp4a-latm".equals(t.audioMime))
                throw new Exception("Unexpected video or audio codec in VP9 MP4");
            return t;
        } finally {
            extractor.release();
        }
    }

    /** An exact original may be silent. Any audio it contains must pass the normal checks. */
    static Tracks inspectVerifiedOriginal(File file) throws Exception {
        return inspectMuxed(file, false, true, 0, true);
    }

    private static Tracks inspectMuxed(File file, boolean sourceSilent,
            boolean requireCompleteAudio, long shortSourceAudioMs) throws Exception {
        return inspectMuxed(file, sourceSilent, requireCompleteAudio, shortSourceAudioMs, false);
    }

    private static Tracks inspectMuxed(File file, boolean sourceSilent,
            boolean requireCompleteAudio, long shortSourceAudioMs, boolean verifiedOriginal) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            return inspect(extractor, sourceSilent, requireCompleteAudio, shortSourceAudioMs, verifiedOriginal, null);
        } finally {
            extractor.release();
        }
    }

    static Tracks inspectMuxed(Context context, Uri uri) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, uri, null);
            return inspect(extractor, false, false, 0, false, null);
        } finally {
            extractor.release();
        }
    }

    private static Tracks inspect(MediaExtractor extractor, boolean sourceSilent,
            boolean requireCompleteAudio, long shortSourceAudioMs, boolean verifiedOriginal,
            File joinedVp9) throws Exception {
            int videoIndex = -1;
            int audioIndex = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (videoIndex < 0 && mime.startsWith("video/")) videoIndex = i;
                if (audioIndex < 0 && mime.startsWith("audio/")) audioIndex = i;
            }
            MediaFormat video;
            if (videoIndex < 0) {
                if (joinedVp9 == null || audioIndex < 0) throw new Exception("MP4 has no video track");
                video = DashMp4Mux.readVp9Output(joinedVp9);
            } else {
                video = extractor.getTrackFormat(videoIndex);
                extractor.selectTrack(videoIndex);
                if (extractor.getSampleTrackIndex() != videoIndex) throw new Exception("MP4 video track has no samples");
                extractor.unselectTrack(videoIndex);
            }
            if (audioIndex < 0 && !sourceSilent && !verifiedOriginal) throw new Exception("MP4 has no audio track");
            String audioMime = "";
            if (audioIndex >= 0) {
                MediaFormat audio = extractor.getTrackFormat(audioIndex);
                extractor.selectTrack(audioIndex);
                extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                if (extractor.getSampleTrackIndex() != audioIndex) throw new Exception("MP4 audio track has no samples");
                audioMime = audio.getString(MediaFormat.KEY_MIME);
                if (requireCompleteAudio && !sourceSilent && video.containsKey(MediaFormat.KEY_DURATION)) {
                    long videoDurationUs = video.getLong(MediaFormat.KEY_DURATION);
                    if (videoDurationUs >= 2_000_000L) {
                        long firstAudioSampleUs = extractor.getSampleTime();
                        long lastAudioSampleUs = firstAudioSampleUs;
                        long largestGapUs = 0;
                        while (extractor.advance() && extractor.getSampleTrackIndex() == audioIndex) {
                            long sampleUs = extractor.getSampleTime();
                            largestGapUs = Math.max(largestGapUs, sampleUs - lastAudioSampleUs);
                            lastAudioSampleUs = sampleUs;
                        }
                        long allowedGapUs = videoDurationUs / 5;
                        long audioSpanUs = lastAudioSampleUs - firstAudioSampleUs;
                        boolean declaredShortAudio = shortSourceAudioMs > 0 &&
                            audioSpanUs <= shortSourceAudioMs * 2000L + 250_000L;
                        if (declaredShortAudio && audioSpanUs < shortSourceAudioMs * 500L)
                            throw new Exception("MP4 audio is shorter than the declared source sound");
                        if (!declaredShortAudio && firstAudioSampleUs > allowedGapUs)
                            throw new Exception("MP4 audio starts late (first sample " +
                                firstAudioSampleUs / 1000 + " ms of " + videoDurationUs / 1000 + " ms video)");
                        if (!declaredShortAudio && lastAudioSampleUs < videoDurationUs - videoDurationUs / 5)
                            throw new Exception("MP4 audio ends early (last sample " +
                                lastAudioSampleUs / 1000 + " ms of " + videoDurationUs / 1000 + " ms video)");
                        if (largestGapUs > allowedGapUs)
                            throw new Exception("MP4 audio has a long gap (" +
                                largestGapUs / 1000 + " ms of " + videoDurationUs / 1000 + " ms video)");
                    }
                }
            }
            long durationMs = video.containsKey(MediaFormat.KEY_DURATION) ? video.getLong(MediaFormat.KEY_DURATION) / 1000L : 0;
            return new Tracks(video.getInteger(MediaFormat.KEY_WIDTH), video.getInteger(MediaFormat.KEY_HEIGHT),
                video.getString(MediaFormat.KEY_MIME), audioMime, durationMs);
    }
}
