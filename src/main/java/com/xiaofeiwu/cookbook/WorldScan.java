package com.xiaofeiwu.cookbook;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.Reader;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Reads what a world knows and the client is never sent: what mobs and blocks drop, what lies in chests, what villagers
 * sell, where plants grow, and the files of the recipes whose ingredients the game cannot list. That is possible whenever
 * the world runs inside this game (playing alone, or with others who joined this player's world), since its server is then
 * a part of this program. The book works out {@link Learned} from it and keeps it for the times it is not.
 *
 * <p>The mod stays a client mod: nothing is installed on, or asked of, a server somewhere else.</p>
 *
 * <p>Most of the reading is done on a worker thread, out of the game's way. Two things need the world itself, and are done
 * on its thread a few milliseconds at a time: asking villagers what they sell, and opening each kind of chest a few times
 * to see what a pack's scripts put into it beyond what its loot table says.</p>
 */
final class WorldScan {

    private static final Logger LOG = LogUtils.getLogger();
    private static final String CROCK_POT = "crockpot:crock_pot_cooking";
    /** How often each kind of chest is opened. */
    private static final int ROLLS = 16;
    /** A chest that takes longer than this to fill once is not opened again: something in it searches the world. */
    private static final long SLOW_ROLL_NANOS = 40_000_000L;
    /** All the chests together may take this long, spread over many ticks. */
    private static final long ROLL_BUDGET_NANOS = 4_000_000_000L;
    private static final long SLICE_NANOS = 5_000_000L;

    private static volatile Learned learned;
    private static volatile boolean running;
    /** What the last reading found, in a few words, for the dump. */
    static volatile String lastReport = "no world has been read since the game started";

    private WorldScan() {
    }

    static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("cookbook-learned.json");
    }

    /** What the book has learned: from the world being played if the game runs it, else from the file of the last one. */
    static Learned learned() {
        Learned l = learned;
        if (l == null) {
            try {
                l = Learned.read(file());
            } catch (Exception e) {
                LOG.warn("Chef's Codex: could not read {}", file(), e);
                l = Learned.empty();
            }
            learned = l;
        }
        return l;
    }

    /** The installed mods as one string, to tell whether learned data is of this set of mods. */
    static String modsNow() {
        TreeSet<String> mods = new TreeSet<>();
        ModList.get().forEachModContainer((id, c) -> mods.add(id + "@" + c.getModInfo().getVersion()));
        return mods.size() + ":" + Integer.toHexString(mods.hashCode());
    }

    /** Reads the world this game is running, if it is running one. Called on the client thread; returns at once. */
    static boolean start() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null || running) {
            return false;
        }
        running = true;
        Util.backgroundExecutor().execute(() -> {
            try {
                new Run(server).read();
            } catch (Throwable t) {
                running = false;
                lastReport = "failed: " + t;
                LOG.warn("Chef's Codex: could not read this world's data; the book goes by what it knew before", t);
            }
        });
        return true;
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** One reading of one world. */
    private static final class Run {
        final MinecraftServer server;
        final long started = System.nanoTime();
        final Map<String, LearnRules.Found> found = new HashMap<>();
        /** For each item some recipe makes, everything those recipes take. */
        final Map<String, Set<String>> madeOf = new HashMap<>();
        final Map<String, List<String>> dishes = new TreeMap<>();
        final List<JsonObject> recipes = new ArrayList<>();
        final Map<String, Set<String>> tableItems = new HashMap<>();
        final Deque<ResourceLocation> chestsToRoll = new ArrayDeque<>();
        int tables, rolled, tooSlow, rollFinds;
        long rollNanos;

        Run(MinecraftServer server) {
            this.server = server;
        }

        LearnRules.Found found(String item) {
            return found.computeIfAbsent(item, k -> new LearnRules.Found());
        }

        // ------------------------------------------------------------------------------------ on the worker thread

        void read() {
            readRecipes();
            readLoot();
            readWorldgen();
            server.tell(new TickTask(server.getTickCount() + 1, this::askVillagers));
        }

        private void readRecipes() {
            ResourceManager files = server.getResourceManager();
            for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) {
                try {
                    readRecipe(recipe, files);
                } catch (Throwable t) {
                    LOG.debug("Chef's Codex: skipped recipe {}", recipe.getId(), t);
                }
            }
        }

        private void readRecipe(Recipe<?> recipe, ResourceManager files) {
            ItemStack result = recipe.getResultItem(server.registryAccess());
            Set<String> ingredients = new HashSet<>();
            for (Ingredient ingredient : recipe.getIngredients()) {
                for (ItemStack stack : ingredient.getItems()) {
                    ingredients.add(id(stack.getItem()));
                }
            }
            if (!result.isEmpty()) {
                madeOf.computeIfAbsent(id(result.getItem()), k -> new HashSet<>()).addAll(ingredients);
            }
            ResourceLocation typeKey = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            if (typeKey == null) {
                typeKey = BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer());
            }
            String type = typeKey == null ? "unknown" : typeKey.toString();
            boolean crockPot = type.equals(CROCK_POT);
            if (!ingredients.isEmpty() && !crockPot) {
                return;     // the game lists this one: the client has it already
            }
            ResourceLocation id = recipe.getId();
            Resource file = files.getResource(new ResourceLocation(id.getNamespace(), "recipes/" + id.getPath() + ".json")).orElse(null);
            if (file == null) {
                return;     // made by a script: there is no file to read
            }
            JsonObject json;
            try (Reader reader = file.openAsReader()) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            } catch (Exception e) {
                return;
            }
            List<Map.Entry<String, Integer>> results = new ArrayList<>();
            if (!result.isEmpty()) {
                results.add(Map.entry(id(result.getItem()), result.getCount()));
            } else {
                results.addAll(LearnRules.recipeResults(json));
            }
            if (crockPot) {
                for (Map.Entry<String, Integer> r : results) {
                    dishes.put(r.getKey(), LearnRules.crockPot(json, this::tagItems));
                }
                return;
            }
            JsonArray slots = new JsonArray();
            for (LearnRules.RawSlot slot : LearnRules.recipeSlots(json)) {
                JsonArray choices = new JsonArray();
                try {
                    for (ItemStack stack : Ingredient.fromJson(slot.ingredient()).getItems()) {
                        if (choices.size() < 6 && !stack.isEmpty()) {
                            choices.add(id(stack.getItem()));
                        }
                    }
                } catch (RuntimeException e) {
                    continue;   // not an ingredient after all
                }
                for (int i = 0; i < Math.min(9, slot.count()) && !choices.isEmpty(); i++) {
                    slots.add(choices);
                }
            }
            if (slots.isEmpty()) {
                return;
            }
            for (Map.Entry<String, Integer> r : results) {
                if (!BuiltInRegistries.ITEM.containsKey(new ResourceLocation(r.getKey()))) {
                    continue;
                }
                JsonObject out = new JsonObject();
                out.addProperty("result", r.getKey());
                out.addProperty("count", r.getValue());
                out.addProperty("station", type);
                out.add("ingredients", slots);
                recipes.add(out);
                Set<String> all = madeOf.computeIfAbsent(r.getKey(), k -> new HashSet<>());
                for (JsonElement slot : slots) {
                    slot.getAsJsonArray().forEach(e -> all.add(e.getAsString()));
                }
            }
        }

        private List<String> tagItems(String tag) {
            List<String> out = new ArrayList<>();
            ResourceLocation rl = ResourceLocation.tryParse(tag);
            if (rl != null) {
                BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, rl)).ifPresent(set -> set.forEach(h -> out.add(id(h.value()))));
            }
            return out;
        }

        private void readLoot() {
            LootDataManager data = server.getLootData();
            Gson gson = LootDataType.TABLE.parser();
            Map<String, Set<String>> references = new HashMap<>();
            Map<String, JsonElement> json = new HashMap<>();
            for (ResourceLocation id : data.getKeys(LootDataType.TABLE)) {
                try {
                    JsonElement tree = gson.toJsonTree(data.getLootTable(id));
                    Set<String> items = new LinkedHashSet<>(), refs = new LinkedHashSet<>();
                    LearnRules.lootItems(tree, items, refs);
                    tableItems.put(id.toString(), items);
                    references.put(id.toString(), refs);
                    json.put(id.toString(), tree);
                } catch (Throwable t) {
                    LOG.debug("Chef's Codex: skipped loot table {}", id, t);
                }
            }
            tables = tableItems.size();
            // a table that hands on to another gives what that one gives
            for (String id : new ArrayList<>(tableItems.keySet())) {
                Set<String> seen = new HashSet<>(Set.of(id));
                Deque<String> todo = new ArrayDeque<>(references.get(id));
                while (!todo.isEmpty()) {
                    String next = todo.pop();
                    if (seen.add(next) && tableItems.containsKey(next)) {
                        tableItems.get(id).addAll(tableItems.get(next));
                        todo.addAll(references.getOrDefault(next, Set.of()));
                    }
                }
            }
            // what the mods' loot modifiers add to those tables
            LearnRules.Added added = new LearnRules.Added();
            server.getResourceManager().listResources("loot_modifiers", p -> p.getPath().endsWith(".json")).forEach((file, resource) -> {
                try (Reader reader = resource.openAsReader()) {
                    JsonElement e = JsonParser.parseReader(reader);
                    if (e.isJsonObject()) {
                        LearnRules.lootModifier(e.getAsJsonObject(), t -> tableItems.getOrDefault(t, Set.of()), added);
                    }
                } catch (Exception ex) {
                    LOG.debug("Chef's Codex: skipped loot modifier {}", file, ex);
                }
            });
            added.tables.forEach((table, items) -> tableItems.computeIfAbsent(table, k -> new LinkedHashSet<>()).addAll(items));
            added.mobs.forEach((mob, items) -> {
                if (mob.startsWith("#")) {
                    BuiltInRegistries.ENTITY_TYPE.getTag(TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(mob.substring(1)))).ifPresent(set ->
                            set.forEach(h -> items.forEach(item -> found(item).mobs.add(BuiltInRegistries.ENTITY_TYPE.getKey(h.value()).toString()))));
                } else if (BuiltInRegistries.ENTITY_TYPE.containsKey(new ResourceLocation(mob))) {
                    items.forEach(item -> found(item).mobs.add(mob));
                }
            });
            added.blocks.forEach((block, items) -> {
                Block b = BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(block)).orElse(null);
                if (b != null) {
                    String ownId = b.asItem() == Items.AIR ? null : id(b.asItem());
                    for (String item : items) {
                        if (!item.equals(ownId) && LearnRules.natural(item, ownId == null ? null : madeOf.get(ownId))) {
                            found(item).blocks.add(block);
                        }
                    }
                }
            });

            for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                String mob = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
                for (String item : tableItems.getOrDefault(type.getDefaultLootTable().toString(), Set.of())) {
                    found(item).mobs.add(mob);
                }
            }
            for (Block block : BuiltInRegistries.BLOCK) {
                ResourceLocation table = block.getLootTable();
                if (table.equals(BuiltInLootTables.EMPTY)) {
                    continue;
                }
                String blockId = BuiltInRegistries.BLOCK.getKey(block).toString();
                Item own = block.asItem();
                String ownId = own == Items.AIR ? null : id(own);
                boolean grows = block.getStateDefinition().getProperties().stream().anyMatch(p -> p.getName().equals("age"));
                for (String item : tableItems.getOrDefault(table.toString(), Set.of())) {
                    if (item.equals(ownId)) {
                        if (grows) {
                            found(item).crops.add(blockId);     // planted with what it gives, as carrots are
                        }
                    } else if (LearnRules.natural(item, ownId == null ? null : madeOf.get(ownId))) {
                        found(item).blocks.add(blockId);
                    }
                }
            }
            for (Map.Entry<String, Set<String>> e : tableItems.entrySet()) {
                String path = e.getKey().substring(e.getKey().indexOf(':') + 1);
                if (added.poured.contains(e.getKey())) {
                    continue;   // only ever poured into other tables, which have its items by now
                }
                if (path.startsWith("chests/") || path.startsWith("chest/")) {
                    e.getValue().forEach(item -> found(item).chests.add(e.getKey()));
                    JsonElement tree = json.get(e.getKey());
                    if (tree != null && !LearnRules.slowToRoll(tree)) {
                        chestsToRoll.add(new ResourceLocation(e.getKey()));
                    }
                } else if (path.startsWith("gameplay/fishing")) {
                    e.getValue().forEach(item -> found(item).fishing = true);
                }
            }
        }

        /** Which blocks each biome's features place: a plant's biomes are those of the block that drops it. */
        private void readWorldgen() {
            Map<String, Set<String>> blockBiomes = new HashMap<>();
            Set<String> marginal = new HashSet<>();
            try {
                Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
                for (String tag : new String[]{"minecraft:is_ocean", "minecraft:is_deep_ocean", "minecraft:is_river", "forge:is_cave", "forge:is_underground"}) {
                    biomes.getTag(TagKey.create(Registries.BIOME, new ResourceLocation(tag))).ifPresent(set ->
                            set.forEach(h -> h.unwrapKey().ifPresent(k -> marginal.add(k.location().toString()))));
                }
                RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
                Map<ConfiguredFeature<?, ?>, Set<String>> cache = new IdentityHashMap<>();
                for (Map.Entry<net.minecraft.resources.ResourceKey<Biome>, Biome> biome : biomes.entrySet()) {
                    String biomeId = biome.getKey().location().toString();
                    for (HolderSet<PlacedFeature> step : biome.getValue().getGenerationSettings().features()) {
                        for (Holder<PlacedFeature> placed : step) {
                            placed.value().getFeatures().forEach(feature -> {
                                Set<String> blocks = cache.computeIfAbsent(feature, f -> {
                                    Set<String> out = new HashSet<>();
                                    try {
                                        ConfiguredFeature.DIRECT_CODEC.encodeStart(ops, f).result().ifPresent(j -> LearnRules.placedBlocks(j, out));
                                    } catch (Throwable t) {
                                        // a feature that cannot be written out: its blocks stay unknown
                                    }
                                    return out;
                                });
                                for (String block : blocks) {
                                    blockBiomes.computeIfAbsent(block, k -> new HashSet<>()).add(biomeId);
                                }
                            });
                        }
                    }
                }
            } catch (Throwable t) {
                LOG.debug("Chef's Codex: could not read where things generate", t);
                return;
            }
            // the block that is its own item (a wild flower), and the blocks that drop the item (a wild crop)
            for (Map.Entry<String, Set<String>> e : blockBiomes.entrySet()) {
                Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(e.getKey())).orElse(null);
                if (block != null && block.asItem() != Items.AIR) {
                    found(id(block.asItem())).biomes.addAll(e.getValue());
                }
            }
            for (LearnRules.Found f : found.values()) {
                for (String block : f.blocks) {
                    f.biomes.addAll(blockBiomes.getOrDefault(block, Set.of()));
                }
                for (String block : f.crops) {
                    f.biomes.addAll(blockBiomes.getOrDefault(block, Set.of()));
                }
                Set<String> real = LearnRules.whereItReallyGrows(f.biomes, marginal);
                f.biomes.retainAll(real);
            }
        }

        // ------------------------------------------------------------------------------------ on the world's thread

        private void askVillagers() {
            try {
                ServerLevel level = server.overworld();
                Villager villager = EntityType.VILLAGER.create(level);
                if (villager != null) {
                    for (VillagerProfession profession : BuiltInRegistries.VILLAGER_PROFESSION) {
                        ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
                        String name = key.getNamespace().equals("minecraft") ? key.getPath() : key.toString();
                        var levels = VillagerTrades.TRADES.get(profession);
                        if (levels != null) {
                            for (VillagerTrades.ItemListing[] listings : levels.values()) {
                                sold(listings, villager).forEach(item -> found(item).trades.add(name));
                            }
                        }
                    }
                    for (VillagerTrades.ItemListing[] listings : VillagerTrades.WANDERING_TRADER_TRADES.values()) {
                        sold(listings, villager).forEach(item -> found(item).wanderingTrader = true);
                    }
                    villager.discard();
                }
            } catch (Throwable t) {
                LOG.debug("Chef's Codex: could not ask the villagers", t);
            }
            rollChests();
        }

        private Set<String> sold(VillagerTrades.ItemListing[] listings, Villager villager) {
            Set<String> out = new HashSet<>();
            for (VillagerTrades.ItemListing listing : listings) {
                if (listing == null || listing.getClass().getName().contains("Map")) {
                    continue;   // a map to a structure: making the offer means searching the world for one
                }
                for (int i = 0; i < 3; i++) {
                    try {
                        MerchantOffer offer = listing.getOffer(villager, villager.getRandom());
                        if (offer != null && !offer.getResult().isEmpty() && offer.getResult().getItem() != Items.EMERALD) {
                            out.add(id(offer.getResult().getItem()));
                        }
                    } catch (Throwable t) {
                        break;
                    }
                }
            }
            return out;
        }

        /** Opens each kind of chest a few times: what a script or a modifier adds when a chest is filled shows up only then. */
        private void rollChests() {
            if (!server.isRunning()) {
                running = false;
                return;
            }
            long sliceStart = System.nanoTime();
            ServerLevel level = server.overworld();
            while (!chestsToRoll.isEmpty() && rollNanos < ROLL_BUDGET_NANOS && System.nanoTime() - sliceStart < SLICE_NANOS) {
                ResourceLocation id = chestsToRoll.poll();
                long tableStart = System.nanoTime();
                try {
                    LootTable table = server.getLootData().getLootTable(id);
                    LootParams params = new LootParams.Builder(level)
                            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(level.getSharedSpawnPos()))
                            .create(LootContextParamSets.CHEST);
                    Set<String> known = tableItems.getOrDefault(id.toString(), Set.of());
                    for (int i = 0; i < ROLLS; i++) {
                        long rollStart = System.nanoTime();
                        for (ItemStack stack : table.getRandomItems(params)) {
                            if (!stack.isEmpty()) {
                                String item = id(stack.getItem());
                                if (!known.contains(item) && found(item).chests.add(id.toString())) {
                                    rollFinds++;
                                }
                            }
                        }
                        if (System.nanoTime() - rollStart > SLOW_ROLL_NANOS) {
                            tooSlow++;
                            break;
                        }
                    }
                    rolled++;
                } catch (Throwable t) {
                    LOG.debug("Chef's Codex: could not open chest {}", id, t);
                }
                rollNanos += System.nanoTime() - tableStart;
            }
            if (!chestsToRoll.isEmpty() && rollNanos < ROLL_BUDGET_NANOS) {
                server.tell(new TickTask(server.getTickCount() + 1, this::rollChests));
            } else {
                finish();
            }
        }

        private void finish() {
            Map<String, List<String>> sources = new TreeMap<>();
            for (Map.Entry<String, LearnRules.Found> e : found.entrySet()) {
                String item = e.getKey();
                boolean craftable = madeOf.containsKey(item);
                List<String> lines;
                if (item.startsWith("minecraft:")) {
                    // the game's own items are described by hand; only which chests hold the ones that cannot be made is added
                    lines = craftable || e.getValue().chests.isEmpty() ? List.of() : List.of(LearnRules.chestsEntry(e.getValue().chests));
                } else {
                    lines = LearnRules.entries(e.getValue(), craftable);
                }
                if (!lines.isEmpty()) {
                    sources.put(item, lines);
                }
            }
            sources.putAll(dishes);
            Learned result = new Learned(sources, recipes, modsNow());
            long ms = (System.nanoTime() - started) / 1_000_000L;
            String report = "read this world in " + ms + " ms: " + tables + " loot tables, " + rolled + " kinds of chest opened (" + rollFinds
                    + " finds beyond the tables, " + tooSlow + " too slow, " + chestsToRoll.size() + " left out), sources for " + sources.size()
                    + " items (" + dishes.size() + " Crock Pot dishes), " + recipes.size() + " recipes the game cannot list";
            Minecraft.getInstance().execute(() -> {
                learned = result;
                running = false;
                lastReport = report;
                LOG.info("Chef's Codex: {}", report);
                SourceTable.clear();
                RecipeIndex.invalidate();
                try {
                    result.write(file());
                } catch (Exception e) {
                    LOG.warn("Chef's Codex: could not write {}", file(), e);
                }
            });
        }
    }
}
