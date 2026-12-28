package com.scriptprep.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import androidx.annotation.RequiresApi;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;

/**
 * Hands-free self-tapes: follows the actor's line while the video is being recorded and tells when
 * its end was heard. Two apps cannot use the microphone at once, and speech recognition is another
 * app, so this one captures the sound itself, next to the video, and hands it over. The video's
 * own sound is never touched.
 */
@RequiresApi(33)
final class TakeListener {
    interface Callback {
        /** The end of the line was heard and nothing followed it. */
        void onLineSaid();

        /** This phone's speech recognition does not hear the take. */
        void onUnavailable();
    }

    static final int SAMPLE_RATE = 16_000;

    private static final String TAG = "ScriptPrep";
    /** A tenth of a second; small enough that a pipe takes all of it or nothing. */
    private static final int CHUNK_BYTES = SAMPLE_RATE / 10 * 2;
    /** Sound kept while the recogniser gets ready, so the first words are not lost. */
    private static final int WAITING_CHUNKS = 30;
    /** Louder than this (of 32767) is taken for a voice near the phone. */
    private static final int VOICE_LEVEL = 700;
    /** This much voice without a single word recognised in the take: the phone cannot do it. */
    private static final int DEAF_CHUNKS = 60;
    /** This much absolute silence: the system gives the app no sound. */
    private static final int MUTED_CHUNKS = 50;
    private static final int FAILURES = 5;
    private static final int RETRY_MILLIS = 250;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandsFree recognizer;
    private final Locale language;
    private final Callback callback;
    private final HeardText heard = new HeardText();
    private String line;
    private Runnable lineEnd;
    private Runnable retry;
    private ParcelFileDescriptor readEnd;
    private boolean heardAnything;
    private int failures;
    private Capture capture;

    TakeListener(Context context, Locale language, Callback callback) {
        recognizer = new HandsFree(context);
        this.language = language;
        this.callback = callback;
    }

    /** Opens the microphone for the take; false when the phone does not allow it. */
    boolean open() {
        capture = Capture.start(this);
        return capture != null;
    }

    /** Follows a line from here on. */
    void listen(String text) {
        pause();
        if (capture == null) {
            return;
        }
        line = text;
        heard.clear();
        failures = 0;
        capture.listen(true);
        startSession();
    }

    /** Stops following: somebody else's line, or the take is over. */
    void pause() {
        line = null;
        cancel(lineEnd);
        cancel(retry);
        lineEnd = null;
        retry = null;
        recognizer.stop();
        closeSound();
        if (capture != null) {
            capture.listen(false);
        }
    }

    void close() {
        pause();
        if (capture != null) {
            capture.finish();
            capture = null;
        }
        recognizer.destroy();
    }

    private void cancel(Runnable task) {
        if (task != null) {
            main.removeCallbacks(task);
        }
    }

    private void closeSound() {
        if (capture != null) {
            capture.sendTo(null);
        }
        closeQuietly(readEnd);
        readEnd = null;
    }

