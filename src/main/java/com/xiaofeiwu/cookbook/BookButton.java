package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The little book in the corner of the inventory screen. It follows the window, which moves when the recipe book opens. */
final class BookButton extends Button {

    private final AbstractContainerScreen<?> screen;
    private final ItemStack icon = new ItemStack(Items.BOOK);

    BookButton(AbstractContainerScreen<?> screen) {
        super(0, 0, 20, 18, Component.empty(), b -> Minecraft.getInstance().setScreen(new CookBookScreen(null)), DEFAULT_NARRATION);
        this.screen = screen;
        setTooltip(Tooltip.create(Component.translatable("gui.cookbook.button")));
        place();
    }

    private void place() {
        setX(screen.getGuiLeft() + 128);
        setY(screen.height / 2 - 22);
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        place();
        super.renderWidget(g, mouseX, mouseY, partialTick);
        g.renderItem(icon, getX() + 2, getY() + 1);
    }
}
