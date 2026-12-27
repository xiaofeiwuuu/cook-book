package com.xiaofeiwu.cookbook;

/** How far the player has got with a food, worked out from the statistics the game already keeps. */
enum FoodStatus {
    /** Never had one: not crafted, not picked up, not used. */
    UNSEEN,
    /** Had one, but never ate it. */
    OBTAINED,
    /** Used (eaten) at least once. */
    EATEN;

    /**
     * @param used     times the item was used (for food, eaten)
     * @param crafted  times it came out of a crafting grid, furnace or the like
     * @param pickedUp how many were picked up off the ground
     * @param eatable  false for foods that are eaten as a block (cake): using one only places it, so it never counts as eaten
     */
    static FoodStatus of(int used, int crafted, int pickedUp, boolean eatable) {
        if (eatable && used > 0) {
            return EATEN;
        }
        return used > 0 || crafted > 0 || pickedUp > 0 ? OBTAINED : UNSEEN;
    }

    /** This, or {@code other} if that is further along. */
    FoodStatus atLeast(FoodStatus other) {
        return other.ordinal() > ordinal() ? other : this;
    }
}
