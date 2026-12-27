package com.xiaofeiwu.cookbook;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Client only. */
final class ModKeys {

    static final KeyMapping OPEN = new KeyMapping("key.cookbook.open", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.cookbook");

    private ModKeys() {
    }
}
