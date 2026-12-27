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

    /** Foods that go by one name share one place in the book, and eating any of them counts for all. */
    public static final ForgeConfigSpec.BooleanValue MERGE_SAME_NAME;

    /** The dishes on the list of wishes are shown on the screen while playing, with what is still missing. */
    public static final ForgeConfigSpec.BooleanValue WISH_HUD;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        HINT_SHOWN = b.comment("Set to true once the key hint has been shown in chat; set it back to false to see it again.")
                .define("hintShown", false);
        HIDE_RAW_FOODS = b.comment("Only count dishes as foods: what has to be made and is not found in the world as it is.",
                        "Raw beef, apples and the like are then listed apart, as ingredients. Set to false to count everything that can be eaten.")
                .define("hideRawFoods", true);
        HISTORY = b.comment("The foods looked at in the book, newest first. The book keeps this list itself.")
                .defineListAllowEmpty("history", List.of(), o -> o instanceof String);
        MERGE_SAME_NAME = b.comment("Foods with the same name (a tea and its stronger brews, the same ice cream from five mods) share one place in the book,",
                        "and eating any of them counts. Set to false to list and count every one of them.")
                .define("mergeSameName", true);
        WISH_HUD = b.comment("Show the dishes you wished for on the screen while playing, with the ingredients still missing.")
                .define("wishHud", true);
        SPEC = b.build();
    }

    private CookBookConfig() {
    }
}
