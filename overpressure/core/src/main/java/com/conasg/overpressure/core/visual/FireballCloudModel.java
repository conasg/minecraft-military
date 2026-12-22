package com.conasg.overpressure.core.visual;

import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.spec.BlastSpec;

/**
 * Closed-form, fully parametric visual timeline for a detonation's fireball and rising cloud.
 *
 * <p>Every output derives from the {@link BlastSpec} (yield, profile, residual fuel mass, geometry,
 * seed) and its {@link BlastRadii}, so any warhead family — bare HE, fuel-laden cruise/OWA strike,
 * thermobaric, napalm, kinetic, or nuclear — gets a physically grounded timeline without per-weapon art:
 * <ul>
 *   <li><b>Fireball radius &amp; duration</b>:
 *       <ul>
 *         <li>Pure HE: a flash and a fraction of a second of fire (~0.4–0.8 s at 50–450 kg) before the
 *             thrown earth and smoke swallow it.</li>
 *         <li>Residual hydrocarbon fuel ({@code spec.fuelMassKg() > 0}): a rolling orange fuel fireball
 *             ({@code D = 5.8 M^(1/3) m}) lasting ~1.4 s for a Shahed and ~2.5 s for a Storm Shadow.
 *             This is shorter than the full-size {@code 0.80 M^(1/3) s} because the world is scaled down.</li>
 *         <li>Nuclear plasma: Glasstone &amp; Dolan double-flash &amp; incandescent plasma climb
 *             (~12.5 s for 500 t, scaling with yield) transitioning into a long-lived glowing
 *             orange-red toroidal core inside the mushroom cap.</li>
 *       </ul>
 *   </li>
 *   <li><b>Temperature plateau</b>: actively burning hydrocarbon/afterburning flames maintain a
 *       bright diffusion-flame temperature plateau (~2000–2500 K) until fuel exhaustion rather than
 *       collapsing exponentially to dull brown halfway through the burn.</li>
 *   <li><b>Rising cap</b>: buoyant critically-damped rise to the stabilised height, entrainment
 *       widening, late-stage flattening/spreading, and toroidal circulation rate.</li>
 *   <li><b>Colour</b>: nuclear NO₂ reddish-brown tint phase before condensation whitens the cap.</li>
 * </ul>
 *
 * <p>Distances are in blocks relative to the volumetric origin; times in seconds since detonation.
 */
public final class FireballCloudModel {

    /** Snapshot of all visual parameters at one instant. */
    public record State(
            double capCenterY,
            double capMajorRadius,
            double capMinorRadius,
            double capFlatten,
            double rollAngleRad,
            double fireballRadius,
            double fireballCenterY,
            double fireballTemperatureK,
            double fireballLuminosity,
            double fireballTurbulence,
            double coreHeat,
            double soot,
            double no2Tint) {}

    /** Temperature the visible fire asymptotically cools toward (dull red, ~Draper point+). */
    public static final double COOL_TEMPERATURE_K = 950.0;

    private final boolean nuclear;
    private final boolean coldDust;
    private final boolean fuelAir;
    private final boolean mushroom;
    private final boolean surfaceContact;
    private final boolean fuelDominated;
    private final double lifetimeSec;
    private final double plumeScale;

    private final double fireballMaxR;
    private final double fireballGrowRate;
    private final double luminousDurationSec;
    private final double peakTemperatureK;
    private final double plateauTemperatureK;
    private final double soot;
    private final double baseTurbulence;

    private final double capStartY;
    private final double capTargetY;
    private final double capStartMajorR;
    private final double riseTau;
    private final double rollRate0;

