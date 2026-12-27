package com.xiaofeiwu.cookbook;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * How the book reads a game's own data files, and what it makes of them: which items a loot table gives, which blocks a
 * world generation feature places, what a recipe the game cannot list is made of, and which of an item's many sources are
 * worth a line on its page. Only JSON and strings here, nothing of the game, so that all of it can be tested.
 * {@link WorldScan} feeds it.
 */
final class LearnRules {

    private LearnRules() {
    }

    // ------------------------------------------------------------------------------------------------ loot tables

    /** The ids of the items a loot table (or any part of one) can give. A table it points at goes to {@code references}. */
    static void lootItems(JsonElement node, Set<String> items, Set<String> references) {
        if (node == null) {
            return;
        }
        if (node.isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray()) {
                lootItems(e, items, references);
            }
        } else if (node.isJsonObject()) {
            JsonObject o = node.getAsJsonObject();
            String type = string(o, "type");
            String name = string(o, "name");
            if (type != null && name != null) {
                if (type.equals("minecraft:item") || type.equals("item")) {
                    items.add(id(name));
                } else if (type.equals("minecraft:loot_table") || type.equals("loot_table")) {
                    references.add(id(name));
                }
            }
            for (String key : new String[]{"pools", "entries", "children"}) {
                lootItems(o.get(key), items, references);
            }
        }
    }

    /** What the loot modifiers add: to loot tables by id, to the drops of mobs (an id, or {@code #tag}) and of blocks. */
    static final class Added {
        final Map<String, Set<String>> tables = new java.util.HashMap<>();
        final Map<String, Set<String>> mobs = new java.util.HashMap<>();
        final Map<String, Set<String>> blocks = new java.util.HashMap<>();
        /** Tables that exist only to be poured into other tables: no chest in the world is filled from them alone. */
        final Set<String> poured = new LinkedHashSet<>();
    }

    /**
     * What a Forge loot modifier adds, and to what. It says where it applies in its conditions: a loot table
     * ({@code loot_table_id}), the mob that died ({@code entity_properties} of {@code this} with a {@code type}) or the
     * block that was broken ({@code block_state_property}). What it adds is its {@code item} field, or another table
     * whose id is somewhere among its fields.
     *
     * @param tableItems the items of a table, by id; empty for an id that is no table
     */
    static void lootModifier(JsonObject json, Function<String, Set<String>> tableItems, Added out) {
        Set<String> tables = new LinkedHashSet<>(), mobs = new LinkedHashSet<>(), blocks = new LinkedHashSet<>();
        findTargets(json.get("conditions"), tables, mobs, blocks);
        if (tables.isEmpty() && mobs.isEmpty() && blocks.isEmpty()) {
            return;
        }
        Set<String> items = new LinkedHashSet<>();
        String item = string(json, "item");
        if (item != null) {
            items.add(id(item));
        }
        Set<String> strings = new LinkedHashSet<>();
        for (Map.Entry<String, JsonElement> e : json.entrySet()) {
            if (!e.getKey().equals("conditions")) {
                strings(e.getValue(), strings);
            }
        }
        for (String s : strings) {
            if (s.indexOf(':') > 0) {
                Set<String> poured = tableItems.apply(s);
                if (!poured.isEmpty()) {
                    items.addAll(poured);
                    out.poured.add(s);
                }
            }
        }
        items.remove("minecraft:air");
        if (items.isEmpty()) {
            return;
        }
        for (String table : tables) {
            out.tables.computeIfAbsent(table, k -> new LinkedHashSet<>()).addAll(items);
        }
        for (String mob : mobs) {
            out.mobs.computeIfAbsent(mob, k -> new LinkedHashSet<>()).addAll(items);
        }
        for (String block : blocks) {
            out.blocks.computeIfAbsent(block, k -> new LinkedHashSet<>()).addAll(items);
        }
    }

    private static void findTargets(JsonElement node, Set<String> tables, Set<String> mobs, Set<String> blocks) {
        if (node == null) {
            return;
        }
        if (node.isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray()) {
                findTargets(e, tables, mobs, blocks);
            }
        } else if (node.isJsonObject()) {
            JsonObject o = node.getAsJsonObject();
            String condition = string(o, "condition");
            if (condition != null && condition.endsWith("inverted")) {
                return;     // "anything but this": names what it does not apply to
            }
            if (string(o, "loot_table_id") != null) {
                tables.add(id(string(o, "loot_table_id")));
            }
            if (condition != null && condition.endsWith("entity_properties") && "this".equals(string(o, "entity"))
                    && o.has("predicate") && o.get("predicate").isJsonObject()) {
                String type = string(o.getAsJsonObject("predicate"), "type");
                if (type != null) {
                    mobs.add(type.startsWith("#") ? "#" + id(type.substring(1)) : id(type));
                }
            }
            if (condition != null && condition.endsWith("block_state_property") && string(o, "block") != null) {
                blocks.add(id(string(o, "block")));
            }
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (!e.getKey().equals("predicate")) {
                    findTargets(e.getValue(), tables, mobs, blocks);
                }
            }
        }
    }

    private static void strings(JsonElement node, Set<String> out) {
        if (node == null) {
            return;
        }
        if (node.isJsonPrimitive() && node.getAsJsonPrimitive().isString()) {
            out.add(node.getAsString());
        } else if (node.isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray()) {
                strings(e, out);
            }
        } else if (node.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : node.getAsJsonObject().entrySet()) {
                strings(e.getValue(), out);
            }
        }
    }

    /** True if rolling this table could send the game looking for a structure, which takes seconds: it is then only read. */
    static boolean slowToRoll(JsonElement table) {
        String text = table.toString();
        return text.contains("exploration_map") || text.contains("locate") || text.contains("structure");
    }

    // ------------------------------------------------------------------------------------------- world generation

    private static final Set<String> NOT_PLACED = Set.of("blocks", "replaceable_blocks", "base_blocks", "can_place_on", "predicate", "target");

    /**
     * The blocks a world generation feature puts in the world: every block state its settings name, except where they
     * only say what the feature may replace or stand on.
     */
    static void placedBlocks(JsonElement node, Set<String> out) {
        if (node == null) {
            return;
        }
        if (node.isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray()) {
                placedBlocks(e, out);
            }
        } else if (node.isJsonObject()) {
            JsonObject o = node.getAsJsonObject();
            String name = string(o, "Name");
            if (name != null) {
                out.add(id(name));
            }
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (!NOT_PLACED.contains(e.getKey())) {
                    placedBlocks(e.getValue(), out);
                }
            }
        }
    }

    private static final List<String> BIOME_ORDER = List.of("plains", "sunflower_plains", "meadow", "forest", "flower_forest", "birch_forest",
            "old_growth_birch_forest", "dark_forest", "cherry_grove", "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "snowy_taiga",
            "snowy_plains", "savanna", "savanna_plateau", "windswept_hills", "windswept_forest", "jungle", "bamboo_jungle", "sparse_jungle",
            "swamp", "mangrove_swamp", "desert", "badlands", "eroded_badlands", "wooded_badlands");
    /** A plant that grows in more biomes than this grows nearly everywhere: a list would say nothing. */
    static final int MAX_BIOMES = 36;

    /**
     * A feature is often added to every biome that is warm enough, the sea floor and the caves under it included, where
     * it never finds a place to grow. Those are left out, unless the plant grows nowhere else: then it is a water plant.
     *
     * @param marginal the oceans, rivers and caves
     */
    static Set<String> whereItReallyGrows(Set<String> biomes, Set<String> marginal) {
        Set<String> land = new TreeSet<>(biomes);
        land.removeAll(marginal);
        return land.isEmpty() ? biomes : land;
    }

    /** The {@code biomes:} entry for these biomes, the familiar ones first; null if there are none, or too many to mean anything. */
    static String biomesEntry(Collection<String> biomes) {
        if (biomes.isEmpty() || biomes.size() > MAX_BIOMES) {
            return null;
        }
        List<String> ordered = new ArrayList<>(new TreeSet<>(biomes));
        ordered.sort((a, b) -> Integer.compare(biomeRank(a), biomeRank(b)));
        StringBuilder sb = new StringBuilder("biomes:");
        for (int i = 0; i < ordered.size(); i++) {
            String b = ordered.get(i);
            sb.append(i == 0 ? "" : ",").append(b.startsWith("minecraft:") ? b.substring(10) : b);
        }
        return sb.toString();
    }

    private static int biomeRank(String biome) {
        int i = biome.startsWith("minecraft:") ? BIOME_ORDER.indexOf(biome.substring(10)) : -1;
        return i < 0 ? BIOME_ORDER.size() + 1 : i;
    }

    // ---------------------------------------------------------------------------------- which sources to write down

    /** Everything that was found out about where one item comes from. */
    static final class Found {
        final Set<String> mobs = new TreeSet<>();
        final Set<String> blocks = new TreeSet<>();
        /** Blocks that grow and give this item, which is also what they are planted with: a carrot. */
        final Set<String> crops = new TreeSet<>();
        final Set<String> trades = new TreeSet<>();
        final Set<String> chests = new TreeSet<>();
        final Set<String> biomes = new TreeSet<>();
        boolean fishing;
        boolean wanderingTrader;
    }

    /** No more than this many chests are named: an item that is in twenty kinds of chest is simply "in chests". */
    static final int MAX_CHESTS = 6;

    /**
     * The lines for an item's page, the surest way of getting it first: at most two mobs and two blocks, then fishing.
     * Trading and chests are only named for what cannot be made: bread lies in village chests and farmers sell it, but that
     * is not where bread comes from. Chests come last of all, and only if nothing better is known, since nearly everything
     * lies in some chest.
     *
     * @param craftable some recipe makes this item
     */
    static List<String> entries(Found f, boolean craftable) {
        List<String> out = new ArrayList<>();
        ownFirst(f.mobs).stream().limit(2).forEach(m -> out.add("mob:" + m));
        ownFirst(f.blocks).stream().limit(2).forEach(b -> out.add("harvest:" + b));
        if (f.fishing) {
            out.add("fishing");
        }
        if (!craftable) {
            f.trades.stream().limit(2).forEach(t -> out.add("trade:" + t));
            if (f.wanderingTrader) {
                out.add("wandering_trader");
            }
            if (out.isEmpty() && !f.chests.isEmpty()) {
                out.add(chestsEntry(f.chests));
            }
        }
        // a crop that is its own seed: growing it is how to get more, but the first one comes from whatever stands above
        if (!f.crops.isEmpty() && out.stream().filter(l -> l.startsWith("harvest:")).count() < 2) {
            out.add("harvest:" + ownFirst(f.crops).get(0));
        }
        if (!f.biomes.isEmpty() && !(craftable && out.isEmpty())) {
            String biomes = biomesEntry(f.biomes);
            if (biomes != null) {
                out.add(biomes);
            }
        }
        return out;
    }

    /** The game's own mobs and blocks before a mod's: a pig says more than a beast only one mod has. */
    private static List<String> ownFirst(Set<String> ids) {
        List<String> out = new ArrayList<>(ids);
        out.sort((a, b) -> Boolean.compare(!a.startsWith("minecraft:"), !b.startsWith("minecraft:")));
        return out;
    }

    /** The {@code chests:} entry for these chest loot tables, the game's own structures first: they are the ones everybody knows. */
    static String chestsEntry(Collection<String> tables) {
        List<String> chests = new ArrayList<>(new TreeSet<>(tables));
        chests.sort((a, b) -> Boolean.compare(!a.startsWith("minecraft:"), !b.startsWith("minecraft:")));
        return "chests:" + String.join(",", chests.subList(0, Math.min(MAX_CHESTS, chests.size()))) + (chests.size() > MAX_CHESTS ? ",+" : "");
    }

    /**
     * True if breaking this block is a way of getting the item out of the world. It is not when the block is itself made
     * by hand and not out of that item: a wheel of cheese gives slices, but nobody finds cheese wheels. A crop whose seeds
     * can be made of the crop still counts.
     *
     * @param blockItemIngredients what the block's own item is crafted from; null if it cannot be crafted, or the block has no item
     */
    static boolean natural(String dropped, Set<String> blockItemIngredients) {
        return blockItemIngredients == null || blockItemIngredients.contains(dropped);
    }

    // ------------------------------------------------------------------------------- recipes the game cannot list

    private static final Set<String> RESULT_KEYS = Set.of("result", "results", "output", "outputs", "jei");
    private static final Set<String> NOT_INGREDIENTS = Set.of("type", "conditions", "group", "category", "result", "results", "output", "outputs",
            "jei", "experience", "sound", "recipe_book_tab", "show_notification", "fluid", "fluids");

    /** One slot of a recipe as its file has it: an ingredient in the game's own JSON form, and how many of it. */
    record RawSlot(JsonElement ingredient, int count) {
    }

    /**
     * The ingredients of a recipe, from its file, for the kinds whose code keeps them where the game does not look. Every
     * field that holds an ingredient ({@code {"item": ...}}, {@code {"tag": ...}} or a list of them) is taken, wherever it
     * is, except the ones that say what comes out.
     */
    static List<RawSlot> recipeSlots(JsonObject recipe) {
        List<RawSlot> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : recipe.entrySet()) {
            if (!NOT_INGREDIENTS.contains(e.getKey())) {
                slots(e.getValue(), out, 0);
            }
        }
        return out;
    }

    private static void slots(JsonElement node, List<RawSlot> out, int depth) {
        if (node == null || depth > 6) {
            return;
        }
        if (node.isJsonObject()) {
            JsonObject o = node.getAsJsonObject();
            if (isIngredient(o)) {
                out.add(new RawSlot(o, count(o)));
                return;
            }
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (!NOT_INGREDIENTS.contains(e.getKey())) {
                    slots(e.getValue(), out, depth + 1);
                }
            }
        } else if (node.isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray()) {
                if (e.isJsonArray() && allIngredients(e.getAsJsonArray())) {
                    out.add(new RawSlot(e, 1));     // a list inside the list: the items that will do for one slot
                } else {
                    slots(e, out, depth + 1);
                }
            }
        }
    }

    private static boolean isIngredient(JsonObject o) {
        return (o.has("item") && o.get("item").isJsonPrimitive()) || (o.has("tag") && o.get("tag").isJsonPrimitive());
    }

    private static boolean allIngredients(JsonArray array) {
        if (array.isEmpty()) {
            return false;
        }
        for (JsonElement e : array) {
            if (!e.isJsonObject() || !isIngredient(e.getAsJsonObject())) {
                return false;
            }
        }
        return true;
    }

    private static int count(JsonObject o) {
        try {
            return o.has("count") ? Math.max(1, o.get("count").getAsInt()) : 1;
        } catch (RuntimeException e) {
            return 1;
        }
    }

    /** What a recipe makes, from its file: {item id, count} for each, read from the fields recipes keep their results in. */
    static List<Map.Entry<String, Integer>> recipeResults(JsonObject recipe) {
        List<Map.Entry<String, Integer>> out = new ArrayList<>();
        for (String key : RESULT_KEYS) {
            JsonElement v = recipe.get(key);
            if (v == null) {
                continue;
            }
            for (JsonElement e : v.isJsonArray() ? v.getAsJsonArray() : List.of(v)) {
                if (e.isJsonObject()) {
                    String item = string(e.getAsJsonObject(), "item");
                    if (item == null) {
                        item = string(e.getAsJsonObject(), "id");
                    }
                    if (item != null) {
                        out.add(Map.entry(id(item), count(e.getAsJsonObject())));
                    }
                } else if (e.isJsonPrimitive() && e.getAsString().indexOf(':') > 0) {
                    out.add(Map.entry(e.getAsString(), 1));
                }
            }
            if (!out.isEmpty()) {
                break;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------- Crock Pot

    /**
     * A Crock Pot dish has no list of ingredients, only conditions the four things in the pot must meet. They become the
     * lines of the dish's page, in the words {@link SourceTable} knows.
     *
     * @param tagItems the first few items of an item tag
     */
    static List<String> crockPot(JsonObject recipe, Function<String, List<String>> tagItems) {
        List<String> lines = new ArrayList<>();
        lines.add("craft_crockpot");
        JsonElement requirements = recipe.get("requirements");
        if (requirements == null || !requirements.isJsonArray()) {
            return lines;
        }
        for (JsonElement e : requirements.getAsJsonArray()) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject r = e.getAsJsonObject();
            String type = string(r, "type");
            String line;
            if (type == null) {
                line = "cp:hard";
            } else if (type.equals("MUST_CONTAIN_INGREDIENT") || type.equals("MUST_CONTAIN_INGREDIENT_LESS_THAN")) {
                List<String> names = ingredientItems(r.get("ingredient"), tagItems);
                line = "cp:" + (type.endsWith("LESS_THAN") ? "lt" : "need") + ":" + number(r.get("quantity"), "1") + ":" + (names.isEmpty() ? "?" : String.join(",", names));
            } else if (type.equals("CATEGORY_MIN") || type.equals("CATEGORY_MIN_EXCLUSIVE")) {
                line = "cp:" + (type.endsWith("EXCLUSIVE") ? "minx" : "min") + ":" + string(r, "category") + ":" + number(r.get("min"), "?");
            } else if (type.equals("CATEGORY_MAX") || type.equals("CATEGORY_MAX_EXCLUSIVE")) {
                String max = number(r.get("max"), "?");
                line = max.equals("0") ? "cp:none:" + string(r, "category")
                        : "cp:" + (type.endsWith("EXCLUSIVE") ? "maxx" : "max") + ":" + string(r, "category") + ":" + max;
            } else {
                line = "cp:hard";
            }
            if (!lines.contains(line)) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static List<String> ingredientItems(JsonElement ingredient, Function<String, List<String>> tagItems) {
        if (ingredient != null && ingredient.isJsonObject()) {
            JsonObject o = ingredient.getAsJsonObject();
            if (string(o, "item") != null) {
                return List.of(id(string(o, "item")));
            }
            if (string(o, "tag") != null) {
                List<String> items = tagItems.apply(id(string(o, "tag")));
                return items.subList(0, Math.min(3, items.size()));
            }
        }
        return List.of();
    }

    /** A number as the tables write it: 2 and not 2.0, 0.5 as it is. */
    private static String number(JsonElement e, String fallback) {
        if (e == null || !e.isJsonPrimitive()) {
            return fallback;
        }
        try {
            double d = e.getAsDouble();
            return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    // --------------------------------------------------------------------------------------------------- helpers

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    /** An id with its namespace: {@code stone} is {@code minecraft:stone}. */
    static String id(String s) {
        return s.indexOf(':') >= 0 ? s : "minecraft:" + s;
    }
}
