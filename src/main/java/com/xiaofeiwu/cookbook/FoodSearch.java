package com.xiaofeiwu.cookbook;

import java.util.Locale;

/** What the search box finds: a food by part of its name, part of its id, or the way its Chinese name sounds. Pure logic. */
final class FoodSearch {

    private FoodSearch() {
    }

    /** What was typed, as the search compares it: no spaces around it, lower case. */
    static String query(String typed) {
        return typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * @param query     from {@link #query}; an empty one finds everything
     * @param nameLower the name the player sees, in lower case
     * @param idLower   the item's id, like {@code minecraft:bread}
     * @param pinyin    the spellings of a Chinese name, or null if it has none
     */
    static boolean matches(String query, String nameLower, String idLower, Pinyin.Keys pinyin) {
        return query.isEmpty() || nameLower.contains(query) || idLower.contains(query) || Pinyin.matches(pinyin, query);
    }
}
