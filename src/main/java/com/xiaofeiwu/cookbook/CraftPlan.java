package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * How to lay a crafting recipe out on a crafting grid from what is in the inventory: which cell of the recipe goes on
 * which cell of the grid, and which stack of the inventory each is taken from. The recipe is always written on a grid
 * three wide and three high, row by row. Pure logic, no game classes.
 */
final class CraftPlan {

    /** One item to carry: from this stack of the inventory to this cell of the grid, both counted from 0. */
    record Move(int from, int to) {
    }

    private static final int WIDE = 3;

    private CraftPlan() {
    }

    /**
     * Where each cell of the recipe goes on a square grid of {@code size} cells a side.
     *
     * @param filled  the nine cells of the recipe, true where something lies
     * @param ordered true for a recipe with a shape, which keeps it; false for one whose ingredients go anywhere
     * @return for each of the nine cells the cell of the grid, -1 for an empty one; null if the recipe does not fit
     */
    static int[] targets(boolean[] filled, boolean ordered, int size) {
        int[] out = new int[filled.length];
        int next = 0;
        for (int i = 0; i < filled.length; i++) {
            out[i] = -1;
            if (!filled[i]) {
                continue;
            }
            if (ordered) {
                int row = i / WIDE, col = i % WIDE;
                if (row >= size || col >= size) {
                    return null;
                }
                out[i] = row * size + col;
            } else {
                if (next >= size * size) {
                    return null;
                }
                out[i] = next++;
            }
        }
        return out;
    }

    /** True if the recipe can be made on the two by two grid every player carries. */
    static boolean fitsSmall(boolean[] filled, boolean ordered) {
        return targets(filled, ordered, 2) != null;
    }

    /**
     * Takes one item for every cell from the stacks of the inventory.
     *
     * @param targets what {@link #targets} gave
     * @param stock   how many items each stack of the inventory holds
     * @param fits    whether a stack of the inventory will do for a cell of the recipe
     * @return the moves, or null if the inventory does not hold everything
     */
    static List<Move> moves(int[] targets, int[] stock, BiPredicate<Integer, Integer> fits) {
        int[] left = stock.clone();
        List<Move> out = new ArrayList<>();
        for (int cell = 0; cell < targets.length; cell++) {
            if (targets[cell] < 0) {
                continue;
            }
            int from = -1;
            for (int s = 0; s < left.length && from < 0; s++) {
                if (left[s] > 0 && fits.test(cell, s)) {
                    from = s;
                }
            }
            if (from < 0) {
                return null;
            }
            left[from]--;
            out.add(new Move(from, targets[cell]));
        }
        return out;
    }
}
