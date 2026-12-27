package com.xiaofeiwu.cookbook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Things about a dish that take some working out, and are therefore kept: how far the player's inventory goes towards it,
 * how hard it is to make, and which collections it belongs to. All of it follows from the recipes, and is forgotten when
 * they change. Client only.
 */
final class DishFacts {

    static final String CATEGORY = "category", STATION = "station", MOD = "mod";
    /** A mod or a cookware with fewer dishes than this is no collection. */
    private static final int MIN_SET = 3;
    private static final String VANILLA = "minecraft";

    private static int forRecipes = -1;
    private static final Map<Item, List<List<Larder.Need<Item>>>> needs = new HashMap<>();
    private static final Map<Item, Difficulty.Rating> ratings = new HashMap<>();
    private static int closestFor = -1;
    private static final Map<Item, Larder.Result<Item>> closest = new HashMap<>();
    private static List<FoodCatalog.Entry> stationsFor;
    private static Stations<Item> stations;
    private static String trackedId;
    private static long trackedAt;
    private static Tracked tracked;

    /** A collection the player follows: how far it is, and the dishes still to eat, the ones closest to being made first. */
    record Tracked(FoodSets.FoodSet set, List<Item> next, int ready) {
    }

    private DishFacts() {
    }

    static void clear() {
        forRecipes = -1;
    }

    private static void fresh() {
        int now = RecipeIndex.version();
        if (now != forRecipes) {
            forRecipes = now;
            needs.clear();
            ratings.clear();
            closest.clear();
            stationsFor = null;
            trackedId = null;
        }
    }

    private static List<List<Larder.Need<Item>>> needs(Item dish) {
        return needs.computeIfAbsent(dish, d -> {
            List<List<Larder.Need<Item>>> out = new ArrayList<>();
            for (RecipeIndex.Entry e : RecipeIndex.recipesFor(d)) {
                List<Larder.Need<Item>> recipe = new ArrayList<>();
                for (RecipeIndex.Slot slot : e.slots()) {
                    Set<Item> choices = new LinkedHashSet<>();
                    for (ItemStack stack : slot.choices()) {
                        choices.add(stack.getItem());
                    }
                    if (!choices.isEmpty()) {
                        recipe.add(new Larder.Need<>(choices.iterator().next(), choices, Math.max(1, slot.count())));
                    }
                }
                if (!recipe.isEmpty()) {
                    out.add(recipe);
                }
            }
            return out;
        });
    }

    /**
     * How far what the player carries goes towards this dish, by the recipe that comes closest; of dishes that share a
     * place in the list, the one that comes closest. Null for a dish with no recipe to go by.
     */
    static Larder.Result<Item> closest(Item dish) {
        fresh();
        if (closestFor != Progress.haveVersion()) {
            closestFor = Progress.haveVersion();
            closest.clear();
        }
        if (closest.containsKey(dish)) {
            return closest.get(dish);
        }
        Larder.Result<Item> best = null;
        for (Item one : FoodCatalog.counted(dish)) {
            Larder.Result<Item> r = Larder.closest(needs(one), Progress.have());
            if (r != null && (best == null || r.missing() < best.missing())) {
                best = r;
            }
        }
        closest.put(dish, best);
        return best;
    }

    /** How hard a dish is to make. */
    static Difficulty.Rating rating(Item dish) {
        fresh();
        return ratings.computeIfAbsent(dish, d -> {
            if (RecipeIndex.recipesFor(d).isEmpty()) {
                return new Difficulty.Rating(1, 0, 0);
            }
            int rare = 0;
            Set<Item> raws = RecipeIndex.raw(d, 1).keySet();
            for (Item raw : raws) {
                if (raw != d && !SourceTable.foundInNature(raw) && !BuiltInRegistries.ITEM.getKey(raw).getNamespace().equals(VANILLA)) {
                    rare++;
                }
            }
            return new Difficulty.Rating(Math.max(1, RecipeIndex.steps(d)), raws.size(), rare);
        });
    }

