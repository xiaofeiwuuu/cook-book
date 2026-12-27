package com.xiaofeiwu.cookbook;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * An item's name for the book. Some mods add icons after the names of foods (the hunger points, as characters from a private
 * range of the font); the book's font has no pictures for them, so they showed up as black squares. They are left out here.
 */
final class ItemNames {

    private ItemNames() {
    }

    static String clean(String name) {
        return name.replaceAll("[\\ue000-\\uf8ff]", "").trim();
    }

    static String plain(ItemStack stack) {
        return clean(stack.getHoverName().getString());
    }

    /** The name as a player would type it into a search box: no colour codes, no icons. */
    static String copyable(ItemStack stack) {
        return plain(stack).replaceAll("\u00a7.?", "").trim();
    }

    static Component of(ItemStack stack) {
        return Component.literal(plain(stack));
    }
}
