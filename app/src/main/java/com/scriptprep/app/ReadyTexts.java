package com.scriptprep.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The ready texts of memostage.com: whole plays, scenes and monologues, in Turkish, English and
 * Italian. The files are written by tools/ready-texts/export.mjs; ReadyStore keeps them up to date.
 */
final class ReadyTexts {
    /** The languages that have ready texts, in the order they are offered. */
    static final List<ScriptLanguage> LANGUAGES = List.of(
        ScriptLanguage.TURKISH, ScriptLanguage.ENGLISH, ScriptLanguage.ITALIAN);
    /** Library ids of ready texts: opening the same text again goes back to the same copy. */
    static final String ID_PREFIX = "ready-";

    enum Kind { PLAYS, SCENES, MONOLOGUES }

    enum Filter {
        COMEDY, DRAMA, TRAGEDY, SHORT, FEW_ACTORS, MIXED, MEN, WOMEN, FOR_WOMAN, FOR_MAN;

        static List<Filter> of(Kind kind) {
            return switch (kind) {
                case PLAYS -> List.of(COMEDY, DRAMA, TRAGEDY, SHORT, FEW_ACTORS);
                case SCENES -> List.of(COMEDY, DRAMA, MIXED, MEN, WOMEN);
                case MONOLOGUES -> List.of(FOR_WOMAN, FOR_MAN, DRAMA, COMEDY, SHORT);
            };
        }
    }

    private static final java.util.Map<ScriptLanguage, ReadyTexts> LOADED = new java.util.HashMap<>();

    final ScriptLanguage language;
    final List<Play> plays;
    final List<ShortScene> scenes;
    final List<Monologue> monologues;
    private ReadyStore.Texts files;

    private ReadyTexts(ScriptLanguage language, List<Play> plays, List<ShortScene> scenes, List<Monologue> monologues) {
        this.language = language;
        this.plays = Collections.unmodifiableList(plays);
        this.scenes = Collections.unmodifiableList(scenes);
        this.monologues = Collections.unmodifiableList(monologues);
    }

    /** The texts for someone who reads a language: in that language, or in English where there are none. */
    static ScriptLanguage languageFor(ScriptLanguage wanted) {
        return LANGUAGES.contains(wanted) ? wanted : ScriptLanguage.ENGLISH;
    }

    static synchronized ReadyTexts load(Context context, ScriptLanguage language) {
        ReadyTexts texts = LOADED.get(language);
        if (texts == null) {
            try {
                texts = read(language, ReadyStore.get(context).texts());
            } catch (IOException | JSONException error) {
                throw new IllegalStateException("The ready texts cannot be read: " + language.code, error);
            }
            LOADED.put(language, texts);
        }
        return texts;
    }

    /** Shows texts that were downloaded meanwhile; only while no page of a ready text is open. */
    static synchronized boolean adoptNew(Context context) {
        boolean adopted = ReadyStore.get(context).adopt();
        if (adopted) {
            LOADED.clear();
        }
        return adopted;
    }

    static ReadyTexts read(ScriptLanguage language, ReadyStore.Texts files) throws IOException, JSONException {
        ReadyTexts texts = parse(language, files.read(language.code + "/catalog.json"),
            files.read(language.code + "/speeches.json"));
        texts.files = files;
        return texts;
    }

    /** Fails when something in the lists leads nowhere, so that a broken update is never shown. */
    void check(Set<String> paths) throws JSONException {
        if (plays.isEmpty() || monologues.isEmpty()) {
            throw new JSONException("No texts: " + language.code);
        }
        for (Play play : plays) {
            boolean good = !play.sections.isEmpty() && paths.contains(language.code + "/plays/" + play.slug + ".txt");
            for (Pick pick : play.picks) {
                good &= pick.monologue == null ? pick.section >= 0 && pick.section < play.sections.size()
                    : monologue(pick.monologue) != null;
            }
            if (!good) {
                throw new JSONException("Not complete: " + play.slug);
            }
        }
        for (ShortScene scene : scenes) {
            Play play = scene.play == null ? null : play(scene.play);
            if (scene.play == null ? !paths.contains(language.code + "/scenes/" + scene.id + ".txt")
                : play == null || scene.section < 0 || scene.section >= play.sections.size()) {
                throw new JSONException("Not complete: " + scene.id);
            }
        }
        for (Monologue monologue : monologues) {
            if (monologue.parts.isEmpty()) {
                throw new JSONException("Not complete: " + monologue.id);
            }
        }
    }

