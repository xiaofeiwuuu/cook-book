package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Finds what the book's tables say about things that are not in the game: the tables are written for one set of mods at one
 * time, and a mod that renames or drops an item leaves its line behind. Two cases are told apart, because only one is a
 * mistake: the whole mod is not installed (nothing wrong, the table is simply for another pack), or the mod is there and
 * the item is not (the table is out of date). Pure logic over ids like {@code farmersdelight:tomato}.
 */
final class TableCheck {

    /**
     * @param stale      ids whose mod is installed but which the game does not have, sorted
     * @param absentMods for each mod that is not installed, how many ids the table has for it, sorted by mod
     */
    record Report(List<String> stale, Map<String, Integer> absentMods) {
    }

    private TableCheck() {
    }

    /**
     * @param ids       the ids a table has entries for
     * @param installed true if a mod with this namespace is installed
     * @param exists    true if the game has an item with this id
     */
    static Report check(Collection<String> ids, Predicate<String> installed, Predicate<String> exists) {
        TreeSet<String> stale = new TreeSet<>();
        Map<String, Integer> absent = new TreeMap<>();
        for (String id : ids) {
            if (exists.test(id)) {
                continue;
            }
            int colon = id.indexOf(':');
            String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
            if (installed.test(namespace)) {
                stale.add(id);
            } else {
                absent.merge(namespace, 1, Integer::sum);
            }
        }
        return new Report(new ArrayList<>(stale), absent);
    }
}
