package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StationsTest {

    private static Stations<String> of(Map<String, List<String>> madeAt, String... foods) {
        return new Stations<>(List.of(foods), f -> madeAt.get(f));
    }

    @Test
    void theBusiestCookwareComesFirst() {
        Stations<String> s = of(Map.of("bread", List.of("table"), "soup", List.of("pot"), "stew", List.of("pot"), "steak", List.of("furnace", "pot")),
                "bread", "soup", "stew", "steak");
        assertEquals(List.of("pot", "table", "furnace"), s.names());
        assertEquals(3, s.count("pot"));
        assertEquals(1, s.count("table"));
    }

    @Test
    void aFoodMadeNowhereIsKeptUnderNoneAndNoneIsLast() {
        // "apple" has no list at all, "berry" an empty one; "pie" is alone at its cookware and still comes before "none"
        Stations<String> s = of(Map.of("berry", List.of(), "pie", List.of("table")), "apple", "berry", "pie");
        assertEquals(List.of("table", Stations.NONE), s.names());
        assertEquals(2, s.count(Stations.NONE));
        assertTrue(s.makes(Stations.NONE, "apple"));
        assertFalse(s.makes("table", "apple"));
    }

    @Test
    void aFoodMadeInTwoPlacesIsFoundAtBoth() {
        Stations<String> s = of(Map.of("steak", List.of("furnace", "smoker")), "steak");
        assertTrue(s.makes("furnace", "steak"));
        assertTrue(s.makes("smoker", "steak"));
        assertFalse(s.makes(Stations.NONE, "steak"));
    }

    @Test
    void theSameCookwareNamedTwiceCountsOnce() {
        // two recipe types of one pot have the same name on screen
        Stations<String> s = of(Map.of("tea", List.of("keg", "keg")), "tea");
        assertEquals(1, s.count("keg"));
    }

    @Test
    void whatIsNotInTheBookIsMadeNowhere() {
        Stations<String> s = of(Map.of("bread", List.of("table")), "bread");
        assertFalse(s.makes("table", "sword"));
        assertEquals(0, s.count("anvil"));
    }
}
