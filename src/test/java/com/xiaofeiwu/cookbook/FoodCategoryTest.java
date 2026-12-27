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

    @Test
    void aChineseNameGoesByItsLastWord() {
        assertEquals(FoodCategory.SOUP, FoodCategory.byChineseName("鱼汤"));
        assertEquals(FoodCategory.STAPLE, FoodCategory.byChineseName("牛肉面"));
        assertEquals(FoodCategory.BAKED, FoodCategory.byChineseName("苹果派"));
        assertEquals(FoodCategory.SEAFOOD, FoodCategory.byChineseName("烤鳕鱼片"));
        assertEquals(FoodCategory.SEASONING, FoodCategory.byChineseName("草莓果酱"));
    }

    @Test
    void theLongerWordWinsWhereTwoEndTogether() {
        assertEquals(FoodCategory.DRINK, FoodCategory.byChineseName("牛奶"));
        assertEquals(FoodCategory.SWEET, FoodCategory.byChineseName("红豆羊羹"));
    }

    @Test
    void aStewIsAStewWhateverGoesIntoIt() {
        assertEquals(FoodCategory.SOUP, FoodCategory.byChineseName("土豆炖牛肉"));
        assertEquals(FoodCategory.STAPLE, FoodCategory.byChineseName("鱼汤面"));
    }

    @Test
    void aNameWithoutAnyOfTheWordsFallsBackOnTheId() {
        assertEquals(null, FoodCategory.byChineseName("Slop Bowl"));
        assertEquals(FoodCategory.SOUP, FoodCategory.classify("mod:mystery_stew", "Slop Bowl", false, false, false, java.util.Map.of()));
        assertEquals(FoodCategory.DRINK, FoodCategory.classify("mod:mystery", "Mystery", false, false, true, java.util.Map.of()));
    }

    @Test
    void whatIsSortedByHandStaysWhereItWasPut() {
        assertEquals(FoodCategory.SWEET, FoodCategory.classify("mod:fish_candy", "鱼汤", false, false, false, java.util.Map.of("mod:fish_candy", FoodCategory.SWEET)));
    }

    @Test
    void aFoodThatCallsItselfRawLooksRaw() {
        assertEquals(true, FoodCategory.looksRaw("Raw Ground Rabbit", "butchercraft:ground_rabbit"));
        assertEquals(true, FoodCategory.looksRaw("\u751f\u788e\u725b\u8089", "butchercraft:ground_beef"));
        assertEquals(true, FoodCategory.looksRaw("Patty", "mod:raw_patty"));
        assertEquals(false, FoodCategory.looksRaw("Strawberry Cake", "mod:strawberry_cake"));
        assertEquals(false, FoodCategory.looksRaw("\u70e4\u725b\u6392", "mod:drawn_butter"));
    }
}
