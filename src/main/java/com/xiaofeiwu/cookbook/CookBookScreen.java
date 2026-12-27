package com.xiaofeiwu.cookbook;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.StatsCounter;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.xiaofeiwu.cookbook.BookRows.MilestoneRow;
import com.xiaofeiwu.cookbook.BookRows.Row;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Chef's Codex, drawn as an open book: every food on the left page (marked red, yellow or green), and on the right page
 * how to make the one you picked and where to find what it needs. It does not pause the game. Client only.
 */
public class CookBookScreen extends Screen {

    private static final int BOOK_W = 292, BOOK_H = 180, PAGE_W = 146;
    private static final int COLS = 6, ROWS = 5, CELL = 20;
    private static final int PER_PAGE = COLS * ROWS;

    static final int INK = 0xFF3B2A1A, SOFT = 0xFF7A6A52, GRAY = 0xFF9A9A9A, YELLOW = 0xFFC9A227, GREEN = 0xFF3E8E41;
    private static final int PAPER = 0xFFEFE3C2, PAPER_DARK = 0xFFE3D3A8, COVER = 0xFF4A2E17;

    private enum Filter {ALL, UNSEEN, OBTAINED, EATEN}

    private record CopyZone(int x, int y, int w, int h, String text) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Hit(int x, int y, int w, int h, Item item) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<FoodCatalog.Entry> foods = FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
    private FoodStatus[] statuses = new FoodStatus[foods.size()];
    private final List<Integer> shown = new ArrayList<>();       // indexes into foods, after the filter and the search
    private final List<Hit> hits = new ArrayList<>();             // the clickable icons on the right page, rebuilt every frame
    private final Deque<Item> history = new ArrayDeque<>();

    private FoodCategory category = FoodCategory.ALL;
    // the food chain: from an ingredient to everything that can be made of it
    private boolean chainMode;
    private Item chainItem;
    private List<FoodCatalog.Entry> chainAll;
    private final List<FoodCatalog.Entry> chainShown = new ArrayList<>();
    private Map<Item, FoodCatalog.Entry> everyFood;
    private boolean fromHistory;     // an item opened from the history row stays where it is in the row
    private CopyZone headerZone;
    private final List<CopyZone> copyZones = new ArrayList<>();   // text on the right page that copies itself when clicked, rebuilt every frame
    private String copied;
    private long copiedAt;
    // cookware: the stations (pots, grills, ...) the foods are made at, by the name shown to the player
    private Stations<Item> stations = new Stations<>(List.of(), i -> List.of());
    private String station;                       // the chosen one, null for every cookware
    private boolean stationMenu;
    private int stationScroll;
    private final int[] categoryTotal = new int[FoodCategory.values().length];
    private final int[] categoryEaten = new int[FoodCategory.values().length];
    private boolean showAchievements;
    private List<Row> achievementRows = List.of();
    private Filter filter = Filter.ALL;
    private int page;
    private EditBox search;
    private Item selected;
    private List<Row> rows = List.of();
    private int scroll;
    private int contentHeight;
    private int x0, y0;
    private int eaten, obtained;
    private int ticks;

    public CookBookScreen(Item select) {
        super(Component.translatable("gui.cookbook.title"));
        this.selected = select;
    }

