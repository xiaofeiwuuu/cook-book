package com.xiaofeiwu.cookbook;

import com.mojang.datafixers.util.Pair;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.xiaofeiwu.cookbook.BookRows.GridRow;
import com.xiaofeiwu.cookbook.BookRows.HeadingRow;
import com.xiaofeiwu.cookbook.BookRows.IconGridRow;
import com.xiaofeiwu.cookbook.BookRows.IconsRow;
import com.xiaofeiwu.cookbook.BookRows.RawRow;
import com.xiaofeiwu.cookbook.BookRows.Row;
import com.xiaofeiwu.cookbook.BookRows.TextRow;

import static com.xiaofeiwu.cookbook.CookBookScreen.INK;
import static com.xiaofeiwu.cookbook.CookBookScreen.SOFT;

/** What the right page says about one item, as the rows to draw: put together from the recipes and the tables. Client only. */
final class BookPages {

    private BookPages() {
    }

    /** A food's page (or an ingredient's): what it gives, how it is made, where it and its raw materials come from. */
    static List<Row> of(Item item, Player player) {
        List<Row> out = new ArrayList<>();
        ItemStack stack = new ItemStack(item);
        if (FoodCatalog.isFood(item)) {
            FoodProperties props = stack.getFoodProperties(player);
            if (props != null) {
                float saturation = props.getNutrition() * props.getSaturationModifier() * 2.0F;
                out.add(new BookRows.HungerRow(props.getNutrition(), saturation));
                for (Pair<MobEffectInstance, Float> e : props.getEffects()) {
                    MobEffectInstance effect = e.getFirst();
                    int seconds = effect.getDuration() / 20;
                    out.add(new TextRow(Component.translatable("gui.cookbook.effect", effect.getEffect().getDisplayName(),
                            String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60), Math.round(e.getSecond() * 100)), SOFT));
                }
            }
        }
        if (FoodCatalog.isFood(item) && !RecipeIndex.recipesFor(item).isEmpty()) {
            Difficulty.Rating rating = DishFacts.rating(item);
            out.add(new BookRows.StarsRow(rating));
            out.add(new BookRows.LarderRow(item));
            out.add(new BookRows.TrackRow(item));
        }
        List<Item> sameName = FoodCatalog.sameName(item);
        if (sameName.size() > 1) {
            // one place on the list for all of them; here is which one this page is about, and the way to the others
            String mod = SourceTable.modName(item);
            out.add(new TextRow(Component.translatable("gui.cookbook.same_name", sameName.size(),
                    mod == null ? Component.translatable("gui.cookbook.vanilla") : Component.literal(mod)), SOFT));
            out.add(new IconGridRow(sameName, item));
        }
        List<RecipeIndex.Entry> recipes = RecipeIndex.recipesFor(item);
        out.add(new HeadingRow(Component.translatable("gui.cookbook.how")));
        boolean byHand = recipes.isEmpty() && SourceTable.madeByHand(item);
        if (recipes.isEmpty() && !byHand) {
            out.add(new TextRow(Component.translatable("gui.cookbook.no_recipe"), SOFT));
        }
        for (RecipeIndex.Entry r : recipes) {
            boolean crafting = r.type().equals("minecraft:crafting");
            Component label = RecipeStations.component(r.type());
            if (crafting) {
                label = label.copy().append(" \u00b7 ").append(Component.translatable(r.grid() == null || r.grid().ordered() ? "gui.cookbook.shaped" : "gui.cookbook.shapeless"));
            }
            out.add(new TextRow(label, SOFT));
            out.add(r.grid() != null ? new GridRow(r.grid(), r.result(), r.resultCount(), crafting) : new IconsRow(r.slots()));
            if (r.resultCount() > 1) {
                out.add(new TextRow(Component.translatable("gui.cookbook.makes", r.resultCount()), SOFT));
            }
        }
        List<Component> sources = SourceTable.sourcesOf(item);
        if (byHand) {
            // made by hand (a Crock Pot dish): the conditions are the recipe
            boolean first = true;
            for (Component c : sources) {
                out.add(new TextRow(first ? c : Component.literal("\u00b7 ").append(c), first ? SOFT : INK));
                first = false;
            }
        } else if (recipes.isEmpty() || !sources.isEmpty()) {
            out.add(new HeadingRow(Component.translatable("gui.cookbook.where")));
            if (sources.isEmpty()) {
                out.add(new TextRow(SourceTable.unknown(item), SOFT, SourceTable.modName(item)));
            }
            for (Component c : sources) {
                out.add(new TextRow(c, INK));
            }
        }
        if (!recipes.isEmpty()) {
            Map<Item, Integer> raw = RecipeIndex.raw(item, 1);
            if (!(raw.size() == 1 && raw.containsKey(item))) {
                out.add(new HeadingRow(Component.translatable("gui.cookbook.raw")));
                out.add(new TextRow(Component.translatable("gui.cookbook.raw_note"), SOFT));
                for (Map.Entry<Item, Integer> e : raw.entrySet()) {
                    List<Component> from = SourceTable.sourcesOf(e.getKey());
                    boolean unknown = from.isEmpty();
                    if (from.isEmpty()) {
                        from = List.of(SourceTable.unknown(e.getKey()));
                    }
                    out.add(new RawRow(e.getKey(), e.getValue(), from, unknown ? SourceTable.modName(e.getKey()) : null));
                }
            }
        }
        return out;
    }

    /** The names of these items in a row, as they are said in a sentence: "sugar, egg". */
    static Component names(List<Item> items) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                out.append(Component.translatable("gui.cookbook.list_comma"));
            }
            out.append(ItemNames.of(new ItemStack(items.get(i))));
        }
        return out;
    }

    /**
     * The page of the food chain: everything that can be made of this ingredient, step by step.
     *
     * @param foodMap  every food of the game, by item
     * @param category only the foods of this shelf are listed; {@link FoodCategory#ALL} for every one
     */
    static List<Row> chain(Item item, Map<Item, FoodCatalog.Entry> foodMap, FoodCategory category) {
        List<Row> out = new ArrayList<>();
        FoodChain.Result<Item> result = new FoodChain<Item>(new FoodChain.Graph<>() {
            @Override
            public java.util.Collection<Item> madeWith(Item ingredient) {
                return RecipeIndex.madeWith(ingredient);
            }

            @Override
            public boolean isFood(Item i) {
                return foodMap.containsKey(i);
            }
        }).from(item, 4, 3000);
        Map<Item, String> names = new java.util.HashMap<>();
        List<List<Item>> levels = new ArrayList<>();
        int total = 0;
        for (List<Item> level : result.foods()) {
            List<Item> kept = new ArrayList<>();
            for (Item i : level) {
                if (category == FoodCategory.ALL || foodMap.get(i).category() == category) {
                    kept.add(i);
                    names.put(i, foodMap.get(i).nameLower());
                }
            }
            kept.sort(java.util.Comparator.comparing(names::get));
            levels.add(kept);
            total += kept.size();
        }
        out.add(new TextRow(Component.translatable("gui.cookbook.chain_total", ItemNames.plain(new ItemStack(item)), total), INK));
        if (category != FoodCategory.ALL) {
            out.add(new TextRow(Component.translatable("gui.cookbook.chain_filtered", Component.translatable("category.cookbook." + category.name().toLowerCase(Locale.ROOT))), SOFT));
        }
        if (result.cut()) {
            out.add(new TextRow(Component.translatable("gui.cookbook.chain_cut"), SOFT));
        }
        if (total == 0) {
            out.add(new TextRow(Component.translatable("gui.cookbook.chain_none"), SOFT));
        }
        if (!result.stages().isEmpty()) {
            out.add(new HeadingRow(Component.translatable("gui.cookbook.chain_stages")));
            out.add(new IconGridRow(result.stages()));
        }
        for (int i = 0; i < levels.size(); i++) {
            if (!levels.get(i).isEmpty()) {
                out.add(new HeadingRow(i == 0 ? Component.translatable("gui.cookbook.chain_level1", levels.get(i).size())
                        : Component.translatable("gui.cookbook.chain_levelN", i, levels.get(i).size())));
                out.add(new IconGridRow(levels.get(i)));
            }
        }
        return out;
    }
}
