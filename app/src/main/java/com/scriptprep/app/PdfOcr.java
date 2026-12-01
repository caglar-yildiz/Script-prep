package com.scriptprep.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Reads scanned PDF pages: with Gemini through the studio Worker when it can be reached (see
 * {@link ScanReader}), else with on-device text recognition (ML Kit, Latin script: Turkish,
 * English, Spanish, German, French, Portuguese and Italian).
 */
final class PdfOcr {
    /** Longest side of a rendered page; about 210 dpi for A4, enough for book print. */
    private static final int MAX_SIDE = 2500;
    private static final float MAX_SCALE = 300f / 72f;

    interface Progress {
        void page(int done, int total);
    }

    /**
     * Receives each page's rows as soon as it is read; returning false stops reading. {@code play}
     * is false for a page Gemini found is not part of the play (a cover, preface or notes).
     */
    interface PageSink {
        boolean page(int index, List<String> rows, boolean play);
    }

    /** Pages sent to Gemini at once; each takes 10–30 seconds. */
    private static final int IN_FLIGHT = 3;

    private PdfOcr() {}

    /**
     * Reads the given pages (zero-based) in order and hands each page's script rows to {@code sink}:
     * with Gemini when {@code scan} is given and can be reached, else on the phone.
     */
    static void read(File pdf, List<Integer> pages, Progress progress, BooleanSupplier cancelled,
        OcrReview review, ScanReader scan, PageSink sink) throws IOException {
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        ExecutorService pool = scan == null ? null : Executors.newFixedThreadPool(IN_FLIGHT);
        Map<Integer, Future<ScanReader.Page>> sent = new HashMap<>();
        Set<String> roles = Collections.synchronizedSet(new LinkedHashSet<>());
        try (ParcelFileDescriptor descriptor =
                 ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(descriptor)) {
            int done = 0;
            int next = 0;
            for (int k = 0; k < pages.size(); k++) {
                ScriptImport.check(cancelled);
                if (progress != null) {
                    progress.page(done, pages.size());
                }
                int index = pages.get(k);
                for (; pool != null && next < pages.size() && next < k + IN_FLIGHT; next++) {
                    int page = pages.get(next);
                    if (page < renderer.getPageCount()) {
                        byte[] jpeg = jpeg(renderer, page);
                        List<String> known = new ArrayList<>(roles);
                        sent.put(next, pool.submit(() -> scan.read(jpeg, known)));
                    }
                }
                if (index >= renderer.getPageCount()) {
                    done++;
                    continue;
                }
                ScanReader.Page read = null;
                Future<ScanReader.Page> answer = sent.remove(k);
                if (answer != null) {
                    try {
                        read = await(answer, cancelled);
                    } catch (ExecutionException failed) {
                        if (failed.getCause() instanceof ScanReader.UnavailableException) {
                            // Offline or the month's pages are used up: the rest is read on the phone.
                            pool.shutdownNow();
                            pool = null;
                        }
                    }
                }
                boolean keep;
                if (read != null) {
                    roles.addAll(ScanReader.rolesOf(read.rows));
                    keep = sink.page(index, read.rows, read.play);
                } else {
                    keep = sink.page(index, readPage(renderer, index, recognizer, review), true);
                }
                if (!keep) {
                    break;
                }
                done++;
            }
        } catch (SecurityException error) {
            // PdfRenderer refuses password-protected files.
            throw new IOException(error);
        } finally {
            if (pool != null) {
                pool.shutdownNow();
            }
            recognizer.close();
        }
    }

    /** Waits for Gemini's answer while the user can still stop the import. */
    private static ScanReader.Page await(Future<ScanReader.Page> answer, BooleanSupplier cancelled)
        throws IOException, ExecutionException {
        while (true) {
            ScriptImport.check(cancelled);
            try {
                return answer.get(300, TimeUnit.MILLISECONDS);
            } catch (TimeoutException waiting) {
                // Ask again after checking whether the import was stopped.
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException(error);
            }
        }
    }

    private static byte[] jpeg(PdfRenderer renderer, int index) throws IOException {
        Bitmap bitmap;
        try {
            bitmap = render(renderer, index, ScanReader.MAX_SIDE);
        } catch (OutOfMemoryError error) {
            throw new IOException(error);
        }
        try {
            return ScanReader.jpeg(bitmap);
        } finally {
            bitmap.recycle();
        }
    }

    private static List<String> readPage(PdfRenderer renderer, int index, TextRecognizer recognizer,
        OcrReview review) throws IOException {
        Bitmap bitmap;
        try {
            bitmap = render(renderer, index, MAX_SIDE);
        } catch (OutOfMemoryError error) {
            // A phone with little memory still gets the page, at a lower resolution.
            try {
                bitmap = render(renderer, index, MAX_SIDE / 2);
            } catch (OutOfMemoryError again) {
                throw new IOException(again);
            }
        }
        try {
            Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)));
            List<OcrText.Line> lines = new ArrayList<>();
            for (Text.TextBlock block : result.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect box = line.getBoundingBox();
                    if (box != null) {
                        lines.add(new OcrText.Line(line.getText(), box.left, box.top, box.right, box.bottom));
                        if (review != null) {
                            review.add(bitmap, box, line.getText(), line.getConfidence(), index + 1);
                        }
                    }
                }
            }
            return OcrText.pageRows(lines, bitmap.getWidth());
        } catch (ExecutionException | OutOfMemoryError error) {
            throw new IOException(error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException(error);
        } finally {
            bitmap.recycle();
        }
    }

    private static Bitmap render(PdfRenderer renderer, int index, int maxSide) {
        try (PdfRenderer.Page page = renderer.openPage(index)) {
            float scale = Math.min(MAX_SCALE,
                maxSide / (float) Math.max(1, Math.max(page.getWidth(), page.getHeight())));
            int width = Math.max(1, Math.round(page.getWidth() * scale));
            int height = Math.max(1, Math.round(page.getHeight() * scale));
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            // Pages render onto a transparent bitmap; recognition needs dark text on white.
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bitmap;
        }
    }
}
