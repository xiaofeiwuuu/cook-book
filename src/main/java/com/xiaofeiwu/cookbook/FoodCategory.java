package com.xiaofeiwu.cookbook;

import java.util.Locale;
import java.util.Map;

/**
 * The book's shelves. {@link #ALL} is only for the tab that shows everything; no food belongs to it.
 * A food is put on a shelf by the data files (every food of the pack is sorted there, by hand and by what it is made of),
 * and by the rules below for anything they do not name: what it is called and what the game says about it.
 */
enum FoodCategory {
    ALL, STAPLE, BAKED, SOUP, MEAT, SEAFOOD, PRODUCE, SWEET, DRINK, SEASONING, LATIAO, OTHER;

    private static final String[] LATIAO_WORDS = {"latiao"};
    private static final String[] DRINK_WORDS = {"tea", "coffee", "wine", "beer", "juice", "cocktail", "whisk", "vodka", "rum", "liquor", "cider", "soda",
            "smoothie", "latte", "mead", "kvass", "milkshake", "lager", "stout", "espresso", "americano", "mocha", "cola", "lemonade"};
    private static final String[] SOUP_WORDS = {"soup", "stew", "broth", "chowder", "hotpot", "bisque", "gumbo", "goulash", "curry"};
    private static final String[] STAPLE_WORDS = {"rice", "noodle", "noodles", "pasta", "ramen", "udon", "sushi", "onigiri", "porridge", "congee", "spaghetti", "risotto"};
    private static final String[] BAKED_WORDS = {"bread", "cake", "pie", "cookie", "biscuit", "muffin", "pastry", "bun", "toast", "pancake", "waffle", "tart", "pizza",
            "sandwich", "burger", "bagel", "croissant", "pretzel", "roll", "wrap", "taco", "burrito", "scone", "cupcake", "brownie", "dumpling", "bao"};
    private static final String[] SWEET_WORDS = {"candy", "chocolate", "icecream", "popsicle", "jelly", "jam", "pudding", "mousse", "marshmallow", "caramel",
            "lollipop", "gummy", "sundae", "dessert", "honey", "toffee", "fudge"};
    private static final String[] SEASONING_WORDS = {"sauce", "oil", "powder", "vinegar", "salt", "spice", "dressing", "paste", "butter", "cheese", "cream", "flour", "dough", "yeast", "egg", "syrup"};
    private static final String[] PRODUCE_WORDS = {"carrot", "potato", "apple", "berry", "berries", "melon", "beet", "kelp", "mushroom", "pumpkin", "salad", "vegetable",
            "fruit", "corn", "tomato", "onion", "cabbage", "pepper", "lettuce", "cucumber", "grape", "orange", "lemon", "banana", "cherry", "peach", "pear", "bean", "nut"};

    /**
     * @param id        the item's id, like {@code minecraft:cooked_beef}
     * @param isMeat    the game's own "meat" flag on the food (what wolves like)
     * @param isFish    the item is in the {@code minecraft:fishes} tag
     * @param overrides ids that are sorted by hand, from the data files; they win over everything else
     */
    static FoodCategory classify(String id, boolean isMeat, boolean isFish, Map<String, FoodCategory> overrides) {
        FoodCategory forced = overrides.get(id);
        if (forced != null) {
            return forced;
        }
        String path = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        String[] words = path.split("_");
        if (hasAny(words, LATIAO_WORDS)) {
            return LATIAO;
        }
        if (hasAny(words, DRINK_WORDS)) {
            return DRINK;
        }
        if (hasAny(words, SOUP_WORDS)) {
            return SOUP;
        }
        if (hasAny(words, STAPLE_WORDS)) {
            return STAPLE;
        }
        if (hasAny(words, BAKED_WORDS)) {
            return BAKED;
        }
        if (hasAny(words, SWEET_WORDS) || path.contains("ice_cream")) {
            return SWEET;
        }
        if (isFish) {
            return SEAFOOD;
        }
        if (isMeat) {
            return MEAT;
        }
        if (hasAny(words, SEASONING_WORDS)) {
            return SEASONING;
        }
        if (hasAny(words, PRODUCE_WORDS)) {
            return PRODUCE;
        }
        return OTHER;
    }

    /** True if the id has one of these as a whole word (so that "heart" does not match "hearty"), also in the plural. */
    private static boolean hasAny(String[] idWords, String[] wanted) {
        for (String w : idWords) {
            for (String x : wanted) {
                if (w.startsWith(x) && (w.length() == x.length() || w.length() == x.length() + 1 && w.endsWith("s")
                        || w.length() == x.length() + 2 && w.endsWith("es"))) {
                    return true;
                }
            }
        }
        return false;
    }

    static FoodCategory byName(String name) {
        for (FoodCategory c : values()) {
            if (c.name().equalsIgnoreCase(name)) {
                return c;
            }
        }
        return null;
    }
}
