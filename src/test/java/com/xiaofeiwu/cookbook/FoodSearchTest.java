package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FoodSearchTest {

    private static final Pinyin.Keys BREAD = Pinyin.keys("面包", Map.of('面', new String[]{"mian"}, '包', new String[]{"bao"}));

    @Test
    void whatIsTypedIsTrimmedAndLowered() {
        assertEquals("bread", FoodSearch.query("  Bread "));
        assertEquals("", FoodSearch.query(null));
    }

    @Test
    void anEmptyQueryFindsEverything() {
        assertTrue(FoodSearch.matches("", "面包", "minecraft:bread", null));
    }

    @Test
    void findsByNameByIdAndBySound() {
        assertTrue(FoodSearch.matches("包", "面包", "minecraft:bread", BREAD));
        assertTrue(FoodSearch.matches("bread", "面包", "minecraft:bread", BREAD));
        assertTrue(FoodSearch.matches("mianbao", "面包", "minecraft:bread", BREAD));
        assertTrue(FoodSearch.matches("mb", "面包", "minecraft:bread", BREAD));
    }

    @Test
    void doesNotFindWhatIsNotThere() {
        assertFalse(FoodSearch.matches("cake", "面包", "minecraft:bread", BREAD));
        assertFalse(FoodSearch.matches("mb", "bread", "minecraft:bread", null));
    }
}
