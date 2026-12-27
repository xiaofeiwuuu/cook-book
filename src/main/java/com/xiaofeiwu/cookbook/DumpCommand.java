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
 * {@code /cookbook dump}: writes what the book sees (every food, which of them it lists and why, and every kind of recipe
 * with how many give food) to {@code cookbook-dump.txt} in the game folder. For finding out which foods a pack's mods add
 * are missing from the book, and why. Client only.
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
        })));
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
        Path file = FMLPaths.GAMEDIR.get().resolve("cookbook-dump.txt");
        Files.write(file, out, StandardCharsets.UTF_8);
        return file;
    }
}
