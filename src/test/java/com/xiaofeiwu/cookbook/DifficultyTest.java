package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DifficultyTest {

    @Test
    void breadIsEasyAndABanquetIsNot() {
        assertEquals(1, new Difficulty.Rating(1, 1, 0).stars());
        assertEquals(2, new Difficulty.Rating(2, 4, 0).stars());
        assertEquals(5, new Difficulty.Rating(8, 12, 1).stars());
    }

    @Test
    void aRareIngredientWeighsMoreThanAStep() {
        assertTrue(new Difficulty.Rating(1, 1, 1).score() > new Difficulty.Rating(2, 1, 0).score());
    }

    @Test
    void theStarsAreWrittenOutOfFive() {
        assertEquals("\u2605\u2605\u2606\u2606\u2606", Difficulty.text(2));
    }
}
