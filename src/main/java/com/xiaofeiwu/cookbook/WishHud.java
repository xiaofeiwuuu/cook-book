package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.List;

/**
 * What the player follows, on the edge of the screen while playing: the collection that is being worked on, with how
 * far it is and the dishes of it that are closest to being made, then the dishes that were picked one by one, each with
 * the ingredients of the recipe that is closest, the ones in the inventory ticked off and the others named. Client only.
 */
final class WishHud {

    private static final int MAX_WISHES = 4, MAX_ICONS = 9, WIDTH = 112, ICON = 12;

    private WishHud() {
    }

    static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.options.renderDebug || mc.screen != null || !CookBookConfig.WISH_HUD.get()) {
            return;
        }
        List<String> wishes = Progress.journal().wishes();
        String following = Progress.journal().tracked();
        DishFacts.Tracked tracked = following == null ? null : DishFacts.tracked(following, mc.player.getStats());
        if (wishes.isEmpty() && tracked == null) {
            return;
        }
        Font font = mc.font;
        int x = width - WIDTH - 2, y = height / 3;
        g.fill(x, y, x + WIDTH, y + 11, 0xB03B2A1A);
        g.drawString(font, Component.translatable("gui.cookbook.wishes"), x + 3, y + 2, 0xFFEFE3C2, false);
        y += 12;
        if (tracked != null) {
            y = set(g, font, tracked, x, y) + 1;
        }
        int shown = 0;
        for (String id : wishes) {
            Item item = Progress.item(id);
            if (item == null) {
                continue;
            }
            if (shown++ >= MAX_WISHES) {
                break;
            }
            Larder.Result<Item> r = DishFacts.closest(item);
            boolean ready = r != null && r.missing() == 0;
            Component note = r == null ? null : ready ? Component.translatable("gui.cookbook.hud_ready") : Component.translatable("gui.cookbook.hud_missing", lacking(r));
            int h = r == null ? 18 : 18 + ICON + 3 + 10;
            g.fill(x, y, x + WIDTH, y + h, 0x90000000);
            g.fill(x, y, x + 1, y + h, ready ? 0xFF3E8E41 : 0xFFC9A227);
            g.renderItem(new ItemStack(item), x + 3, y + 1);
            Component name = ItemNames.of(new ItemStack(item));
            g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(name, WIDTH - 24)), x + 22, y + 5, ready ? 0xFF8FE08F : 0xFFFFFFFF, false);
            if (r != null) {
                int ix = x + 4, iy = y + 19;
                int n = 0;
                for (Larder.Line<Item> line : r.lines()) {
                    if (n++ >= MAX_ICONS) {
                        break;
                    }
                    g.pose().pushPose();
                    g.pose().translate(ix, iy, 0);
                    g.pose().scale(ICON / 16.0F, ICON / 16.0F, 1.0F);
                    g.renderItem(new ItemStack(line.show()), 0, 0);
                    g.pose().popPose();
                    if (line.have()) {
                        g.fill(ix, iy + ICON, ix + ICON - 1, iy + ICON + 1, 0xFF3E8E41);
                    } else {
                        g.pose().pushPose();
                        g.pose().translate(0, 0, 200);      // over the icon, which is drawn in front of flat things
                        g.fill(ix, iy, ix + ICON - 1, iy + ICON, 0xA0000000);
                        g.pose().popPose();
                        g.fill(ix, iy + ICON, ix + ICON - 1, iy + ICON + 1, 0xFFB04030);
                    }
                    ix += ICON;
                }
                g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(note, WIDTH - 7)), x + 4, y + 19 + ICON + 3, ready ? 0xFF8FE08F : 0xFFF0B8A8, false);
            }
            y += h + 1;
        }
    }

    /** The names of what the inventory is short of, as many as will be read at a glance. */
    private static Component lacking(Larder.Result<Item> r) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        int n = 0;
        for (Larder.Line<Item> line : r.lines()) {
            if (!line.have()) {
                if (n++ > 0) {
                    out.append(Component.translatable("gui.cookbook.list_comma"));
                }
                out.append(ItemNames.of(new ItemStack(line.show())));
            }
        }
        return out;
    }

    /** The collection that is followed: its name, how far it is, and the dishes to make next. @return where it ends */
    private static int set(GuiGraphics g, Font font, DishFacts.Tracked tracked, int x, int y) {
        FoodSets.FoodSet set = tracked.set();
        boolean done = set.complete();
        int h = 26 + (tracked.next().isEmpty() ? 0 : ICON + 3);
        g.fill(x, y, x + WIDTH, y + h, 0x90000000);
        g.fill(x, y, x + 1, y + h, done ? 0xFF3E8E41 : 0xFFFFC62E);
        String count = set.eaten() + " / " + set.total();
        int countW = font.width(count);
        g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(DishFacts.setName(set), WIDTH - countW - 12)), x + 4, y + 3, 0xFFFFFFFF, false);
        g.drawString(font, count, x + WIDTH - countW - 3, y + 3, done ? 0xFF8FE08F : 0xFFFFC62E, false);
        g.fill(x + 4, y + 13, x + WIDTH - 3, y + 15, 0xFF5A4A36);
        g.fill(x + 4, y + 13, x + 4 + (set.total() <= 0 ? 0 : (WIDTH - 7) * set.eaten() / set.total()), y + 15, done ? 0xFF3E8E41 : 0xFFFFC62E);
        Component note = done ? Component.translatable("gui.cookbook.hud_set_done") : Component.translatable("gui.cookbook.hud_set_ready", tracked.ready());
        g.drawString(font, note, x + 4, y + 17, done || tracked.ready() > 0 ? 0xFF8FE08F : 0xFFB8AA90, false);
        int ix = x + 4, iy = y + 27;
        for (Item dish : tracked.next()) {
            Larder.Result<Item> r = DishFacts.closest(dish);
            g.pose().pushPose();
            g.pose().translate(ix, iy, 0);
            g.pose().scale(ICON / 16.0F, ICON / 16.0F, 1.0F);
            g.renderItem(new ItemStack(dish), 0, 0);
            g.pose().popPose();
            if (r != null && r.missing() == 0) {
                g.fill(ix, iy + ICON, ix + ICON - 1, iy + ICON + 1, 0xFF3E8E41);
            }
            ix += ICON;
        }
        return y + h;
    }
}
