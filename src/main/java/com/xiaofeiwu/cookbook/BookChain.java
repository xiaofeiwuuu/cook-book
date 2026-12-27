package com.xiaofeiwu.cookbook;

import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the book knows in its food chain mode, where the left page lists ingredients instead of foods and the right page
 * follows one of them to everything that can be made of it. Client only.
 */
final class BookChain {

    private Map<Item, FoodCatalog.Entry> everyFood;
    private List<FoodCatalog.Entry> all;
    /** The ingredients the left page lists: the ones that match the search. */
    final List<FoodCatalog.Entry> shown = new ArrayList<>();
    /** The ingredient that is being followed, null if none was picked yet. */
    Item item;

    /** Every food in the game, also the raw ones the list leaves out, by item. */
    Map<Item, FoodCatalog.Entry> everyFood() {
        if (everyFood == null) {
            everyFood = new LinkedHashMap<>();
            for (FoodCatalog.Entry e : FoodCatalog.all()) {
                everyFood.put(e.item(), e);
            }
        }
        return everyFood;
    }

    /** Finds the ingredients worth searching for: everything the foods are made of, up to three steps back, the most useful first. */
    void prepare() {
        if (all != null) {
            return;
        }
        Map<Item, Integer> uses = new HashMap<>();
        List<FoodCatalog.Entry> entries = new ArrayList<>();
        for (Item one : RecipeIndex.upstream(everyFood().keySet(), 3)) {
            int n = 0;
            for (Item made : RecipeIndex.madeWith(one)) {
                if (everyFood().containsKey(made)) {
                    n++;
                }
            }
            uses.put(one, n);
            entries.add(FoodCatalog.entryOf(one));
        }
        entries.sort((a, b) -> {
            int c = Integer.compare(uses.get(b.item()), uses.get(a.item()));
            return c != 0 ? c : a.nameLower().compareTo(b.nameLower());
        });
        all = entries;
    }

    /** Lists the ingredients that match what was typed (see {@link FoodSearch#query}). */
    void filter(String query) {
        shown.clear();
        for (FoodCatalog.Entry e : all == null ? List.<FoodCatalog.Entry>of() : all) {
            if (e.matches(query)) {
                shown.add(e);
            }
        }
    }
}
