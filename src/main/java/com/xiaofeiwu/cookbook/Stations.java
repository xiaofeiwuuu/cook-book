package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The cookware the foods are made at (a pot, a grill, a crafting table), by the name the player sees: which foods each one
 * makes, and how many, for the list the book filters by. A food that is made nowhere is kept under {@link #NONE}. Pure
 * logic over any kind of key.
 */
final class Stations<K> {

    /** Stands for "no cookware at all"; it can never be the name of a real one. */
    static final String NONE = "\u0000none";

    private final Map<K, Set<String>> byFood = new HashMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private final List<String> names;

    /** @param madeAt the names of the cookware a food is made at; empty (or null) if it is made nowhere */
    Stations(Collection<K> foods, Function<K, Collection<String>> madeAt) {
        for (K food : foods) {
            Collection<String> found = madeAt.apply(food);
            Set<String> set = found == null ? new LinkedHashSet<>() : new LinkedHashSet<>(found);
            if (set.isEmpty()) {
                set.add(NONE);
            }
            byFood.put(food, set);
            for (String name : set) {
                counts.merge(name, 1, Integer::sum);
            }
        }
        List<String> sorted = new ArrayList<>(counts.keySet());
        // the busiest first, "none" at the very end; cookware with as many foods stays in the order it was met
        sorted.sort((a, b) -> a.equals(NONE) ? (b.equals(NONE) ? 0 : 1) : b.equals(NONE) ? -1 : Integer.compare(counts.get(b), counts.get(a)));
        names = List.copyOf(sorted);
    }

    /** Every cookware, the one that makes the most foods first; {@link #NONE} last, if any food has none. */
    List<String> names() {
        return names;
    }

    /** How many foods are made at this one. */
    int count(String name) {
        return counts.getOrDefault(name, 0);
    }

    boolean makes(String name, K food) {
        Set<String> set = byFood.get(food);
        return set != null && set.contains(name);
    }
}
