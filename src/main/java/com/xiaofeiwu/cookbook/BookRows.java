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
        private final Item current;

        IconGridRow(List<Item> items) {
            this(items, null);
        }

        /** @param current the one of them the page is about: it gets a dark frame */
        IconGridRow(List<Item> items, Item current) {
            this.items = items;
            this.current = current;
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
                g.fill(cx, cy, cx + 18, cy + 18, item == current ? INK : status == null ? 0xFFA8946A : colorOf(status));
                g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0xFFF3E9CD);
                if (current != null || !(status == FoodStatus.UNSEEN && GrayIcons.draw(g, item, cx + 1, cy + 1))) {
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
        private final boolean craftable;

        /** @param craftable it is made on a crafting table, so the book can make it: the row gets a button for that */
        GridRow(RecipeIndex.Grid grid, Item result, int count, boolean craftable) {
            this.grid = grid;
            this.result = result;
            this.count = count;
            this.craftable = craftable;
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
            if (craftable) {
                // the plus: make it here if it fits the grid of the inventory, else get it ready on a crafting table
                int bx = x + grid.width() * 18 + 42, by = y + grid.height() * 18 / 2 - 7;
                boolean has = Crafter.has(grid), small = Crafter.small(grid), terminal = !(has && small) && Crafter.terminal();
                boolean can = has || terminal;
                boolean over = mx >= bx && mx < bx + 13 && my >= by && my < by + 13 && my >= s.scrollTop() && my < s.scrollBottom();
                g.fill(bx, by, bx + 13, by + 13, can ? 0xFF3F6B2B : 0xFFA8946A);
                g.fill(bx + 1, by + 1, bx + 12, by + 12, !can ? 0xFFD9C99A : over ? 0xFF8CCB5E : 0xFF6FAE48);
                int ink = can ? 0xFFFFFFFF : 0xFFA8946A;
                g.fill(bx + 3, by + 6, bx + 10, by + 7, ink);
                g.fill(bx + 6, by + 3, bx + 7, by + 10, ink);
                if (can) {
                    s.action(bx, by, 13, 13, () -> Crafter.craft(grid, result));
                }
                s.hint(bx, by, 13, 13, Component.translatable(!can ? "gui.cookbook.craft_hint_short"
                        : terminal ? "gui.cookbook.craft_hint_terminal" : small ? "gui.cookbook.craft_hint_small" : "gui.cookbook.craft_hint_table"));
            }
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

    /** One collection: its name, how many of its dishes are eaten, and a bar. A click lists its dishes on the left page. */
    static final class SetRow implements Row {
        private final Component name;
        private final FoodSets.FoodSet set;
        private final Runnable open;
        private final boolean tracked;
        private final Runnable track;

        /** @param track follows this collection, or stops following it */
        SetRow(Component name, FoodSets.FoodSet set, Runnable open, boolean tracked, Runnable track) {
            this.name = name;
            this.set = set;
            this.open = open;
            this.tracked = tracked;
            this.track = track;
        }

        @Override
        public int height(Font font, int width) {
            return 17;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            boolean inside = my >= s.scrollTop() && my < s.scrollBottom();
            boolean over = inside && mx >= x && mx < x + width && my >= y && my < y + 16;
            boolean overStar = over && mx < x + 11 && my < y + 11;
            if (over) {
                g.fill(x - 1, y, x + width + 1, y + 16, 0x30A8946A);
            }
            boolean lit = tracked || overStar;
            star(g, x, y + 1, lit ? STAR_GOLD : STAR_EMPTY, lit ? STAR_GOLD_RIM : STAR_EMPTY_RIM);
            String count = set.eaten() + " / " + set.total();
            int countW = s.font().width(count);
            Component label = set.complete() ? Component.literal("\u2714 ").append(name).withStyle(ChatFormatting.BOLD) : name;
            g.drawString(s.font(), net.minecraft.locale.Language.getInstance().getVisualOrder(s.font().substrByWidth(label, width - countW - 16)), x + 12, y + 2, set.complete() ? GREEN : INK, false);
            g.drawString(s.font(), count, x + width - countW, y + 2, set.complete() ? GREEN : SOFT, false);
            g.fill(x, y + 12, x + width, y + 14, 0xFFD9C99A);
            g.fill(x, y + 12, x + (set.total() <= 0 ? 0 : width * set.eaten() / set.total()), y + 14, set.complete() ? GREEN : 0xFFC9A227);
            s.action(x, y, 11, 11, track);       // the first one that is hit counts: the star before the row
            s.action(x, y, width, 16, open);
            s.hint(x, y, 11, 11, Component.translatable(tracked ? "gui.cookbook.set_untrack" : "gui.cookbook.set_track"));
        }
    }

    /** The button on a dish's page that puts it on the screen while playing, with what is still missing; again takes it off. */
    static final class TrackRow implements Row {
        private final Item dish;

        TrackRow(Item dish) {
            this.dish = dish;
        }

        @Override
        public int height(Font font, int width) {
            return 17;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            String id = Progress.id(dish);
            boolean on = Progress.journal().wished(id);
            boolean over = mx >= x && mx < x + width && my >= y && my < y + 13 && my >= s.scrollTop() && my < s.scrollBottom();
            g.fill(x, y, x + width, y + 13, on ? (over ? 0xFFE2C05A : 0xFFEDD27A) : over ? 0xFFB9A57A : 0xFFC9B88A);
            if (on) {
                g.fill(x, y, x + width, y + 1, STAR_GOLD_RIM);
                g.fill(x, y + 12, x + width, y + 13, STAR_GOLD_RIM);
            }
            Component label = Component.translatable(on ? "gui.cookbook.track_off" : "gui.cookbook.track_on");
            int w = s.font().width(label) + 12;
            int lx = x + Math.max(2, (width - w) / 2);
            star(g, lx, y + 2, on ? STAR_GOLD : 0xFFF3E9CD, on ? STAR_GOLD_RIM : 0xFFA8946A);
            g.drawString(s.font(), label, lx + 12, y + 3, INK, false);
            s.action(x, y, width, 13, () -> {
                Progress.journal().toggleWish(id);
                Progress.save();
            });
            s.hint(x, y, width, 13, Component.translatable("gui.cookbook.wish_hint"));
        }
    }

    /** A food with one thing said about it: when it was first eaten, how often. The icon opens its page. */
    static final class FactRow implements Row {
        private final Item item;
        private final Component fact;

        FactRow(Item item, Component fact) {
            this.item = item;
            this.fact = fact;
        }

        @Override
        public int height(Font font, int width) {
            return 21;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            ItemStack stack = new ItemStack(item);
            s.icon(g, stack, x, y, mx, my);
            g.drawString(s.font(), net.minecraft.locale.Language.getInstance().getVisualOrder(s.font().substrByWidth(ItemNames.of(stack), width - 22)), x + 22, y + 1, INK, false);
            g.drawString(s.font(), fact, x + 22, y + 10, SOFT, false);
        }
    }

    /** The card at the top of the player's page: who, where, and how far along, made to be shown around. */
    static final class CardRow implements Row {
        private final String player, world;
        private final int eaten, obtained, total, setsDone, setsAll;

        CardRow(String player, String world, int eaten, int obtained, int total, int setsDone, int setsAll) {
            this.player = player;
            this.world = world;
            this.eaten = eaten;
            this.obtained = obtained;
            this.total = total;
            this.setsDone = setsDone;
            this.setsAll = setsAll;
        }

        @Override
        public int height(Font font, int width) {
            return 76;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            Font font = s.font();
            g.fill(x, y, x + width, y + 72, 0xFF4A2E17);
            g.fill(x + 1, y + 1, x + width - 1, y + 71, 0xFFF7EFD8);
            g.fill(x + 1, y + 1, x + width - 1, y + 13, 0xFF5B3A1E);
            g.drawString(font, Component.translatable("gui.cookbook.title").copy().withStyle(ChatFormatting.BOLD), x + 4, y + 3, 0xFFEFE3C2, false);
            String who = world.isEmpty() ? player : player + " \u00b7 " + world;
            g.drawString(font, font.plainSubstrByWidth(who, width - 8), x + 4, y + 16, SOFT, false);
            // the share of the book that is eaten, written large
            String percent = (total <= 0 ? 0 : eaten * 100 / total) + "%";
            if (total > 0 && eaten > 0 && eaten * 100 / total == 0) {
                percent = String.format(Locale.ROOT, "%.1f%%", eaten * 100.0 / total);
            }
            g.pose().pushPose();
            g.pose().translate(x + 4, y + 27, 0);
            g.pose().scale(2.0F, 2.0F, 1.0F);
            g.drawString(font, percent, 0, 0, eaten >= total && total > 0 ? GREEN : INK, false);
            g.pose().popPose();
            int right = x + 8 + font.width(percent) * 2;
            g.drawString(font, Component.translatable("gui.cookbook.card_eaten", eaten, total), right, y + 27, INK, false);
            g.drawString(font, Component.translatable("gui.cookbook.card_obtained", obtained), right, y + 37, SOFT, false);
            g.fill(x + 4, y + 49, x + width - 4, y + 53, 0xFFD9C99A);
            g.fill(x + 4, y + 49, x + 4 + (total <= 0 ? 0 : (width - 8) * eaten / total), y + 53, GREEN);
            g.fill(x + 4, y + 49, x + 4 + (total <= 0 ? 0 : Math.max(eaten > 0 ? 1 : 0, (width - 8) * eaten / total)), y + 53, GREEN);
            g.drawString(font, Component.translatable("gui.cookbook.card_sets", setsDone, setsAll), x + 4, y + 58, SOFT, false);
        }
    }

    /** A button across the page. */
    static final class ButtonRow implements Row {
        private final Component label;
        private final Runnable run;

        ButtonRow(Component label, Runnable run) {
            this.label = label;
            this.run = run;
        }

        @Override
        public int height(Font font, int width) {
            return 16;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            boolean over = mx >= x && mx < x + width && my >= y && my < y + 13 && my >= s.scrollTop() && my < s.scrollBottom();
            g.fill(x, y, x + width, y + 13, over ? 0xFFB9A57A : 0xFFC9B88A);
            g.drawCenteredString(s.font(), label, x + width / 2, y + 3, INK);
            s.action(x, y, width, 13, run);
        }
    }

    /** A switch: a box that is ticked or not, and what it is for. */
    static final class ToggleRow implements Row {
        private final Component label;
        private final boolean on;
        private final Runnable flip;

        ToggleRow(Component label, boolean on, Runnable flip) {
            this.label = label;
            this.on = on;
            this.flip = flip;
        }

        @Override
        public int height(Font font, int width) {
            return font.split(label, width - 14).size() * 10 + 4;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            g.fill(x, y + 1, x + 9, y + 10, on ? GREEN : GRAY);
            g.fill(x + 1, y + 2, x + 8, y + 9, on ? GREEN : 0xFFF3E9CD);
            if (on) {
                g.fill(x + 2, y + 5, x + 4, y + 8, 0xFFFFFFFF);
                g.fill(x + 4, y + 3, x + 7, y + 6, 0xFFFFFFFF);
            }
            int line = 0;
            for (FormattedCharSequence seq : s.font().split(label, width - 14)) {
                g.drawString(s.font(), seq, x + 14, y + 2 + line * 10, INK, false);
                line++;
            }
            s.action(x, y, width, line * 10 + 2, flip);
        }
    }

    /** How far what the player carries goes towards a dish: said anew every time it is drawn, since the inventory changes. */
    static final class LarderRow implements Row {
        private final Item dish;

        LarderRow(Item dish) {
            this.dish = dish;
        }

        private Component text() {
            Larder.Result<Item> r = DishFacts.closest(dish);
            if (r == null) {
                return null;
            }
            return r.missing() == 0 ? Component.translatable("gui.cookbook.ready_now").withStyle(ChatFormatting.DARK_GREEN)
                    : Component.translatable("gui.cookbook.ready_lacking", BookPages.names(r.lacking()));
        }

        @Override
        public int height(Font font, int width) {
            Component text = text();
            return text == null ? 0 : font.split(text, width).size() * 10 + 2;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            Component text = text();
            if (text == null) {
                return;
            }
            int line = 0;
            for (FormattedCharSequence seq : s.font().split(text, width)) {
                g.drawString(s.font(), seq, x, y + line * 10, SOFT, false);
                line++;
            }
        }
    }

    /** A small star with soft corners, nine pixels across: '#' is its body, '+' the rim that rounds it off. */
    private static final String[] STAR = {
            "....+....",
            "...+#+...",
            "...###...",
            "+#######+",
            ".#######.",
            "..#####..",
            "..#####..",
            ".+##+##+.",
            ".+.....+."};

    /** The game's drumstick, drawn again so that it can be golden: '#' is the meat, '+' the bone. */
    private static final String[] DRUMSTICK = {
            ".....###.",
            "....#####",
            "...######",
            "...######",
            "...#####.",
            "..####...",
            "++.##....",
            "+++......",
            ".+......."};

    static void star(GuiGraphics g, int x, int y, int body, int rim) {
        pixels(g, STAR, x, y, body, rim, 9);
    }

    /** Draws a nine pixel wide picture, or only its left {@code cols} columns. */
    private static void pixels(GuiGraphics g, String[] picture, int x, int y, int body, int rim, int cols) {
        for (int row = 0; row < picture.length; row++) {
            for (int col = 0; col < cols; col++) {
                char c = picture[row].charAt(col);
                if (c != '.') {
                    g.fill(x + col, y + row, x + col + 1, y + row + 1, c == '#' ? body : rim);
                }
            }
        }
    }

    static final int STAR_GOLD = 0xFFFFC62E, STAR_GOLD_RIM = 0xFFE39A12, STAR_EMPTY = 0xFFE0D0A6, STAR_EMPTY_RIM = 0xFFD2C095;

    /**
     * What a food gives, as the game's own bar shows it: a drumstick for every two points of hunger and half a one for
     * an odd point, then the same for saturation, with AppleSkin's icons where
     * the game has them and a golden drumstick of our own where it has not. The numbers are in the hints.
     */
    static final class HungerRow implements Row {
        private static final net.minecraft.resources.ResourceLocation ICONS = new net.minecraft.resources.ResourceLocation("textures/gui/icons.png");
        private static final int STEP = 8, LINE = 10;
        private final int hunger;
        private final float saturation;

        HungerRow(int hunger, float saturation) {
            this.hunger = hunger;
            this.saturation = saturation;
        }

        private static Component hungerLabel() {
            return Component.translatable("gui.cookbook.hunger_label");
        }

        private static Component saturationLabel() {
            return Component.translatable("gui.cookbook.saturation_label");
        }

        /** Saturation in half drumsticks; a little of it still shows as half a one. */
        private int saturationHalves() {
            int halves = Math.round(saturation);
            return halves == 0 && saturation > 0.05f ? 1 : halves;
        }

        /** Where the icons begin, the same for both lines so that they stand in a column. */
        private static int start(Font font) {
            return Math.max(font.width(hungerLabel()), font.width(saturationLabel())) + 3;
        }

        private static int perLine(Font font, int width) {
            return Math.max(1, (width - start(font) - 1) / STEP);
        }

        /** How many lines so many half drumsticks take; none at all still shows one empty drumstick. */
        private static int lines(int halves, int perLine) {
            int icons = Math.max(1, (halves + 1) / 2);
            return (icons + perLine - 1) / perLine;
        }

        @Override
        public int height(Font font, int width) {
            int perLine = perLine(font, width);
            return (lines(hunger, perLine) + lines(saturationHalves(), perLine)) * LINE + 3;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            Font font = s.font();
            int perLine = perLine(font, width), start = x + start(font);
            g.drawString(font, hungerLabel(), x, y + 1, SOFT, false);
            int used = icons(g, start, y, hunger, perLine, false);
            s.hint(x, y, width, used, Component.translatable("gui.cookbook.hunger_hint", String.valueOf(hunger)));
            int y2 = y + used;
            g.drawString(font, saturationLabel(), x, y2 + 1, SOFT, false);
            int used2 = icons(g, start, y2, saturationHalves(), perLine, true);
            s.hint(x, y2, width, used2, Component.translatable("gui.cookbook.saturation_hint", String.format(Locale.ROOT, "%.1f", saturation)));
        }

        /** Draws the drumsticks for so many halves and says how much height they took. */
        private static int icons(GuiGraphics g, int x, int y, int halves, int perLine, boolean golden) {
            int icons = Math.max(1, (halves + 1) / 2);
            for (int i = 0; i < icons; i++) {
                int ix = x + (i % perLine) * STEP, iy = y + (i / perLine) * LINE;
                int filled = Math.min(2, halves - i * 2);
                if (golden && HungerIcons.hasSaturation()) {
                    HungerIcons.draw(g, HungerIcons.EMPTY, ix, iy);
                    if (filled > 0) {
                        HungerIcons.draw(g, filled == 2 ? HungerIcons.SATURATION : HungerIcons.SATURATION_HALF, ix, iy);
                    }
                } else if (golden) {
                    pixels(g, DRUMSTICK, ix, iy, STAR_EMPTY, STAR_EMPTY_RIM, 9);
                    if (filled > 0) {
                        pixels(g, DRUMSTICK, ix, iy, STAR_GOLD, 0xFFB8862B, filled == 2 ? 9 : 5);
                    }
                } else if (HungerIcons.draw(g, HungerIcons.EMPTY, ix, iy)) {
                    if (filled > 0) {
                        HungerIcons.draw(g, filled == 2 ? HungerIcons.FULL : HungerIcons.HALF, ix, iy);
                    }
                } else {
                    g.blit(ICONS, ix, iy, 16, 27, 9, 9);
                    if (filled > 0) {
                        g.blit(ICONS, ix, iy, filled == 2 ? 52 : 61, 27, 9, 9);
                    }
                }
            }
            return lines(halves, perLine) * LINE;
        }
    }

    /** How hard a dish is: five small stars, as many of them golden as it is hard, and what that comes from. */
    static final class StarsRow implements Row {
        private final Difficulty.Rating rating;

        StarsRow(Difficulty.Rating rating) {
            this.rating = rating;
        }

        private Component detail() {
            return Component.translatable("gui.cookbook.difficulty_detail", rating.steps(), rating.raws());
        }

        private int starsEnd(Font font) {
            return font.width(Component.translatable("gui.cookbook.difficulty_label")) + 4 + Difficulty.MAX_STARS * 10;
        }

        private boolean oneLine(Font font, int width) {
            return starsEnd(font) + 4 + font.width(detail()) <= width;
        }

        @Override
        public int height(Font font, int width) {
            return oneLine(font, width) ? 13 : 23;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            Font font = s.font();
            Component label = Component.translatable("gui.cookbook.difficulty_label");
            g.drawString(font, label, x, y + 1, SOFT, false);
            int sx = x + font.width(label) + 4;
            for (int i = 0; i < Difficulty.MAX_STARS; i++) {
                boolean on = i < rating.stars();
                star(g, sx + i * 10, y, on ? STAR_GOLD : STAR_EMPTY, on ? STAR_GOLD_RIM : STAR_EMPTY_RIM);
            }
            if (oneLine(font, width)) {
                g.drawString(font, detail(), x + starsEnd(font) + 4, y + 1, SOFT, false);
            } else {
                g.drawString(font, detail(), x, y + 12, SOFT, false);
            }
        }
    }
}
