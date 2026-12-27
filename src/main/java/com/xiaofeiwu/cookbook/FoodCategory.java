package com.xiaofeiwu.cookbook;

import java.util.Locale;
import java.util.Map;

/**
 * The book's shelves. {@link #ALL} is only for the tab that shows everything; no food belongs to it.
 * A food is put on a shelf by the data files, where a pack's foods are sorted by hand, and by the rules below for anything
 * they do not name: what it is called, in Chinese or in its id, and what the game says about it.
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
     * What a dish is called in Chinese says what it is, and its last word says it best: 鱼汤 is a soup, 牛肉面 is noodles.
     * {shelf, words}; among the words found in a name, the one that ends furthest to the right decides, the longer one
     * if two end together (牛奶 is a drink, not 牛).
     */
    private static final String[][] CHINESE = {
            {"LATIAO", "辣条"},
            {"DRINK", "酒 茶 汁 奶昔 咖啡 汽水 啤 饮 饮料 可乐 冰沙 苏打 拿铁 美式 威士忌 伏特加 朗姆 柠檬水 牛奶 豆浆 豆奶 拉格 菲士 特饮 酿 奶 水 露 摩卡 玛奇朵 卡布奇诺 浓缩 气泡 啤酒 清酒 米酒 蜜酒 椰汁 酸奶 乳 可可 思慕雪 特调 鸡尾酒 莫吉托 马天尼 玛格丽特 龙舌兰 白兰地 金酒 利口酒 香槟 饮品"},
            {"SOUP", "汤 炖 煲 羹 咖喱 杂烩 火锅 乱炖 炖菜 浓汤 味增 味噌 关东煮 罗宋 砂锅 汤锅 麻辣烫"},
            {"STAPLE", "饭 面 寿司 意面 粥 糊 饭团 粽 粽子 麦片 面条 米粉 河粉 粉丝 年糕 通心粉 千层面 拉面 乌冬 炒面 盖饭 便当 米线 凉皮 馕 玉米饼 寿司卷 太卷 细卷 加州卷 手卷 饵块 炒饼 疙瘩 馄饨面 意大利面 烩饭 米"},
            {"BAKED", "饼 包 三明治 糕 曲奇 堡 派 饺 饺子 吐司 挞 热狗 酥 卷 披萨 比萨 馒头 松饼 麦芬 玛芬 塔可 馅饼 面包 司康 泡芙 包子 馄饨 春卷 烧麦 饼干 蛋糕 华夫 可颂 贝果 甜甜圈 布朗尼 法棍 锅贴 煎饺 蛋挞 汉堡 卷饼 月饼 烧饼 油条 麻花 蛋卷 班戟 可丽饼 马卡龙 泡饼 饽饽 窝头 花卷 生煎"},
            {"SWEET", "糖 冰淇淋 淇淋 甜筒 筒 果冻 冻 冰棍 布丁 巧克力 慕斯 棒冰 冰棒 圣代 团子 棉花糖 蜜饯 冰 奶冻 冰激凌 甜点 羊羹 大福 麻薯 糖葫芦 软糖 糖果 棒棒糖 太妃 奶糖 雪糕 刨冰 甜品 双皮奶 糖块 蜜 果脯 拔丝 汤圆 元宵 糍粑 芭菲 提拉米苏 奶昔冰"},
            {"SEAFOOD", "鱼 虾 蟹 贝 刺身 鱿 鱿鱼 鳕 鲑 三文鱼 鳗 螺 海胆 海参 章鱼 龙虾 蛤 蚝 牡蛎 鲈 鲶 河豚 墨鱼 乌贼 鱼子 鳉 鱼片 鱼排 海鲜 鱼干 鱼丸 蚌 扇贝 贻贝 鲍 水母 海蜇 鲷 鲤 金枪 吞拿 鳟 鲟 鲨 藤壶 虾尾 蟹钳 蟹肉 鱼烧 鱼子酱 鲱 鳞"},
            {"MEAT", "肉 排 肠 鸡 鸭 鹅 牛 羊 猪 培根 火腿 腿 翅 骨 烤串 丸 肝 腩 蹄 扒 兔 鹿 香肠 牛排 羊排 排骨 肋排 肉丁 肉块 肉片 肉串 肉饼 烤肉 里脊 五花 腊 卤味 鸡块 鸡米花 肉干 肉脯 心 舌 肚 腰 胗 蛙 蛇 虫 蝎 脑 熏 烧鸟 鸡柳 叉烧 卤 腌肉 肉丸 肉松 鸭脖 鹌鹑 鸽"},
            {"PRODUCE", "沙拉 果 薯 豆腐 椒 菜 泥 豆 瓜 菇 萝卜 莓 葡萄 柠檬 橙 桃 梨 蕉 番茄 玉米 茄 笋 藕 花生 坚果 栗 枣 泡菜 葱 蒜 姜 莱姆 蘑菇 土豆 马铃薯 苹果 拼盘 薯条 薯片 榴莲 椰 芒 橘 柚 李 杏 仁 籽 根 茎 叶 花 蕨 藻 海带 紫菜 菌 芽 苗 韭 芹 菠 笋干 蔬 素 杂拌 腐竹 凉拌 橄榄 西瓜 南瓜 甜椒 辣椒 茄子 莲 蓟 棒"},
            {"SEASONING", "酱 蛋 沙司 奶酪 芝士 面团 粉 油 浆 糖浆 明胶 胶 醋 盐 奶油 黄油 酵母 面粉 淀粉 调料 酱油 果酱 蘸酱 蛋黄酱 番茄酱 料 酪 起司 香料 碎 末 馅 馅料 汁料 高汤 汤底 底料 卤水 糖霜 奶霜 酥油 猪油 煎蛋 炒蛋 蒸蛋 面糊 乳酪"}
    };
    /** A stew is a stew whatever goes into it: 土豆炖牛肉 ends in beef, and is still a stew. */
    private static final String[] CHINESE_SOUP_ANYWHERE = {"炖", "煲", "汤"};

    /** The shelf a Chinese name points at, or null if it has none of the words. */
    static FoodCategory byChineseName(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        FoodCategory best = null;
        int bestEnd = -1, bestLength = 0;
        for (String[] row : CHINESE) {
            for (String word : row[1].split(" ")) {
                int at = name.lastIndexOf(word);
                if (at < 0) {
                    continue;
                }
                int end = at + word.length();
                if (end > bestEnd || (end == bestEnd && word.length() > bestLength)) {
                    best = valueOf(row[0]);
                    bestEnd = end;
                    bestLength = word.length();
                }
            }
        }
        if (best == MEAT || best == SEAFOOD || best == PRODUCE) {
            for (String word : CHINESE_SOUP_ANYWHERE) {
                if (name.contains(word)) {
                    return SOUP;
                }
            }
        }
        return best;
    }

    /**
     * True if the food says of itself that it is raw: "Raw Ground Beef", 生碎牛肉, {@code mod:raw_patty}. The name alone
     * proves little (生煎包 and 生日蛋糕 are dishes), so this is only asked of things that can be cooked.
     */
    static boolean looksRaw(String name, String id) {
        if (name != null && (name.startsWith("\u751f") || java.util.Arrays.asList(name.toLowerCase(Locale.ROOT).split("[^a-z]+")).contains("raw"))) {
            return true;
        }
        String path = id == null ? "" : id.substring(id.indexOf(':') + 1);
        java.util.List<String> words = java.util.Arrays.asList(path.split("[_/]"));
        return words.contains("raw") || words.contains("uncooked");
    }

    /** As {@link #classify(String, String, boolean, boolean, boolean, Map)}, by the id alone. */
    static FoodCategory classify(String id, boolean isMeat, boolean isFish, Map<String, FoodCategory> overrides) {
        return classify(id, null, isMeat, isFish, false, overrides);
    }

    /**
     * @param id        the item's id, like {@code minecraft:cooked_beef}
     * @param name      the name the player sees; a Chinese one is the best clue there is
     * @param isDrink   the game plays the drinking animation for it
     * @param isMeat    the game's own "meat" flag on the food (what wolves like)
     * @param isFish    the item is in the {@code minecraft:fishes} tag
     * @param overrides ids that are sorted by hand, from the data files; they win over everything else
     */
    static FoodCategory classify(String id, String name, boolean isMeat, boolean isFish, boolean isDrink, Map<String, FoodCategory> overrides) {
        FoodCategory forced = overrides.get(id);
        if (forced != null) {
            return forced;
        }
        FoodCategory named = byChineseName(name);
        if (named != null) {
            return named;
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
        return isDrink ? DRINK : OTHER;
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
