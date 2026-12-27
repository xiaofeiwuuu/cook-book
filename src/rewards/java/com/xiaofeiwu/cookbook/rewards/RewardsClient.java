package com.xiaofeiwu.cookbook.rewards;

import com.xiaofeiwu.cookbook.Prizes;
import com.xiaofeiwu.cookbook.RewardPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Set;

/** The client's side of the prizes: how they are drawn, and the hand that the book reaches them through. */
@Mod.EventBusSubscriber(modid = RewardsMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class RewardsClient {

    private RewardsClient() {
    }

    static void install() {
        Prizes.install(new Prizes.Giver() {
            @Override
            public boolean ready() {
                // a server without this mod has nothing to hand out
                ClientPacketListener connection = Minecraft.getInstance().getConnection();
                return connection != null && RewardNet.present(connection.getConnection());
            }

            @Override
            public ItemStack icon(RewardPlan.Reward reward) {
                return Rewards.icon(reward);
            }

            @Override
            public Set<String> collected() {
                return RewardNet.collected();
            }

            @Override
            public void claim(String id, String title, String line, List<String> items) {
                RewardNet.claim(id, title, line, items);
            }
        });
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Rewards.TROPHY_ENTITY.get(), TrophyRenderer::new);
    }
}
