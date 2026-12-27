package com.xiaofeiwu.cookbook.rewards;

import com.xiaofeiwu.cookbook.RewardPlan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * How a reward gets from the book into the player's hands. The book knows which goals are reached (the server does not
 * know which foods the book lists), so the client asks for a reward by its id and the server hands it out: once for
 * each player and world, which it remembers in the player's own data, and only after checking what it can check.
 */
@Mod.EventBusSubscriber(modid = RewardsMod.MODID)
final class RewardNet {

    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(RewardsMod.MODID, "rewards"),
            () -> VERSION, NetworkRegistry.acceptMissingOr(VERSION), VERSION::equals);     // a client that has the rewards may join a server that has not
    private static final String KEY = "cookbook_rewards";
    private static final int MAX_TITLE = 80;

    /** Client: what the server says this player has collected already. Replaced as a whole, never changed. */
    private static volatile Set<String> collected = Set.of();

    private RewardNet() {
    }

    /**
     * Client asks for a reward. {@code title} and {@code line} are what to write on it, in the client's language;
     * {@code items} are the foods it shows: the one that reached the goal, or the dishes of the collection.
     */
    record Claim(String id, String title, String line, List<String> items) {
        static void write(Claim m, FriendlyByteBuf buf) {
            buf.writeUtf(m.id, 200);
            buf.writeUtf(m.title, MAX_TITLE);
            buf.writeUtf(m.line, MAX_TITLE);
            buf.writeCollection(m.items, (b, s) -> b.writeUtf(s, 200));
        }

        static Claim read(FriendlyByteBuf buf) {
            return new Claim(buf.readUtf(200), buf.readUtf(MAX_TITLE), buf.readUtf(MAX_TITLE), buf.readList(b -> b.readUtf(200)));
        }
    }

    /** Server tells which rewards the player has collected. */
    record Collected(List<String> ids) {
        static void write(Collected m, FriendlyByteBuf buf) {
            buf.writeCollection(m.ids, (b, s) -> b.writeUtf(s, 200));
        }

        static Collected read(FriendlyByteBuf buf) {
            return new Collected(buf.readList(b -> b.readUtf(200)));
        }
    }

    static void register() {
        CHANNEL.registerMessage(0, Claim.class, Claim::write, Claim::read, RewardNet::onClaim);
        CHANNEL.registerMessage(1, Collected.class, Collected::write, Collected::read, RewardNet::onCollected);
    }

    // ------------------------------------------------------------------ client

    /** Client: true if the server at the other end hands out rewards too. */
    static boolean present(net.minecraft.network.Connection connection) {
        return CHANNEL.isRemotePresent(connection);
    }

    static Set<String> collected() {
        return collected;
    }

    private static String cut(String text) {
        return text.length() > MAX_TITLE ? text.substring(0, MAX_TITLE) : text;
    }

    static void claim(String id, String title, String line, List<String> items) {
        CHANNEL.sendToServer(new Claim(id, cut(title), cut(line), items.size() > 1 ? items.subList(0, 1) : items));
    }

    private static void onCollected(Collected message, Supplier<NetworkEvent.Context> context) {
        collected = Set.copyOf(message.ids);
        context.get().setPacketHandled(true);
    }

    // ------------------------------------------------------------------ server

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            tell(player);
        }
    }

    private static void tell(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Collected(new ArrayList<>(given(player))));
    }

    /** The part of a player's data that Forge carries over a death. */
    private static CompoundTag kept(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) {
            data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        }
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static Set<String> given(ServerPlayer player) {
        Set<String> out = new LinkedHashSet<>();
        for (Tag tag : kept(player).getList(KEY, Tag.TAG_STRING)) {
            out.add(tag.getAsString());
        }
        return out;
    }

    private static int eaten(ServerPlayer player) {
        int n = 0;
        for (Item item : Rewards.items()) {
            if (Rewards.edible(item) && player.getStats().getValue(Stats.ITEM_USED.get(item)) > 0) {
                n++;
            }
        }
        // a cake is eaten as a block
        return n + (player.getStats().getValue(Stats.CUSTOM.get(Stats.EAT_CAKE_SLICE)) > 0 ? 1 : 0);
    }

    private static void onClaim(Claim message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();
            RewardPlan.Reward reward = RewardPlan.parse(message.id);
            if (player == null || reward == null) {
                return;
            }
            Set<String> given = given(player);
            if (!given.contains(reward.id()) && eaten(player) >= RewardPlan.needsEaten(reward)) {
                given.add(reward.id());
                ListTag list = new ListTag();
                given.forEach(id -> list.add(StringTag.valueOf(id)));
                kept(player).put(KEY, list);
                // under the glass stands one food, and one that this player has eaten
                List<String> foods = new ArrayList<>();
                for (String id : message.items) {
                    Item food = Rewards.food(id);
                    if (food != null && foods.isEmpty() && reward.kind() == RewardPlan.Kind.CLOCHE
                            && (food == net.minecraft.world.item.Items.CAKE || player.getStats().getValue(Stats.ITEM_USED.get(food)) > 0)) {
                        foods.add(id);
                    }
                }
                Rewards.Inscription text = new Rewards.Inscription(message.title.strip(), message.line.strip(), player.getGameProfile().getName(),
                        LocalDate.now().toString(), foods);
                for (ItemStack stack : Rewards.stacks(reward, text)) {
                    if (!player.getInventory().add(stack)) {
                        ItemEntity dropped = player.drop(stack, false);     // no room: it lies at the player's feet
                        if (dropped != null) {
                            dropped.setNoPickUpDelay();
                        }
                    }
                }
                player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
            }
            tell(player);
        });
        context.get().setPacketHandled(true);
    }
}
