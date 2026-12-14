package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Purely client-side deterministic simulation of one detonation's visual &amp; acoustic evolution.
 *
 * <p>Continuous smoke, mushroom clouds, base surges, Wilson collars, napalm billows, and heavy
 * sinking poison gas are raymarched as true 3D volumetric fields in {@code blast.fsh} using the
 * smoothly interpolated parameters driven here. Lightweight world-space particles handle crisp
 * rising firestorm embers and White Phosphorus smoke ribbons.
 */
final class ClientBlastInstance {

    enum PuffKind {
        EMBER,
        WP_SMOKE
    }

    static final class CloudPuff {
        double x, y, z;
        double prevX, prevY, prevZ;
        double vx, vy, vz;
        final float spinAngle;
        final float spinSpeed;
        final float startSize;
        final float maxSize;
        final float shadeVariation;
        final PuffKind kind;
        int age;
        final int maxAge;
        float r, g, b, emissive;

        CloudPuff(double x, double y, double z,
                  float startSize, float maxSize, int maxAge, PuffKind kind, Random rng) {
            this.x = this.prevX = x;
            this.y = this.prevY = y;
            this.z = this.prevZ = z;
            this.startSize = startSize;
            this.maxSize = maxSize;
            this.maxAge = Math.max(10, maxAge);
            this.kind = kind;
            this.spinAngle = rng.nextFloat() * (float) (Math.PI * 2.0);
            this.spinSpeed = (rng.nextFloat() - 0.5f) * 0.014f;
            this.shadeVariation = 0.86f + rng.nextFloat() * 0.22f;
        }

        float size(float partialTick) {
            float t = Math.min(1.0f, (age + partialTick) / maxAge);
            return startSize + (maxSize - startSize) * (float) Math.sqrt(t);
        }

        float alpha(float partialTick, float globalFade) {
            float t = Math.min(1.0f, (age + partialTick) / maxAge);
            float fadeIn = Math.min(1.0f, t * 8.0f);
            float fadeOut = 1.0f - t * t;
            float base = kind == PuffKind.EMBER ? 0.96f : 0.82f;
            return Math.max(0.0f, base * fadeIn * fadeOut * globalFade);
        }
    }

    static final int TERRAIN_GRID_SIZE = 64;
    static final float TERRAIN_HEIGHT_RANGE = 48.0f;

    final int blastId;
    final BlastSpec spec;
    final BlastRadii radii;
    final float dustR, dustG, dustB;
    final Random rng;

    final List<CloudPuff> puffs = new ArrayList<>();
    final List<IncendiaryPlanner.WpStreamer> wpStreamers;

    int ageTicks = 0;
    final int maxAgeTicks;
    final double plumeScale;
    final boolean isTinyBurst;
    final boolean isMushroomScale;
    final boolean isNuclear;
    final boolean containedUnderground;
    final boolean maritimeSteam;
    final boolean highAltEmp;
    final double groundY;
    final double actualHeightAboveGround;
    final float terrainHalfSpan;
    final byte[] terrainHeightBytes;
    final float minTerrainDrop;

    // Smoothly interpolated volumetric torus/plume geometry
    double torusCenterY, prevTorusCenterY;
    double torusMajorR, prevTorusMajorR;
    double torusMinorR, prevTorusMinorR;
    double coreHeat, prevCoreHeat;

    double shockwaveRadius = 0.0, prevShockwaveRadius = 0.0;
    final double shockwaveMaxRadius;
    boolean playedDelayedAudio = false;

