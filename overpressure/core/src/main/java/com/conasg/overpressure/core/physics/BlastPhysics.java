package com.conasg.overpressure.core.physics;

import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;

/**
 * Analytical blast-wave, crater, thermal, and optical scaling laws.
 *
 * <p>Combines Hopkinson-Cranz cube-root scaling ({@code Z = R / W^(1/3)}) with the
 * Kinney-Graham / Kingery-Bulmash hemispherical surface-burst overpressure fit,
 * radiative inverse-square thermal fluence, and Minecraft skybox-aware plume scaling.
 */
public final class BlastPhysics {

    /** Standard sea-level atmospheric pressure in kPa. */
    public static final double AMBIENT_PRESSURE_KPA = 101.325;

    /** Ambient speed of sound in air (m/s). */
    public static final double SPEED_OF_SOUND_M_S = 343.0;

    /** Minecraft ticks per second. */
    public static final double TICKS_PER_SECOND = 20.0;

    /** Hemispherical surface-burst charge reflection factor (1.8^(1/3)). */
    private static final double SURFACE_REFLECTION_CBRT = Math.cbrt(1.8);

    /** Atmospheric thermal attenuation length in clear air (meters). */
    private static final double ATMOSPHERIC_THERMAL_ATTENUATION_M = 1_500.0;

    /** Thermal fluence threshold to ignite dry flammables / players (J/cm^2). */
    public static final double THERMAL_IGNITION_ENTITY_J_CM2 = 10.0;

    /** Thermal fluence threshold to ignite structural wood / planks (J/cm^2). */
    public static final double THERMAL_IGNITION_WOOD_J_CM2 = 22.0;

    private BlastPhysics() {}

    /** Converts a distance in Minecraft blocks into real-world meters via {@code worldScale}. */
    public static double blocksToMeters(BlastSpec spec, double distBlocks) {
        return Math.max(0.0, distBlocks) / spec.worldScale();
    }

    /** Converts real-world meters into Minecraft blocks via {@code worldScale}. */
    public static double metersToBlocks(BlastSpec spec, double distMeters) {
        return Math.max(0.0, distMeters) * spec.worldScale();
    }

    /**
     * Hopkinson-Cranz scaled distance {@code Z = R_real / W^(1/3)} in m/kg^(1/3).
     */
    public static double scaledDistance(BlastSpec spec, double distBlocks) {
        double rReal = Math.max(0.25, blocksToMeters(spec, distBlocks));
        return rReal / spec.cubeRootMass();
    }

    /**
     * Peak incident blast overpressure (kPa) at {@code distBlocks} in open terrain.
     */
    public static double peakOverpressureKPa(BlastSpec spec, double distBlocks) {
        double z = scaledDistance(spec, distBlocks);
        double baseKPa = hemisphericalOverpressureKPa(z);
        double geomMult = geometryOverpressureMultiplier(spec, z);
        return baseKPa * geomMult * spec.profile().overpressureMultiplier();
    }

    /**
     * Kinney-Graham analytical fit adjusted for hemispherical surface reflection.
     * Accurately reproduces Kingery-Bulmash surface-burst curves from Z = 0.2 to Z = 50.
     */
    public static double hemisphericalOverpressureKPa(double zSurface) {
        double za = Math.max(0.15, zSurface / SURFACE_REFLECTION_CBRT);
        double z45 = za / 4.5;
        double z048 = za / 0.048;
        double z032 = za / 0.32;
        double z135 = za / 1.35;
        double ratio = (808.0 * (1.0 + z45 * z45))
                / (Math.sqrt(1.0 + z048 * z048)
                * Math.sqrt(1.0 + z032 * z032)
                * Math.sqrt(1.0 + z135 * z135));
        return AMBIENT_PRESSURE_KPA * ratio;
    }

    /**
     * Positive-phase duration t+ (milliseconds) — scales with W^(1/3), so large yields push
     * for much longer than small charges at the same peak overpressure.
     */
    public static double positivePhaseDurationMs(BlastSpec spec, double distBlocks) {
        double z = scaledDistance(spec, distBlocks);
        double za = Math.max(0.2, z / SURFACE_REFLECTION_CBRT);
        // Kinney-Graham positive-phase duration fit: t+ / W^(1/3) in ms/kg^(1/3)
        double scaledDurationMs = (980.0 * (1.0 + Math.pow(za / 0.54, 10.0)))
                / ((1.0 + Math.pow(za / 0.02, 3.0))
                * (1.0 + Math.pow(za / 0.74, 6.0))
                * Math.sqrt(1.0 + Math.pow(za / 6.9, 2.0)));
        return Math.max(0.4, scaledDurationMs * spec.cubeRootMass() * spec.profile().impulseMultiplier());
    }

