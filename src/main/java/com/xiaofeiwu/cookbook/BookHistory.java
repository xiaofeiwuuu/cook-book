package com.xiaofeiwu.cookbook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;

/**
 * The foods that were looked at in the book, newest first: the strip along its top. Kept in the client's config file, so it
 * is still there the next time the game starts. Client only.
 */
final class BookHistory {

    /** How many are remembered, and how many of them fit on the strip. */
    private static final int KEPT = 30, SHOWN = 11;

    private static List<String> ids;
    private static List<Item> items;       // the ones on the strip, worked out once and again only when the list changes

    private BookHistory() {
    }

    private static List<String> ids() {
        if (ids == null) {
            ids = new ArrayList<>(CookBookConfig.HISTORY.get());
        }
        return ids;
    }

    /** The items on the strip, newest first. An id that is no longer in the game (its mod was taken out) is left out. */
    static List<Item> items() {
        if (items == null) {
            items = List.copyOf(resolve());
        }
        return items;
    }

    static void remember(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        List<String> h = ids();
        if (!h.isEmpty() && h.get(0).equals(id)) {
            return;
        }
        h.remove(id);
        h.add(0, id);
        while (h.size() > KEPT) {
            h.remove(h.size() - 1);
        }
        save();
    }

    static void clear() {
        ids().clear();
        save();
    }

    private static void save() {
        items = null;
        try {
            CookBookConfig.HISTORY.set(new ArrayList<>(ids()));
            CookBookConfig.HISTORY.save();
        } catch (RuntimeException ignored) {
            // the history is only lost when the game closes
        }
    }

    private static List<Item> resolve() {
        List<Item> out = new ArrayList<>();
        for (String id : ids()) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl != null && out.size() < SHOWN) {
                BuiltInRegistries.ITEM.getOptional(rl).ifPresent(out::add);
            }
        }
        return out;
    }
}
