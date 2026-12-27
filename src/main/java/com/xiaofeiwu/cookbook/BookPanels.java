package com.xiaofeiwu.cookbook;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.Item;

import com.xiaofeiwu.cookbook.BookRows.MilestoneRow;
import com.xiaofeiwu.cookbook.BookRows.Row;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static com.xiaofeiwu.cookbook.CookBookScreen.SOFT;

/**
 * The two pages of the book that are about the player and not about a food: the goals with the collections, and the
 * player's own numbers. Each is put together as the rows to draw. Client only.
 */
final class BookPanels {

    /** What a row of these pages may ask of the book when it is clicked. */
    interface Host {
        /** The left page lists the dishes of this collection. */
        void openSet(FoodSets.FoodSet set);

        /** Follows this collection, or stops following it. */
        void track(FoodSets.FoodSet set);

        /** Saves the page as a picture, once it has been drawn from the top. */
        void saveCard();

        /** A switch was flipped. {@code foods}: it changes which foods are listed, not only how the page looks. */
        void settingChanged(boolean foods);
    }

    /** The rows of the goals page, and how many goals there are and are reached, for its heading. */
    record Goals(List<Row> rows, int done, int total) {
    }

    private BookPanels() {
    }

    /** The dishes, whatever the left page lists at the moment. */
    private static List<FoodCatalog.Entry> dishes() {
        return FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
    }

