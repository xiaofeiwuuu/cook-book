package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LarderTest {

    private static Larder.Need<String> need(int count, String... choices) {
        return new Larder.Need<>(choices[0], Set.of(choices), count);
    }

    @Test
    void everythingAtHandMeansNothingIsMissing() {
        Larder.Result<String> r = Larder.closest(List.of(List.of(need(1, "wheat"), need(1, "egg"))), Map.of("wheat", 3, "egg", 1));
        assertEquals(0, r.missing());
        assertTrue(r.lacking().isEmpty());
    }

    @Test
    void anyOfTheChoicesWillDoAndTheOneAtHandIsShown() {
        Larder.Result<String> r = Larder.closest(List.of(List.of(need(1, "cod", "salmon"))), Map.of("salmon", 1));
        assertEquals(0, r.missing());
        assertEquals("salmon", r.lines().get(0).show());
    }

    @Test
    void twoIngredientsOfTheSameThingNeedTwoOfIt() {
        List<List<Larder.Need<String>>> recipe = List.of(List.of(need(1, "wheat"), need(1, "wheat"), need(1, "wheat")));
        assertEquals(1, Larder.closest(recipe, Map.of("wheat", 2)).missing());
        assertEquals(0, Larder.closest(recipe, Map.of("wheat", 3)).missing());
    }

    @Test
    void theWayThatComesClosestIsTheOneReported() {
        Larder.Result<String> r = Larder.closest(List.of(
                List.of(need(1, "milk"), need(1, "sugar"), need(1, "egg")),
                List.of(need(1, "milk"), need(1, "honey"))), Map.of("milk", 1));
        assertEquals(1, r.missing());
        assertEquals(List.of("honey"), r.lacking());
    }

    @Test
    void aDishWithNoWayOfMakingItHasNoAnswer() {
        assertNull(Larder.closest(List.of(), Map.of("milk", 1)));
        assertNull(Larder.closest(List.of(List.of()), Map.of("milk", 1)));
    }

    @Test
    void nearlyThereMeansMostOfItIsAtHand() {
        assertTrue(Larder.closest(List.of(List.of(need(1, "a"), need(1, "b"), need(1, "c"))), Map.of("a", 1, "b", 1)).nearly(2));
        assertTrue(Larder.closest(List.of(List.of(need(1, "a"), need(1, "b"), need(1, "c"), need(1, "d"))), Map.of("a", 1, "b", 1)).nearly(2));
        // a steak is one raw beef away from anybody: that is no reason to list it
        assertEquals(false, Larder.closest(List.of(List.of(need(1, "beef"))), Map.of()).nearly(2));
        assertEquals(false, Larder.closest(List.of(List.of(need(1, "a"), need(1, "b"), need(1, "c"))), Map.of("a", 1)).nearly(2));
        assertTrue(Larder.closest(List.of(List.of(need(1, "beef"))), Map.of("beef", 1)).nearly(2));
    }

    @Test
    void tooFewOfAThingIsAsGoodAsNone() {
        assertEquals(1, Larder.closest(List.of(List.of(need(3, "sugar"))), Map.of("sugar", 2)).missing());
    }
}
