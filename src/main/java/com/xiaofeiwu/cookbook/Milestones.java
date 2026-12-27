package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.List;

/**
 * The goals in the book: eat so many of the foods, or have made or picked up so many. Pure logic. The last goal of each
 * kind is "all of them", so the list fits a pack with sixty foods and one with six hundred alike.
 */
final class Milestones {

    enum Track {EATEN, OBTAINED}

    /** {@code count} is how many are needed; {@code all} means every listed food (then {@code count} is not used). */
    record Milestone(String id, Track track, int count, boolean all) {

        /** How many foods this goal needs when the book lists {@code total} of them. */
        int target(int total) {
            return all ? total : count;
        }
    }

    private static final int[] EATEN_STEPS = {1, 5, 10, 25, 50, 100, 250, 500, 1000, 2000, 3000};
    private static final int[] OBTAINED_STEPS = {10, 50, 200, 1000};

    private Milestones() {
    }

    /** Every goal that makes sense when the book lists {@code total} foods: a step as big as the whole book is the "all" goal instead. */
    static List<Milestone> list(int total) {
        List<Milestone> out = new ArrayList<>();
        if (total <= 0) {
            return out;
        }
        for (int n : EATEN_STEPS) {
            if (n < total) {
                out.add(new Milestone("eaten_" + n, Track.EATEN, n, false));
            }
        }
        out.add(new Milestone("eaten_all", Track.EATEN, 0, true));
        for (int n : OBTAINED_STEPS) {
            if (n < total) {
                out.add(new Milestone("obtained_" + n, Track.OBTAINED, n, false));
            }
        }
        out.add(new Milestone("obtained_all", Track.OBTAINED, 0, true));
        return out;
    }

    static int progress(Milestone m, int eaten, int obtained) {
        return m.track() == Track.EATEN ? eaten : obtained;
    }

    static boolean reached(Milestone m, int eaten, int obtained, int total) {
        return total > 0 && progress(m, eaten, obtained) >= m.target(total);
    }

    /** The goals reached so far. */
    static List<Milestone> reachedBy(int eaten, int obtained, int total) {
        List<Milestone> out = new ArrayList<>();
        for (Milestone m : list(total)) {
            if (reached(m, eaten, obtained, total)) {
                out.add(m);
            }
        }
        return out;
    }
}
