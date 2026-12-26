package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Something to fire from a turret or an aircraft: a box of small shells, a belt of bullets, or one big round. Load it by clicking the vehicle, or from any seat inside. */
public final class ShellBoxItem extends Item {

    private static final Map<ShellKind, ShellBoxItem> BY_KIND = new EnumMap<>(ShellKind.class);

    private final ShellKind kind;

    public ShellBoxItem(Properties properties, ShellKind kind) {
        super(properties);
        this.kind = kind;
        BY_KIND.put(kind, this);
    }

    /** The item that a kind comes as. {@link Stores} knows about those that are something else. */
    static ShellBoxItem of(ShellKind kind) {
        return Objects.requireNonNull(BY_KIND.get(kind));
    }

    public ShellKind kind() {
        return kind;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player.getVehicle() instanceof VehicleEntity vehicle) || (vehicle.turret() == null && vehicle.arms() == null)) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            vehicle.loadShells(server, player, player.getItemInHand(hand), kind);
        }
        return InteractionResult.SUCCESS;
    }
}
