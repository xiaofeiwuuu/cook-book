package com.xiaofeiwu.cookbook;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.Stats;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the book keeps an eye on while the game runs: what the player carries (for "what can I make now", and to notice
 * foods the statistics miss: those taken out of a chest or bought), and the {@link Journal} of the world being played,
 * kept in {@code config/cookbook-journal.json}. Client only.
 */
final class Progress {

    private static final Gson GSON = new Gson();
    private static final int LOOK_EVERY = 20, SAVE_EVERY = 200;
    /** More first bites than this found at once are not bites but an old world being read for the first time. */
    private static final int AT_ONCE = 3;

    private static Journal journal;
    private static String key;
    private static final Set<Item> seen = new HashSet<>();
    private static Map<Item, Integer> have = Map.of();
    private static int haveVersion;
    private static long ticks;

    private Progress() {
    }

    static void onLogin() {
        save();
        journal = null;
        key = null;
        seen.clear();
        have = Map.of();
        haveVersion++;
        ticks = 0;
    }

    static void tick(LocalPlayer player) {
        ticks++;
        if (ticks % LOOK_EVERY == 5) {
            look(player);
        }
        if (ticks % SAVE_EVERY == 0) {
            save();
        }
    }

    /** Goes through what the player carries. */
    static void look(LocalPlayer player) {
        Map<Item, Integer> now = new HashMap<>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                now.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        if (!now.equals(have)) {
            have = now;
            haveVersion++;
            for (Item item : now.keySet()) {
                if (FoodCatalog.isFood(item) && seen.add(item)) {
                    journal().see(id(item));
                }
            }
        }
    }

    /** How many of each thing the player carries, as of the last look. */
    static Map<Item, Integer> have() {
        return have;
    }

    /** Goes up whenever what the player carries changes. */
    static int haveVersion() {
        return haveVersion;
    }

    /** True if this food was ever seen in the player's inventory, whatever the statistics say. */
    static boolean seen(Item item) {
        journal();
        return seen.contains(item);
    }

    static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** The item of an id from the journal, or null if no mod has it any more. */
    static Item item(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null || !BuiltInRegistries.ITEM.containsKey(key) ? null : BuiltInRegistries.ITEM.get(key);
    }

    /** How often a food was eaten, by the statistics. A cake is eaten slice by slice, which the game counts apart. */
    static int timesEaten(StatsCounter stats, Item item) {
        return item == Items.CAKE ? stats.getValue(Stats.CUSTOM.get(Stats.EAT_CAKE_SLICE)) : stats.getValue(Stats.ITEM_USED.get(item));
    }

    /**
     * Writes down the foods the statistics show as eaten and the journal does not know yet, with the time: so the book
     * can say what was tasted lately. A world's first reading finds a great many at once; those get no time.
     *
     * @return the foods that are new
     */
    static List<Item> noteEaten(StatsCounter stats) {
        Journal j = journal();
        List<Item> fresh = new ArrayList<>();
        for (FoodCatalog.Entry e : FoodCatalog.all()) {
            if (timesEaten(stats, e.item()) > 0 && !j.ate(e.idLower())) {
                fresh.add(e.item());
            }
        }
        long when = fresh.size() > AT_ONCE ? Journal.BEFORE : System.currentTimeMillis();
        for (Item item : fresh) {
            j.ate(id(item), when);
        }
        return fresh;
    }

    // ===================================================== the file ======================================================

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("cookbook-journal.json");
    }

    /** The journal of the world being played. Outside a world, an empty one that is not kept. */
    static Journal journal() {
        if (journal != null) {
            return journal;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return new Journal();
        }
        key = AchievementTracker.keyOf(mc, mc.player);
        Journal read = new Journal();
        try {
            if (Files.exists(file())) {
                JsonObject root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                if (root.has(key) && root.get(key).isJsonObject()) {
                    read = Journal.fromJson(root.getAsJsonObject(key));
                }
            }
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read {}", file(), e);
        }
        journal = read;
        seen.clear();
        for (Item item : BuiltInRegistries.ITEM) {
            if (FoodCatalog.isFood(item) && read.seen(id(item))) {
                seen.add(item);
            }
        }
        return journal;
    }

    /** Writes the journal, if anything in it changed. */
    static void save() {
        if (journal == null || key == null || !journal.takeDirty()) {
            return;
        }
        try {
            JsonObject root = new JsonObject();
            if (Files.exists(file())) {
                try {
                    root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                } catch (Exception ignored) {
                    // a damaged file is simply started again
                }
            }
            root.add(key, journal.toJson());
            Path tmp = file().resolveSibling(file().getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not write {}", file(), e);
        }
    }
}
