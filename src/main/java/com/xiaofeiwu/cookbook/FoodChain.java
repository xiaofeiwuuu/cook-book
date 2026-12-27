package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything that can be made from one ingredient, step by step: wheat gives dough and flour, those give bread, bread gives
 * sandwiches. Level 1 is what uses the ingredient directly, level 2 what uses those, and so on. Things that are not food are
 * passed through (a dough is not eaten, but the bread made of it is) and listed apart as the stages in between. Pure logic over
 * any kind of key.
 */
final class FoodChain<K> {

    interface Graph<K> {
        /** What can be made with this: the results of the recipes that use it. */
        Collection<K> madeWith(K ingredient);

        boolean isFood(K item);
    }

    /** {@code foods.get(0)} is level 1, and so on; {@code stages} are the non-food things on the way that lead to some food. */
    record Result<K>(List<List<K>> foods, List<K> stages, boolean cut) {
        int total() {
            int n = 0;
            for (List<K> level : foods) {
                n += level.size();
            }
            return n;
        }
    }

    private final Graph<K> graph;

    FoodChain(Graph<K> graph) {
        this.graph = graph;
    }

    /** @param maxLevel how many steps to follow; @param cap stop after about this many foods, and say so in {@code cut} */
    Result<K> from(K start, int maxLevel, int cap) {
        Set<K> seen = new HashSet<>();
        seen.add(start);
        List<K> frontier = List.of(start);
        List<List<K>> foods = new ArrayList<>();
        Map<K, List<K>> children = new HashMap<>();
        List<K> firstSteps = new ArrayList<>();
        int found = 0;
        boolean cut = false;
        for (int level = 1; level <= maxLevel && !frontier.isEmpty() && !cut; level++) {
            Set<K> next = new LinkedHashSet<>();
            List<K> levelFoods = new ArrayList<>();
            for (K from : frontier) {
                for (K result : graph.madeWith(from)) {
                    children.computeIfAbsent(from, k -> new ArrayList<>()).add(result);
                    if (seen.add(result)) {
                        next.add(result);
                        if (graph.isFood(result)) {
                            levelFoods.add(result);
                            found++;
                        }
                        if (level <= 2 && !graph.isFood(result)) {
                            firstSteps.add(result);
                        }
                    }
                }
                if (found >= cap) {
                    cut = true;
                    break;
                }
            }
            foods.add(levelFoods);
            frontier = new ArrayList<>(next);
        }
        while (!foods.isEmpty() && foods.get(foods.size() - 1).isEmpty()) {
            foods.remove(foods.size() - 1);
        }
        Map<K, Boolean> leads = new HashMap<>();
        List<K> stages = new ArrayList<>();
        for (K s : firstSteps) {
            Set<K> path = new HashSet<>();
            path.add(start);                       // a way that only leads back to where we began is not a way forward
            if (leadsToFood(s, children, leads, path)) {
                stages.add(s);
            }
        }
        return new Result<>(foods, stages, cut);
    }

    private boolean leadsToFood(K item, Map<K, List<K>> children, Map<K, Boolean> memo, Set<K> path) {
        Boolean known = memo.get(item);
        if (known != null) {
            return known;
        }
        if (!path.add(item)) {
            return false;                          // back where we were: a loop leads nowhere new
        }
        boolean yes = false;
        for (K child : children.getOrDefault(item, List.of())) {
            if (graph.isFood(child) || leadsToFood(child, children, memo, path)) {
                yes = true;
                break;
            }
        }
        path.remove(item);
        memo.put(item, yes);
        return yes;
    }
}
