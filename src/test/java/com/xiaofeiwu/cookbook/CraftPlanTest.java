package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftPlanTest {

    private static boolean[] cells(String rows) {
        boolean[] out = new boolean[9];
        String flat = rows.replace("/", "");
        for (int i = 0; i < 9; i++) {
            out[i] = flat.charAt(i) == '#';
        }
        return out;
    }

    @Test
    void aShapedRecipeKeepsItsShapeOnEitherGrid() {
        boolean[] bread = cells("###/.../...");
        assertArrayEquals(new int[]{0, 1, 2, -1, -1, -1, -1, -1, -1}, CraftPlan.targets(bread, true, 3));
        assertNull(CraftPlan.targets(bread, true, 2), "three in a row do not fit two wide");
        boolean[] square = cells("##./##./...");
        assertArrayEquals(new int[]{0, 1, -1, 2, 3, -1, -1, -1, -1}, CraftPlan.targets(square, true, 2));
        assertArrayEquals(new int[]{0, 1, -1, 3, 4, -1, -1, -1, -1}, CraftPlan.targets(square, true, 3));
    }

    @Test
    void aShapelessRecipeFillsTheGridFromTheStart() {
        boolean[] four = cells("###/#../...");
        assertArrayEquals(new int[]{0, 1, 2, 3, -1, -1, -1, -1, -1}, CraftPlan.targets(four, false, 2));
        assertTrue(CraftPlan.fitsSmall(four, false));
        assertFalse(CraftPlan.fitsSmall(four, true));
        assertFalse(CraftPlan.fitsSmall(cells("###/##./..."), false), "five things do not fit four cells");
    }

    @Test
    void everyCellTakesOneItemAndAStackCanRunOut() {
        // cookie: wheat, cocoa, wheat; the inventory holds one stack of two wheat and one of one cocoa
        int[] targets = CraftPlan.targets(cells("###/.../..."), true, 3);
        String[] need = {"wheat", "cocoa", "wheat"};
        String[] have = {"cocoa", "wheat"};
        List<CraftPlan.Move> moves = CraftPlan.moves(targets, new int[]{1, 2}, (cell, stack) -> need[cell].equals(have[stack]));
        assertEquals(List.of(new CraftPlan.Move(1, 0), new CraftPlan.Move(0, 1), new CraftPlan.Move(1, 2)), moves);
        assertNull(CraftPlan.moves(targets, new int[]{1, 1}, (cell, stack) -> need[cell].equals(have[stack])), "one wheat is one too few");
    }

    @Test
    void asSecondStackIsUsedWhenTheFirstIsEmpty() {
        int[] targets = CraftPlan.targets(cells("##./.../..."), true, 2);
        List<CraftPlan.Move> moves = CraftPlan.moves(targets, new int[]{1, 5}, (cell, stack) -> true);
        assertEquals(List.of(new CraftPlan.Move(0, 0), new CraftPlan.Move(1, 1)), moves);
    }
}
