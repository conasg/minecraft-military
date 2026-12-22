package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A drab camera with its own battery and radio, strapped to a tree, fence or pylon far from any cable. */
public class FieldCameraBlock extends SecurityCameraBlock {

    public FieldCameraBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FieldCameraBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.FIELD_CAMERA_BE,
                SecurityCameraBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                            ItemStack stack) {
        Double held = stack.get(ModernWarfareRegistries.FIELD_BATTERY_CHARGE);
        if (held != null && !level.isClientSide() && level.getBlockEntity(pos) instanceof FieldCameraBlockEntity camera) {
            camera.setCharge(held);
        }
        super.setPlacedBy(level, pos, state, placer, stack);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        ItemStack drop = new ItemStack(this);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof FieldCameraBlockEntity camera) {
            drop.set(ModernWarfareRegistries.FIELD_BATTERY_CHARGE, camera.charge());
        }
        return List.of(drop);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (!held.is(ModernEngineeringRegistries.SOLAR_PANEL_ITEM)) {
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        }
        if (level.getBlockEntity(pos) instanceof FieldCameraBlockEntity camera && !level.isClientSide()) {
            boolean fitted = camera.fitSolar();
            if (fitted) {
                held.consume(1, player);
            }
            player.sendOverlayMessage(Component.translatable(!fitted
                    ? "message.modern_warfare.camera.solar_already_installed"
                    : camera.sunlight() > 0 ? "message.modern_warfare.camera.solar_installed"
                    : "message.modern_warfare.camera.solar_no_sun"));
        }
        return InteractionResult.SUCCESS;
    }
}
