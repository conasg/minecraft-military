package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * A generator: burns fuel and supplies Team Reborn Energy across Power &amp; Combined cables while reporting live
 * Power &amp; Data telemetry to monitors. What it burns is up to its {@link GeneratorBlockEntity}.
 */
public final class GeneratorBlock extends Block implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        return CablePortProvider.dualMachinePorts(state.getValue(FACING));
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
    }

    private final Supplier<BlockEntityType<? extends GeneratorBlockEntity>> type;
    private final BiFunction<BlockPos, BlockState, GeneratorBlockEntity> factory;
    /** Where smoke comes out, for one facing north, or null. */
    @Nullable
    private final Vec3 exhaust;

    public GeneratorBlock(Properties properties, Supplier<BlockEntityType<? extends GeneratorBlockEntity>> type,
                          BiFunction<BlockPos, BlockState, GeneratorBlockEntity> factory, @Nullable Vec3 exhaust) {
        super(properties);
        this.type = type;
        this.factory = factory;
        this.exhaust = exhaust;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return factory.apply(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> asked) {
        if (level.isClientSide() || asked != type.get()) {
            return null;
        }
        return (lvl, p, st, be) -> GeneratorBlockEntity.serverTick(lvl, p, st, (GeneratorBlockEntity) be);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (level.getBlockEntity(pos) instanceof GeneratorBlockEntity gen && gen.isFuel(stack)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(gen.load(player, stack));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (exhaust == null || !state.getValue(LIT)) {
            return;
        }
        Vec3 turned = exhaust.subtract(0.5, 0, 0.5).yRot((float) Math.toRadians(180 - state.getValue(FACING).toYRot()));
        for (int i = 0; i < 2; i++) {
            level.addParticle(i == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, pos.getX() + 0.5 + turned.x,
                    pos.getY() + turned.y, pos.getZ() + 0.5 + turned.z, 0, 0.05 + random.nextDouble() * 0.03, 0);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GeneratorBlockEntity gen) {
            if (player.isShiftKeyDown()) {
                Component stateText = Component.translatable(gen.isEmpDisabled()
                        ? "status.modern_engineering.generator.emp"
                        : (!gen.isEnabled() ? "status.modern_engineering.generator.off"
                        : (gen.isBurning() ? "status.modern_engineering.generator.burning" : "status.modern_engineering.generator.idle")));
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.generator.status", getName(),
                        stateText, gen.energyStored(), gen.burnTicksLeft() / 20));
            } else if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.openMenu(gen);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
