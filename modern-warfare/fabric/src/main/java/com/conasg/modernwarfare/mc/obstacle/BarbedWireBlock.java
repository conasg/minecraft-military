package com.conasg.modernwarfare.mc.obstacle;

import com.conasg.modernwarfare.core.obstacle.BarbedWire;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A coil of barbed wire. It holds people and creatures up and cuts them as they struggle. A vehicle rolls it flat, after
 * which people can walk over it, but tyres burst on it either way.
 */
public final class BarbedWireBlock extends Block {

    /** Which way the coil runs. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty FLAT = BooleanProperty.create("flat");

    private static final ResourceKey<DamageType> CUTS = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("barbed_wire"));
    private static final VoxelShape COIL = box(1, 0, 1, 15, 13, 15);
    private static final VoxelShape ROLLED = box(0, 0, 0, 16, 2, 16);
    /** Share of the work that shears do in a tick. */
    private static final float SHEARS = 1 / 8f;
    private static final double ON_THE_GROUND = 0.3;

    public BarbedWireBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(FLAT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, FLAT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getAxis());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        return quarter ? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FLAT) ? ROLLED : COIL;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbour, random);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return player.getMainHandItem().is(Items.SHEARS) ? SHEARS : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise) {
        if (!(entity instanceof LivingEntity)) {
            return;
        }
        if (state.getValue(FLAT)) {
            if (entity.getY() - pos.getY() < ON_THE_GROUND) {
                entity.makeStuckInBlock(state, new Vec3(BarbedWire.KEEPS_FLAT, 1, BarbedWire.KEEPS_FLAT));
            }
            return;
        }
        entity.makeStuckInBlock(state, new Vec3(BarbedWire.KEEPS, BarbedWire.KEEPS_UP, BarbedWire.KEEPS));
        if (level instanceof ServerLevel server) {
            Vec3 moved = entity.isClientAuthoritative() ? entity.getKnownMovement() : entity.oldPosition().subtract(entity.position());
            if (moved.horizontalDistance() > BarbedWire.STILL) {
                entity.hurtServer(server, new DamageSource(server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(CUTS)),
                        BarbedWire.SCRATCH);
            }
        }
    }

    /** Something heavy goes over it. */
    public static void rollFlat(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.getValue(FLAT)) {
            level.setBlock(pos, state.setValue(FLAT, true), UPDATE_CLIENTS);
            level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.8f, 0.7f);
        }
    }
}