    /** Which cookware each of these foods is made at, by the name the player sees on the block. */
    static Stations<Item> stationsOf(List<FoodCatalog.Entry> foods) {
        Map<String, String> names = new HashMap<>();   // recipe type -> the name on screen
        List<Item> items = new ArrayList<>();
        for (FoodCatalog.Entry e : foods) {
            items.add(e.item());
        }
        return new Stations<>(items, item -> {
            List<String> at = new ArrayList<>();
            for (RecipeIndex.Entry r : RecipeIndex.recipesFor(item)) {
                at.add(names.computeIfAbsent(r.type(), RecipeStations::name));
            }
            String byHand = SourceTable.handStation(item);
            if (byHand != null) {
                at.add(names.computeIfAbsent(byHand, RecipeStations::name));
            }
            return at;
        });
    }

    /** The mod a food is from, as the key of its collection. */
    static String modKey(Item item) {
        String name = SourceTable.modName(item);
        return name == null ? VANILLA : name;
    }

    /**
     * The collections of one kind among these dishes: by shelf, by cookware or by mod.
     *
     * @param eaten true for the dishes that count as eaten
     */
    static List<FoodSets.FoodSet> sets(String kind, List<FoodCatalog.Entry> dishes, Predicate<FoodCatalog.Entry> eaten) {
        fresh();
        return FoodSets.of(kind, dishes, groups(kind, dishes), eaten, kind.equals(CATEGORY) ? 1 : MIN_SET);
    }

    /** Which collections of one kind a dish belongs to. */
    private static java.util.function.Function<FoodCatalog.Entry, java.util.Collection<String>> groups(String kind, List<FoodCatalog.Entry> dishes) {
        switch (kind) {
            case CATEGORY:
                return e -> List.of(e.category().name().toLowerCase(Locale.ROOT));
            case MOD:
                return e -> List.of(modKey(e.item()));
            default:
                if (stationsFor != dishes) {
                    stationsFor = dishes;
                    stations = stationsOf(dishes);
                }
                Stations<Item> at = stations;
                return e -> {
                    List<String> names = new ArrayList<>(at.of(e.item()));
                    names.remove(Stations.NONE);
                    return names;
                };
        }
    }

    /** How many of a followed collection's dishes are offered as "next". */
    private static final int NEXT = 9;

    /**
     * The collection with this id as it stands now, null if there is none such. It is drawn on the screen all the time,
     * so it is worked out again only every other second.
     */
    static Tracked tracked(String id, net.minecraft.stats.StatsCounter stats) {
        fresh();
        long now = System.currentTimeMillis();
        if (id.equals(trackedId) && now - trackedAt < 2000) {
            return tracked;
        }
        trackedId = id;
        trackedAt = now;
        tracked = null;
        String[] parts = id.split("/", 3);
        if (parts.length < 3) {
            return null;
        }
        List<FoodCatalog.Entry> dishes = FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
        Map<FoodCatalog.Entry, Boolean> ate = new java.util.IdentityHashMap<>();
        for (FoodCatalog.Entry e : dishes) {
            ate.put(e, FoodCatalog.status(stats, e) == FoodStatus.EATEN);
        }
        java.util.function.Function<FoodCatalog.Entry, java.util.Collection<String>> groups = groups(parts[1], dishes);
        for (FoodSets.FoodSet set : FoodSets.of(parts[1], dishes, groups, ate::get, 1)) {
            if (!set.key().equals(parts[2])) {
                continue;
            }
            List<Item> left = new ArrayList<>();
            Map<Item, Integer> missing = new HashMap<>();
            int ready = 0;
            for (FoodCatalog.Entry e : dishes) {
                if (!ate.get(e) && groups.apply(e).contains(set.key())) {
                    Larder.Result<Item> r = closest(e.item());
                    left.add(e.item());
                    missing.put(e.item(), r == null ? 99 : r.missing());
                    if (r != null && r.missing() == 0) {
                        ready++;
                    }
                }
            }
            left.sort(java.util.Comparator.comparingInt(missing::get));
            tracked = new Tracked(set, List.copyOf(left.subList(0, Math.min(NEXT, left.size()))), ready);
            break;
        }
        return tracked;
    }

    /** The followed collection is to be looked at afresh: it was changed, or another one is followed. */
    static void retrack() {
        trackedId = null;
    }

    /** What a collection is called on screen. */
    static Component setName(FoodSets.FoodSet set) {
        if (set.kind().equals(CATEGORY)) {
            return Component.translatable("category.cookbook." + set.key());
        }
        if (set.kind().equals(MOD) && set.key().equals(VANILLA)) {
            return Component.translatable("gui.cookbook.vanilla");
        }
        return Component.literal(set.key());
    }
}