    /**
     * Specific positive-phase impulse (kPa * ms), using Friedlander decay shape factor (~0.38).
     */
    public static double specificImpulseKPaMs(BlastSpec spec, double distBlocks) {
        double p = peakOverpressureKPa(spec, distBlocks);
        double tPlusMs = positivePhaseDurationMs(spec, distBlocks);
        // Stronger blasts have sharper Friedlander decay (~0.30); far-field approaches triangular (0.50).
        double shape = p > 100.0 ? 0.32 : (p > 20.0 ? 0.40 : 0.48);
        return p * tPlusMs * shape;
    }

    /** Initial Mach excess above ambient Mach 1 right at detonation (Mach 2.4 decaying smoothly to Mach 1.0). */
    private static final double SHOCK_INITIAL_MACH_EXCESS = 1.4;

    /** Supersonic near-field decay time constant (seconds) scaled to the luminous fireball radius. */
    public static double shockwaveTauSeconds(double fireballRadiusBlocks) {
        if (fireballRadiusBlocks <= 0.0) {
            return 0.0;
        }
        return Math.min(0.12, (0.45 * fireballRadiusBlocks) / SPEED_OF_SOUND_M_S);
    }

    /**
     * Exact shockwave front radius (in Minecraft blocks, 1 block = 1 m acoustic travel) at
     * {@code timeSeconds} after detonation.
     *
     * <p>Integrates {@code v(t) = c0 * (1 + dM * exp(-t / tau))} analytically:
     * {@code R(t) = c0 * (t + dM * tau * (1 - exp(-t / tau)))}. Starts supersonic near the fireball
     * and transitions smoothly into exact Mach 1 ({@code 343 blocks/s}) in the acoustic far field.
     * Shared by both the client visual shockwave ring and server arrival timing.
     */
    public static double shockwaveRadiusBlocks(double fireballRadiusBlocks, double timeSeconds) {
        if (timeSeconds <= 0.0) {
            return 0.0;
        }
        double tau = shockwaveTauSeconds(fireballRadiusBlocks);
        if (tau <= 1e-6) {
            return SPEED_OF_SOUND_M_S * timeSeconds;
        }
        return SPEED_OF_SOUND_M_S
                * (timeSeconds + SHOCK_INITIAL_MACH_EXCESS * tau * (1.0 - Math.exp(-timeSeconds / tau)));
    }

    /** Exact shockwave front radius (in blocks) for {@code spec} at {@code timeSeconds} after detonation. */
    public static double shockwaveRadiusBlocks(BlastSpec spec, double timeSeconds) {
        return shockwaveRadiusBlocks(fireballRadiusBlocks(spec), timeSeconds);
    }

    /**
     * Exact shockwave arrival time (in seconds) at {@code distBlocks}, obtained by inverting
     * {@link #shockwaveRadiusBlocks(double, double)} via Newton-Raphson.
     */
    public static double shockwaveArrivalSeconds(double fireballRadiusBlocks, double distBlocks) {
        if (distBlocks <= 0.0) {
            return 0.0;
        }
        double tau = shockwaveTauSeconds(fireballRadiusBlocks);
        if (tau <= 1e-6) {
            return distBlocks / SPEED_OF_SOUND_M_S;
        }
        double dm = SHOCK_INITIAL_MACH_EXCESS;
        double maxLeadBlocks = SPEED_OF_SOUND_M_S * dm * tau;
        double t = distBlocks > maxLeadBlocks
                ? (distBlocks - maxLeadBlocks) / SPEED_OF_SOUND_M_S
                : distBlocks / (SPEED_OF_SOUND_M_S * (1.0 + dm));
        for (int i = 0; i < 6; i++) {
            double exp = Math.exp(-t / tau);
            double r = SPEED_OF_SOUND_M_S * (t + dm * tau * (1.0 - exp));
            double v = SPEED_OF_SOUND_M_S * (1.0 + dm * exp);
            double dt = (r - distBlocks) / v;
            t = Math.max(0.0, t - dt);
            if (Math.abs(dt) < 1e-7) {
                break;
            }
        }
        return t;
    }

