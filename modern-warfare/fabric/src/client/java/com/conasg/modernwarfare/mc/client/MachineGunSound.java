package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
    private static final Map<Object, Burst> BURSTS = new HashMap<>();
    private static long now;

    private final Gun gun;

    /** What fires, where its barrel ends, and how it sounds from outside, from inside, and after the last shot. */
    private record Gun(Entity holder, Supplier<com.conasg.modernwarfare.core.math.Vec3> end, SoundEvent outside, SoundEvent inside, SoundEvent after) {
    }

    private static final class Burst {
        final Gun gun;
        /** When each shot will be heard. */
        final Deque<Long> coming = new ArrayDeque<>();
        long last;
        /** What the first shot sounds like if the loop is to begin only with the second. */
        @Nullable
        SoundEvent first;
        @Nullable
        MachineGunSound loop;
        boolean inside;

        Burst(Gun gun, @Nullable SoundEvent first) {
            this.gun = gun;
            this.first = first;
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

    /** The same for a pair of anti-aircraft guns, which take turns. */
    static void heardPair(VehicleTurret gun, double away) {
        heard(new Gun(gun.vehicle(), () -> gun.muzzle(1.0f), ModernWarfareSounds.FLAK_GUNS, ModernWarfareSounds.FLAK_GUNS_INSIDE,
                ModernWarfareSounds.FLAK_GUNS_END), away);
    }

    /** The same for the gun of a plane. */
    static void heard(VehicleArms arms, double away) {
        heard(new Gun(arms.vehicle(), () -> arms.muzzle(1.0f), ModernWarfareSounds.FIGHTER_GUN, ModernWarfareSounds.FIGHTER_GUN_INSIDE,
                ModernWarfareSounds.FIGHTER_GUN_END), away);
    }

    /** The same for a gun at the door of a helicopter. Each has a burst of its own. */
    static void heardAtDoor(VehicleArms arms, int door, double away) {
        Gun gun = new Gun(arms.vehicle(), () -> arms.doorMuzzle(door, 1.0f), ModernWarfareSounds.MACHINE_GUN, ModernWarfareSounds.MACHINE_GUN,
                ModernWarfareSounds.MACHINE_GUN_END);
        BURSTS.computeIfAbsent(new AtDoor(arms.vehicle(), door), v -> new Burst(gun, null)).coming.add(now + Math.round(away / BLOCKS_PER_TICK));
    }

    private record AtDoor(Entity holder, int door) {
    }

    /** Somebody with a machine gun in their hands. The first shot has a sound of its own, so that a single one is just that. */
    static void heard(LivingEntity shooter, Supplier<com.conasg.modernwarfare.core.math.Vec3> end, double away, boolean quiet) {
        SoundEvent loop = quiet ? ModernWarfareSounds.LIGHT_MACHINE_GUN_SUPPRESSED_LOOP : ModernWarfareSounds.LIGHT_MACHINE_GUN_LOOP;
        Gun gun = new Gun(shooter, end, loop, loop, quiet ? ModernWarfareSounds.LIGHT_MACHINE_GUN_SUPPRESSED_END : ModernWarfareSounds.LIGHT_MACHINE_GUN_END);
        BURSTS.computeIfAbsent(shooter, v -> new Burst(gun, quiet ? ModernWarfareSounds.LIGHT_MACHINE_GUN_SUPPRESSED : ModernWarfareSounds.LIGHT_MACHINE_GUN_FIRE)).coming.add(now + Math.round(away / BLOCKS_PER_TICK));
    }

    private static void heard(Gun gun, double away) {
        BURSTS.computeIfAbsent(gun.holder, v -> new Burst(gun, null)).coming.add(now + Math.round(away / BLOCKS_PER_TICK));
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
            boolean inside = mc.player != null && mc.player.getVehicle() == gun.holder()
                    && mc.options.getCameraType().isFirstPerson();
            boolean arrived = false;
            while (!burst.coming.isEmpty() && burst.coming.peek() <= now) {
                burst.coming.poll();
                arrived = true;
            }
            if (arrived) {
                burst.last = now;
                if (burst.first != null) {
                    play(mc, gun, burst.first, 1.0f);
                    burst.first = null;
                    continue;
                }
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
                    play(mc, gun, gun.after, inside ? 0.5f : 1.0f);
                }
                if (burst.coming.isEmpty()) {
                    it.remove();
                }
            } else if (loop == null && arrived) {
                loop = new MachineGunSound(gun, inside ? gun.inside : gun.outside);
                mc.getSoundManager().play(loop);
            }
            burst.loop = loop;
            burst.inside = inside;
        }
    }

    private static void play(Minecraft mc, Gun gun, SoundEvent sound, float volume) {
        Vec3 at = Conv.mc(gun.end.get());
        mc.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.NEUTRAL, volume, 1.0f, SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
    }

    @Override
    public void tick() {
        if (gun.holder().isRemoved()) {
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
