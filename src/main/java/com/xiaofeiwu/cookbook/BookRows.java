package com.xiaofeiwu.cookbook;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

import static com.xiaofeiwu.cookbook.CookBookScreen.GRAY;
import static com.xiaofeiwu.cookbook.CookBookScreen.GREEN;
import static com.xiaofeiwu.cookbook.CookBookScreen.INK;
import static com.xiaofeiwu.cookbook.CookBookScreen.LINK;
import static com.xiaofeiwu.cookbook.CookBookScreen.SOFT;
import static com.xiaofeiwu.cookbook.CookBookScreen.colorOf;

/**
 * What the right page of the book is made of: rows, one under the other, that scroll together. A row knows how tall it is
 * and draws itself; the screen it is drawn on is told about the icons and the texts in it that can be clicked. Client only.
 */
final class BookRows {

    private BookRows() {
    }

    interface Row {
        int height(Font font, int width);

        void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my);
    }

    /** Icons in lines, as many as fit; only the lines that are in view are drawn, since a chain can hold a thousand foods. */
    static final class IconGridRow implements Row {
        private final List<Item> items;

        IconGridRow(List<Item> items) {
            this.items = items;
        }

        private int perLine(int width) {
            return Math.max(1, width / 20);
        }

        @Override
        public int height(Font font, int width) {
            return ((items.size() + perLine(width) - 1) / perLine(width)) * 20 + 2;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int per = perLine(width), top = s.scrollTop(), bottom = s.scrollBottom();
            for (int i = 0; i < items.size(); i++) {
                int cy = y + (i / per) * 20;
                if (cy + 18 <= top || cy >= bottom) {
                    continue;
                }
                int cx = x + (i % per) * 20;
                Item item = items.get(i);
                FoodStatus status = s.statusOf(item);
                g.fill(cx, cy, cx + 18, cy + 18, status == null ? 0xFFA8946A : colorOf(status));
                g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0xFFF3E9CD);
                if (!(status == FoodStatus.UNSEEN && GrayIcons.draw(g, item, cx + 1, cy + 1))) {
                    g.renderItem(new ItemStack(item), cx + 1, cy + 1);
                }
                s.hit(cx, cy, 18, 18, item);
            }
        }
    }

    static final class HeadingRow implements Row {
        private final Component text;

        HeadingRow(Component text) {
            this.text = text;
        }

        @Override
        public int height(Font font, int width) {
            return 16;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            g.drawString(s.font(), text.copy().withStyle(ChatFormatting.BOLD), x, y + 5, INK, false);
            g.fill(x, y + 14, x + width, y + 15, 0xFFB9A57A);
        }
    }

    static final class TextRow implements Row {
        private final Component text;
        private final int color;
        private final String copy;       // clicking the text copies this; null if it does not

        TextRow(Component text, int color) {
            this(text, color, null);
        }

        TextRow(Component text, int color, String copy) {
            this.text = text;
            this.color = color;
            this.copy = copy;
        }

        @Override
        public int height(Font font, int width) {
            return font.split(text, width).size() * 10 + 2;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int line = 0;
            for (FormattedCharSequence seq : s.font().split(text, width)) {
                g.drawString(s.font(), seq, x, y + line * 10, copy != null ? LINK : color, false);
                line++;
            }
            if (copy != null) {
                s.copyZone(g, x, y, width, line * 10, copy);
            }
        }
    }

    /** The ingredients of a recipe: each icon cycles through the alternatives (any plank, any fish) and can be clicked. */
    static final class IconsRow implements Row {
        private final List<RecipeIndex.Slot> slots;

        IconsRow(List<RecipeIndex.Slot> slots) {
            this.slots = slots;
        }

        private int perLine(int width) {
            return Math.max(1, width / 20);
        }

        @Override
        public int height(Font font, int width) {
            return ((slots.size() + perLine(width) - 1) / perLine(width)) * 20 + 2;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int per = perLine(width);
            for (int i = 0; i < slots.size(); i++) {
                RecipeIndex.Slot slot = slots.get(i);
                int ix = x + (i % per) * 20, iy = y + (i / per) * 20;
                ItemStack shownStack = slot.choices().get((int) ((Util.getMillis() / 1000L) % slot.choices().size())).copy();
                shownStack.setCount(slot.count());
                s.icon(g, shownStack, ix, iy, mx, my);
            }
        }
    }

    /** A shaped recipe drawn as the crafting grid it is put on, then an arrow and what it makes. Empty cells stay empty. */
    static final class GridRow implements Row {
        private final RecipeIndex.Grid grid;
        private final Item result;
        private final int count;

        GridRow(RecipeIndex.Grid grid, Item result, int count) {
            this.grid = grid;
            this.result = result;
            this.count = count;
        }

        @Override
        public int height(Font font, int width) {
            return grid.height() * 18 + 4;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            long second = Util.getMillis() / 1000L;
            for (int row = 0; row < grid.height(); row++) {
                for (int col = 0; col < grid.width(); col++) {
                    List<ItemStack> cell = grid.cells().get(row * grid.width() + col);
                    int cx = x + col * 18, cy = y + row * 18;
                    if (cell == null) {
                        g.fill(cx, cy, cx + 18, cy + 18, 0xFFD9C99A);
                        g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0xFFE9DDB8);
                    } else {
                        s.icon(g, cell.get((int) (second % cell.size())).copy(), cx, cy, mx, my);
                    }
                }
            }
            int ay = y + grid.height() * 18 / 2 - 4;
            g.drawString(s.font(), "\u2192", x + grid.width() * 18 + 6, ay, INK, false);
            ItemStack made = new ItemStack(result);
            made.setCount(count);
            s.icon(g, made, x + grid.width() * 18 + 20, y + grid.height() * 18 / 2 - 9, mx, my);
        }
    }

    /** A raw material: its icon, how many, and where to find it. */
    static final class RawRow implements Row {
        private final Item item;
        private final int count;
        private final List<Component> from;
        private final String modToCopy;      // when the source is only "from this mod": clicking that copies the mod's name

        RawRow(Item item, int count, List<Component> from, String modToCopy) {
            this.item = item;
            this.count = count;
            this.from = from;
            this.modToCopy = modToCopy;
        }

        private int lines(Font font, int width) {
            int n = 1;
            for (Component c : from) {
                n += font.split(c, width - 22).size();
            }
            return n;
        }

        @Override
        public int height(Font font, int width) {
            return Math.max(20, lines(font, width) * 10 + 3);
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            ItemStack stack = new ItemStack(item);
            s.icon(g, stack, x, y, mx, my);
            int line = 0;
            g.drawString(s.font(), Component.literal("").append(ItemNames.of(stack)).append(" ×" + count), x + 22, y + 1, INK, false);
            s.copyZone(g, x + 22, y + 1, width - 22, 10, ItemNames.copyable(stack));
            line++;
            int sourceStart = line;
            for (Component c : from) {
                for (FormattedCharSequence seq : s.font().split(c, width - 22)) {
                    g.drawString(s.font(), seq, x + 22, y + 1 + line * 10, modToCopy != null ? LINK : SOFT, false);
                    line++;
                }
            }
            if (modToCopy != null) {
                s.copyZone(g, x + 22, y + 1 + sourceStart * 10, width - 22, (line - sourceStart) * 10, modToCopy);
            }
        }
    }

    /** One goal: a tick box, its name, what it asks for and how far along the player is. */
    static final class MilestoneRow implements Row {
        private final Milestones.Milestone m;
        private final int have, need;
        private final boolean reached;

        MilestoneRow(Milestones.Milestone m, int eaten, int obtained, int total) {
            this.m = m;
            this.need = m.target(total);
            this.have = Math.min(Milestones.progress(m, eaten, obtained), need);
            this.reached = Milestones.reached(m, eaten, obtained, total);
        }

        @Override
        public int height(Font font, int width) {
            return 30;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int color = reached ? GREEN : GRAY;
            g.fill(x, y + 2, x + 10, y + 12, color);
            g.fill(x + 1, y + 3, x + 9, y + 11, reached ? GREEN : 0xFFF3E9CD);
            if (reached) {
                g.fill(x + 3, y + 7, x + 5, y + 9, 0xFFFFFFFF);
                g.fill(x + 5, y + 5, x + 7, y + 7, 0xFFFFFFFF);
            }
            g.drawString(s.font(), AchievementTracker.name(m).copy().withStyle(reached ? ChatFormatting.BOLD : ChatFormatting.RESET), x + 14, y + 3, reached ? INK : SOFT, false);
            Component what = Component.translatable(m.all() ? "milestone.cookbook.desc_all_" + m.track().name().toLowerCase(Locale.ROOT)
                    : "milestone.cookbook.desc_" + m.track().name().toLowerCase(Locale.ROOT), need);
            g.drawString(s.font(), net.minecraft.locale.Language.getInstance().getVisualOrder(s.font().substrByWidth(what, width - 14)), x + 14, y + 13, SOFT, false);
            int barW = width - 14, filled = need <= 0 ? barW : barW * have / need;
            g.fill(x + 14, y + 24, x + 14 + barW, y + 27, 0xFFD9C99A);
            g.fill(x + 14, y + 24, x + 14 + filled, y + 27, color);
        }
    }
}
