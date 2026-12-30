package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.physics.BlastWindField;
import com.conasg.overpressure.core.physics.GroundRumbleModel;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.sim.ThermitePiece;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.visual.FireballCloudModel;
import com.conasg.overpressure.mc.world.ThermiteSurroundings;
import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;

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
 * rising firestorm embers and Magnesium Thermite smoke ribbons.
 */
final class ClientBlastInstance {

    enum PuffKind {
        EMBER,
        /** Thrown clod or fragment on a ballistic arc. */
        DEBRIS,
        /** Smoke left behind by a falling streamer or a fragment. */
        SMOKE_TRAIL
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
        boolean smoking;
        /** Whether it hangs over a fire, which lights it. */
        boolean byFire;
        /** How thick it is, up to 1. */
        float thick = 1.0f;
        int age;
        final int maxAge;
        float r, g, b;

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
            if (kind == PuffKind.DEBRIS) {
                return Math.min(1.0f, (1.0f - t) * 5.0f);
            }
            float base = kind == PuffKind.EMBER ? 0.96f : 0.82f;
            return Math.max(0.0f, base * thick * fadeIn * fadeOut * globalFade);
        }
    }

    static final int TERRAIN_GRID_SIZE = 64;
    static final float TERRAIN_HEIGHT_RANGE = 48.0f;
    /** Only HE stockpile-sized blasts (~20 t TNT) roll up into a mushroom; warheads throw earth and smoke. */
    private static final double HE_MUSHROOM_ENERGY_MJ = 84_000.0;
    private static final int MAX_DEBRIS_PUFFS = 700;
    private static final int SPLINTERS = 160;
    private static final double MOST_SPLINTER_REACH = 60;
    private static final int MOST_THERMITE_PUFFS = 1800;
    /** Blocks per tick squared; 20 blocks/s^2, matching the thrown earth in {@code blast.fsh}. */
    private static final double DEBRIS_GRAVITY = 0.05;

    final int blastId;
    final BlastSpec spec;
    final BlastRadii radii;
    final float dustR, dustG, dustB;
    final Random rng;

    final List<CloudPuff> puffs = new ArrayList<>();
    /** Burning pieces of magnesium thermite, in the air and on the ground. */
    final List<ThermitePiece> thermite = new ArrayList<>();
    private final boolean isThermite;
    private final boolean rains;
    /** Share of the pieces that are still in the air, and how far above the burst they are on average. */
    private final int pieces;
    private double glow;
    private double glowsAt;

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
    /** Pure-Java parametric fireball & cloud timeline (see {@link FireballCloudModel}). */
    final FireballCloudModel visualModel;
    /** Pure-Java Friedlander reversal & buoyant stem afterwind field (large blasts only). */
    final BlastWindField windField;
    /** Per-blast noise phase so no two clouds share the same billows. */
    final float noisePhase;

    // Smoothly interpolated volumetric torus/plume geometry
    double torusCenterY, prevTorusCenterY;
    double torusMajorR, prevTorusMajorR;
    double torusMinorR, prevTorusMinorR;
    double coreHeat, prevCoreHeat;

    double shockwaveRadius = 0.0, prevShockwaveRadius = 0.0;
    final double shockwaveMaxRadius;
    boolean playedDelayedAudio = false;
    private boolean checkedGroundRumble = false;

    ClientBlastInstance(BlastDetonatePayload payload) {
        this.blastId = payload.blastId();
        this.spec = reconstructSpec(payload);
        this.radii = BlastPhysics.characteristicRadii(spec);
        this.isThermite = spec.profile().plumeStyle() == BlastProfile.PlumeStyle.THERMITE_RAIN;
        this.rains = isThermite && IncendiaryPlanner.rains(spec);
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
            if (isLoaded(clientLevel, bx, bz)) {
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
                || (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.CONVENTIONAL_HE && spec.energyMJ() >= HE_MUSHROOM_ENERGY_MJ);

        int baseLife;
        if (containedUnderground) {
            baseLife = 100;
        } else if (highAltEmp) {
            baseLife = 280; // 14s bright upper-atmosphere EMP aurora
        } else if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.TOXIC_MIST) {
            baseLife = 460;
        } else if (spec.profile().plumeStyle() == BlastProfile.PlumeStyle.THERMITE_RAIN) {
            baseLife = 460;
        } else if (isTinyBurst) {
            baseLife = 46; // ~2.3s crisp pop
        } else if (!isMushroomScale) {
            baseLife = (int) Math.round(240.0 + 180.0 * Math.pow(plumeScale, 0.8));
        } else {
            baseLife = (int) Math.round(220.0 + 185.0 * Math.pow(plumeScale, 0.80));
        }
        this.pieces = Math.max(1, isThermite ? IncendiaryPlanner.planThermite(spec).size() : 1);
        this.maxAgeTicks = Math.min(1650, baseLife);

        this.visualModel = FireballCloudModel.of(spec, radii, plumeScale, maxAgeTicks / 20.0,
                isTinyBurst, isMushroomScale, hasSurfaceContact());
        this.windField = BlastWindField.of(spec, radii);
        this.noisePhase = (float) ((spec.seed() & 0xFFFF) / 65535.0 * 97.0);
        FireballCloudModel.State s0 = visualModel.sample(0.0);
        this.torusCenterY = this.prevTorusCenterY = s0.capCenterY();
        this.torusMajorR = this.prevTorusMajorR = s0.capMajorRadius();
        this.torusMinorR = this.prevTorusMinorR = s0.capMinorRadius();
        this.coreHeat = this.prevCoreHeat = s0.coreHeat();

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
                && spec.profile().plumeStyle() == BlastProfile.PlumeStyle.THERMITE_RAIN) {
            IncendiaryPlanner.planThermite(spec).forEach(plan -> thermite.add(new ThermitePiece(plan)));
            glow = 1.0;
        }

        if (!containedUnderground) {
            triggerInitialAmbientFlash();
        }
        if (!containedUnderground && !highAltEmp) {
            spawnInitialEmbers();
            spawnDebris();
        }
        if (clientLevel != null) {
            checkDelayedAcousticArrival();
        }
    }

    /**
     * Volumetric shader regime ID passed to {@code blast.fsh}:
     * {@code -1 = none}, {@code 0 = dust column/pop}, {@code 1 = mushroom cloud},
     * {@code 2 = napalm oily smoke}, {@code 3 = heavy sinking toxic gas},
     * {@code 4 = high-altitude EMP}, {@code 5 = thermite overhead burst}.
     */
    int volumetricStyle() {
        if (containedUnderground || (isThermite && ageTicks > maxAgeTicks)) {
            return -1;
        }
        if (highAltEmp) {
            return 4;
        }
        return switch (spec.profile().plumeStyle()) {
            case TOXIC_MIST, TACTICAL_SMOKE -> 3;
            case NAPALM_OILY -> 2;
            case THERMITE_RAIN -> 5;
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
        if (hasSurfaceContact() && actualHeightAboveGround > 0.1) {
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
        if (ageTicks > maxAgeTicks && puffs.isEmpty() && thermite.isEmpty()) {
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
        checkGroundRumbleArrival(level, ageSeconds);
        checkDelayedAcousticArrival();

        if (containedUnderground || highAltEmp) {
            return ageTicks > maxAgeTicks;
        }

        double lifeFrac = Math.min(1.0, (double) ageTicks / maxAgeTicks);
        double simRate = lifeFrac < 0.45 ? 1.0 : Math.max(0.0, 1.0 - (lifeFrac - 0.45) / 0.45);
        FireballCloudModel.State s = visualModel.sample(ageSeconds);
        torusCenterY = s.capCenterY();
        torusMajorR = s.capMajorRadius();
        torusMinorR = s.capMinorRadius();
        coreHeat = s.coreHeat();

        burnThermite(level);
        if (ageTicks == 1 && BlastProfile.FRAGMENTATION.id().equals(spec.profile().id())) {
            showerSplinters(level);
        }
        if (ageTicks <= maxAgeTicks * 0.55) {
            emitEmbers(simRate);
        }
        applyClientPlayerWind(level, ageSeconds);
        updatePuffs();

        return ageTicks > maxAgeTicks && puffs.isEmpty() && thermite.isEmpty();
    }

    /**
     * Applies the smooth 20 Hz negative-phase reversal &amp; buoyant stem afterwind directly to the
     * authoritative local player so WASD movement is preserved cleanly without server packet resets.
     */
    private void applyClientPlayerWind(ClientLevel level, double ageSeconds) {
        if (level == null || !windField.active() || ageSeconds > windField.durationSeconds()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive() || player.isSpectator()
                || player.getAbilities().flying || player.isPassenger()) {
            return;
        }
        Vec3 bodyPos = new Vec3(player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ());
        if (bodyPos.distanceTo(spec.origin()) > windField.maxRadiusBlocks()) {
            return;
        }
        // Shelter check: underground bases under a solid roof (no LOS, not at open doorway) feel zero surface wind!
        var from = new net.minecraft.world.phys.Vec3(spec.origin().x(), spec.origin().y() + 1.0, spec.origin().z());
        var to = new net.minecraft.world.phys.Vec3(player.getX(), player.getEyeY(), player.getZ());
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double shelter;
        if (hit.getType() == HitResult.Type.MISS) {
            shelter = 1.0;
        } else {
            BlockPos eyeBlock = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
            shelter = BlastWorldRenderer.hasOpenSkyOverhead(level, to, eyeBlock) ? 0.12 : 0.0;
        }
        if (shelter <= 0.02) {
            return;
        }

        Vec3 dv = windField.velocityDelta(bodyPos, ageSeconds, 1.0, shelter, BlastWindField.EntityClass.PLAYER);
        if (dv.lengthSquared() > 1e-8) {
            player.push(dv.x(), dv.y(), dv.z());
        }
    }

    float globalFade(float partialTick) {
        if (isThermite) {
            // High up there is only the smoke of the pieces. On the ground a puff from the burst hangs about for a moment
            float seconds = (ageTicks + partialTick) / 20.0f;
            return rains ? 0.0f : Math.max(0.0f, Math.min(1.0f, 1.6f - seconds * 0.35f));
        }
        float t = (ageTicks + partialTick) / maxAgeTicks;
        if (t <= 0.72f) {
            return 1.0f;
        }
        return Math.max(0.0f, 1.0f - (t - 0.72f) / 0.28f);
    }

    /** Smoke that burning thermite still gives off must not fade along with the burst. */
    float puffFade(float partialTick) {
        return isThermite ? 1.0f : globalFade(partialTick);
    }

    /** The flash as the shell bursts open, from 1 to 0. */
    float thermiteFlash(float partialTick) {
        return isThermite ? Math.max(0.0f, 1.0f - (ageTicks + partialTick) / 9.0f) : 0.0f;
    }

    /** How brightly a puff shines by itself: only fresh smoke, right beside the burning thermite. */
    float ownLight(CloudPuff puff, float partialTick) {
        float old = (puff.age + partialTick) / puff.maxAge;
        return isThermite ? Math.max(0.95f * (1.0f - old * 3.0f), (puff.byFire ? 0.6f : 0.5f) * (1.0f - 0.7f * old)) : 0.0f;
    }

    /** Several at once must not light the land several times over. */
    static float shareOfLight(List<ClientBlastInstance> blasts, ClientBlastInstance one) {
        long burning = blasts.stream().filter(b -> b.isThermite && b.glow > 0.05).count();
        return one.isThermite && burning > 1 ? (float) Math.pow((double) burning, -0.8) : 1.0f;
    }

    /** Where the light comes from, above the place of the burst: it sinks with the burning pieces. */
    double lightHeight(FireballCloudModel.State state) {
        return isThermite ? glowsAt : state.fireballCenterY();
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
        if (volumetricStyle() == 0) {
            // A chemical detonation lights its surroundings for an instant; the fire after it is far dimmer
            return (float) (yieldBoost * Math.min(1.15, lum) * Math.exp(-ageSec / 0.11));
        }
        if (isThermite) {
            // Its pieces light up the land for as long as they are in the air
            double flicker = 0.92 + 0.08 * Math.sin(ageSec * 23.0) * Math.sin(ageSec * 7.3);
            return (float) (flicker * (0.75 * Math.sqrt(glow) + 0.5 * Math.exp(-ageSec * 3.0)));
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
        return (float) visualModel.sample(ageSec).fireballLuminosity();
    }

    double currentFireballRadius(float partialTick) {
        return visualModel.sample((ageTicks + partialTick) / 20.0).fireballRadius();
    }

    /** Full parametric visual state at render time (closed-form, so no tick interpolation needed). */
    FireballCloudModel.State visualState(float partialTick) {
        return visualModel.sample((ageTicks + partialTick) / 20.0);
    }

    private void triggerInitialAmbientFlash() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.level == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
        double dist = spec.origin().distanceTo(new Vec3(cam.x, cam.y, cam.z));

        // blast.fsh dims the flash per surface by how much outdoor light reaches it, so no shelter test here
        if (highAltEmp) {
            double empR = Math.max(200.0, BlastPhysics.empRadiusBlocks(spec));
            if (dist < empR * 1.25) {
                float strength = (float) Math.max(0.22, Math.min(0.64, 0.68 * (1.0 - dist / (empR * 1.35))));
                if (strength > 0.02f) {
                    ClientTraumaState.addEmpSkyFlash(strength);
                }
            }
            return;
        }
        double flashIdx = BlastPhysics.opticalFlashIndex(spec, dist);
        if (flashIdx > 0.008) {
            float ambient = (float) Math.min(0.60, Math.sqrt(flashIdx) * 0.24);
            if (ambient > 0.015f) {
                ClientTraumaState.addAmbientFlash(ambient, isNuclear);
            }
        }
    }

    private void checkDelayedAcousticArrival() {
        if (playedDelayedAudio) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 ears = mc.getSoundManager().getListenerTransform().position();
        double dist = spec.origin().distanceTo(new Vec3(ears.x, ears.y, ears.z));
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
                && ft != BlastProfile.FieldType.THERMITE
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
        if (ft == BlastProfile.FieldType.NAPALM_FIRE || ft == BlastProfile.FieldType.THERMITE) {
            return;
        }
        float rumble = (float) Math.min(0.45, distAtten * 0.14 * Math.log1p(plumeScale * 2.0));
        if (rumble > 0.04f) {
            // Little of the air blast's jolt gets into cover; the ground rumble covers the rest
            float open = BlastExposureGrid.lightAt(ears.x, ears.y, ears.z);
            ClientTraumaState.addDistantShockwaveHit(rumble * (0.3f + 0.7f * open));
        }
    }

    /** Shakes and rumbles a sheltering player through the ground, ahead of the air blast. */
    private void checkGroundRumbleArrival(ClientLevel level, double ageSeconds) {
        if (checkedGroundRumble) {
            return;
        }
        net.minecraft.world.phys.Vec3 ears = Minecraft.getInstance().getSoundManager().getListenerTransform().position();
        double dist = spec.origin().distanceTo(new Vec3(ears.x, ears.y, ears.z));
        if (ageSeconds < GroundRumbleModel.arrivalSeconds(dist)) {
            return;
        }
        checkedGroundRumble = true;
        if (containedUnderground || highAltEmp || spec.profile().fieldType() == BlastProfile.FieldType.TOXIC_GAS
                || spec.profile().fieldType() == BlastProfile.FieldType.TACTICAL_SMOKE) {
            return;
        }
        BlastExposureGrid.update(level, ears);
        double shelter = 1.0 - BlastExposureGrid.lightAt(ears.x, ears.y, ears.z);
        double strength = GroundRumbleModel.strength(spec, dist, shelter);
        if (strength > 0.0) {
            ClientTraumaState.addGroundRumble((float) strength, (float) GroundRumbleModel.durationSeconds(spec));
            DynamicBlastAudio.playGroundRumble(spec, dist, strength);
        }
    }

    private void spawnInitialEmbers() {
        BlastProfile.PlumeStyle style = spec.profile().plumeStyle();
        if (style == BlastProfile.PlumeStyle.TOXIC_MIST
                || style == BlastProfile.PlumeStyle.THERMITE_RAIN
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
            puffs.add(e);
        }
    }

    /** Clods, sparks and smoking fragments thrown by conventional blasts. */
    private void spawnDebris() {
        if (volumetricStyle() != 0 || maritimeSteam) {
            return;
        }
        double burstR = Math.max(1.0, visualModel.earthRadius());
        double throwSpeed = Math.sqrt(2.0 * DEBRIS_GRAVITY * 2.4 * burstR);
        boolean dirt = hasSurfaceContact();
        int clods = dirt ? (int) Math.min(150, 26 + 14 * burstR) : 0;
        int fragments = isTinyBurst ? 3 : (int) Math.min(9, 3 + 0.6 * burstR);
        for (int i = 0; i < clods + fragments; i++) {
            boolean smoking = i >= clods;
            double az = rng.nextDouble() * Math.PI * 2.0;
            double elev = dirt ? Math.toRadians(28.0 + 54.0 * rng.nextDouble()) : Math.asin(rng.nextDouble() * 2.0 - 1.0);
            double speed = throwSpeed * (smoking ? 0.9 + 0.7 * rng.nextDouble() : 0.35 + 0.9 * rng.nextDouble());
            float size = (float) ((smoking ? 0.10 : 0.07 + 0.17 * rng.nextDouble()) * Math.min(1.6, 0.6 + 0.12 * burstR));
            CloudPuff p = new CloudPuff(spec.origin().x(), volumetricOriginY() + 0.4, spec.origin().z(),
                    size, size, smoking ? 34 + rng.nextInt(20) : 45 + rng.nextInt(50), PuffKind.DEBRIS, rng);
            p.smoking = smoking;
            p.vx = Math.cos(az) * Math.cos(elev) * speed;
            p.vy = Math.sin(elev) * speed;
            p.vz = Math.sin(az) * Math.cos(elev) * speed;
            float shade = (smoking ? 0.20f : 0.55f) * p.shadeVariation;
            p.r = dustR * shade;
            p.g = dustG * shade;
            p.b = dustB * shade;
            puffs.add(p);
        }
        boolean fiery = spec.profile().flashLuminosity() > 0.01;
        for (int i = 0; fiery && i < (isTinyBurst ? 10 : 46); i++) {
            double az = rng.nextDouble() * Math.PI * 2.0;
            double elev = Math.toRadians(8.0 + 74.0 * rng.nextDouble());
            double speed = throwSpeed * (1.2 + 1.6 * rng.nextDouble());
            float size = (float) (0.05 + 0.08 * rng.nextDouble());
            CloudPuff p = new CloudPuff(spec.origin().x(), volumetricOriginY() + 0.5, spec.origin().z(),
                    size, size * 0.4f, 10 + rng.nextInt(18), PuffKind.EMBER, rng);
            p.vx = Math.cos(az) * Math.cos(elev) * speed;
            p.vy = Math.sin(elev) * speed;
            p.vz = Math.sin(az) * Math.cos(elev) * speed;
            p.r = 1.0f;
            p.g = 0.55f + rng.nextFloat() * 0.3f;
            p.b = 0.15f;
            puffs.add(p);
        }
    }

    private void updateDebris(CloudPuff p, List<CloudPuff> newSmoke) {
        p.vx *= 0.975;
        p.vz *= 0.975;
        p.vy = p.vy * 0.985 - DEBRIS_GRAVITY;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && p.vy < 0.0) {
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(p.x), (int) Math.floor(p.z));
            if (p.y <= ground) {
                p.age = p.maxAge;
                return;
            }
        }
        if (p.smoking && p.age < 26 && puffs.size() + newSmoke.size() < MAX_DEBRIS_PUFFS) {
            // Several overlapping puffs a tick keep the trail continuous behind a fast fragment
            int steps = (int) Math.min(6, 1 + Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz) / 0.35);
            for (int k = 0; k < steps; k++) {
                double f = (double) k / steps;
                CloudPuff s = new CloudPuff(p.x - p.vx * f, p.y - p.vy * f, p.z - p.vz * f,
                        0.26f, 0.95f, 18 + rng.nextInt(14), PuffKind.SMOKE_TRAIL, rng);
                float grey = 0.30f * s.shadeVariation;
                s.r = grey;
                s.g = grey * 0.97f;
                s.b = grey * 0.93f;
                newSmoke.add(s);
            }
        }
    }

    /** In the air each piece draws a thick white line behind it. On the ground it gives off smoke until it has burnt away. */
    private void burnThermite(ClientLevel level) {
        if (thermite.isEmpty()) {
            return;
        }
        ThermiteSurroundings around = new ThermiteSurroundings(level);
        int turn = 0;
        for (ThermitePiece piece : thermite) {
            piece.tick(around);
            turn++;
            if (!piece.isBurning()) {
                continue;
            }
            if (!piece.isLying() && rains && ageTicks > 14) {
                if ((turn + ageTicks) % 4 == 0 && puffs.size() < MOST_THERMITE_PUFFS) {
                    smoke(piece.at(), 0.30f, 1.30f, 52, 0.004);
                    puffs.getLast().thick = 0.38f;
                }
            } else if (!piece.isLying()) {
                if (puffs.size() < MOST_THERMITE_PUFFS && (!rains || (turn + ageTicks) % 2 == 0)) {
                    // Two to a tick while it is fast, so that the line has no gaps
                    int each = piece.at().distanceTo(piece.at(0)) > 0.55 ? 2 : 1;
                    for (int i = 0; i < each; i++) {
                        smoke(piece.at((i + 1.0) / each), 0.35f, 1.9f, 70, 0.012);
                    }
                }
            } else if ((turn * 5 + ageTicks) % (rains ? 16 : 9) == 0 && puffs.size() < MOST_THERMITE_PUFFS) {
                smoke(piece.at().add(0, 0.25, 0), 0.4f, (float) (1.2 + 1.3 * piece.left()), 60, 0.055);
            }
        }
        thermite.removeIf(ThermitePiece::isOut);
        double height = 0;
        int flying = 0;
        for (ThermitePiece piece : thermite) {
            if (piece.isBurning() && !piece.isLying()) {
                height += piece.at().y() - spec.origin().y();
                flying++;
            }
        }
        double share = (double) flying / pieces;
        glow += (share - glow) * 0.15;
        glowsAt = flying == 0 ? glowsAt : glowsAt + (height / flying - glowsAt) * 0.3;
    }

    private void smoke(Vec3 at, float from, float to, int life, double rises) {
        CloudPuff p = new CloudPuff(at.x() + (rng.nextDouble() - 0.5) * 0.15, at.y(), at.z() + (rng.nextDouble() - 0.5) * 0.15,
                from, to, life + rng.nextInt(20), PuffKind.SMOKE_TRAIL, rng);
        p.vy = rises;
        p.byFire = rises > 0.03;
        p.r = Math.min(1.0f, 0.94f * p.shadeVariation);
        p.g = Math.min(1.0f, 0.96f * p.shadeVariation);
        p.b = Math.min(1.0f, 0.98f * p.shadeVariation);
        puffs.add(p);
    }

    /** Splinters from an overhead burst strike the ground all around, and each kicks up a little of it. */
    private void showerSplinters(ClientLevel level) {
        net.minecraft.util.RandomSource random = level.getRandom();
        double reach = Math.min(MOST_SPLINTER_REACH, 2.0 * BlastPhysics.characteristicRadii(spec).lethalOpenRadius());
        net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(spec.origin().x(), spec.origin().y(), spec.origin().z());
        for (int i = 0; i < SPLINTERS; i++) {
            double way = random.nextDouble() * 2 * Math.PI;
            double down = 0.12 + 0.88 * random.nextDouble();
            double flat = Math.sqrt(1 - down * down);
            var hit = level.clip(new net.minecraft.world.level.ClipContext(from, from.add(Math.cos(way) * flat * reach, -down * reach, Math.sin(way) * flat * reach),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                continue;
            }
            var at = hit.getLocation();
            var struck = new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, level.getBlockState(hit.getBlockPos()));
            for (int bit = 0; bit < 4; bit++) {
                level.addParticle(struck, true, true, at.x, at.y + 0.1, at.z, (random.nextDouble() - 0.5) * 0.3, 0.25 + 0.35 * random.nextDouble(),
                        (random.nextDouble() - 0.5) * 0.3);
            }
            level.addParticle(net.minecraft.core.particles.ParticleTypes.POOF, true, true, at.x, at.y + 0.2, at.z, 0, 0.06, 0);
        }
    }

    private void emitEmbers(double simRate) {
        BlastProfile.PlumeStyle style = spec.profile().plumeStyle();

        // Hot rising embers drawn up the stem of nuclear, heavy HE, and napalm firestorms
        if ((isNuclear || style == BlastProfile.PlumeStyle.NAPALM_OILY || isMushroomScale)
                && !maritimeSteam && puffs.size() < 120 && (ageTicks % 2) == 0) {
            int spawn = Math.max(1, (int) Math.round((isNuclear ? 3.5 : 2.0) * simRate));
            double stemR = Math.max(1.5, torusMajorR * 0.55);
            for (int i = 0; i < spawn; i++) {
                float az = (float) (rng.nextDouble() * Math.PI * 2.0);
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
                puffs.add(e);
            }
        }
    }

    private void updatePuffs() {
        double ageSec = ageTicks / BlastPhysics.TICKS_PER_SECOND;
        boolean applyWind = windField.active() && !containedUnderground && !highAltEmp
                && ageSec <= windField.durationSeconds();
        List<CloudPuff> newSmoke = new ArrayList<>();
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
            if (p.kind == PuffKind.DEBRIS) {
                updateDebris(p, newSmoke);
            } else if (p.kind == PuffKind.EMBER) {
                p.vx = p.vx * 0.96 + (rng.nextDouble() - 0.5) * 0.015;
                p.vz = p.vz * 0.96 + (rng.nextDouble() - 0.5) * 0.015;
                p.vy = p.vy * 0.985 - 0.004;
                if (applyWind) {
                    Vec3 w = windField.velocityDelta(new Vec3(p.x, p.y, p.z), ageSec, 1.0, 1.0,
                            BlastWindField.EntityClass.PARTICLE);
                    p.vx += w.x();
                    p.vy += w.y();
                    p.vz += w.z();
                }
            } else {
                p.vx *= 0.96;
                p.vz *= 0.96;
                p.vy *= 0.97;
            }
        }
        puffs.addAll(newSmoke);
    }

    /** Whether this land is here. {@code hasChunk} says yes to everything in a player's own game. */
    private static boolean isLoaded(ClientLevel level, int x, int z) {
        return level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) != null;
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
                if (isLoaded(level, ix, iz)) {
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
        BlastProfile profile = p.profile();
        return BlastSpec.builder(p.x(), p.y(), p.z())
                .energyMJ(p.energyMJ())
                .worldScale(p.worldScale())
                .burstGeometry(geom)
                .profile(profile)
                .fuelMassKg(p.fuelMassKg())
                .seed(p.seed())
                .build();
    }
}
