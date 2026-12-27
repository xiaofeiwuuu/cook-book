package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MilestonesTest {

    private static List<String> ids(List<Milestones.Milestone> l) {
        return l.stream().map(Milestones.Milestone::id).toList();
    }

    @Test
    void aBigBookGetsEveryStepAndTheAllGoals() {
        assertEquals(List.of("eaten_1", "eaten_5", "eaten_10", "eaten_25", "eaten_50", "eaten_100", "eaten_250", "eaten_all",
                "obtained_10", "obtained_50", "obtained_200", "obtained_all"), ids(Milestones.list(300)));
    }

    @Test
    void aStepAsBigAsTheWholeBookIsTheAllGoalInstead() {
        // 50 foods: "eat 50" would be the same as "eat all", and "eat 100" is out of reach
        assertEquals(List.of("eaten_1", "eaten_5", "eaten_10", "eaten_25", "eaten_all", "obtained_10", "obtained_all"), ids(Milestones.list(50)));
    }

    @Test
    void anEmptyBookHasNoGoals() {
        assertTrue(Milestones.list(0).isEmpty());
        assertFalse(Milestones.reached(new Milestones.Milestone("eaten_all", Milestones.Track.EATEN, 0, true), 0, 0, 0));
    }

    @Test
    void theAllGoalNeedsEveryFood() {
        var all = new Milestones.Milestone("eaten_all", Milestones.Track.EATEN, 0, true);
        assertFalse(Milestones.reached(all, 59, 60, 60));
        assertTrue(Milestones.reached(all, 60, 60, 60));
    }

    @Test
    void eachGoalLooksAtItsOwnCount() {
        var eat5 = new Milestones.Milestone("eaten_5", Milestones.Track.EATEN, 5, false);
        var have10 = new Milestones.Milestone("obtained_10", Milestones.Track.OBTAINED, 10, false);
        assertTrue(Milestones.reached(eat5, 5, 0, 100));
        assertFalse(Milestones.reached(eat5, 4, 40, 100));
        assertTrue(Milestones.reached(have10, 0, 10, 100));
        assertFalse(Milestones.reached(have10, 50, 9, 100));
    }

    @Test
    void reachedByListsWhatIsDone() {
        assertEquals(List.of("eaten_1", "eaten_5", "obtained_10"), ids(Milestones.reachedBy(7, 12, 100)));
        assertTrue(Milestones.reachedBy(0, 0, 100).isEmpty());
    }
}
