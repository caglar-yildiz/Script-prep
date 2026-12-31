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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The ready texts are downloaded from the site, kept on the phone and renewed when the site changes. */
public class ReadyStoreTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final Map<String, byte[]> old = files(100, "Old words.");
    private final List<String> downloaded = new ArrayList<>();

    public ReadyStoreTest() throws JSONException {}

    /** A small set of texts; "gone" is only in the first one and "new" only in later ones. */
    private static Map<String, byte[]> files(long made, String words) throws JSONException {
        Map<String, byte[]> files = new HashMap<>();
        String other = made == 100 ? "gone" : "new";
        for (String language : List.of("tr", "en", "it")) {
            JSONArray plays = new JSONArray();
            for (String slug : List.of("play", other)) {
                plays.put(new JSONObject().put("slug", slug).put("title", slug + " " + language).put("sections", new JSONArray()
                    .put(new JSONObject().put("act", 1).put("number", 1).put("lines", 1).put("cast", new JSONArray().put("ANNA")))));
                files.put(language + "/plays/" + slug + ".txt", bytes("ANNA: " + (slug.equals("play") ? words : slug)));
            }
            files.put(language + "/catalog.json", bytes(new JSONObject().put("plays", plays).put("scenes", new JSONArray()).toString()));
            files.put(language + "/speeches.json", bytes(new JSONArray().put(new JSONObject().put("id", "speech").put("title", "Speech " + language)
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

    /** The app as it starts, with what it downloaded before. */
    private ReadyStore start() {
        return new ReadyStore(new File(folder.getRoot(), "ready"));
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

    private static final String PLAY = "tr/plays/play.txt";

    /** A phone that has the old lists and one old play. */
    private ReadyStore used() throws Exception {
        ReadyStore store = start();
        store.refresh(site(old), ScriptLanguage.TURKISH);
        store.adopt();
        store.fetch(site(old), ScriptLanguage.TURKISH, PLAY);
        downloaded.clear();
        return store;
    }

    @Test
    public void theFirstStartGetsOnlyTheListsOfTheLanguage() throws Exception {
        ReadyStore store = start();
        assertNull(store.texts(ScriptLanguage.TURKISH));
        assertTrue(store.refresh(site(old), ScriptLanguage.TURKISH));
        assertEquals(List.of("index.json", "tr/catalog.json", "tr/speeches.json"), downloaded);
        assertTrue(store.adopt());
        assertEquals(2, store.texts(ScriptLanguage.TURKISH).plays.size());
        assertNull(store.texts(ScriptLanguage.ENGLISH));
        // Another language is picked: nothing new on the site, but its lists come along.
        assertFalse(store.refresh(site(old), ScriptLanguage.ENGLISH));
        assertEquals(2, store.texts(ScriptLanguage.ENGLISH).plays.size());
    }

    @Test
    public void aTextIsDownloadedOnceAndStaysWithoutAConnection() throws Exception {
        ReadyStore store = used();
        assertEquals("ANNA: Old words.", store.text(PLAY));
        assertNull(store.text("tr/plays/gone.txt"));
        store.fetch(site(old), ScriptLanguage.TURKISH, PLAY);
        assertTrue(downloaded.isEmpty());

        ReadyStore offline = start();
        assertThrows(IOException.class, () -> offline.refresh(site(Map.of()), ScriptLanguage.TURKISH));
        assertEquals(2, offline.texts(ScriptLanguage.TURKISH).plays.size());
        assertEquals("ANNA: Old words.", offline.text(PLAY));
        assertThrows(IOException.class, () -> offline.fetch(site(Map.of()), ScriptLanguage.TURKISH, "tr/plays/gone.txt"));
        assertNull(offline.text("tr/plays/gone.txt"));
    }

    @Test
    public void newerListsAreUsedAfterAdoptingAndAfterTheNextStart() throws Exception {
        ReadyStore store = used();
        assertTrue(store.refresh(site(files(200, "New words.")), ScriptLanguage.TURKISH));
        assertNull(store.texts(ScriptLanguage.TURKISH).play("new"));
        assertEquals("ANNA: Old words.", store.text(PLAY));
        assertTrue(store.adopt());
        assertFalse(store.adopt());
        for (ReadyStore now : List.of(store, start())) {
            assertNull(now.texts(ScriptLanguage.TURKISH).play("gone"));
            assertTrue(now.texts(ScriptLanguage.TURKISH).play("new") != null);
            // The changed text is not the one on the phone any more.
            assertFalse(now.has(PLAY));
        }
    }

    @Test
    public void onlyWhatChangedIsDownloadedAgain() throws Exception {
        ReadyStore store = used();
        assertTrue(store.refresh(site(files(200, "Old words.")), ScriptLanguage.TURKISH));
        assertEquals(List.of("index.json", "tr/catalog.json"), downloaded);
        store.adopt();
        assertEquals("ANNA: Old words.", store.text(PLAY));
        downloaded.clear();
        assertFalse(store.refresh(site(files(200, "Old words.")), ScriptLanguage.TURKISH));
        assertEquals(List.of("index.json"), downloaded);
    }

    @Test
    public void theListsOfEveryLanguageInUseAreRenewed() throws Exception {
        ReadyStore store = used();
        store.refresh(site(old), ScriptLanguage.ITALIAN);
        store.refresh(site(files(200, "New words.")), ScriptLanguage.TURKISH);
        store.adopt();
        assertTrue(store.texts(ScriptLanguage.ITALIAN).play("new") != null);
        assertNull(store.texts(ScriptLanguage.ENGLISH));
    }

    @Test
    public void aTextThatChangedSinceTheListsWereReadBringsTheNewLists() throws Exception {
        ReadyStore store = used();
        Map<String, byte[]> changed = files(200, "New words.");
        changed.put("tr/plays/gone.txt", bytes("ANNA: changed"));
        changed.put("tr/catalog.json", old.get("tr/catalog.json"));
        index(changed, 200, 1);
        store.fetch(site(changed), ScriptLanguage.TURKISH, "tr/plays/gone.txt");
        assertNull(store.text("tr/plays/gone.txt"));
        assertTrue(store.adopt());
        assertEquals("ANNA: changed", store.text("tr/plays/gone.txt"));
    }

    @Test
    public void brokenTextsAreNeverUsed() throws Exception {
        Map<String, byte[]> wrongFile = files(200, "New words.");
        wrongFile.put("tr/catalog.json", bytes("<html>"));
        Map<String, byte[]> otherFormat = files(200, "New words.");
        index(otherFormat, 200, 2);
        Map<String, byte[]> withoutPlay = files(200, "New words.");
        withoutPlay.remove("tr/plays/new.txt");
        index(withoutPlay, 200, 1);
        Map<String, byte[]> outside = files(200, "New words.");
        outside.put("../outside.txt", bytes("x"));
        index(outside, 200, 1);
        Map<String, byte[]> page = new HashMap<>(Map.of("index.json", bytes("<html>")));
        used();
        for (Map<String, byte[]> bad : List.of(wrongFile, otherFormat, withoutPlay, outside, page)) {
            ReadyStore store = start();
            assertThrows(Exception.class, () -> store.refresh(site(bad), ScriptLanguage.TURKISH));
            assertFalse(store.adopt());
            assertEquals("ANNA: Old words.", store.text(PLAY));
        }
        Map<String, byte[]> wrongText = new HashMap<>(old);
        wrongText.put("tr/plays/gone.txt", bytes("<html>"));
        ReadyStore store = start();
        assertThrows(IOException.class, () -> store.fetch(site(wrongText), ScriptLanguage.TURKISH, "tr/plays/gone.txt"));
        assertNull(store.text("tr/plays/gone.txt"));
    }

    @Test
    public void damagedListsAreDownloadedAgain() throws Exception {
        used();
        File catalog = new File(folder.getRoot(), "ready/" + ReadyStore.hash(old.get("tr/catalog.json")));
        Files.write(catalog.toPath(), bytes("{"));
        ReadyStore store = start();
        assertNull(store.texts(ScriptLanguage.TURKISH));
        store.refresh(site(old), ScriptLanguage.TURKISH);
        assertEquals(2, store.texts(ScriptLanguage.TURKISH).plays.size());
    }

    @Test
    public void textsTheSiteNoLongerHasAreDeletedAtTheNextStart() throws Exception {
        used().refresh(site(files(200, "New words.")), ScriptLanguage.TURKISH);
        start();
        assertFalse(new File(folder.getRoot(), "ready/" + ReadyStore.hash(bytes("ANNA: Old words."))).exists());
    }

    /** The copy of the site's own files, all of them. */
    @Test
    public void theFilesOfTheSiteAreComplete() throws Exception {
        Path root = Paths.get("src/test/resources/ready");
        ReadyStore.Site site = (path, limit) -> Files.readAllBytes(root.resolve(path));
        ReadyStore store = start();
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            store.refresh(site, language);
        }
        store.adopt();
        for (ScriptLanguage language : ReadyTexts.LANGUAGES) {
            ReadyTexts texts = store.texts(language);
            for (ReadyTexts.Play play : texts.plays) {
                store.fetch(site, language, texts.path(play));
                assertTrue(play.slug, store.has(texts.path(play)));
            }
        }
    }
}
