package com.xiaofeiwu.cookbook;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RewardPlanTest {

    @Test
    void tastingEarnsACertificateFirstAndACupLater() {
        assertEquals(RewardPlan.Kind.CERTIFICATE, RewardPlan.forMilestone("eaten_1").kind());
        assertEquals(RewardPlan.Kind.CERTIFICATE, RewardPlan.forMilestone("eaten_25").kind());
        assertEquals("cup_copper", RewardPlan.forMilestone("eaten_50").what());
        assertEquals("cup_copper", RewardPlan.forMilestone("eaten_100").what());
        assertEquals("cup_silver", RewardPlan.forMilestone("eaten_500").what());
        assertEquals("cup_gold", RewardPlan.forMilestone("eaten_3000").what());
        assertEquals("cup_chef", RewardPlan.forMilestone("eaten_all").what(), "even in a book of twenty foods");
    }

    @Test
    void theRankAndThePraiseGrowWithTheNumber() {
        assertEquals(List.of(1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 5, 6), List.of("eaten_1", "eaten_5", "eaten_10", "eaten_25", "eaten_50", "eaten_100", "eaten_250",
                "eaten_500", "eaten_1000", "eaten_2000", "eaten_3000", "eaten_all").stream().map(RewardPlan::rank).toList());
        assertEquals(List.of(1, 2, 3, 4, 5), List.of("obtained_10", "obtained_50", "obtained_200", "obtained_1000", "obtained_all").stream().map(RewardPlan::praise).toList());
    }

    @Test
    void everyGoalOfTheBookHasARewardTheServerReadsBackTheSame() {
        for (Milestones.Milestone m : Milestones.list(5000)) {
            RewardPlan.Reward r = RewardPlan.forMilestone(m.id());
            assertEquals(m.track() == Milestones.Track.OBTAINED, r.kind() == RewardPlan.Kind.PENNANT);
            assertEquals(r, RewardPlan.parse(r.id()));
        }
        for (String set : List.of("set/category/soup", "set/station/farmersdelight:cooking_pot", "set/mod/minecraft")) {
            RewardPlan.Reward r = RewardPlan.forSet(set);
            assertEquals(RewardPlan.Kind.CLOCHE, r.kind());
            assertEquals(r, RewardPlan.parse(r.id()));
        }
    }

    @Test
    void theShowpieceIsTheHardestDish() {
        assertEquals("feast", RewardPlan.showpiece(List.of("bread", "feast", "stew"), d -> d.equals("feast") ? 9 : d.length()));
        assertEquals("bread", RewardPlan.showpiece(List.of("bread", "toast"), d -> 1), "equally hard: the first");
        assertNull(RewardPlan.showpiece(List.<String>of(), d -> 1));
    }

    @Test
    void aSmallBookGivesTheLateBannersForEatingEverything() {
        List<RewardPlan.Reward> small = RewardPlan.banners(60);
        assertEquals(List.of("eaten_10", "eaten_50", "eaten_all", "eaten_all"), small.stream().map(RewardPlan.Reward::goal).toList());
        assertEquals("eaten_500", RewardPlan.banners(3000).get(3).goal());
        assertNotNull(RewardPlan.parse("banner:laurel"));
    }

    @Test
    void nonsenseFromAClientIsRefused() {
        assertNull(RewardPlan.parse(null));
        assertNull(RewardPlan.parse("cup"));
        assertNull(RewardPlan.parse("cup:obtained_10"));
        assertNull(RewardPlan.parse("cup:eaten_10"), "too few for a cup");
        assertNull(RewardPlan.parse("certificate:eaten_100"), "too many for a certificate");
        assertNull(RewardPlan.parse("certificate:eaten_x"));
        assertNull(RewardPlan.parse("pennant:eaten_10"));
        assertNull(RewardPlan.parse("cloche:soup"));
        assertNull(RewardPlan.parse("cloche:set/"));
        assertNull(RewardPlan.parse("banner:creeper"));
        assertNull(RewardPlan.parse("cloche:set/mod/" + "x".repeat(200)));
    }

    @Test
    void theServerAsksForTheFoodsOfANumberedGoalOnly() {
        assertEquals(100, RewardPlan.needsEaten(RewardPlan.parse("cup:eaten_100")));
        assertEquals(5, RewardPlan.needsEaten(RewardPlan.parse("certificate:eaten_5")));
        assertEquals(0, RewardPlan.needsEaten(RewardPlan.parse("cup:eaten_all")));
        assertEquals(0, RewardPlan.needsEaten(RewardPlan.parse("cloche:set/category/soup")));
        assertEquals(1, RewardPlan.open(List.of(RewardPlan.parse("cloche:set/category/soup"), RewardPlan.parse("banner:bowl")), Set.of("banner:bowl")));
    }
}