    @Override
    protected void init() {
        x0 = (width - BOOK_W) / 2;
        y0 = (height - BOOK_H) / 2;
        String old = search == null ? "" : search.getValue();
        search = new EditBox(font, x0 + 13, y0 + 31, PAGE_W - 20 - 58 - 6, 12, Component.translatable("gui.cookbook.search"));
        search.setBordered(false);                       // drawn by the page instead, in the colours of the paper
        search.setTextColor(0xFF3B2A1A);
        search.setHint(Component.translatable("gui.cookbook.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(40);
        search.setValue(old);
        search.setResponder(s -> {
            page = 0;
            refilter();
        });
        addRenderableWidget(search);
        buildStations();
        requestStats();
        recount();
        if (selected != null) {
            select(selected, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ===================================================== data =========================================================

    private void requestStats() {
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        if (connection != null) {
            connection.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
        }
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (ticks % 100 == 0) {
            requestStats();
        }
        if (ticks % 10 == 0) {
            recount();
        }
    }

    private void recount() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        StatsCounter stats = minecraft.player.getStats();
        eaten = 0;
        obtained = 0;
        java.util.Arrays.fill(categoryTotal, 0);
        java.util.Arrays.fill(categoryEaten, 0);
        for (int i = 0; i < foods.size(); i++) {
            FoodStatus s = FoodCatalog.status(stats, foods.get(i));
            statuses[i] = s;
            int c = foods.get(i).category().ordinal();
            categoryTotal[c]++;
            categoryTotal[FoodCategory.ALL.ordinal()]++;
            if (s == FoodStatus.EATEN) {
                categoryEaten[c]++;
                categoryEaten[FoodCategory.ALL.ordinal()]++;
            }
            if (s == FoodStatus.EATEN) {
                eaten++;
            }
            if (s != FoodStatus.UNSEEN) {
                obtained++;
            }
        }
        refilter();
    }

    private void refilter() {
        if (chainMode) {
            chainShown.clear();
            String cq = FoodSearch.query(search == null ? null : search.getValue());
            for (FoodCatalog.Entry e : chainAll == null ? List.<FoodCatalog.Entry>of() : chainAll) {
                if (e.matches(cq)) {
                    chainShown.add(e);
                }
            }
            page = Math.min(page, pageCount() - 1);
            return;
        }
        shown.clear();
        String q = FoodSearch.query(search == null ? null : search.getValue());
        for (int i = 0; i < foods.size(); i++) {
            FoodStatus s = statuses[i] == null ? FoodStatus.UNSEEN : statuses[i];
            boolean pass = switch (filter) {
                case ALL -> true;
                case UNSEEN -> s == FoodStatus.UNSEEN;
                case OBTAINED -> s == FoodStatus.OBTAINED;
                case EATEN -> s == FoodStatus.EATEN;
            };
            FoodCatalog.Entry e = foods.get(i);
            if (pass && (category == FoodCategory.ALL || e.category() == category) && (station == null || stations.makes(station, e.item())) && e.matches(q)) {
                shown.add(i);
            }
        }
        page = Math.min(page, pageCount() - 1);
    }

    /** Which cookware each food is made at, by the name the player sees on the block, and how many foods each one makes. */
    private void buildStations() {
        Map<String, String> names = new java.util.HashMap<>();   // recipe type -> the name on screen
        List<Item> items = new ArrayList<>();
        for (FoodCatalog.Entry e : foods) {
            items.add(e.item());
        }
        stations = new Stations<>(items, item -> {
            List<String> at = new ArrayList<>();
            for (RecipeIndex.Entry r : RecipeIndex.recipesFor(item)) {
                at.add(names.computeIfAbsent(r.type(), RecipeStations::name));
            }
            String byHand = SourceTable.handStation(item);
            if (byHand != null) {
                at.add(names.computeIfAbsent(byHand, RecipeStations::name));
            }
            return at;
        });
    }

    private String stationLabel(String name) {
        return name.equals(Stations.NONE) ? Component.translatable("gui.cookbook.station_none").getString() : name;
    }

    private int pageCount() {
        int n = chainMode ? chainShown.size() : shown.size();
        return Math.max(1, (n + PER_PAGE - 1) / PER_PAGE);
    }

    /** The player's progress with any food, listed in the book or not (a raw food reached through a recipe). Null for things that are not food. */
    FoodStatus statusOf(Item item) {
        if (minecraft == null || minecraft.player == null || !FoodCatalog.isFood(item)) {
            return null;
        }
        return FoodCatalog.status(minecraft.player.getStats(), item);
    }

    static int colorOf(FoodStatus s) {
        return s == FoodStatus.EATEN ? GREEN : s == FoodStatus.OBTAINED ? YELLOW : GRAY;
    }

    // ===================================================== opening a page ================================================

    /** Opens an item's page. {@code remember}: it was reached by clicking an icon, so the page we leave can be gone back to. */
    private void select(Item item, boolean remember) {
        if (remember) {
            if (selected != null && selected != item) {
                history.push(selected);
            }
        } else {
            history.clear();
        }
        show(item);
    }

    private void show(Item item) {
        if (!fromHistory) {
            BookHistory.remember(item);
        }
        showAchievements = false;
        selected = item;
        scroll = 0;
        rows = BookPages.of(item, minecraft == null ? null : minecraft.player);
    }

    static final int LINK = 0xFF2F5D8A;

    /** Marks a stretch of text on the right page as one that copies {@code text} when it is clicked, and underlines it. */
    void copyZone(GuiGraphics g, int x, int y, int w, int h, String text) {
        copyZones.add(new CopyZone(x, y, w, h, text));
        for (int ly = y + 9; ly < y + h; ly += 10) {
            g.fill(x, ly, x + Math.min(w, 100), ly + 1, 0x802F5D8A);
        }
    }

    /** The font the rows of the page are written in. */
    net.minecraft.client.gui.Font font() {
        return font;
    }

    /** Remembers that an icon of this item is drawn here, so a click on it can open that item. */
    void hit(int x, int y, int w, int h, Item item) {
        hits.add(new Hit(x, y, w, h, item));
    }

    /** Draws an icon on the right page and remembers where it is so a click can open that item. */
    void icon(GuiGraphics g, ItemStack stack, int x, int y, int mx, int my) {
        g.fill(x, y, x + 18, y + 18, 0xFFC9B88A);
        g.fill(x + 1, y + 1, x + 17, y + 17, 0xFFF3E9CD);
        g.renderItem(stack, x + 1, y + 1);
        g.renderItemDecorations(font, stack, x + 1, y + 1);
        hit(x, y, 18, 18, stack.getItem());
    }

    // ===================================================== drawing =======================================================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        // the book
        g.fill(x0 - 6, y0 - 6, x0 + BOOK_W + 6, y0 + BOOK_H + 6, COVER);
        g.fill(x0, y0, x0 + PAGE_W, y0 + BOOK_H, PAPER);
        g.fill(x0 + PAGE_W, y0, x0 + BOOK_W, y0 + BOOK_H, PAPER);
        g.fill(x0 + PAGE_W - 3, y0, x0 + PAGE_W, y0 + BOOK_H, PAPER_DARK);
        g.fill(x0 + PAGE_W, y0, x0 + PAGE_W + 3, y0 + BOOK_H, PAPER_DARK);
        g.fill(x0 + PAGE_W - 1, y0, x0 + PAGE_W + 1, y0 + BOOK_H, 0xFFA8946A);

        drawHistory(g, mouseX, mouseY);
        drawCategoryTabs(g, mouseX, mouseY);
        drawLeft(g, mouseX, mouseY);
        drawRight(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick); // the search box
        if (stationMenu) {
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 400.0F);   // above the item icons of the left page, which are drawn at about 150
            drawStationMenu(g, mouseX, mouseY);
            g.pose().popPose();
        }
        if (!stationMenu) {
            drawTooltips(g, mouseX, mouseY);
        }
    }

    private static final int TAB_W = 40, TAB_H = 20, TAB_STEP = 21, TABS_PER_SIDE = 6;

    /** x, y, width, height of tab i: the first six down the left edge of the book, the rest down the right edge. */
    private int[] tabRect(int i) {
        boolean left = i < TABS_PER_SIDE;
        int row = left ? i : i - TABS_PER_SIDE;
        int x = left ? Math.max(2, x0 - 6 - TAB_W) : Math.min(width - TAB_W - 2, x0 + BOOK_W + 6);
        return new int[]{x, y0 + 4 + row * TAB_STEP, TAB_W + 6, TAB_H};
    }

    private boolean overTab(int i, double mx, double my) {
        int[] r = tabRect(i);
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    /** The shelves, as tabs down both edges of the book. */
    private void drawCategoryTabs(GuiGraphics g, int mx, int my) {
        FoodCategory[] all = FoodCategory.values();
        for (int i = 0; i < all.length; i++) {
            boolean on = all[i] == category;
            boolean left = i < TABS_PER_SIDE;
            boolean empty = categoryTotal[all[i].ordinal()] == 0;
            int[] r = tabRect(i);
            int shift = on ? 0 : (left ? 3 : -3);          // the open one sticks out further
            int x = r[0] + shift;
            g.fill(x, r[1], x + r[2], r[1] + r[3], 0xFF2E1B0C);
            g.fill(x + 1, r[1] + 1, x + r[2] - 1, r[1] + r[3] - 1, on ? PAPER : overTab(i, mx, my) ? 0xFF6B4527 : 0xFF5B3A1E);
            g.drawCenteredString(font, Component.translatable("category.cookbook." + all[i].name().toLowerCase(Locale.ROOT)), x + r[2] / 2, r[1] + 6,
                    on ? INK : empty ? 0xFF8A7650 : 0xFFEFE3C2);
        }
    }

    // ===================================================== the history row along the top ======================================

    private static final int HIST_CELL = 20;

    private int historyY() {
        return Math.max(2, y0 - 28);
    }

    private int historyX(int i) {
        return x0 + 30 + i * HIST_CELL;
    }

    private boolean overClear(double mx, double my) {
        int y = historyY();
        return mx >= x0 + BOOK_W - 30 && mx < x0 + BOOK_W + 4 && my >= y && my < y + 18;
    }

    /** The foods that were looked at, newest first, on a strip above the book: one click and the page is open again. */
    private void drawHistory(GuiGraphics g, int mx, int my) {
        int y = historyY();
        g.fill(x0 - 6, y - 3, x0 + BOOK_W + 6, y + 21, COVER);
        g.drawString(font, Component.translatable("gui.cookbook.history"), x0 + 2, y + 5, 0xFFEFE3C2, false);
        List<Item> items = BookHistory.items();
        if (items.isEmpty()) {
            g.drawString(font, Component.translatable("gui.cookbook.history_empty"), historyX(0), y + 5, 0xFFB9A57A, false);
        }
        for (int i = 0; i < items.size(); i++) {
            int cx = historyX(i);
            boolean on = items.get(i) == selected;
            boolean over = mx >= cx && mx < cx + 18 && my >= y && my < y + 18;
            g.fill(cx, y, cx + 18, y + 18, on ? PAPER : over ? 0xFFEFE3C2 : 0xFFC9B88A);
            g.fill(cx + 1, y + 1, cx + 17, y + 17, 0xFFF3E9CD);
            g.renderItem(new ItemStack(items.get(i)), cx + 1, y + 1);
        }
        if (!items.isEmpty()) {
            g.drawString(font, Component.translatable("gui.cookbook.history_clear"), x0 + BOOK_W - 28, y + 5, overClear(mx, my) ? 0xFFFFFFFF : 0xFFB9A57A, false);
        }
    }

    // ===================================================== the food chain =====================================================

    /** Every food in the game, also the raw ones the list leaves out, by item. */
    private Map<Item, FoodCatalog.Entry> everyFood() {
        if (everyFood == null) {
            everyFood = new java.util.LinkedHashMap<>();
            for (FoodCatalog.Entry e : FoodCatalog.all()) {
                everyFood.put(e.item(), e);
            }
        }
        return everyFood;
    }

    private void enterChain() {
        chainMode = true;
        showAchievements = false;
        stationMenu = false;
        if (chainAll == null) {
            buildChainCandidates();
        }
        page = 0;
        scroll = 0;
        refilter();
        rows = chainItem == null ? List.of() : BookPages.chain(chainItem, everyFood(), category);
    }

    private void exitChain() {
        chainMode = false;
        page = 0;
        scroll = 0;
        refilter();
        rows = selected == null ? List.of() : BookPages.of(selected, minecraft == null ? null : minecraft.player);
    }

    /** The ingredients worth searching for: everything the foods are made of, up to three steps back, the most useful first. */
    private void buildChainCandidates() {
        Map<Item, Integer> uses = new java.util.HashMap<>();
        List<FoodCatalog.Entry> entries = new ArrayList<>();
        for (Item item : RecipeIndex.upstream(everyFood().keySet(), 3)) {
            int n = 0;
            for (Item made : RecipeIndex.madeWith(item)) {
                if (everyFood().containsKey(made)) {
                    n++;
                }
            }
            uses.put(item, n);
            entries.add(FoodCatalog.entryOf(item));
        }
        entries.sort((a, b) -> {
            int c = Integer.compare(uses.get(b.item()), uses.get(a.item()));
            return c != 0 ? c : a.nameLower().compareTo(b.nameLower());
        });
        chainAll = entries;
    }

    private void selectChain(Item item) {
        chainItem = item;
        scroll = 0;
        rows = BookPages.chain(item, everyFood(), category);
    }

    /** A click on an icon of the chain: a food opens its page, anything else shows what can be made of it in turn. */
    private void chainOpen(Item item) {
        if (everyFood().containsKey(item)) {
            exitChain();
            select(item, false);
        } else {
            selectChain(item);
        }
    }

    /** The left page in this mode: a search for ingredients instead of foods. */
    private void drawChainLeft(GuiGraphics g, int mx, int my) {
        g.drawCenteredString(font, Component.translatable("gui.cookbook.chain_tab").withStyle(ChatFormatting.BOLD), x0 + PAGE_W / 2, y0 + 8, INK);
        g.drawCenteredString(font, Component.translatable("gui.cookbook.chain_hint"), x0 + PAGE_W / 2, y0 + 19, SOFT);
        g.fill(x0 + 10, y0 + 30, x0 + 10 + PAGE_W - 20 - 58, y0 + 44, 0xFFA8946A);
        g.fill(x0 + 11, y0 + 31, x0 + 10 + PAGE_W - 20 - 59, y0 + 43, 0xFFF3E9CD);
        int gx = x0 + 13, gy = y0 + 62;
        int first = page * PER_PAGE;
        for (int n = 0; n < PER_PAGE && first + n < chainShown.size(); n++) {
            FoodCatalog.Entry e = chainShown.get(first + n);
            int cx = gx + (n % COLS) * CELL, cy = gy + (n / COLS) * CELL;
            boolean sel = e.item() == chainItem;
            g.fill(cx, cy, cx + 18, cy + 18, sel ? INK : 0xFFC9B88A);
            g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0xFFF3E9CD);
            g.renderItem(new ItemStack(e.item()), cx + 1, cy + 1);
        }
        if (chainShown.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.cookbook.empty"), x0 + PAGE_W / 2, y0 + 100, SOFT);
        }
        int py = y0 + BOOK_H - 14;
        g.drawString(font, "<", x0 + 14, py, page > 0 ? INK : 0xFFC9B88A, false);
        g.drawString(font, ">", x0 + PAGE_W - 20, py, page < pageCount() - 1 ? INK : 0xFFC9B88A, false);
        g.drawCenteredString(font, Component.translatable("gui.cookbook.page", page + 1, pageCount()), x0 + PAGE_W / 2, py, SOFT);
    }

    private boolean chainTooltip(GuiGraphics g, int mx, int my) {
        int gx = x0 + 13, gy = y0 + 62;
        if (mx >= gx && my >= gy && mx < gx + COLS * CELL && my < gy + ROWS * CELL) {
            int idx = page * PER_PAGE + (my - gy) / CELL * COLS + (mx - gx) / CELL;
            if (idx < chainShown.size()) {
                Item item = chainShown.get(idx).item();
                int n = 0;
                for (Item made : RecipeIndex.madeWith(item)) {
                    if (everyFood().containsKey(made)) {
                        n++;
                    }
                }
                g.renderComponentTooltip(font, List.of(ItemNames.of(new ItemStack(item)),
                        Component.translatable("gui.cookbook.chain_uses", n).withStyle(ChatFormatting.GRAY)), mx, my);
            }
            return true;
        }
        return false;
    }

    /** The right page in this mode: what can be made of the chosen ingredient, step by step. */
    private void drawChainRight(GuiGraphics g, int mx, int my) {
        int rx = rightX(), rw = rightW();
        if (chainItem == null) {
            g.drawCenteredString(font, Component.translatable("gui.cookbook.chain_pick"), x0 + PAGE_W + PAGE_W / 2, y0 + 70, SOFT);
            return;
        }
        ItemStack stack = new ItemStack(chainItem);
        g.fill(rx, y0 + 12, rx + 36, y0 + 48, 0xFFC9B88A);
        g.fill(rx + 1, y0 + 13, rx + 35, y0 + 47, 0xFFF3E9CD);
        g.pose().pushPose();
        g.pose().translate(rx + 2, y0 + 14, 0);
        g.pose().scale(2.0F, 2.0F, 1.0F);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        int line = 0;
        for (FormattedCharSequence seq : font.split(ItemNames.of(stack), rw - 42)) {
            if (line < 2) {
                g.drawString(font, seq, rx + 42, y0 + 14 + line * 10, LINK, false);
            }
            line++;
        }
        headerZone = new CopyZone(rx + 42, y0 + 14, rw - 42, Math.min(line, 2) * 10, ItemNames.copyable(stack));
        g.fill(headerZone.x(), headerZone.y() + headerZone.h() - 1, headerZone.x() + Math.min(headerZone.w(), 100), headerZone.y() + headerZone.h(), 0x802F5D8A);
        drawScrollRows(g, mx, my);
        if (headerZone != null) {
            copyZones.add(headerZone);
            headerZone = null;
        }
    }

    /** The scrolling part of the right page: the rows, their scroll bar, and the clean-up of what has scrolled out of sight. */
    private void drawScrollRows(GuiGraphics g, int mx, int my) {
        int rx = rightX(), rw = rightW();
        int top = scrollTop(), bottom = scrollBottom();
        g.enableScissor(rx - 2, top, rx + rw + 4, bottom);
        int y = top - scroll;
        int total = 0;
        for (Row row : rows) {
            int h = row.height(font, rw - 6);
            if (y + h > top && y < bottom) {
                row.draw(this, g, rx, y, rw - 6, mx, my);
            }
            y += h;
            total += h;
        }
        g.disableScissor();
        contentHeight = total;
        int visible = bottom - top;
        if (total > visible) {
            int barH = Math.max(12, visible * visible / total);
            int barY = top + (visible - barH) * scroll / Math.max(1, total - visible);
            g.fill(rx + rw + 1, top, rx + rw + 3, bottom, 0xFFD9C99A);
            g.fill(rx + rw + 1, barY, rx + rw + 3, barY + barH, 0xFF8A7650);
        }
        hits.removeIf(h -> h.y() + h.h() <= top || h.y() >= bottom);
        copyZones.removeIf(z -> z.y() + z.h() <= top || z.y() >= bottom);
    }

    /** Clicks in this mode: the left page is a list of ingredients, the icons on the right follow the chain. @return true if the click was used */
    private boolean chainClick(double mx, double my) {
        FoodCategory[] cats = FoodCategory.values();
        for (int i = 0; i < cats.length; i++) {
            if (overTab(i, mx, my)) {
                category = cats[i];
                if (chainItem != null) {
                    scroll = 0;
                    rows = BookPages.chain(chainItem, everyFood(), category);
                }
                return true;
            }
        }
        if (mx >= x0 && mx < x0 + PAGE_W) {
            int gx = x0 + 13, gy = y0 + 62;
            if (mx >= gx && my >= gy && mx < gx + COLS * CELL && my < gy + ROWS * CELL) {
                int idx = page * PER_PAGE + (int) ((my - gy) / CELL) * COLS + (int) ((mx - gx) / CELL);
                if (idx < chainShown.size()) {
                    selectChain(chainShown.get(idx).item());
                }
                return true;
            }
            int py = y0 + BOOK_H - 16;
            if (my >= py && my < py + 14) {
                if (mx >= x0 + 10 && mx < x0 + 30 && page > 0) {
                    page--;
                } else if (mx >= x0 + PAGE_W - 26 && mx < x0 + PAGE_W - 6 && page < pageCount() - 1) {
                    page++;
                }
            }
            return true;       // nothing else on this page works in this mode
        }
        for (Hit h : hits) {
            if (h.contains(mx, my)) {
                chainOpen(h.item());
                return true;
            }
        }
        return false;
    }

    private void drawLeft(GuiGraphics g, int mx, int my) {
        if (chainMode) {
            drawChainLeft(g, mx, my);
            return;
        }
        g.drawCenteredString(font, Component.translatable("gui.cookbook.title").withStyle(ChatFormatting.BOLD), x0 + PAGE_W / 2, y0 + 8, INK);
        g.drawCenteredString(font, Component.translatable("gui.cookbook.progress", eaten, foods.size(), obtained), x0 + PAGE_W / 2, y0 + 19, SOFT);
        // the search box's own page-coloured frame
        g.fill(x0 + 10, y0 + 30, x0 + 10 + PAGE_W - 20 - 58, y0 + 44, 0xFFA8946A);
        g.fill(x0 + 11, y0 + 31, x0 + 10 + PAGE_W - 20 - 59, y0 + 43, 0xFFF3E9CD);
        // the cookware button, right of the search box
        int bx = x0 + 10 + PAGE_W - 20 - 56, by = y0 + 31;
        boolean overButton = mx >= bx && mx < bx + 56 && my >= by && my < by + 12;
        g.fill(bx, by, bx + 56, by + 12, station != null ? INK : overButton ? 0xFFB9A57A : 0xFFC9B88A);
        Component buttonText = station == null ? Component.translatable("gui.cookbook.station") : Component.literal(stationLabel(station));
        g.drawCenteredString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(buttonText, 52)), bx + 28, by + 2, station != null ? 0xFFFFFFFF : INK);
        // filter tabs
        Filter[] all = Filter.values();
        int tabW = (PAGE_W - 20) / all.length;
        for (int i = 0; i < all.length; i++) {
            int tx = x0 + 10 + i * tabW;
            boolean on = all[i] == filter;
            g.fill(tx, y0 + 46, tx + tabW - 1, y0 + 58, on ? INK : 0xFFC9B88A);
            g.drawCenteredString(font, Component.translatable("gui.cookbook.filter." + all[i].name().toLowerCase(Locale.ROOT)), tx + tabW / 2, y0 + 48, on ? 0xFFFFFFFF : INK);
        }
        // the grid
        int gx = x0 + 13, gy = y0 + 62;
        int first = page * PER_PAGE;
        for (int n = 0; n < PER_PAGE && first + n < shown.size(); n++) {
            int idx = shown.get(first + n);
            int cx = gx + (n % COLS) * CELL, cy = gy + (n / COLS) * CELL;
            FoodStatus s = statuses[idx] == null ? FoodStatus.UNSEEN : statuses[idx];
            boolean sel = foods.get(idx).item() == selected;
            g.fill(cx, cy, cx + 18, cy + 18, sel ? INK : colorOf(s));
            g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0xFFF3E9CD);
            if (s == FoodStatus.UNSEEN) {
                if (GrayIcons.draw(g, foods.get(idx).item(), cx + 1, cy + 1)) {
                    // a real grey picture of the item, nothing more to do
                } else {
                // no texture to make grey from: drawn dark, then washed over with grey
                RenderSystem.setShaderColor(0.55F, 0.55F, 0.55F, 1.0F);
                g.renderItem(new ItemStack(foods.get(idx).item()), cx + 1, cy + 1);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0x70A0A0A0);
                }
            } else {
                g.renderItem(new ItemStack(foods.get(idx).item()), cx + 1, cy + 1);
            }
            if (sel) {
                g.fill(cx, cy, cx + 18, cy + 1, colorOf(s));
                g.fill(cx, cy + 17, cx + 18, cy + 18, colorOf(s));
            }
        }
        if (shown.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.cookbook.empty"), x0 + PAGE_W / 2, y0 + 100, SOFT);
        }
        // page turning
        int py = y0 + BOOK_H - 14;
        g.drawString(font, "<", x0 + 14, py, page > 0 ? INK : 0xFFC9B88A, false);
        g.drawString(font, ">", x0 + PAGE_W - 20, py, page < pageCount() - 1 ? INK : 0xFFC9B88A, false);
        g.drawCenteredString(font, Component.translatable("gui.cookbook.page", page + 1, pageCount()), x0 + PAGE_W / 2, py, SOFT);
    }

    private static final int MENU_ROW = 11;

    private int menuX() {
        return x0 + 8;
    }

    private int menuY() {
        return y0 + 45;
    }

    private int menuW() {
        return PAGE_W - 16;
    }

    private int menuH() {
        return 122;
    }

    private int menuRows() {
        return (menuH() - 16) / MENU_ROW;
    }

    private int maxMenuScroll() {
        return Math.max(0, stations.names().size() + 1 - menuRows());   // +1: the "every cookware" row
    }

    /** The list of cookware that opens over the left page. */
    private void drawStationMenu(GuiGraphics g, int mx, int my) {
        int x = menuX(), y = menuY(), w = menuW(), h = menuH();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF2E1B0C);
        g.fill(x, y, x + w, y + h, PAPER);
        g.drawString(font, Component.translatable("gui.cookbook.station_pick").copy().withStyle(ChatFormatting.BOLD), x + 4, y + 3, INK, false);
        int rows = menuRows();
        for (int r = 0; r < rows; r++) {
            int idx = stationScroll + r;
            if (idx > stations.names().size()) {
                break;
            }
            int ry = y + 14 + r * MENU_ROW;
            boolean all = idx == 0;
            String name = all ? null : stations.names().get(idx - 1);
            boolean chosen = all ? station == null : name.equals(station);
            boolean hover = mx >= x && mx < x + w - 4 && my >= ry && my < ry + MENU_ROW;
            if (chosen || hover) {
                g.fill(x + 2, ry, x + w - 6, ry + MENU_ROW - 1, chosen ? 0xFFC9B88A : 0xFFE3D3A8);
            }
            Component label = all ? Component.translatable("gui.cookbook.station_all") : Component.literal(stationLabel(name) + " (" + stations.count(name) + ")");
            g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(label, w - 14)), x + 4, ry + 1, INK, false);
        }
        int total = stations.names().size() + 1;
        if (total > rows) {
            int barH = Math.max(10, (menuH() - 16) * rows / total);
            int barY = y + 14 + ((menuH() - 16) - barH) * stationScroll / Math.max(1, maxMenuScroll());
            g.fill(x + w - 4, y + 14, x + w - 2, y + h - 2, 0xFFD9C99A);
            g.fill(x + w - 4, barY, x + w - 2, barY + barH, 0xFF8A7650);
        }
    }

    private int rightX() {
        return x0 + PAGE_W + 12;
    }

    private int rightW() {
        return PAGE_W - 24;
    }

    int scrollTop() {
        return showAchievements ? y0 + 26 : y0 + 52;
    }

    int scrollBottom() {
        return y0 + BOOK_H - 8;
    }

    private void drawRight(GuiGraphics g, int mx, int my) {
        hits.clear();
        copyZones.clear();
        int rx = rightX(), rw = rightW();
        // the tab in the corner that switches between a food's page and the goals
        int tabX = x0 + BOOK_W - 40;
        boolean overTab = mx >= tabX && mx < tabX + 32 && my >= y0 + 1 && my < y0 + 12;
        g.fill(tabX, y0 + 1, tabX + 32, y0 + 12, showAchievements ? INK : overTab ? 0xFFB9A57A : 0xFFC9B88A);
        g.drawCenteredString(font, Component.translatable(showAchievements ? "gui.cookbook.close_achievements" : "gui.cookbook.achievements"), tabX + 16, y0 + 3, showAchievements ? 0xFFFFFFFF : INK);
        // and the one beside it for the food chain
        int chainX = x0 + BOOK_W - 80;
        boolean overChain = mx >= chainX && mx < chainX + 36 && my >= y0 + 1 && my < y0 + 12;
        g.fill(chainX, y0 + 1, chainX + 36, y0 + 12, chainMode ? INK : overChain ? 0xFFB9A57A : 0xFFC9B88A);
        g.drawCenteredString(font, Component.translatable(chainMode ? "gui.cookbook.close_achievements" : "gui.cookbook.chain_tab"), chainX + 18, y0 + 3, chainMode ? 0xFFFFFFFF : INK);
        if (showAchievements) {
            drawAchievements(g, mx, my);
            return;
        }
        if (chainMode) {
            drawChainRight(g, mx, my);
            return;
        }
        if (selected == null) {
            g.drawCenteredString(font, Component.translatable("gui.cookbook.pick"), x0 + PAGE_W + PAGE_W / 2, y0 + 70, SOFT);
            int line = 0;
            for (FormattedCharSequence seq : font.split(Component.translatable("gui.cookbook.hold_hint"), rw)) {
                g.drawString(font, seq, rx, y0 + 90 + line * 10, SOFT, false);
                line++;
            }
            return;
        }
        // header: icon, name and where the player has got to
        ItemStack stack = new ItemStack(selected);
        g.fill(rx, y0 + 12, rx + 36, y0 + 48, 0xFFC9B88A);
        g.fill(rx + 1, y0 + 13, rx + 35, y0 + 47, 0xFFF3E9CD);
        g.pose().pushPose();
        g.pose().translate(rx + 2, y0 + 14, 0);
        g.pose().scale(2.0F, 2.0F, 1.0F);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        int line = 0;
        for (FormattedCharSequence seq : font.split(ItemNames.of(stack), rw - 42)) {
            if (line < 2) {
                g.drawString(font, seq, rx + 42, y0 + 14 + line * 10, LINK, false);
            }
            line++;
        }
        headerZone = new CopyZone(rx + 42, y0 + 14, rw - 42, Math.min(line, 2) * 10, ItemNames.copyable(stack));
        g.fill(headerZone.x(), headerZone.y() + headerZone.h() - 1, headerZone.x() + Math.min(headerZone.w(), 100), headerZone.y() + headerZone.h(), 0x802F5D8A);
        FoodStatus status = statusOf(selected);
        if (status != null) {
            boolean cake = selected == net.minecraft.world.item.Items.CAKE;
            Component label = cake ? Component.translatable("gui.cookbook.status.cake")
                    : Component.translatable("gui.cookbook.status." + status.name().toLowerCase(Locale.ROOT));
            int ly = y0 + 14 + Math.min(line, 2) * 10 + 2;
            g.fill(rx + 42, ly + 1, rx + 46, ly + 5, colorOf(status));
            for (FormattedCharSequence seq : font.split(label, rw - 54)) {
                g.drawString(font, seq, rx + 50, ly, SOFT, false);
                ly += 10;
            }
        }
        if (!history.isEmpty()) {
            g.drawString(font, "< " + Component.translatable("gui.cookbook.back").getString(), rx, y0 + 1 + 0, SOFT, false);
        }
        // the scrolling part
        int top = scrollTop(), bottom = scrollBottom();
        g.enableScissor(rx - 2, top, rx + rw + 4, bottom);
        int y = top - scroll;
        int total = 0;
        for (Row row : rows) {
            int h = row.height(font, rw - 6);
            if (y + h > top && y < bottom) {
                row.draw(this, g, rx, y, rw - 6, mx, my);
            }
            y += h;
            total += h;
        }
        g.disableScissor();
        contentHeight = total;
        int visible = bottom - top;
        if (total > visible) {
            int barH = Math.max(12, visible * visible / total);
            int barY = top + (visible - barH) * scroll / Math.max(1, total - visible);
            g.fill(rx + rw + 1, top, rx + rw + 3, bottom, 0xFFD9C99A);
            g.fill(rx + rw + 1, barY, rx + rw + 3, barY + barH, 0xFF8A7650);
        }
        hits.removeIf(h -> h.y() + h.h() <= top || h.y() >= bottom); // icons scrolled out of the page cannot be clicked
        copyZones.removeIf(z -> z.y() + z.h() <= top || z.y() >= bottom);
        if (headerZone != null) {
            copyZones.add(headerZone);
            headerZone = null;
        }
        if (copied != null && System.currentTimeMillis() - copiedAt < 2500) {
            g.drawString(font, Component.translatable("gui.cookbook.copied", copied), rx, y0 + BOOK_H - 9, 0xFF3E8E41, false);
        }
    }

    private void drawAchievements(GuiGraphics g, int mx, int my) {
        int rx = rightX(), rw = rightW();
        List<Milestones.Milestone> all = Milestones.list(foods.size());
        int done = 0;
        for (Milestones.Milestone m : all) {
            if (Milestones.reached(m, eaten, obtained, foods.size())) {
                done++;
            }
        }
        g.drawString(font, Component.translatable("gui.cookbook.achievements").copy().withStyle(ChatFormatting.BOLD), rx, y0 + 4, INK, false);
        g.drawString(font, Component.translatable("gui.cookbook.achievement_count", done, all.size()), rx, y0 + 15, SOFT, false);
        List<Row> list = new ArrayList<>();
        for (Milestones.Milestone m : all) {
            list.add(new MilestoneRow(m, eaten, obtained, foods.size()));
        }
        rows = list;
        drawScrollRows(g, mx, my);
    }

    private void drawTooltips(GuiGraphics g, int mx, int my) {
        // the history row
        List<Item> recent = BookHistory.items();
        for (int i = 0; i < recent.size(); i++) {
            int cx = historyX(i), cy = historyY();
            if (mx >= cx && mx < cx + 18 && my >= cy && my < cy + 18) {
                g.renderComponentTooltip(font, List.of(ItemNames.of(new ItemStack(recent.get(i)))), mx, my);
                return;
            }
        }
        // the category tabs
        FoodCategory[] cats = FoodCategory.values();
        for (int i = 0; i < cats.length; i++) {
            if (overTab(i, mx, my)) {
                int c = cats[i].ordinal();
                g.renderComponentTooltip(font, List.of(Component.translatable("category.cookbook." + cats[i].name().toLowerCase(Locale.ROOT)),
                        Component.translatable("gui.cookbook.category_progress", categoryEaten[c], categoryTotal[c]).withStyle(ChatFormatting.GRAY)), mx, my);
                return;
            }
        }
        if (chainMode && chainTooltip(g, mx, my)) {
            return;
        }
        // the left page
        int gx = x0 + 13, gy = y0 + 62;
        if (!chainMode && mx >= gx && my >= gy && mx < gx + COLS * CELL && my < gy + ROWS * CELL) {
            int n = (my - gy) / CELL * COLS + (mx - gx) / CELL;
            int idx = page * PER_PAGE + n;
            if (idx < shown.size()) {
                FoodCatalog.Entry e = foods.get(shown.get(idx));
                FoodStatus s = statuses[shown.get(idx)] == null ? FoodStatus.UNSEEN : statuses[shown.get(idx)];
                List<Component> tip = new ArrayList<>();
                tip.add(ItemNames.of(new ItemStack(e.item())));
                tip.add(Component.translatable("gui.cookbook.status." + s.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
                g.renderComponentTooltip(font, tip, mx, my);
            }
            return;
        }
        for (CopyZone z : copyZones) {
            if (z.contains(mx, my)) {
                g.renderComponentTooltip(font, List.of(Component.translatable("gui.cookbook.copy_hint", z.text())), mx, my);
                return;
            }
        }
        for (Hit h : hits) {
            if (h.contains(mx, my)) {
                List<Component> tip = new ArrayList<>(getTooltipFromItem(minecraft, new ItemStack(h.item())));
                tip.add(Component.translatable("gui.cookbook.click_hint").withStyle(ChatFormatting.DARK_GRAY));
                g.renderComponentTooltip(font, tip, mx, my);
                return;
            }
        }
    }

    // ===================================================== input =========================================================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        // the history row: a food to open again, or "clear"
        List<Item> recent = BookHistory.items();
        for (int i = 0; i < recent.size(); i++) {
            int cx = historyX(i), cy = historyY();
            if (mx >= cx && mx < cx + 18 && my >= cy && my < cy + 18 && !stationMenu) {
                fromHistory = true;
                try {
                    select(recent.get(i), false);
                } finally {
                    fromHistory = false;
                }
                return true;
            }
        }
        if (!recent.isEmpty() && overClear(mx, my) && !stationMenu) {
            BookHistory.clear();
            return true;
        }
        if (chainMode && chainClick(mx, my)) {
            return true;
        }
        // the cookware list, when open, takes every click
        if (stationMenu) {
            int x = menuX(), y = menuY(), w = menuW();
            if (mx >= x && mx < x + w && my >= y + 14 && my < y + menuH()) {
                int idx = stationScroll + (int) ((my - y - 14) / MENU_ROW);
                if (idx == 0) {
                    station = null;
                } else if (idx <= stations.names().size()) {
                    station = stations.names().get(idx - 1);
                } else {
                    return true;
                }
                stationMenu = false;
                page = 0;
                refilter();
                return true;
            }
            stationMenu = false;       // a click anywhere else closes it
            return true;
        }
        int bx = x0 + 10 + PAGE_W - 20 - 56, by = y0 + 31;
        if (mx >= bx && mx < bx + 56 && my >= by && my < by + 12) {
            stationMenu = true;
            stationScroll = 0;
            return true;
        }
        // the category tabs
        FoodCategory[] cats = FoodCategory.values();
        for (int i = 0; i < cats.length; i++) {
            if (overTab(i, mx, my)) {
                category = cats[i];
                page = 0;
                refilter();
                return true;
            }
        }
        // the corner tab for the food chain
        int chainTabX = x0 + BOOK_W - 80;
        if (mx >= chainTabX && mx < chainTabX + 36 && my >= y0 + 1 && my < y0 + 12) {
            if (chainMode) {
                exitChain();
            } else {
                enterChain();
            }
            return true;
        }
        // the corner tab
        int tabX = x0 + BOOK_W - 40;
        if (mx >= tabX && mx < tabX + 32 && my >= y0 + 1 && my < y0 + 12) {
            showAchievements = !showAchievements;
            if (showAchievements && chainMode) {
                chainMode = false;
                page = 0;
                refilter();
            }
            scroll = 0;
            if (!showAchievements && selected != null) {
                rows = BookPages.of(selected, minecraft == null ? null : minecraft.player);
            }
            return true;
        }
        // filter tabs
        Filter[] all = Filter.values();
        int tabW = (PAGE_W - 20) / all.length;
        if (my >= y0 + 46 && my < y0 + 58 && mx >= x0 + 10 && mx < x0 + 10 + tabW * all.length) {
            filter = all[(int) ((mx - x0 - 10) / tabW)];
            page = 0;
            refilter();
            return true;
        }
        // the grid
        int gx = x0 + 13, gy = y0 + 62;
        if (mx >= gx && my >= gy && mx < gx + COLS * CELL && my < gy + ROWS * CELL) {
            int idx = page * PER_PAGE + (int) ((my - gy) / CELL) * COLS + (int) ((mx - gx) / CELL);
            if (idx < shown.size()) {
                select(foods.get(shown.get(idx)).item(), false);
            }
            return true;
        }
        // page turning
        int py = y0 + BOOK_H - 16;
        if (my >= py && my < py + 14) {
            if (mx >= x0 + 10 && mx < x0 + 30 && page > 0) {
                page--;
                return true;
            }
            if (mx >= x0 + PAGE_W - 26 && mx < x0 + PAGE_W - 6 && page < pageCount() - 1) {
                page++;
                return true;
            }
        }
        // the right page: back, and the icons
        if (!showAchievements && !chainMode && selected != null && !history.isEmpty() && my < y0 + 11 && my >= y0 - 2 && mx >= rightX() && mx < rightX() + 50) {
            show(history.pop());
            return true;
        }
        for (CopyZone z : copyZones) {
            if (z.contains(mx, my)) {
                if (minecraft != null) {
                    minecraft.keyboardHandler.setClipboard(z.text());
                }
                copied = z.text();
                copiedAt = System.currentTimeMillis();
                return true;
            }
        }
        for (Hit h : hits) {
            if (h.contains(mx, my)) {
                if (h.item() != selected) {
                    select(h.item(), true);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (stationMenu) {
            stationScroll = Math.max(0, Math.min(maxMenuScroll(), stationScroll + (delta < 0 ? 1 : -1) * 2));
            return true;
        }
        if (mx < x0 + PAGE_W) {
            int next = page + (delta < 0 ? 1 : -1);
            page = Math.max(0, Math.min(pageCount() - 1, next));
        } else {
            int max = Math.max(0, contentHeight - (scrollBottom() - scrollTop()));
            scroll = Math.max(0, Math.min(max, scroll - (int) (delta * 14)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (stationMenu && keyCode == 256) {       // Escape closes the list first, not the whole book
            stationMenu = false;
            return true;
        }
        if (!search.isFocused() && ModKeys.OPEN.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
