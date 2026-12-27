package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RawExpanderTest {

    /** One way of making something where every slot has exactly one item that will do. */
    private static RawExpander.Option<String> opt(int out, String... ingredients) {
        return new RawExpander.Option<>(out, java.util.Arrays.stream(ingredients).map(i -> List.of(i)).toList());
    }

    /** A way where each slot is a list of alternatives. */
    @SafeVarargs
    private static RawExpander.Option<String> optAlt(int out, List<String>... slots) {
        return new RawExpander.Option<>(out, List.of(slots));
    }

    private static Map<String, Integer> expand(Map<String, List<RawExpander.Option<String>>> recipes, Set<String> known, String target, int amount) {
        return new RawExpander<String>(new RawExpander.Graph<>() {
            @Override
            public List<RawExpander.Option<String>> options(String key) {
                return recipes.getOrDefault(key, List.of());
            }

            @Override
            public boolean known(String key) {
                return known.contains(key);
            }
        }).expand(target, amount);
    }

    private static Map<String, Integer> expand(Map<String, List<RawExpander.Option<String>>> recipes, String target, int amount) {
        return expand(recipes, new HashSet<>(), target, amount);
    }

    @Test
    void aRawMaterialIsItsOwnAnswer() {
        assertEquals(Map.of("wheat", 3), expand(new HashMap<>(), "wheat", 3));
    }

    @Test
    void breadIsThreeWheat() {
        var r = Map.of("bread", List.of(opt(1, "wheat", "wheat", "wheat")));
        assertEquals(Map.of("wheat", 3), expand(r, "bread", 1));
    }

    @Test
    void aChainIsFollowedAllTheWayDown() {
        var r = Map.of(
                "pie", List.of(opt(1, "pumpkin", "sugar", "egg")),
                "sugar", List.of(opt(1, "cane")));
        assertEquals(Map.of("pumpkin", 1, "cane", 1, "egg", 1), expand(r, "pie", 1));
    }

    @Test
    void amountsRoundUpToWholeCrafts() {
        var r = Map.of("cookie", List.of(opt(2, "wheat", "cocoa", "wheat")));
        assertEquals(Map.of("wheat", 4, "cocoa", 2), expand(r, "cookie", 3));
    }

    @Test
    void sameIngredientInTwoPlacesIsAddedUp() {
        var r = Map.of(
                "stew", List.of(opt(1, "bowl", "carrot", "potato")),
                "bowl", List.of(opt(4, "plank", "plank", "plank")));
        assertEquals(Map.of("plank", 3, "carrot", 1, "potato", 1), expand(r, "stew", 1));
    }

    @Test
    void aRecipeThatJustUndoesAnotherIsSkipped() {
        var r = Map.of(
                "wheat", List.of(opt(9, "hay")),
                "hay", List.of(opt(1, "wheat", "wheat", "wheat", "wheat", "wheat", "wheat", "wheat", "wheat", "wheat")),
                "bread", List.of(opt(1, "wheat", "wheat", "wheat")));
        assertEquals(Map.of("wheat", 3), expand(r, "bread", 1));
        assertEquals(Map.of("wheat", 9), expand(r, "hay", 1));
    }

    @Test
    void aCircleOfThreeStillEnds() {
        var r = Map.of(
                "a", List.of(opt(1, "b")),
                "b", List.of(opt(1, "c")),
                "c", List.of(opt(1, "a")));
        assertEquals(Map.of("a", 1), expand(r, "a", 1));
    }

    @Test
    void aRecipeWithNoIngredientsMeansRaw() {
        var r = Map.of("magic", List.of(opt(1)));
        assertEquals(Map.of("magic", 1), expand(r, "magic", 1));
    }

    // ---- choices: the point of the rewrite

    @Test
    void ofTwoWaysItTakesTheOneWithKnownSources() {
        // sugar can be made from cane (a place is known) or from sediment (nobody knows where that is): cane
        var r = Map.of(
                "pie", List.of(opt(1, "sugar")),
                "sugar", List.of(opt(1, "sediment"), opt(1, "cane")));
        assertEquals(Map.of("cane", 1), expand(r, Set.of("cane"), "pie", 1));
    }

    @Test
    void ofTwoWaysWithTheSameKnowledgeItTakesTheShorterOne() {
        var r = Map.of(
                "x", List.of(opt(1, "a", "b", "c"), opt(1, "d")));
        assertEquals(Map.of("d", 1), expand(r, Set.of("a", "b", "c", "d"), "x", 1));
    }

    @Test
    void ofSeveralItemsThatWillDoItTakesTheEasiestToGet() {
        // "any pasta": the first one in the list is a made dish whose parts are a mystery, the second is plain wheat
        var r = Map.of(
                "dish", List.of(optAlt(1, List.of("ghasta", "pasta"))),
                "ghasta", List.of(opt(1, "ghast_tear")),
                "pasta", List.of(opt(1, "wheat")));
        assertEquals(Map.of("wheat", 1), expand(r, Set.of("wheat"), "dish", 1));
    }

    @Test
    void anItemThatCanBeFoundBeatsOneThatMustBeMade() {
        // any fish: a bucket of salmon (not known where from) or a raw salmon (found by fishing)
        var r = Map.of("soup", List.of(optAlt(1, List.of("salmon_bucket", "salmon"))));
        assertEquals(Map.of("salmon", 1), expand(r, Set.of("salmon"), "soup", 1));
    }

    @Test
    void whenNothingIsKnownTheFirstAlternativeStaysTheDefault() {
        var r = Map.of("soup", List.of(optAlt(1, List.of("a", "b"))));
        assertEquals(Map.of("a", 1), expand(r, "soup", 1));
    }
}