    private FireballCloudModel(BlastSpec spec, BlastRadii radii, double plumeScale, double lifetimeSec,
                               boolean tinyBurst, boolean mushroom, boolean surfaceContact) {
        BlastProfile profile = spec.profile();
        BlastProfile.PlumeStyle style = profile.plumeStyle();
        this.nuclear = profile.doubleFlash();
        this.coldDust = style == BlastProfile.PlumeStyle.KINETIC_DUST || profile.flashLuminosity() <= 0.01;
        this.fuelAir = profile.isFuelAir();
        this.mushroom = mushroom;
        this.surfaceContact = surfaceContact;
        this.fuelDominated = !nuclear && (spec.fuelMassKg() > 5.0 || style == BlastProfile.PlumeStyle.NAPALM_OILY);
        this.lifetimeSec = Math.max(0.5, lifetimeSec);
        this.plumeScale = Math.max(0.1, plumeScale);

        double fbR = Math.max(0.5, radii.fireballRadius());
        // A fuel-air fireball is as big as the mist that feeds it, not as the charge
        this.fireballMaxR = Math.max(1.2, Math.max(fbR * 1.15,
                profile.isFuelAir() ? 0.62 * FuelAirField.mistReachBlocks(spec) : 0.0));
        // Fuel fireballs expand more buoyantly/slower than a bare supersonic HE flash; nuclear
        // plasma flashes out rapidly then climbs.
        this.fireballGrowRate = nuclear ? 2.6 : (fuelDominated ? 3.8 : 6.0);

        double thermalStretch = 1.0 + 1.2 * Math.max(0.0, profile.thermalFraction() - 0.1);
        double wKg = spec.tntEquivalentKg();
        double baseDuration;
        if (nuclear) {
            // Blazing incandescent plasma climb (~12.5 s for 500 t, longer for multi-kt yields),
            // staying brightly visible well past daylight flash-blindness recovery.
            baseDuration = clamp(12.5 * Math.pow(wKg / 500_000.0, 0.22), 9.0, 24.0);
        } else if (tinyBurst && spec.fuelMassKg() <= 0.0) {
            baseDuration = 0.45;
        } else {
            // Bare HE burns out almost at once: ~0.4 s (50 kg) .. ~0.8 s (450 kg)
            double heDur = Math.max(0.30, 0.11 * Math.pow(wKg, 0.32)) * thermalStretch;
            // Leftover airframe fuel rolls on for longer: ~1.3 s for 45 kg (Shahed), ~2.2 s for 240 kg (Storm Shadow)
            double fuelDur = spec.fuelMassKg() > 0.0 ? 0.36 * Math.cbrt(spec.fuelMassKg()) : 0.0;
            if (profile.isFuelAir()) {
                fuelDur = Math.max(fuelDur, 0.30 * Math.cbrt(wKg)); // the warhead is mostly fuel
            }
            baseDuration = Math.max(heDur, fuelDur + 0.35 * heDur);
        }
        this.luminousDurationSec = baseDuration;

        this.soot = sootFor(profile, spec.fuelMassKg());
        double lum = Math.min(2.0, Math.max(0.0, profile.flashLuminosity()));
        if (nuclear) {
            this.peakTemperatureK = 8500.0;
            this.plateauTemperatureK = 5400.0;
        } else if (style == BlastProfile.PlumeStyle.NAPALM_OILY) {
            // Oily gel pool deflagration: cooler rich orange flame (~1850-2250 K) under heavy black soot.
            this.peakTemperatureK = 2250.0;
            this.plateauTemperatureK = 1850.0;
        } else {
            // Initial detonation flash is hotter (~2900-3600 K), settling onto a bright turbulent
            // diffusion-flame plateau (~2150-2550 K for HE/fuel, hotter for thermobaric).
            this.peakTemperatureK = (2650.0 + 950.0 * lum) * (1.0 - 0.22 * soot);
            this.plateauTemperatureK = (2050.0 + 420.0 * lum) * (1.0 - 0.18 * soot);
        }
        // Nuclear plasma begins as a razor-crisp radiative sphere; chemical/fuel fireballs boil immediately.
        this.baseTurbulence = nuclear ? 0.04 : 0.72;

        this.capStartY = Math.max(1.5, fbR * 0.72);
        this.capTargetY = Math.max(capStartY + 2.0, Math.max(6.0, radii.plumeHeight() * 0.80));
        this.capStartMajorR = Math.max(1.2, fbR * 0.65);

        // Critically-damped buoyant rise: peak speed (at t = tau) is rise/tau/e.
        double sqrtScale = Math.sqrt(this.plumeScale);
        double maxRiseBlocksPerSec = (0.16 + 0.13 * sqrtScale) * 20.0;
        double rise = capTargetY - capStartY;
        this.riseTau = Math.max(0.14 * this.lifetimeSec, rise / (Math.E * maxRiseBlocksPerSec));
        this.rollRate0 = 0.95 / Math.max(0.6, sqrtScale);
    }

