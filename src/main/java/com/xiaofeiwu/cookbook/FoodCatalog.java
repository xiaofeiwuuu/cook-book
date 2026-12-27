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
        Entry(Item item, String name, String nameLower, String idLower, boolean eatable, FoodCategory category) {
            this(item, name, nameLower, idLower, eatable, category, null);
        }
    }

    private FoodCatalog() {
    }

    /** One item as an entry of the book, for the ones that are not on the list of foods: an ingredient such as wheat. */
    static Entry entryOf(Item item) {
        ItemStack stack = new ItemStack(item);
        String name = ItemNames.plain(stack);
        String id = BuiltInRegistries.ITEM.getKey(item).toString().toLowerCase(Locale.ROOT);
        return new Entry(item, name, name.toLowerCase(Locale.ROOT), id, false, FoodCategory.OTHER, Pinyin.keys(name, PinyinTable.get()));
    }

    /** Everything that can be eaten, in registry order: the vanilla ones first, then each mod's own. Cake is a block, so it is added by hand. */
    static List<Entry> all() {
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
        return list;
    }

    /**
     * The foods the book lists. With {@code hideRaw} only the ones that have to be made: something with a recipe
     * (crafting, smelting, smoking, campfire, or any kind a mod adds), or that the source table marks as made by hand.
     * Raw beef, raw cod and apples have none, so they are left out; they still show up as ingredients, one click away.
     */
    static List<Entry> listed(boolean hideRaw) {
        List<Entry> all = all();
        if (!hideRaw) {
            return all;
        }
        List<Entry> made = new ArrayList<>();
        for (Entry e : all) {
            if (!RecipeIndex.recipesFor(e.item()).isEmpty() || SourceTable.madeByHand(e.item())) {
                made.add(e);
            }
        }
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
        return new ItemStack(item).isEdible() || item == Items.CAKE;
    }

    /** From the statistics the game already keeps, so it is right for a world that was started long ago. */
    static FoodStatus status(StatsCounter stats, Entry entry) {
        Item item = entry.item();
        return FoodStatus.of(
                stats.getValue(Stats.ITEM_USED.get(item)),
                stats.getValue(Stats.ITEM_CRAFTED.get(item)),
                stats.getValue(Stats.ITEM_PICKED_UP.get(item)),
                entry.eatable());
    }
}
