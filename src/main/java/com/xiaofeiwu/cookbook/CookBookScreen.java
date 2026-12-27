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

    private enum Filter {ALL, UNEATEN, EATEN, READY, INGREDIENTS}

    private record CopyZone(int x, int y, int w, int h, String text) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Action(int x, int y, int w, int h, Runnable run) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Hit(int x, int y, int w, int h, Item item) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    // the dishes; or, while the "ingredients" tab is open, what can be eaten but is no dish
    private List<FoodCatalog.Entry> foods = FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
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
    private int stationScroll;
    private final int[] categoryTotal = new int[FoodCategory.values().length];
    private final int[] categoryEaten = new int[FoodCategory.values().length];
    /** What the right page shows instead of a food: nothing, the goals and collections, or the player's own numbers. */
    private static final int FOOD = 0, GOALS = 1, STATS = 2;
    private int panel = FOOD;
    private final List<Action> actions = new ArrayList<>();      // the clickable rows of the right page, rebuilt every frame
    private int[] lack = new int[0];             // for each food, how many ingredients the inventory is short of; -1 if unknown
    private boolean byDifficulty;                // the list goes from the easiest dish to the hardest
    private int[] filterX = new int[0];          // where each filter tab starts, and where the last one ends
    private int goalsDone, goalsTotal;
    private boolean saveCard;
    private Component notice;
    private long noticeAt;
    private Filter filter = Filter.ALL;
    private int page;
    private EditBox search;
    private Item selected;
    private List<Row> rows = List.of();
    private int scroll;
    private int contentHeight;
    private int x0, y0;
    /** How much of the window the book, its tabs and the strip above it may fill, and how much room they take unmagnified. */
    private static final double FILL = 0.97;
    private static final int FOOTPRINT_H = BOOK_H + 34;
    /** The shelf tabs are as wide as the longest shelf name of the language, and no wider: every pixel beside the book makes the book smaller. */
    private int shelfTabW = 30;
    private float zoom = 1.0F;
    private int viewW, viewH;
    private int realMouseX, realMouseY;
    private int eaten, obtained;
    private int ticks;

    /**
     * Where the book was when it was last closed, so that it opens there again: the page, the lists and what they were
     * narrowed to. Kept for as long as the player stays in the world.
     */
    private record View(Item selected, Item held, int panel, Filter filter, FoodCategory category, String station, int stationScroll,
                        String search, int page, boolean byDifficulty, int scroll) {
    }

    private static View lastView;
    private final Item held;         // the food in the player's hand when the book was opened, null if none
    private boolean opened;

    /** Another world: the book opens at its beginning again. */
    static void forget() {
        lastView = null;
    }

    /** @param select the food in the player's hand, whose page the book opens at; null opens it where it was closed */
    public CookBookScreen(Item select) {
        super(Component.translatable("gui.cookbook.title"));
        this.selected = select;
        this.held = select;
    }

    @Override
    protected void init() {
        // The book is drawn as large as the window lets it: everything below is laid out on a smaller, imaginary screen
        // and then magnified. The steps are quarters of a real pixel, which keeps the letters even.
        shelfTabW = 24;
        for (FoodCategory c : FoodCategory.values()) {
            shelfTabW = Math.max(shelfTabW, font.width(Component.translatable("category.cookbook." + c.name().toLowerCase(Locale.ROOT))) + 2);
        }
        shelfTabW = Math.min(shelfTabW, TAB_W);
        int footprintW = BOOK_W + (shelfTabW + 12) + (TAB_W + 12);
        double fit = Math.min(width * FILL / (double) footprintW, height * FILL / (double) FOOTPRINT_H);
        double steps = minecraft.getWindow().getGuiScale() * 4.0;
        zoom = (float) Math.max(1.0, Math.floor(fit * steps) / steps);
        viewW = (int) (width / zoom);
        viewH = (int) (height / zoom);
        x0 = (viewW - footprintW) / 2 + shelfTabW + 12;
        y0 = (viewH - BOOK_H) / 2 + 12;       // the strip of recent foods sits above the book
        Filter[] filters = Filter.values();
        int[] wide = new int[filters.length];
        int all = 0;
        for (int i = 0; i < filters.length; i++) {
            wide[i] = font.width(Component.translatable("gui.cookbook.filter." + filters[i].name().toLowerCase(Locale.ROOT))) + 3;
            all += wide[i];
        }
        filterX = new int[filters.length + 1];
        filterX[0] = x0 + 10;
        for (int i = 0; i < filters.length; i++) {        // the room that is left, or that is missing, is shared out evenly
            filterX[i + 1] = filterX[i] + wide[i] + ((PAGE_W - 20 - all) * (i + 1) / filters.length - (PAGE_W - 20 - all) * i / filters.length);
        }
        Progress.look(minecraft.player);
        // the first time round the book goes back to where it was closed; a food newly taken in hand still comes first
        View back = opened ? null : lastView;
        boolean first = !opened;
        opened = true;
        if (back != null) {
            filter = back.filter();
            category = back.category();
            byDifficulty = back.byDifficulty();
            page = back.page();
            if (filter == Filter.INGREDIENTS) {
                foods = FoodCatalog.ingredients();
                statuses = new FoodStatus[foods.size()];
            }
            if (held == null || held == back.held()) {
                selected = back.selected();
                panel = back.panel();
            }
        }
        String old = search != null ? search.getValue() : back != null ? back.search() : "";
        search = new EditBox(font, x0 + 13, y0 + 31, PAGE_W - 26, 12, Component.translatable("gui.cookbook.search"));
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
        if (back != null && back.station() != null && stations.count(back.station()) > 0) {
            station = back.station();
            stationScroll = back.stationScroll();
        }
        requestStats();
        recount();
        if (panel != FOOD) {
            rows = panelRows();
        } else if (selected != null) {
            select(selected, false);
        }
        if (back != null && (panel != FOOD || selected == back.selected())) {
            scroll = back.scroll();
        }
        String following = Progress.journal().tracked();
        if (first && back == null && selected == null && following != null) {
            // nothing to go back to, but a collection is being followed: that is what the player is here for
            DishFacts.Tracked tracked = DishFacts.tracked(following, minecraft.player.getStats());
            if (tracked != null) {
                panel = GOALS;
                openSet(tracked.set());
                rows = panelRows();
            }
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
        Component said = Crafter.takeNotice();
        if (said != null) {
            notice = said;
            noticeAt = System.currentTimeMillis();
            Progress.look(minecraft.player);      // what was made is in the inventory now
        }
        if (ticks % 100 == 0) {
            requestStats();
        }
        if (ticks % 10 == 0) {
            recount();
            if (panel != FOOD) {
                rows = panelRows();
            }
        }
    }

    @Override
    public void removed() {
        lastView = new View(selected, held, panel, filter, category, station, stationScroll,
                chainMode || search == null ? "" : search.getValue(), chainMode ? 0 : page, byDifficulty, scroll);
        Progress.save();
        super.removed();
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
        String mod = q.startsWith("@") ? q.substring(1).trim() : null;     // "@farmer": the dishes of a mod
        if (lack.length != foods.size()) {
            lack = new int[foods.size()];
        }
        for (int i = 0; i < foods.size(); i++) {
            FoodStatus s = statuses[i] == null ? FoodStatus.UNSEEN : statuses[i];
            FoodCatalog.Entry e = foods.get(i);
            lack[i] = -1;
            if (filter == Filter.READY && s != FoodStatus.EATEN) {
                Larder.Result<Item> r = DishFacts.closest(e.item());
                lack[i] = r == null || !r.nearly(NEARLY) ? -1 : r.missing();
            }
            boolean pass = switch (filter) {
                case ALL -> true;
                case UNEATEN -> s != FoodStatus.EATEN;     // had or not: what is left to eat
                case EATEN -> s == FoodStatus.EATEN;
                case READY -> lack[i] >= 0;
                case INGREDIENTS -> true;
            };
            boolean found = mod == null ? e.matches(q)
                    : DishFacts.modKey(e.item()).toLowerCase(Locale.ROOT).contains(mod) || e.idLower().startsWith(mod);
            if (pass && (category == FoodCategory.ALL || e.category() == category) && (station == null || stations.makes(station, e.item())) && found) {
                shown.add(i);
            }
        }
        if (byDifficulty && filter != Filter.INGREDIENTS) {
            shown.sort(java.util.Comparator.comparingInt(i -> DishFacts.rating(foods.get(i).item()).score()));
        }
        if (filter == Filter.READY) {
            shown.sort(java.util.Comparator.comparingInt(i -> lack[i]));     // what can be made right now comes first
        }
        page = Math.min(page, pageCount() - 1);
    }

    /** A dish that is this many ingredients short still counts as "nearly there". */
    private static final int NEARLY = 2;

    /** Another list on the left page: the dishes, or what they are made of. */
    private void reloadFoods() {
        foods = filter == Filter.INGREDIENTS ? FoodCatalog.ingredients() : FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
        statuses = new FoodStatus[foods.size()];
        station = null;
        buildStations();
        recount();
    }

    private void setFilter(Filter next) {
        Filter before = filter;
        filter = next;
        page = 0;
        if ((before == Filter.INGREDIENTS) != (filter == Filter.INGREDIENTS)) {
            reloadFoods();
        } else {
            refilter();
        }
    }

    /** Which cookware each food is made at, by the name the player sees on the block, and how many foods each one makes. */
    private void buildStations() {
        stations = DishFacts.stationsOf(foods);
        stationTabs = stations.names(MIN_FOR_TAB);
    }

    /** A cookware gets a tab of its own if it makes at least this many of the foods listed. */
    private static final int MIN_FOR_TAB = 3;
    private List<String> stationTabs = List.of();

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
        panel = FOOD;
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

    /** Marks a part of the right page as one that does something when it is clicked. */
    void action(int x, int y, int w, int h, Runnable run) {
        actions.add(new Action(x, y, w, h, run));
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
    public void render(GuiGraphics g, int realX, int realY, float partialTick) {
        renderBackground(g);
        realMouseX = realX;
        realMouseY = realY;
        int mouseX = (int) (realX / zoom), mouseY = (int) (realY / zoom);
        g.pose().pushPose();
        g.pose().scale(zoom, zoom, 1.0F);
        // the book
        g.fill(x0 - 6, y0 - 6, x0 + BOOK_W + 6, y0 + BOOK_H + 6, COVER);
        g.fill(x0, y0, x0 + PAGE_W, y0 + BOOK_H, PAPER);
        g.fill(x0 + PAGE_W, y0, x0 + BOOK_W, y0 + BOOK_H, PAPER);
        g.fill(x0 + PAGE_W - 3, y0, x0 + PAGE_W, y0 + BOOK_H, PAPER_DARK);
        g.fill(x0 + PAGE_W, y0, x0 + PAGE_W + 3, y0 + BOOK_H, PAPER_DARK);
        g.fill(x0 + PAGE_W - 1, y0, x0 + PAGE_W + 1, y0 + BOOK_H, 0xFFA8946A);

        drawHistory(g, mouseX, mouseY);
        drawCategoryTabs(g, mouseX, mouseY);
        drawStationTabs(g, mouseX, mouseY);
        drawLeft(g, mouseX, mouseY);
        drawRight(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick); // the search box
        if (saveCard) {
            saveCard = false;
            g.flush();
            saveCardPicture();
        } else {
            drawTooltips(g, mouseX, mouseY);
        }
        g.pose().popPose();
    }

    /** Writes the right page, as it is on screen this moment, to a picture among the screenshots. */
    private void saveCardPicture() {
        double scale = minecraft.getWindow().getGuiScale() * zoom;
        try (com.mojang.blaze3d.platform.NativeImage whole = net.minecraft.client.Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            int left = Math.max(0, (int) ((x0 + PAGE_W + 1) * scale)), top = Math.max(0, (int) ((y0 - 6) * scale));
            int w = Math.min(whole.getWidth() - left, (int) ((PAGE_W + 5) * scale)), h = Math.min(whole.getHeight() - top, (int) ((BOOK_H + 12) * scale));
            java.io.File dir = new java.io.File(minecraft.gameDirectory, "screenshots");
            dir.mkdirs();
            String name = "cookbook-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new java.util.Date()) + ".png";
            try (com.mojang.blaze3d.platform.NativeImage card = new com.mojang.blaze3d.platform.NativeImage(w, h, false)) {
                whole.copyRect(card, left, top, 0, 0, w, h, false, false);
                card.writeToFile(new java.io.File(dir, name));
            }
            notice = Component.translatable("gui.cookbook.card_saved", "screenshots/" + name);
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not save the card", e);
            notice = Component.translatable("gui.cookbook.card_failed");
        }
        noticeAt = System.currentTimeMillis();
    }

    /** A tooltip at the mouse, at the game's own size: it is not part of the book, and must stay inside the window. */
    private void tip(GuiGraphics g, List<Component> lines) {
        g.pose().pushPose();
        g.pose().scale(1.0F / zoom, 1.0F / zoom, 1.0F);
        g.renderComponentTooltip(font, lines, realMouseX, realMouseY);
        g.pose().popPose();
    }

    /** Clips to a part of the book. The game clips in window coordinates, which know nothing of the magnifying. */
    private void scissor(GuiGraphics g, int left, int top, int right, int bottom) {
        g.enableScissor((int) Math.floor(left * zoom), (int) Math.floor(top * zoom), (int) Math.ceil(right * zoom), (int) Math.ceil(bottom * zoom));
    }

    private static final int TAB_W = 46, TAB_H = 13, TAB_STEP = 14, TAB_ROWS = 12;

    /** The shelves that have a tab: the one for everything, and every shelf that holds something. */
    private List<FoodCategory> categoryTabs() {
        List<FoodCategory> out = new ArrayList<>();
        for (FoodCategory c : FoodCategory.values()) {
            if (c == FoodCategory.ALL || c == category || categoryTotal[c.ordinal()] > 0) {
                out.add(c);
            }
        }
        return out;
    }

    /** x, y, width, height of a tab: the shelves down the left edge of the book, the cookware down the right edge. */
    private int[] tabRect(boolean left, int row) {
        int w = left ? shelfTabW : TAB_W;
        int x = left ? Math.max(2, x0 - 6 - w) : Math.min(viewW - w - 8, x0 + BOOK_W);
        return new int[]{x, y0 + 6 + row * TAB_STEP, w + 6, TAB_H};
    }

    private boolean overTab(boolean left, int row, double mx, double my) {
        int[] r = tabRect(left, row);
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    private void drawTab(GuiGraphics g, boolean left, int row, Component label, boolean on, boolean hover) {
        int[] r = tabRect(left, row);
        int x = r[0] + (on ? 0 : left ? 3 : -3);          // the open one sticks out further
        g.fill(x, r[1], x + r[2], r[1] + r[3], 0xFF2E1B0C);
        g.fill(x + 1, r[1] + 1, x + r[2] - 1, r[1] + r[3] - 1, on ? PAPER : hover ? 0xFF6B4527 : 0xFF5B3A1E);
        net.minecraft.util.FormattedCharSequence text = net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(label, r[2] - 6));
        g.drawString(font, text, x + (r[2] - font.width(text)) / 2, r[1] + 3, on ? INK : 0xFFEFE3C2, false);
    }

    /** The shelves, as tabs down the left edge of the book. */
    private void drawCategoryTabs(GuiGraphics g, int mx, int my) {
        List<FoodCategory> tabs = categoryTabs();
        for (int i = 0; i < tabs.size(); i++) {
            drawTab(g, true, i, Component.translatable("category.cookbook." + tabs.get(i).name().toLowerCase(Locale.ROOT)), tabs.get(i) == category, overTab(true, i, mx, my));
        }
    }

    /** How many cookware tabs there are with the one for every cookware, and how far they can be scrolled. */
    private int stationTabCount() {
        return stationTabs.size() + 1;
    }

    private int maxStationScroll() {
        return Math.max(0, stationTabCount() - TAB_ROWS);
    }

    /** The cookware on row {@code row} of the right edge: null for "every cookware", which is always the first. */
    private String stationAt(int row) {
        return row == 0 ? null : stationTabs.get(stationScroll + row - 1);
    }

    /**
     * The cookware, as tabs down the right edge: the pot that makes the most dishes first. A pack has more kinds than fit,
     * so the list scrolls under the first tab, which stays.
     */
    private void drawStationTabs(GuiGraphics g, int mx, int my) {
        if (chainMode || stations == null) {
            return;     // the food chain goes by ingredient, not by where things are cooked
        }
        stationScroll = Math.min(stationScroll, maxStationScroll());
        int rows = Math.min(TAB_ROWS, stationTabCount());
        for (int row = 0; row < rows; row++) {
            String name = stationAt(row);
            Component label = name == null ? Component.translatable("gui.cookbook.station_all") : Component.literal(stationLabel(name));
            drawTab(g, false, row, label, java.util.Objects.equals(name, station), overTab(false, row, mx, my));
        }
        if (maxStationScroll() > 0) {
            int[] first = tabRect(false, 1), last = tabRect(false, rows - 1);
            int top = first[1], h = last[1] + last[3] - top, x = first[0] + first[2] + 1;
            int barH = Math.max(8, h * (TAB_ROWS - 1) / (stationTabCount() - 1));
            g.fill(x, top, x + 2, top + h, 0x80000000);
            g.fill(x, top + (h - barH) * stationScroll / maxStationScroll(), x + 2, top + (h - barH) * stationScroll / maxStationScroll() + barH, 0xFFC9B88A);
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
        panel = FOOD;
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
        g.fill(x0 + 10, y0 + 30, x0 + PAGE_W - 10, y0 + 44, 0xFFA8946A);
        g.fill(x0 + 11, y0 + 31, x0 + PAGE_W - 11, y0 + 43, 0xFFF3E9CD);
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
                tip(g, List.of(ItemNames.of(new ItemStack(item)),
                        Component.translatable("gui.cookbook.chain_uses", n).withStyle(ChatFormatting.GRAY)));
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
        scissor(g, rx - 2, top, rx + rw + 4, bottom);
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
        actions.removeIf(a -> a.y() + a.h() <= top || a.y() >= bottom);
    }

    /** Clicks in this mode: the left page is a list of ingredients, the icons on the right follow the chain. @return true if the click was used */
    private boolean chainClick(double mx, double my) {
        List<FoodCategory> cats = categoryTabs();
        for (int i = 0; i < cats.size(); i++) {
            if (overTab(true, i, mx, my)) {
                category = cats.get(i);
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
        g.fill(x0 + 10, y0 + 30, x0 + PAGE_W - 10, y0 + 44, 0xFFA8946A);
        g.fill(x0 + 11, y0 + 31, x0 + PAGE_W - 11, y0 + 43, 0xFFF3E9CD);
        // the corner that turns the list from the book's order to "easiest first" and back
        Component sort = Component.translatable(byDifficulty ? "gui.cookbook.sort_easy" : "gui.cookbook.sort_book");
        int sortW = font.width(sort) + 6;
        g.fill(x0 + 2, y0 + 1, x0 + 2 + sortW, y0 + 12, byDifficulty ? INK : overSort(mx, my) ? 0xFFB9A57A : 0xFFC9B88A);
        g.drawString(font, sort, x0 + 5, y0 + 3, byDifficulty ? 0xFFFFFFFF : INK, false);
        // filter tabs
        Filter[] all = Filter.values();
        for (int i = 0; i < all.length; i++) {
            int tx = filterX[i], tw = filterX[i + 1] - tx;
            boolean on = all[i] == filter;
            g.fill(tx, y0 + 46, tx + tw - 1, y0 + 58, on ? INK : 0xFFC9B88A);
            Component label = Component.translatable("gui.cookbook.filter." + all[i].name().toLowerCase(Locale.ROOT));
            FormattedCharSequence text = net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(label, tw - 1));
            g.drawString(font, text, tx + (tw - 1 - font.width(text)) / 2, y0 + 48, on ? 0xFFFFFFFF : INK, false);
        }
        // the grid
        int gx = x0 + 13, gy = y0 + 62;
        int first = page * PER_PAGE;
        for (int n = 0; n < PER_PAGE && first + n < shown.size(); n++) {
            int idx = shown.get(first + n);
            int cx = gx + (n % COLS) * CELL, cy = gy + (n / COLS) * CELL;
            FoodStatus s = statuses[idx] == null ? FoodStatus.UNSEEN : statuses[idx];
            List<Item> sameName = FoodCatalog.counted(foods.get(idx).item());
            boolean sel = foods.get(idx).item() == selected || (selected != null && sameName.size() > 1 && sameName.contains(selected));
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
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);        // over the icons
            if (filter == Filter.READY && lack[idx] >= 0) {
                // a green corner for "everything is there", else how many ingredients are missing
                if (lack[idx] == 0) {
                    g.fill(cx + 11, cy + 11, cx + 17, cy + 17, 0xFF2E1B0C);
                    g.fill(cx + 12, cy + 12, cx + 16, cy + 16, GREEN);
                } else {
                    g.fill(cx + 10, cy + 9, cx + 17, cy + 17, 0xE02E1B0C);
                    g.drawString(font, String.valueOf(lack[idx]), cx + 11, cy + 9, 0xFFFFC857, false);
                }
            }
            if (wishedAny(sameName)) {
                g.fill(cx + 1, cy + 1, cx + 6, cy + 6, 0xFF2E1B0C);
                g.fill(cx + 2, cy + 2, cx + 5, cy + 5, 0xFFFFC857);
            }
            g.pose().popPose();
        }
        if (shown.isEmpty()) {
            int line = 0;
            for (FormattedCharSequence seq : font.split(Component.translatable(filter == Filter.READY ? "gui.cookbook.ready_empty" : "gui.cookbook.empty"), PAGE_W - 30)) {
                g.drawString(font, seq, x0 + PAGE_W / 2 - font.width(seq) / 2, y0 + 95 + line * 10, SOFT, false);
                line++;
            }
        }
        // page turning
        int py = y0 + BOOK_H - 14;
        g.drawString(font, "<", x0 + 14, py, page > 0 ? INK : 0xFFC9B88A, false);
        g.drawString(font, ">", x0 + PAGE_W - 20, py, page < pageCount() - 1 ? INK : 0xFFC9B88A, false);
        g.drawCenteredString(font, Component.translatable("gui.cookbook.page", page + 1, pageCount()), x0 + PAGE_W / 2, py, SOFT);
    }

    private boolean overSort(double mx, double my) {
        return !chainMode && mx >= x0 + 2 && mx < x0 + 2 + font.width(Component.translatable(byDifficulty ? "gui.cookbook.sort_easy" : "gui.cookbook.sort_book")) + 6 && my >= y0 + 1 && my < y0 + 12;
    }

    /** True if one of these foods is on the list of wishes. */
    private static boolean wishedAny(List<Item> items) {
        Journal journal = Progress.journal();
        if (journal.wishes().isEmpty()) {
            return false;
        }
        for (Item item : items) {
            if (journal.wished(Progress.id(item))) {
                return true;
            }
        }
        return false;
    }

    // the corner tabs of the right page, from the right: the player's numbers, the goals, the food chain
    private static final int[] CORNER_X = {-30, -56, -92}, CORNER_W = {24, 24, 34};

    private boolean overCorner(int which, double mx, double my) {
        int x = x0 + BOOK_W + CORNER_X[which];
        return mx >= x && mx < x + CORNER_W[which] && my >= y0 + 1 && my < y0 + 12;
    }

    private void drawCorner(GuiGraphics g, int which, String key, boolean on, int mx, int my) {
        int x = x0 + BOOK_W + CORNER_X[which], w = CORNER_W[which];
        g.fill(x, y0 + 1, x + w, y0 + 12, on ? INK : overCorner(which, mx, my) ? 0xFFB9A57A : 0xFFC9B88A);
        Component label = Component.translatable(on ? "gui.cookbook.close_achievements" : key);
        FormattedCharSequence text = net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(label, w - 2));
        g.drawString(font, text, x + (w - font.width(text)) / 2, y0 + 3, on ? 0xFFFFFFFF : INK, false);
    }

    private boolean overWish(double mx, double my) {
        return panel == FOOD && !chainMode && selected != null && FoodCatalog.isFood(selected)
                && mx >= rightX() + rightW() - 11 && mx < rightX() + rightW() + 1 && my >= y0 + 13 && my < y0 + 24;
    }

    private int rightX() {
        return x0 + PAGE_W + 12;
    }

    private int rightW() {
        return PAGE_W - 24;
    }

    int scrollTop() {
        return panel != FOOD ? y0 + 26 : y0 + 52;
    }

    int scrollBottom() {
        return y0 + BOOK_H - 8;
    }

    private void drawRight(GuiGraphics g, int mx, int my) {
        hits.clear();
        copyZones.clear();
        actions.clear();
        hints.clear();
        int rx = rightX(), rw = rightW();
        // the tabs in the corner: the player's numbers, the goals, the food chain
        drawCorner(g, 0, "gui.cookbook.stats", panel == STATS, mx, my);
        drawCorner(g, 1, "gui.cookbook.achievements", panel == GOALS, mx, my);
        drawCorner(g, 2, "gui.cookbook.chain_tab", chainMode, mx, my);
        if (panel != FOOD) {
            drawPanel(g, mx, my);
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
        for (FormattedCharSequence seq : font.split(ItemNames.of(stack), rw - 54)) {
            if (line < 2) {
                g.drawString(font, seq, rx + 42, y0 + 14 + line * 10, LINK, false);
            }
            line++;
        }
        headerZone = new CopyZone(rx + 42, y0 + 14, rw - 54, Math.min(line, 2) * 10, ItemNames.copyable(stack));
        g.fill(headerZone.x(), headerZone.y() + headerZone.h() - 1, headerZone.x() + Math.min(headerZone.w(), 100), headerZone.y() + headerZone.h(), 0x802F5D8A);
        if (FoodCatalog.isFood(selected)) {
            // the star that puts this dish on the list of wishes
            boolean wished = Progress.journal().wished(Progress.id(selected));
            drawStar(g, rx + rw - 10, y0 + 14, wished, overWish(mx, my));
        }
        FoodStatus status = statusOf(selected);
        if (status != null) {
            Component label = Component.translatable("gui.cookbook.status." + status.name().toLowerCase(Locale.ROOT));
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
        scissor(g, rx - 2, top, rx + rw + 4, bottom);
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
        actions.removeIf(a -> a.y() + a.h() <= top || a.y() >= bottom);
        if (headerZone != null) {
            copyZones.add(headerZone);
            headerZone = null;
        }
        if (copied != null && System.currentTimeMillis() - copiedAt < 2500) {
            g.drawString(font, Component.translatable("gui.cookbook.copied", copied), rx, y0 + BOOK_H - 9, 0xFF3E8E41, false);
        }
        if (notice != null && System.currentTimeMillis() - noticeAt < 4000) {
            // what the plus button did, on a strip at the foot of the page
            int nx = rightX() - 2, nw = rightW() + 4;
            List<FormattedCharSequence> lines = font.split(notice, nw - 6);
            int ny = scrollBottom() - lines.size() * 10 - 2;
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);       // over the icons
            g.fill(nx, ny, nx + nw, scrollBottom(), 0xF03B2A1A);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), nx + 3, ny + 2 + i * 10, 0xFFEFE3C2, false);
            }
            g.pose().popPose();
        }
    }

    private void drawStar(GuiGraphics g, int x, int y, boolean full, boolean hover) {
        BookRows.star(g, x, y, full ? BookRows.STAR_GOLD : hover ? 0xFFB9A57A : BookRows.STAR_EMPTY, full ? BookRows.STAR_GOLD_RIM : hover ? 0xFFA8946A : BookRows.STAR_EMPTY_RIM);
    }

    private record Hint(int x, int y, int w, int h, Component text) {
    }

    private final List<Hint> hints = new ArrayList<>();       // parts of the right page that explain themselves under the mouse, rebuilt every frame

    /** Marks a part of the right page that says what it is when the mouse is on it. */
    void hint(int x, int y, int w, int h, Component text) {
        hints.add(new Hint(x, y, w, h, text));
    }

    /** The right page when it shows no food: the goals and collections, or the player's own numbers. */
    private void drawPanel(GuiGraphics g, int mx, int my) {
        int rx = rightX();
        g.drawString(font, Component.translatable(panel == GOALS ? "gui.cookbook.achievements" : "gui.cookbook.stats").copy().withStyle(ChatFormatting.BOLD), rx, y0 + 4, INK, false);
        if (panel == GOALS) {
            g.drawString(font, Component.translatable("gui.cookbook.achievement_count", goalsDone, goalsTotal), rx, y0 + 15, SOFT, false);
        } else if (notice != null && System.currentTimeMillis() - noticeAt < 6000) {
            g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(notice, rightW())), rx, y0 + 15, GREEN, false);
        } else {
            g.drawString(font, Component.translatable("gui.cookbook.stats_hint"), rx, y0 + 15, SOFT, false);
        }
        drawScrollRows(g, mx, my);
    }

    private void openPanel(int which) {
        panel = panel == which ? FOOD : which;
        if (chainMode) {
            chainMode = false;
            page = 0;
            refilter();
        }
        scroll = 0;
        rows = panel != FOOD ? panelRows() : selected != null ? BookPages.of(selected, minecraft == null ? null : minecraft.player) : List.of();
    }

    private List<Row> panelRows() {
        if (minecraft == null || minecraft.player == null) {
            return List.of();
        }
        return panel == GOALS ? goalRows() : statRows();
    }

    /** The dishes, whatever the left page lists at the moment, and how many of them are eaten and had. */
    private List<FoodCatalog.Entry> dishes() {
        return FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
    }

    /** The goals page: what to aim for next, the collections by shelf, cookware and mod, then every goal there is. */
    private List<Row> goalRows() {
        List<FoodCatalog.Entry> dishes = dishes();
        StatsCounter stats = minecraft.player.getStats();
        int[] counts = FoodCatalog.counts(stats, dishes);
        java.util.Map<FoodCatalog.Entry, Boolean> ate = new java.util.IdentityHashMap<>();
        for (FoodCatalog.Entry e : dishes) {
            ate.put(e, FoodCatalog.status(stats, e) == FoodStatus.EATEN);
        }
        List<Row> out = new ArrayList<>();
        List<Milestones.Milestone> all = Milestones.list(dishes.size());
        int done = 0;
        String following = Progress.journal().tracked();
        FoodSets.FoodSet followed = null;
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.goal_next")));
        java.util.Set<Milestones.Track> shownTracks = new java.util.HashSet<>();
        for (Milestones.Milestone m : all) {
            if (Milestones.reached(m, counts[0], counts[1], dishes.size())) {
                done++;
            } else if (shownTracks.add(m.track())) {
                out.add(new MilestoneRow(m, counts[0], counts[1], dishes.size()));
            }
        }
        int total = all.size();
        String[][] kinds = {{DishFacts.CATEGORY, "gui.cookbook.sets_category"}, {DishFacts.STATION, "gui.cookbook.sets_station"}, {DishFacts.MOD, "gui.cookbook.sets_mod"}};
        for (String[] kind : kinds) {
            List<FoodSets.FoodSet> sets = DishFacts.sets(kind[0], dishes, ate::get);
            if (sets.isEmpty()) {
                continue;
            }
            done += FoodSets.completed(sets);
            total += sets.size();
            out.add(new BookRows.HeadingRow(Component.translatable(kind[1], FoodSets.completed(sets), sets.size())));
            for (FoodSets.FoodSet set : sets) {
                boolean on = set.id().equals(following);
                if (on) {
                    followed = set;
                }
                out.add(new BookRows.SetRow(DishFacts.setName(set), set, () -> openSet(set), on, () -> track(set)));
            }
        }
        if (followed != null) {
            // the one the player is working on stands first, so that it need not be looked for
            FoodSets.FoodSet set = followed;
            out.add(0, new BookRows.HeadingRow(Component.translatable("gui.cookbook.tracked_set")));
            out.add(1, new BookRows.SetRow(DishFacts.setName(set), set, () -> openSet(set), true, () -> track(set)));
        }
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.goal_all")));
        for (Milestones.Milestone m : all) {
            out.add(new MilestoneRow(m, counts[0], counts[1], dishes.size()));
        }
        goalsDone = done;
        goalsTotal = total;
        return out;
    }

    /** Follows a collection, or stops following it: the one followed stands first here and shows on the screen while playing. */
    private void track(FoodSets.FoodSet set) {
        Journal journal = Progress.journal();
        boolean on = !set.id().equals(journal.tracked());
        journal.track(on ? set.id() : null);
        Progress.save();
        DishFacts.retrack();
        if (on) {
            scroll = 0;
        }
        rows = panelRows();
    }

    /** A click on a collection: the left page lists its dishes, the ones not eaten yet. */
    private void openSet(FoodSets.FoodSet set) {
        if (chainMode) {
            exitChain();
        }
        if (filter == Filter.INGREDIENTS || filter == Filter.READY || filter == Filter.EATEN) {
            setFilter(set.complete() ? Filter.ALL : Filter.UNEATEN);
        }
        category = FoodCategory.ALL;
        station = null;
        String mod = "";
        switch (set.kind()) {
            case DishFacts.CATEGORY -> category = FoodCategory.valueOf(set.key().toUpperCase(Locale.ROOT));
            case DishFacts.STATION -> station = set.key();
            default -> mod = "@" + DishFacts.setName(set).getString();
        }
        page = 0;
        if (!search.getValue().equals(mod) && (!mod.isEmpty() || search.getValue().startsWith("@"))) {
            search.setValue(mod);       // which filters again by itself
        } else {
            refilter();
        }
    }

    /** The page of the player's own numbers: a card to show around, the wishes, what was tasted lately, the favourites. */
    private List<Row> statRows() {
        List<FoodCatalog.Entry> dishes = dishes();
        StatsCounter stats = minecraft.player.getStats();
        int[] counts = FoodCatalog.counts(stats, dishes);
        java.util.Map<FoodCatalog.Entry, Boolean> ate = new java.util.IdentityHashMap<>();
        for (FoodCatalog.Entry e : dishes) {
            ate.put(e, FoodCatalog.status(stats, e) == FoodStatus.EATEN);
        }
        int setsDone = 0, setsAll = 0;
        for (String kind : List.of(DishFacts.CATEGORY, DishFacts.STATION, DishFacts.MOD)) {
            List<FoodSets.FoodSet> sets = DishFacts.sets(kind, dishes, ate::get);
            setsDone += FoodSets.completed(sets);
            setsAll += sets.size();
        }
        Journal journal = Progress.journal();
        String world = minecraft.getSingleplayerServer() != null ? minecraft.getSingleplayerServer().getWorldData().getLevelName()
                : minecraft.getCurrentServer() != null ? minecraft.getCurrentServer().name : "";
        List<Row> out = new ArrayList<>();
        out.add(new BookRows.CardRow(minecraft.player.getGameProfile().getName(), world, counts[0], counts[1], dishes.size(), setsDone, setsAll));
        out.add(new BookRows.ButtonRow(Component.translatable("gui.cookbook.card_save"), () -> {
            scroll = 0;
            saveCard = true;
        }));
        // the wishes
        List<Item> wishes = new ArrayList<>();
        for (String id : journal.wishes()) {
            Item item = Progress.item(id);
            if (item != null) {
                wishes.add(item);
            }
        }
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.wishes_count", wishes.size())));
        if (wishes.isEmpty()) {
            out.add(new BookRows.TextRow(Component.translatable("gui.cookbook.wishes_empty"), SOFT));
        } else {
            out.add(new BookRows.IconGridRow(wishes));
        }
        // tasted lately
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.latest")));
        List<String> latest = journal.latest(8);
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm");
        for (String id : latest) {
            Item item = Progress.item(id);
            if (item != null) {
                out.add(new BookRows.FactRow(item, Component.literal(when.format(new java.util.Date(journal.firstEaten(id))))));
            }
        }
        if (latest.isEmpty()) {
            out.add(new BookRows.TextRow(Component.translatable("gui.cookbook.latest_empty"), SOFT));
        }
        // eaten most often
        List<FoodCatalog.Entry> most = new ArrayList<>();
        for (FoodCatalog.Entry e : FoodCatalog.all()) {
            if (Progress.timesEaten(stats, e.item()) > 0) {
                most.add(e);
            }
        }
        most.sort((a, b) -> Integer.compare(Progress.timesEaten(stats, b.item()), Progress.timesEaten(stats, a.item())));
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.most")));
        for (FoodCatalog.Entry e : most.subList(0, Math.min(5, most.size()))) {
            out.add(new BookRows.FactRow(e.item(), Component.translatable("gui.cookbook.most_times", Progress.timesEaten(stats, e.item()))));
        }
        if (most.isEmpty()) {
            out.add(new BookRows.TextRow(Component.translatable("gui.cookbook.most_empty"), SOFT));
        }
        // the two switches
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.settings")));
        out.add(new BookRows.ToggleRow(Component.translatable("gui.cookbook.setting_merge"), CookBookConfig.MERGE_SAME_NAME.get(), () -> {
            flip(CookBookConfig.MERGE_SAME_NAME);
            FoodCatalog.clear();
            DishFacts.clear();
            reloadFoods();
            rows = panelRows();
        }));
        out.add(new BookRows.ToggleRow(Component.translatable("gui.cookbook.setting_hud"), CookBookConfig.WISH_HUD.get(), () -> {
            flip(CookBookConfig.WISH_HUD);
            rows = panelRows();
        }));
        return out;
    }

    private static void flip(net.minecraftforge.common.ForgeConfigSpec.BooleanValue value) {
        try {
            value.set(!value.get());
            value.save();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not save the setting", e);
        }
    }

    private void drawTooltips(GuiGraphics g, int mx, int my) {
        // the history row
        List<Item> recent = BookHistory.items();
        for (int i = 0; i < recent.size(); i++) {
            int cx = historyX(i), cy = historyY();
            if (mx >= cx && mx < cx + 18 && my >= cy && my < cy + 18) {
                tip(g, List.of(ItemNames.of(new ItemStack(recent.get(i)))));
                return;
            }
        }
        // the category tabs
        List<FoodCategory> cats = categoryTabs();
        for (int i = 0; i < cats.size(); i++) {
            if (overTab(true, i, mx, my)) {
                int c = cats.get(i).ordinal();
                tip(g, List.of(Component.translatable("category.cookbook." + cats.get(i).name().toLowerCase(Locale.ROOT)),
                        Component.translatable("gui.cookbook.category_hint." + cats.get(i).name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY),
                        Component.translatable("gui.cookbook.category_progress", categoryEaten[c], categoryTotal[c]).withStyle(ChatFormatting.GRAY)));
                return;
            }
        }
        if (!chainMode && stations != null) {
            for (int row = 0; row < Math.min(TAB_ROWS, stationTabCount()); row++) {
                if (overTab(false, row, mx, my)) {
                    String name = stationAt(row);
                    tip(g, name == null
                            ? List.of(Component.translatable("gui.cookbook.station_all"), Component.translatable("gui.cookbook.station_hint").withStyle(ChatFormatting.GRAY))
                            : List.of(Component.literal(stationLabel(name)), Component.translatable("gui.cookbook.station_count", stations.count(name)).withStyle(ChatFormatting.GRAY)));
                    return;
                }
            }
        }
        if (chainMode && chainTooltip(g, mx, my)) {
            return;
        }
        if (overSort(mx, my)) {
            tip(g, List.of(Component.translatable("gui.cookbook.sort_hint")));
            return;
        }
        if (overWish(mx, my)) {
            tip(g, List.of(Component.translatable(Progress.journal().wished(Progress.id(selected)) ? "gui.cookbook.wish_off" : "gui.cookbook.wish_on"),
                    Component.translatable("gui.cookbook.wish_hint").withStyle(ChatFormatting.GRAY)));
            return;
        }
        Filter[] filters = Filter.values();
        for (int i = 0; !chainMode && i < filters.length; i++) {
            if (mx >= filterX[i] && mx < filterX[i + 1] && my >= y0 + 46 && my < y0 + 58) {
                tip(g, List.of(Component.translatable("gui.cookbook.filter_hint." + filters[i].name().toLowerCase(Locale.ROOT))));
                return;
            }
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
                if (filter != Filter.INGREDIENTS) {
                    Difficulty.Rating rating = DishFacts.rating(e.item());
                    tip.add(Component.translatable("gui.cookbook.difficulty", Difficulty.text(rating.stars()), rating.steps(), rating.raws()).withStyle(ChatFormatting.GOLD));
                }
                if (filter == Filter.READY && lack[shown.get(idx)] >= 0) {
                    Larder.Result<Item> r = DishFacts.closest(e.item());
                    tip.add(r == null || r.missing() == 0 ? Component.translatable("gui.cookbook.ready_now").withStyle(ChatFormatting.GREEN)
                            : Component.translatable("gui.cookbook.ready_lacking", BookPages.names(r.lacking())).withStyle(ChatFormatting.YELLOW));
                }
                tip(g, tip);
            }
            return;
        }
        for (Hint h : hints) {
            if (mx >= h.x() && mx < h.x() + h.w() && my >= h.y() && my < h.y() + h.h() && my >= scrollTop() && my < scrollBottom()) {
                tip(g, List.of(h.text()));
                return;
            }
        }
        for (CopyZone z : copyZones) {
            if (z.contains(mx, my)) {
                tip(g, List.of(Component.translatable("gui.cookbook.copy_hint", z.text())));
                return;
            }
        }
        for (Hit h : hits) {
            if (h.contains(mx, my)) {
                List<Component> tip = new ArrayList<>(getTooltipFromItem(minecraft, new ItemStack(h.item())));
                tip.add(Component.translatable("gui.cookbook.click_hint").withStyle(ChatFormatting.DARK_GRAY));
                tip(g, tip);
                return;
            }
        }
    }

    // ===================================================== input =========================================================

    @Override
    public boolean mouseClicked(double realX, double realY, int button) {
        double mx = realX / zoom, my = realY / zoom;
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
            if (mx >= cx && mx < cx + 18 && my >= cy && my < cy + 18) {
                fromHistory = true;
                try {
                    select(recent.get(i), false);
                } finally {
                    fromHistory = false;
                }
                return true;
            }
        }
        if (!recent.isEmpty() && overClear(mx, my)) {
            BookHistory.clear();
            return true;
        }
        if (chainMode && chainClick(mx, my)) {
            return true;
        }
        // the cookware tabs
        if (stations != null) {
            for (int row = 0; row < Math.min(TAB_ROWS, stationTabCount()); row++) {
                if (overTab(false, row, mx, my)) {
                    String name = stationAt(row);
                    station = java.util.Objects.equals(name, station) ? null : name;     // a second click lets go of it
                    page = 0;
                    refilter();
                    return true;
                }
            }
        }
        // the category tabs
        List<FoodCategory> cats = categoryTabs();
        for (int i = 0; i < cats.size(); i++) {
            if (overTab(true, i, mx, my)) {
                category = cats.get(i);
                page = 0;
                refilter();
                return true;
            }
        }
        // the corner tabs
        if (overCorner(2, mx, my)) {
            if (chainMode) {
                exitChain();
            } else {
                enterChain();
            }
            return true;
        }
        if (overCorner(1, mx, my)) {
            openPanel(GOALS);
            return true;
        }
        if (overCorner(0, mx, my)) {
            openPanel(STATS);
            return true;
        }
        if (overSort(mx, my)) {
            byDifficulty = !byDifficulty;
            page = 0;
            refilter();
            return true;
        }
        if (overWish(mx, my)) {
            Progress.journal().toggleWish(Progress.id(selected));
            Progress.save();
            return true;
        }
        // filter tabs
        Filter[] all = Filter.values();
        for (int i = 0; i < all.length; i++) {
            if (my >= y0 + 46 && my < y0 + 58 && mx >= filterX[i] && mx < filterX[i + 1]) {
                setFilter(all[i]);
                return true;
            }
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
        if (panel == FOOD && !chainMode && selected != null && !history.isEmpty() && my < y0 + 11 && my >= y0 - 2 && mx >= rightX() && mx < rightX() + 50) {
            show(history.pop());
            return true;
        }
        for (Action a : List.copyOf(actions)) {
            if (a.contains(mx, my)) {
                a.run().run();
                return true;
            }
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
    public boolean mouseScrolled(double realX, double realY, double delta) {
        double mx = realX / zoom, my = realY / zoom;
        if (!chainMode && mx >= x0 + BOOK_W) {
            stationScroll = Math.max(0, Math.min(maxStationScroll(), stationScroll - wheelSteps(delta, 1.0)));
            return true;
        }
        if (mx < x0 + PAGE_W) {
            page = Math.max(0, Math.min(pageCount() - 1, page - wheelSteps(delta, 1.0)));
        } else {
            int max = Math.max(0, contentHeight - (scrollBottom() - scrollTop()));
            scroll = Math.max(0, Math.min(max, scroll - (int) (delta * 14)));
        }
        return true;
    }

    private double wheel;
    private long wheelAt;

    /**
     * Turns the wheel into whole steps: one for each notch of a mouse wheel. A trackpad sends dozens of small movements
     * for one swipe; they are added up until they make a notch, so a light touch moves one tab and not twenty.
     */
    private int wheelSteps(double delta, double perStep) {
        long now = System.currentTimeMillis();
        if (now - wheelAt > 400 || Math.signum(delta) != Math.signum(wheel)) {
            wheel = 0;       // a new swipe, or the other way: what was left over does not count
        }
        wheelAt = now;
        wheel += Math.max(-1.0, Math.min(1.0, delta));
        int steps = (int) (wheel / perStep);
        wheel -= steps * perStep;
        return steps;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!search.isFocused() && ModKeys.OPEN.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
