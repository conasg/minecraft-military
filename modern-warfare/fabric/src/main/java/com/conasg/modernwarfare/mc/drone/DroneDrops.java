package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.mc.vehicle.MissileWarhead;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Which item is which payload of a bomber drone, and how each leaves it. */
public final class DroneDrops {

    private DroneDrops() {
    }

    public static Item item(DronePayload payload) {
        return switch (payload) {
            case BOMBLET -> ModernWarfareRegistries.BOMBLET_ITEM;
            case FRAG -> ModernWarfareRegistries.FRAG_GRENADE;
            case SMOKE -> ModernWarfareRegistries.SMOKE_GRENADE_ITEM;
            case INCENDIARY -> ModernWarfareRegistries.INCENDIARY_GRENADE;
            case FLASHBANG -> ModernWarfareRegistries.FLASHBANG;
            case TEAR_GAS -> ModernWarfareRegistries.TEAR_GAS_GRENADE;
            case ANTI_TANK_WARHEAD -> ModernWarfareRegistries.ANTI_TANK_WARHEAD;
            case ANTI_TANK_MINE -> ModernWarfareRegistries.ANTI_TANK_MINE;
            case ANTI_PERSONNEL_MINE -> ModernWarfareRegistries.ANTI_PERSONNEL_MINE;
        };
    }

    @Nullable
    public static DronePayload of(ItemStack stack) {
        for (DronePayload payload : DronePayload.values()) {
            if (stack.is(item(payload))) {
                return payload;
            }
        }
        return null;
    }

    /** @param velocity in blocks per tick */
    static void release(ServerLevel level, DronePayload payload, Vec3 from, Vec3 velocity, Entity drone, @Nullable Entity by) {
        if (payload == DronePayload.BOMBLET) {
            BombletEntity.dropImpactFuzed(level, from, velocity);
        } else {
            DroppedPayloadEntity.release(level, payload, from, velocity, drone.getYRot(), drone, by);
        }
    }

    /** It goes off together with the drone that carries it. */
    static void cookOff(ServerLevel level, DronePayload payload, Entity drone) {
        Vec3 at = drone.position();
        if (payload.grenade() != null) {
            GrenadeEntity.launch(level, payload.grenade(), at, Vec3.ZERO, null).goOffIn(1);
        } else if (payload.mine() != null) {
            ChargeEntity.lay(level, payload.mine(), at, new Vec3(0, 1, 0), null).goOffIn(1);
        } else if (payload == DronePayload.ANTI_TANK_WARHEAD) {
            MissileWarhead.explode(level, drone, null, drone, at, new Vec3(0, -1, 0));
        } else {
            BombletEntity.scatter(level, at, Vec3.ZERO, 1);
        }
    }
}
