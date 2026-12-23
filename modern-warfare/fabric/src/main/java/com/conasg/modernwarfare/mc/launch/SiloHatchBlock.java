package com.conasg.modernwarfare.mc.launch;

import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * An armoured lid for a launch tube, on the tube itself or at the top of its shaft. It is a trapdoor, so it
 * also works by hand and by redstone; the lid is drawn by its block entity's renderer so that it swings.
 */
public class SiloHatchBlock extends TrapDoorBlock implements EntityBlock {

    private static final BlockSetType TYPE = new BlockSetType("silo_hatch", true, false, false,
            BlockSetType.PressurePlateSensitivity.MOBS, SoundType.METAL,
            SoundEvents.IRON_DOOR_CLOSE, SoundEvents.IRON_DOOR_OPEN,
            SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.IRON_TRAPDOOR_OPEN,
            SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
            SoundEvents.STONE_BUTTON_CLICK_OFF, SoundEvents.STONE_BUTTON_CLICK_ON);

    /** A hatch at the top of its block swings up out of it, leaving only the hinge edge behind. */
    private static final Map<Direction, VoxelShape> RAISED_HINGE = Shapes.rotateHorizontal(box(0, 13, 14.5, 16, 16, 16));

    public SiloHatchBlock(Properties properties) {
        super(TYPE, properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) && state.getValue(HALF) == Half.TOP
                ? RAISED_HINGE.get(state.getValue(FACING)) : super.getShape(state, level, pos, context);
    }

    @Override
    protected void playSound(@Nullable Player player, Level level, BlockPos pos, boolean open) {
        playMotor(level, player, pos, open);
    }

    /** The latch and the ram. {@code except} has already heard it. */
    static void playMotor(Level level, @Nullable Player except, BlockPos pos, boolean open) {
        level.playSound(except, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                SoundSource.BLOCKS, 1.2f, 0.6f);
        level.playSound(except, pos, open ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                SoundSource.BLOCKS, 0.7f, 0.55f);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SiloHatchBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide()
                ? BlockEntityTickers.create(type, ModernWarfareRegistries.SILO_HATCH_BE, SiloHatchBlockEntity::clientTick)
                : null;
    }
}
