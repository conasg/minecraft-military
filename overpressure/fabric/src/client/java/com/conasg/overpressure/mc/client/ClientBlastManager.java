package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.MountShake;
import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Registry of all active client-side blast visual/acoustic simulations. */
public final class ClientBlastManager {

    private static final List<ClientBlastInstance> ACTIVE = new ArrayList<>();

    private ClientBlastManager() {}

    public static void spawn(BlastDetonatePayload payload) {
        BlastTextures.ensureRegistered();
        ACTIVE.add(new ClientBlastInstance(payload));
    }

    public static void tick(Minecraft mc) {
        ClientTraumaState.tick();
        ClientLevel level = mc.level;
        if (level == null) {
            ACTIVE.clear();
            return;
        }
        if (mc.isPaused() || ACTIVE.isEmpty()) {
            return;
        }
        Iterator<ClientBlastInstance> it = ACTIVE.iterator();
        while (it.hasNext()) {
            if (it.next().tick(level)) {
                it.remove();
            }
        }
    }

    public static void clear() {
        ACTIVE.clear();
        ClientTraumaState.clear();
    }

    /**
     * A large explosion on the ground, for what others draw where it was.
     *
     * @param scale of its cloud; a cruise missile's is about 1
     */
    public record Strike(int id, double x, double y, double z, double scale, double ageSec) {
    }

    /** Those that leave something burning behind. */
    public static List<Strike> strikes() {
        List<Strike> all = new ArrayList<>();
        for (ClientBlastInstance b : ACTIVE) {
            if (b.volumetricStyle() == 1 && !b.maritimeSteam && b.hasSurfaceContact()) {
                all.add(new Strike(b.blastId, b.spec.origin().x(), b.volumetricOriginY(), b.spec.origin().z(), b.plumeScale, b.ageTicks / 20.0));
            }
        }
        return all;
    }

    static List<ClientBlastInstance> active() {
        return ACTIVE;
    }

    /** How far nearby blasts are swinging a bracket-mounted device at this place, facing this way. */
    public static MountShake mountShakeAt(double x, double y, double z, double yawDeg, float partialTick) {
        MountShake total = MountShake.STILL;
        Vec3 at = new Vec3(x, y, z);
        double yaw = Math.toRadians(yawDeg);
        for (ClientBlastInstance b : ACTIVE) {
            if (b.containedUnderground || b.highAltEmp || b.spec.energyMJ() <= 0) {
                continue;
            }
            double distance = Math.max(1.0, b.spec.origin().distanceTo(at));
            double sinceArrival = (b.ageTicks + partialTick) / 20.0
                    - BlastPhysics.shockwaveArrivalSeconds(b.spec, distance);
            if (sinceArrival >= 0) {
                Vec3 toBlast = b.spec.origin().subtract(at);
                // Facing yaw 0 is south, whose right hand is west.
                double fromRight = (-Math.cos(yaw) * toBlast.x() - Math.sin(yaw) * toBlast.z()) / distance;
                total = total.plus(MountShake.at(
                        BlastPhysics.peakOverpressureKPa(b.spec, distance), sinceArrival, fromRight));
            }
        }
        return total;
    }

    /** Read-only thermal snapshot of an active detonation fireball &amp; rising cloud for downstream FLIR sensors. */
    public record ActiveBlastThermal(
            double x,
            double baseY,
            double z,
            double fireballCenterY,
            double fireballRadius,
            double fireballLuminosity,
            double capCenterY,
            double capHorizRadius,
            double capVertRadius,
            double energyMJ,
            double ageSec,
            double durationSec,
            boolean nuclear,
            boolean mushroom) {
    }

    /** Returns live interpolated fireball &amp; mushroom cloud heat sources for active thermal blasts. */
    public static List<ActiveBlastThermal> activeThermalSources(float partialTick) {
        if (ACTIVE.isEmpty()) {
            return List.of();
        }
        List<ActiveBlastThermal> out = new ArrayList<>(ACTIVE.size());
        for (ClientBlastInstance b : ACTIVE) {
            if (b.containedUnderground || b.highAltEmp) {
                continue;
            }
            int style = b.volumetricStyle();
            if (style < 0 || style == 3 || style == 4) {
                // Skip cold toxic mist, tactical smoke, and high-altitude EMP
                continue;
            }
            if (b.spec.profile().flashLuminosity() <= 0.01 && b.spec.fuelMassKg() <= 0.0) {
                // Pure cold kinetic dust impact has no thermal fireball/cloud
                continue;
            }
            double ageSec = (b.ageTicks + partialTick) / 20.0;
            double durSec = Math.max(1.0, b.maxAgeTicks / 20.0);
            var st = b.visualModel.sample(ageSec);
            double capHorizR = Math.max(2.0, st.capMajorRadius() + st.capMinorRadius() * 0.95);
            double capVertR = Math.max(1.5, st.capMinorRadius() * Math.max(0.55, st.capFlatten()));
            out.add(new ActiveBlastThermal(
                    b.spec.origin().x(),
                    b.volumetricOriginY(),
                    b.spec.origin().z(),
                    Math.max(0.0, st.fireballCenterY()),
                    Math.max(0.0, st.fireballRadius()),
                    st.fireballLuminosity(),
                    Math.max(0.0, st.capCenterY()),
                    capHorizR,
                    capVertR,
                    b.spec.energyMJ(),
                    ageSec,
                    durSec,
                    b.isNuclear,
                    b.isMushroomScale || b.isNuclear
            ));
        }
        return out;
    }
}
