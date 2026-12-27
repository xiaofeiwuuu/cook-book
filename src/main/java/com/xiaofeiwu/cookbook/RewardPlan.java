package com.xiaofeiwu.cookbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What a goal of the book is rewarded with, in the manner of a cooking contest. Tasting foods earns a certificate with
 * a rank on it, and from fifty foods on a cup: bronze, silver, gold, and the grand prize for tasting everything.
 * Making or finding foods earns a pennant, the kind that is hung up with a phrase of praise on it, and the phrase grows
 * with the number. Finishing a collection earns a glass cover with that collection's showpiece under it: its hardest
 * dish. And now and then there is a banner. Pure logic: the book uses it to fill its cabinet, the prize mod's server side to hand the
 * thing out, which is why it is public.
 */
public final class RewardPlan {

    public enum Kind {CERTIFICATE, CUP, PENNANT, CLOCHE, BANNER}

    /**
     * @param id   what the server is asked for, and remembers as handed out: the kind, a colon, and the rest
     * @param what the block ({@code certificate}, {@code cup_gold}, {@code pennant}, {@code cloche}) or the banner pattern
     * @param goal the goal ({@link Milestones.Milestone#id()}) or the collection ({@link FoodSets.FoodSet#id()}) that earns it
     */
    public record Reward(String id, Kind kind, String what, String goal) {
    }

    public static final List<String> BANNERS = List.of("cutlery", "bowl", "toque", "laurel");
    /** How many foods must be eaten for each banner; a book with fewer foods gives it for eating them all. */
    private static final int[] BANNER_AT = {10, 50, 100, 500};
    private static final String ALL = "eaten_all", MADE_ALL = "obtained_all", EATEN = "eaten_", OBTAINED = "obtained_", SET = "set/";
    /** From this many foods on, tasting earns a cup and no longer a certificate. */
    static final int CUP_FROM = 50;

    private RewardPlan() {
    }

    /** The number in {@code eaten_25}; 0 if there is none. */
    static int count(String milestone) {
        int at = milestone.lastIndexOf('_');
        try {
            return Integer.parseInt(milestone.substring(at + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The rank a goal of tasting confers, 1 (a newcomer) to 6 (for tasting everything): the name is in the language file. */
    static int rank(String milestone) {
        if (milestone.equals(ALL)) {
            return 6;
        }
        int n = count(milestone);
        return n < 10 ? 1 : n < 50 ? 2 : n < 250 ? 3 : n < 1000 ? 4 : 5;
    }

    /** The cup for a goal of tasting: bronze, silver, gold, and the grand prize for everything. */
    static String cup(String milestone) {
        if (milestone.equals(ALL)) {
            return "cup_chef";
        }
        int n = count(milestone);
        return n < 250 ? "cup_copper" : n < 1000 ? "cup_silver" : "cup_gold";
    }

    /** Which phrase of praise a goal of making is hung up with, 1 to 5. */
    static int praise(String milestone) {
        if (milestone.equals(MADE_ALL)) {
            return 5;
        }
        int n = count(milestone);
        return n < 50 ? 1 : n < 200 ? 2 : n < 1000 ? 3 : 4;
    }

    /** The reward of one goal. */
    static Reward forMilestone(String milestone) {
        if (milestone.startsWith(OBTAINED)) {
            return new Reward("pennant:" + milestone, Kind.PENNANT, "pennant", milestone);
        }
        return milestone.equals(ALL) || count(milestone) >= CUP_FROM ? new Reward("cup:" + milestone, Kind.CUP, cup(milestone), milestone)
                : new Reward("certificate:" + milestone, Kind.CERTIFICATE, "certificate", milestone);
    }

    /** The reward of a finished collection: its showpiece under glass. */
    static Reward forSet(String set) {
        return new Reward("cloche:" + set, Kind.CLOCHE, "cloche", set);
    }

    /**
     * The showpiece of a collection: the dish that is hardest to make, the first of them if several are as hard.
     *
     * @return null if there are no dishes
     */
    static <K> K showpiece(List<K> dishes, java.util.function.ToIntFunction<K> difficulty) {
        K best = null;
        int most = Integer.MIN_VALUE;
        for (K dish : dishes) {
            int score = difficulty.applyAsInt(dish);
            if (score > most) {
                most = score;
                best = dish;
            }
        }
        return best;
    }

    /** The banners, each with the goal that earns it in a book of {@code total} foods. */
    static List<Reward> banners(int total) {
        List<Reward> out = new ArrayList<>();
        for (int i = 0; i < BANNERS.size(); i++) {
            out.add(new Reward("banner:" + BANNERS.get(i), Kind.BANNER, BANNERS.get(i), BANNER_AT[i] < total ? EATEN + BANNER_AT[i] : ALL));
        }
        return out;
    }

    /**
     * Reads back what an id asks for, as the server must: it is sent by a client, so anything may be in it.
     * The goal is not in the id of a banner; it is left empty there.
     *
     * @return null if the id names nothing that exists
     */
    public static Reward parse(String id) {
        int colon = id == null ? -1 : id.indexOf(':');
        if (colon < 0 || id.length() > 160) {
            return null;
        }
        String kind = id.substring(0, colon), rest = id.substring(colon + 1);
        boolean tasting = rest.equals(ALL) || (rest.startsWith(EATEN) && count(rest) > 0);
        boolean big = rest.equals(ALL) || count(rest) >= CUP_FROM;
        switch (kind) {
            case "certificate":
                return tasting && !big ? new Reward(id, Kind.CERTIFICATE, "certificate", rest) : null;
            case "cup":
                return tasting && big ? new Reward(id, Kind.CUP, cup(rest), rest) : null;
            case "pennant":
                return rest.equals(MADE_ALL) || (rest.startsWith(OBTAINED) && count(rest) > 0) ? new Reward(id, Kind.PENNANT, "pennant", rest) : null;
            case "cloche":
                return rest.startsWith(SET) && rest.length() > SET.length() ? new Reward(id, Kind.CLOCHE, "cloche", rest) : null;
            case "banner":
                return BANNERS.contains(rest) ? new Reward(id, Kind.BANNER, rest, "") : null;
            default:
                return null;
        }
    }

    /**
     * The fewest foods a player must have eaten before the server hands this out, as far as that can be told from the
     * id alone: the server does not know which foods the book lists, so "all of them" and the collections are taken
     * on trust.
     */
    public static int needsEaten(Reward reward) {
        return (reward.kind() == Kind.CERTIFICATE || reward.kind() == Kind.CUP) && !reward.goal().equals(ALL) ? count(reward.goal()) : 0;
    }

    /** How many of these ids are still to be collected. */
    static int open(List<Reward> earned, Set<String> granted) {
        int n = 0;
        for (Reward r : earned) {
            if (!granted.contains(r.id())) {
                n++;
            }
        }
        return n;
    }
}
