package com.xiaofeiwu.cookbook;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * {@code /cookbook export}: writes every food in the game, with how to make it, what it takes, which station it is made at
 * and where the raw materials are found, to {@code cookbook-export.txt} in the game folder, in the language the game is
 * set to. It lists all foods, the ones the book hides included. Client only.
 */
final class ExportWriter {

    private ExportWriter() {
    }

    static Path write() throws Exception {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            throw new IllegalStateException("not in a world");
        }
        StatsCounter stats = mc.player.getStats();
        List<FoodCatalog.Entry> all = FoodCatalog.all();
        List<FoodCatalog.Entry> listed = FoodCatalog.listed(CookBookConfig.HIDE_RAW_FOODS.get());
        Set<Item> listedItems = new java.util.HashSet<>();
        listed.forEach(e -> listedItems.add(e.item()));

        // every kind of recipe that makes each item, also those whose ingredients the game cannot give
        Map<Item, Set<String>> unreadable = new HashMap<>();
        for (Recipe<?> r : mc.level.getRecipeManager().getRecipes()) {
            ItemStack res = r.getResultItem(mc.level.registryAccess());
            if (!res.isEmpty() && r.getIngredients().stream().allMatch(i -> i.isEmpty())) {
                ResourceLocation key = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
                unreadable.computeIfAbsent(res.getItem(), x -> new TreeSet<>()).add(key == null ? "unknown" : key.toString());
            }
        }

        // group by mod
        Map<String, List<FoodCatalog.Entry>> byMod = new TreeMap<>();
        for (FoodCatalog.Entry e : all) {
            byMod.computeIfAbsent(modName(BuiltInRegistries.ITEM.getKey(e.item()).getNamespace()), k -> new ArrayList<>()).add(e);
        }

        int withRecipe = 0, byHand = 0, noRecipe = 0, unreadableOnly = 0;
        Map<Item, Integer> unknownSource = new HashMap<>();
        List<String> body = new ArrayList<>();
        for (Map.Entry<String, List<FoodCatalog.Entry>> mod : byMod.entrySet()) {
            body.add("");
            body.add("################################################################");
            body.add("# " + mod.getKey() + "  (" + mod.getValue().size() + ")");
            body.add("################################################################");
            for (FoodCatalog.Entry e : mod.getValue()) {
                Item item = e.item();
                List<RecipeIndex.Entry> recipes = RecipeIndex.recipesFor(item);
                boolean hand = recipes.isEmpty() && SourceTable.madeByHand(item);
                body.add("");
                FoodStatus status = FoodCatalog.status(stats, e);
                body.add("== " + e.name() + "   [" + e.idLower() + "]   " + label("category.cookbook." + e.category().name().toLowerCase(Locale.ROOT))
                        + " | " + label("gui.cookbook.status." + status.name().toLowerCase(Locale.ROOT))
                        + " | " + (listedItems.contains(item) ? "\u4e66\u91cc\u5217\u51fa" : "\u4e66\u91cc\u9690\u85cf"));
                if (!recipes.isEmpty()) {
                    withRecipe++;
                    for (RecipeIndex.Entry r : recipes) {
                        body.add("  \u505a\u6cd5 [" + RecipeStations.name(r.type()) + station(r) + "]: " + ingredients(r) + (r.resultCount() > 1 ? "   -> \u5f97\u5230 " + r.resultCount() + " \u4e2a" : ""));
                    }
                    Map<Item, Integer> raw = RecipeIndex.raw(item, 1);
                    if (!(raw.size() == 1 && raw.containsKey(item))) {
                        body.add("  \u4ece\u96f6\u5f00\u59cb\u9700\u8981:");
                        for (Map.Entry<Item, Integer> m : raw.entrySet()) {
                            List<Component> from = SourceTable.sourcesOf(m.getKey());
                            String where;
                            if (from.isEmpty()) {
                                where = SourceTable.unknown(m.getKey()).getString();
                                unknownSource.merge(m.getKey(), 1, Integer::sum);
                            } else {
                                where = join(from, "\uff1b");
                            }
                            body.add("    - " + name(m.getKey()) + " x" + m.getValue() + "   \u2190 " + where);
                        }
                    }
                } else if (hand) {
                    byHand++;
                    for (Component c : SourceTable.sourcesOf(item)) {
                        body.add("  \u505a\u6cd5: " + c.getString());
                    }
                } else {
                    noRecipe++;
                    List<Component> from = SourceTable.sourcesOf(item);
                    if (from.isEmpty()) {
                        body.add("  \u6765\u6e90: " + SourceTable.unknown(item).getString());
                        unknownSource.merge(item, 1, Integer::sum);
                    } else {
                        body.add("  \u6765\u6e90: " + join(from, "\uff1b"));
                    }
                }
                Set<String> bad = unreadable.get(item);
                if (bad != null && recipes.isEmpty() && !hand) {
                    unreadableOnly++;
                    body.add("  !! \u6709\u914d\u65b9\u4f46\u4e66\u8bfb\u4e0d\u5230\u6750\u6599: " + bad);
                }
            }
        }

