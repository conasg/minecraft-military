package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.ModernEngineeringTools;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.wiring.WiredDirectionalEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Where a drone stands, fills its tank and comes back to. Cable it to a Drone Terminal. */
public class LandingPadBlock extends WiredDirectionalEntityBlock implements CablePortProvider {

    static final double TALL = 3.0 / 16;
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 3, 16);

    public LandingPadBlock(Properties properties) {
        super(properties);
    }

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        List<CablePort> ports = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            ports.add(new CablePort(new Vec3d(0.5 + side.getStepX() * 0.5, 0.09, 0.5 + side.getStepZ() * 0.5), side, null));
        }
        return ports;
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == Direction.UP;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LandingPadBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.LANDING_PAD_BE,
                (l, pos, s, pad) -> pad.tick((ServerLevel) l));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (stack.is(ModernEngineeringRegistries.JERRYCAN)) {
            if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof LandingPadBlockEntity pad) {
                pad.pour(server, player, stack);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof LandingPadBlockEntity pad) {
            pad.tell(player);
        }
        return InteractionResult.SUCCESS;
    }
}