    private void startSession() {
        closeSound();
        ParcelFileDescriptor writeEnd = null;
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            readEnd = pipe[0];
            writeEnd = pipe[1];
            // A recogniser that does not read must not hold up the microphone.
            Os.fcntlInt(writeEnd.getFileDescriptor(), OsConstants.F_SETFL, OsConstants.O_NONBLOCK);
        } catch (IOException | ErrnoException error) {
            Log.w(TAG, "No pipe for the take's sound", error);
            closeQuietly(writeEnd);
            callback.onUnavailable();
            return;
        }
        capture.sendTo(writeEnd);
        recognizer.start(new Session(), language, readEnd);
    }

    private void again(boolean failed) {
        if (failed && ++failures >= FAILURES) {
            callback.onUnavailable();
            return;
        }
        cancel(retry);
        retry = () -> {
            retry = null;
            if (line != null) {
                startSession();
            }
        };
        main.postDelayed(retry, failed ? RETRY_MILLIS : RETRY_MILLIS / 5);
    }

    private void heardMore() {
        heardAnything = true;
        failures = 0;
        if (capture != null) {
            capture.works();
        }
        cancel(lineEnd);
        lineEnd = null;
        int pause = LineEnd.pauseAfter(line, heard.all(), language);
        if (pause == LineEnd.NOT_YET) {
            return;
        }
        lineEnd = () -> {
            lineEnd = null;
            if (line != null) {
                pause();
                callback.onLineSaid();
            }
        };
        main.postDelayed(lineEnd, pause);
    }

    /** From the capture thread: no words come of the sound, or the sound itself has stopped. */
    private void deaf(Capture from, boolean stopped) {
        main.post(() -> {
            if (from == capture && (stopped || line != null && !heardAnything)) {
                callback.onUnavailable();
            }
        });
    }

    private static void closeQuietly(ParcelFileDescriptor descriptor) {
        if (descriptor != null) {
            try {
                descriptor.close();
            } catch (IOException ignored) {
                // Nothing more to release.
            }
        }
    }

    /** One run of the recogniser; it may take several for a line with long pauses. */
    private final class Session implements HandsFree.Listener {
        @Override
        public void onListening() {}

        @Override
        public void onPartial(String text) {
            if (line != null && heard.partial(text)) {
                heardMore();
            }
        }

        @Override
        public void onSegment(String text) {
            if (line != null && !text.isEmpty()) {
                heard.result(text);
                heardMore();
            }
        }

        @Override
        public void onHeard(String text) {
            if (line != null) {
                heard.result(text);
                heardMore();
                again(false);
            }
        }

        @Override
        public void onSilence() {
            if (line != null) {
                heard.keepRunning();
                again(false);
            }
        }

        @Override
        public void onFailure(boolean permanent) {
            if (line == null) {
                return;
            }
            heard.keepRunning();
            if (permanent) {
                callback.onUnavailable();
            } else {
                again(true);
            }
        }
    }

    /** Reads the microphone on its own thread for as long as the take lasts. */
    private static final class Capture extends Thread {
        private final TakeListener owner;
        private final AudioRecord microphone;
        private final ArrayDeque<byte[]> waiting = new ArrayDeque<>();
        private volatile boolean running = true;
        private boolean listening;
        private boolean works;
        private int voiced;
        private int muted;
        private ParcelFileDescriptor sink;

        private Capture(TakeListener owner, AudioRecord microphone) {
            super("take-listener");
            this.owner = owner;
            this.microphone = microphone;
        }

        /** The camera screen has asked for the microphone before a take can start. */
        @SuppressLint("MissingPermission")
        static Capture start(TakeListener owner) {
            AudioRecord microphone = null;
            try {
                int least = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
                microphone = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(least, CHUNK_BYTES * 4))
                    .setPrivacySensitive(true)
                    .build();
                microphone.startRecording();
                if (microphone.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new IllegalStateException("The microphone did not start");
                }
            } catch (RuntimeException error) {
                Log.w(TAG, "No sound for hands-free self-tape", error);
                if (microphone != null) {
                    microphone.release();
                }
                return null;
            }
            Capture capture = new Capture(owner, microphone);
            capture.start();
            return capture;
        }

        synchronized void listen(boolean on) {
            listening = on;
            waiting.clear();
        }

        synchronized void works() {
            works = true;
        }

        /** Where the sound goes from now on; the previous end is closed. */
        synchronized void sendTo(ParcelFileDescriptor next) {
            closeQuietly(sink);
            sink = next;
        }

        /** Ends the thread, which then lets go of the microphone. */
        void finish() {
            running = false;
            sendTo(null);
        }

        @Override
        public void run() {
            byte[] chunk = new byte[CHUNK_BYTES];
            try {
                while (running) {
                    int size = microphone.read(chunk, 0, chunk.length);
                    if (size < 0) {
                        Log.w(TAG, "The take's sound stopped: " + size);
                        owner.deaf(this, true);
                        return;
                    }
                    take(chunk, size);
                }
            } finally {
                microphone.stop();
                microphone.release();
            }
        }

        private synchronized void take(byte[] chunk, int size) {
            if (!listening || size == 0) {
                return;
            }
            if (!works) {
                int level = level(chunk, size);
                voiced += level > VOICE_LEVEL ? 1 : 0;
                muted = level == 0 ? muted + 1 : 0;
                if (voiced == DEAF_CHUNKS || muted == MUTED_CHUNKS) {
                    owner.deaf(this, false);
                }
            }
            if (waiting.size() == WAITING_CHUNKS) {
                waiting.removeFirst();
            }
            waiting.add(Arrays.copyOf(chunk, size));
            while (sink != null && !waiting.isEmpty()) {
                byte[] next = waiting.peek();
                try {
                    Os.write(sink.getFileDescriptor(), next, 0, next.length);
                    waiting.remove();
                } catch (ErrnoException | IOException error) {
                    // Full for now, or the recogniser has just let go: the sound waits here.
                    return;
                }
            }
        }

        /** Root mean square of the samples. */
        private static int level(byte[] chunk, int size) {
            double sum = 0;
            for (int i = 0; i + 1 < size; i += 2) {
                int sample = (short) ((chunk[i] & 0xff) | (chunk[i + 1] << 8));
                sum += sample * sample;
            }
            return (int) Math.ceil(Math.sqrt(sum / Math.max(1, size / 2)));
        }
    }
}
