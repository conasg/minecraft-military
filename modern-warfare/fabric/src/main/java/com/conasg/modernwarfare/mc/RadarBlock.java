package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.radar.RadarSpec;
import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public class RadarBlock extends WiredEntityBlock {

    private final RadarSpec spec;
    private final Supplier<BlockEntityType<RadarBlockEntity>> beType;

    public RadarBlock(Properties properties, RadarSpec spec, Supplier<BlockEntityType<RadarBlockEntity>> beType) {
        super(properties);
        this.spec = spec;
        this.beType = beType;
    }

    public RadarSpec spec() {
        return spec;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RadarBlockEntity(beType.get(), pos, state);
    }

    @Override
    protected InteractionResult useItemOn(
            net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (stack.getItem() instanceof TransponderItem
                && level.getBlockEntity(pos) instanceof RadarBlockEntity radar) {
            return TransponderItem.program(stack, player, level,
                    net.minecraft.network.chat.Component.translatable("control.modern_warfare.radar"), radar::setIffCode);
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, beType.get(), RadarBlockEntity::serverTick);
    }
}