    static ReadyTexts parse(ScriptLanguage language, String catalog, String speeches) throws JSONException {
        JSONObject root = new JSONObject(catalog);
        List<Play> plays = new ArrayList<>();
        for (JSONObject entry : objects(root.getJSONArray("plays"))) {
            plays.add(new Play(entry));
        }
        List<ShortScene> scenes = new ArrayList<>();
        for (JSONObject entry : objects(root.getJSONArray("scenes"))) {
            scenes.add(new ShortScene(entry));
        }
        List<Monologue> monologues = new ArrayList<>();
        for (JSONObject entry : objects(new JSONArray(speeches))) {
            monologues.add(new Monologue(entry));
        }
        return new ReadyTexts(language, plays, scenes, monologues);
    }

    /** The whole text of a play, the way the app reads it: headings, ROLE: line, (directions). */
    String text(Play play) {
        return file("plays/" + play.slug);
    }

    /** The text of a scene that is not part of a play here. */
    String text(ShortScene scene) {
        return file("scenes/" + scene.id);
    }

    private String file(String name) {
        try {
            return files.read(language.code + "/" + name + ".txt");
        } catch (IOException error) {
            throw new IllegalStateException("The ready text cannot be read: " + name, error);
        }
    }

    Play play(String slug) {
        for (Play play : plays) {
            if (play.slug.equals(slug)) {
                return play;
            }
        }
        return null;
    }

    Monologue monologue(String id) {
        for (Monologue monologue : monologues) {
            if (monologue.id.equals(id)) {
                return monologue;
            }
        }
        return null;
    }

    String libraryId(String textId) {
        return ID_PREFIX + language.code + "-" + textId;
    }

    /** The play whose copy in the library has this id, for its cover on the list; null for other texts. */
    static Play playOf(Context context, String libraryId) {
        if (libraryId == null || !libraryId.startsWith(ID_PREFIX)) {
            return null;
        }
        for (ScriptLanguage language : LANGUAGES) {
            String prefix = ID_PREFIX + language.code + "-";
            if (libraryId.startsWith(prefix)) {
                return load(context, language).play(libraryId.substring(prefix.length()));
            }
        }
        return null;
    }

    List<Play> plays(String query, Filter filter) {
        List<Play> found = new ArrayList<>();
        for (Play play : plays) {
            if (play.passes(filter) && matches(query, play.title, play.author, play.brief)) {
                found.add(play);
            }
        }
        return found;
    }

    List<ShortScene> scenes(String query, Filter filter) {
        List<ShortScene> found = new ArrayList<>();
        for (ShortScene scene : scenes) {
            if (scene.passes(filter) && matches(query, scene.title, scene.by, scene.detail, String.join(" ", scene.cast))) {
                found.add(scene);
            }
        }
        return found;
    }

    List<Monologue> monologues(String query, Filter filter) {
        List<Monologue> found = new ArrayList<>();
        for (Monologue monologue : monologues) {
            if (monologue.passes(filter) && matches(query, monologue.title, monologue.quote, monologue.by)) {
                found.add(monologue);
            }
        }
        return found;
    }

