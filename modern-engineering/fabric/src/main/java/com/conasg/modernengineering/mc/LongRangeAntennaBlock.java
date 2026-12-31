package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Realistic 3-block tall modern Long-Range Mast Antenna (unlimited dimension-wide range,
 * terrain horizon-aware). Automatically builds its BASE, MID, and TOP sections when placed
 * and cleans up all three when any section is broken. Connect Data/Combined cable to the BASE.
 */
public final class LongRangeAntennaBlock extends Block {

    public enum MastPart implements StringRepresentable {
        BASE("base"),
        MID("mid"),
        TOP("top");

        private final String name;

        MastPart(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<MastPart> PART = EnumProperty.create("part", MastPart.class);

    private static final VoxelShape SHAPE_BASE = Block.box(3.5, 0.0, 3.5, 12.5, 16.0, 12.5);
    private static final VoxelShape SHAPE_MID = Block.box(5.5, 0.0, 5.5, 10.5, 16.0, 10.5);
    private static final VoxelShape SHAPE_TOP = Block.box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0);

    public LongRangeAntennaBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, MastPart.BASE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(PART)) {
            case BASE -> SHAPE_BASE;
            case MID -> SHAPE_MID;
            case TOP -> SHAPE_TOP;
        };
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() + 2 >= level.getMaxY()) {
            return null;
        }
        if (!level.getBlockState(pos.above(1)).canBeReplaced(context)
                || !level.getBlockState(pos.above(2)).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(PART, MastPart.BASE);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide() && state.getValue(PART) == MastPart.BASE) {
            level.setBlock(pos.above(1), defaultBlockState().setValue(PART, MastPart.MID), 3);
            level.setBlock(pos.above(2), defaultBlockState().setValue(PART, MastPart.TOP), 3);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) {
            BlockPos base = basePosOf(pos, state);
            PartDrops.dropForOtherPart(level, base, pos, state, player);
            removeOtherParts(level, base, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    public static BlockPos basePosOf(BlockPos pos, BlockState state) {
        return switch (state.getValue(PART)) {
            case BASE -> pos;
            case MID -> pos.below(1);
            case TOP -> pos.below(2);
        };
    }

    public static BlockPos tipPosFromBase(BlockPos basePos) {
        return basePos.above(2);
    }

    private static void removeOtherParts(Level level, BlockPos base, BlockPos brokenPos) {
        BlockPos[] parts = {base, base.above(1), base.above(2)};
        for (BlockPos p : parts) {
            if (!p.equals(brokenPos) && level.getBlockState(p).getBlock() instanceof LongRangeAntennaBlock) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 35);
            }
        }
    }

    /** Coaxial feed point at the armored junction box on the BASE of the mast. */
    public static Vec3d coaxFeedPoint(BlockPos pos, double cableRadius) {
        return new Vec3d(pos.getX() + 0.5, pos.getY() + (4.0 / 16.0) + cableRadius, pos.getZ() + 0.5);
    }
}
