package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * An air-raid siren (the Iron Dome alert): wire it to the radar network and it wails — loud,
 * far-carrying — for as long as any wired radar holds a hostile track. Right-click arms/disarms
 * it (EMCON discipline: sometimes you don't want to tell the enemy you've seen them).
 * {@code LIT} mirrors "currently wailing" for the visual.
 */
public class SirenBlock extends WiredEntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    /** Foot and control box, then the speaker stack, which stands taller than the block. */
    private static final VoxelShape SHAPE = Shapes.or(box(4, 0, 4, 12, 6, 12), box(2, 6, 2, 14, 23, 14));

    public SirenBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SirenBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(
                level, type, ModernWarfareRegistries.SIREN_BE, SirenBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SirenBlockEntity siren) {
            boolean armed = siren.toggleArmed();
            player.sendOverlayMessage(Component.translatable(armed
                    ? "message.modern_warfare.siren.armed" : "message.modern_warfare.siren.disarmed"));
        }
        return InteractionResult.SUCCESS;
    }
}
