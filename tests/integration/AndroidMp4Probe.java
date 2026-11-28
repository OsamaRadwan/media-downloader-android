package com.codex.mediadownloader;

import android.media.MediaExtractor;
import android.media.MediaFormat;
import java.nio.ByteBuffer;

/** Runs under app_process to verify actual Android video and audio samples. */
public final class AndroidMp4Probe {
    public static void main(String[] paths) throws Exception {
        if (paths.length == 0) throw new IllegalArgumentException("No MP4 paths");
        for (String path : paths) {
            MediaExtractor catalog = new MediaExtractor();
            try {
                catalog.setDataSource(path);
                boolean video = false, audio = false;
                for (int i = 0; i < catalog.getTrackCount(); i++) {
                    MediaFormat format = catalog.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    MediaExtractor samples = new MediaExtractor();
                    int bytes;
                    long time;
                    try {
                        samples.setDataSource(path);
                        samples.selectTrack(i);
                        samples.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                        bytes = samples.readSampleData(ByteBuffer.allocate(2_000_000), 0);
                        time = samples.getSampleTime();
                    } finally { samples.release(); }
                    System.out.println(path + " track=" + i + " mime=" + mime +
                        " sample=" + bytes + " time=" + time);
                    if (bytes <= 0 || time == -1) throw new AssertionError("Empty " + mime + " track");
                    if (mime.startsWith("video/")) {
                        video = true;
                        System.out.println(path + " video=" + mime + " " +
                            format.getInteger(MediaFormat.KEY_WIDTH) + "x" +
                            format.getInteger(MediaFormat.KEY_HEIGHT) + " sample=" + bytes);
                    } else if (mime.startsWith("audio/")) {
                        audio = true;
                        System.out.println(path + " audio=" + mime + " sample=" + bytes);
                    }
                }
                if (!video || !audio) throw new AssertionError("Missing video or audio track");
            } finally { catalog.release(); }
        }
    }
}
