package com.xiaofeiwu.cookbook;

import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The book's two commands. {@code /cookbook export} is {@link ExportWriter}'s. {@code /cookbook dump} writes what the book
 * sees to {@code cookbook-dump.txt} in the game folder: every food, which of them it lists and why, every kind of recipe
 * with how many give food, where the book's own tables and the game no longer agree, and what the book read from a world
 * by itself. {@code /cookbook learn} reads the world again. For finding out which foods a
 * pack's mods add are missing from the book, and whether the tables need to be made again after the pack changed.
 * Client only.
 */
@Mod.EventBusSubscriber(modid = CookBookMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
final class DumpCommand {

    private DumpCommand() {
    }

    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cookbook").then(Commands.literal("export").executes(ctx -> {
            try {
                ctx.getSource().sendSuccess(() -> Component.literal("Chef's Codex: exporting, the game may pause for a few seconds..."), false);
                Path file = ExportWriter.write();
                ctx.getSource().sendSuccess(() -> Component.literal("Chef's Codex: " + file), false);
                return Command.SINGLE_SUCCESS;
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: export failed", e);
                ctx.getSource().sendFailure(Component.literal("Chef's Codex: " + e));
                return 0;
            }
        })).then(Commands.literal("dump").executes(ctx -> {
            try {
                Path file = write();
                ctx.getSource().sendSuccess(() -> Component.literal("Chef's Codex: " + file), false);
                return Command.SINGLE_SUCCESS;
            } catch (Exception e) {
                ctx.getSource().sendFailure(Component.literal("Chef's Codex: " + e));
                return 0;
            }
        })).then(Commands.literal("learn").executes(ctx -> {
            // the world is read by itself on entering it; this is for after a pack's scripts were changed and reloaded
            if (WorldScan.start()) {
                ctx.getSource().sendSuccess(() -> Component.translatable("message.cookbook.learn_started"), false);
                return Command.SINGLE_SUCCESS;
            }
            ctx.getSource().sendFailure(Component.translatable(Minecraft.getInstance().getSingleplayerServer() == null
                    ? "message.cookbook.learn_remote" : "message.cookbook.learn_busy"));
            return 0;
        })));
    }

    private static void staleSection(List<String> out, String table, java.util.Collection<String> ids) {
        TableCheck.Report report = TableCheck.check(ids,
                ns -> ns.equals("minecraft") || net.minecraftforge.fml.ModList.get().isLoaded(ns),
                id -> {
                    ResourceLocation rl = ResourceLocation.tryParse(id);
                    return rl != null && BuiltInRegistries.ITEM.containsKey(rl);
                });
        out.add(table + ": " + ids.size() + " ids, " + report.stale().size() + " out of date");
        for (String id : report.stale()) {
            out.add("  STALE " + id);
        }
        if (!report.absentMods().isEmpty()) {
            out.add("  for mods that are not installed (nothing to fix): " + report.absentMods());
        }
    }

    private static Path write() throws Exception {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            throw new IllegalStateException("not in a world");
        }
        List<String> out = new ArrayList<>();
        List<FoodCatalog.Entry> all = FoodCatalog.all();
        List<FoodCatalog.Entry> listed = FoodCatalog.listed(true);

        // every kind of recipe that has each item as its result, with or without a readable ingredient list
        Map<net.minecraft.world.item.Item, java.util.Set<String>> producedBy = new java.util.HashMap<>();
        for (Recipe<?> r : mc.level.getRecipeManager().getRecipes()) {
            ItemStack res = r.getResultItem(mc.level.registryAccess());
            ResourceLocation k = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
            if (!res.isEmpty()) {
                boolean readable = !r.getIngredients().stream().allMatch(i -> i.isEmpty());
                producedBy.computeIfAbsent(res.getItem(), x -> new java.util.TreeSet<>()).add((k == null ? "unknown" : k.toString()) + (readable ? "" : "!noingredients"));
            }
        }
        // 1. recipe types: how many recipes, how many have a result, ingredients, and a food as the result
        Map<String, int[]> types = new TreeMap<>();
        Map<String, List<String>> samples = new TreeMap<>();
        for (Recipe<?> r : mc.level.getRecipeManager().getRecipes()) {
            ResourceLocation key = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
            String type = key == null ? "unknown" : key.toString();
            int[] c = types.computeIfAbsent(type, k -> new int[4]);
            c[0]++;
            ItemStack result = r.getResultItem(mc.level.registryAccess());
            if (!result.isEmpty()) {
                c[1]++;
            }
            if (!r.getIngredients().stream().allMatch(i -> i.isEmpty())) {
                c[2]++;
            }
            if (!result.isEmpty() && FoodCatalog.isFood(result.getItem())) {
                c[3]++;
                List<String> s = samples.computeIfAbsent(type, k -> new ArrayList<>());
                if (s.size() < 3) {
                    s.add(BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
                }
            }
        }
        out.add("== recipe types: total / has result / has ingredients / result is a food  (samples of foods)");
        for (Map.Entry<String, int[]> e : types.entrySet()) {
            int[] c = e.getValue();
            out.add(String.format("%-52s %5d %5d %5d %5d  %s", e.getKey(), c[0], c[1], c[2], c[3], samples.getOrDefault(e.getKey(), List.of())));
        }

        // 2. foods per mod: how many, how many are listed
        Map<String, int[]> perMod = new TreeMap<>();
        for (FoodCatalog.Entry e : all) {
            String ns = e.idLower().substring(0, e.idLower().indexOf(':'));
            int[] c = perMod.computeIfAbsent(ns, k -> new int[2]);
            c[0]++;
            if (listed.stream().anyMatch(l -> l.item() == e.item())) {
                c[1]++;
            }
        }
        out.add("");
        out.add("== foods per mod: all / listed in the book");
        for (Map.Entry<String, int[]> e : perMod.entrySet()) {
            out.add(String.format("%-36s %5d %5d", e.getKey(), e.getValue()[0], e.getValue()[1]));
        }

        // 3. every food: listed or hidden, its shelf, and the kinds of recipe that make it
        out.add("");
        out.add("== every food: LISTED/hidden  shelf  id  [types the book shows]  {every type that makes it; !noingredients = the book cannot read its ingredients}");
        for (FoodCatalog.Entry e : all) {
            boolean isListed = listed.stream().anyMatch(l -> l.item() == e.item());
            List<String> kinds = new ArrayList<>();
            for (RecipeIndex.Entry r : RecipeIndex.recipesFor(e.item())) {
                if (!kinds.contains(r.type())) {
                    kinds.add(r.type());
                }
            }
            out.add(String.format("%-7s %-8s %s  %s  %s", isListed ? "LISTED" : "hidden", e.category(), e.idLower(), kinds, producedBy.getOrDefault(e.item(), java.util.Set.of())));
        }
        // 4. the tables against the game: lines left behind by an item that is gone
        out.add("");
        out.add("== tables out of date: ids the tables name that the game does not have");
        List<String> sourceIds = new ArrayList<>();
        SourceTable.ids().forEach(id -> sourceIds.add(id.toString()));
        staleSection(out, "cookbook_sources", sourceIds);
        staleSection(out, "cookbook_categories", CategoryTable.overrides().keySet());

        // 5. the game against the tables: what a listed food needs that the book cannot say where to find
        out.add("");
        out.add("== missing from the tables: raw materials of listed foods with no known source  (how many foods need it)");
        Map<String, Integer> unknown = new TreeMap<>();
        for (FoodCatalog.Entry e : listed) {
            if (RecipeIndex.recipesFor(e.item()).isEmpty()) {
                continue;
            }
            for (net.minecraft.world.item.Item raw : RecipeIndex.raw(e.item(), 1).keySet()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(raw);
                if (!id.getNamespace().equals("minecraft") && SourceTable.sourcesOf(raw).isEmpty()) {
                    unknown.merge(id.toString(), 1, Integer::sum);
                }
            }
        }
        if (unknown.isEmpty()) {
            out.add("none");
        }
        unknown.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                .forEach(e -> out.add(String.format("%-52s %5d", e.getKey(), e.getValue())));

        // 6. what the book read from a world by itself
        Learned learned = WorldScan.learned();
        out.add("");
        out.add("== learned from a world: " + WorldScan.file());
        out.add("this session: " + WorldScan.lastReport);
        out.add("in use: sources for " + learned.sources.size() + " items, " + learned.recipes.size() + " recipes the game cannot list"
                + (learned.isEmpty() ? "" : learned.mods.equals(WorldScan.modsNow()) ? "  (read with the mods installed now)" : "  (READ WITH OTHER MODS OR VERSIONS: enter a world of your own to read it again)"));
        Map<String, Integer> kinds = new TreeMap<>();
        for (List<String> lines : learned.sources.values()) {
            for (String line : lines) {
                kinds.merge(line.contains(":") ? line.substring(0, line.indexOf(':')) : line, 1, Integer::sum);
            }
        }
        out.add("lines by kind: " + kinds);
        Map<String, Integer> stations = new TreeMap<>();
        for (com.google.gson.JsonObject r : learned.recipes) {
            stations.merge(r.get("station").getAsString(), 1, Integer::sum);
        }
        out.add("recipes by station: " + stations);

        Path file = FMLPaths.GAMEDIR.get().resolve("cookbook-dump.txt");
        Files.write(file, out, StandardCharsets.UTF_8);
        return file;
    }
}
