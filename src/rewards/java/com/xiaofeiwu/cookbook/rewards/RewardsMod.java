package com.xiaofeiwu.cookbook.rewards;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * The prizes of the book as a mod of their own. They are real blocks and banner patterns, which the server must know
 * too, while the book needs nothing from a server: so the book stays a client mod that works anywhere, and whoever
 * wants the prizes adds this one, on both sides.
 */
@Mod(RewardsMod.MODID)
public class RewardsMod {

    public static final String MODID = "cookbook_rewards";

    public RewardsMod(FMLJavaModLoadingContext context) {
        Rewards.register(context.getModEventBus());
        RewardNet.register();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            RewardsClient.install();      // a class of its own: a dedicated server never loads it
        }
    }
}