    /** Exact shockwave arrival time (in seconds) for {@code spec} at {@code distBlocks}. */
    public static double shockwaveArrivalSeconds(BlastSpec spec, double distBlocks) {
        return shockwaveArrivalSeconds(fireballRadiusBlocks(spec), distBlocks);
    }

    /**
     * Delay (in Minecraft ticks, 20 ticks/s) from detonation until the shockwave reaches {@code distBlocks}.
     * Exact inverse of {@link #shockwaveRadiusBlocks(double, double)} so the visual shockwave ring,
     * acoustic boom, glass shattering, and entity knockback arrive on the same tick.
     */
    public static int shockwaveArrivalTicks(double fireballRadiusBlocks, double distBlocks) {
        if (distBlocks <= 2.0) {
            return 0;
        }
        return (int) Math.round(shockwaveArrivalSeconds(fireballRadiusBlocks, distBlocks) * TICKS_PER_SECOND);
    }

    /** Delay (in Minecraft ticks) from detonation until {@code spec}'s shockwave reaches {@code distBlocks}. */
    public static int shockwaveArrivalTicks(BlastSpec spec, double distBlocks) {
        return shockwaveArrivalTicks(fireballRadiusBlocks(spec), distBlocks);
    }

    /** Pure ambient speed-of-sound travel delay (ticks at 343 blocks/s) for non-supersonic impacts. */
    public static int acousticArrivalTicks(double distBlocks) {
        return shockwaveArrivalTicks(0.0, distBlocks);
    }

    /**
     * Prompt radiative thermal fluence (J/cm^2) at {@code distBlocks} in direct line of sight.
     * Arrives instantaneously (speed of light, t = 0) before the delayed shockwave.
     */
    public static double thermalFluenceJPerCm2(BlastSpec spec, double distBlocks) {
        double thermalFraction = spec.profile().thermalFraction();
        if (thermalFraction <= 0.0) {
            return 0.0;
        }
        double rReal = Math.max(1.0, blocksToMeters(spec, distBlocks));
        // E_MJ * 1e6 J / (4 * pi * r^2 * 1e4 cm^2/m^2) = E_MJ * 100 / (4 * pi * r^2)
        double geomFluence = (thermalFraction * spec.energyMJ() * 100.0) / (4.0 * Math.PI * rReal * rReal);
        double atten = Math.exp(-rReal / ATMOSPHERIC_THERMAL_ATTENUATION_M);
        // Subsurface buried blasts trap thermal radiation underground.
        double burialAtten = spec.burstGeometry() instanceof BurstGeometry.Subsurface(double depth)
                ? Math.exp(-depth * 0.9)
                : 1.0;
        return geomFluence * atten * burialAtten;
    }

    /**
     * Prompt optical flash intensity index at {@code distBlocks} in direct LOS.
     * Values >= 1.0 produce noticeable retinal flash blindness when looking toward the blast.
     */
    public static double opticalFlashIndex(BlastSpec spec, double distBlocks) {
        double lum = spec.profile().flashLuminosity();
        if (lum <= 0.0) {
            return 0.0;
        }
        double rReal = Math.max(2.0, blocksToMeters(spec, distBlocks));
        double burialAtten = spec.burstGeometry() instanceof BurstGeometry.Subsurface(double depth)
                ? Math.exp(-depth * 1.1)
                : 1.0;
        // Calibrated so:
        // - 500t tactical nuke (2.09e6 MJ, lum=8) gives index >= 1.0 out to ~740 m real (~440 blocks at 0.6 scale)
        // - 900 kg large cruise (3800 MJ, lum=1) gives index >= 1.0 out to ~27 m real (~16 blocks)
        // - 500 kg ballistic (2100 MJ, lum=1) gives index >= 1.0 out to ~22 m real (~13 blocks)
        // - 30 kg strike drone (150 MJ, lum=1) gives index >= 1.0 out to ~8 m real (~5 blocks)
        return (lum * 1.9 * Math.pow(spec.energyMJ(), 0.72) * burialAtten) / (rReal * rReal);
    }

