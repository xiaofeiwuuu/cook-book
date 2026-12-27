package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How far what the player carries goes towards a dish: which of a recipe's ingredients are there and which are not.
 * It looks one step back only (the dish's own ingredients, not what those are made of) and does not ask whether the
 * pot is at hand. Pure logic over any kind of key.
 */
final class Larder {

    /** One ingredient of a recipe: any of {@code choices} will do, {@code count} of it. {@code first} is the one to show for it. */
    record Need<K>(K first, Set<K> choices, int count) {
    }

    /** One ingredient as it stands: what to show for it (what the player has, if anything), and whether there is enough. */
    record Line<K>(K show, int count, boolean have) {
    }

    /** The recipe that comes closest: how many of its ingredients are missing, and all of them one by one. */
    record Result<K>(int missing, List<Line<K>> lines) {
        /**
         * True if the dish is within reach: nothing is missing, or no more than {@code most} ingredients are and at least
         * as many are there. Without the second half every dish of one ingredient would be "one short" of an empty pocket.
         */
        boolean nearly(int most) {
            return missing == 0 || (missing <= most && lines.size() - missing >= missing);
        }

        List<K> lacking() {
            List<K> out = new ArrayList<>();
            for (Line<K> line : lines) {
                if (!line.have() && !out.contains(line.show())) {
                    out.add(line.show());
                }
            }
            return out;
        }
    }

    private Larder() {
    }

    /**
     * @param recipes the ways of making the dish
     * @param have    how many of each thing the player carries
     * @return the way with the fewest ingredients missing; null if there is no way at all
     */
    static <K> Result<K> closest(List<List<Need<K>>> recipes, Map<K, Integer> have) {
        Result<K> best = null;
        for (List<Need<K>> recipe : recipes) {
            if (recipe.isEmpty()) {
                continue;
            }
            Result<K> r = check(recipe, have);
            if (best == null || r.missing() < best.missing()) {
                best = r;
            }
        }
        return best;
    }

    /** Two ingredients that want the same thing need two of it: what one takes is gone for the next. */
    private static <K> Result<K> check(List<Need<K>> recipe, Map<K, Integer> have) {
        Map<K, Integer> left = new HashMap<>(have);
        List<Line<K>> lines = new ArrayList<>();
        int missing = 0;
        for (Need<K> need : recipe) {
            K found = null;
            for (Map.Entry<K, Integer> e : left.entrySet()) {
                if (e.getValue() >= need.count() && need.choices().contains(e.getKey())) {
                    found = e.getKey();
                    break;
                }
            }
            if (found != null) {
                left.merge(found, -need.count(), Integer::sum);
                lines.add(new Line<>(found, need.count(), true));
            } else {
                missing++;
                lines.add(new Line<>(need.first(), need.count(), false));
            }
        }
        return new Result<>(missing, lines);
    }
}
