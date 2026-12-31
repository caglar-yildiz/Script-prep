package com.scriptprep.app;

import android.content.Context;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Where the ready texts are read from: the files that come with the app, and on top of them what
 * memostage.com has changed since. index.json names every file with its SHA-256, so only changed
 * files are downloaded, and nothing is used before all of them are there and can be read. Without a
 * connection, or when anything is wrong, the texts stay as they are.
 */
final class ReadyStore {
    /** The files that come with the app. */
    interface Files {
        InputStream open(String path) throws IOException;
    }

    /** Gets a file of the site; fails when it is longer than the limit. */
    interface Site {
        byte[] get(String path, int limit) throws IOException;
    }

    /** One complete set of texts. It stays readable until the app starts again, also after an update. */
    static final class Texts {
        private final Files app;
        private final File folder;
        private final Index own;
        private final Index index;

        private Texts(Files app, File folder, Index own, Index index) {
            this.app = app;
            this.folder = folder;
            this.own = own;
            this.index = index;
        }

        String read(String path) throws IOException {
            String hash = index.files.get(path);
            if (hash == null) {
                throw new IOException("No such ready text: " + path);
            }
            boolean ours = hash.equals(own.files.get(path));
            try (InputStream input = ours ? app.open(path) : new FileInputStream(new File(folder, hash))) {
                return new String(bytes(input, LARGEST_FILE), StandardCharsets.UTF_8);
            }
        }
    }

    private static final class Index {
        final long made;
        final Map<String, String> files = new HashMap<>();

        Index(byte[] data) throws JSONException {
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            if (root.getInt("format") != FORMAT) {
                throw new JSONException("Another format: " + root.getInt("format"));
            }
            made = root.getLong("made");
            JSONObject entries = root.getJSONObject("files");
            for (Iterator<String> paths = entries.keys(); paths.hasNext();) {
                String path = paths.next();
                String hash = entries.getString(path);
                if (!PATH.matcher(path).matches() || !HASH.matcher(hash).matches()) {
                    throw new JSONException("Not a ready text: " + path);
                }
                files.put(path, hash);
            }
        }
    }

    private static final String SITE = "https://memostage.com/app/ready/";
    private static final String INDEX = "index.json";
    private static final int FORMAT = 1;
    private static final Pattern PATH = Pattern.compile("[a-z]{2}/(catalog\\.json|speeches\\.json|(plays|scenes)/[a-z0-9-]+\\.txt)");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final int LARGEST_FILE = 8 << 20;
    private static final long CHECK_EVERY = 6 * 60 * 60 * 1000L;
    private static final String CHECKED_PREFERENCE = "ready_checked";
    private static ReadyStore instance;

    private final Files app;
    private final File folder;
    private final Index own;
    private final AtomicBoolean checking = new AtomicBoolean();
    private Texts current;
    private Texts next;

    static synchronized ReadyStore get(Context context) {
        if (instance == null) {
            Context application = context.getApplicationContext();
            instance = new ReadyStore(path -> application.getAssets().open("ready/" + path),
                new File(application.getNoBackupFilesDir(), "ready"));
        }
        return instance;
    }

    ReadyStore(Files app, File folder) {
        this.app = app;
        this.folder = folder;
        try (InputStream input = app.open(INDEX)) {
            own = new Index(bytes(input, LARGEST_FILE));
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("The ready texts of this build are broken", error);
        }
        Index saved = saved();
        current = new Texts(app, folder, own, saved == null ? own : saved);
        clean(saved);
    }

    /** What was downloaded earlier, when it is newer than what came with the app and still complete. */
    private Index saved() {
        File file = new File(folder, INDEX);
        if (!file.exists()) {
            return null;
        }
        try (InputStream input = new FileInputStream(file)) {
            Index index = new Index(bytes(input, LARGEST_FILE));
            return index.made > own.made && missing(index).isEmpty() ? index : null;
        } catch (IOException | JSONException error) {
            return null;
        }
    }

