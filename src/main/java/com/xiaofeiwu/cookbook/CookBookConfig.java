package com.xiaofeiwu.cookbook;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

public final class CookBookConfig {

    public static final ForgeConfigSpec SPEC;
    /** Set once the player has been told which key opens the book. */
    public static final ForgeConfigSpec.BooleanValue HINT_SHOWN;

    /** Raw foods (raw beef, raw cod, apples...) have no recipe: they are found, not made. Hidden from the list by default. */
    public static final ForgeConfigSpec.BooleanValue HIDE_RAW_FOODS;

    /** The foods that were looked at in the book, newest first. The book keeps this list itself; there is no need to edit it. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> HISTORY;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        HINT_SHOWN = b.comment("Set to true once the key hint has been shown in chat; set it back to false to see it again.")
                .define("hintShown", false);
        HIDE_RAW_FOODS = b.comment("Only list foods that have to be made (they have a crafting, smelting, smoking or campfire recipe).",
                        "Set to false to list every food, raw beef and apples included.")
                .define("hideRawFoods", true);
        HISTORY = b.comment("The foods looked at in the book, newest first. The book keeps this list itself.")
                .defineListAllowEmpty("history", List.of(), o -> o instanceof String);
        SPEC = b.build();
    }

    private CookBookConfig() {
    }
}
