package com.scriptprep.app;

import android.content.Context;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Sends the text read from scanned pages to Gemini (through the studio Worker) to be tidied: Gemini
 * tells the play from covers, prefaces and notes, repairs what text recognition broke and joins
 * speeches cut by line and page breaks. Only text leaves the phone, a few pages at a time with the
 * end of the page before them. When Gemini cannot be reached the phone's own reading is kept.
 */
final class ScriptTidy {
    private static final String TAG = "ScriptPrep";
    /**
     * The Worker takes up to 12 pages; 6 give the tidying enough of the play to keep names straight
     * and still answer within a minute or so.
     */
    static final int PAGES_PER_REQUEST = 6;
    private static final int CHARS_PER_REQUEST = 18_000;
    /** Requests on the way at once. */
    private static final int IN_FLIGHT = 3;
    /** Rows of the page before a request sent along, as read on the phone. */
    private static final int CONTEXT_ROWS = 8;

    interface Progress {
        void pages(int done, int total);
    }

    /** One page after tidying. */
    static final class Page {
        /** False for a page that is not part of the play. */
        final boolean play;
        final List<String> rows;
        /** Gemini tidied this page; false when the phone's own reading was kept. */
        final boolean tidied;

        Page(boolean play, List<String> rows, boolean tidied) {
            this.play = play;
            this.rows = rows;
            this.tidied = tidied;
        }
    }

    /** The pages, and why some could not be tidied (null when all were). */
    static final class Outcome {
        final List<Page> pages;
        final String failure;

        Outcome(List<Page> pages, String failure) {
            this.pages = pages;
            this.failure = failure;
        }

        int tidied() {
            int count = 0;
            for (Page page : pages) {
                count += page.tidied ? 1 : 0;
            }
            return count;
        }
    }

    /** The service refused or cannot be reached; the remaining pages keep the phone's reading. */
    private static final class Unavailable extends IOException {
        Unavailable(String message) {
            super(message);
        }
    }

    private ScriptTidy() {}

