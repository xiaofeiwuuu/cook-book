package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodSetsTest {

    private static final Map<String, List<String>> AT = Map.of(
            "stew", List.of("pot"), "soup", List.of("pot"), "broth", List.of("pot", "fire"),
            "toast", List.of("fire"), "steak", List.of("fire"), "jam", List.of("jar"));

    @Test
    void aFoodCountsInEverySetItBelongsTo() {
        List<FoodSets.FoodSet> sets = FoodSets.of("station", AT.keySet(), AT::get, Set.of("broth")::contains, 1);
        FoodSets.FoodSet pot = sets.stream().filter(s -> s.key().equals("pot")).findFirst().orElseThrow();
        FoodSets.FoodSet fire = sets.stream().filter(s -> s.key().equals("fire")).findFirst().orElseThrow();
        assertEquals(3, pot.total());
        assertEquals(1, pot.eaten());
        assertEquals(3, fire.total());
        assertEquals(1, fire.eaten());
    }

    @Test
    void smallSetsAreLeftOut() {
        List<FoodSets.FoodSet> sets = FoodSets.of("station", AT.keySet(), AT::get, k -> false, 2);
        assertTrue(sets.stream().noneMatch(s -> s.key().equals("jar")));
        assertEquals(2, sets.size());
    }

    @Test
    void theOneFurthestAlongComesFirst() {
        List<FoodSets.FoodSet> sets = FoodSets.of("station", AT.keySet(), AT::get, Set.of("jam")::contains, 1);
        assertEquals("jar", sets.get(0).key());
        assertTrue(sets.get(0).complete());
        assertEquals("set/station/jar", sets.get(0).id());
        assertFalse(sets.get(1).complete());
        assertEquals(1, FoodSets.completed(sets));
    }
}
