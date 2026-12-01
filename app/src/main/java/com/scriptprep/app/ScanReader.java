package com.scriptprep.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Reads a scanned page with Gemini through the studio Worker. Gemini tells the play from covers,
 * prefaces and notes, and writes the page's rows in the script format, so a scanned book imports
 * with its real characters only. When it cannot be reached the page is read on the phone instead.
 */
final class ScanReader {
    private static final String TAG = "ScriptPrep";
    /** About 200 dpi for an A4 page: enough for book print, small enough to send quickly. */
    static final int MAX_SIDE = 2000;
    private static final int JPEG_QUALITY = 80;

    /** What Gemini read on one page. */
    static final class Page {
        /** False for a page that is not part of the play: a cover, preface, notes or contents. */
        final boolean play;
        final List<String> rows;

        Page(boolean play, List<String> rows) {
            this.play = play;
            this.rows = rows;
        }
    }

    /** The page could not be read with Gemini for a reason that will not pass for this import. */
    static final class UnavailableException extends IOException {
        UnavailableException(String message) {
            super(message);
        }
    }

    private final StudioVoices studio;

    ScanReader(Context context) {
        studio = StudioVoices.get(context);
    }

    static byte[] jpeg(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
        return out.toByteArray();
    }

    /**
     * Reads one page image. {@code roles} are the names read on earlier pages, so this page writes
     * them the same way. Throws {@link UnavailableException} when no more pages should be sent.
     */
    Page read(byte[] jpeg, Collection<String> roles) throws IOException {
        String names = URLEncoder.encode(String.join("\n", roles), "UTF-8").replace("+", "%20");
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(StudioVoices.WORKER + "/v1/transcribe")
                .openConnection();
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(120_000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(jpeg.length);
            connection.setRequestProperty("Content-Type", "image/jpeg");
            connection.setRequestProperty("X-Memo-Roles", names);
            try {
                connection.setRequestProperty("Authorization", "Bearer " + studio.workerToken(attempt > 0));
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(jpeg);
                }
                int code = connection.getResponseCode();
                if (code == 200) {
                    return parse(new String(readAll(connection.getInputStream()), StandardCharsets.UTF_8));
                }
                if (code == 429 || code == 402 || code == 400 || code == 404) {
                    // The month's pages are used up, or the Worker does not read pages (yet).
                    throw new UnavailableException("Refused: " + code);
                }
                last = new IOException("Answer " + code);
            } catch (UnavailableException refused) {
                throw refused;
            } catch (java.net.UnknownHostException offline) {
                throw new UnavailableException("Offline");
            } catch (IOException | JSONException error) {
                last = error instanceof IOException ? (IOException) error : new IOException(error);
            } finally {
                connection.disconnect();
            }
            try {
                Thread.sleep(1500L << attempt);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            }
        }
        Log.w(TAG, "Gemini could not read a scanned page", last);
        throw last;
    }

    static Page parse(String answer) throws JSONException {
        JSONObject json = new JSONObject(answer);
        JSONArray rows = json.getJSONArray("rows");
        List<String> list = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            String row = rows.optString(i, "").trim();
            if (!row.isEmpty()) {
                list.add(row);
            }
        }
        return new Page(json.getBoolean("play"), list);
    }

    /** The role names a page's rows start with, as "ROLE: text" writes them. */
    static List<String> rolesOf(List<String> rows) {
        List<String> roles = new ArrayList<>();
        for (String row : rows) {
            int colon = row.indexOf(": ");
            if (colon > 1 && colon <= 40 && !row.startsWith("*") && !row.startsWith("(")) {
                String name = row.substring(0, colon).trim();
                if (Scene.isRoleName(name) && !roles.contains(name)) {
                    roles.add(name);
                }
            }
        }
        return roles;
    }

    private static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }
}
