package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.server.level.ServerLevel;

/** Builds the coherent, dissipating cloud field for chemical warheads. */
public final class ChemicalEffects {

    private ChemicalEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double z = report.center().z();
        BlastEffects.impactSound(level, x, report.center().y(), z, ModernWarfareSounds.IMPACT_CHEMICAL,
                ModernWarfareSounds.IMPACT_CHEMICAL_VOLUME, ModernWarfareSounds.IMPACT_CHEMICAL_PITCH);
        // Release true 3D door-seeping, terrain-hugging volumetric chemical gas via Overpressure
        // (CBRN suits tagged #overpressure:radiation_protective automatically protect against exposure).
        OverpressureBridge.releaseChemicalPlume(level, report);
    }
}
