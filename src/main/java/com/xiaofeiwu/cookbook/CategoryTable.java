package com.xiaofeiwu.cookbook;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/**
 * Foods sorted by hand: read from every resource pack's {@code assets/<namespace>/cookbook_categories/*.json}, each file
 * {@code {"item id": "shelf"}}, the shelf being one of {@link FoodCategory} in lower case ({@code "baked"}, {@code "soup"},
 * {@code "seafood"}...). They win over the automatic sorting,
 * so another mod, or a resource pack, can correct a food that was put on the wrong shelf. Client only.
 */
final class CategoryTable {

    private static Map<String, FoodCategory> table;

    private CategoryTable() {
    }

    static void clear() {
        table = null;
    }

    static Map<String, FoodCategory> overrides() {
        if (table != null) {
            return table;
        }
        Map<String, FoodCategory> loaded = new HashMap<>();
        Map<ResourceLocation, Resource> files = Minecraft.getInstance().getResourceManager()
                .listResources("cookbook_categories", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<ResourceLocation, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                for (Map.Entry<String, com.google.gson.JsonElement> e : json.entrySet()) {
                    FoodCategory c = FoodCategory.byName(e.getValue().getAsString());
                    if (c != null && c != FoodCategory.ALL) {
                        loaded.put(e.getKey(), c);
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
