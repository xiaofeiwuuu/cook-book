package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.common.crafting.IShapedRecipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Who can be made out of what, read from the recipes the server sent to the client (crafting, smelting, smoking, campfire,
 * and any other kind a mod adds). Built once per set of recipes.
 */
final class RecipeIndex {

    /** One kind of ingredient in a recipe: the items that will do, and how many are needed. */
    record Slot(List<ItemStack> choices, int count) {
    }

    /** A shaped recipe laid out as it must be put on the crafting grid: row by row, null where the cell stays empty. */
    record Grid(int width, int height, List<List<ItemStack>> cells, boolean ordered) {
    }

    /** {@code grid} is the crafting grid for anything made on a crafting table, and null for furnace-like recipes. */
    record Entry(String type, Item result, int resultCount, List<Slot> slots, Grid grid) {
    }

    private static final List<String> ORDER = List.of("minecraft:crafting", "minecraft:smelting", "minecraft:smoking", "minecraft:campfire_cooking", "minecraft:blasting");

    private static RecipeManager builtFor;
    private static int version;
    private static Map<Item, List<Entry>> byResult = Map.of();
    /** For each ingredient, what can be made with it: the results of every recipe that lists it among the items that will do. */
    private static Map<Item, java.util.Set<Item>> usedIn = Map.of();
    private static final int MAX_CHOICES = 200;     // a tag with hundreds of members is not followed all the way

    private RecipeIndex() {
    }

    /** The ways of making this item, the common kinds (crafting, furnace, ...) first. */
    static List<Entry> recipesFor(Item item) {
        refresh();
        return byResult.getOrDefault(item, List.of());
    }

    /** Goes up each time the recipes are read again (another world, a server reload): what was worked out from them is then stale. */
    static int version() {
        refresh();
        return version;
    }

    private static RawExpander<Item> expander;

    /** Forget what was worked out: the recipes or the table of sources changed. */
    static void reset() {
        expander = null;
    }

    /** Read the recipes again the next time they are asked for: the recipes the book learned by itself changed. */
    static void invalidate() {
        builtFor = null;
        expander = null;
    }

    private static Map<String, Item> symbols = Map.of();

    /**
     * The block a kind of recipe is made at, as the game itself shows it when a recipe is unlocked: most mods set it to
     * their pot or board. Null if the recipes of this kind do not say (they then show a crafting table, which says nothing).
     */
    static Item stationItem(String type) {
        refresh();
        return symbols.get(type);
    }

    /** What it takes to make one of this, all the way down to what has to be found or mined. */
    static Map<Item, Integer> raw(Item item, int amount) {
        refresh();
        if (expander == null) {
            expander = new RawExpander<>(new RawExpander.Graph<>() {
                @Override
                public List<RawExpander.Option<Item>> options(Item key) {
                    List<RawExpander.Option<Item>> options = new ArrayList<>();
                    if (SourceTable.gathered(key)) {
                        return options; // found in the world: a raw material, whatever else can make it
                    }
                    for (Entry e : byResult.getOrDefault(key, List.of())) {
                        List<List<Item>> slots = new ArrayList<>();
                        for (Slot s : e.slots()) {
                            List<Item> choices = new ArrayList<>();
                            for (ItemStack stack : s.choices()) {
                                if (!choices.contains(stack.getItem())) {
                                    choices.add(stack.getItem());
                                }
                            }
                            for (int i = 0; i < s.count(); i++) {
                                slots.add(choices);
                            }
                        }
                        options.add(new RawExpander.Option<>(e.resultCount(), slots));
                    }
                    return options;
                }

                @Override
                public boolean known(Item key) {
                    // what the table records, and every vanilla item: sand, logs and flowers are common knowledge, not a puzzle
                    return SourceTable.gathered(key) || BuiltInRegistries.ITEM.getKey(key).getNamespace().equals("minecraft");
                }
            });
        }
        return expander.expand(item, amount);
    }

    /** How many things have to be made on the way to this item, itself among them. */
    static int steps(Item item) {
        raw(item, 1);
        return expander.steps(item);
    }

