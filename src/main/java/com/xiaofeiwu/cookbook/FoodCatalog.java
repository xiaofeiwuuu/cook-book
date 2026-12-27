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
    private static List<Entry> made;
    private static int madeForRecipes = -1;

    private FoodCatalog() {
    }

    /** Forget the lists: a language, a resource pack or one of the book's tables changed. */
    static void clear() {
        all = null;
        made = null;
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
                FoodCategory category = FoodCategory.classify(id, props != null && props.isMeat(), stack.is(ItemTags.FISHES), CategoryTable.overrides());
                list.add(new Entry(item, name, name.toLowerCase(Locale.ROOT), id, item != Items.CAKE, category, Pinyin.keys(name, PinyinTable.get())));
            }
        }
        all = List.copyOf(list);
        return all;
    }

    /**
     * The foods the book lists. With {@code hideRaw} only the ones that have to be made: something with a recipe
     * (crafting, smelting, smoking, campfire, or any kind a mod adds), or that the source table marks as made by hand.
     * Raw beef, raw cod and apples have none, so they are left out; they still show up as ingredients, one click away.
     */
    static List<Entry> listed(boolean hideRaw) {
        List<Entry> every = all();
        if (!hideRaw) {
            return every;
        }
        int recipes = RecipeIndex.version();
        if (made != null && madeForRecipes == recipes) {
            return made;
        }
        List<Entry> list = new ArrayList<>();
        for (Entry e : every) {
            if (!RecipeIndex.recipesFor(e.item()).isEmpty() || SourceTable.madeByHand(e.item())) {
                list.add(e);
            }
        }
        made = List.copyOf(list);
        madeForRecipes = recipes;
        return made;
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
        return status(stats, entry.item(), entry.eatable());
    }

    /** The same for any food, on the list or not (a raw one reached through a recipe). */
    static FoodStatus status(StatsCounter stats, Item item) {
        return status(stats, item, item != Items.CAKE);
    }

    private static FoodStatus status(StatsCounter stats, Item item, boolean eatable) {
        return FoodStatus.of(
                stats.getValue(Stats.ITEM_USED.get(item)),
                stats.getValue(Stats.ITEM_CRAFTED.get(item)),
                stats.getValue(Stats.ITEM_PICKED_UP.get(item)),
                eatable);
    }
}
