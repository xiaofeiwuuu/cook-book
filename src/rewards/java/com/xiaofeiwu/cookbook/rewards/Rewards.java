package com.xiaofeiwu.cookbook.rewards;

import com.xiaofeiwu.cookbook.RewardPlan;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BannerPatternItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The things the book gives for its goals, as the game knows them: the cups, the certificate, the pennant
 * and the glass cover (blocks), the banner patterns with the items that teach them to a loom, and a tab that shows them all. Both the client and the
 * server need these, which is why they are a mod of their own: the book stays on the client alone.
 */
final class Rewards {

    static final List<String> BLOCK_NAMES = List.of("certificate", "cup_copper", "cup_silver", "cup_gold", "cup_chef", "pennant", "cloche");

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RewardsMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RewardsMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RewardsMod.MODID);
    private static final DeferredRegister<BannerPattern> PATTERNS = DeferredRegister.create(Registries.BANNER_PATTERN, RewardsMod.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RewardsMod.MODID);

    private static final Map<String, RegistryObject<Block>> BLOCK = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<Item>> ITEM = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<BannerPattern>> PATTERN = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<Item>> PATTERN_ITEM = new LinkedHashMap<>();

    static {
        for (String name : BLOCK_NAMES) {
            boolean hangs = name.equals("certificate") || name.equals("pennant"), glass = name.equals("cloche");
            RegistryObject<Block> block = BLOCKS.register(name, () -> {
                BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().mapColor(hangs ? MapColor.WOOD : MapColor.GOLD).strength(0.6F)
                        .noOcclusion().sound(hangs ? SoundType.WOOL : glass ? SoundType.GLASS : SoundType.METAL);
                return new TrophyBlock(hangs ? properties.noCollission() : properties, hangs);      // what hangs on a wall is not in the way
            });
            BLOCK.put(name, block);
            Rarity rarity = name.equals("cup_chef") ? Rarity.EPIC : name.equals("cup_gold") || glass ? Rarity.RARE : hangs ? Rarity.COMMON : Rarity.UNCOMMON;
            ITEM.put(name, ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties().rarity(rarity))));
        }
        for (String name : RewardPlan.BANNERS) {
            // the short name is what a banner stores for each of its layers
            PATTERN.put(name, PATTERNS.register(name, () -> new BannerPattern("cbk_" + name)));
            TagKey<BannerPattern> teaches = TagKey.create(Registries.BANNER_PATTERN, new ResourceLocation(RewardsMod.MODID, "pattern_item/" + name));
            PATTERN_ITEM.put(name, ITEMS.register(name + "_banner_pattern", () -> new BannerPatternItem(teaches, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))));
        }
    }

    @SuppressWarnings("ConstantConditions")
    static final RegistryObject<BlockEntityType<TrophyBlockEntity>> TROPHY_ENTITY = ENTITIES.register("trophy",
            () -> BlockEntityType.Builder.of(TrophyBlockEntity::new, BLOCK.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));

    static {
        TABS.register("rewards", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.cookbook_rewards"))
                .icon(() -> new ItemStack(ITEM.get("cup_gold").get()))
                .displayItems((parameters, output) -> {
                    ITEM.values().forEach(item -> output.accept(item.get()));
                    RewardPlan.BANNERS.forEach(name -> output.accept(banner(name)));
                    PATTERN_ITEM.values().forEach(item -> output.accept(item.get()));
                }).build());
    }

    private Rewards() {
    }

    static Block block(String name) {
        return BLOCK.get(name).get();
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        PATTERNS.register(bus);
        TABS.register(bus);
    }

    /** What is written on a keepsake and shown in it. {@code items} are item ids. */
    record Inscription(String title, String line, String owner, String date, List<String> items) {
        static final Inscription NONE = new Inscription("", "", "", "", List.of());
    }

    /** A keepsake block as an item, with what is written on it. */
    static ItemStack keepsake(String block, Inscription text) {
        ItemStack stack = new ItemStack(ITEM.get(block).get());
        if (!text.title().isEmpty() || !text.items().isEmpty()) {
            CompoundTag tag = new CompoundTag();
            tag.putString(TrophyBlockEntity.TITLE, text.title());
            tag.putString(TrophyBlockEntity.LINE, text.line());
            tag.putString(TrophyBlockEntity.OWNER, text.owner());
            tag.putString(TrophyBlockEntity.DATE, text.date());
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            text.items().forEach(id -> list.add(net.minecraft.nbt.StringTag.valueOf(id)));
            tag.put(TrophyBlockEntity.ITEMS, list);
            BlockItem.setBlockEntityData(stack, TROPHY_ENTITY.get(), tag);
        }
        return stack;
    }

    /** The item with this id if it is a food, or null: a keepsake shows foods and nothing else. */
    static Item food(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
        return item != null && edible(item) ? item : null;
    }

    // each banner: its cloth, what lies under the emblem, and the colour of the emblem
    private record Flag(Item cloth, List<Map.Entry<net.minecraft.resources.ResourceKey<BannerPattern>, DyeColor>> under, DyeColor emblem) {
    }

    private static Flag flag(String name) {
        switch (name) {
            case "cutlery":
                return new Flag(Items.RED_BANNER, List.of(Map.entry(BannerPatterns.GRADIENT_UP, DyeColor.BROWN), Map.entry(BannerPatterns.BORDER, DyeColor.YELLOW)), DyeColor.WHITE);
            case "bowl":
                return new Flag(Items.BLUE_BANNER, List.of(Map.entry(BannerPatterns.GRADIENT, DyeColor.LIGHT_BLUE), Map.entry(BannerPatterns.STRIPE_BOTTOM, DyeColor.WHITE)), DyeColor.WHITE);
            case "toque":
                return new Flag(Items.BLACK_BANNER, List.of(Map.entry(BannerPatterns.GRADIENT_UP, DyeColor.GRAY), Map.entry(BannerPatterns.BORDER, DyeColor.ORANGE)), DyeColor.WHITE);
            default:
                return new Flag(Items.PURPLE_BANNER, List.of(Map.entry(BannerPatterns.GRADIENT_UP, DyeColor.MAGENTA), Map.entry(BannerPatterns.CIRCLE_MIDDLE, DyeColor.YELLOW)), DyeColor.YELLOW);
        }
    }

    /** The finished banner with this emblem on it. */
    static ItemStack banner(String name) {
        Flag flag = flag(name);
        BannerPattern.Builder layers = new BannerPattern.Builder();
        flag.under().forEach(layer -> layers.addPattern(layer.getKey(), layer.getValue()));
        Holder<BannerPattern> emblem = PATTERN.get(name).getHolder().orElseThrow();
        layers.addPattern(emblem, flag.emblem());
        ItemStack stack = new ItemStack(flag.cloth());
        CompoundTag tag = new CompoundTag();
        tag.put("Patterns", layers.toListTag());
        BlockItem.setBlockEntityData(stack, BlockEntityType.BANNER, tag);
        stack.setHoverName(Component.translatable("reward.cookbook.banner." + name).withStyle(style -> style.withItalic(false)));
        return stack;
    }

    static ItemStack patternItem(String name) {
        return new ItemStack(PATTERN_ITEM.get(name).get());
    }

    /** The things to hand out for a reward. A banner comes with the pattern that lets a loom make more of it. */
    static List<ItemStack> stacks(RewardPlan.Reward reward, Inscription text) {
        return reward.kind() == RewardPlan.Kind.BANNER ? List.of(banner(reward.what()), patternItem(reward.what())) : List.of(keepsake(reward.what(), text));
    }

    /** The thing itself with nothing written on it: what the book shows for a reward. */
    static ItemStack icon(RewardPlan.Reward reward) {
        return stacks(reward, Inscription.NONE).get(0);
    }

    /** True if the item is edible: the server counts these to see whether a trophy is earned. */
    static boolean edible(Item item) {
        return item.isEdible() || item == Items.CAKE;
    }

    static Iterable<Item> items() {
        return BuiltInRegistries.ITEM;
    }
}
