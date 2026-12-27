package com.codex.mediadownloader;

import android.media.MediaFormat;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.DiscardingTrackOutput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mkv.MatroskaExtractor;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;
import androidx.media3.extractor.mp4.Mp4Extractor;
import androidx.media3.muxer.BufferInfo;
import androidx.media3.muxer.Mp4Muxer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Preserves encoded DASH tracks while writing one MP4 file. */
final class DashMp4Mux {
    private static final int MAX_QUEUED_BYTES = 16 * 1024 * 1024;

    private DashMp4Mux() { }

    static void join(File video, File audio, File output) throws Exception {
        join(video, audio, output, false);
    }

    static void join(File video, File audio, File output, boolean webmVp9) throws Exception {
        if (video.length() == 0 || audio.length() == 0)
            throw new IOException("DASH video or audio is empty");
        Extractor videoReader = webmVp9 ?
            new MatroskaExtractor(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES) : new FragmentedMp4Extractor();
        try (Cursor visual = new Cursor(video, C.TRACK_TYPE_VIDEO, videoReader);
             Cursor audible = new Cursor(audio, C.TRACK_TYPE_AUDIO, new FragmentedMp4Extractor());
             FileOutputStream stream = new FileOutputStream(output)) {
            Sample v = visual.next();
            Sample a = audible.next();
            if (v == null || a == null || visual.format == null || audible.format == null)
                throw new IOException("DASH video or audio has no samples");
            if (webmVp9 && !MimeTypes.VIDEO_VP9.equals(visual.format.sampleMimeType))
                throw new IOException("The selected WebM track is not VP9");
            Mp4Muxer muxer = new Mp4Muxer.Builder(stream).build();
            boolean closed = false;
            try {
                int videoTrack = muxer.addTrack(visual.format);
                int audioTrack = muxer.addTrack(audible.format);
                long offsetUs = -Math.min(0, Math.min(v.timeUs, a.timeUs));
                int videoCount = 0, audioCount = 0;
                while (v != null || a != null) {
                    boolean useVideo = a == null || v != null && v.timeUs <= a.timeUs;
                    Sample sample = useVideo ? v : a;
                    muxer.writeSampleData(useVideo ? videoTrack : audioTrack,
                        ByteBuffer.wrap(sample.bytes), new BufferInfo(sample.timeUs + offsetUs,
                            sample.bytes.length, sample.flags));
                    if (useVideo) { videoCount++; v = visual.next(); }
                    else { audioCount++; a = audible.next(); }
                }
                if (videoCount == 0 || audioCount == 0)
                    throw new IOException("DASH join omitted video or audio samples");
                muxer.close();
                closed = true;
            } finally {
                if (!closed) try { muxer.close(); } catch (Exception ignored) { }
            }
        } catch (Exception failure) {
            output.delete();
            throw failure;
        }
    }

    // Some Android extractors expose only AAC in the VP9 MP4 we just muxed.
    // Read the output sample table and an actual keyframe, never the player listing.
    static MediaFormat readVp9Output(File output) throws IOException {
        Mp4Extractor mp4 = new Mp4Extractor();
        try (Cursor video = new Cursor(output, C.TRACK_TYPE_VIDEO, mp4)) {
            Sample first = video.next();
            Format f = video.format;
            if (first == null || (first.flags & C.BUFFER_FLAG_KEY_FRAME) == 0 ||
                f == null || !MimeTypes.VIDEO_VP9.equals(f.sampleMimeType) ||
                f.width <= 0 || f.height <= 0 || video.trackCount != 1 ||
                video.trackId < 0 || video.durationUs <= 0)
                throw new IOException("MP4 has no usable VP9 video track");
            long[] times = mp4.getSampleTimestampsUs(video.trackId);
            if (times.length == 0 || times[0] != first.timeUs ||
                times[times.length - 1] < first.timeUs ||
                Math.abs(video.durationUs - times[times.length - 1]) > 1_500_000L)
                throw new IOException("Incomplete VP9 track in MP4");
            MediaFormat format = MediaFormat.createVideoFormat(f.sampleMimeType, f.width, f.height);
            format.setLong(MediaFormat.KEY_DURATION, video.durationUs);
            return format;
        }
    }