    ClientBlastInstance(BlastDetonatePayload payload) {
        this.blastId = payload.blastId();
        this.spec = reconstructSpec(payload);
        this.radii = BlastPhysics.characteristicRadii(spec);
        this.rng = new Random(payload.seed() ^ 0x4F56_5052L);

        byte flags = payload.visualFlags();
        this.containedUnderground = (flags & BlastDetonatePayload.FLAG_CONTAINED_UNDERGROUND) != 0;
        this.maritimeSteam = (flags & BlastDetonatePayload.FLAG_MARITIME_STEAM) != 0;
        this.highAltEmp = (flags & BlastDetonatePayload.FLAG_HIGH_ALT_EMP) != 0;

        // Sample actual terrain height below detonation so mid-air bursts (even using SURFACE preset while flying!)
        // never spawn a floating stem/base surge in thin air, while near-ground blasts anchor flush on terrain.
        double sampledGroundY = spec.origin().y();
        ClientLevel clientLevel = Minecraft.getInstance().level;
        if (clientLevel != null) {
            int bx = (int) Math.floor(spec.origin().x());
            int bz = (int) Math.floor(spec.origin().z());
            if (clientLevel.hasChunk(bx >> 4, bz >> 4)) {
                sampledGroundY = clientLevel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            }
        }
        this.groundY = sampledGroundY;
        double geomH = spec.burstGeometry() instanceof BurstGeometry.Airburst(double h) ? h : 0.0;
        this.actualHeightAboveGround = Math.max(geomH, Math.max(0.0, spec.origin().y() - sampledGroundY));

        if (maritimeSteam) {
            this.dustR = 0.93f;
            this.dustG = 0.96f;
            this.dustB = 0.99f;
        } else {
            int rgb = payload.dustColorRgb();
            this.dustR = ((rgb >> 16) & 0xFF) / 255.0f;
            this.dustG = ((rgb >> 8) & 0xFF) / 255.0f;
            this.dustB = (rgb & 0xFF) / 255.0f;
        }

        double cbrtW = spec.cubeRootMass();
        this.plumeScale = Math.max(0.28, Math.min(9.5, 0.22 * cbrtW * spec.worldScale() * 1.45));
        this.isNuclear = spec.profile().doubleFlash();
        this.isTinyBurst = spec.profile().plumeStyle() == BlastProfile.PlumeStyle.CONVENTIONAL_HE
                && spec.energyMJ() < 12.0;
        this.isMushroomScale = spec.profile().plumeStyle() == BlastProfile.PlumeStyle.NUCLEAR_MUSHROOM
                || (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.CONVENTIONAL_HE && spec.energyMJ() >= 350.0);

        int baseLife;
        if (containedUnderground) {
            baseLife = 100;
        } else if (highAltEmp) {
            baseLife = 280; // 14s bright upper-atmosphere EMP aurora
        } else if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.TOXIC_MIST) {
            baseLife = 460;
        } else if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.WHITE_PHOSPHORUS_RAIN) {
            baseLife = 300;
        } else if (isTinyBurst) {
            baseLife = 46; // ~2.3s crisp pop
        } else if (!isMushroomScale) {
            baseLife = (int) Math.round(130.0 + 70.0 * plumeScale);
        } else {
            baseLife = (int) Math.round(220.0 + 185.0 * Math.pow(plumeScale, 0.80));
        }
        this.maxAgeTicks = Math.min(1650, baseLife);

        this.torusCenterY = this.prevTorusCenterY = Math.max(1.5, radii.fireballRadius() * 0.75);
        this.torusMajorR = this.prevTorusMajorR = Math.max(1.2, radii.fireballRadius() * 0.65);
        this.torusMinorR = this.prevTorusMinorR = torusMajorR * 0.48;
        boolean coldDust = spec.profile().plumeStyle() == BlastProfile.PlumeStyle.KINETIC_DUST;
        this.coreHeat = this.prevCoreHeat = coldDust ? 0.0 : 1.0;

        this.shockwaveMaxRadius = highAltEmp
                ? Math.max(180.0, Math.min(480.0, BlastPhysics.empRadiusBlocks(spec)))
                : Math.max(10.0, Math.min(360.0, radii.fragileGlassRadius() * 1.15));

        // Bake a smoothed 64x64 local terrain heightfield once on spawn (<0.2 ms) so base surge dust,
        // napalm smoke, and heavy sinking poison gas hug slopes and flow downhill into valleys!
        this.terrainHalfSpan = switch (volumetricStyle()) {
            case 1 -> (float) Math.max(42.0, Math.min(120.0, radii.fireballRadius() * 7.5));
            case 3 -> 36.0f;
            case 2 -> 34.0f;
            default -> 28.0f;
        };
        float[] dropOut = {0.0f};
        this.terrainHeightBytes = bakeSmoothedTerrainHeightmap(clientLevel, dropOut);
        this.minTerrainDrop = dropOut[0];

        if (!containedUnderground && !highAltEmp
                && spec.profile().plumeStyle() == BlastProfile.PlumeStyle.WHITE_PHOSPHORUS_RAIN) {
            double wx = (((spec.seed() & 0xFF) / 255.0) - 0.5) * 1.6;
            double wz = ((((spec.seed() >> 8) & 0xFF) / 255.0) - 0.5) * 1.6;
            this.wpStreamers = IncendiaryPlanner.planWhitePhosphorusRain(spec, new Vec3(wx, 0.0, wz));
        } else {
            this.wpStreamers = List.of();
        }

        if (!containedUnderground) {
            triggerInitialAmbientFlash();
        }
        if (!containedUnderground && !highAltEmp) {
            spawnInitialEmbers();
        }
        if (clientLevel != null) {
            checkDelayedAcousticArrival(clientLevel);
        }
    }

    /**
     * Volumetric shader regime ID passed to {@code blast.fsh}:
     * {@code -1 = none}, {@code 0 = dust column/pop}, {@code 1 = mushroom cloud},
     * {@code 2 = napalm oily smoke}, {@code 3 = heavy sinking toxic gas},
     * {@code 4 = high-altitude EMP}, {@code 5 = WP overhead burst}.
     */
    int volumetricStyle() {
        if (containedUnderground) {
            return -1;
        }
        if (highAltEmp) {
            return 4;
        }
        return switch (spec.profile().plumeStyle()) {
            case TOXIC_MIST, TACTICAL_SMOKE -> 3;
            case NAPALM_OILY -> 2;
            case WHITE_PHOSPHORUS_RAIN -> 5;
            case NUCLEAR_MUSHROOM -> 1;
            case KINETIC_DUST -> 0;
            case CONVENTIONAL_HE -> isMushroomScale ? 1 : 0;
        };
    }

    boolean hasSurfaceContact() {
        double contactLimit = Math.max(3.5, radii.fireballRadius() * 0.72);
        return actualHeightAboveGround <= contactLimit;
    }

    /** World Y anchor for volumetric clouds: flush with terrain when grounded or heavy sinking gas, burst Y in mid-air. */
    double volumetricOriginY() {
        if (highAltEmp) {
            return spec.origin().y();
        }
        if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.TOXIC_MIST && actualHeightAboveGround <= 24.0) {
            return groundY;
        }
        if (hasSurfaceContact() && actualHeightAboveGround > 0.1 && actualHeightAboveGround <= 10.0) {
            return groundY;
        }
        return spec.origin().y();
    }

    float interpTorusCenterY(float pt) { return (float) (prevTorusCenterY + (torusCenterY - prevTorusCenterY) * pt); }
    float interpTorusMajorR(float pt) { return (float) (prevTorusMajorR + (torusMajorR - prevTorusMajorR) * pt); }
    float interpTorusMinorR(float pt) { return (float) (prevTorusMinorR + (torusMinorR - prevTorusMinorR) * pt); }
    float interpCoreHeat(float pt) { return (float) (prevCoreHeat + (coreHeat - prevCoreHeat) * pt); }
    float interpShockwaveRadius(float pt) { return (float) (prevShockwaveRadius + (shockwaveRadius - prevShockwaveRadius) * pt); }

    boolean tick(ClientLevel level) {
        ageTicks++;
        if (ageTicks > maxAgeTicks && puffs.isEmpty()) {
            return true;
        }

        prevTorusCenterY = torusCenterY;
        prevTorusMajorR = torusMajorR;
        prevTorusMinorR = torusMinorR;
        prevCoreHeat = coreHeat;
        prevShockwaveRadius = shockwaveRadius;

        double ageSeconds = ageTicks / BlastPhysics.TICKS_PER_SECOND;
        if (highAltEmp) {
            shockwaveRadius = BlastPhysics.SPEED_OF_SOUND_M_S * 1.15 * ageSeconds;
        } else if (containedUnderground) {
            shockwaveRadius = BlastPhysics.SPEED_OF_SOUND_M_S * 1.8 * ageSeconds;
        } else {
            // Exact closed-form match to BlastPhysics.shockwaveArrivalTicks on the server!
            shockwaveRadius = BlastPhysics.shockwaveRadiusBlocks(spec, ageSeconds);
        }
        checkDelayedAcousticArrival(level);

        if (containedUnderground || highAltEmp) {
            return ageTicks > maxAgeTicks;
        }

        double lifeFrac = Math.min(1.0, (double) ageTicks / maxAgeTicks);
        double simRate = lifeFrac < 0.45 ? 1.0 : Math.max(0.0, 1.0 - (lifeFrac - 0.45) / 0.45);
        double targetHeight = Math.max(6.0, radii.plumeHeight() * 0.80);
        double sqrtScale = Math.sqrt(plumeScale);

        double maxRisePerTick = 0.16 + 0.13 * sqrtScale;
        double desiredRise = (targetHeight - torusCenterY) * 0.0055 * (0.25 + 0.75 * simRate);
        torusCenterY += Math.max(0.0, Math.min(maxRisePerTick, desiredRise));
        torusMajorR += (0.016 * sqrtScale + 0.004 * Math.sqrt(torusCenterY)) * simRate;
        torusMinorR = torusMajorR * 0.48;
        if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.KINETIC_DUST) {
            coreHeat = 0.0;
        } else {
            coreHeat = Math.max(0.0, Math.pow(1.0 - Math.min(1.0, lifeFrac * 1.45), 1.6));
        }

        if (ageTicks <= maxAgeTicks * 0.55) {
            emitEmbersAndWpTrails(simRate);
        }
        updatePuffs();

        return ageTicks > maxAgeTicks && puffs.isEmpty();
    }

    float globalFade(float partialTick) {
        float t = (ageTicks + partialTick) / maxAgeTicks;
        if (t <= 0.72f) {
            return 1.0f;
        }
        return Math.max(0.0f, 1.0f - (t - 0.72f) / 0.28f);
    }

    float skyGlowStrength(float partialTick) {
        if (containedUnderground) {
            return 0.0f;
        }
        float ageSec = (ageTicks + partialTick) / 20.0f;
        if (highAltEmp) {
            if (ageSec <= 3.5f) {
                return 0.94f + 0.06f * (float) Math.sin(ageSec * 7.0);
            }
            return (float) Math.max(0.0, Math.exp(-(ageSec - 3.5f) * 0.24f));
        }
        double lum = spec.profile().flashLuminosity();
        if (lum <= 0.05) {
            return 0.0f;
        }
        float yieldBoost = (float) Math.min(1.0, 0.36 + 0.16 * Math.log1p(spec.tntEquivalentKg()));
        if (isNuclear) {
            float p1 = (float) Math.exp(-Math.pow((ageSec - 0.05f) / 0.08f, 2.0));
            float p2 = (float) Math.exp(-Math.pow((ageSec - 0.45f) / 0.65f, 2.0)) * 0.95f;
            float tail = (float) Math.exp(-ageSec * 0.45f) * 0.35f;
            return Math.min(1.0f, Math.max(Math.max(p1, p2), tail));
        }
        return (float) (yieldBoost * Math.min(1.15, lum) * Math.exp(-ageSec * (1.35 / Math.pow(plumeScale, 0.25))));
    }

    float fireballStrength(float partialTick) {
        if (containedUnderground
                || spec.profile().plumeStyle() == BlastProfile.PlumeStyle.KINETIC_DUST
                || spec.profile().flashLuminosity() <= 0.01) {
            return 0.0f;
        }
        float ageSec = (ageTicks + partialTick) / 20.0f;
        if (highAltEmp) {
            if (ageSec <= 2.8f) {
                return 1.0f;
            }
            float fade = (ageSec - 2.8f) / 5.7f;
            return fade >= 1.0f ? 0.0f : (1.0f - fade * fade);
        }
        float durationSec = (float) (isNuclear ? 6.5 : (isTinyBurst ? 0.22 : (0.50 + 0.50 * plumeScale)));
        if (ageSec >= durationSec) {
            return 0.0f;
        }
        float t = ageSec / durationSec;
        return (1.0f - t * t);
    }

    double currentFireballRadius(float partialTick) {
        float ageSec = (ageTicks + partialTick) / 20.0f;
        double maxR = Math.max(1.2, radii.fireballRadius() * 1.15);
        double growRate = isNuclear ? 2.4 : 6.5;
        return maxR * (1.0 - Math.exp(-ageSec * growRate));
    }

    private void triggerInitialAmbientFlash() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
        double dist = spec.origin().distanceTo(new Vec3(cam.x, cam.y, cam.z));
        if (highAltEmp) {
            double empR = Math.max(200.0, BlastPhysics.empRadiusBlocks(spec));
            if (dist < empR * 1.25) {
                float strength = (float) Math.max(0.22, Math.min(0.64, 0.68 * (1.0 - dist / (empR * 1.35))));
                ClientTraumaState.addEmpSkyFlash(strength);
            }
            return;
        }
        double flashIdx = BlastPhysics.opticalFlashIndex(spec, dist);
        if (flashIdx > 0.008) {
            float ambient = (float) Math.min(0.60, Math.sqrt(flashIdx) * 0.24);
            ClientTraumaState.addAmbientFlash(ambient, isNuclear);
        }
    }

    private void checkDelayedAcousticArrival(ClientLevel level) {
        if (playedDelayedAudio) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
        double dist = spec.origin().distanceTo(new Vec3(cam.x, cam.y, cam.z));
        if (shockwaveRadius < dist && !(ageTicks == 0 && dist <= 2.0)) {
            return;
        }
        playedDelayedAudio = true;

        double audibleRange = com.conasg.overpressure.core.audio.BlastAudioSynthesizer
                .audibleRangeBlocks(spec, highAltEmp);
        if (dist > audibleRange) {
            return;
        }

        BlastProfile.FieldType ft = spec.profile().fieldType();
        boolean usesServerAcoustics = !containedUnderground && !highAltEmp
                && ft != BlastProfile.FieldType.NAPALM_FIRE
                && ft != BlastProfile.FieldType.WHITE_PHOSPHORUS
                && ft != BlastProfile.FieldType.TOXIC_GAS
                && ft != BlastProfile.FieldType.TACTICAL_SMOKE;

        // Standard explosive blasts are emitted server-side via AcousticsServer.emitExplosion (reaching
        // 1,000-3,500+ blocks with zero chunk loads, hardware EFX, SPR-hybrid reverb, and directional
        // cliff slap-back echoes). Specialized profiles route their bespoke PCM through Acoustics here.
        if (!usesServerAcoustics) {
            DynamicBlastAudio.playSpecialized(spec, dist, containedUnderground, highAltEmp);
        }

        float distFrac = (float) Math.min(1.0, dist / audibleRange);
        float distAtten = (float) Math.max(0.06, Math.pow(Math.max(0.0, 1.0 - distFrac), 1.35));
        if (containedUnderground) {
            float seismicRumble = (float) Math.min(0.68, distAtten * 0.36 * Math.log1p(plumeScale * 2.5));
            if (seismicRumble > 0.04f) {
                ClientTraumaState.addDistantShockwaveHit(seismicRumble);
            }
            return;
        }
        if (highAltEmp) {
            return;
        }
        if (ft == BlastProfile.FieldType.NAPALM_FIRE || ft == BlastProfile.FieldType.WHITE_PHOSPHORUS) {
            return;
        }
        float rumble = (float) Math.min(0.45, distAtten * 0.14 * Math.log1p(plumeScale * 2.0));
        if (rumble > 0.04f) {
            ClientTraumaState.addDistantShockwaveHit(rumble);
        }
    }

    private void spawnInitialEmbers() {
        BlastProfile.PlumeStyle style = spec.profile().plumeStyle();
        if (style == BlastProfile.PlumeStyle.TOXIC_MIST
                || style == BlastProfile.PlumeStyle.WHITE_PHOSPHORUS_RAIN
                || style == BlastProfile.PlumeStyle.KINETIC_DUST
                || maritimeSteam) {
            return;
        }
        int emberCount = isNuclear ? 64 : (style == BlastProfile.PlumeStyle.NAPALM_OILY ? 48 : (isTinyBurst ? 14 : 32));
        double spread = Math.max(1.0, radii.fireballRadius() * 0.85);
        for (int i = 0; i < emberCount; i++) {
            float az = rng.nextFloat() * (float) (Math.PI * 2.0);
            double elev = 0.25 + rng.nextDouble() * 1.15;
            double speed = (0.18 + rng.nextDouble() * 0.42) * Math.sqrt(plumeScale);
            float sz = (float) (0.18 + rng.nextDouble() * 0.24 * Math.sqrt(plumeScale));
            int life = 28 + rng.nextInt(isNuclear ? 95 : 42);
            CloudPuff e = new CloudPuff(
                    spec.origin().x() + Math.cos(az) * rng.nextDouble() * spread,
                    spec.origin().y() + 0.4 + rng.nextDouble() * spread * 0.5,
                    spec.origin().z() + Math.sin(az) * rng.nextDouble() * spread,
                    sz, sz * 0.25f, life, PuffKind.EMBER, rng);
            e.vx = Math.cos(az) * Math.cos(elev) * speed;
            e.vy = Math.sin(elev) * speed * 1.25;
            e.vz = Math.sin(az) * Math.cos(elev) * speed;
            e.r = 1.0f;
            e.g = 0.62f + rng.nextFloat() * 0.34f;
            e.b = 0.14f + rng.nextFloat() * 0.16f;
            e.emissive = 1.0f;
            puffs.add(e);
        }
    }

    private void emitEmbersAndWpTrails(double simRate) {
        BlastProfile.PlumeStyle style = spec.profile().plumeStyle();

        // White phosphorus trailing white smoke along each falling incendiary streamer
        if (style == BlastProfile.PlumeStyle.WHITE_PHOSPHORUS_RAIN) {
            int maxPuffs = 260;
            double ageSec = ageTicks / 20.0;
            int stride = Math.max(1, wpStreamers.size() / 24);
            for (int i = (ageTicks % stride); i < wpStreamers.size() && puffs.size() < maxPuffs; i += stride) {
                IncendiaryPlanner.WpStreamer st = wpStreamers.get(i);
                if (ageTicks >= st.lifetimeTicks()) {
                    continue;
                }
                Vec3 pos = st.positionAt(ageSec);
                CloudPuff p = new CloudPuff(pos.x(), pos.y(), pos.z(),
                        0.65f, 2.8f, 85, PuffKind.WP_SMOKE, rng);
                p.vy = 0.028;
                p.r = 0.94f * p.shadeVariation;
                p.g = 0.96f * p.shadeVariation;
                p.b = 0.98f * p.shadeVariation;
                p.emissive = 0.0f;
                puffs.add(p);
            }
            return;
        }

        // Hot rising embers drawn up the stem of nuclear, heavy HE, and napalm firestorms
        if ((isNuclear || style == BlastProfile.PlumeStyle.NAPALM_OILY || isMushroomScale)
                && !maritimeSteam && puffs.size() < 120 && (ageTicks % 2) == 0) {
            int spawn = Math.max(1, (int) Math.round((isNuclear ? 3.5 : 2.0) * simRate));
            double stemR = Math.max(1.5, torusMajorR * 0.55);
            for (int i = 0; i < spawn; i++) {
                float az = rng.nextFloat() * 6.283f;
                double r = rng.nextDouble() * stemR;
                float sz = (float) (0.16 + rng.nextDouble() * 0.22 * Math.sqrt(plumeScale));
                CloudPuff e = new CloudPuff(
                        spec.origin().x() + Math.cos(az) * r,
                        spec.origin().y() + 0.5 + rng.nextDouble() * Math.min(8.0, torusCenterY * 0.3),
                        spec.origin().z() + Math.sin(az) * r,
                        sz, sz * 0.2f, 55 + rng.nextInt(55), PuffKind.EMBER, rng);
                e.vx = (rng.nextDouble() - 0.5) * 0.08;
                e.vz = (rng.nextDouble() - 0.5) * 0.08;
                e.vy = 0.16 + rng.nextDouble() * 0.18 * Math.sqrt(plumeScale);
                e.r = 1.0f;
                e.g = 0.45f + rng.nextFloat() * 0.45f;
                e.b = 0.08f + rng.nextFloat() * 0.14f;
                e.emissive = 1.0f;
                puffs.add(e);
            }
        }
    }

    private void updatePuffs() {
        Iterator<CloudPuff> it = puffs.iterator();
        while (it.hasNext()) {
            CloudPuff p = it.next();
            p.age++;
            if (p.age >= p.maxAge) {
                it.remove();
                continue;
            }
            p.prevX = p.x;
            p.prevY = p.y;
            p.prevZ = p.z;
            p.x += p.vx;
            p.y += p.vy;
            p.z += p.vz;
            if (p.kind == PuffKind.EMBER) {
                p.vx = p.vx * 0.96 + (rng.nextDouble() - 0.5) * 0.015;
                p.vz = p.vz * 0.96 + (rng.nextDouble() - 0.5) * 0.015;
                p.vy = p.vy * 0.985 - 0.004;
            } else {
                p.vx *= 0.96;
                p.vz *= 0.96;
                p.vy *= 0.97;
            }
        }
    }

    private byte[] bakeSmoothedTerrainHeightmap(ClientLevel level, float[] minDropOut) {
        int n = TERRAIN_GRID_SIZE;
        byte[] encoded = new byte[n * n];
        if (level == null || containedUnderground || highAltEmp) {
            java.util.Arrays.fill(encoded, (byte) 128);
            minDropOut[0] = 0.0f;
            return encoded;
        }

        double ox = spec.origin().x();
        double oz = spec.origin().z();
        double refY = volumetricOriginY();
        float[] grid = new float[n * n];
        float[] tmp = new float[n * n];

        for (int tz = 0; tz < n; tz++) {
            double wz = oz + (((tz + 0.5) / n) * 2.0 - 1.0) * terrainHalfSpan;
            int iz = (int) Math.floor(wz);
            for (int tx = 0; tx < n; tx++) {
                double wx = ox + (((tx + 0.5) / n) * 2.0 - 1.0) * terrainHalfSpan;
                int ix = (int) Math.floor(wx);
                float rel = 0.0f;
                if (level.hasChunk(ix >> 4, iz >> 4)) {
                    int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz);
                    rel = (float) Math.max(-TERRAIN_HEIGHT_RANGE, Math.min(TERRAIN_HEIGHT_RANGE, h - refY));
                }
                grid[tz * n + tx] = rel;
            }
        }

        // Two lightweight 3x3 box-blur passes turn jagged 1-block outcrops into smooth flowing terrain slopes
        for (int pass = 0; pass < 2; pass++) {
            for (int z = 0; z < n; z++) {
                int z0 = Math.max(0, z - 1);
                int z1 = Math.min(n - 1, z + 1);
                for (int x = 0; x < n; x++) {
                    int x0 = Math.max(0, x - 1);
                    int x1 = Math.min(n - 1, x + 1);
                    float sum = 0.0f;
                    int cnt = 0;
                    for (int zz = z0; zz <= z1; zz++) {
                        int row = zz * n;
                        for (int xx = x0; xx <= x1; xx++) {
                            sum += grid[row + xx];
                            cnt++;
                        }
                    }
                    tmp[z * n + x] = sum / cnt;
                }
            }
            System.arraycopy(tmp, 0, grid, 0, n * n);
        }

        float minDrop = 0.0f;
        for (int i = 0; i < n * n; i++) {
            float rel = grid[i];
            if (rel < minDrop) {
                minDrop = rel;
            }
            float norm = (rel / TERRAIN_HEIGHT_RANGE) * 0.5f + 0.5f;
            int b = Math.max(0, Math.min(255, Math.round(norm * 255.0f)));
            encoded[i] = (byte) b;
        }
        minDropOut[0] = Math.max(-TERRAIN_HEIGHT_RANGE, minDrop);
        return encoded;
    }

    private static BlastSpec reconstructSpec(BlastDetonatePayload p) {
        BurstGeometry geom = switch (p.burstType()) {
            case BlastDetonatePayload.BURST_AIRBURST -> BurstGeometry.airburst(p.burstHeightOrDepth());
            case BlastDetonatePayload.BURST_SUBSURFACE -> BurstGeometry.subsurface(p.burstHeightOrDepth());
            default -> BurstGeometry.SURFACE;
        };
        BlastProfile profile = switch (p.profileId()) {
            case "frag_bomblet" -> BlastProfile.FRAG_BOMBLET;
            case "bunker_buster" -> BlastProfile.BUNKER_BUSTER;
            case "thermobaric" -> BlastProfile.THERMOBARIC;
            case "kinetic_impact" -> BlastProfile.KINETIC_IMPACT;
            case "napalm" -> BlastProfile.NAPALM;
            case "white_phosphorus" -> BlastProfile.WHITE_PHOSPHORUS;
            case "toxic_gas" -> BlastProfile.TOXIC_GAS;
            case "tactical_nuclear" -> BlastProfile.TACTICAL_NUCLEAR;
            default -> BlastProfile.HIGH_EXPLOSIVE;
        };
        return BlastSpec.builder(p.x(), p.y(), p.z())
                .energyMJ(p.energyMJ())
                .worldScale(p.worldScale())
                .burstGeometry(geom)
                .profile(profile)
                .seed(p.seed())
                .build();
    }
}
