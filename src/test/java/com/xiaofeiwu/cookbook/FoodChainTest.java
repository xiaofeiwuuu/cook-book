package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodChainTest {

    private static FoodChain<String> chain(Map<String, List<String>> madeWith, Set<String> foods) {
        return new FoodChain<>(new FoodChain.Graph<>() {
            @Override
            public java.util.Collection<String> madeWith(String ingredient) {
                return madeWith.getOrDefault(ingredient, List.of());
            }

            @Override
            public boolean isFood(String item) {
                return foods.contains(item);
            }
        });
    }

    private final Map<String, List<String>> graph = new HashMap<>(Map.of(
            "wheat", List.of("dough", "bread", "hay_block"),
            "dough", List.of("bread", "cookie"),
            "bread", List.of("sandwich"),
            "hay_block", List.of("wheat"),
            "egg", List.of("cookie")));
    private final Set<String> foods = Set.of("bread", "cookie", "sandwich");

    @Test
    void foodsAreGroupedByHowManyStepsAway() {
        var r = chain(graph, foods).from("wheat", 4, 100);
        assertEquals(List.of("bread"), r.foods().get(0));            // wheat is in the bread recipe directly
        assertEquals(List.of("cookie", "sandwich"), r.foods().get(1).stream().sorted().toList());   // through dough, and through bread
    }

    @Test
    void aFoodIsListedOnceAtItsNearestLevel() {
        // bread is both a direct and an indirect result: it counts at level 1 only
        var r = chain(graph, foods).from("wheat", 4, 100);
        long breads = r.foods().stream().flatMap(List::stream).filter("bread"::equals).count();
        assertEquals(1, breads);
    }

    @Test
    void stagesAreTheNonFoodThingsThatLeadToFood() {
        var r = chain(graph, foods).from("wheat", 4, 100);
        assertEquals(List.of("dough"), r.stages());                 // hay block leads back to wheat and nowhere else
    }

    @Test
    void aLoopDoesNotRunForever() {
        var r = chain(graph, foods).from("hay_block", 6, 100);
        assertTrue(r.total() > 0);
    }

    @Test
    void theStartIsNeverItsOwnResult() {
        var r = chain(graph, foods).from("wheat", 4, 100);
        assertFalse(r.foods().stream().flatMap(List::stream).anyMatch("wheat"::equals));
    }

    @Test
    void theNumberOfLevelsIsLimited() {
        var r = chain(graph, foods).from("wheat", 1, 100);
        assertEquals(1, r.foods().size());
        assertEquals(List.of("bread"), r.foods().get(0));
    }

    @Test
    void anIngredientThatMakesNothingGivesAnEmptyResult() {
        var r = chain(graph, foods).from("sandwich", 4, 100);
        assertEquals(0, r.total());
        assertTrue(r.stages().isEmpty());
    }

    @Test
    void theCapStopsTheSearchAndSaysSo() {
        Map<String, List<String>> big = new HashMap<>();
        java.util.ArrayList<String> many = new java.util.ArrayList<>();
        java.util.HashSet<String> all = new java.util.HashSet<>();
        for (int i = 0; i < 50; i++) {
            many.add("f" + i);
            all.add("f" + i);
        }
        big.put("x", many);
        var r = chain(big, all).from("x", 4, 10);
        assertTrue(r.cut());
    }
}
