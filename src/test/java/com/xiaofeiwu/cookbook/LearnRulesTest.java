package com.xiaofeiwu.cookbook;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LearnRulesTest {

    private static JsonObject json(String text) {
        return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
    }

    @Test
    void lootTableGivesItsItemsAndNamesTheTablesItHandsOnTo() {
        JsonObject table = json("{'pools':[{'entries':[{'type':'minecraft:item','name':'minecraft:wheat'},"
                + "{'type':'minecraft:alternatives','children':[{'type':'item','name':'mod:rice'},{'type':'minecraft:tag','name':'forge:seeds'}]},"
                + "{'type':'minecraft:loot_table','name':'mod:chests/extra'}]}]}");
        Set<String> items = new LinkedHashSet<>(), refs = new LinkedHashSet<>();
        LearnRules.lootItems(table, items, refs);
        assertEquals(Set.of("minecraft:wheat", "mod:rice"), items);
        assertEquals(Set.of("mod:chests/extra"), refs);
    }

    @Test
    void lootModifierAddsItsItemToTheTablesItNames() {
        JsonObject modifier = json("{'type':'mod:add_item','conditions':[{'condition':'forge:loot_table_id','loot_table_id':'minecraft:entities/pig'}],'item':'mod:ham'}");
        LearnRules.Added added = new LearnRules.Added();
        LearnRules.lootModifier(modifier, id -> Set.of(), added);
        assertEquals(Map.of("minecraft:entities/pig", Set.of("mod:ham")), added.tables);
    }

    @Test
    void lootModifierThatPointsAtAnotherTableAddsWhatThatTableGives() {
        JsonObject modifier = json("{'conditions':[{'loot_table_id':'minecraft:chests/simple_dungeon'}],'lootTable':'mod:chests/inject'}");
        LearnRules.Added added = new LearnRules.Added();
        LearnRules.lootModifier(modifier, id -> id.equals("mod:chests/inject") ? Set.of("mod:rope") : Set.of(), added);
        assertEquals(Set.of("mod:rope"), added.tables.get("minecraft:chests/simple_dungeon"));
        assertEquals(Set.of("mod:chests/inject"), added.poured);   // that table is no chest of its own
    }

    @Test
    void lootModifierMayNameTheMobOrTheBlockInsteadOfATable() {
        LearnRules.Added added = new LearnRules.Added();
        LearnRules.lootModifier(json("{'conditions':[{'condition':'minecraft:entity_properties','entity':'killer','predicate':{'type':'minecraft:player'}},"
                + "{'condition':'minecraft:entity_properties','entity':'this','predicate':{'type':'minecraft:pig'}}],'item':'mod:ham'}"), id -> Set.of(), added);
        LearnRules.lootModifier(json("{'conditions':[{'condition':'minecraft:entity_properties','entity':'this','predicate':{'type':'#mod:birds'}}],'item':'mod:wing'}"), id -> Set.of(), added);
        LearnRules.lootModifier(json("{'conditions':[{'condition':'minecraft:block_state_property','block':'mod:pie'}],'item':'mod:pie_slice'}"), id -> Set.of(), added);
        assertEquals(Map.of("minecraft:pig", Set.of("mod:ham"), "#mod:birds", Set.of("mod:wing")), added.mobs);
        assertEquals(Map.of("mod:pie", Set.of("mod:pie_slice")), added.blocks);
    }

    @Test
    void lootModifierThatSaysNotWhereItAppliesIsLeftOut() {
        LearnRules.Added added = new LearnRules.Added();
        LearnRules.lootModifier(json("{'conditions':[{'condition':'minecraft:killed_by_player'}],'item':'mod:ham'}"), id -> Set.of(), added);
        LearnRules.lootModifier(json("{'conditions':[{'condition':'minecraft:inverted','term':{'condition':'forge:loot_table_id','loot_table_id':'minecraft:entities/pig'}}],'item':'mod:ham'}"), id -> Set.of(), added);
        assertTrue(added.tables.isEmpty() && added.mobs.isEmpty() && added.blocks.isEmpty());
    }

    @Test
    void seaFloorAndCavesAreLeftOutUnlessThePlantGrowsNowhereElse() {
        Set<String> marginal = Set.of("minecraft:ocean", "minecraft:dripstone_caves");
        assertEquals(Set.of("minecraft:plains"), LearnRules.whereItReallyGrows(Set.of("minecraft:plains", "minecraft:ocean", "minecraft:dripstone_caves"), marginal));
        assertEquals(Set.of("minecraft:ocean"), LearnRules.whereItReallyGrows(Set.of("minecraft:ocean"), marginal));
    }

    @Test
    void aChestThatHoldsATreasureMapIsNotRolled() {
        assertTrue(LearnRules.slowToRoll(json("{'pools':[{'entries':[{'type':'minecraft:item','name':'minecraft:map','functions':[{'function':'minecraft:exploration_map'}]}]}]}")));
        assertFalse(LearnRules.slowToRoll(json("{'pools':[{'entries':[{'type':'minecraft:item','name':'minecraft:bread'}]}]}")));
    }

    @Test
    void featurePlacesItsBlocksButNotWhatItMayReplace() {
        JsonObject feature = json("{'type':'minecraft:random_patch','config':{'feature':{'feature':{'config':{'to_place':{'state':{'Name':'mod:wild_rice'}}}},"
                + "'placement':[{'type':'minecraft:block_predicate_filter','predicate':{'blocks':'minecraft:water'}}]},"
                + "'replaceable_blocks':[{'Name':'minecraft:stone'}]}}");
        Set<String> blocks = new LinkedHashSet<>();
        LearnRules.placedBlocks(feature, blocks);
        assertEquals(Set.of("mod:wild_rice"), blocks);
    }

    @Test
    void biomesAreListedTheFamiliarOnesFirstAndNotAtAllWhenEverywhere() {
        assertEquals("biomes:plains,swamp,mod:orchard", LearnRules.biomesEntry(Set.of("mod:orchard", "minecraft:swamp", "minecraft:plains")));
        Set<String> everywhere = new LinkedHashSet<>();
        for (int i = 0; i <= LearnRules.MAX_BIOMES; i++) {
            everywhere.add("mod:biome" + i);
        }
        assertNull(LearnRules.biomesEntry(everywhere));
        assertNull(LearnRules.biomesEntry(Set.of()));
    }

    @Test
    void mobsAndBlocksComeFirstAndChestsOnlyWhenNothingBetterIsKnown() {
        LearnRules.Found f = new LearnRules.Found();
        f.mobs.addAll(Set.of("mod:c", "mod:a", "mod:b"));
        f.blocks.add("mod:wild_rice");
        f.chests.add("minecraft:chests/simple_dungeon");
        f.biomes.add("minecraft:swamp");
        assertEquals(List.of("mob:mod:a", "mob:mod:b", "harvest:mod:wild_rice", "biomes:swamp"), LearnRules.entries(f, false));
    }

    @Test
    void whatCanBeMadeIsNotSaidToComeFromChestsOrTraders() {
        LearnRules.Found bread = new LearnRules.Found();
        bread.chests.add("minecraft:chests/village/village_plains_house");
        bread.trades.add("farmer");
        bread.wanderingTrader = true;
        assertEquals(List.of(), LearnRules.entries(bread, true));
        assertEquals(List.of("trade:farmer", "wandering_trader"), LearnRules.entries(bread, false));
    }

    @Test
    void theGamesOwnMobsAreNamedBeforeAMods() {
        LearnRules.Found ham = new LearnRules.Found();
        ham.mobs.addAll(Set.of("amod:tusker", "bmod:boar", "minecraft:pig"));
        assertEquals(List.of("mob:minecraft:pig", "mob:amod:tusker"), LearnRules.entries(ham, false));
    }

    @Test
    void aCropThatIsItsOwnSeedSaysWhereTheFirstOneComesFromAndThenToGrowIt() {
        LearnRules.Found onion = new LearnRules.Found();
        onion.crops.add("mod:onions");
        onion.chests.add("minecraft:chests/village/village_plains_house");
        assertEquals(List.of("chests:minecraft:chests/village/village_plains_house", "harvest:mod:onions"), LearnRules.entries(onion, false));
        assertEquals(List.of("harvest:mod:onions"), LearnRules.entries(onion, true));
    }

    @Test
    void whatCanBeMadeButAlsoDropsStillNamesTheDrop() {
        LearnRules.Found f = new LearnRules.Found();
        f.mobs.add("mod:duck");
        assertEquals(List.of("mob:mod:duck"), LearnRules.entries(f, true));
    }

    @Test
    void aBlockThatIsPlacedByHandIsNoPlaceToFindWhereItGrows() {
        LearnRules.Found planks = new LearnRules.Found();
        planks.biomes.add("minecraft:plains");
        assertEquals(List.of(), LearnRules.entries(planks, true));
        assertEquals(List.of("biomes:plains"), LearnRules.entries(planks, false));
    }

    @Test
    void chestsNameTheGamesOwnStructuresFirstAndStopAfterAFew() {
        assertEquals("chests:minecraft:chests/igloo_chest,amod:chests/tower", LearnRules.chestsEntry(Set.of("amod:chests/tower", "minecraft:chests/igloo_chest")));
        Set<String> many = new LinkedHashSet<>();
        for (int i = 0; i < LearnRules.MAX_CHESTS + 2; i++) {
            many.add("mod:chests/c" + i);
        }
        String entry = LearnRules.chestsEntry(many);
        assertTrue(entry.endsWith(",+"));
        assertEquals(LearnRules.MAX_CHESTS + 1, entry.substring(7).split(",").length);
    }

    @Test
    void cheeseWheelIsNoSourceOfSlicesButACropIsOfItsFruit() {
        assertFalse(LearnRules.natural("mod:cheese_slice", Set.of("minecraft:milk_bucket")));
        assertTrue(LearnRules.natural("mod:tomato", Set.of("mod:tomato")));     // the seeds are made of the tomato
        assertTrue(LearnRules.natural("mod:ruby", null));                      // ore cannot be crafted
    }

    @Test
    void ingredientsAreFoundWhereverTheRecipeKeepsThem() {
        JsonObject recipe = json("{'type':'mod:grill','ingredient':{'item':'mod:raw_skewer'},'container':{'tag':'forge:bowls','count':2},"
                + "'content':{'recipe':[{'item':'minecraft:sugar'},[{'item':'mod:a'},{'item':'mod:b'}]]},"
                + "'output':{'item':'mod:skewer'},'conditions':[{'item':'mod:not_an_ingredient'}]}");
        List<LearnRules.RawSlot> slots = LearnRules.recipeSlots(recipe);
        assertEquals(4, slots.size());
        assertEquals("mod:raw_skewer", slots.get(0).ingredient().getAsJsonObject().get("item").getAsString());
        assertEquals(2, slots.get(1).count());
        assertTrue(slots.get(3).ingredient().isJsonArray());
        assertEquals(List.of(Map.entry("mod:skewer", 1)), LearnRules.recipeResults(recipe));
    }

    @Test
    void resultsMayBeAListOrAPlainId() {
        assertEquals(List.of(Map.entry("mod:ham", 2), Map.entry("mod:bone", 1)),
                LearnRules.recipeResults(json("{'jei':[{'item':'mod:ham','count':2},{'item':'mod:bone'}]}")));
        assertEquals(List.of(Map.entry("mod:tea", 1)), LearnRules.recipeResults(json("{'result':'mod:tea'}")));
        assertEquals(List.of(), LearnRules.recipeResults(json("{'type':'minecraft:smithing_trim'}")));
    }

    @Test
    void crockPotConditionsBecomeTheDishesLines() {
        JsonObject dish = json("{'requirements':[{'type':'CATEGORY_MIN','category':'MEAT','min':1.5},{'type':'CATEGORY_MAX','category':'VEGGIE','max':0.0},"
                + "{'type':'CATEGORY_MAX_EXCLUSIVE','category':'SWEETENER','max':2.0},{'type':'MUST_CONTAIN_INGREDIENT','ingredient':{'tag':'forge:eggs'},'quantity':2},"
                + "{'type':'MUST_CONTAIN_INGREDIENT_LESS_THAN','ingredient':{'item':'minecraft:stick'},'quantity':1},{'type':'COMBINATION_AND'}]}");
        assertEquals(List.of("craft_crockpot", "cp:min:MEAT:1.5", "cp:none:VEGGIE", "cp:maxx:SWEETENER:2", "cp:need:2:minecraft:egg,mod:duck_egg",
                "cp:lt:1:minecraft:stick", "cp:hard"), LearnRules.crockPot(dish, tag -> List.of("minecraft:egg", "mod:duck_egg")));
    }

    @Test
    void learnedDataSurvivesTheFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        JsonObject recipe = json("{'result':'mod:skewer','count':1,'station':'mod:grill','ingredients':[['mod:raw_skewer']]}");
        Learned learned = new Learned(Map.of("mod:rice", List.of("harvest:mod:wild_rice", "biomes:swamp")), List.of(recipe), "3:abc");
        java.nio.file.Path file = dir.resolve("sub").resolve("learned.json");
        learned.write(file);
        Learned back = Learned.read(file);
        assertEquals(learned.sources, back.sources);
        assertEquals(List.of(recipe), back.recipes);
        assertEquals("3:abc", back.mods);
        assertTrue(Learned.read(dir.resolve("nothing.json")).isEmpty());
    }

    @Test
    void aFileOfAnotherFormatIsNotUsed(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path file = dir.resolve("learned.json");
        java.nio.file.Files.writeString(file, "{\"format\":99,\"sources\":{\"mod:a\":[\"fishing\"]},\"recipes\":[]}");
        assertTrue(Learned.read(file).isEmpty());
    }
}
