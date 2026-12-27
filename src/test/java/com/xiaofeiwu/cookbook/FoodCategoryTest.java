package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FoodCategoryTest {

    private static final Map<String, FoodCategory> NONE = Map.of();

    @Test
    void namesDecideFirst() {
        assertEquals(FoodCategory.SOUP, FoodCategory.classify("minecraft:mushroom_stew", false, false, NONE));
        assertEquals(FoodCategory.SOUP, FoodCategory.classify("minecraft:rabbit_stew", true, false, NONE));
        assertEquals(FoodCategory.BAKED, FoodCategory.classify("minecraft:bread", false, false, NONE));
        assertEquals(FoodCategory.BAKED, FoodCategory.classify("minecraft:pumpkin_pie", false, false, NONE));
        assertEquals(FoodCategory.BAKED, FoodCategory.classify("somemod:beef_burger", true, false, NONE));
        assertEquals(FoodCategory.SWEET, FoodCategory.classify("minecraft:honey_bottle", false, false, NONE));
    }

    @Test
    void drinksStaplesAndLatiaoHaveTheirOwnShelves() {
        assertEquals(FoodCategory.DRINK, FoodCategory.classify("herbalbrews:oolong_tea", false, false, NONE));
        assertEquals(FoodCategory.DRINK, FoodCategory.classify("vinery:red_wine", false, false, NONE));
        assertEquals(FoodCategory.STAPLE, FoodCategory.classify("farmersdelight:mushroom_rice", false, false, NONE));
        assertEquals(FoodCategory.STAPLE, FoodCategory.classify("somemod:fried_noodles", false, false, NONE));
        assertEquals(FoodCategory.LATIAO, FoodCategory.classify("ltc2:superior_kwat_wheat_latiao", false, false, NONE));
        assertEquals(FoodCategory.SEASONING, FoodCategory.classify("somemod:soy_sauce", false, false, NONE));
    }

    @Test
    void fishAndMeatUseTheGamesOwnFlags() {
        assertEquals(FoodCategory.SEAFOOD, FoodCategory.classify("minecraft:cooked_cod", false, true, NONE));
        assertEquals(FoodCategory.MEAT, FoodCategory.classify("minecraft:cooked_beef", true, false, NONE));
        assertEquals(FoodCategory.SEAFOOD, FoodCategory.classify("minecraft:cooked_salmon", true, true, NONE));
    }

    @Test
    void wholeWordsOnlySoHeartyIsNotAHeartAndHamsterIsNotHam() {
        assertEquals(FoodCategory.OTHER, FoodCategory.classify("culturaldelights:hearty_thing", false, false, NONE));
        assertEquals(FoodCategory.PRODUCE, FoodCategory.classify("minecraft:baked_potato", false, false, NONE));
        assertEquals(FoodCategory.OTHER, FoodCategory.classify("somemod:mystery_dish", false, false, NONE));
    }

    @Test
    void anOverrideBeatsEverything() {
        Map<String, FoodCategory> o = Map.of("minecraft:golden_carrot", FoodCategory.OTHER);
        assertEquals(FoodCategory.OTHER, FoodCategory.classify("minecraft:golden_carrot", false, false, o));
        assertEquals(FoodCategory.PRODUCE, FoodCategory.classify("minecraft:golden_carrot", false, false, NONE));
    }

    @Test
    void byNameFindsACategoryOrNull() {
        assertEquals(FoodCategory.MEAT, FoodCategory.byName("meat"));
        assertEquals(FoodCategory.SEAFOOD, FoodCategory.byName("seafood"));
        assertNull(FoodCategory.byName("nonsense"));
    }
}
