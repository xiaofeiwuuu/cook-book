package com.xiaofeiwu.cookbook;

import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * Where the book meets the mod that hands out prizes for its goals. That mod is optional, and it is the one that must
 * be on the server too; the book only knows this small opening, which the other mod fills when it is there. Without
 * it, or on a server that has not got it, the book has no cabinet and its goals are their own reward.
 */
public final class Prizes {

    /** What the prize mod does for the book. All of it happens on the client. */
    public interface Giver {
        /** True if prizes can be collected in the world the player is in. */
        boolean ready();

        /** The thing itself, with nothing written on it: what the book shows for a reward. */
        ItemStack icon(RewardPlan.Reward reward);

        /** The ids of the rewards this player has collected. */
        Set<String> collected();

        /** Asks for a reward: what to write on it, and the foods it shows (item ids). */
        void claim(String id, String title, String line, List<String> items);
    }

    private static volatile Giver giver;

    private Prizes() {
    }

    public static void install(Giver giver) {
        Prizes.giver = giver;
    }

    /** True if there are prizes to be had here. Ask this before anything else. */
    static boolean on() {
        Giver g = giver;
        return g != null && g.ready();
    }

    static ItemStack icon(RewardPlan.Reward reward) {
        return giver.icon(reward);
    }

    static Set<String> collected() {
        Giver g = giver;
        return g == null ? Set.of() : g.collected();
    }

    static void claim(String id, String title, String line, List<String> items) {
        Giver g = giver;
        if (g != null) {
            g.claim(id, title, line, items);
        }
    }
}
