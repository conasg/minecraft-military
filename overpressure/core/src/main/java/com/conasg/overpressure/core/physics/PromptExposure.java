package com.conasg.overpressure.core.physics;

/**
 * Stage 1 (t = 0, speed of light) prompt optical and thermal exposure.
 *
 * <p>Applied immediately upon detonation, BEFORE the delayed shockwave arrives.
 * Looking toward a bright detonation (especially nuclear) causes retinal flash blindness;
 * direct line-of-sight thermal radiation ignites exposed entities and burns skin immediately.
 *
 * @param flashIntensity       normalized screen flash intensity [0..1] (sky/ambient glare even if facing away)
 * @param flashBlindnessTicks  duration of retinal blinding whiteout/afterimage (0 if facing away or occluded)
 * @param doubleFlash          true for nuclear double-pulse optical curve
 * @param thermalFluenceJPerCm2 prompt thermal fluence received (0 if occluded)
 * @param ignitesEntity        true if thermal fluence exceeds ignition threshold
 * @param burnTicks            fire duration applied immediately on ignition
 * @param thermalDamageHp      immediate radiative flash-burn damage (Minecraft HP, 20 = full player health)
 */
public record PromptExposure(
        double flashIntensity,
        int flashBlindnessTicks,
        boolean doubleFlash,
        double thermalFluenceJPerCm2,
        boolean ignitesEntity,
        int burnTicks,
        double thermalDamageHp) {

    public static final PromptExposure NONE = new PromptExposure(0.0, 0, false, 0.0, false, 0, 0.0);
}
