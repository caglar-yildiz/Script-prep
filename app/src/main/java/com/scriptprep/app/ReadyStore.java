package com.scriptprep.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The ready texts of memostage.com. None of them come with the app: the lists of a language are
 * downloaded when the app opens, and the text of a play or a scene when someone opens it. All of it
 * stays on the phone, so what was opened once also works without a connection. index.json names
 * every file with its SHA-256: a file is only downloaded when it changed, and only used when it is
 * the one of the index.
 */
final class ReadyStore {
    /** Gets a file of the site; fails when it is longer than the limit. */
    interface Site {
        byte[] get(String path, int limit) throws IOException;
    }

    /** What the site has: the hash of every file by its path. */
    static final class Index {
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
    /** Coming back to the app looks again after this long; a new start always looks. */
    private static final long CHECK_EVERY = 15 * 60 * 1000L;
    private static ReadyStore instance;

    private final File folder;
    /** One thing at a time, so two downloads never work on the same files. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> new Thread(task, "ready-texts"));
    private final Map<ScriptLanguage, ReadyTexts> loaded = new EnumMap<>(ScriptLanguage.class);
    /** Null until the first download. */
    private Index current;
    private Index next;
    private long checked = -CHECK_EVERY;

    static synchronized ReadyStore get(Context context) {
        if (instance == null) {
            instance = new ReadyStore(new File(context.getApplicationContext().getNoBackupFilesDir(), "ready"));
        }
        return instance;
    }

    ReadyStore(File folder) {
        this.folder = folder;
        try (InputStream input = new FileInputStream(new File(folder, INDEX))) {
            current = new Index(bytes(input, LARGEST_FILE));
        } catch (IOException | JSONException error) {
            current = null;
        }
        clean();
    }

    /** Deletes what the texts in use do not have any more. */
    private void clean() {
        File[] files = folder.listFiles();
        if (files == null) {
            return;
        }
        Set<String> used = new HashSet<>();
        if (current != null) {
            used.addAll(current.files.values());
            used.add(INDEX);
        }
        for (File file : files) {
            if (!used.contains(file.getName())) {
                file.delete();
            }
        }
    }

    /** The lists of a language, or null while they are not on the phone. */
    synchronized ReadyTexts texts(ScriptLanguage language) {
        ReadyTexts texts = loaded.get(language);
        if (texts == null && current != null && has(current, catalog(language)) && has(current, speeches(language))) {
            try {
                texts = read(language, current);
                loaded.put(language, texts);
            } catch (IOException | JSONException error) {
                // A damaged file: without it the lists are downloaded again.
                file(current, catalog(language)).delete();
                file(current, speeches(language)).delete();
            }
        }
        return texts;
    }

    private ReadyTexts read(ScriptLanguage language, Index index) throws IOException, JSONException {
        return ReadyTexts.parse(language, read(index, catalog(language)), read(index, speeches(language)));
    }

    /** Whether the text of a play or a scene is on the phone. */
    synchronized boolean has(String path) {
        return current != null && has(current, path);
    }

    /** The text of a play or a scene, or null while it is not on the phone. */
    synchronized String text(String path) {
        try {
            return has(path) ? read(current, path) : null;
        } catch (IOException error) {
            return null;
        }
    }

    /** Starts using lists that were downloaded meanwhile. True when there were any. */
    synchronized boolean adopt() {
        if (next == null) {
            return false;
        }
        current = next;
        next = null;
        loaded.clear();
        return true;
    }

    /** Whether the site was looked at only a moment ago. */
    synchronized boolean recent() {
        return SystemClock.elapsedRealtime() - checked < CHECK_EVERY;
    }

    /** Downloads the newest lists in the background; {@code done} hears on the main thread whether that worked. */
    void update(ScriptLanguage language, Consumer<Boolean> done) {
        run(() -> {
            refresh(ReadyStore::download, language);
            synchronized (this) {
                checked = SystemClock.elapsedRealtime();
            }
        }, done);
    }

    /** Downloads the text of a play or a scene in the background. */
    void fetch(ScriptLanguage language, String path, Consumer<Boolean> done) {
        run(() -> fetch(ReadyStore::download, language, path), done);
    }

    private interface Task {
        void run() throws IOException, JSONException;
    }

    private void run(Task task, Consumer<Boolean> done) {
        worker.execute(() -> {
            boolean worked = false;
            try {
                task.run();
                worked = true;
            } catch (IOException | JSONException | RuntimeException error) {
                Log.i("ReadyStore", "The ready texts could not be downloaded", error);
            }
            boolean result = worked;
            new Handler(Looper.getMainLooper()).post(() -> done.accept(result));
        });
    }

    /**
     * Downloads what is new in the lists of a language, and of the others that are on the phone. Lists
     * in use only change with the next {@link #adopt}. True when there is something to adopt.
     */
    boolean refresh(Site site, ScriptLanguage language) throws IOException, JSONException {
        byte[] data = site.get(INDEX, LARGEST_FILE);
        Index index = new Index(data);
        Index known;
        Set<ScriptLanguage> languages = new HashSet<>(Set.of(language));
        synchronized (this) {
            known = next == null ? current : next;
            for (ScriptLanguage other : ReadyTexts.LANGUAGES) {
                if (known != null && has(known, catalog(other)) && has(known, speeches(other))) {
                    languages.add(other);
                }
            }
        }
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("No folder for the ready texts");
        }
        for (ScriptLanguage wanted : languages) {
            get(site, index, catalog(wanted));
            get(site, index, speeches(wanted));
            read(wanted, index).check(index.files.keySet());
        }
        // The site is always right, also when it went back to an earlier version.
        if (known != null && known.files.equals(index.files)) {
            return false;
        }
        save(data, INDEX);
        synchronized (this) {
            next = index;
        }
        return true;
    }

    /** Downloads one text. When the site changed since the lists were read, the new lists come along to adopt. */
    void fetch(Site site, ScriptLanguage language, String path) throws IOException, JSONException {
        Index index;
        synchronized (this) {
            index = current;
        }
        try {
            if (index == null) {
                throw new IOException("No lists yet");
            }
            get(site, index, path);
        } catch (IOException error) {
            refresh(site, language);
            synchronized (this) {
                index = next == null ? current : next;
            }
            get(site, index, path);
        }
    }

    private void get(Site site, Index index, String path) throws IOException {
        String hash = index.files.get(path);
        if (hash == null) {
            throw new IOException("No such ready text: " + path);
        }
        if (has(index, path)) {
            return;
        }
        byte[] content = site.get(path, LARGEST_FILE);
        if (!hash(content).equals(hash)) {
            throw new IOException("Not the file of the index: " + path);
        }
        save(content, hash);
    }

    private static String catalog(ScriptLanguage language) {
        return language.code + "/catalog.json";
    }

    private static String speeches(ScriptLanguage language) {
        return language.code + "/speeches.json";
    }

    private File file(Index index, String path) {
        return new File(folder, String.valueOf(index.files.get(path)));
    }

    private boolean has(Index index, String path) {
        return file(index, path).isFile();
    }

    private String read(Index index, String path) throws IOException {
        try (InputStream input = new FileInputStream(file(index, path))) {
            return new String(bytes(input, LARGEST_FILE), StandardCharsets.UTF_8);
        }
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
