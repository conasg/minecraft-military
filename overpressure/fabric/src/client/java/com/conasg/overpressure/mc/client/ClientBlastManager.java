package com.conasg.overpressure.mc.client;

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

    static List<ClientBlastInstance> active() {
        return ACTIVE;
    }

    /** Read-only thermal snapshot of an active detonation fireball/plume for downstream FLIR sensors. */
    public record ActiveBlastThermal(
            double x,
            double y,
            double z,
            double fireballRadius,
            double energyMJ,
            double ageSec,
            double durationSec,
            boolean nuclear) {
    }

    /** Returns live interpolated fireball heat sources for all visible non-contained active blasts. */
    public static List<ActiveBlastThermal> activeThermalSources(float partialTick) {
        if (ACTIVE.isEmpty()) {
            return List.of();
        }
        List<ActiveBlastThermal> out = new ArrayList<>(ACTIVE.size());
        for (ClientBlastInstance b : ACTIVE) {
            if (b.containedUnderground || b.highAltEmp) {
                continue;
            }
            double ageSec = (b.ageTicks + partialTick) / 20.0;
            double durSec = Math.max(1.0, b.maxAgeTicks / 20.0);
            var st = b.visualModel.sample(ageSec);
            double radius = Math.max(2.0, st.capMajorRadius() + st.capMinorRadius() * 0.85);
            out.add(new ActiveBlastThermal(
                    b.spec.origin().x(),
                    b.spec.origin().y() + Math.max(0.0, st.capCenterY()),
                    b.spec.origin().z(),
                    radius,
                    b.spec.energyMJ(),
                    ageSec,
                    durSec,
                    b.isNuclear
            ));
        }
        return out;
    }
}
