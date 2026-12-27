package com.xiaofeiwu.cookbook;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.util.Optional;

/**
 * The game's hunger icons, and AppleSkin's saturation icons where the game has them (from the mod or from a resource
 * pack), copied into a texture of their own with a clear border round each. The book is drawn at a scale that is not a
 * whole number, and drawn straight from the game's sheet an icon then picks up a line of its neighbour. Taking them
 * from the sheets means the book shows what the player sees above the hotbar, whatever a resource pack has turned the
 * drumsticks into. Render thread only.
 */
final class HungerIcons {
    static final int EMPTY = 0, FULL = 1, HALF = 2, SATURATION = 3, SATURATION_HALF = 4;

    private static final ResourceLocation GAME = new ResourceLocation("textures/gui/icons.png");
    /** AppleSkin's sheet: its first row holds saturation at a quarter, a half, three quarters and whole. */
    private static final ResourceLocation APPLESKIN = new ResourceLocation("appleskin", "textures/icons.png");
    private static final int SIZE = 9, CELL = SIZE + 2, COUNT = 5;

    private static boolean tried, saturation;
    private static ResourceLocation texture;

    private HungerIcons() {
    }

    /** Forget the icons: a resource pack may have changed them. */
    static void clear() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(texture);
        }
        texture = null;
        tried = false;
        saturation = false;
    }

    /** Whether there are icons for saturation; without them the caller draws its own. */
    static boolean hasSaturation() {
        load();
        return saturation;
    }

    /** Draws one icon, 9 x 9. @return false if it could not be read, so the caller must draw it some other way */
    static boolean draw(GuiGraphics g, int icon, int x, int y) {
        load();
        if (texture == null || (icon >= SATURATION && !saturation)) {
            return false;
        }
        g.blit(texture, x, y, 0, icon * CELL + 1, 1, SIZE, SIZE, COUNT * CELL, CELL);
        return true;
    }

    private static void load() {
        if (tried) {
            return;
        }
        tried = true;
        Minecraft mc = Minecraft.getInstance();
        try {
            NativeImage game = read(mc, GAME);
            if (game == null) {
                return;
            }
            NativeImage apple = read(mc, APPLESKIN);
            try {
                int scale = Math.max(1, game.getWidth() / 256);
                if (apple != null) {
                    scale = Math.max(scale, apple.getWidth() / 256);
                }
                NativeImage out = new NativeImage(COUNT * CELL * scale, CELL * scale, true);
                copy(game, 16, 27, out, EMPTY, scale);
                copy(game, 52, 27, out, FULL, scale);
                copy(game, 61, 27, out, HALF, scale);
                if (apple != null) {
                    copy(apple, 27, 0, out, SATURATION, scale);
                    copy(apple, 9, 0, out, SATURATION_HALF, scale);
                }
                DynamicTexture made = new DynamicTexture(out);
                made.setFilter(false, false);
                texture = mc.getTextureManager().register("cookbook_hunger", made);
                saturation = apple != null;
            } finally {
                game.close();
                if (apple != null) {
                    apple.close();
                }
            }
        } catch (Exception | LinkageError e) {
            texture = null; // the caller draws the icons the plain way
        }
    }

    private static NativeImage read(Minecraft mc, ResourceLocation file) throws java.io.IOException {
        Optional<Resource> resource = mc.getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open()) {
            return NativeImage.read(in);
        }
    }

    /** Copies the icon at u, v (counted on a 256 sheet) into its cell, whatever the sheet's real size is. */
    private static void copy(NativeImage from, int u, int v, NativeImage to, int icon, int scale) {
        float per = from.getWidth() / 256f;
        for (int y = 0; y < SIZE * scale; y++) {
            for (int x = 0; x < SIZE * scale; x++) {
                int sx = (int) ((u + (x + 0.5f) / scale) * per), sy = (int) ((v + (y + 0.5f) / scale) * per);
                if (sx < from.getWidth() && sy < from.getHeight()) {
                    to.setPixelRGBA((icon * CELL + 1) * scale + x, scale + y, from.getPixelRGBA(sx, sy));
                }
            }
        }
    }
}
