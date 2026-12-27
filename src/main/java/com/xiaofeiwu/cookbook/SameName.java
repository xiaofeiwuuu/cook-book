package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Foods that go by one name are one food to the player: a tea and its longer-lasting and stronger brews, or the chocolate
 * ice cream five mods each bring. The book gives them one place on the list, and tells them apart on the page.
 * Nothing of the game here.
 */
final class SameName {

    private SameName() {
    }

    /** Every key with all the keys of its name, itself among them, in the order they came. A name of its own gives a list of one. */
    static <K> Map<K, List<K>> groups(List<K> keys, Function<K, String> name) {
        Map<String, List<K>> byName = new LinkedHashMap<>();
        for (K key : keys) {
            byName.computeIfAbsent(name.apply(key), n -> new ArrayList<>()).add(key);
        }
        Map<K, List<K>> out = new LinkedHashMap<>();
        for (List<K> group : byName.values()) {
            List<K> fixed = List.copyOf(group);
            for (K key : group) {
                out.put(key, fixed);
            }
        }
        return out;
    }

    /**
     * One key for each name, for the list: the first of its name that {@code preferred} holds for (the one that can be
     * made, rather than a variant that cannot), else the first. Names none of whose keys is {@code wanted} are left out.
     */
    static <K> List<K> representatives(List<K> keys, Map<K, List<K>> groups, Predicate<K> wanted, Predicate<K> preferred) {
        List<K> out = new ArrayList<>();
        java.util.Set<List<K>> done = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (K key : keys) {
            List<K> group = groups.getOrDefault(key, List.of(key));
            if (!done.add(group)) {
                continue;
            }
            K pick = null;
            boolean any = false;
            for (K k : group) {
                any |= wanted.test(k);
                if (pick == null && preferred.test(k)) {
                    pick = k;
                }
            }
            if (any) {
                out.add(pick != null ? pick : group.get(0));
            }
        }
        return out;
    }

    /** How far the player has got with a name: as far as with the one of its foods they got furthest with. */
    static <K> FoodStatus best(List<K> group, Function<K, FoodStatus> status) {
        FoodStatus best = FoodStatus.UNSEEN;
        for (K key : group) {
            FoodStatus s = status.apply(key);
            if (s.ordinal() > best.ordinal()) {
                best = s;
            }
        }
        return best;
    }
}