    /**
     * Cased high-velocity fragmentation hit density (arbitrary normalized lethal scale; >= 1.0 = lethal open).
     */
    public static double fragmentationIntensity(BlastSpec spec, double distBlocks) {
        double density = spec.profile().fragDensity();
        if (density <= 0.0) {
            return 0.0;
        }
        double rReal = Math.max(0.5, blocksToMeters(spec, distBlocks));
        double wKg = spec.tntEquivalentKg();
        // Airbursts widen downward frag dispersion; deep burial suppresses surface frag.
        double geomMult = switch (spec.burstGeometry()) {
            case BurstGeometry.Surface() -> 1.0;
            case BurstGeometry.Airburst(double h) -> 1.0 + 0.30 * Math.min(1.0, h / 12.0);
            case BurstGeometry.Subsurface(double d) -> Math.exp(-d * 0.75);
        };
        double rangeDecayM = 36.0 * Math.pow(Math.max(1.0, wKg), 0.22);
        // Calibrated for playable Minecraft combat at worldScale = 0.35:
        // - 1 kg FRAG_BOMBLET (density=2.6): lethal <= ~4-5 blocks, wounding/jolt out to ~15-20 blocks
        // - 30 kg strike drone (density=1.0): lethal <= ~12-14 blocks
        // - 100 kg small cruise: lethal <= ~18-20 blocks
        // - 500 kg ballistic: lethal <= ~30-34 blocks (at 60 blocks -> survivable jolt/concussion!)
        // - 900 kg large cruise: lethal <= ~38-42 blocks
        double raw = (density * geomMult * 22.0 * Math.pow(wKg, 0.72)) / (rReal * rReal + 5.0);
        return raw * Math.exp(-rReal / rangeDecayM);
    }

    /** Luminous fireball radius in physical meters. */
    public static double fireballRadiusMeters(BlastSpec spec) {
        double wKg = spec.tntEquivalentKg();
        if (spec.profile().doubleFlash()) {
            // Nuclear fireball scaling: R_max ~ 0.29 * W_kg^0.40 (gives ~55 m radius / 110 m diameter for 500 t)
            return 0.29 * Math.pow(wKg, 0.40);
        }
        // Empirical HE fireball diameter D = 3.86 W^0.32 m (Gayle & Bransford), widened by fuel-rich
        // / thermal fills (thermobaric, napalm).
        double thermalBoost = Math.min(1.8, (0.75 + 1.4 * spec.profile().thermalFraction()) / 0.862);
        double rHe = 1.93 * Math.pow(wKg, 0.32) * thermalBoost;
        // Residual hydrocarbon fuel carried by the delivery airframe (Jet-A1 / petrol):
        // CCPS / Roberts hydrocarbon fireball diameter D_fuel = 5.8 * M_fuel^(1/3) m -> R = 2.9 * M^(1/3) m.
        // Combines volumetrically with the warhead detonation cloud.
        if (spec.fuelMassKg() > 0.0) {
            double rFuel = 2.9 * Math.cbrt(spec.fuelMassKg());
            return Math.cbrt(rHe * rHe * rHe + rFuel * rFuel * rFuel);
        }
        return rHe;
    }

    /** Luminous fireball radius in Minecraft blocks. */
    public static double fireballRadiusBlocks(BlastSpec spec) {
        return metersToBlocks(spec, fireballRadiusMeters(spec));
    }

    /**
     * Stabilized plume / mushroom cloud height in Minecraft blocks, softly compressed near the
     * ~300-block sky ceiling so even a 500t nuclear cloud remains dramatically framed in the sky.
     */
    public static double plumeHeightBlocks(BlastSpec spec) {
        double wKg = spec.tntEquivalentKg();
        // Raw physical column rise: ~14m for 1kg, ~45m for 30kg, ~150m for 500kg, ~2800m for 500t
        double rawMeters = 13.0 * Math.pow(wKg, 0.41);
        double scaledBlocks = metersToBlocks(spec, rawMeters);
        // Smooth hyperbolic tangent ceiling at 285 blocks so 500t crests dramatically near world top
        double ceiling = 285.0;
        return ceiling * Math.tanh(scaledBlocks / ceiling);
    }

