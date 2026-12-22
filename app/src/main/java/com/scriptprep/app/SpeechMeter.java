package com.scriptprep.app;

import android.media.MediaPlayer;
import android.os.SystemClock;

import java.util.Arrays;

/**
 * Follows the line that is being read: how loud it is right now, for the moving bars, and how much of
 * its text was heard, to light up its words. Each voice says what it can: the device's voice hands over
 * its sound as it makes it, the AI voice the whole line, and a recording is read from its file.
 */
final class SpeechMeter {
    /** One loudness value for each of these steps of sound. */
    static final int STEP_MILLIS = 40;
    private static final float CHARACTERS_PER_SECOND = 14;

    private float[] levels = new float[256];
    private int count;
    private float stepSum;
    private int stepSamples;
    private String text = "";
    private float speed = 1;
    private long startedAt;
    private long durationMillis;
    private int heardTo;
    private MediaPlayer recording;
    private float microphone;
    private long microphoneAt;

    /** A new line starts; nothing of it was heard yet. */
    synchronized void begin(String line, float readingSpeed) {
        count = 0;
        stepSum = 0;
        stepSamples = 0;
        text = line;
        speed = readingSpeed;
        startedAt = 0;
        durationMillis = 0;
        heardTo = 0;
        recording = null;
    }

    synchronized void end() {
        startedAt = 0;
        recording = null;
    }

    /** The sound can be heard from now on. */
    synchronized void started() {
        startedAt = SystemClock.uptimeMillis();
    }

    synchronized void follow(MediaPlayer player) {
        recording = player;
        started();
    }

    /** The voice says it has reached this place in the text. */
    synchronized void reached(int end) {
        heardTo = Math.max(heardTo, end);
    }

    /** Loudness read from a recording's file, for the line that began last. */
    synchronized void setLevels(String line, float[] values) {
        if (line.equals(text)) {
            levels = values.length == 0 ? new float[1] : values;
            count = values.length;
        }
    }

    synchronized void addSamples(float[] samples, int rate) {
        for (float sample : samples) {
            add(sample, rate);
        }
        durationMillis = samples.length * 1000L / Math.max(1, rate);
    }

    synchronized void addPcm16(byte[] audio, int rate, int channels) {
        for (int i = 0; i + 1 < audio.length; i += 2 * Math.max(1, channels)) {
            add((short) ((audio[i] & 0xFF) | audio[i + 1] << 8) / 32768f, rate);
        }
    }

    private void add(float sample, int rate) {
        stepSum += sample * sample;
        stepSamples++;
        if (stepSamples >= rate * STEP_MILLIS / 1000) {
            if (count == levels.length) {
                levels = Arrays.copyOf(levels, count * 2);
            }
            levels[count++] = loudness((float) Math.sqrt(stepSum / stepSamples));
            stepSum = 0;
            stepSamples = 0;
        }
    }

    /** From the size of the sound wave to 0–1 the way an ear hears it. */
    static float loudness(float rms) {
        if (rms <= 0.001f) {
            return 0;
        }
        double decibels = 20 * Math.log10(rms);
        return (float) Math.max(0, Math.min(1, (decibels + 46) / 36));
    }

    /** How loud the microphone hears the actor, as speech recognition reports it. */
    synchronized void heardVoice(float decibels) {
        microphone(Math.max(0, Math.min(1, (decibels + 2) / 12)));
    }

    /** The same from a recorder, 0–1. */
    synchronized void microphone(float level) {
        microphone = level;
        microphoneAt = SystemClock.uptimeMillis();
    }

    synchronized float microphoneLevel() {
        return SystemClock.uptimeMillis() - microphoneAt < 400 ? microphone : 0;
    }

    /** 0–1, or below 0 when this voice does not say how loud it is. */
    synchronized float level() {
        if (startedAt == 0) {
            return 0;
        }
        if (count == 0) {
            return -1;
        }
        int index = (int) (elapsed() / STEP_MILLIS);
        return index < count ? levels[index] : 0;
    }

    private long elapsed() {
        if (recording != null) {
            try {
                return recording.getCurrentPosition();
            } catch (IllegalStateException finished) {
                recording = null;
            }
        }
        return SystemClock.uptimeMillis() - startedAt;
    }

    /** How many characters of the line were heard, always up to the end of a word. */
    synchronized int heard() {
        if (startedAt == 0) {
            return 0;
        }
        int reached = heardTo;
        if (reached == 0) {
            float share = 0;
            if (recording != null) {
                try {
                    share = recording.getCurrentPosition() / (float) Math.max(1, recording.getDuration());
                } catch (IllegalStateException finished) {
                    recording = null;
                }
            } else if (durationMillis > 0) {
                share = elapsed() / (float) durationMillis;
            } else {
                share = elapsed() / 1000f * CHARACTERS_PER_SECOND * speed / Math.max(1, text.length());
            }
            reached = Math.round(share * text.length());
        }
        return wordEnd(text, reached);
    }

    static int wordEnd(String text, int index) {
        int end = Math.max(0, Math.min(index, text.length()));
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
            end++;
        }
        return end;
    }
}
