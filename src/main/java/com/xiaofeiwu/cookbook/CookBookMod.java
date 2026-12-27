package com.xiaofeiwu.cookbook;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * The book itself works on the client alone: everything it shows is already there (recipes) or can be asked for
 * (statistics). The prizes for its goals are real blocks, which a server must know too: they are
 * a mod of their own that plugs into {@link Prizes}.
 */
@Mod(CookBookMod.MODID)
public class CookBookMod {

    public static final String MODID = "cookbook";

    public CookBookMod(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.CLIENT, CookBookConfig.SPEC);
    }
}
