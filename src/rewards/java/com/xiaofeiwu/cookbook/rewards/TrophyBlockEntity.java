package com.xiaofeiwu.cookbook.rewards;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * What makes a keepsake this player's own: the goal it was given for, a line about it, whose it is, the day, and the
 * foods it shows (the one under the glass, or the dishes in the frame). It stays with the block when that is picked up
 * again, and the client is told, since it draws the foods and the writing.
 */
final class TrophyBlockEntity extends BlockEntity {

    static final String TITLE = "Title", LINE = "Line", OWNER = "Owner", DATE = "Date", ITEMS = "Items";

    private String title = "", line = "", owner = "", date = "";
    private List<String> items = List.of();

    TrophyBlockEntity(BlockPos pos, BlockState state) {
        super(Rewards.TROPHY_ENTITY.get(), pos, state);
    }

    String title() {
        return title;
    }

    String line() {
        return line;
    }

    String owner() {
        return owner;
    }

    String date() {
        return date;
    }

    /** Item ids. */
    List<String> items() {
        return items;
    }

    static List<String> items(CompoundTag tag) {
        List<String> out = new ArrayList<>();
        for (Tag item : tag.getList(ITEMS, Tag.TAG_STRING)) {
            out.add(item.getAsString());
        }
        return out;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        title = tag.getString(TITLE);
        line = tag.getString(LINE);
        owner = tag.getString(OWNER);
        date = tag.getString(DATE);
        items = items(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!title.isEmpty()) {
            tag.putString(TITLE, title);
            tag.putString(LINE, line);
            tag.putString(OWNER, owner);
            tag.putString(DATE, date);
        }
        if (!items.isEmpty()) {
            ListTag list = new ListTag();
            items.forEach(id -> list.add(net.minecraft.nbt.StringTag.valueOf(id)));
            tag.put(ITEMS, list);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** The pennant is larger than its block, and its words must not vanish when only the block is out of sight. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1.5);
    }
}
