package com.scriptprep.app;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Reads how loud a recording is from its file, one value for every {@link SpeechMeter#STEP_MILLIS}. */
final class Loudness {
    private static final int WAIT_MICROS = 10_000;
    /** A line is short; reading stops here should a file never end. */
    private static final int MAX_STEPS = 5 * 60 * 1000 / SpeechMeter.STEP_MILLIS;

    private Loudness() {}

    static float[] read(File file) throws IOException {
        MediaExtractor source = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            source.setDataSource(file.getPath());
            MediaFormat format = null;
            for (int i = 0; i < source.getTrackCount(); i++) {
                MediaFormat candidate = source.getTrackFormat(i);
                String type = candidate.getString(MediaFormat.KEY_MIME);
                if (type != null && type.startsWith("audio/")) {
                    source.selectTrack(i);
                    format = candidate;
                    break;
                }
            }
            if (format == null) {
                return new float[0];
            }
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, null, null, 0);
            decoder.start();
            return decode(source, decoder, format);
        } catch (IllegalArgumentException | IllegalStateException error) {
            throw new IOException("Could not read the sound of " + file.getName(), error);
        } finally {
            if (decoder != null) {
                decoder.release();
            }
            source.release();
        }
    }

    private static float[] decode(MediaExtractor source, MediaCodec decoder, MediaFormat format) {
        float[] levels = new float[256];
        int count = 0;
        double sum = 0;
        int samples = 0;
        int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        boolean fed = false;
        int idle = 0;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (count < MAX_STEPS && idle < 500 && !Thread.currentThread().isInterrupted()) {
            idle++;
            if (!fed) {
                int input = decoder.dequeueInputBuffer(WAIT_MICROS);
                if (input >= 0) {
                    int size = source.readSampleData(decoder.getInputBuffer(input), 0);
                    fed = size < 0;
                    decoder.queueInputBuffer(input, 0, Math.max(0, size), Math.max(0, source.getSampleTime()),
                        fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    source.advance();
                }
            }
            int output = decoder.dequeueOutputBuffer(info, WAIT_MICROS);
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat decoded = decoder.getOutputFormat();
                rate = decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                channels = decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING)
                    && decoded.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) {
                    return new float[0];
                }
            } else if (output >= 0) {
                idle = 0;
                ByteBuffer sound = decoder.getOutputBuffer(output);
                sound.position(info.offset).limit(info.offset + info.size);
                java.nio.ShortBuffer values = sound.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer();
                for (int i = 0; i < values.remaining(); i += Math.max(1, channels)) {
                    double value = values.get(i) / 32768d;
                    sum += value * value;
                    if (++samples >= rate * SpeechMeter.STEP_MILLIS / 1000) {
                        if (count == levels.length) {
                            levels = Arrays.copyOf(levels, count * 2);
                        }
                        levels[count++] = SpeechMeter.loudness((float) Math.sqrt(sum / samples));
                        sum = 0;
                        samples = 0;
                    }
                }
                decoder.releaseOutputBuffer(output, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
        }
        return Arrays.copyOf(levels, count);
    }
}
