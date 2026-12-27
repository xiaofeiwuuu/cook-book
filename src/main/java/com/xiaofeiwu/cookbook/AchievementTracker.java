package com.xiaofeiwu.cookbook;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Notices, in the background, when a goal in the book is reached and shows a pop-up for it. The progress itself is the
 * game's statistics, so nothing is lost if this is forgotten; only which pop-ups have already been shown is remembered,
 * in a small file in the config folder, one list for each world or server.
 *
 * <p>The first time a world is seen, what is already reached is recorded without a pop-up, so an old world does not
 * throw a dozen at once. Client only.
 */
final class AchievementTracker {

    private static final Gson GSON = new Gson();
    private static final int FIRST_REQUEST = 40, FIRST_CHECK = 100;   // ticks after logging in: ask for the statistics, then look
    private static final int POLL = 1200;                             // ticks between asking again, as a safety net
    private static final int AFTER_REQUEST = 20;                      // ticks to wait for the answer

    private static long ticks;
    private static long checkAt = -1;
    private static int lastFood = -1;
    private static float lastSaturation = -1.0F;
    private static String worldKey;
    private static Set<String> announced;

    private AchievementTracker() {
    }

    static void onLogin() {
        ticks = 0;
        checkAt = -1;
        lastFood = -1;
        worldKey = null;
        announced = null;
    }

    static void tick(Minecraft mc, LocalPlayer player) {
        ticks++;
        if (ticks == FIRST_REQUEST) {
            request(mc);
        }
        if (ticks == FIRST_CHECK) {
            check(mc, player);
        }
        if (ticks > FIRST_CHECK && ticks % POLL == 0) {
            request(mc);
            checkAt = ticks + AFTER_REQUEST;
        }
        // the hunger bar going up is the sign that something was eaten: the server tells the client that, but not the statistics
        int food = player.getFoodData().getFoodLevel();
        float saturation = player.getFoodData().getSaturationLevel();
        if (lastFood >= 0 && ticks > FIRST_CHECK && (food > lastFood || saturation > lastSaturation + 0.01F)) {
            request(mc);
            checkAt = ticks + AFTER_REQUEST;
        }
        lastFood = food;
        lastSaturation = saturation;
        if (checkAt >= 0 && ticks >= checkAt) {
            checkAt = -1;
            check(mc, player);
        }
    }

    private static void request(Minecraft mc) {
        ClientPacketListener connection = mc.getConnection();
        if (connection != null) {
            connection.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
        }
    }

    private static void check(Minecraft mc, LocalPlayer player) {
        try {
            List<FoodCatalog.Entry> foods = FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
            int[] counts = FoodCatalog.counts(player.getStats(), foods);
            if (announced == null) {
                load(mc, player);
            }
            boolean firstTime = announced == null;
            Set<String> seen = announced == null ? new HashSet<>() : announced;
            boolean changed = firstTime;
            boolean prizes = Prizes.on();
            for (Milestones.Milestone m : Milestones.reachedBy(counts[0], counts[1], foods.size())) {
                if (seen.add(m.id())) {
                    changed = true;
                    if (!firstTime) {
                        mc.getToasts().addToast(new MilestoneToast(name(m), prizes ? Prizes.icon(RewardPlan.forMilestone(m.id()))
                                : new ItemStack(m.track() == Milestones.Track.EATEN ? Items.COOKED_BEEF : Items.BREAD), prizes));
                    }
                }
            }
            // the smaller collections: every dish of a shelf, of a cookware, of a mod
            java.util.Map<FoodCatalog.Entry, Boolean> ate = new java.util.IdentityHashMap<>();
            for (FoodCatalog.Entry e : foods) {
                ate.put(e, FoodCatalog.status(player.getStats(), e) == FoodStatus.EATEN);
            }
            for (String kind : List.of(DishFacts.CATEGORY, DishFacts.STATION, DishFacts.MOD)) {
                for (FoodSets.FoodSet set : DishFacts.sets(kind, foods, ate::get)) {
                    if (set.complete() && set.id().equals(Progress.journal().tracked())) {
                        Progress.journal().track(null);      // done: nothing left to follow
                        DishFacts.retrack();
                    }
                    if (set.complete() && seen.add(set.id())) {
                        changed = true;
                        if (!firstTime) {
                            mc.getToasts().addToast(new MilestoneToast(Component.translatable("milestone.cookbook.set", DishFacts.setName(set)),
                                    prizes ? Prizes.icon(RewardPlan.forSet(set.id())) : new ItemStack(Items.GOLDEN_CARROT), prizes));
                        }
                    }
                }
            }
            // when each food was first eaten, and the wishes that came true
            Progress.noteEaten(player.getStats());
            Journal journal = Progress.journal();
            for (String id : List.copyOf(journal.wishes())) {
                net.minecraft.world.item.Item item = Progress.item(id);
                if (item != null && FoodCatalog.status(player.getStats(), item) == FoodStatus.EATEN && journal.dropWish(id)) {
                    mc.getToasts().addToast(new MilestoneToast(Component.translatable("milestone.cookbook.wish", ItemNames.of(new net.minecraft.world.item.ItemStack(item))),
                            new net.minecraft.world.item.ItemStack(item)));
                }
            }
            Progress.save();
            announced = seen;
            if (changed) {
                save();
            }
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not check the goals", e);
        }
    }

    static Component name(Milestones.Milestone m) {
        return Component.translatable("milestone.cookbook." + m.id());
    }

    // ===================================================== which pop-ups were shown ======================================

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("cookbook-progress.json");
    }

    /** One list for each world (single player) or server, and each player: statistics are kept per world. */
    static String keyOf(Minecraft mc, LocalPlayer player) {
        String where;
        if (mc.getSingleplayerServer() != null) {
            where = "world:" + mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getParent().getFileName();
        } else {
            ServerData server = mc.getCurrentServer();
            where = "server:" + (server == null ? "unknown" : server.ip);
        }
        return where + "/" + player.getUUID();
    }

    private static void load(Minecraft mc, LocalPlayer player) {
        worldKey = keyOf(mc, player);
        announced = null;
        try {
            if (Files.exists(file())) {
                JsonObject root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                if (root.has(worldKey)) {
                    announced = new HashSet<>();
                    for (var e : root.getAsJsonArray(worldKey)) {
                        announced.add(e.getAsString());
                    }
                }
            }
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read {}", file(), e);
        }
    }

    private static void save() {
        if (worldKey == null || announced == null) {
            return;
        }
        try {
            JsonObject root = new JsonObject();
            if (Files.exists(file())) {
                try {
                    root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                } catch (Exception ignored) {
                    // a damaged file is simply started again
                }
            }
            JsonArray list = new JsonArray();
            announced.stream().sorted().forEach(list::add);
            root.add(worldKey, list);
            Files.writeString(file(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not write {}", file(), e);
        }
    }
}
