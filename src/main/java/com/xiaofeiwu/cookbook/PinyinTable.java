package com.xiaofeiwu.cookbook;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/** The characters and their readings, from {@code assets/cookbook/pinyin.json}. Client only. */
final class PinyinTable {

    private static Map<Character, String[]> table;

    private PinyinTable() {
    }

    static void clear() {
        table = null;
    }

    static Map<Character, String[]> get() {
        if (table == null) {
            Map<Character, String[]> loaded = new HashMap<>();
            try (Reader reader = Minecraft.getInstance().getResourceManager().getResourceOrThrow(new ResourceLocation(CookBookMod.MODID, "pinyin.json")).openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                json.entrySet().forEach(e -> {
                    if (e.getKey().length() == 1) {
                        loaded.put(e.getKey().charAt(0), e.getValue().getAsString().split(","));
                    }
                });
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Chef's Codex: could not read the pinyin table", e);
            }
            table = loaded;
        }
        return table;
    }
}