    /**
     * Tidies the pages in order; the answer has one entry per page. Pages Gemini could not tidy keep
     * their rows. A few requests run at once; each carries the end of the page before it as read on
     * the phone, so a speech that goes on across the break is still seen as one. Throws only when
     * the user stops the import.
     */
    static Outcome tidy(Context context, List<List<String>> pages, Progress progress, BooleanSupplier cancelled)
        throws ScriptImport.CancelledException {
        String[] failure = {null};
        List<Page> result = new ArrayList<>();
        for (List<String> rows : pages) {
            result.add(new Page(true, rows, false));
        }
        List<int[]> batches = new ArrayList<>();
        for (int start = 0; start < pages.size(); ) {
            int end = start;
            int chars = 0;
            while (end < pages.size() && end - start < PAGES_PER_REQUEST
                && (end == start || chars + length(pages.get(end)) <= CHARS_PER_REQUEST)) {
                chars += length(pages.get(end));
                end++;
            }
            batches.add(new int[] {start, end});
            start = end;
        }
        StudioVoices studio = StudioVoices.get(context);
        Set<String> roles = java.util.Collections.synchronizedSet(new LinkedHashSet<>());
        ExecutorService requests = Executors.newFixedThreadPool(IN_FLIGHT);
        List<Future<JSONObject>> sent = new ArrayList<>();
        boolean available = true;
        try {
            for (int b = 0; b < batches.size(); b++) {
                ScriptImport.check(cancelled);
                if (progress != null) {
                    progress.pages(batches.get(b)[0], pages.size());
                }
                // The first pages go alone, so the others start knowing the characters' names.
                int ahead = b == 0 ? 1 : IN_FLIGHT;
                for (int next = sent.size(); available && next < batches.size() && next < b + ahead; next++) {
                    JSONObject body;
                    try {
                        body = request(pages, batches.get(next)[0], batches.get(next)[1], roles);
                    } catch (JSONException error) {
                        Log.w(TAG, "Could not write the pages to tidy", error);
                        return new Outcome(result, "JSON " + error.getMessage());
                    }
                    sent.add(requests.submit(() -> post(studio, body)));
                }
                if (b >= sent.size()) {
                    break;
                }
                int start = batches.get(b)[0];
                int end = batches.get(b)[1];
                try {
                    JSONArray tidied = await(sent.get(b), cancelled).getJSONArray("pages");
                    for (int i = 0; i < tidied.length(); i++) {
                        JSONObject page = tidied.getJSONObject(i);
                        int index = page.getInt("page") - 1;
                        if (index < start || index >= end) {
                            continue;
                        }
                        if (page.optBoolean("kept")) {
                            failure[0] = "Kept page " + (index + 1) + ": " + page.optString("reason", "?");
                            continue;
                        }
                        List<String> rows = strings(page.getJSONArray("rows"));
                        boolean play = page.getBoolean("play");
                        result.set(index, new Page(play, rows, true));
                        if (play) {
                            roles.addAll(rolesOf(rows));
                        }
                    }
                } catch (ExecutionException failed) {
                    Log.w(TAG, "Could not tidy scanned pages", failed.getCause());
                    Throwable cause = failed.getCause() == null ? failed : failed.getCause();
                    failure[0] = cause instanceof IOException && cause.getMessage() != null ? cause.getMessage()
                        : cause.getClass().getSimpleName() + (cause.getMessage() == null ? "" : ": " + cause.getMessage());
                    if (failed.getCause() instanceof Unavailable) {
                        // Offline or the month's pages are used up: no more pages are sent.
                        available = false;
                    }
                } catch (JSONException error) {
                    Log.w(TAG, "Unexpected tidied pages", error);
                    failure[0] = "JSON " + error.getMessage();
                }
            }
            if (available) {
                ScriptImport.check(cancelled);
                result = checkCast(studio, result);
            }
            if (progress != null) {
                progress.pages(pages.size(), pages.size());
            }
            Outcome outcome = new Outcome(result, null);
            return outcome.tidied() < pages.size() ? new Outcome(result, failure[0] == null
                ? "Not sent: " + (available ? "?" : "stopped after a refusal") : failure[0]) : outcome;
        } finally {
            requests.shutdownNow();
        }
    }

    private static int length(List<String> rows) {
        int length = 0;
        for (String row : rows) {
            length += row.length() + 1;
        }
        return length;
    }

    private static JSONObject request(List<List<String>> pages, int start, int end, Set<String> roles)
        throws JSONException {
        JSONArray list = new JSONArray();
        for (int i = start; i < end; i++) {
            list.put(new JSONObject().put("page", i + 1).put("rows", new JSONArray(nonEmpty(pages.get(i)))));
        }
        List<String> before = new ArrayList<>();
        for (int i = start - 1; i >= 0 && before.isEmpty(); i--) {
            before = nonEmpty(pages.get(i));
        }
        before = before.subList(Math.max(0, before.size() - CONTEXT_ROWS), before.size());
        JSONArray names;
        synchronized (roles) {
            names = new JSONArray(new ArrayList<>(roles));
        }
        return new JSONObject().put("roles", names).put("context", new JSONArray(before)).put("pages", list);
    }

    private static List<String> nonEmpty(List<String> rows) {
        List<String> kept = new ArrayList<>();
        for (String row : rows) {
            if (!row.trim().isEmpty()) {
                kept.add(row);
            }
        }
        return kept;
    }

