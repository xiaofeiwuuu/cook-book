package com.xiaofeiwu.cookbook;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The name of the place a recipe is made at (a pot, a grill, a crafting table). The table in
 * {@code assets/<namespace>/cookbook_stations/*.json} says which block each recipe type belongs to ({@code "type": ["block id", ...]},
 * the first that exists is used) and the name is that block's name in the game's own language, which is what the player
 * sees on the block. Without an entry, which is the usual case: a language entry of ours, then the block the recipes of that
 * type name themselves as the place they are made at, then a block or item with the same id as the recipe type, and only
 * then the mod's name and the type's. Client only.
 */
final class RecipeStations {

    private static Map<String, List<String>> table;

    private RecipeStations() {
    }

    static void clear() {
        table = null;
    }

    static Component component(String typeId) {
        for (String id : load().getOrDefault(typeId, List.of())) {
            Component name = nameOf(id);
            if (name != null) {
                return name;
            }
        }
        // the mod's own name for it, where it has one: the title of the cookware's window
        String own = "container." + typeId.replace(':', '.').replace('/', '.');
        if (I18n.exists(own)) {
            return Component.translatable(own);
        }
        String key = "recipe.cookbook." + typeId.replace(':', '.').replace('/', '.');
        if (I18n.exists(key)) {
            return Component.translatable(key);
        }
        net.minecraft.world.item.Item symbol = RecipeIndex.stationItem(typeId);
        if (symbol != null) {
            return symbol.getDescription();
        }
        Component same = nameOf(typeId);
        if (same != null) {
            return same;
        }
        // a block of the same mod with nearly the same name: "ice_cream_making" is made at the "ice_cream_machine"
        if (typeId.contains(":")) {
            String mod = typeId.substring(0, typeId.indexOf(':'));
            List<String> blocks = new ArrayList<>();
            for (ResourceLocation block : BuiltInRegistries.BLOCK.keySet()) {
                if (block.getNamespace().equals(mod)) {
                    blocks.add(block.getPath());
                }
            }
            String guess = Stations.blockByName(typeId.substring(typeId.indexOf(':') + 1), blocks);
            if (guess != null) {
                return BuiltInRegistries.BLOCK.get(new ResourceLocation(mod, guess)).getName();
            }
        }
        // nothing known: the mod's name and the type's own name in words, not "namespace:path"
        String ns = typeId.contains(":") ? typeId.substring(0, typeId.indexOf(':')) : "minecraft";
        String path = typeId.substring(typeId.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
        String mod = net.minecraftforge.fml.ModList.get().getModContainerById(ns).map(c -> c.getModInfo().getDisplayName()).orElse(ns);
        return Component.literal(mod + " \u00b7 " + path);
    }

    static String name(String typeId) {
        return component(typeId).getString();
    }

    private static Component nameOf(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) {
            return null;
        }
        var block = BuiltInRegistries.BLOCK.getOptional(rl);
        if (block.isPresent() && block.get() != net.minecraft.world.level.block.Blocks.AIR) {
            return block.get().getName();
        }
        var item = BuiltInRegistries.ITEM.getOptional(rl);
        return item.isPresent() && item.get() != net.minecraft.world.item.Items.AIR ? item.get().getDescription() : null;
    }

    private static Map<String, List<String>> load() {
        if (table != null) {
            return table;
        }
        Map<String, List<String>> loaded = new HashMap<>();
        Map<ResourceLocation, Resource> files = Minecraft.getInstance().getResourceManager()
                .listResources("cookbook_stations", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : json.entrySet()) {
                    List<String> ids = loaded.computeIfAbsent(e.getKey(), k -> new ArrayList<>());
                    for (JsonElement v : e.getValue().getAsJsonArray()) {
                        ids.add(v.getAsString());
                    }
                }
            } catch (Exception ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read {}", file.getKey(), ex);
            }
        }
        table = loaded;
        return loaded;
    }
}
