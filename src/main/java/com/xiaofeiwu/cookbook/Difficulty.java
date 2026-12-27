package com.xiaofeiwu.cookbook;

/**
 * How much trouble a dish is, in one to five stars: how many things have to be made on the way, how many kinds of raw
 * material go into it, and how many of those are hard to come by. Pure logic.
 */
final class Difficulty {

    static final int MAX_STARS = 5;

    /**
     * @param steps how many things are made on the way, the dish itself among them
     * @param raws  how many kinds of raw material it takes in the end
     * @param rare  how many of those are not simply found, grown or dropped: bought, looted, or of unknown origin
     */
    record Rating(int steps, int raws, int rare) {
        /** Half a point for each raw material, one for each step, two for each rare thing. */
        int score() {
            return steps * 2 + raws + rare * 4;
        }

        int stars() {
            int s = score();
            return s <= 5 ? 1 : s <= 10 ? 2 : s <= 16 ? 3 : s <= 24 ? 4 : 5;
        }
    }

    private Difficulty() {
    }

    /** Five signs, as many of them full as there are stars. */
    static String text(int stars) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < MAX_STARS; i++) {
            b.append(i < stars ? '\u2605' : '\u2606');
        }
        return b.toString();
    }
}
