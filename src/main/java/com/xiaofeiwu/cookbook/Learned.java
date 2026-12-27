package com.xiaofeiwu.cookbook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the book found out by itself, by reading the data of a world this game ran ({@link WorldScan}): where things come
 * from, and the recipes whose ingredients the game does not list. It is kept in a file, because a server somewhere else
 * does not send that data: there the book goes by what it learned the last time the same mods ran a world here. The file
 * can also be handed out with a modpack, so that its players need not have played alone first.
 * No game classes here: a path in, a path out.
 */
final class Learned {

    static final int FORMAT = 1;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    /** Item id to the lines of {@link SourceTable}. */
    final Map<String, List<String>> sources;
    /** Recipes in the form of the {@code cookbook_recipes} files. */
    final List<JsonObject> recipes;
    /** The mods the data was read from, as one string: when it differs from the game's, the data is of another set of mods. */
    final String mods;

    Learned(Map<String, List<String>> sources, List<JsonObject> recipes, String mods) {
        this.sources = sources;
        this.recipes = recipes;
        this.mods = mods;
    }

    static Learned empty() {
        return new Learned(Map.of(), List.of(), "");
    }

    boolean isEmpty() {
        return sources.isEmpty() && recipes.isEmpty();
    }

    void write(Path file) throws java.io.IOException {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("mods", mods);
        JsonObject src = new JsonObject();
        for (Map.Entry<String, List<String>> e : new TreeMap<>(sources).entrySet()) {
            JsonArray lines = new JsonArray();
            e.getValue().forEach(lines::add);
            src.add(e.getKey(), lines);
        }
        root.add("sources", src);
        JsonArray rec = new JsonArray();
        recipes.forEach(rec::add);
        root.add("recipes", rec);
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            GSON.toJson(root, w);
        }
        // written beside it and then moved: a game that is closed half way must not leave half a file
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** What the file holds; nothing if there is no file, or it is of a format this version does not know. */
    static Learned read(Path file) throws java.io.IOException {
        if (!Files.isRegularFile(file)) {
            return empty();
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (!root.has("format") || root.get("format").getAsInt() != FORMAT) {
                return empty();
            }
            Map<String, List<String>> sources = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("sources").entrySet()) {
                List<String> lines = new ArrayList<>();
                for (JsonElement line : e.getValue().getAsJsonArray()) {
                    lines.add(line.getAsString());
                }
                sources.put(e.getKey(), lines);
            }
            List<JsonObject> recipes = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("recipes")) {
                recipes.add(e.getAsJsonObject());
            }
            return new Learned(sources, recipes, root.has("mods") ? root.get("mods").getAsString() : "");
        } catch (RuntimeException e) {
            throw new java.io.IOException("not a file of the book's: " + file, e);
        }
    }
}
