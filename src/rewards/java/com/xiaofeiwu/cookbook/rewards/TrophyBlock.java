package com.xiaofeiwu.cookbook.rewards;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A keepsake from the book. One kind stands (the glass cover with a food under it) and faces whoever sets it down; the
 * other kind hangs (the certificate, the frame of dishes): it lies flat against the back of its space and looks out of
 * the wall it was put on. Touched, it says what it was given for.
 */
final class TrophyBlock extends HorizontalDirectionalBlock implements EntityBlock {

    private final boolean hangs;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    /** @param hangs true for the flat kind on a wall, false for the standing kind */
    TrophyBlock(Properties properties, boolean hangs) {
        super(properties);
        this.hangs = hangs;
        VoxelShape stands = Block.box(3, 0, 3, 13, 14, 13);
        shapes.put(Direction.NORTH, hangs ? Block.box(0.5, 0.5, 14.5, 15.5, 15.5, 16) : stands);
        shapes.put(Direction.SOUTH, hangs ? Block.box(0.5, 0.5, 0, 15.5, 15.5, 1.5) : stands);
        shapes.put(Direction.WEST, hangs ? Block.box(14.5, 0.5, 0.5, 16, 15.5, 15.5) : stands);
        shapes.put(Direction.EAST, hangs ? Block.box(0, 0.5, 0.5, 1.5, 15.5, 15.5) : stands);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    boolean hangs() {
        return hangs;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // on the side of a block it looks out of that side; anywhere else, at the player
        Direction face = context.getClickedFace();
        return defaultBlockState().setValue(FACING, hangs && face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TrophyBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof TrophyBlockEntity trophy && !trophy.title().isEmpty()) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("reward.cookbook.inscription",
                        Component.literal(trophy.title()).withStyle(ChatFormatting.GOLD), trophy.line(), trophy.owner(), trophy.date()), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> lines, TooltipFlag flag) {
        CompoundTag tag = BlockItem.getBlockEntityData(stack);
        if (tag != null && !tag.getString(TrophyBlockEntity.TITLE).isEmpty()) {
            lines.add(Component.literal(tag.getString(TrophyBlockEntity.TITLE)).withStyle(ChatFormatting.GOLD));
            if (!tag.getString(TrophyBlockEntity.LINE).isEmpty()) {
                lines.add(Component.literal(tag.getString(TrophyBlockEntity.LINE)).withStyle(ChatFormatting.WHITE));
            }
            lines.add(Component.translatable("reward.cookbook.owner", tag.getString(TrophyBlockEntity.OWNER), tag.getString(TrophyBlockEntity.DATE)).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("reward.cookbook.blank").withStyle(ChatFormatting.GRAY));
        }
    }
}