    /**
     * Electromagnetic Pulse (EMP) effect radius in blocks.
     * Nuclear detonations emit a prompt EMP; high-altitude airbursts (HEMP, >= 60 blocks AGL)
     * multiply EMP reach dramatically via line-of-sight atmospheric Compton scattering while
     * producing zero ground crater.
     */
    public static double empRadiusBlocks(BlastSpec spec) {
        boolean isNuclear = spec.profile().doubleFlash();
        boolean isEmpProfile = "emp".equals(spec.profile().id());
        if (!isNuclear && !isEmpProfile) {
            return 0.0;
        }
        double cbrtW = spec.cubeRootMass();
        double baseR = metersToBlocks(spec, (isEmpProfile ? 5.5 : 3.2) * cbrtW);
        double altMult = switch (spec.burstGeometry()) {
            case BurstGeometry.Surface() -> 1.0;
            case BurstGeometry.Subsurface(double d) -> Math.exp(-d * 0.45);
            case BurstGeometry.Airburst(double h) -> {
                // High-altitude airburst (60..180+ blocks AGL) amplifies EMP reach up to 4.5x!
                double normH = Math.min(1.0, Math.max(0.0, (h - 20.0) / 110.0));
                yield 1.0 + 3.5 * normH * normH;
            }
        };
        return Math.min(800.0, baseR * altMult);
    }

    /** Effective crater coupling multiplier accounting for profile and burst geometry. */
    public static double effectiveCraterCoupling(BlastSpec spec) {
        double base = spec.profile().craterCoupling();
        if (base <= 0.0 || !spec.destroysTerrain()) {
            return 0.0;
        }
        double cbrtW = spec.cubeRootMass();
        double geomMult = switch (spec.burstGeometry()) {
            case BurstGeometry.Surface() -> 1.0;
            case BurstGeometry.Airburst(double h) -> {
                double hs = blocksToMeters(spec, h) / cbrtW;
                yield Math.exp(-(hs / 0.65) * (hs / 0.65));
            }
            case BurstGeometry.Subsurface(double d) -> {
                double ds = blocksToMeters(spec, d) / cbrtW;
                // Peaks around optimal tamped depth ds ~ 0.5, remains strong up to ds ~ 1.2
                yield 1.0 + 0.85 * Math.exp(-Math.pow((ds - 0.50) / 0.45, 2.0));
            }
        };
        return base * geomMult;
    }

    /**
     * Computes the full summary of characteristic radii (in blocks) for calibration, UI, and solver bounds.
     */
    public static BlastRadii characteristicRadii(BlastSpec spec) {
        double cbrtW = spec.cubeRootMass();
        double coupling = effectiveCraterCoupling(spec);

        // Material-dependent apparent crater dimensions (practical Minecraft cap for 500t nuclear yields)
        double soilRadiusM = coupling > 0.0 ? 1.35 * cbrtW * Math.cbrt(coupling) : 0.0;
        double stoneRadiusM = coupling > 0.0 ? 0.78 * cbrtW * Math.cbrt(coupling) : 0.0;
        double craterRadiusSoil = Math.min(18.5, metersToBlocks(spec, soilRadiusM));
        double craterDepthSoil = craterRadiusSoil * 0.44;
        double craterRadiusStone = Math.min(13.5, metersToBlocks(spec, stoneRadiusM));
        double craterDepthStone = craterRadiusStone * 0.32;

        double cap = spec.maxEffectRadiusBlocks();
        double heavyStruct = Math.min(cap, radiusForOverpressureKPa(spec, 95.0));    // ~14 psi
        double modStruct = Math.min(cap, radiusForOverpressureKPa(spec, 34.5));      // ~5 psi
        double concussion = Math.min(cap, radiusForOverpressureKPa(spec, 10.0));     // ~1.5 psi
        double fragileGlass = Math.min(cap, radiusForOverpressureKPa(spec, 4.5));    // ~0.65 psi (panes/pots)

        double lethalBlast = radiusForOverpressureKPa(spec, 100.0);
        double lethalFrag = radiusForFragIntensity(spec, 0.85);
        double thermalIgnite = radiusForThermalFluence(spec, THERMAL_IGNITION_ENTITY_J_CM2);
        double lethalOpen = Math.min(cap, Math.max(Math.max(lethalBlast, lethalFrag), fireballRadiusBlocks(spec)));

        double flashBlind = radiusForFlashIndex(spec, 1.0);
        double plumeH = plumeHeightBlocks(spec);
        double visualRange = Math.max(300.0, Math.min(1400.0, 140.0 * cbrtW * spec.worldScale()));

        return new BlastRadii(
                fireballRadiusBlocks(spec),
                craterRadiusSoil,
                craterDepthSoil,
                craterRadiusStone,
                craterDepthStone,
                heavyStruct,
                modStruct,
                lethalOpen,
                concussion,
                fragileGlass,
                Math.min(cap * 1.5, thermalIgnite),
                Math.min(1200.0, flashBlind),
                plumeH,
                visualRange
        );
    }