    private static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        RecipeManager manager = mc.level.getRecipeManager();
        if (manager == builtFor) {
            return;
        }
        builtFor = manager;
        version++;
        expander = null;
        RegistryAccess access = mc.level.registryAccess();
        Map<Item, List<Entry>> index = new HashMap<>();
        Map<String, Map<Item, Integer>> symbolVotes = new HashMap<>();
        for (Recipe<?> recipe : manager.getRecipes()) {
            String type = typeOf(recipe);
            Map<Item, Integer> votes = symbolVotes.computeIfAbsent(type, k -> new HashMap<>());
            if (votes.values().stream().mapToInt(Integer::intValue).sum() < 20) {     // a few recipes of a kind are enough to tell
                try {
                    ItemStack symbol = recipe.getToastSymbol();
                    if (!symbol.isEmpty()) {
                        votes.merge(symbol.getItem(), 1, Integer::sum);
                    }
                } catch (RuntimeException e) {
                    // a mod's recipe that cannot say: the others of its kind will
                }
            }
            ItemStack result = recipe.getResultItem(access);
            if (result.isEmpty()) {
                continue;
            }
            Entry entry = entryOf(recipe, result);
            if (entry != null) {
                index.computeIfAbsent(result.getItem(), k -> new ArrayList<>()).add(entry);
            }
        }
        Map<String, Item> stationItems = new HashMap<>();
        for (Map.Entry<String, Map<Item, Integer>> e : symbolVotes.entrySet()) {
            e.getValue().entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(best -> {
                if (best.getKey() != net.minecraft.world.item.Items.CRAFTING_TABLE || e.getKey().equals("minecraft:crafting")) {
                    stationItems.put(e.getKey(), best.getKey());
                }
            });
        }
        symbols = stationItems;
        addExtra(index);
        for (List<Entry> list : index.values()) {
            list.sort((a, b) -> Integer.compare(rank(a.type()), rank(b.type())));
        }
        byResult = index;
        Map<Item, java.util.Set<Item>> reverse = new HashMap<>();
        for (Map.Entry<Item, List<Entry>> e : index.entrySet()) {
            for (Entry recipe : e.getValue()) {
                for (Slot slot : recipe.slots()) {
                    int n = 0;
                    for (ItemStack choice : slot.choices()) {
                        if (n++ >= MAX_CHOICES) {
                            break;
                        }
                        if (choice.getItem() != e.getKey()) {
                            reverse.computeIfAbsent(choice.getItem(), k -> new java.util.LinkedHashSet<>()).add(e.getKey());
                        }
                    }
                }
            }
        }
        usedIn = reverse;
        java.util.Set<Item> cooked = new java.util.HashSet<>();
        for (Map.Entry<Item, List<Entry>> e : index.entrySet()) {
            if (!e.getKey().isEdible()) {
                continue;
            }
            for (Entry recipe : e.getValue()) {
                if (HEAT.contains(recipe.type())) {
                    for (Slot slot : recipe.slots()) {
                        if (slot.choices().size() <= 4) {      // one thing or its few kinds, not "anything of this tag"
                            for (ItemStack choice : slot.choices()) {
                                if (choice.getItem() != e.getKey()) {
                                    cooked.add(choice.getItem());
                                }
                            }
                        }
                    }
                }
            }
        }
        cookable = cooked;
    }

    private static final java.util.Set<String> HEAT = java.util.Set.of("minecraft:smelting", "minecraft:smoking", "minecraft:campfire_cooking");
    private static java.util.Set<Item> cookable = java.util.Set.of();

    /** True if a furnace, a smoker or a campfire turns this item into something to eat. */
    static boolean cookable(Item item) {
        refresh();
        return cookable.contains(item);
    }

    /** What can be made with this item, straight away: the results of the recipes that use it. */
    static java.util.Set<Item> madeWith(Item ingredient) {
        refresh();
        return usedIn.getOrDefault(ingredient, java.util.Set.of());
    }

    /** Everything these are made of, and what that is made of, and so on, {@code depth} steps up the chain. */
    static java.util.Set<Item> upstream(java.util.Collection<Item> start, int depth) {
        refresh();
        java.util.Set<Item> seen = new java.util.LinkedHashSet<>();
        List<Item> frontier = new ArrayList<>(start);
        for (int d = 0; d < depth && !frontier.isEmpty(); d++) {
            List<Item> next = new ArrayList<>();
            for (Item result : frontier) {
                for (Entry e : byResult.getOrDefault(result, List.of())) {
                    for (Slot slot : e.slots()) {
                        int n = 0;
                        for (ItemStack choice : slot.choices()) {
                            if (n++ >= MAX_CHOICES) {
                                break;
                            }
                            Item item = choice.getItem();
                            if (item != result && seen.add(item)) {
                                next.add(item);
                            }
                        }
                    }
                }
            }
            frontier = next;
        }
        return seen;
    }

    /**
     * Recipes of stations whose recipe class cannot tell the game its ingredients (barbecue grill, Kitchen Karrot's
     * machines, the butcher's block...): the ones the book read from the recipe files of a world itself ({@link WorldScan}),
     * and before them any written down in {@code assets/<namespace>/cookbook_recipes/*.json} (a list of
     * {@code {"result", "count", "station", "ingredients": [[item ids that will do], ...]}}). Added only where the game
     * has not already given one for that station.
     */
    private static void addExtra(Map<Item, List<Entry>> index) {
        Map<ResourceLocation, net.minecraft.server.packs.resources.Resource> files = Minecraft.getInstance().getResourceManager()
                .listResources("cookbook_recipes", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, net.minecraft.server.packs.resources.Resource> file : files.entrySet()) {
            try (java.io.Reader reader = file.getValue().openAsReader()) {
                for (com.google.gson.JsonElement element : com.google.gson.JsonParser.parseReader(reader).getAsJsonArray()) {
                    addExtraEntry(index, element.getAsJsonObject());
                }
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read {}", file.getKey(), e);
            }
        }
        // then what the book read from a world by itself: the hand-made files above win where both know a recipe
        for (com.google.gson.JsonObject json : WorldScan.learned().recipes) {
            try {
                addExtraEntry(index, json);
            } catch (RuntimeException e) {
                // an entry of an older or damaged file: the rest still counts
            }
        }
    }

    private static String typeOf(Recipe<?> recipe) {
        ResourceLocation key = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        if (key == null) {
            // some mods never register their recipe type; the serializer is registered, and has the same name
            key = BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer());
        }
        return key == null ? "unknown" : key.toString();
    }

    private static void addExtraEntry(Map<Item, List<Entry>> index, com.google.gson.JsonObject json) {
        ResourceLocation id = ResourceLocation.tryParse(json.get("result").getAsString());
        Item result = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (result == null) {
            return;
        }
        String station = json.get("station").getAsString();
        List<Entry> existing = index.computeIfAbsent(result, k -> new ArrayList<>());
        for (Entry e : existing) {
            if (e.type().equals(station)) {
                return; // the game already gave this one
            }
        }
        Map<String, Slot> grouped = new LinkedHashMap<>();
        for (com.google.gson.JsonElement slotJson : json.getAsJsonArray("ingredients")) {
            List<ItemStack> choices = new ArrayList<>();
            StringBuilder key = new StringBuilder();
            for (com.google.gson.JsonElement alt : slotJson.getAsJsonArray()) {
                ResourceLocation altId = ResourceLocation.tryParse(alt.getAsString());
                Item item = altId == null ? null : BuiltInRegistries.ITEM.getOptional(altId).orElse(null);
                if (item != null) {
                    choices.add(new ItemStack(item));
                    key.append(altId).append(',');
                }
            }
            if (choices.isEmpty()) {
                return; // an ingredient this game does not have: better no recipe than a wrong one
            }
            grouped.merge(key.toString(), new Slot(choices, 1), (a, b) -> new Slot(a.choices(), a.count() + 1));
        }
        if (!grouped.isEmpty()) {
            existing.add(new Entry(station, result, json.has("count") ? json.get("count").getAsInt() : 1, new ArrayList<>(grouped.values()), null));
        }
    }

    private static int rank(String type) {
        int i = ORDER.indexOf(type);
        return i < 0 ? ORDER.size() : i;
    }

    private static Entry entryOf(Recipe<?> recipe, ItemStack result) {
        Map<String, Slot> grouped = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] items = ingredient.getItems();
            if (items.length == 0) {
                return null; // a tag nobody fills: the recipe cannot be shown properly
            }
            StringBuilder key = new StringBuilder();
            for (ItemStack s : items) {
                key.append(BuiltInRegistries.ITEM.getKey(s.getItem())).append(',');
            }
            grouped.merge(key.toString(), new Slot(List.of(items), 1), (a, b) -> new Slot(a.choices(), a.count() + 1));
        }
        if (grouped.isEmpty()) {
            return null;
        }
        String type = typeOf(recipe);
        return new Entry(type, result.getItem(), result.getCount(), new ArrayList<>(grouped.values()), gridOf(recipe, type));
    }

    /**
     * What a crafting-table recipe looks like on the grid. A shaped recipe keeps its shape, in the top left corner of a
     * 3 x 3 grid (larger if a mod's table is larger). A shapeless one fills the cells in order and says so. Null for
     * anything that is not made on a crafting table.
     */
    private static Grid gridOf(Recipe<?> recipe, String type) {
        List<Ingredient> ingredients = recipe.getIngredients();
        if (recipe instanceof IShapedRecipe<?> shaped) {
            int w = shaped.getRecipeWidth(), h = shaped.getRecipeHeight();
            if (w <= 0 || h <= 0 || ingredients.size() != w * h) {
                return null;
            }
            int big = type.equals("minecraft:crafting") ? 3 : 0;
            int gw = Math.max(big, w), gh = Math.max(big, h);
            List<List<ItemStack>> cells = new ArrayList<>(java.util.Collections.nCopies(gw * gh, null));
            for (int i = 0; i < ingredients.size(); i++) {
                if (!ingredients.get(i).isEmpty()) {
                    cells.set((i / w) * gw + (i % w), List.of(ingredients.get(i).getItems()));
                }
            }
            return new Grid(gw, gh, cells, true);
        }
        if (!type.equals("minecraft:crafting")) {
            return null;
        }
        List<List<ItemStack>> cells = new ArrayList<>(java.util.Collections.nCopies(9, null));
        int n = 0;
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue;
            }
            if (n >= 9) {
                return null;
            }
            cells.set(n++, List.of(ingredient.getItems()));
        }
        return new Grid(3, 3, cells, false);
    }
}