    /**
     * @param plumeScale     client plume scale (yield/worldScale-derived; see ClientBlastInstance)
     * @param lifetimeSec    visual lifetime of the cloud in seconds
     * @param tinyBurst      sub-12 MJ conventional pop
     * @param mushroom       whether the cloud renders as a mushroom (nuclear or very large HE)
     * @param surfaceContact whether the fireball touches the ground (hemispherical surface burst)
     */
    public static FireballCloudModel of(BlastSpec spec, BlastRadii radii, double plumeScale, double lifetimeSec,
                                        boolean tinyBurst, boolean mushroom, boolean surfaceContact) {
        return new FireballCloudModel(spec, radii, plumeScale, lifetimeSec, tinyBurst, mushroom, surfaceContact);
    }

    /** Soot opacity weight by profile & fuel load: oily incendiaries are blackest, nuclear is nearly soot-free. */
    static double sootFor(BlastProfile profile, double fuelMassKg) {
        double base = switch (profile.plumeStyle()) {
            case NUCLEAR_MUSHROOM -> 0.08;
            case NAPALM_OILY -> 0.82;
            case CONVENTIONAL_HE -> clamp(0.58 - profile.thermalFraction(), 0.25, 0.56);
            case WHITE_PHOSPHORUS_RAIN -> 0.15;
            case KINETIC_DUST, TOXIC_MIST, TACTICAL_SMOKE -> 0.0;
        };
        // Burning aviation kerosene / petrol produces iconic rich black curling smoke around the orange fireball.
        if (fuelMassKg > 5.0 && profile.plumeStyle() == BlastProfile.PlumeStyle.CONVENTIONAL_HE) {
            base = Math.min(0.68, base + 0.14);
        }
        return base;
    }

