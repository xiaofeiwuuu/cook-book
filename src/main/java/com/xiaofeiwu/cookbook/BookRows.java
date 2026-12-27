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

    /** A line centred on {@code x}, without the shadow the game's own centred text has: on paper that reads as a double image. */
    static void centred(GuiGraphics g, net.minecraft.client.gui.Font font, Component text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text) / 2, y, color, false);
    }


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
    /**
     * One thing in the cabinet. Whether it has been collected is not in here: the server says that, and the shelf asks
     * each time it is drawn.
     *
     * @param line  what will be written on it under the title
     * @param shows the food it will show under its glass, if it has a glass
     * @param have  how far the player is towards the goal, of {@code need}
     */
    record Prize(RewardPlan.Reward reward, ItemStack icon, Component title, Component line, List<Item> shows, Component goal, boolean reached, int have, int need) {
        boolean collected() {
            return Prizes.collected().contains(reward.id());
        }

        boolean open() {
            return reached && !collected();
        }

        void claim() {
            Prizes.claim(reward.id(), title.getString(), line.getString(), shows.stream().map(Progress::id).toList());
        }
    }

    /**
     * Shelves of the cabinet: the prizes stand in lines on wooden boards. One that is earned and not yet collected
     * glows and is collected with a click; one that is not earned is only a pale shape.
     */
    static final class ShelfRow implements Row {
        private static final int BOARD = 0xFF8A5A2B, BOARD_TOP = 0xFFB98A4E, BOARD_EDGE = 0xFF5E3B1A;
        private final List<Prize> prizes;
        private final int cell, size;

        ShelfRow(List<Prize> prizes) {
            this.prizes = prizes;
            this.size = 16;
            this.cell = size + 6;
        }

        private int perLine(int width) {
            return Math.max(1, (width - 4) / cell);
        }

        @Override
        public int height(Font font, int width) {
            int lines = (prizes.size() + perLine(width) - 1) / perLine(width);
            return lines * (size + 10) + 2;
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int per = perLine(width), left = x + (width - per * cell) / 2;
            boolean inView = my >= s.scrollTop() && my < s.scrollBottom();
            for (int i = 0; i < prizes.size(); i++) {
                int line = i / per, top = y + 2 + line * (size + 10);
                if (i % per == 0) {
                    // the board this line stands on, with the two brackets that hold it
                    int by = top + size + 1;
                    g.fill(x, by, x + width, by + 3, BOARD);
                    g.fill(x, by, x + width, by + 1, BOARD_TOP);
                    g.fill(x, by + 3, x + width, by + 4, BOARD_EDGE);
                    g.fill(x + 6, by + 4, x + 8, by + 6, BOARD_EDGE);
                    g.fill(x + width - 8, by + 4, x + width - 6, by + 6, BOARD_EDGE);
                }
                Prize prize = prizes.get(i);
                int px = left + (i % per) * cell + 3;
                boolean over = inView && mx >= px - 3 && mx < px + size + 3 && my >= top - 1 && my < top + size + 1;
                boolean collected = prize.collected(), open = prize.reached() && !collected;
                if (open) {
                    // a slow glow: this one is waiting to be taken
                    int alpha = (int) (110 + 70 * Math.sin(Util.getMillis() / 260.0));
                    g.fill(px - 2, top - 1, px + size + 2, top + size + 1, alpha << 24 | 0xF2C53A);
                    g.fill(px - 1, top, px + size + 1, top + size, 0xFFF8EFC8);
                } else if (over) {
                    g.fill(px - 2, top - 1, px + size + 2, top + size + 1, 0x40B9A57A);
                }
                g.renderFakeItem(prize.icon(), px, top);
                if (prize.reward().kind() == RewardPlan.Kind.CLOCHE && !prize.shows().isEmpty() && prize.reached()) {
                    // the food that will stand under the glass, small, where the glass is
                    g.pose().pushPose();
                    g.pose().translate(px + 4.5F, top + 2.5F, 120);
                    g.pose().scale(0.45F, 0.45F, 1);
                    g.renderFakeItem(new ItemStack(prize.shows().get(0)), 0, 0);
                    g.pose().popPose();
                }
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);      // above the item, which is drawn well in front of the page
                if (!prize.reached()) {
                    g.fill(px - 1, top, px + size + 1, top + size + 1, 0xC8EFE3C2);
                    // how far along, as a thin line under the shape
                    int bar = prize.need() <= 0 ? 0 : Math.min(size, size * prize.have() / prize.need());
                    g.fill(px, top + size - 1, px + size, top + size, 0xFFD9CBA3);
                    g.fill(px, top + size - 1, px + bar, top + size, 0xFF9A8A62);
                } else if (collected) {
                    g.drawString(s.font(), "\u2714", px + size - 5, top - 1, GREEN, false);
                } else {
                    g.drawString(s.font(), Component.literal("!").withStyle(ChatFormatting.BOLD), px + size - 3, top - 2, 0xFFC0392B, false);
                }
                g.pose().popPose();
                if (over) {
                    List<Component> lines = new java.util.ArrayList<>();
                    lines.add(prize.title().copy().withStyle(prize.reached() ? ChatFormatting.GOLD : ChatFormatting.WHITE));
                    if (prize.reward().kind() != RewardPlan.Kind.BANNER) {
                        lines.add(prize.icon().getItem().getDescription().copy().withStyle(ChatFormatting.GRAY));
                    }
                    lines.add(prize.goal().copy().withStyle(ChatFormatting.GRAY));
                    if (prize.reached() && !prize.line().getString().isEmpty()) {
                        lines.add(prize.line().copy().withStyle(ChatFormatting.AQUA));
                    }
                    if (prize.reward().kind() == RewardPlan.Kind.BANNER) {
                        lines.add(Component.translatable("gui.cookbook.prize_with_pattern").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    lines.add(open ? Component.translatable("gui.cookbook.prize_claim").withStyle(ChatFormatting.YELLOW)
                            : collected ? Component.translatable("gui.cookbook.prize_claimed").withStyle(ChatFormatting.GREEN)
                            : Component.translatable("gui.cookbook.prize_locked", prize.have(), prize.need()).withStyle(ChatFormatting.RED));
                    s.lines(lines);
                }
                if (open) {
                    s.action(px - 3, top - 1, size + 6, size + 2, prize::claim);
                }
            }
        }
    }

    /** The line at the head of the cabinet: a button that collects everything that is waiting, or a word on what the cabinet is for. */
    static final class ClaimAllRow implements Row {
        private final List<Prize> prizes;

        ClaimAllRow(List<Prize> prizes) {
            this.prizes = prizes;
        }

        @Override
        public int height(Font font, int width) {
            return Math.max(18, font.split(Component.translatable("gui.cookbook.cabinet_hint"), width).size() * 9 + 4);
        }

        @Override
        public void draw(CookBookScreen s, GuiGraphics g, int x, int y, int width, int mx, int my) {
            int open = (int) prizes.stream().filter(Prize::open).count();
            if (open == 0) {
                int line = y + 1;
                for (FormattedCharSequence part : s.font().split(Component.translatable("gui.cookbook.cabinet_hint"), width)) {
                    g.drawString(s.font(), part, x, line, SOFT, false);
                    line += 9;
                }
                return;
            }
            boolean over = mx >= x && mx < x + width && my >= y && my < y + 13 && my >= s.scrollTop() && my < s.scrollBottom();
            g.fill(x, y, x + width, y + 13, over ? 0xFFE0B23A : 0xFFF2C53A);
            g.fill(x, y + 12, x + width, y + 13, 0xFFB98A1E);
            centred(g, s.font(), Component.translatable("gui.cookbook.cabinet_claim_all", open), x + width / 2, y + 3, INK);
            s.action(x, y, width, 13, () -> prizes.stream().filter(Prize::open).forEach(Prize::claim));
        }
    }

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
            centred(g, s.font(), label, x + width / 2, y + 3, INK);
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