    /**
     * How far off (blocks) the fire and the cloud can still be made out. For the picture only: what is felt and
     * heard ends at {@link BlastRadii#visualRange} or before.
     */
    public static double sightRangeBlocks(BlastSpec spec) {
        return Math.max(300.0, Math.min(6000.0, 400.0 * spec.cubeRootMass() * spec.worldScale()));
    }

    /** Binary search for the open-air radius (blocks) where peak overpressure equals {@code targetKPa}. */
    public static double radiusForOverpressureKPa(BlastSpec spec, double targetKPa) {
        if (peakOverpressureKPa(spec, 0.5) < targetKPa) {
            return 0.0;
        }
        double lo = 0.5;
        double hi = Math.max(64.0, 60.0 * spec.cubeRootMass() * spec.worldScale());
        while (peakOverpressureKPa(spec, hi) > targetKPa && hi < 20_000.0) {
            hi *= 2.0;
        }
        for (int i = 0; i < 32; i++) {
            double mid = 0.5 * (lo + hi);
            if (peakOverpressureKPa(spec, mid) >= targetKPa) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Binary search for open-air radius (blocks) where fragmentation intensity hits {@code target}. */
    public static double radiusForFragIntensity(BlastSpec spec, double target) {
        if (spec.profile().fragDensity() <= 0.0 || fragmentationIntensity(spec, 0.5) < target) {
            return 0.0;
        }
        double lo = 0.5;
        double hi = 2_000.0;
        for (int i = 0; i < 32; i++) {
            double mid = 0.5 * (lo + hi);
            if (fragmentationIntensity(spec, mid) >= target) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Binary search for direct-LOS radius (blocks) where thermal fluence hits {@code targetJPerCm2}. */
    public static double radiusForThermalFluence(BlastSpec spec, double targetJPerCm2) {
        if (spec.profile().thermalFraction() <= 0.0 || thermalFluenceJPerCm2(spec, 0.5) < targetJPerCm2) {
            return 0.0;
        }
        double lo = 0.5;
        double hi = 5_000.0;
        for (int i = 0; i < 32; i++) {
            double mid = 0.5 * (lo + hi);
            if (thermalFluenceJPerCm2(spec, mid) >= targetJPerCm2) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Binary search for direct-LOS radius (blocks) where optical flash index hits {@code target}. */
    public static double radiusForFlashIndex(BlastSpec spec, double target) {
        if (spec.profile().flashLuminosity() <= 0.0 || opticalFlashIndex(spec, 1.0) < target) {
            return 0.0;
        }
        double lo = 1.0;
        double hi = 5_000.0;
        for (int i = 0; i < 32; i++) {
            double mid = 0.5 * (lo + hi);
            if (opticalFlashIndex(spec, mid) >= target) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static double geometryOverpressureMultiplier(BlastSpec spec, double z) {
        double cbrtW = spec.cubeRootMass();
        return switch (spec.burstGeometry()) {
            case BurstGeometry.Surface() -> 1.0;
            case BurstGeometry.Airburst(double h) -> {
                double hs = blocksToMeters(spec, h) / cbrtW;
                // Mach-stem reinforcement peaks at scaled height ~1.2-1.8 in the mid/far field
                double heightFactor = Math.exp(-Math.pow((hs - 1.4) / 1.4, 2.0));
                double fieldRamp = Math.min(1.0, Math.max(0.0, (z - 1.2) / 2.5));
                yield 1.0 + 0.38 * heightFactor * fieldRamp;
            }
            case BurstGeometry.Subsurface(double d) -> {
                double ds = blocksToMeters(spec, d) / cbrtW;
                yield 1.0 / (1.0 + 1.8 * ds * ds);
            }
        };
    }
}
