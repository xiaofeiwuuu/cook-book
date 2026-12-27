package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SameNameTest {

    private static final List<String> TEAS = List.of("a:green_tea", "a:long_green_tea", "b:bread", "c:green_tea");
    private static final Map<String, List<String>> GROUPS = SameName.groups(TEAS, id -> id.contains("tea") ? "Green Tea" : "Bread");

    @Test
    void foodsOfOneNameAreOneGroup() {
        assertEquals(List.of("a:green_tea", "a:long_green_tea", "c:green_tea"), GROUPS.get("a:long_green_tea"));
        assertEquals(List.of("b:bread"), GROUPS.get("b:bread"));
    }

    @Test
    void theListHasOnePlaceForEachName() {
        assertEquals(List.of("a:green_tea", "b:bread"), SameName.representatives(TEAS, GROUPS, k -> true, k -> true));
    }

    @Test
    void theOneThatCanBeMadeStandsForItsName() {
        assertEquals(List.of("c:green_tea"), SameName.representatives(TEAS, GROUPS, k -> k.startsWith("c:"), k -> k.startsWith("c:")));
    }

    @Test
    void aNameCountsAsEatenWhenAnyOfItsFoodsWas() {
        assertEquals(FoodStatus.EATEN, SameName.best(GROUPS.get("a:green_tea"), k -> k.equals("c:green_tea") ? FoodStatus.EATEN : FoodStatus.UNSEEN));
        assertEquals(FoodStatus.OBTAINED, SameName.best(GROUPS.get("a:green_tea"), k -> k.equals("a:green_tea") ? FoodStatus.OBTAINED : FoodStatus.UNSEEN));
        assertEquals(FoodStatus.UNSEEN, SameName.best(GROUPS.get("b:bread"), k -> FoodStatus.UNSEEN));
    }
}
