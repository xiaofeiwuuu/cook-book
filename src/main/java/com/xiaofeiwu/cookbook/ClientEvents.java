package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CookBookMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
final class ClientEvents {

    private static boolean hintPending;

    private ClientEvents() {
    }

    @SubscribeEvent
    static void loggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
        hintPending = !CookBookConfig.HINT_SHOWN.get();
        AchievementTracker.onLogin();
        Progress.onLogin();
        CookBookScreen.forget();
        WorldScan.start();     // only does anything when this game runs the world itself
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        Progress.save();
    }

    @SubscribeEvent
    static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        AchievementTracker.tick(mc, player);
        Progress.tick(player);
        Crafter.tick(mc);
        while (ModKeys.OPEN.consumeClick()) {
            if (mc.screen == null) {
                mc.setScreen(new CookBookScreen(heldFood(player)));
            }
        }
        if (hintPending && mc.screen == null) {
            hintPending = false;
            player.displayClientMessage(Component.translatable("message.cookbook.hint", ModKeys.OPEN.getTranslatedKeyMessage()), false);
            try {
                CookBookConfig.HINT_SHOWN.set(true);
                CookBookConfig.HINT_SHOWN.save();
            } catch (RuntimeException ignored) {
                // the hint will simply show again next time
            }
        }
    }

    /** The food in the player's hands, if any: the key then opens the book at that page. */
    private static Item heldFood(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.isEmpty() && FoodCatalog.isFood(stack.getItem())) {
                return stack.getItem();
            }
        }
        return null;
    }

    @SubscribeEvent
    static void inventoryOpened(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen screen) {
            event.addListener(new BookButton(screen));
        }
    }
}
