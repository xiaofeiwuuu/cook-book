package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The book cut into smaller collections that can each be finished: the dishes of one shelf, of one cookware, of one mod.
 * Thousands of dishes are a number; forty soups are a goal. Pure logic over any kind of key.
 */
final class FoodSets {

    /** {@code kind} is what the foods of the set share (a shelf, a cookware, a mod), {@code key} which one. */
    record FoodSet(String kind, String key, int total, int eaten) {
        boolean complete() {
            return total > 0 && eaten >= total;
        }

        /** The name it is remembered by once its pop-up was shown. */
        String id() {
            return "set/" + kind + "/" + key;
        }
    }

    private FoodSets() {
    }

    /**
     * @param groups  the sets a food belongs to: one shelf, one mod, but perhaps two kinds of cookware
     * @param minSize smaller sets are left out: a mod with a single dish is no collection
     * @return the sets, the one that is furthest along first; of two as far along, the bigger
     */
    static <K> List<FoodSet> of(String kind, Collection<K> foods, Function<K, Collection<String>> groups, Predicate<K> eaten, int minSize) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (K food : foods) {
            Collection<String> in = groups.apply(food);
            if (in == null) {
                continue;
            }
            boolean ate = eaten.test(food);
            for (String key : new java.util.LinkedHashSet<>(in)) {
                int[] c = counts.computeIfAbsent(key, k -> new int[2]);
                c[0]++;
                if (ate) {
                    c[1]++;
                }
            }
        }
        List<FoodSet> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            if (e.getValue()[0] >= minSize) {
                out.add(new FoodSet(kind, e.getKey(), e.getValue()[0], e.getValue()[1]));
            }
        }
        out.sort((a, b) -> {
            int c = Long.compare((long) b.eaten() * a.total(), (long) a.eaten() * b.total());
            return c != 0 ? c : Integer.compare(b.total(), a.total());
        });
        return out;
    }

    static int completed(List<FoodSet> sets) {
        int n = 0;
        for (FoodSet s : sets) {
            if (s.complete()) {
                n++;
            }
        }
        return n;
    }
}
