package com.xiaofeiwu.cookbook;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Grey icons for the foods the player has not had yet. The item's own texture file is read, turned into shades of grey
 * pixel by pixel, and kept as a texture of its own. That needs no shader (which Embeddium and shader packs like to take
 * over), and the grey is a real grey. Items whose texture cannot be read this way (drawn at run time, or a 3D model
 * without a flat texture) get a null here and the book falls back to dimming them. Render thread only.
 */
final class GrayIcons {

    private record Icon(ResourceLocation texture, int width, int height) {
    }

    /** An empty value is an item that was tried and has no grey icon: it is not tried again every frame. */
    private static final Map<Item, Optional<Icon>> CACHE = new HashMap<>();
    private static int counter;

    private GrayIcons() {
    }

    /** Forget every grey icon: the textures may have changed (a resource pack, a reload). */
    static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (Optional<Icon> icon : CACHE.values()) {
            icon.ifPresent(i -> mc.getTextureManager().release(i.texture()));
        }
        CACHE.clear();
    }

    /** Draws the grey icon 16 x 16 at x, y. @return false if there is none, so the caller must draw the item some other way */
    static boolean draw(GuiGraphics g, Item item, int x, int y) {
        Icon icon = CACHE.computeIfAbsent(item, i -> Optional.ofNullable(make(i))).orElse(null);
        if (icon == null) {
            return false;
        }
        g.blit(icon.texture(), x, y, 16, 16, 0, 0, icon.width(), icon.height(), icon.width(), icon.height());
        return true;
    }

    private static Icon make(Item item) {
        Minecraft mc = Minecraft.getInstance();
        try {
            TextureAtlasSprite sprite = mc.getItemRenderer().getModel(new ItemStack(item), null, null, 0).getParticleIcon();
            ResourceLocation name = sprite.contents().name();
            ResourceLocation file = new ResourceLocation(name.getNamespace(), "textures/" + name.getPath() + ".png");
            Optional<Resource> resource = mc.getResourceManager().getResource(file);
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().open(); NativeImage source = NativeImage.read(in)) {
                // an animated texture is its frames one under the other: the first one is the square at the top
                int w = Math.min(sprite.contents().width(), source.getWidth());
                int h = Math.min(sprite.contents().height(), source.getHeight());
                NativeImage grey = new NativeImage(w, h, false);
                for (int py = 0; py < h; py++) {
                    for (int px = 0; px < w; px++) {
                        int abgr = source.getPixelRGBA(px, py);
                        int r = abgr & 0xFF, gr = (abgr >> 8) & 0xFF, b = (abgr >> 16) & 0xFF, a = abgr >>> 24;
                        int l = (r * 299 + gr * 587 + b * 114) / 1000;
                        grey.setPixelRGBA(px, py, (a << 24) | (l << 16) | (l << 8) | l);
                    }
                }
                DynamicTexture texture = new DynamicTexture(grey);
                texture.setFilter(false, false);
                ResourceLocation id = mc.getTextureManager().register("cookbook_grey_" + (counter++), texture);
                return new Icon(id, w, h);
            }
        } catch (Exception | LinkageError e) {
            return null; // anything unexpected: this item is simply drawn the plain way
        }
    }
}
