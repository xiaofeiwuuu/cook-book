package com.xiaofeiwu.cookbook;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** The Chef's Codex works on the client alone: everything it shows is already there (recipes) or can be asked for (statistics). */
@Mod(CookBookMod.MODID)
public class CookBookMod {

    public static final String MODID = "cookbook";

    public CookBookMod(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.CLIENT, CookBookConfig.SPEC);
    }
}
