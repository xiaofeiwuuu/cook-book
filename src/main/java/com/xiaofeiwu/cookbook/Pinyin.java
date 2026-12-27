package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Searching Chinese names by what they sound like: "mianbao" and "mb" both find 面包. Pure logic over a table from a character to its
 * readings (tones left out, ü written as v). A character with several readings gives several spellings of the name, a few at most,
 * and the query matches if it is inside any of them, either the whole spelling or the string of first letters.
 */
final class Pinyin {

    /** The ways a name can be spelled: all the letters ("mianbao") and the first letters ("mb"). */
    record Keys(List<String> full, List<String> initials) {
    }

    private static final int MAX_SPELLINGS = 8;
    private static final int READINGS_USED = 2;     // of a character with many readings, the two commonest

    private Pinyin() {
    }

    static Keys keys(String name, Map<Character, String[]> table) {
        List<StringBuilder> full = new ArrayList<>(List.of(new StringBuilder()));
        List<StringBuilder> initials = new ArrayList<>(List.of(new StringBuilder()));
        boolean inWord = false;                       // inside a run of latin letters or digits: only its first letter is an initial
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            String[] readings = table.get(c);
            if (readings != null && readings.length > 0) {
                inWord = false;
                int n = Math.min(readings.length, READINGS_USED);
                if (n == 1 || full.size() * n > MAX_SPELLINGS) {
                    n = 1;
                }
                if (n == 1) {
                    for (int v = 0; v < full.size(); v++) {
                        full.get(v).append(readings[0]);
                        initials.get(v).append(readings[0].charAt(0));
                    }
                } else {
                    List<StringBuilder> f2 = new ArrayList<>(), i2 = new ArrayList<>();
                    for (int v = 0; v < full.size(); v++) {
                        for (int r = 0; r < n; r++) {
                            f2.add(new StringBuilder(full.get(v)).append(readings[r]));
                            i2.add(new StringBuilder(initials.get(v)).append(readings[r].charAt(0)));
                        }
                    }
                    full = f2;
                    initials = i2;
                }
            } else if (Character.isLetterOrDigit(c) && c < 128) {
                char lower = Character.toLowerCase(c);
                for (int v = 0; v < full.size(); v++) {
                    full.get(v).append(lower);
                    if (!inWord) {
                        initials.get(v).append(lower);
                    }
                }
                inWord = true;
            } else {
                inWord = false;                        // a space, a symbol or a character we have no reading for: skipped
            }
        }
        List<String> f = new ArrayList<>(), in = new ArrayList<>();
        for (StringBuilder b : full) {
            f.add(normalize(b.toString()));
        }
        for (StringBuilder b : initials) {
            in.add(normalize(b.toString()));
        }
        return new Keys(f, in);
    }

    /** True if the query is part of one of the spellings. Spaces in the query do not count; u and v are the same letter, so "lu" and "lv" both find 绿. */
    static boolean matches(Keys keys, String query) {
        if (keys == null) {
            return false;
        }
        String q = normalize(query.toLowerCase(Locale.ROOT).replace(" ", "").replace("'", ""));
        if (q.isEmpty()) {
            return false;
        }
        for (String s : keys.full()) {
            if (s.contains(q)) {
                return true;
            }
        }
        for (String s : keys.initials()) {
            if (s.contains(q)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String s) {
        return s.replace('v', 'u').replace('ü', 'u');
    }
}
