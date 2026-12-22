package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.mc.network.FuelMistPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays the burst and hiss of a thermobaric warhead releasing its mist once the sound has had time to
 * travel to the listener. Missile engine loops run on the same delay, so the roar leads straight into it.
 */
final class FuelMistAudio {

    private static final class Pending {
        final FuelMistPayload mist;
        int ageTicks;

        Pending(FuelMistPayload mist) {
            this.mist = mist;
        }
    }

    private static final List<Pending> PENDING = new ArrayList<>();

    private FuelMistAudio() {}

    static void handlePayload(FuelMistPayload mist) {
        PENDING.add(new Pending(mist));
    }

    static void tick(Minecraft mc) {
        if (PENDING.isEmpty() || mc.isPaused()) {
            return;
        }
        Vec3 listener = mc.getSoundManager().getListenerTransform().position();
        PENDING.removeIf(p -> {
            double dist = listener.distanceTo(new Vec3(p.mist.x(), p.mist.y(), p.mist.z()));
            if (++p.ageTicks < BlastPhysics.acousticArrivalTicks(dist)) {
                return false;
            }
            DynamicBlastAudio.playFuelRelease(p.mist, dist);
            return true;
        });
    }

    static void clear() {
        PENDING.clear();
    }
}
