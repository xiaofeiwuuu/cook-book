package com.xiaofeiwu.cookbook;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CookBookMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class ClientSetup {

    private ClientSetup() {
    }

    @SubscribeEvent
    static void keys(RegisterKeyMappingsEvent event) {
        event.register(ModKeys.OPEN);
    }

    @SubscribeEvent
    static void overlays(net.minecraftforge.client.event.RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("wishes", WishHud::render);
    }

    @SubscribeEvent
    static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            SourceTable.clear();
            CategoryTable.clear();
            RecipeStations.clear();
            PinyinTable.clear();
            GrayIcons.clear();
            FoodCatalog.clear();
            DishFacts.clear();
            HungerIcons.clear();
        });
    }
}
