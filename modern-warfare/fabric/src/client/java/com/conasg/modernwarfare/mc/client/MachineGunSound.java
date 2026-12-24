package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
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

/**
 * A machine gun firing. It shoots faster than the game can start sounds evenly, so a burst is one loop, which begins
 * when the first shot reaches you and gives way to an echo after the last.
 */
final class MachineGunSound extends AbstractTickableSoundInstance {

    private static final double BLOCKS_PER_TICK = 343.0 / 20;
    /** Bullets come one or two ticks apart. A longer gap than this is the end of the burst. */
    private static final int GAP = 2;
    private static final Map<VehicleTurret, Burst> BURSTS = new HashMap<>();
    private static long now;

    private final VehicleTurret gun;

    private static final class Burst {
        /** When each shot will be heard. */
        final Deque<Long> coming = new ArrayDeque<>();
        long last;
        @Nullable
        MachineGunSound loop;
        boolean inside;
    }

    private MachineGunSound(VehicleTurret gun, SoundEvent sound) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.gun = gun;
        looping = true;
        delay = 0;
        volume = 1.0f;
        follow();
    }

    /** A shot is fired this far away. */
    static void heard(VehicleTurret gun, double away) {
        BURSTS.computeIfAbsent(gun, g -> new Burst()).coming.add(now + Math.round(away / BLOCKS_PER_TICK));
    }

    static void clear() {
        BURSTS.clear();
    }

    static void tick(Minecraft mc) {
        if (mc.isPaused()) {
            return;
        }
        now++;
        for (Iterator<Map.Entry<VehicleTurret, Burst>> it = BURSTS.entrySet().iterator(); it.hasNext();) {
            Map.Entry<VehicleTurret, Burst> entry = it.next();
            VehicleTurret gun = entry.getKey();
            Burst burst = entry.getValue();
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
                    Vec3 at = Conv.mc(gun.port(1.0f));
                    mc.getSoundManager().play(new SimpleSoundInstance(ModernWarfareSounds.MACHINE_GUN_END, SoundSource.NEUTRAL,
                            inside ? 0.5f : 1.0f, 1.0f, SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
                }
                if (burst.coming.isEmpty()) {
                    it.remove();
                }
            } else if (loop == null) {
                loop = new MachineGunSound(gun, inside ? ModernWarfareSounds.MACHINE_GUN_INSIDE : ModernWarfareSounds.MACHINE_GUN);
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
        Vec3 at = Conv.mc(gun.port(1.0f));
        x = at.x;
        y = at.y;
        z = at.z;
    }
}
