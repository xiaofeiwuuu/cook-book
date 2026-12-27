package com.xiaofeiwu.cookbook;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.Item;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the things that cannot be crafted come from. What the book read from a world by itself ({@link WorldScan}) is the
 * base; tables written by hand, read from every resource pack's {@code assets/<namespace>/cookbook_sources/*.json}, go
 * before it, so that the game's own items, a mod, or a resource pack can say it better.
 * Each entry is {@code "item id": ["type", "type:argument", ...]}; {@code mob} takes an entity and {@code trade} a villager
 * profession, every other type is a line of text in the language file ({@code source.cookbook.<type>}).
 */
final class SourceTable {

    private static Map<ResourceLocation, List<String>> table;

    private SourceTable() {
    }

    /** Called when the resources reload (a language or a resource pack changed). */
    static void clear() {
        table = null;
        RecipeIndex.reset();
        FoodCatalog.clear();   // which foods are "made by hand" comes from this table
    }

    /** Every item id the table has an entry for, for checking the table against the game. */
    static java.util.Set<ResourceLocation> ids() {
        return java.util.Collections.unmodifiableSet(load().keySet());
    }

    /** One line for each place the item is found. Empty if nothing is known. */
    static List<Component> sourcesOf(Item item) {
        List<String> entries = load().getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of());
        List<Component> lines = new ArrayList<>();
        for (String entry : entries) {
            lines.add(describe(entry));
        }
        return lines;
    }

    /**
     * True if the table says this item is found, mined, dropped or grown: it is a raw material however many recipes
     * (a pack's own scripts included) can also make it, so the expansion stops here and does not turn ink sacs into ink.
     */
    static boolean gathered(Item item) {
        List<String> entries = load().getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of());
        for (String entry : entries) {
            if (!entry.startsWith("craft")) {
                return true;
            }
        }
        return false;
    }

    /** Ways of coming by a thing that say nothing about what it is: bread lies in chests too. */
    private static final java.util.Set<String> NOT_NATURE = java.util.Set.of("chest", "chests", "loot_chest", "trade", "wandering_trader", "note");

    /**
     * True if the item is taken from the world as it is: dropped by a mob, harvested, mined, caught. An edible thing of
     * that kind is an ingredient, not a dish, even where some recipe also gives it (a butcher's block gives raw beef).
     */
    static boolean foundInNature(Item item) {
        for (String entry : load().getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of())) {
            int colon = entry.indexOf(':');
            String type = colon < 0 ? entry : entry.substring(0, colon);
            if (!type.startsWith("craft") && !NOT_NATURE.contains(type)) {
                return true;
            }
        }
        return false;
    }

    /** The display name of the mod an item comes from, or null for vanilla. */
    static String modName(Item item) {
        String ns = BuiltInRegistries.ITEM.getKey(item).getNamespace();
        if (ns.equals("minecraft")) {
            return null;
        }
        return net.minecraftforge.fml.ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName()).orElse(ns);
    }

    /** What to say when nothing is known about where an item comes from: for a mod's item, which mod it is from. */
    static Component unknown(Item item) {
        String name = modName(item);
        return name == null ? Component.translatable("source.cookbook.unknown_vanilla") : Component.translatable("source.cookbook.unknown_mod", name);
    }

    /**
     * True if the table says this item is made by hand although it has no ordinary recipe (suspicious stew has a special one
     * that lists no ingredients). Such entries start with "craft".
     */
    static boolean madeByHand(Item item) {
        for (String entry : load().getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of())) {
            if (entry.startsWith("craft")) {
                return true;
            }
        }
        return false;
    }

    /** The entries that say a food is made by hand at some cookware, and the recipe type that cookware is known by. */
    private static final Map<String, String> HAND_STATIONS = Map.of(
            "craft_crockpot", "crockpot:crock_pot_cooking",
            "craft_suspicious_stew", "minecraft:crafting");

    /**
     * Where a food that is made by hand is made, as the recipe type of that cookware, or null if the table does not say:
     * a note such as "cut it with a knife" names no cookware.
     */
    static String handStation(Item item) {
        for (String entry : load().getOrDefault(BuiltInRegistries.ITEM.getKey(item), List.of())) {
            String type = HAND_STATIONS.get(entry);
            if (type != null) {
                return type;
            }
        }
        return null;
    }

    static Component describe(String entry) {
        int colon = entry.indexOf(':');
        String type = colon < 0 ? entry : entry.substring(0, colon);
        String arg = colon < 0 ? "" : entry.substring(colon + 1);
        return switch (type) {
            case "mob", "lay" -> Component.translatable("source.cookbook." + type,
                    BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(arg)).map(t -> t.getDescription()).orElse(Component.literal(arg)));
            case "trade" -> Component.translatable("source.cookbook.trade", profession(arg));
            case "chests" -> describeChests(arg);
            case "harvest" -> Component.translatable("source.cookbook.harvest",
                    BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(arg)).map(b -> b.getName()).orElse(Component.literal(arg)));
            case "cp" -> describeCrockPot(arg);
            case "biomes" -> describeBiomes(arg);
            case "chest" -> Component.translatable("source.cookbook.chest", arg);
            case "note", "craftnote" -> Component.literal(arg);     // a sentence written by hand for this pack
            case "catch" -> describeCatch(arg);
            default -> Component.translatable("source.cookbook." + type);
        };
    }

    /** A villager's trade, by the name the game shows over its trades; a mod's is {@code namespace:name}. */
    private static Component profession(String arg) {
        String key = "entity.minecraft.villager." + arg.replace(':', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) {
            return Component.translatable(key);
        }
        return Component.literal(arg.substring(arg.indexOf(':') + 1).replace('_', ' '));
    }

    /**
     * Chest loot tables as places: the game's own structures by name, a mod's as "structures of that mod", since a loot
     * table says what is in a chest and not what the building around it is called. A last {@code +} means there are more.
     */
    private static Component describeChests(String arg) {
        List<String> seen = new ArrayList<>();
        net.minecraft.network.chat.MutableComponent list = Component.empty();
        boolean more = false;
        for (String id : arg.split(",")) {
            if (id.equals("+")) {
                more = true;
                continue;
            }
            int colon = id.indexOf(':');
            String ns = colon < 0 ? "minecraft" : id.substring(0, colon);
            String key = chestKey(id.substring(colon + 1));
            Component name;
            String token;
            if (ns.equals("minecraft") && key != null) {
                token = key;
                name = Component.translatable(key);
            } else {
                String mod = net.minecraftforge.fml.ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName()).orElse(ns);
                token = "mod " + mod;
                name = Component.translatable("chest.cookbook.of_mod", mod);
            }
            if (!seen.contains(token)) {
                list.append(seen.isEmpty() ? Component.empty() : Component.literal("\u3001")).append(name);
                seen.add(token);
            }
        }
        return Component.translatable(more ? "source.cookbook.chests_more" : "source.cookbook.chests", list);
    }

    /** The language key for a chest table's structure: {@code chests/shipwreck_supply} is a shipwreck. Null if it has no name. */
    private static String chestKey(String path) {
        String name = path.startsWith("chests/") ? path.substring(7) : path;
        if (name.startsWith("village/")) {
            name = "village";
        }
        while (true) {
            String key = "chest.cookbook." + name.replace('/', '.');
            if (net.minecraft.client.resources.language.I18n.exists(key)) {
                return key;
            }
            int cut = name.lastIndexOf('_');
            if (cut <= 0) {
                return null;
            }
            name = name.substring(0, cut);
        }
    }

    /** The biomes a plant or block generates in, by the names the game shows, the familiar ones first and at most eight of them. */
    private static Component describeBiomes(String arg) {
        String[] ids = arg.split(",");
        int shown = Math.min(8, ids.length);
        net.minecraft.network.chat.MutableComponent list = Component.empty();
        for (int i = 0; i < shown; i++) {
            list.append(i == 0 ? Component.empty() : Component.literal("\u3001")).append(biomeName(ids[i]));
        }
        return ids.length > shown ? Component.translatable("source.cookbook.biomes_some", list, ids.length) : Component.translatable("source.cookbook.biomes_all", list);
    }

    private static Component biomeName(String id) {
        return Component.translatable("biome." + (id.contains(":") ? id.replace(':', '.') : "minecraft." + id));
    }

    /**
     * Where a fish is caught, from the conditions in its own data: {@code dim=the_end;in=biome,#tag;not=#tag;fluid=lava;y=min:max;time=night;weather=rain;bait=item,item}.
     */
    private static Component describeCatch(String arg) {
        Map<String, String> m = new HashMap<>();
        for (String part : arg.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                m.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        List<Component> parts = new ArrayList<>();
        if (m.containsKey("fluid")) {
            for (String f : m.get("fluid").split(",")) {
                parts.add(Component.translatable("source.cookbook.catch_fluid." + f));
            }
        }
        if (m.containsKey("dim")) {
            for (String d : m.get("dim").split(",")) {
                parts.add(Component.translatable("source.cookbook.catch_dim." + d));
            }
        }
        String in = m.getOrDefault("in", ""), not = m.getOrDefault("not", "");
        if (in.contains("#minecraft:is_end") && not.contains("minecraft:the_end")) {
            parts.add(Component.translatable("source.cookbook.catch_outer_end"));
        } else {
            if (!in.isEmpty()) {
                parts.add(Component.translatable("source.cookbook.catch_in", placeNames(in)));
            }
            if (!not.isEmpty()) {
                parts.add(Component.translatable(in.isEmpty() ? "source.cookbook.catch_except" : "source.cookbook.catch_not", placeNames(not)));
            }
        }
        if (m.containsKey("weather")) {
            parts.add(Component.translatable("source.cookbook.catch_weather." + m.get("weather")));
        }
        if (m.containsKey("time")) {
            for (String t : m.get("time").split("\\+")) {
                if (!t.startsWith("t")) {
                    parts.add(Component.translatable("source.cookbook.catch_time." + t));
                }
            }
        }
        if (m.containsKey("y")) {
            String[] y = m.get("y").split(":", -1);
            boolean lo = y.length > 0 && !y[0].isEmpty(), hi = y.length > 1 && !y[1].isEmpty();
            if (lo && hi) {
                parts.add(Component.translatable("source.cookbook.catch_y_range", y[0], y[1]));
            } else if (lo) {
                parts.add(Component.translatable("source.cookbook.catch_y_min", y[0]));
            } else if (hi) {
                parts.add(Component.translatable("source.cookbook.catch_y_max", y[1]));
            }
        }
        if (m.containsKey("bait")) {
            parts.add(Component.translatable("source.cookbook.catch_bait", itemNames(m.get("bait"))));
        }
        net.minecraft.network.chat.MutableComponent joined = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            joined.append(i == 0 ? Component.empty() : Component.literal("\uff0c")).append(parts.get(i));
        }
        return Component.translatable("source.cookbook.catch", joined);
    }

    /** Biomes and biome tags, as words: a tag has a line of text of its own in the language file. */
    private static Component placeNames(String list) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        for (String x : list.split(",")) {
            if (x.isBlank()) {
                continue;
            }
            Component name;
            if (x.startsWith("#")) {
                String key = "source.cookbook.catch_tag." + x.substring(x.indexOf(':') + 1);
                name = net.minecraft.client.resources.language.I18n.exists(key) ? Component.translatable(key) : Component.literal(x.substring(1));
            } else {
                name = biomeName(x);
            }
            out.append(first ? Component.empty() : Component.literal("\u3001")).append(name);
            first = false;
        }
        return out;
    }

    /** A Crock Pot condition: {@code need:2:id,id}, {@code min:VEGGIE:2.5}, {@code none:MEAT}, ... */
    private static Component describeCrockPot(String arg) {
        String[] p = arg.split(":", 3);
        return switch (p[0]) {
            case "need", "lt" -> Component.translatable("source.cookbook.cp_" + p[0], p.length > 1 ? p[1] : "1", p.length > 2 ? itemNames(p[2]) : Component.literal("?"));
            case "min", "minx", "max", "maxx" -> Component.translatable("source.cookbook.cp_" + p[0], category(p[1]), p.length > 2 ? p[2] : "?");
            case "none" -> Component.translatable("source.cookbook.cp_none", category(p[1]));
            default -> Component.translatable("source.cookbook.cp_hard");
        };
    }

    private static Component category(String name) {
        return Component.translatable("source.cookbook.cpcat." + name);
    }

    private static Component itemNames(String ids) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        for (String id : ids.split(",")) {
            if (id.isBlank() || id.equals("?")) {
                continue;
            }
            Component name = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(id)).map(i -> i.getDescription()).orElse(Component.literal(id));
            out.append(first ? Component.empty() : Component.literal(" / ")).append(name);
            first = false;
        }
        return first ? Component.literal("?") : out;
    }

    private static boolean exists(net.minecraft.core.Registry<?> registry, String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl != null && registry.containsKey(rl);
    }

    private static Map<ResourceLocation, List<String>> load() {
        if (table != null) {
            return table;
        }
        Map<ResourceLocation, List<String>> loaded = new HashMap<>();
        Map<ResourceLocation, Resource> files = Minecraft.getInstance().getResourceManager()
                .listResources("cookbook_sources", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : json.entrySet()) {
                    List<String> list = loaded.computeIfAbsent(new ResourceLocation(e.getKey()), k -> new ArrayList<>());
                    for (JsonElement v : e.getValue().getAsJsonArray()) {
                        if (!list.contains(v.getAsString())) {
                            list.add(v.getAsString());
                        }
                    }
                }
            } catch (Exception ex) {
                // one bad file from a resource pack must not take the book down with it
                com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read {}", file.getKey(), ex);
            }
        }
        // what the book read from a world by itself fills in what nobody wrote down, and names the chests where a table
        // only says "in chests"; an item somebody described by hand keeps that description
        for (Map.Entry<String, List<String>> e : WorldScan.learned().sources.entrySet()) {
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                continue;
            }
            List<String> known = loaded.get(id);
            if (known == null || known.isEmpty()) {
                loaded.put(id, new ArrayList<>(e.getValue()));
            } else if (known.contains("loot_chest")) {
                for (String line : e.getValue()) {
                    if (line.startsWith("chests:")) {
                        known.set(known.indexOf("loot_chest"), line);
                        break;
                    }
                }
            }
        }
        // a loot table is not always an entity or a block (a mod's "random item" tables, for one): drop what points at nothing
        for (List<String> list : loaded.values()) {
            list.removeIf(e -> (e.startsWith("mob:") && !exists(BuiltInRegistries.ENTITY_TYPE, e.substring(4)))
                    || (e.startsWith("harvest:") && !exists(BuiltInRegistries.BLOCK, e.substring(8))));
        }
        table = loaded;
        return loaded;
    }
}