    /** The files of an index that are neither in the app nor downloaded: path to hash. */
    private Map<String, String> missing(Index index) {
        Map<String, String> missing = new HashMap<>();
        for (Map.Entry<String, String> file : index.files.entrySet()) {
            if (!file.getValue().equals(own.files.get(file.getKey())) && !new File(folder, file.getValue()).exists()) {
                missing.put(file.getKey(), file.getValue());
            }
        }
        return missing;
    }

    /** Deletes what the texts in use do not need; files of an unfinished download only cost a new download. */
    private void clean(Index index) {
        File[] files = folder.listFiles();
        if (files == null) {
            return;
        }
        Set<String> used = new HashSet<>();
        if (index != null) {
            used.addAll(index.files.values());
            used.add(INDEX);
        }
        for (File file : files) {
            // A complete file may belong to a download that goes on now, so it stays while that is recent.
            boolean recent = System.currentTimeMillis() - file.lastModified() < 7 * 24 * 60 * 60 * 1000L;
            if (!used.contains(file.getName()) && !(recent && HASH.matcher(file.getName()).matches())) {
                file.delete();
            }
        }
    }

    synchronized Texts texts() {
        return current;
    }

    /** Starts using texts that were downloaded meanwhile. True when there were any. */
    synchronized boolean adopt() {
        if (next == null) {
            return false;
        }
        current = next;
        next = null;
        return true;
    }

    /** Looks for newer texts on the site in the background, a few times a day at most. */
    void check(Context context) {
        android.content.SharedPreferences preferences = context.getSharedPreferences("script_prep", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long since = now - preferences.getLong(CHECKED_PREFERENCE, 0);
        if (since >= 0 && since < CHECK_EVERY || !checking.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                refresh(ReadyStore::download);
                preferences.edit().putLong(CHECKED_PREFERENCE, now).apply();
            } catch (IOException | JSONException | RuntimeException error) {
                Log.i("ReadyStore", "The ready texts stay as they are", error);
            } finally {
                checking.set(false);
            }
        }, "ready-texts").start();
    }

    /** Downloads what is new. The texts in use only change with the next {@link #adopt}. */
    boolean refresh(Site site) throws IOException, JSONException {
        byte[] data = site.get(INDEX, LARGEST_FILE);
        Index index = new Index(data);
        long made;
        synchronized (this) {
            made = (next == null ? current : next).index.made;
        }
        if (index.made <= made) {
            return false;
        }
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("No folder for the ready texts");
        }
        for (Map.Entry<String, String> file : missing(index).entrySet()) {
            byte[] content = site.get(file.getKey(), LARGEST_FILE);
            if (!hash(content).equals(file.getValue())) {
                throw new IOException("Not the file of the index: " + file.getKey());
            }
            save(content, file.getValue());
        }
        Texts texts = new Texts(app, folder, own, index);
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            ReadyTexts.read(language, texts).check(index.files.keySet());
        }
        save(data, INDEX);
        synchronized (this) {
            next = texts;
        }
        return true;
    }

    private void save(byte[] content, String name) throws IOException {
        File part = new File(folder, name + ".part");
        try (FileOutputStream output = new FileOutputStream(part)) {
            output.write(content);
            output.getFD().sync();
        }
        if (!part.renameTo(new File(folder, name))) {
            throw new IOException("Could not keep " + name);
        }
    }

    private static byte[] download(String path, int limit) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(SITE + path).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setUseCaches(false);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException(path + ": " + connection.getResponseCode());
            }
            try (InputStream input = connection.getInputStream()) {
                return bytes(input, limit);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] bytes(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 14];
        for (int count; (count = input.read(buffer)) > 0;) {
            output.write(buffer, 0, count);
            if (output.size() > limit) {
                throw new IOException("Too long");
            }
        }
        return output.toByteArray();
    }

    static String hash(byte[] data) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte value : MessageDigest.getInstance("SHA-256").digest(data)) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