    private static final class Sample {
        final byte[] bytes;
        final long timeUs;
        final int flags;

        Sample(byte[] bytes, long timeUs, int flags) {
            this.bytes = bytes;
            this.timeUs = timeUs;
            this.flags = flags;
        }
    }

    private static final class Cursor implements AutoCloseable {
        final RandomAccessFile file;
        final Extractor extractor;
        final PositionHolder position = new PositionHolder();
        final Samples samples = new Samples();
        DefaultExtractorInput input;
        Format format;
        int trackCount;
        int trackId = -1;
        long durationUs;
        boolean ended;

        Cursor(File source, int trackType, Extractor extractor) throws IOException {
            this.extractor = extractor;
            file = new RandomAccessFile(source, "r");
            input = at(0);
            extractor.init(new ExtractorOutput() {
                @Override public TrackOutput track(int id, int type) {
                    if (type != trackType) return new DiscardingTrackOutput();
                    trackCount++;
                    trackId = id;
                    return samples;
                }
                @Override public void endTracks() { }
                @Override public void seekMap(SeekMap map) { durationUs = map.getDurationUs(); }
            });
        }

        private DefaultExtractorInput at(long offset) throws IOException {
            if (offset < 0 || offset >= file.length()) throw new IOException("Invalid DASH seek");
            file.seek(offset);
            return new DefaultExtractorInput((data, from, length) -> file.read(data, from, length),
                offset, file.length());
        }

        Sample next() throws IOException {
            for (int steps = 0; samples.ready.isEmpty() && !ended && steps < 1_000_000; steps++) {
                int result = extractor.read(input, position);
                if (result == Extractor.RESULT_END_OF_INPUT) ended = true;
                else if (result == Extractor.RESULT_SEEK) input = at(position.position);
                else if (result != Extractor.RESULT_CONTINUE)
                    throw new IOException("Unexpected DASH extractor result " + result);
            }
            format = samples.format;
            return samples.ready.poll();
        }

        @Override public void close() throws IOException {
            extractor.release();
            file.close();
        }
    }

    private static final class Samples implements TrackOutput {
        final ByteArrayOutputStream pending = new ByteArrayOutputStream();
        final ArrayDeque<Sample> ready = new ArrayDeque<>();
        Format format;

        @Override public void format(Format value) { format = value; }

        @Override public int sampleData(DataReader reader, int length, boolean allowEnd, int part)
                throws IOException {
            byte[] chunk = new byte[Math.min(65536, length)];
            int total = 0;
            while (total < length) {
                int count = reader.read(chunk, 0, Math.min(chunk.length, length - total));
                if (count < 0) return allowEnd && total == 0 ? -1 : total;
                append(chunk, count);
                total += count;
            }
            return total;
        }

        @Override public void sampleData(ParsableByteArray data, int length, int part) {
            if (length < 0 || length > MAX_QUEUED_BYTES - pending.size())
                throw new IllegalStateException("DASH sample is too large");
            byte[] bytes = new byte[length];
            data.readBytes(bytes, 0, length);
            pending.write(bytes, 0, bytes.length);
        }

        private void append(byte[] bytes, int count) throws IOException {
            if (count > MAX_QUEUED_BYTES - pending.size())
                throw new IOException("DASH sample is too large");
            pending.write(bytes, 0, count);
        }

        @Override public void sampleMetadata(long timeUs, int flags, int size, int offset,
                CryptoData crypto) {
            byte[] bytes = pending.toByteArray();
            int start = bytes.length - offset - size;
            if (crypto != null || size < 1 || start < 0 || offset < 0)
                throw new IllegalStateException("Invalid or encrypted DASH sample");
            ready.add(new Sample(Arrays.copyOfRange(bytes, start, start + size), timeUs, flags));
            pending.reset();
            pending.write(bytes, start + size, offset);
        }
    }
}
