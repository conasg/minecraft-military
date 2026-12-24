package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** A box of shells for an autocannon, or bullets for the gun beside it. Load it by clicking the vehicle, or from any seat inside. */
public final class ShellBoxItem extends Item {

    private final ShellKind kind;

    public ShellBoxItem(Properties properties, ShellKind kind) {
        super(properties);
        this.kind = kind;
    }

    public ShellKind kind() {
        return kind;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player.getVehicle() instanceof VehicleEntity vehicle) || vehicle.turret() == null) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            vehicle.loadShells(server, player, player.getItemInHand(hand), kind);
        }
        return InteractionResult.SUCCESS;
    }
}