    public State sample(double ageSec) {
        double t = Math.max(0.0, ageSec);

        // --- Rising cap ---
        double x = t / riseTau;
        double riseFrac = 1.0 - (1.0 + x) * Math.exp(-x);
        double capY = capStartY + (capTargetY - capStartY) * riseFrac;
        double risen = capY - capStartY;
        double majorR = capStartMajorR + (0.14 + 0.10 * riseFrac) * risen;
        double minorR = majorR * 0.48;
        double flatten = mushroom ? 0.45 * smoothstep(0.55, 1.0, riseFrac) : 0.0;

        // Integral of rollRate0 * (1 - 0.75 * riseFrac(t)) dt, closed form.
        double riseIntegral = riseTau * (x - (2.0 - (2.0 + x) * Math.exp(-x)));
        double rollAngle = rollRate0 * (t - 0.75 * riseIntegral);

        // --- Fireball ---
        double fbRadius = fireballMaxR * (1.0 - Math.exp(-t * fireballGrowRate));
        double luminosity = 0.0;
        if (!coldDust && t < luminousDurationSec) {
            double u = t / luminousDurationSec;
            // Broad combustion plateau (still ~87% bright at half-life, ~66% at 70%), then smooth burnout.
            luminosity = 1.0 - u * u * u;
        }
        double temperature = coldDust ? 0.0 : temperatureAt(t);
        double turbulence = baseTurbulence + (1.0 - baseTurbulence)
                * smoothstep(0.08 * luminousDurationSec, 0.65 * luminousDurationSec, t);

        double fbCenterY;
        if (nuclear || mushroom) {
            // The rising fireball IS the vortex ring: it climbs and rolls up into the mushroom cap.
            fbCenterY = capY;
        } else if (surfaceContact) {
            // Hemispherical ground dome that lifts off buoyantly as it burns out into a rising smoke puff.
            double u = Math.min(1.0, t / luminousDurationSec);
            fbCenterY = fbRadius * (0.48 + 0.62 * Math.pow(u, 1.4)) + 0.35 * risen;
        } else {
            fbCenterY = 0.35 * risen;
        }

        double lifeFrac = Math.min(1.0, t / lifetimeSec);
        // Nuclear toroidal core stays visibly glowing orange-red deep into the cloud's climb (~65% of lifetime).
        double heatRate = nuclear ? 1.05 : 1.35;
        double coreHeat = coldDust ? 0.0 : Math.pow(1.0 - Math.min(1.0, lifeFrac * heatRate), 1.45);

        double no2 = 0.0;
        if (nuclear) {
            double d = luminousDurationSec;
            no2 = smoothstep(0.55 * d, 1.35 * d, t) * (1.0 - smoothstep(2.8 * d, 6.0 * d, t))
                    * clamp(0.4 + 0.2 * plumeScale, 0.0, 1.0);
        }

        return new State(capY, majorR, minorR, flatten, rollAngle,
                fbRadius, fbCenterY, temperature, luminosity, turbulence, coreHeat, soot, no2);
    }

    /** Blackbody colour temperature of the hottest visible fire at time {@code t}. */
    double temperatureAt(double t) {
        double u = t / luminousDurationSec;
        if (nuclear) {
            // Prompt shock-heated spike (~8500 K) -> brief thermal minimum dip (~0.12 s, double flash) ->
            // sustained incandescent plasma climb cooling gradually from ~6800 K through white-gold
            // (~4500 K) and blazing orange (~2400 K) down toward the glowing ember cap (~1100 K).
            double plasmaCool = Math.exp(-0.95 * u);
            double burnout = 1.0 - 0.55 * smoothstep(0.65, 1.35, u);
            double temp = COOL_TEMPERATURE_K + (peakTemperatureK - COOL_TEMPERATURE_K) * plasmaCool * burnout;
            double dip = Math.exp(-Math.pow((t - 0.12) / 0.06, 2.0));
            return temp * (1.0 - 0.38 * dip);
        }
        // Chemical / hydrocarbon fireball: sharp prompt flash decays quickly to the steady turbulent
        // diffusion-flame temperature plateau, then drops off cleanly during burnout (u > 0.65).
        double flashBonus = (peakTemperatureK - plateauTemperatureK) * Math.exp(-u / 0.16);
        double activeFlame = plateauTemperatureK + flashBonus;
        double burnout = 1.0 - smoothstep(0.60, 1.25, u);
        return COOL_TEMPERATURE_K + (activeFlame - COOL_TEMPERATURE_K) * burnout;
    }

    public double luminousDurationSec() { return luminousDurationSec; }
    /** Fireball radius once fully expanded. */
    public double fireballMaxRadius() { return fireballMaxR; }
    /** Size of the thrown earth and ground dust: a fuel-air burst digs far less than its fire suggests. */
    public double earthRadius() { return fuelAir ? fireballMaxR * 0.55 : fireballMaxR; }
    public double peakTemperatureK() { return peakTemperatureK; }
    public double soot() { return soot; }
    public double capTargetY() { return capTargetY; }
    public boolean nuclear() { return nuclear; }

    private static double smoothstep(double e0, double e1, double v) {
        double k = clamp((v - e0) / (e1 - e0), 0.0, 1.0);
        return k * k * (3.0 - 2.0 * k);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
