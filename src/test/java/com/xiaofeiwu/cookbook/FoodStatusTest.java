package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FoodStatusTest {

    @Test
    void nothingMeansUnseen() {
        assertEquals(FoodStatus.UNSEEN, FoodStatus.of(0, 0, 0, true));
    }

    @Test
    void craftedOrPickedUpMeansObtained() {
        assertEquals(FoodStatus.OBTAINED, FoodStatus.of(0, 1, 0, true));
        assertEquals(FoodStatus.OBTAINED, FoodStatus.of(0, 0, 5, true));
    }

    @Test
    void usedMeansEaten() {
        assertEquals(FoodStatus.EATEN, FoodStatus.of(1, 0, 0, true));
        assertEquals(FoodStatus.EATEN, FoodStatus.of(3, 2, 2, true));
    }

    @Test
    void aCakeIsNeverEatenBecauseUsingItOnlyPlacesIt() {
        assertEquals(FoodStatus.OBTAINED, FoodStatus.of(4, 1, 0, false));
        assertEquals(FoodStatus.UNSEEN, FoodStatus.of(0, 0, 0, false));
    }
}
