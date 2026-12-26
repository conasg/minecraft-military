package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A machine gun firing. It shoots faster than the game can start sounds evenly, so a burst is one loop, which begins
 * when the first shot reaches you and gives way to an echo after the last.
 */
final class MachineGunSound extends AbstractTickableSoundInstance {

    private static final double BLOCKS_PER_TICK = 343.0 / 20;
    /** Bullets come one or two ticks apart. A longer gap than this is the end of the burst. */
    private static final int GAP = 2;
    private static final Map<VehicleEntity, Burst> BURSTS = new HashMap<>();
    private static long now;

    private final Gun gun;

    /** What fires, where its barrel ends, and how it sounds from outside, from inside, and after the last shot. */
    private record Gun(VehicleEntity vehicle, Supplier<com.conasg.modernwarfare.core.math.Vec3> end, SoundEvent outside, SoundEvent inside, SoundEvent after) {
    }

    private static final class Burst {
        final Gun gun;
        /** When each shot will be heard. */
        final Deque<Long> coming = new ArrayDeque<>();
        long last;
        @Nullable
        MachineGunSound loop;
        boolean inside;

        Burst(Gun gun) {
            this.gun = gun;
        }
    }

    private MachineGunSound(Gun gun, SoundEvent sound) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.gun = gun;
        looping = true;
        delay = 0;
        volume = 1.0f;
        follow();
    }

    /** A shot is fired this far away. */
    static void heard(VehicleTurret gun, double away) {
        heard(new Gun(gun.vehicle(), () -> gun.port(1.0f), ModernWarfareSounds.MACHINE_GUN, ModernWarfareSounds.MACHINE_GUN_INSIDE,
                ModernWarfareSounds.MACHINE_GUN_END), away);
    }

    /** The same for the gun of a plane. */
    static void heard(VehicleArms arms, double away) {
        heard(new Gun(arms.vehicle(), () -> arms.muzzle(1.0f), ModernWarfareSounds.FIGHTER_GUN, ModernWarfareSounds.FIGHTER_GUN_INSIDE,
                ModernWarfareSounds.FIGHTER_GUN_END), away);
    }

    private static void heard(Gun gun, double away) {
        BURSTS.computeIfAbsent(gun.vehicle, v -> new Burst(gun)).coming.add(now + Math.round(away / BLOCKS_PER_TICK));
    }

    static void clear() {
        BURSTS.clear();
    }

    static void tick(Minecraft mc) {
        if (mc.isPaused()) {
            return;
        }
        now++;
        for (Iterator<Burst> it = BURSTS.values().iterator(); it.hasNext();) {
            Burst burst = it.next();
            Gun gun = burst.gun;
            boolean inside = mc.player != null && mc.player.getVehicle() == gun.vehicle()
                    && mc.options.getCameraType().isFirstPerson();
            boolean arrived = false;
            while (!burst.coming.isEmpty() && burst.coming.peek() <= now) {
                burst.coming.poll();
                arrived = true;
            }
            if (arrived) {
                burst.last = now;
            }
            MachineGunSound loop = burst.loop;
            if (loop != null && burst.inside != inside) {
                loop.stop();
                loop = null;
            }
            if (now - burst.last > GAP) {
                if (loop != null) {
                    loop.stop();
                    loop = null;
                    Vec3 at = Conv.mc(gun.end.get());
                    mc.getSoundManager().play(new SimpleSoundInstance(gun.after, SoundSource.NEUTRAL,
                            inside ? 0.5f : 1.0f, 1.0f, SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
                }
                if (burst.coming.isEmpty()) {
                    it.remove();
                }
            } else if (loop == null) {
                loop = new MachineGunSound(gun, inside ? gun.inside : gun.outside);
                mc.getSoundManager().play(loop);
            }
            burst.loop = loop;
            burst.inside = inside;
        }
    }

    @Override
    public void tick() {
        if (gun.vehicle().isRemoved()) {
            stop();
        } else {
            follow();
        }
    }

    private void follow() {
        Vec3 at = Conv.mc(gun.end.get());
        x = at.x;
        y = at.y;
        z = at.z;
    }
}
