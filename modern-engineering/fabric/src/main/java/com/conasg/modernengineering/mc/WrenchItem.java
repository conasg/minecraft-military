package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.function.Consumer;

/**
 * Universal utility wrench for rotating vanilla, Flexible Cables, and modded blocks in place
 * without breaking them. Safely ignores fragile multi-blocks (beds, doors, double chests,
 * extended pistons).
 */
public final class WrenchItem extends Item {

    private static final Direction[] SIX_DIRS = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN
    };

    public WrenchItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        BlockState state = level.getBlockState(pos);

        if (isUnsafeMultiblock(state)) {
            return InteractionResult.PASS;
        }

        boolean reverse = player != null && player.isShiftKeyDown();
        BlockState rotated = computeRotated(state, reverse);
        if (rotated == null || rotated.equals(state)) {
            return InteractionResult.PASS;
        }

        if (!level.isClientSide()) {
            level.setBlock(pos, rotated, 3);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.45f,
                    reverse ? 1.25f : 1.55f);
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wrenched", describeOrientation(rotated)));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean isUnsafeMultiblock(BlockState state) {
        if (state.hasProperty(BlockStateProperties.BED_PART)
                || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return true;
        }
        if (state.hasProperty(BlockStateProperties.CHEST_TYPE)
                && state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE) {
            return true;
        }
        if (state.hasProperty(BlockStateProperties.EXTENDED)
                && state.getValue(BlockStateProperties.EXTENDED)) {
            return true;
        }
        return false;
    }

    private static BlockState computeRotated(BlockState state, boolean reverse) {
        // 1. Cable Rack: normal click flips the 2 lanes 90°; sneak-click cycles mounting face
        if (state.getBlock() instanceof CableRackBlock) {
            if (!reverse) {
                return state.setValue(CableRackBlock.ROTATED, !state.getValue(CableRackBlock.ROTATED));
            }
            return state.setValue(CableRackBlock.FACING, cycleDir(state.getValue(CableRackBlock.FACING), false));
        }

        // 1b. Conduit Gland: normal click rotates ports 90° around face (0..3); sneak-click cycles AXIS (X/Y/Z)
        if (state.getBlock() instanceof ConduitGlandBlock) {
            if (!reverse) {
                int nextRot = (state.getValue(ConduitGlandBlock.ROTATION) + 1) & 3;
                return state.setValue(ConduitGlandBlock.ROTATION, nextRot);
            }
            Direction.Axis nextAxis = switch (state.getValue(ConduitGlandBlock.AXIS)) {
                case X -> Direction.Axis.Y;
                case Y -> Direction.Axis.Z;
                case Z -> Direction.Axis.X;
            };
            return state.setValue(ConduitGlandBlock.AXIS, nextAxis);
        }

        // 2. 3-axis blocks (Conduit Glands, Logs, Chains, Pillars)
        if (state.hasProperty(BlockStateProperties.AXIS)) {
            Direction.Axis cur = state.getValue(BlockStateProperties.AXIS);
            Direction.Axis next = switch (cur) {
                case X -> reverse ? Direction.Axis.Z : Direction.Axis.Y;
                case Y -> reverse ? Direction.Axis.X : Direction.Axis.Z;
                case Z -> reverse ? Direction.Axis.Y : Direction.Axis.X;
            };
            return state.setValue(BlockStateProperties.AXIS, next);
        }

        // 3. 6-way directional blocks (Insulators, Junction Hubs, Pistons, Observers, Dispensers)
        if (state.hasProperty(BlockStateProperties.FACING)) {
            Direction next = cycleDir(state.getValue(BlockStateProperties.FACING), reverse);
            return state.setValue(BlockStateProperties.FACING, next);
        }

        // 4. Horizontal facing blocks (Stairs, Trapdoors, Furnaces, Radars, Launchers, Consoles)
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            if (reverse && state.hasProperty(BlockStateProperties.HALF)) {
                Half cur = state.getValue(BlockStateProperties.HALF);
                return state.setValue(BlockStateProperties.HALF, cur == Half.TOP ? Half.BOTTOM : Half.TOP);
            }
            Direction cur = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            Direction next = reverse ? cur.getCounterClockWise() : cur.getClockWise();
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, next);
        }

        // 5. Slabs (flip bottom <-> top, ignore double slabs)
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            SlabType cur = state.getValue(BlockStateProperties.SLAB_TYPE);
            if (cur == SlabType.BOTTOM) {
                return state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
            }
            if (cur == SlabType.TOP) {
                return state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
            }
            return null;
        }

        // 6. 16-step rotational blocks (Signs, Banners, Skulls)
        if (state.hasProperty(BlockStateProperties.ROTATION_16)) {
            int cur = state.getValue(BlockStateProperties.ROTATION_16);
            int next = (cur + (reverse ? 15 : 1)) & 15;
            return state.setValue(BlockStateProperties.ROTATION_16, next);
        }

        // 7. Generic fallback for any custom modded block overriding Block.rotate(...)
        return state.rotate(reverse ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90);
    }

    private static Direction cycleDir(Direction cur, boolean reverse) {
        int idx = 0;
        for (int i = 0; i < SIX_DIRS.length; i++) {
            if (SIX_DIRS[i] == cur) {
                idx = i;
                break;
            }
        }
        int next = (idx + (reverse ? SIX_DIRS.length - 1 : 1)) % SIX_DIRS.length;
        return SIX_DIRS[next];
    }

    private static String describeOrientation(BlockState state) {
        if (state.getBlock() instanceof CableRackBlock) {
            return state.getValue(CableRackBlock.FACING).getSerializedName().toUpperCase(java.util.Locale.ROOT)
                    + (state.getValue(CableRackBlock.ROTATED) ? " (90°)" : "");
        }
        if (state.getBlock() instanceof ConduitGlandBlock) {
            return "Axis " + state.getValue(ConduitGlandBlock.AXIS).getSerializedName().toUpperCase(java.util.Locale.ROOT)
                    + " / " + (state.getValue(ConduitGlandBlock.ROTATION) * 90) + "°";
        }
        if (state.hasProperty(BlockStateProperties.AXIS)) {
            return state.getValue(BlockStateProperties.AXIS).getSerializedName().toUpperCase(java.util.Locale.ROOT);
        }
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.getValue(BlockStateProperties.FACING).getSerializedName().toUpperCase(java.util.Locale.ROOT);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            String dir = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName().toUpperCase(java.util.Locale.ROOT);
            if (state.hasProperty(BlockStateProperties.HALF)) {
                dir += " / " + state.getValue(BlockStateProperties.HALF).getSerializedName().toUpperCase(java.util.Locale.ROOT);
            }
            return dir;
        }
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            return state.getValue(BlockStateProperties.SLAB_TYPE).getSerializedName().toUpperCase(java.util.Locale.ROOT);
        }
        return "rotated";
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.wrench"));
    }
}
