package com.xiaofeiwu.cookbook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.stats.StatsCounter;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Every food in the game, and how far the player has got with each. Client side. */
final class FoodCatalog {

    /** One food, with the strings the search looks at. */
    record Entry(Item item, String name, String nameLower, String idLower, boolean eatable, FoodCategory category, Pinyin.Keys pinyin) {
        /** True if the search finds this food; {@code query} is from {@link FoodSearch#query}. */
        boolean matches(String query) {
            return FoodSearch.matches(query, nameLower, idLower, pinyin);
        }
    }

    // Working these lists out means going through every item of the game, so they are kept: the first until the resources
    // reload (names, shelves and spellings come from them), the second also until the recipes change.
    private static List<Entry> all;
    private static List<Entry> every;
    private static List<Entry> made;
    private static List<Entry> raw;
    private static int madeForRecipes = -1;
    private static java.util.Map<Item, List<Item>> sameName = java.util.Map.of();

    private FoodCatalog() {
    }

    /** Forget the lists: a language, a resource pack or one of the book's tables changed. */
    static void clear() {
        all = null;
        every = null;
        made = null;
        raw = null;
    }

    /**
     * The foods that go by the same name as this one, itself among them: the list has one place for them all, and the
     * page says which is which. Just the item for a name of its own, or for something that is no food.
     */
    static List<Item> sameName(Item item) {
        all();
        return sameName.getOrDefault(item, List.of(item));
    }

    /**
     * The foods that share this one's place in the list and are counted as one with it: those of its name, or just
     * itself where the player chose to have every food counted.
     */
    static List<Item> counted(Item item) {
        return CookBookConfig.MERGE_SAME_NAME.get() ? sameName(item) : List.of(item);
    }

    /** One item as an entry of the book, for the ones that are not on the list of foods: an ingredient such as wheat. */
    static Entry entryOf(Item item) {
        ItemStack stack = new ItemStack(item);
        String name = ItemNames.plain(stack);
        String id = BuiltInRegistries.ITEM.getKey(item).toString().toLowerCase(Locale.ROOT);
        return new Entry(item, name, name.toLowerCase(Locale.ROOT), id, false, FoodCategory.OTHER, Pinyin.keys(name, PinyinTable.get()));
    }

