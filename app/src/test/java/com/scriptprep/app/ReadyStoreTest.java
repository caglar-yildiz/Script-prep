package com.scriptprep.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The texts that come with the app, and newer ones from the site on top of them. */
public class ReadyStoreTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final Map<String, byte[]> app = files(100, "Old words.");
    private final List<String> downloaded = new ArrayList<>();

    public ReadyStoreTest() throws JSONException {}

    /** A small set of texts; "gone" is only in the first one and "new" only in later ones. */
    private static Map<String, byte[]> files(long made, String words) throws JSONException {
        Map<String, byte[]> files = new HashMap<>();
        String other = made == 100 ? "gone" : "new";
        for (String language : List.of("tr", "en", "it")) {
            JSONArray plays = new JSONArray();
            for (String slug : List.of("play", other)) {
                plays.put(new JSONObject().put("slug", slug).put("title", slug).put("sections", new JSONArray()
                    .put(new JSONObject().put("act", 1).put("number", 1).put("lines", 1).put("cast", new JSONArray().put("ANNA")))));
                files.put(language + "/plays/" + slug + ".txt", bytes("ANNA: " + (slug.equals("play") ? words : slug)));
            }
            files.put(language + "/catalog.json", bytes(new JSONObject().put("plays", plays).put("scenes", new JSONArray()).toString()));
            files.put(language + "/speeches.json", bytes(new JSONArray().put(new JSONObject().put("id", "speech").put("title", "Speech")
                .put("parts", new JSONArray().put(new JSONObject().put("lines", new JSONArray().put("Line"))))).toString()));
        }
        index(files, made, 1);
        return files;
    }

    private static void index(Map<String, byte[]> files, long made, int format) throws JSONException {
        files.remove("index.json");
        JSONObject hashes = new JSONObject();
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            hashes.put(file.getKey(), ReadyStore.hash(file.getValue()));
        }
        files.put("index.json", bytes(new JSONObject().put("format", format).put("made", made).put("files", hashes).toString()));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private ReadyStore start(Map<String, byte[]> own) {
        return new ReadyStore(path -> new ByteArrayInputStream(own.get(path)), new File(folder.getRoot(), "ready"));
    }

    private ReadyStore.Site site(Map<String, byte[]> files) {
        return (path, limit) -> {
            downloaded.add(path);
            if (!files.containsKey(path)) {
                throw new IOException("404 " + path);
            }
            return files.get(path);
        };
    }

    private static String words(ReadyStore store) throws Exception {
        ReadyTexts texts = ReadyTexts.read(ScriptLanguage.TURKISH, store.texts());
        return texts.text(texts.play("play"));
    }

    @Test
    public void newerTextsAreUsedAfterAdoptingAndAfterTheNextStart() throws Exception {
        ReadyStore store = start(app);
        ReadyTexts open = ReadyTexts.read(ScriptLanguage.TURKISH, store.texts());
        assertTrue(store.refresh(site(files(200, "New words."))));
        assertEquals("ANNA: Old words.", words(store));
        assertTrue(store.adopt());
        assertFalse(store.adopt());
        assertEquals("ANNA: New words.", words(store));
        // A list that was open before still reads its own texts.
        assertEquals("ANNA: gone", open.text(open.play("gone")));

        ReadyTexts again = ReadyTexts.read(ScriptLanguage.TURKISH, start(app).texts());
        assertEquals("ANNA: New words.", again.text(again.play("play")));
        assertEquals("ANNA: new", again.text(again.play("new")));
        assertNull(again.play("gone"));
    }

    @Test
    public void onlyChangedFilesAreDownloaded() throws Exception {
        ReadyStore store = start(app);
        store.refresh(site(files(200, "Old words.")));
        assertFalse(downloaded.contains("tr/plays/play.txt"));
        assertFalse(downloaded.contains("tr/speeches.json"));
        assertTrue(downloaded.contains("tr/plays/new.txt"));
        downloaded.clear();
        assertFalse(store.refresh(site(files(200, "Old words."))));
        assertEquals(List.of("index.json"), downloaded);
    }

    @Test
    public void anUnfinishedDownloadChangesNothingAndGoesOnLater() throws Exception {
        ReadyStore store = start(app);
        Map<String, byte[]> partly = files(200, "New words.");
        partly.remove("it/plays/new.txt");
        assertThrows(IOException.class, () -> store.refresh(site(partly)));
        assertFalse(store.adopt());
        assertEquals("ANNA: Old words.", words(start(app)));
        int before = downloaded.size();
        ReadyStore later = start(app);
        assertTrue(later.refresh(site(files(200, "New words."))));
        assertTrue(downloaded.size() - before < files(200, "New words.").size() - 3);
        assertTrue(later.adopt());
        assertEquals("ANNA: New words.", words(later));
    }

    @Test
    public void brokenTextsAreNeverUsed() throws Exception {
        Map<String, byte[]> wrongFile = files(200, "New words.");
        wrongFile.put("tr/plays/play.txt", bytes("<html>"));
        Map<String, byte[]> otherFormat = files(200, "New words.");
        index(otherFormat, 200, 2);
        Map<String, byte[]> withoutPlay = files(200, "New words.");
        withoutPlay.remove("tr/plays/new.txt");
        index(withoutPlay, 200, 1);
        Map<String, byte[]> outside = files(200, "New words.");
        outside.put("../outside.txt", bytes("x"));
        index(outside, 200, 1);
        Map<String, byte[]> page = new HashMap<>(Map.of("index.json", bytes("<html>")));
        for (Map<String, byte[]> bad : List.of(wrongFile, otherFormat, withoutPlay, outside, page)) {
            ReadyStore store = start(app);
            assertThrows(Exception.class, () -> store.refresh(site(bad)));
            assertFalse(store.adopt());
        }
    }

    @Test
    public void anUpdateOfTheAppReplacesOlderDownloads() throws Exception {
        start(app).refresh(site(files(200, "New words.")));
        assertEquals("ANNA: Newest words.", words(start(files(300, "Newest words."))));
        assertFalse(new File(folder.getRoot(), "ready/index.json").exists());
    }

    @Test
    public void aLostDownloadFallsBackToTheApp() throws Exception {
        start(app).refresh(site(files(200, "New words.")));
        assertTrue(new File(folder.getRoot(), "ready/" + ReadyStore.hash(bytes("ANNA: New words."))).delete());
        assertEquals("ANNA: Old words.", words(start(app)));
    }

    @Test
    public void theIndexOfTheAppMatchesItsFiles() throws Exception {
        Path root = Paths.get("src/main/assets/ready");
        JSONObject files = new JSONObject(new String(Files.readAllBytes(root.resolve("index.json")), StandardCharsets.UTF_8))
            .getJSONObject("files");
        Set<String> paths = new HashSet<>();
        files.keys().forEachRemaining(paths::add);
        for (String path : paths) {
            assertEquals(path, files.getString(path), ReadyStore.hash(Files.readAllBytes(root.resolve(path))));
        }
        ReadyStore store = new ReadyStore(path -> Files.newInputStream(root.resolve(path)), folder.getRoot());
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            ReadyTexts.read(language, store.texts()).check(paths);
        }
    }
}