    /** Every word of the search is somewhere in the text; accents and Turkish dots do not matter. */
    static boolean matches(String query, String... values) {
        String text = fold(String.join(" ", values));
        for (String word : fold(query == null ? "" : query).trim().split("\\s+")) {
            if (!text.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private static String fold(String value) {
        return Normalizer.normalize(value.replace('ı', 'i').toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replace('’', '\'');
    }

    private static List<JSONObject> objects(JSONArray array) throws JSONException {
        List<JSONObject> values = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            values.add(array.getJSONObject(i));
        }
        return values;
    }

    private static List<String> strings(JSONArray array) {
        List<String> values = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            values.add(array.optString(i));
        }
        return Collections.unmodifiableList(values);
    }

    /** Pairs of a heading and its text. */
    private static List<String[]> pairs(JSONArray array) {
        List<String[]> values = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONArray pair = array.optJSONArray(i);
            values.add(new String[] {pair.optString(0), pair.optString(1)});
        }
        return Collections.unmodifiableList(values);
    }

    static final class Play {
        final String slug;
        final String title;
        final String author;
        /** One sentence about the play. */
        final String brief;
        final String lead;
        final List<String> tags;
        final String tone;
        final boolean isShort;
        final boolean fewActors;
        /** The cover's colours: "", "day" or "night". */
        final String look;
        /** The cover's line drawing in a 64 by 64 box: absolute M, L, C and Z commands. */
        final String mark;
        final String source;
        /** Names of the acts where the play has its own, otherwise empty. */
        final List<String> acts;
        final List<Section> sections;
        final List<Pick> picks;

        Play(JSONObject entry) throws JSONException {
            slug = entry.getString("slug");
            title = entry.getString("title");
            author = entry.optString("author");
            brief = entry.optString("short");
            lead = entry.optString("lead");
            tags = strings(entry.optJSONArray("tags"));
            tone = entry.optString("tone");
            isShort = entry.optBoolean("brief");
            fewActors = entry.optBoolean("few");
            look = entry.optString("look");
            mark = entry.optString("mark");
            source = entry.optString("source");
            acts = strings(entry.optJSONArray("parts"));
            List<Section> parts = new ArrayList<>();
            for (JSONObject section : objects(entry.getJSONArray("sections"))) {
                parts.add(new Section(section));
            }
            sections = Collections.unmodifiableList(parts);
            List<Pick> starts = new ArrayList<>();
            for (JSONObject pick : objects(entry.optJSONArray("picks"))) {
                starts.add(new Pick(pick));
            }
            picks = Collections.unmodifiableList(starts);
        }

        boolean passes(Filter filter) {
            return filter == null || switch (filter) {
                case SHORT -> isShort;
                case FEW_ACTORS -> fewActors;
                default -> tone.equalsIgnoreCase(filter.name());
            };
        }
    }

    /** One scene of a play, in the order the app finds them in its text. */
    static final class Section {
        final int act;
        final int number;
        final String title;
        final int lines;
        final List<String> cast;

        Section(JSONObject entry) throws JSONException {
            act = entry.getInt("act");
            number = entry.getInt("number");
            title = entry.optString("title");
            lines = entry.getInt("lines");
            cast = strings(entry.getJSONArray("cast"));
        }
    }

    /** A good place to start in a play: one of its scenes, or a monologue with notes. */
    static final class Pick {
        final int section;
        final String monologue;
        final String title;
        final String detail;
        final String meta;

        Pick(JSONObject entry) {
            section = entry.optInt("section", -1);
            monologue = entry.has("speech") ? entry.optString("speech") : null;
            title = entry.optString("title");
            detail = entry.optString("text");
            meta = entry.optString("meta");
        }
    }

    static final class ShortScene {
        final String id;
        final String title;
        final String by;
        final String detail;
        final String meta;
        final String tone;
        /** "mixed", "men", "women", or empty when the scene is for more or other actors. */
        final String who;
        /** The play it is in, and which of its scenes it is; null when it is a text of its own. */
        final String play;
        final int section;
        final int lines;
        final List<String> cast;

        ShortScene(JSONObject entry) throws JSONException {
            id = entry.getString("id");
            title = entry.getString("title");
            by = entry.optString("by");
            detail = entry.optString("text");
            meta = entry.optString("meta");
            tone = entry.optString("tone");
            who = entry.optString("who");
            play = entry.has("play") ? entry.getString("play") : null;
            section = entry.optInt("section", -1);
            lines = entry.optInt("lines");
            cast = strings(entry.optJSONArray("cast"));
        }

        boolean passes(Filter filter) {
            return filter == null || switch (filter) {
                case MIXED, MEN, WOMEN -> who.equalsIgnoreCase(filter.name());
                default -> tone.equalsIgnoreCase(filter.name());
            };
        }
    }

    static final class Monologue {
        final String id;
        final String title;
        final String quote;
        final String by;
        final List<String> tags;
        /** "woman", "man" or "any". */
        final String who;
        final String tone;
        final boolean isShort;
        final boolean prose;
        final List<Part> parts;
        final String happening;
        final List<String[]> how;
        final List<String[]> words;
        final List<String> learn;
        final String source;

        Monologue(JSONObject entry) throws JSONException {
            id = entry.getString("id");
            title = entry.getString("title");
            quote = entry.optString("quote", title);
            by = entry.optString("by");
            tags = strings(entry.optJSONArray("tags"));
            who = entry.optString("who");
            tone = entry.optString("tone");
            isShort = entry.optBoolean("short");
            prose = entry.optBoolean("prose");
            List<Part> pieces = new ArrayList<>();
            for (JSONObject part : objects(entry.getJSONArray("parts"))) {
                pieces.add(new Part(part.optString("name"), strings(part.getJSONArray("lines"))));
            }
            parts = Collections.unmodifiableList(pieces);
            happening = entry.optString("happening");
            how = pairs(entry.optJSONArray("how"));
            words = pairs(entry.optJSONArray("words"));
            learn = strings(entry.optJSONArray("learn"));
            source = entry.optString("source");
        }

        boolean passes(Filter filter) {
            return filter == null || switch (filter) {
                case FOR_WOMAN -> !who.equals("man");
                case FOR_MAN -> !who.equals("woman");
                case SHORT -> isShort;
                default -> tone.equalsIgnoreCase(filter.name());
            };
        }

        /** The speech as a text of the library: verse line by line, prose by paragraph. */
        String text() {
            StringBuilder text = new StringBuilder();
            for (Part part : parts) {
                if (text.length() > 0) {
                    text.append("\n\n");
                }
                text.append(String.join(prose ? "\n\n" : "\n", part.lines));
            }
            return text.toString();
        }
    }

    /** A named piece of a monologue, learnt one after the other. */
    static final class Part {
        final String name;
        final List<String> lines;

        Part(String name, List<String> lines) {
            this.name = name;
            this.lines = lines;
        }
    }
}
