package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Phalanx / C-RAM Close-In Weapon System (CIWS) 20mm rotary Gatling turret. Right-click with a
 * 20mm CIWS Ammo Drum ({@code modern_warfare:ciws_ammo}) to load rounds into the internal magazine.
 */
public class CiwsBlock extends WiredEntityBlock {

    private static final VoxelShape SHAPE = Shapes.or(
            box(1, 0, 1, 15, 5, 15),
            box(3, 5, 3, 13, 16, 13));

    public CiwsBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CiwsBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!stack.is(ModernWarfareRegistries.CIWS_AMMO_ITEM)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (!(level.getBlockEntity(pos) instanceof CiwsBlockEntity ciws)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            int added = ciws.loadDrum(player.getAbilities().instabuild
                    ? CiwsBlockEntity.MAX_AMMO : CiwsBlockEntity.DRUM_ROUNDS);
            if (added > 0) {
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                level.playSound(null, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 1.35f);
                player.sendOverlayMessage(Component.literal(
                        "CIWS 20mm loaded: " + ciws.ammoRounds() + "/" + CiwsBlockEntity.MAX_AMMO + " rds"));
            } else {
                player.sendOverlayMessage(Component.literal(
                        "CIWS 20mm magazine full (" + ciws.ammoRounds() + "/" + CiwsBlockEntity.MAX_AMMO + " rds)"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CiwsBlockEntity ciws) {
            player.sendOverlayMessage(Component.literal(
                    "CIWS 20mm ammo: " + ciws.ammoRounds() + "/" + CiwsBlockEntity.MAX_AMMO + " rds"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.CIWS_BE,
                CiwsBlockEntity::serverTick);
    }
}