    /**
     * Everything that can be eaten, in registry order: the vanilla ones first, then each mod's own. Cake is a block, so it is
     * added by hand. The list is shared and cannot be changed.
     */
    static List<Entry> all() {
        if (all != null) {
            return all;
        }
        List<Entry> list = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.isEdible() || item == Items.CAKE) {
                String name = ItemNames.plain(stack);
                String id = BuiltInRegistries.ITEM.getKey(item).toString().toLowerCase(Locale.ROOT);
                FoodProperties props = stack.getFoodProperties(null);
                FoodCategory category = FoodCategory.classify(id, name, props != null && props.isMeat(), stack.is(ItemTags.FISHES),
                        stack.getUseAnimation() == net.minecraft.world.item.UseAnim.DRINK, CategoryTable.overrides());
                list.add(new Entry(item, name, name.toLowerCase(Locale.ROOT), id, item != Items.CAKE, category, Pinyin.keys(name, PinyinTable.get())));
            }
        }
        all = List.copyOf(list);
        java.util.Map<Item, String> names = new java.util.HashMap<>();
        List<Item> items = new ArrayList<>();
        for (Entry e : list) {
            names.put(e.item(), e.name());
            items.add(e.item());
        }
        sameName = SameName.groups(items, names::get);
        return all;
    }

    /**
     * The foods the book lists and counts. With {@code hideRaw} only the dishes: something with a recipe (crafting,
     * smelting, smoking, campfire, or any kind a mod adds) or that the source table marks as made by hand, and that is
     * not found in the world as it is. Raw beef, raw cod and apples are left out; they are {@link #ingredients()}.
     */
    static List<Entry> listed(boolean hideRaw) {
        List<Entry> each = all();
        if (!hideRaw) {
            if (every == null) {
                every = onePerName(each, e -> true);
            }
            return every;
        }
        int recipes = RecipeIndex.version();
        if (made != null && madeForRecipes == recipes) {
            return made;
        }
        made = onePerName(each, FoodCatalog::dish);
        raw = onePerName(each, e -> !dish(e));
        madeForRecipes = recipes;
        return made;
    }

    /**
     * A dish is something somebody has to make, and that is not simply taken from the world: bread, a stew, a steak. Raw
     * beef and apples can be eaten, but they are what dishes are made of. So is what is called raw and can be cooked,
     * however it was made: minced meat, a raw patty.
     */
    private static boolean dish(Entry e) {
        if (RecipeIndex.cookable(e.item()) && FoodCategory.looksRaw(e.name(), e.idLower())) {
            return false;       // raw minced beef comes out of a grinder, and is still something to cook, not to serve
        }
        return (!RecipeIndex.recipesFor(e.item()).isEmpty() || SourceTable.madeByHand(e.item())) && !SourceTable.foundInNature(e.item());
    }

    /** What can be eaten but is no dish: raw meat, fruit, anything found, caught or harvested. The book keeps them on a page of their own. */
    static List<Entry> ingredients() {
        listed(true);
        return raw;
    }

    /** One entry for each name: foods of the same name share a place on the list, the one that is {@code wanted} standing for them. */
    private static List<Entry> onePerName(List<Entry> each, java.util.function.Predicate<Entry> wanted) {
        java.util.Map<Item, Entry> byItem = new java.util.HashMap<>();
        List<Item> items = new ArrayList<>();
        for (Entry e : each) {
            byItem.put(e.item(), e);
            items.add(e.item());
        }
        List<Entry> out = new ArrayList<>();
        for (Item item : SameName.representatives(items, CookBookConfig.MERGE_SAME_NAME.get() ? sameName : java.util.Map.of(), i -> wanted.test(byItem.get(i)), i -> wanted.test(byItem.get(i)))) {
            out.add(byItem.get(item));
        }
        return List.copyOf(out);
    }

    /** {eaten, obtained}: how many of these foods have been eaten, and how many have been had at all (eaten counts as had). */
    static int[] counts(StatsCounter stats, List<Entry> entries) {
        int eaten = 0, obtained = 0;
        for (Entry e : entries) {
            FoodStatus s = status(stats, e);
            if (s == FoodStatus.EATEN) {
                eaten++;
            }
            if (s != FoodStatus.UNSEEN) {
                obtained++;
            }
        }
        return new int[]{eaten, obtained};
    }

    static boolean isFood(Item item) {
        return item.isEdible() || item == Items.CAKE;
    }

    /** From the statistics the game already keeps, so it is right for a world that was started long ago. */
    static FoodStatus status(StatsCounter stats, Entry entry) {
        return status(stats, entry.item());
    }

    /**
     * The same for any food, on the list or not (a raw one reached through a recipe). Foods of one name count as one:
     * whoever drank the strong green tea has had green tea.
     */
    static FoodStatus status(StatsCounter stats, Item item) {
        return SameName.best(counted(item), i -> statusOfOne(stats, i));
    }

    /**
     * A cake is eaten as a block, slice by slice: the game counts the slices apart, and using the item only puts it down.
     * What was seen in the player's inventory was had, whatever the statistics say: they miss what came from a chest.
     */
    private static FoodStatus statusOfOne(StatsCounter stats, Item item) {
        int used = stats.getValue(Stats.ITEM_USED.get(item));
        FoodStatus s = item == Items.CAKE
                ? FoodStatus.of(Progress.timesEaten(stats, item), stats.getValue(Stats.ITEM_CRAFTED.get(item)) + used, stats.getValue(Stats.ITEM_PICKED_UP.get(item)), true)
                : FoodStatus.of(used, stats.getValue(Stats.ITEM_CRAFTED.get(item)), stats.getValue(Stats.ITEM_PICKED_UP.get(item)), true);
        return s == FoodStatus.UNSEEN && Progress.seen(item) ? FoodStatus.OBTAINED : s;
    }
}