    /** The goals page: what to aim for next, the collections by shelf, cookware and mod, then every goal there is. */
    static Goals goals(Minecraft minecraft, Host host) {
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
                out.add(new BookRows.SetRow(DishFacts.setName(set), set, () -> host.openSet(set), on, () -> host.track(set)));
            }
        }
        if (followed != null) {
            // the one the player is working on stands first, so that it need not be looked for
            FoodSets.FoodSet set = followed;
            out.add(0, new BookRows.HeadingRow(Component.translatable("gui.cookbook.tracked_set")));
            out.add(1, new BookRows.SetRow(DishFacts.setName(set), set, () -> host.openSet(set), true, () -> host.track(set)));
        }
        out.add(new BookRows.HeadingRow(Component.translatable("gui.cookbook.goal_all")));
        for (Milestones.Milestone m : all) {
            out.add(new MilestoneRow(m, counts[0], counts[1], dishes.size()));
        }
        return new Goals(out, done, total);
    }

    /** The rows of the cabinet, and the prizes on them, for the heading and for the mark on the cabinet's tab. */
    record Cabinet(List<Row> rows, List<BookRows.Prize> prizes) {
        int collected() {
            return (int) prizes.stream().filter(BookRows.Prize::collected).count();
        }

        int open() {
            return (int) prizes.stream().filter(BookRows.Prize::open).count();
        }
    }

    private static Component goalText(Milestones.Milestone m, int total) {
        String track = m.track() == Milestones.Track.EATEN ? "eaten" : "obtained";
        return Component.translatable("milestone.cookbook.desc_" + (m.all() ? "all_" : "") + track, m.target(total));
    }

    /** The cabinet: every prize there is, on shelves by kind. What is earned is known here; what is collected, the server says. */
    static Cabinet cabinet(Minecraft minecraft) {
        List<FoodCatalog.Entry> dishes = dishes();
        StatsCounter stats = minecraft.player.getStats();
        int[] counts = FoodCatalog.counts(stats, dishes);
        int total = dishes.size();
        java.util.Map<FoodCatalog.Entry, Boolean> ate = new java.util.IdentityHashMap<>();
        for (FoodCatalog.Entry e : dishes) {
            ate.put(e, FoodCatalog.status(stats, e) == FoodStatus.EATEN);
        }
        List<BookRows.Prize> papers = new ArrayList<>(), cups = new ArrayList<>(), pennants = new ArrayList<>(), cloches = new ArrayList<>(), banners = new ArrayList<>();
        java.util.Map<String, Milestones.Milestone> byId = new java.util.HashMap<>();
        for (Milestones.Milestone m : Milestones.list(total)) {
            byId.put(m.id(), m);
            RewardPlan.Reward reward = RewardPlan.forMilestone(m.id());
            boolean reached = Milestones.reached(m, counts[0], counts[1], total);
            int have = Milestones.progress(m, counts[0], counts[1]), need = m.target(total);
            Component title, line;
            List<BookRows.Prize> shelf;
            switch (reward.kind()) {
                case CERTIFICATE -> {
                    // the rank is what is written large; the count is what it was given for
                    title = Component.translatable("reward.cookbook.rank_" + RewardPlan.rank(m.id()));
                    line = Component.translatable("reward.cookbook.line_tasted", need);
                    shelf = papers;
                }
                case CUP -> {
                    title = Component.translatable("reward.cookbook.award_" + reward.what());
                    line = Component.translatable("reward.cookbook.line_cup", Component.translatable("reward.cookbook.rank_" + RewardPlan.rank(m.id())), need);
                    shelf = cups;
                }
                default -> {
                    title = Component.translatable("reward.cookbook.praise_" + RewardPlan.praise(m.id()));
                    line = Component.translatable("reward.cookbook.line_made", need);
                    shelf = pennants;
                }
            }
            shelf.add(new BookRows.Prize(reward, Prizes.icon(reward), title, line, List.of(), goalText(m, total), reached, have, need));
        }
        for (String kind : List.of(DishFacts.CATEGORY, DishFacts.STATION, DishFacts.MOD)) {
            var groups = DishFacts.groups(kind, dishes);
            for (FoodSets.FoodSet set : DishFacts.sets(kind, dishes, ate::get)) {
                // under the glass goes the collection's showpiece: the dish in it that is hardest to make
                Item best = null;
                if (set.complete()) {
                    List<Item> inSet = new ArrayList<>();
                    for (FoodCatalog.Entry e : dishes) {
                        if (groups.apply(e).contains(set.key())) {
                            inSet.add(e.item());
                        }
                    }
                    best = RewardPlan.showpiece(inSet, item -> DishFacts.rating(item).score());
                }
                RewardPlan.Reward reward = RewardPlan.forSet(set.id());
                cloches.add(new BookRows.Prize(reward, Prizes.icon(reward), Component.translatable("reward.cookbook.showpiece", DishFacts.setName(set)),
                        best == null ? Component.empty() : ItemNames.of(new net.minecraft.world.item.ItemStack(best)), best == null ? List.of() : List.of(best),
                        Component.translatable("gui.cookbook.prize_set_goal", DishFacts.setName(set)), set.complete(), set.eaten(), set.total()));
            }
        }
        for (RewardPlan.Reward reward : RewardPlan.banners(total)) {
            Milestones.Milestone m = byId.get(reward.goal());
            if (m != null) {
                banners.add(new BookRows.Prize(reward, Prizes.icon(reward), Component.translatable("reward.cookbook.banner." + reward.what()), Component.empty(), List.of(),
                        Component.translatable("gui.cookbook.prize_banner_goal", AchievementTracker.name(m)),
                        Milestones.reached(m, counts[0], counts[1], total), Milestones.progress(m, counts[0], counts[1]), m.target(total)));
            }
        }
        List<BookRows.Prize> all = new ArrayList<>();
        List<Row> out = new ArrayList<>();
        out.add(new BookRows.ClaimAllRow(all));
        Object[][] shelves = {{"gui.cookbook.cabinet_papers", papers}, {"gui.cookbook.cabinet_cups", cups}, {"gui.cookbook.cabinet_pennants", pennants},
                {"gui.cookbook.cabinet_cloches", cloches}, {"gui.cookbook.cabinet_banners", banners}};
        for (Object[] shelf : shelves) {
            @SuppressWarnings("unchecked")
            List<BookRows.Prize> prizes = (List<BookRows.Prize>) shelf[1];
            if (!prizes.isEmpty()) {
                all.addAll(prizes);
                out.add(new BookRows.HeadingRow(Component.translatable((String) shelf[0])));
                out.add(new BookRows.ShelfRow(prizes));
            }
        }
        return new Cabinet(out, all);
    }

    /** The page of the player's own numbers: a card to show around, the wishes, what was tasted lately, the favourites. */
    static List<Row> stats(Minecraft minecraft, Host host) {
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
        out.add(new BookRows.ButtonRow(Component.translatable("gui.cookbook.card_save"), host::saveCard));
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
            host.settingChanged(true);
        }));
        out.add(new BookRows.ToggleRow(Component.translatable("gui.cookbook.setting_hud"), CookBookConfig.WISH_HUD.get(), () -> {
            flip(CookBookConfig.WISH_HUD);
            host.settingChanged(false);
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

    /**
     * Writes a part of what is on screen this moment to a picture among the screenshots.
     *
     * @param left where the part begins, in pixels of the window, like the other three
     * @return what to tell the player: where it went, or that it did not work
     */
    static Component savePicture(Minecraft minecraft, int left, int top, int width, int height) {
        try (NativeImage whole = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            left = Math.max(0, left);
            top = Math.max(0, top);
            int w = Math.min(whole.getWidth() - left, width), h = Math.min(whole.getHeight() - top, height);
            File dir = new File(minecraft.gameDirectory, "screenshots");
            dir.mkdirs();
            String name = "cookbook-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new java.util.Date()) + ".png";
            try (NativeImage card = new NativeImage(w, h, false)) {
                whole.copyRect(card, left, top, 0, 0, w, h, false, false);
                card.writeToFile(new File(dir, name));
            }
            return Component.translatable("gui.cookbook.card_saved", "screenshots/" + name);
        } catch (Exception e) {
            LogUtils.getLogger().warn("Chef's Codex: could not save the card", e);
            return Component.translatable("gui.cookbook.card_failed");
        }
    }
}
