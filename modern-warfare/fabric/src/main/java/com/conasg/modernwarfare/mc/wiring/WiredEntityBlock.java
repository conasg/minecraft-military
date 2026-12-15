package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernengineering.api.CablePortProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Shared base for non-directional networked ModernWarfare block-entity endpoints. */
public abstract class WiredEntityBlock extends Block implements EntityBlock, CablePortProvider {

    private static final java.util.List<CablePort> DEFAULT_PORTS =
            CablePortProvider.pedestalPorts(5.0 / 16.0, null);

    protected WiredEntityBlock(Properties properties) {
        super(properties);
    }

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        return DEFAULT_PORTS;
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == Direction.UP;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof WireTerminalBlockEntity terminal) {
            Component custom = stack.get(DataComponents.CUSTOM_NAME);
            if (custom != null) {
                terminal.setCallsign(custom.getString());
            }
            if (placer instanceof net.minecraft.server.level.ServerPlayer sp) {
                terminal.setTeamId(com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(sp));
            }
        }
    }
}
