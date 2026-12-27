package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out what a thing is made of, all the way down: "to make 1 pumpkin pie you need 1 pumpkin, 1 sugar cane and 1 egg".
 * Pure logic over any kind of key, so it can be tested without the game.
 *
 * <p>Wherever there is a choice, whether between two ways of making something or between the items that will do for an
 * ingredient (any fish, any pasta), it takes the one that is easiest to get: fewest raw materials whose source is not
 * known, then fewest raw materials altogether. A recipe that turns a thing into something it can itself be made from (a
 * block of wheat back into wheat) is skipped, and so is anything that would go round in a circle.
 */
final class RawExpander<K> {

    /** One way of making something: it gives {@code outputCount} of the thing and uses these slots; each slot lists the items that will do. */
    record Option<K>(int outputCount, List<List<K>> slots) {
    }

    interface Graph<K> {
        /** The ways of making this. Empty if it is a raw material. */
        List<Option<K>> options(K key);

        /** True if it is known where this raw material comes from, so that getting it is no puzzle. */
        boolean known(K key);
    }

    private static final int MAX_DEPTH = 12;
    private static final int MAX_ALTERNATIVES = 12;

    /** How hard something is to get: raw materials with no known source, then all raw materials. Lower is easier. */
    private record Cost(int unknown, int total) {
        Cost plus(Cost o) {
            return new Cost(unknown + o.unknown, total + o.total);
        }

        boolean cheaperThan(Cost o) {
            return unknown != o.unknown ? unknown < o.unknown : total < o.total;
        }
    }

    /** The best way found of making one of something: the way, the item chosen for each slot, and what it costs. Option null for a raw material. */
    private record Plan<K>(Option<K> option, List<K> chosen, Cost cost) {
    }

    private final Graph<K> graph;
    private final Map<K, Plan<K>> plans = new HashMap<>();

    RawExpander(Graph<K> graph) {
        this.graph = graph;
    }

    /** The raw materials needed for {@code amount} of {@code target}, in the order they were found. */
    Map<K, Integer> expand(K target, int amount) {
        Map<K, Integer> raw = new LinkedHashMap<>();
        walk(target, Math.max(1, amount), new HashSet<>(), 0, raw, null);
        return raw;
    }

    /** How many things have to be made to get {@code target}, itself among them; 0 if it is a raw material. */
    int steps(K target) {
        Set<K> made = new HashSet<>();
        walk(target, 1, new HashSet<>(), 0, new LinkedHashMap<>(), made);
        return made.size();
    }

    private void walk(K key, int amount, Set<K> path, int depth, Map<K, Integer> raw, Set<K> made) {
        Plan<K> plan = depth >= MAX_DEPTH || path.contains(key) ? null : plan(key, path, depth);
        if (plan == null || plan.option() == null) {
            raw.merge(key, amount, Integer::sum);
            return;
        }
        if (made != null) {
            made.add(key);
        }
        int crafts = (amount + plan.option().outputCount() - 1) / plan.option().outputCount();
        Map<K, Integer> needed = new LinkedHashMap<>();
        for (K ingredient : plan.chosen()) {
            needed.merge(ingredient, crafts, Integer::sum);
        }
        path.add(key);
        for (Map.Entry<K, Integer> e : needed.entrySet()) {
            walk(e.getKey(), e.getValue(), path, depth + 1, raw, made);
        }
        path.remove(key);
    }

    /** The cheapest way of making one {@code key}; remembered, so the same thing is not worked out twice. */
    private Plan<K> plan(K key, Set<K> path, int depth) {
        Plan<K> known = plans.get(key);
        if (known != null) {
            return known;
        }
        Plan<K> best = null;
        path.add(key);
        for (Option<K> option : candidates(key)) {
            List<K> chosen = new ArrayList<>();
            Cost total = new Cost(0, 0);
            for (List<K> slot : option.slots()) {
                K pick = null;
                Cost pickCost = null;
                for (K alternative : slot.subList(0, Math.min(MAX_ALTERNATIVES, slot.size()))) {
                    Cost c = costOf(alternative, path, depth + 1);
                    if (pickCost == null || c.cheaperThan(pickCost)) {
                        pick = alternative;
                        pickCost = c;
                    }
                }
                chosen.add(pick);
                total = total.plus(pickCost);
            }
            if (best == null || total.cheaperThan(best.cost())) {
                best = new Plan<>(option, chosen, total);
            }
        }
        path.remove(key);
        if (best == null) {
            best = new Plan<>(null, List.of(), leafCost(key));
        }
        plans.put(key, best);
        return best;
    }

    private Cost costOf(K key, Set<K> path, int depth) {
        if (depth >= MAX_DEPTH || path.contains(key)) {
            return leafCost(key);
        }
        return plan(key, path, depth).cost();
    }

    private Cost leafCost(K key) {
        return new Cost(graph.known(key) ? 0 : 1, 1);
    }

    /** The ways of making {@code key} worth considering: not empty, and not just undoing another recipe (nine wheat from a hay bale is fine, a hay bale from wheat is not the other way round). */
    private List<Option<K>> candidates(K key) {
        List<Option<K>> out = new ArrayList<>();
        List<Option<K>> together = new ArrayList<>();
        for (Option<K> option : graph.options(key)) {
            if (option.outputCount() <= 0 || option.slots().isEmpty() || option.slots().stream().anyMatch(List::isEmpty)) {
                continue;
            }
            if (!undoes(key, option)) {
                out.add(option);
            } else if (option.outputCount() <= option.slots().size()) {
                together.add(option);
            }
        }
        return out.isEmpty() ? together : out;
    }

    /** True if one of the ingredients can itself be made from {@code key}: wheat from hay bales, hay bales from wheat. */
    private boolean undoes(K key, Option<K> option) {
        for (List<K> slot : option.slots()) {
            for (K ingredient : slot) {
                if (ingredient.equals(key)) {
                    return true;
                }
            }
            if (slot.size() == 1) {   // a slot that could be anything is not a conversion
                for (Option<K> o : graph.options(slot.get(0))) {
                    for (List<K> back : o.slots()) {
                        if (back.contains(key)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
