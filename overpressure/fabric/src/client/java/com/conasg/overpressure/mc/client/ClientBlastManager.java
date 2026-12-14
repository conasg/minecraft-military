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
}
