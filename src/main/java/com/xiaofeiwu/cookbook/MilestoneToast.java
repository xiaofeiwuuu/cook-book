package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** The pop-up in the corner when a goal is reached, in the look of the game's own advancement pop-ups. */
final class MilestoneToast implements Toast {

    private static final long SHOW_MS = 5000L;

    private final Component name;
    private final ItemStack icon;
    private boolean sounded;

    MilestoneToast(Component name, ItemStack icon) {
        this.name = name;
        this.icon = icon;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
        g.blit(TEXTURE, 0, 0, 0, 0, width(), height());
        var font = toasts.getMinecraft().font;
        g.drawString(font, Component.translatable("toast.cookbook.title"), 30, 7, 0xFF500050, false);
        g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(name, width() - 36)), 30, 18, 0xFFFFFFFF, false);
        if (!sounded) {
            sounded = true;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F));
        }
        g.renderFakeItem(icon, 8, 8);
        return time >= SHOW_MS ? Visibility.HIDE : Visibility.SHOW;
    }
}