    /** Waits for the answer while the user can still stop the import. */
    private static JSONObject await(Future<JSONObject> answer, BooleanSupplier cancelled)
        throws ScriptImport.CancelledException, ExecutionException {
        while (true) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                answer.cancel(true);
                throw new ScriptImport.CancelledException();
            }
            try {
                return answer.get(300, TimeUnit.MILLISECONDS);
            } catch (TimeoutException waiting) {
                // Ask again after checking whether the import was stopped.
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ScriptImport.CancelledException();
            } catch (java.util.concurrent.CancellationException stopped) {
                throw new ExecutionException(stopped);
            }
        }
    }

    /**
     * Has the Worker check the names that start speeches (see {@link TidyCast}) and applies the
     * answer. When the check cannot be made the pages stay as tidied.
     */
    private static List<Page> checkCast(StudioVoices studio, List<Page> pages) {
        List<TidyCast.Name> names = TidyCast.names(pages);
        if (names.isEmpty()) {
            return pages;
        }
        try {
            JSONArray list = new JSONArray();
            for (TidyCast.Name name : names) {
                list.put(new JSONObject().put("name", name.name).put("count", name.count)
                    .put("examples", new JSONArray(name.examples)));
            }
            JSONObject body = new JSONObject().put("names", list)
                .put("cast", new JSONArray(TidyCast.castList(pages)));
            JSONArray answer = post(studio, body, "/v1/tidy/cast").getJSONArray("names");
            java.util.Map<String, TidyCast.Decision> decisions = new java.util.HashMap<>();
            for (int i = 0; i < answer.length(); i++) {
                JSONObject entry = answer.getJSONObject(i);
                String name = entry.optString("name", "");
                if (!name.isEmpty()) {
                    decisions.put(name, new TidyCast.Decision(TidyCast.kind(entry.optString("kind")),
                        entry.optString("as", name).isEmpty() ? name : entry.optString("as", name)));
                }
            }
            return TidyCast.apply(pages, decisions);
        } catch (IOException | JSONException | RuntimeException error) {
            Log.w(TAG, "Could not check the cast", error);
            return pages;
        }
    }

    private static JSONObject post(StudioVoices studio, JSONObject body) throws IOException, JSONException {
        return post(studio, body, "/v1/tidy");
    }

    private static JSONObject post(StudioVoices studio, JSONObject body, String path)
        throws IOException, JSONException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(StudioVoices.WORKER + path)
                .openConnection();
            connection.setConnectTimeout(15_000);
            // The Worker may try several models in turn before it answers; leaving earlier would only
            // send the same pages again.
            connection.setReadTimeout(300_000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(bytes.length);
            connection.setRequestProperty("Content-Type", "application/json");
            try {
                connection.setRequestProperty("Authorization", "Bearer " + studio.workerToken(attempt > 0));
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
                int code = connection.getResponseCode();
                if (code == 200) {
                    return new JSONObject(new String(readAll(connection.getInputStream()), StandardCharsets.UTF_8));
                }
                String answer = "";
                if (connection.getErrorStream() != null) {
                    answer = new String(readAll(connection.getErrorStream()), StandardCharsets.UTF_8);
                }
                String reason = "HTTP " + code + " " + answer.replaceAll("\\s+", " ").trim();
                if (reason.length() > 200) {
                    reason = reason.substring(0, 200);
                }
                if (code == 400 || code == 402 || code == 404 || code == 429) {
                    // The month's pages are used up, or the Worker does not tidy pages.
                    throw new Unavailable(reason);
                }
                last = new IOException(reason);
            } catch (java.net.UnknownHostException offline) {
                throw new Unavailable("Offline: " + offline.getMessage());
            } catch (Unavailable refused) {
                throw refused;
            } catch (IOException error) {
                last = new IOException(error.getClass().getSimpleName()
                    + (error.getMessage() == null ? "" : ": " + error.getMessage()), error);
            } finally {
                connection.disconnect();
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("Stopped");
            }
            try {
                Thread.sleep(2000L << attempt);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            }
        }
        throw last;
    }

    private static List<String> strings(JSONArray array) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "").trim();
            if (!value.isEmpty()) {
                list.add(value);
            }
        }
        return list;
    }

    /** The role names that rows start with, as "ROLE: text" writes them. */
    static List<String> rolesOf(List<String> rows) {
        List<String> roles = new ArrayList<>();
        for (String row : rows) {
            int colon = row.indexOf(": ");
            if (colon > 1 && colon <= 40 && !row.startsWith("*") && !row.startsWith("(")) {
                String name = row.substring(0, colon).trim();
                // A heading or a direction about several characters taken for a name must not be
                // sent on as a known character: the next pages would repeat it.
                if (Scene.isRoleName(name) && !Scene.notACharacter(name) && !Scene.isJointCue(name)
                    && !roles.contains(name)) {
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