        List<String> out = new ArrayList<>();
        out.add("\u53a8\u795e\u5b9d\u5178 \u00b7 \u98df\u7269\u5bfc\u51fa");
        out.add("\u98df\u7269\u603b\u6570: " + all.size() + "   \u4e66\u91cc\u5217\u51fa: " + listed.size());
        out.add("\u6709\u53ef\u8bfb\u914d\u65b9: " + withRecipe + "   \u624b\u5de5\u505a\uff08Crock Pot \u7b49\uff09: " + byHand + "   \u6ca1\u6709\u914d\u65b9\uff08\u91c7\u96c6/\u6389\u843d\uff09: " + noRecipe
                + "   \u5176\u4e2d\u6709\u914d\u65b9\u4f46\u8bfb\u4e0d\u5230\u6750\u6599: " + unreadableOnly);
        out.add("\u201c\u6ca1\u6709\u8bb0\u5f55\u6765\u6e90\u201d\u7684\u539f\u6599\u79cd\u7c7b: " + unknownSource.size());
        out.addAll(body);

        out.add("");
        out.add("################################################################");
        out.add("# \u6ca1\u6709\u8bb0\u5f55\u6765\u6e90\u7684\u539f\u6599\uff08\u6309\u88ab\u591a\u5c11\u4e2a\u98df\u7269\u7528\u5230\u6392\u5e8f\uff09");
        out.add("################################################################");
        unknownSource.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .forEach(e -> out.add(String.format("%4d  %s  [%s]", e.getValue(), name(e.getKey()), BuiltInRegistries.ITEM.getKey(e.getKey()))));

        Path file = FMLPaths.GAMEDIR.get().resolve("cookbook-export.txt");
        Files.write(file, out, StandardCharsets.UTF_8);
        return file;
    }

    /** For a crafting-table recipe, whether the position matters. */
    private static String station(RecipeIndex.Entry r) {
        if (r.type().equals("minecraft:crafting") && r.grid() != null) {
            return r.grid().ordered() ? ", \u6709\u5e8f" : ", \u65e0\u5e8f";
        }
        return "";
    }

    private static String ingredients(RecipeIndex.Entry r) {
        List<String> parts = new ArrayList<>();
        for (RecipeIndex.Slot s : r.slots()) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < Math.min(3, s.choices().size()); i++) {
                names.add(ItemNames.plain(s.choices().get(i)));
            }
            String text = String.join(" / ", names) + (s.choices().size() > 3 ? " \u2026(" + s.choices().size() + "\u9009\u4e00)" : "");
            parts.add(text + (s.count() > 1 ? " x" + s.count() : ""));
        }
        return String.join(" + ", parts);
    }

    private static String join(List<Component> list, String sep) {
        List<String> s = new ArrayList<>();
        list.forEach(c -> s.add(c.getString()));
        return String.join(sep, s);
    }

    private static String name(Item item) {
        return ItemNames.plain(new ItemStack(item));
    }

    private static String label(String key) {
        return Component.translatable(key).getString();
    }

    private static String modName(String ns) {
        return ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName() + " (" + ns + ")").orElse(ns);
    }
}
