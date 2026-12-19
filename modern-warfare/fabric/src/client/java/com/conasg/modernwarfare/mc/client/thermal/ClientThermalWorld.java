package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernengineering.mc.CoalGeneratorBlock;
import com.conasg.modernengineering.mc.LightFixtureBlock;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CiwsBlock;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.JammerBlock;
import com.conasg.modernwarfare.mc.LaserTurretBlock;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.RadarBlock;
import com.conasg.overpressure.mc.client.ClientBlastManager;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Client-side physical thermal scene scanner that feeds {@link ThermalPostEffect}:
 * <ul>
 *   <li>Maintains a camera-centered {@code 64 x 32 x 64} 1-block-exact 3D voxel thermal atlas
 *       (packed into a {@code 64 x 2048} RGBA8 {@link DynamicTexture}) classifying lava, fire,
 *       campfires, lit furnaces, torches, running industrial engines/generators/radars, cold water
 *       &amp; ice, foliage, and LWIR-opaque glass.</li>
 *   <li>Collects up to {@link #MAX_EMITTERS} live interpolated world-space thermal volumes every
 *       frame (players, warm-blooded animals, undead, creepers, fiery mobs, FPV drones, OWA engines,
 *       missile rocket exhaust plumes, and active Overpressure explosion fireballs).</li>
 *   <li>Computes per-frame environmental AGC, daytime solar heating/washout, and center-reticle
 *       spot pyrometer temperature for {@code ThermalHud}.</li>
 * </ul>
 */
public final class ClientThermalWorld {

    public static final int GRID_X = 64;
    public static final int GRID_Y = 48;
    public static final int GRID_Z = 64;
    public static final int HEAT_X = 32;
    public static final int HEAT_Y = 24;
    public static final int HEAT_Z = 32;
    public static final int SURF_SIZE = 192;
    public static final int MAX_EMITTERS = 48;

    private static final double ENTITY_SCAN_RADIUS = 128.0;
    private static final double SPOT_RAY_MAX = 96.0;
    private static final int[] VOXEL_ABGR = new int[GRID_X * GRID_Y * GRID_Z];
    private static final float[] HEAT_A = new float[HEAT_X * HEAT_Y * HEAT_Z];
    private static final float[] HEAT_B = new float[HEAT_X * HEAT_Y * HEAT_Z];

    /**
     * One world-space dynamic thermal volume packed into 3 {@code vec4}s for {@code thermal.fsh}:
     * {@code (relX, relY, relZ, tempC)}, {@code (p1x, p1y, p1z, shapeCode)},
     * {@code (p2x, p2y, p2z, extra)}.
     */
    public record ThermalEmitter(
            float relX, float relY, float relZ, float tempC,
            float p1x, float p1y, float p1z, float shapeAndGlow,
            float p2x, float p2y, float p2z, float extra,
            float priority) {
    }

    @Nullable
    private static DynamicTexture voxelTex;
    @Nullable
    private static DynamicTexture heatFieldTex;
    @Nullable
    private static DynamicTexture surfaceTex;
    private static int originX = Integer.MIN_VALUE;
    private static int originY = Integer.MIN_VALUE;
    private static int originZ = Integer.MIN_VALUE;
    private static int surfOriginX = Integer.MIN_VALUE;
    private static int surfOriginZ = Integer.MIN_VALUE;
    private static long lastFullRebuildMs = 0L;
    private static long lastSurfaceRebuildMs = 0L;

    private static final List<ThermalEmitter> EMITTERS = new ArrayList<>(MAX_EMITTERS + 8);
    private static ThermalSignatureModel.SensorFrameParams lastFrameParams =
            new ThermalSignatureModel.SensorFrameParams(15f, -15f, 5f, 45f, 0f, 0f, 0.1f);
    private static boolean hasSmoothedAgc = false;
    private static float smoothedHottestC = 40.0f;
    private static float lastSunDirX = 0f;
    private static float lastSunDirY = -1f;
    private static float lastSunDirZ = 0f;
    private static float lastSpotTempC = 15.0f;

    private ClientThermalWorld() {
    }

    public static void clear() {
        EMITTERS.clear();
        originX = Integer.MIN_VALUE;
        originY = Integer.MIN_VALUE;
        originZ = Integer.MIN_VALUE;
        surfOriginX = Integer.MIN_VALUE;
        surfOriginZ = Integer.MIN_VALUE;
        hasSmoothedAgc = false;
        smoothedHottestC = 40.0f;
    }

    public static ThermalSignatureModel.SensorFrameParams frameParams() {
        return lastFrameParams;
    }

    public static float sunDirX() {
        return lastSunDirX;
    }

    public static float sunDirY() {
        return lastSunDirY;
    }

    public static float sunDirZ() {
        return lastSunDirZ;
    }

    public static int gridOriginX() {
        return originX;
    }

    public static int gridOriginY() {
        return originY;
    }

    public static int gridOriginZ() {
        return originZ;
    }

    public static int surfaceOriginX() {
        return surfOriginX;
    }

    public static int surfaceOriginZ() {
        return surfOriginZ;
    }

    public static float spotTempC() {
        return lastSpotTempC;
    }

    public static List<ThermalEmitter> emitters() {
        return EMITTERS;
    }

    @Nullable
    public static DynamicTexture voxelTexture() {
        return voxelTex;
    }

    @Nullable
    public static DynamicTexture heatFieldTexture() {
        return heatFieldTex;
    }

    @Nullable
    public static DynamicTexture surfaceTexture() {
        return surfaceTex;
    }

    /**
     * Updates the local 3D voxel thermal volume, collects live dynamic entity/motor/explosion
     * emitters, computes daytime solar bloom &amp; AGC parameters, and evaluates reticle spot temp.
     * Invoked only when thermal vision is actually active (zero overhead when off).
     */
    public static void updateFrame(Minecraft mc, ClientLevel level, Vec3 camPos, float partialTick) {
        updateSunVector(level, camPos);

        // 1. Collect live dynamic entities, rocket exhaust plumes, and Overpressure fireballs
        EMITTERS.clear();
        float hottestSceneC = 20.0f;

        ThermalSignatureModel.EnvironmentKind env = environmentOf(level);
        BlockPos camBlock = BlockPos.containing(camPos.x, camPos.y, camPos.z);
        float biomeTemp = level.getBiome(camBlock).value().getBaseTemperature();
        float rain = level.getRainLevel(partialTick);
        float skyExposure = level.getBrightness(LightLayer.SKY, camBlock) / 15.0f;

        // Preliminary ambient estimate for entity classification
        ThermalSignatureModel.SensorFrameParams prelim = ThermalSignatureModel.computeSensorFrame(
                env, biomeTemp, camPos.y, lastSunDirY, rain, skyExposure, 40.0f);
        float ambientC = prelim.ambientTempC();

        hottestSceneC = Math.max(hottestSceneC, collectBlastEmitters(camPos, partialTick));
        hottestSceneC = Math.max(hottestSceneC, collectEntityEmitters(mc, level, camPos, partialTick, ambientC));

        if (EMITTERS.size() > MAX_EMITTERS) {
            EMITTERS.sort(Comparator.comparingDouble((ThermalEmitter e) -> -e.priority()));
            EMITTERS.subList(MAX_EMITTERS, EMITTERS.size()).clear();
        }

        // 2. Smooth AGC hottest-scene tracking so turning toward/away from hot sources glides smoothly
        //    instead of snapping display gain frame-to-frame (just like real FLIR AGC).
        if (!hasSmoothedAgc) {
            smoothedHottestC = hottestSceneC;
            hasSmoothedAgc = true;
        } else {
            smoothedHottestC += (hottestSceneC - smoothedHottestC) * 0.12f;
        }
        lastFrameParams = ThermalSignatureModel.computeSensorFrame(
                env, biomeTemp, camPos.y, lastSunDirY, rain, skyExposure, smoothedHottestC);

        // 3. Update local 3D voxel atlas + smooth 3D trilinear heat field + 192x192 wide surface map
        updateVoxelAtlas(level, camBlock, lastFrameParams.ambientTempC());
        updateSurfaceMap(level, camBlock, lastFrameParams.ambientTempC());

        // 4. Only run the raycast spot pyrometer for the FPV drone camera OSD (skipped for goggles)
        if (ThermalPostEffect.isFpvThermalActive()) {
            updateSpotPyrometer(mc, level, camPos, lastFrameParams);
        }
    }

    private static void updateSunVector(ClientLevel level, Vec3 camPos) {
        try {
            float sunAngleRad = level.environmentAttributes()
                    .getValue(EnvironmentAttributes.SUN_ANGLE, camPos) * ((float) Math.PI / 180.0f);
            // Minecraft's sun travels strictly in the X-Y plane (Z = 0); keeping Z = 0 centers
            // the thermal sun disc and horizon glare dead-center on the actual sun!
            lastSunDirX = -Mth.sin(sunAngleRad);
            lastSunDirY = Mth.cos(sunAngleRad);
            lastSunDirZ = 0.0f;
        } catch (Exception ignored) {
            lastSunDirX = 0.0f;
            lastSunDirY = 1.0f;
            lastSunDirZ = 0.0f;
        }
    }

    private static ThermalSignatureModel.EnvironmentKind environmentOf(ClientLevel level) {
        if (level.dimension() == Level.NETHER) {
            return ThermalSignatureModel.EnvironmentKind.NETHER;
        }
        if (level.dimension() == Level.END) {
            return ThermalSignatureModel.EnvironmentKind.END;
        }
        return ThermalSignatureModel.EnvironmentKind.OVERWORLD;
    }

    private static float collectBlastEmitters(Vec3 camPos, float partialTick) {
        float hottest = 0.0f;
        List<ClientBlastManager.ActiveBlastThermal> blasts = ClientBlastManager.activeThermalSources(partialTick);
        for (ClientBlastManager.ActiveBlastThermal b : blasts) {
            double rx = b.x() - camPos.x;
            double baseRy = b.baseY() - camPos.y;
            double rz = b.z() - camPos.z;
            double distSq = rx * rx + baseRy * baseRy + rz * rz;
            if (distSq > 480.0 * 480.0) {
                continue;
            }
            float fbTempC = ThermalSignatureModel.blastTemperatureC(
                    b.energyMJ(), b.ageSec(), b.durationSec(), b.nuclear());
            double ageNorm = Mth.clamp(b.ageSec() / Math.max(1.0, b.durationSec()), 0.0, 1.0);
            double fadeOut = Mth.clamp((1.0 - ageNorm) * 5.0, 0.0, 1.0);
            if (fadeOut <= 0.01) {
                continue;
            }

            // 1. Blazing incandescent fireball core during active flash/afterburn
            if (b.fireballLuminosity() > 0.02 && b.fireballRadius() > 0.5 && fbTempC > 60.0f) {
                float fbR = (float) b.fireballRadius();
                float fbGlow = (float) Mth.clamp(0.45 + 0.50 * b.fireballLuminosity(), 0.2, 0.95);
                hottest = Math.max(hottest, fbTempC);
                EMITTERS.add(new ThermalEmitter(
                        (float) rx, (float) (baseRy + b.fireballCenterY()), (float) rz, fbTempC,
                        fbR, fbR, fbR,
                        ThermalSignatureModel.SHAPE_SPHERE + fbGlow,
                        fbR, fbR, 0.0f, fbR,
                        5200.0f + fbTempC
                ));
            }

            // 2. Buoyant hot mushroom cap (superheated combustion gases cooling as they rise & entrain air)
            double capPeakC = b.nuclear() ? 1400.0 : 520.0;
            double capCool = Math.pow(1.0 - ageNorm, b.nuclear() ? 1.15 : 1.45);
            float capTempC = (float) ((48.0 + (capPeakC - 48.0) * capCool) * fadeOut);
            if (capTempC > 28.0f) {
                float capHR = (float) b.capHorizRadius();
                float capVR = (float) b.capVertRadius();
                float capMaxR = Math.max(capHR, capVR);
                float capGlow = (float) Mth.clamp(0.15 + 0.65 * capCool, 0.08, 0.80);
                hottest = Math.max(hottest, capTempC);
                EMITTERS.add(new ThermalEmitter(
                        (float) rx, (float) (baseRy + b.capCenterY()), (float) rz, capTempC,
                        capHR, capVR, capHR,
                        ThermalSignatureModel.SHAPE_SPHERE + capGlow,
                        capHR, capVR, 0.0f, capMaxR,
                        5000.0f + capTempC
                ));

                // 3. Rising hot thermal stem column feeding the mushroom cap from ground zero
                if (b.capCenterY() > 2.2) {
                    float stemTempC = capTempC * (b.mushroom() ? 0.68f : 0.58f);
                    if (stemTempC > 26.0f) {
                        float stemLen = (float) Math.max(2.0, b.capCenterY());
                        float stemR = (float) Math.max(1.2, capHR * 0.30);
                        float stemGlow = capGlow * 0.55f;
                        EMITTERS.add(new ThermalEmitter(
                                (float) rx, (float) (baseRy + 0.5), (float) rz, stemTempC,
                                0.0f, 1.0f, 0.0f,
                                ThermalSignatureModel.SHAPE_EXHAUST_PLUME + stemGlow,
                                stemR, stemLen, 1.0f, stemLen,
                                4900.0f + stemTempC
                        ));
                    }
                }
            }
        }
        return hottest;
    }

    /**
     * Classifies an entity's physical surface temperature in Celsius for the pixel-exact 3D entity
     * thermal mask ({@link ThermalEntityMaskRenderer}), or returns {@link Float#NaN} for entities
     * that do not emit a distinct thermal body signature (e.g. passive dropped items).
     */
    public static float classifyEntityMaskTempC(Entity entity, float ambientC, float partialTick) {
        if (entity instanceof CruiseMissileEntity missile) {
            if (missile instanceof OwaDroneEntity) {
                return 175.0f;
            }
            if (missile instanceof BallisticMissileEntity) {
                return 520.0f;
            }
            return 240.0f;
        }
        if (entity instanceof DroneEntity drone) {
            float spool = drone.spool();
            boolean burning = drone.isBurning() || drone.isOnFire();
            return ThermalSignatureModel.entityTemperatureC(
                    ThermalSignatureModel.EntityThermalClass.FPV_DRONE, ambientC, burning, spool, 0.0f);
        }
        if (entity instanceof Fireball || (entity.isOnFire() && !(entity instanceof LivingEntity))) {
            return 820.0f;
        }
        if (entity instanceof LivingEntity living) {
            ThermalSignatureModel.EntityThermalClass cls = classifyLiving(living);
            float act = livingActivity(living, partialTick);
            float ins = livingInsulation(living);
            return ThermalSignatureModel.entityTemperatureC(cls, ambientC, living.isOnFire(), act, ins);
        }
        return Float.NaN;
    }

    private static float collectEntityEmitters(
            Minecraft mc, ClientLevel level, Vec3 camPos, float partialTick, float ambientC) {
        float hottest = 0.0f;
        Entity camEntity = mc.getCameraEntity();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        AABB box = new AABB(
                camPos.x - ENTITY_SCAN_RADIUS, camPos.y - 96.0, camPos.z - ENTITY_SCAN_RADIUS,
                camPos.x + ENTITY_SCAN_RADIUS, camPos.y + 128.0, camPos.z + ENTITY_SCAN_RADIUS
        );

        for (Entity entity : level.getEntities((Entity) null, box, Entity::isAlive)) {
            if (firstPerson && entity == camEntity) {
                continue;
            }
            double ex = Mth.lerp(partialTick, entity.xo, entity.getX());
            double ey = Mth.lerp(partialTick, entity.yo, entity.getY());
            double ez = Mth.lerp(partialTick, entity.zo, entity.getZ());
            double distSq = (ex - camPos.x) * (ex - camPos.x)
                    + (ey - camPos.y) * (ey - camPos.y)
                    + (ez - camPos.z) * (ez - camPos.z);
            if (distSq > ENTITY_SCAN_RADIUS * ENTITY_SCAN_RADIUS) {
                continue;
            }
            float dist = (float) Math.sqrt(distSq);

            // Solid entity silhouettes (players, animals, mobs, drones, missile bodies) are rasterized
            // pixel-exact by ThermalEntityMaskRenderer; EMITTERS carries ONLY volumetric plumes & halos!
            if (entity instanceof CruiseMissileEntity missile) {
                boolean isOwa = missile instanceof OwaDroneEntity;
                boolean isBallistic = missile instanceof BallisticMissileEntity;
                Vec3 vel = missile.getDeltaMovement();
                double speed = vel.length();
                float act = (float) Mth.clamp(speed * 2.5, 0.25, 1.0);
                var cls = isOwa
                        ? ThermalSignatureModel.EntityThermalClass.OWA_DRONE
                        : ThermalSignatureModel.EntityThermalClass.ROCKET_MISSILE;
                float exhaustTemp = ThermalSignatureModel.entityTemperatureC(cls, ambientC, false, act, 0.0f);
                hottest = Math.max(hottest, exhaustTemp);

                if (speed > 0.04) {
                    float hh = Math.max(0.35f, entity.getBbHeight() * 0.6f);
                    Vec3 trailDir = vel.normalize().scale(-1.0);
                    float plumeLen = isBallistic ? 18.0f : (isOwa ? 4.5f : 11.0f);
                    float nozzleR = isBallistic ? 1.15f : (isOwa ? 0.35f : 0.72f);
                    EMITTERS.add(new ThermalEmitter(
                            (float) (ex - camPos.x), (float) (ey + hh * 0.5 - camPos.y), (float) (ez - camPos.z),
                            exhaustTemp,
                            (float) trailDir.x, (float) trailDir.y, (float) trailDir.z,
                            ThermalSignatureModel.SHAPE_EXHAUST_PLUME + 0.85f,
                            nozzleR, plumeLen, 0.0f, plumeLen,
                            3200.0f - dist
                    ));
                }
                continue;
            }

            if (entity instanceof Fireball || (entity.isOnFire() && !(entity instanceof LivingEntity))) {
                float tempC = 820.0f;
                hottest = Math.max(hottest, tempC);
                EMITTERS.add(new ThermalEmitter(
                        (float) (ex - camPos.x), (float) (ey + 0.25 - camPos.y), (float) (ez - camPos.z),
                        tempC,
                        0.55f, 0.55f, 0.55f,
                        ThermalSignatureModel.SHAPE_SPHERE + 0.75f,
                        0f, 0f, 0f, 0.55f,
                        1900.0f - dist
                ));
                continue;
            }

            float bodyTemp = classifyEntityMaskTempC(entity, ambientC, partialTick);
            if (!Float.isNaN(bodyTemp)) {
                hottest = Math.max(hottest, bodyTemp);
            }
        }
        return hottest;
    }

    private static ThermalSignatureModel.EntityThermalClass classifyLiving(LivingEntity e) {
        if (e instanceof Player) {
            return ThermalSignatureModel.EntityThermalClass.PLAYER;
        }
        if (e instanceof Blaze || e instanceof MagmaCube || e instanceof Strider
                || e instanceof Ghast || e instanceof WitherBoss || e instanceof EnderDragon) {
            return ThermalSignatureModel.EntityThermalClass.FIERY_ENTITY;
        }
        if (e instanceof Creeper) {
            return ThermalSignatureModel.EntityThermalClass.CREEPER;
        }
        if (e instanceof Zombie || e instanceof AbstractSkeleton || e instanceof Phantom) {
            return ThermalSignatureModel.EntityThermalClass.UNDEAD;
        }
        if (e instanceof Slime || e instanceof IronGolem || e instanceof SnowGolem
                || e instanceof Guardian || e instanceof Squid || e instanceof AbstractFish
                || e instanceof Spider || e instanceof AmbientCreature) {
            return ThermalSignatureModel.EntityThermalClass.COLD_BLOODED;
        }
        return ThermalSignatureModel.EntityThermalClass.WARM_BLOODED;
    }

    private static float livingActivity(LivingEntity e, float partialTick) {
        if (e instanceof Creeper creeper) {
            return Mth.clamp(creeper.getSwelling(partialTick), 0.0f, 1.0f);
        }
        if (e.isSprinting()) {
            return 1.0f;
        }
        double horiz = e.getDeltaMovement().horizontalDistance();
        return (float) Mth.clamp(horiz * 4.0, 0.0, 0.8);
    }

    private static float livingInsulation(LivingEntity e) {
        if (!(e instanceof Player)) {
            return 0.0f;
        }
        int covered = 0;
        for (EquipmentSlot slot : new EquipmentSlot[] {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack s = e.getItemBySlot(slot);
            if (!s.isEmpty()) {
                covered++;
            }
        }
        return covered * 0.25f;
    }

    private static void updateVoxelAtlas(ClientLevel level, BlockPos camBlock, float ambientC) {
        DynamicTexture tex = voxelTex;
        if (tex == null) {
            tex = new DynamicTexture(() -> "ModernWarfare Thermal Voxel Atlas", GRID_X, GRID_Y * GRID_Z, false);
            voxelTex = tex;
        }
        DynamicTexture heatTex = heatFieldTex;
        if (heatTex == null) {
            heatTex = new DynamicTexture(() -> "ModernWarfare Thermal Heat Field", HEAT_X, HEAT_Y * HEAT_Z, false);
            heatFieldTex = heatTex;
        }
        NativeImage img = tex.getPixels();
        NativeImage heatImg = heatTex.getPixels();
        if (img == null || heatImg == null) {
            return;
        }

        // Snap to 8-block increments for 4x fewer full rebuilds while moving on laptops
        int targetOriginX = ((camBlock.getX() >> 3) << 3) - (GRID_X >> 1);
        int targetOriginY = ((camBlock.getY() >> 3) << 3) - (GRID_Y >> 1);
        int targetOriginZ = ((camBlock.getZ() >> 3) << 3) - (GRID_Z >> 1);

        boolean moved = targetOriginX != originX || targetOriginY != originY || targetOriginZ != originZ;
        long nowMs = System.currentTimeMillis();

        // Rebuild atomically on origin shift OR every 600 ms while stationary to catch new fires/lava
        if (originX == Integer.MIN_VALUE || moved || (nowMs - lastFullRebuildMs > 600L)) {
            originX = targetOriginX;
            originY = targetOriginY;
            originZ = targetOriginZ;
            fillAllChunksFast(level, img, heatImg, ambientC);
            lastFullRebuildMs = nowMs;
            tex.upload();
            heatTex.upload();
        }
    }

    /**
     * Maintains a wide {@code 192x192} ({@code +/-96} block radius) top-down surface thermal map
     * using Minecraft's built-in O(1) chunk heightmaps ({@code WORLD_SURFACE} + {@code MOTION_BLOCKING_NO_LEAVES}).
     * Eliminates the cold/purple square around the player over water and sunlit terrain, and keeps
     * charred logs, fires, lava, snow, and water consistent out to 96 blocks with zero snap-in.
     */
    private static void updateSurfaceMap(ClientLevel level, BlockPos camBlock, float ambientC) {
        DynamicTexture tex = surfaceTex;
        if (tex == null) {
            tex = new DynamicTexture(() -> "ModernWarfare Thermal Surface Map", SURF_SIZE, SURF_SIZE, false);
            surfaceTex = tex;
        }
        NativeImage img = tex.getPixels();
        if (img == null) {
            return;
        }
        int targetX = ((camBlock.getX() >> 4) << 4) - (SURF_SIZE >> 1);
        int targetZ = ((camBlock.getZ() >> 4) << 4) - (SURF_SIZE >> 1);
        long nowMs = System.currentTimeMillis();
        if (surfOriginX != Integer.MIN_VALUE
                && targetX == surfOriginX
                && targetZ == surfOriginZ
                && (nowMs - lastSurfaceRebuildMs < 1100L)) {
            return;
        }
        surfOriginX = targetX;
        surfOriginZ = targetZ;
        lastSurfaceRebuildMs = nowMs;

        int minY = level.getMinY();
        int maxY = level.getMaxY();
        int fallback = packVoxel(ambientC + 0.8f, 15, 235, 0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        int minCX = surfOriginX >> 4;
        int maxCX = (surfOriginX + SURF_SIZE - 1) >> 4;
        int minCZ = surfOriginZ >> 4;
        int maxCZ = (surfOriginZ + SURF_SIZE - 1) >> 4;

        for (int cz = minCZ; cz <= maxCZ; cz++) {
            int zStart = Math.max(0, (cz << 4) - surfOriginZ);
            int zEnd = Math.min(SURF_SIZE, ((cz + 1) << 4) - surfOriginZ);
            for (int cx = minCX; cx <= maxCX; cx++) {
                int xStart = Math.max(0, (cx << 4) - surfOriginX);
                int xEnd = Math.min(SURF_SIZE, ((cx + 1) << 4) - surfOriginX);
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    for (int lz = zStart; lz < zEnd; lz++) {
                        for (int lx = xStart; lx < xEnd; lx++) {
                            img.setPixelABGR(lx, lz, fallback);
                        }
                    }
                    continue;
                }
                for (int lz = zStart; lz < zEnd; lz++) {
                    int wz = surfOriginZ + lz;
                    int slZ = wz & 15;
                    for (int lx = xStart; lx < xEnd; lx++) {
                        int wx = surfOriginX + lx;
                        int slX = wx & 15;

                        int topY = Math.min(maxY, Math.max(minY, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, slX, slZ)));
                        int solidY = Math.min(maxY, Math.max(minY, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, slX, slZ)));

                        pos.set(wx, topY, wz);
                        BlockState topState = chunk.getBlockState(pos);
                        if (topState.isAir() && topY > minY) {
                            pos.set(wx, topY - 1, wz);
                            topState = chunk.getBlockState(pos);
                        }
                        int bestPacked = topState.isAir() ? fallback : classifyBlockVoxel(topState, 15, ambientC);

                        // Also check non-leaf solid surface (and 1 block above it for ground fires) so
                        // charred logs, campfires, lava, and ground fires under sparse foliage never pop in at 30m!
                        if (solidY != topY) {
                            pos.set(wx, solidY, wz);
                            BlockState solidState = chunk.getBlockState(pos);
                            if (!solidState.isAir()) {
                                int pSolid = classifyBlockVoxel(solidState, 15, ambientC);
                                if (((pSolid >>> 24) & 0xFF) > ((bestPacked >>> 24) & 0xFF)) {
                                    bestPacked = pSolid;
                                }
                            }
                            if (solidY + 1 <= maxY) {
                                pos.set(wx, solidY + 1, wz);
                                BlockState aboveSolid = chunk.getBlockState(pos);
                                if (!aboveSolid.isAir()) {
                                    int pAbove = classifyBlockVoxel(aboveSolid, 15, ambientC);
                                    if (((pAbove >>> 24) & 0xFF) > ((bestPacked >>> 24) & 0xFF)) {
                                        bestPacked = pAbove;
                                    }
                                }
                            }
                        }
                        img.setPixelABGR(lx, lz, bestPacked);
                    }
                }
            }
        }
        tex.upload();
    }

    /**
     * Fast chunk-section-batched fill of the {@code 64x48x64} thermal voxel atlas plus a smooth,
     * 3D-diffused {@code 32x24x32} radiative heat field sampled trilinearly in {@code thermal.fsh}
     * (casts diffuse reflected heat pools around fires/lava/torches with zero blocky squares!).
     */
    private static void fillAllChunksFast(
            ClientLevel level, NativeImage img, NativeImage heatImg, float ambientC) {
        int minY = level.getMinY();
        int maxY = level.getMaxY();
        int minSecY = level.getMinSectionY();
        int airOutOfBounds = packVoxel(ambientC, 15, 0, 0);
        int airSky = packVoxel(ambientC, 15, 0, 0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        java.util.Arrays.fill(HEAT_A, 0.0f);

        int minCX = originX >> 4;
        int maxCX = (originX + GRID_X - 1) >> 4;
        int minCZ = originZ >> 4;
        int maxCZ = (originZ + GRID_Z - 1) >> 4;
        int minSY = originY >> 4;
        int maxSY = (originY + GRID_Y - 1) >> 4;

        for (int cz = minCZ; cz <= maxCZ; cz++) {
            int zStart = Math.max(0, (cz << 4) - originZ);
            int zEnd = Math.min(GRID_Z, ((cz + 1) << 4) - originZ);
            for (int cx = minCX; cx <= maxCX; cx++) {
                int xStart = Math.max(0, (cx << 4) - originX);
                int xEnd = Math.min(GRID_X, ((cx + 1) << 4) - originX);
                var chunk = level.getChunkSource().getChunkNow(cx, cz);

                for (int sy = minSY; sy <= maxSY; sy++) {
                    int yStart = Math.max(0, (sy << 4) - originY);
                    int yEnd = Math.min(GRID_Y, ((sy + 1) << 4) - originY);
                    int secIdx = sy - minSecY;
                    var sections = chunk != null ? chunk.getSections() : null;
                    var section = (sections != null && secIdx >= 0 && secIdx < sections.length)
                            ? sections[secIdx] : null;

                    if (section == null || section.hasOnlyAir()) {
                        int fillVal = (chunk == null || (sy << 4) < minY || (sy << 4) > maxY)
                                ? airOutOfBounds : airSky;
                        for (int ly = yStart; ly < yEnd; ly++) {
                            int yBase = ly * GRID_Z;
                            for (int lz = zStart; lz < zEnd; lz++) {
                                int rowBase = (yBase + lz) * GRID_X;
                                for (int lx = xStart; lx < xEnd; lx++) {
                                    VOXEL_ABGR[rowBase + lx] = fillVal;
                                }
                            }
                        }
                        continue;
                    }

                    for (int ly = yStart; ly < yEnd; ly++) {
                        int wy = originY + ly;
                        int slY = wy & 15;
                        int yBase = ly * GRID_Z;
                        int hy = ly >> 1;
                        for (int lz = zStart; lz < zEnd; lz++) {
                            int wz = originZ + lz;
                            int slZ = wz & 15;
                            int rowBase = (yBase + lz) * GRID_X;
                            int hzBase = (hy * HEAT_Z + (lz >> 1)) * HEAT_X;
                            for (int lx = xStart; lx < xEnd; lx++) {
                                int wx = originX + lx;
                                int slX = wx & 15;
                                BlockState state = section.getBlockState(slX, slY, slZ);
                                if (state.isAir()) {
                                    VOXEL_ABGR[rowBase + lx] = airSky;
                                } else {
                                    int sky;
                                    if (slY < 15 && slX > 0 && slX < 15 && slZ > 0 && slZ < 15
                                            && section.getBlockState(slX, slY + 1, slZ).isSolidRender()
                                            && section.getBlockState(slX + 1, slY, slZ).isSolidRender()
                                            && section.getBlockState(slX - 1, slY, slZ).isSolidRender()
                                            && section.getBlockState(slX, slY, slZ + 1).isSolidRender()
                                            && section.getBlockState(slX, slY, slZ - 1).isSolidRender()) {
                                        sky = 0;
                                    } else {
                                        sky = surfaceSkyLight(level, pos, wx, wy, wz, maxY);
                                    }
                                    VOXEL_ABGR[rowBase + lx] = classifyBlockVoxel(state, sky, ambientC);

                                    // Inject radiative heat energy into the smooth 32x24x32 trilinear heat field
                                    float radHeat = blockRadiativePower(state);
                                    if (radHeat > 0.0f) {
                                        int hIdx = hzBase + (lx >> 1);
                                        HEAT_A[hIdx] = Math.min(2.0f, HEAT_A[hIdx] + radHeat);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Flush crisp per-block voxel atlas
        int totalRows = GRID_Y * GRID_Z;
        for (int py = 0; py < totalRows; py++) {
            int rowBase = py * GRID_X;
            for (int lx = 0; lx < GRID_X; lx++) {
                img.setPixelABGR(lx, py, VOXEL_ABGR[rowBase + lx]);
            }
        }

        // 2 passes of separable 3D Gaussian diffusion over the tiny 32x24x32 heat field (<0.1 ms)
        // produces completely smooth, diffuse reflected heat pools with zero blocky squares!
        diffuseHeatField3D();
        diffuseHeatField3D();

        for (int hy = 0; hy < HEAT_Y; hy++) {
            int yBase = hy * HEAT_Z;
            for (int hz = 0; hz < HEAT_Z; hz++) {
                int py = yBase + hz;
                int rowBase = py * HEAT_X;
                for (int hx = 0; hx < HEAT_X; hx++) {
                    float h = Mth.clamp(HEAT_A[rowBase + hx], 0.0f, 1.0f);
                    int rByte = Math.round(h * 255.0f);
                    int gByte = Math.round(h * h * 255.0f);
                    heatImg.setPixelABGR(hx, py, (255 << 24) | (gByte << 8) | rByte);
                }
            }
        }
    }

    private static float blockRadiativePower(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.LAVA || block == Blocks.LAVA_CAULDRON) {
            return 1.35f;
        }
        if (block == Blocks.FIRE || block == Blocks.SOUL_FIRE) {
            return 1.05f;
        }
        if (block == Blocks.MAGMA_BLOCK) {
            return 0.65f;
        }
        if (block instanceof CampfireBlock
                && state.hasProperty(BlockStateProperties.LIT)
                && state.getValue(BlockStateProperties.LIT)) {
            return 0.85f;
        }
        if (block instanceof AbstractFurnaceBlock
                && state.hasProperty(BlockStateProperties.LIT)
                && state.getValue(BlockStateProperties.LIT)) {
            return 0.50f;
        }
        if (block == OverpressureItems.CHARRED_LOG) {
            return 0.35f;
        }
        if (block == Blocks.TORCH || block == Blocks.WALL_TORCH
                || block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH
                || block == Blocks.LANTERN || block == Blocks.SOUL_LANTERN) {
            return 0.38f;
        }
        return 0.0f;
    }

    private static void diffuseHeatField3D() {
        int sliceStride = HEAT_X * HEAT_Z;
        // X pass: HEAT_A -> HEAT_B
        for (int y = 0; y < HEAT_Y; y++) {
            int yOff = y * sliceStride;
            for (int z = 0; z < HEAT_Z; z++) {
                int row = yOff + z * HEAT_X;
                HEAT_B[row] = HEAT_A[row] * 0.60f + HEAT_A[row + 1] * 0.40f;
                for (int x = 1; x < HEAT_X - 1; x++) {
                    HEAT_B[row + x] = HEAT_A[row + x - 1] * 0.27f
                            + HEAT_A[row + x] * 0.46f
                            + HEAT_A[row + x + 1] * 0.27f;
                }
                HEAT_B[row + HEAT_X - 1] = HEAT_A[row + HEAT_X - 2] * 0.40f + HEAT_A[row + HEAT_X - 1] * 0.60f;
            }
        }
        // Z pass: HEAT_B -> HEAT_A
        for (int y = 0; y < HEAT_Y; y++) {
            int yOff = y * sliceStride;
            for (int z = 0; z < HEAT_Z; z++) {
                int zPrev = Math.max(0, z - 1) * HEAT_X;
                int zCurr = z * HEAT_X;
                int zNext = Math.min(HEAT_Z - 1, z + 1) * HEAT_X;
                for (int x = 0; x < HEAT_X; x++) {
                    HEAT_A[yOff + zCurr + x] = HEAT_B[yOff + zPrev + x] * 0.27f
                            + HEAT_B[yOff + zCurr + x] * 0.46f
                            + HEAT_B[yOff + zNext + x] * 0.27f;
                }
            }
        }
        // Y pass: HEAT_A -> HEAT_B -> HEAT_A
        for (int y = 0; y < HEAT_Y; y++) {
            int yPrev = Math.max(0, y - 1) * sliceStride;
            int yCurr = y * sliceStride;
            int yNext = Math.min(HEAT_Y - 1, y + 1) * sliceStride;
            for (int i = 0; i < sliceStride; i++) {
                HEAT_B[yCurr + i] = HEAT_A[yPrev + i] * 0.27f
                        + HEAT_A[yCurr + i] * 0.46f
                        + HEAT_A[yNext + i] * 0.27f;
            }
        }
        System.arraycopy(HEAT_B, 0, HEAT_A, 0, HEAT_A.length);
    }

    /**
     * Reads SKY light from the open air adjacent to a block instead of inside the solid block itself
     * (Minecraft stores SKY=0 inside solid opaque blocks, which previously froze nearby sunlit ground).
     */
    private static int surfaceSkyLight(
            ClientLevel level, BlockPos.MutableBlockPos pos, int wx, int wy, int wz, int maxY) {
        if (wy + 1 <= maxY) {
            pos.set(wx, wy + 1, wz);
            int above = level.getBrightness(LightLayer.SKY, pos);
            if (above > 0) {
                return above;
            }
        }
        int best = 0;
        pos.set(wx + 1, wy, wz);
        best = Math.max(best, level.getBrightness(LightLayer.SKY, pos));
        if (best >= 15) return best;
        pos.set(wx - 1, wy, wz);
        best = Math.max(best, level.getBrightness(LightLayer.SKY, pos));
        if (best >= 15) return best;
        pos.set(wx, wy, wz + 1);
        best = Math.max(best, level.getBrightness(LightLayer.SKY, pos));
        if (best >= 15) return best;
        pos.set(wx, wy, wz - 1);
        return Math.max(best, level.getBrightness(LightLayer.SKY, pos));
    }

    /**
     * Packs block thermal properties into ABGR for {@link NativeImage#setPixelABGR(int, int, int)}:
     * {@code R = encodedTemp}, {@code G = skyExposure}, {@code B = emissivity}, {@code A = activeHeatGlow}.
     */
    private static int classifyBlockVoxel(BlockState state, int skyLight, float ambientC) {
        if (state.isAir()) {
            // B = 0 marks air voxels so thermal.fsh can fall back cleanly on thin/cutout surfaces
            return packVoxel(ambientC, skyLight, 0, 0);
        }
        Block block = state.getBlock();

        // 1. Blazing heat emitters (lava, fire, magma, campfires)
        if (block == Blocks.LAVA || block == Blocks.LAVA_CAULDRON) {
            return packVoxel(1050.0f, skyLight, 255, 255);
        }
        if (block == Blocks.FIRE || block == Blocks.SOUL_FIRE) {
            return packVoxel(720.0f, skyLight, 255, 255);
        }
        if (block == Blocks.MAGMA_BLOCK) {
            return packVoxel(470.0f, skyLight, 250, 220);
        }
        if (block instanceof CampfireBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(540.0f, skyLight, 255, 240) : packVoxel(ambientC, skyLight, 230, 0);
        }

        // 2. Running furnaces, generators, industrial engines & lit machines (via BlockStateProperties.LIT)
        if (block instanceof CoalGeneratorBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(260.0f, skyLight, 245, 200) : packVoxel(ambientC + 2.0f, skyLight, 235, 0);
        }
        if (block instanceof IndustrialMachineBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(185.0f, skyLight, 240, 175) : packVoxel(ambientC + 1.5f, skyLight, 235, 0);
        }
        if (block instanceof AbstractFurnaceBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            float t = block == Blocks.BLAST_FURNACE ? 480.0f : 360.0f;
            return lit ? packVoxel(t, skyLight, 245, 215) : packVoxel(ambientC + 1.5f, skyLight, 235, 0);
        }

        // 3. Military powered electronics / active weapons (radars, jammers, lasers, CIWS)
        if (block instanceof LaserTurretBlock) {
            return packVoxel(130.0f, skyLight, 235, 140);
        }
        if (block instanceof RadarBlock || block instanceof JammerBlock || block instanceof CiwsBlock) {
            return packVoxel(74.0f, skyLight, 235, 95);
        }

        // 4. Flames, torches, lanterns, candles, lamps, charred burning timber
        if (block == Blocks.TORCH || block == Blocks.WALL_TORCH
                || block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH
                || block == Blocks.LANTERN || block == Blocks.SOUL_LANTERN
                || block == Blocks.JACK_O_LANTERN) {
            return packVoxel(290.0f, skyLight, 245, 190);
        }
        if (block instanceof CandleBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(240.0f, skyLight, 240, 165) : packVoxel(ambientC, skyLight, 220, 0);
        }
        if (block == OverpressureItems.CHARRED_LOG) {
            return packVoxel(145.0f, skyLight, 245, 145);
        }
        if (block instanceof LightFixtureBlock || block == Blocks.REDSTONE_LAMP) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(68.0f, skyLight, 230, 85) : packVoxel(ambientC, skyLight, 225, 0);
        }
        if (block == Blocks.GLOWSTONE || block == Blocks.SHROOMLIGHT) {
            return packVoxel(85.0f, skyLight, 235, 95);
        }
        if (block == Blocks.SEA_LANTERN) {
            return packVoxel(Math.max(ambientC + 4.0f, 26.0f), skyLight, 210, 35);
        }
        if (block == Blocks.REDSTONE_TORCH || block == Blocks.REDSTONE_WALL_TORCH) {
            boolean lit = !state.hasProperty(BlockStateProperties.LIT) || state.getValue(BlockStateProperties.LIT);
            return lit ? packVoxel(62.0f, skyLight, 225, 75) : packVoxel(ambientC, skyLight, 220, 0);
        }

        // 5. Cold thermal sinks (water, ice, snow)
        if (block == Blocks.WATER || block == Blocks.BUBBLE_COLUMN) {
            return packVoxel(Math.min(ambientC - 5.5f, 11.0f), skyLight, 115, 0);
        }
        if (block == Blocks.ICE || block == Blocks.PACKED_ICE || block == Blocks.BLUE_ICE
                || block == Blocks.FROSTED_ICE) {
            return packVoxel(-9.0f, skyLight, 155, 0);
        }
        if (block == Blocks.SNOW || block == Blocks.SNOW_BLOCK || block == Blocks.POWDER_SNOW) {
            return packVoxel(-5.5f, skyLight, 170, 0);
        }

        // 6. LWIR-opaque glass (real thermal cameras cannot see through glass!)
        if (block == Blocks.GLASS || block == Blocks.GLASS_PANE || block == Blocks.TINTED_GLASS
                || block instanceof StainedGlassBlock || block instanceof StainedGlassPaneBlock
                || block instanceof TransparentBlock) {
            return packVoxel(ambientC - 1.5f, skyLight, 20, 0);
        }

        // 7. Non-solid vegetation (short/tall grass, flowers, ferns, bushes, crops, vines) -> B = 180
        //    Distinctly tagged so thermal.fsh never bleeds nearby animal heat onto grass blades!
        if (block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS
                || block == Blocks.FERN || block == Blocks.LARGE_FERN || block == Blocks.VINE
                || (state.getFluidState().isEmpty()
                && state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty())) {
            return packVoxel(ambientC - 3.2f, skyLight, 180, 0);
        }
        // Solid leafy foliage blocks (tree leaves)
        if (block instanceof LeavesBlock) {
            return packVoxel(ambientC - 3.2f, skyLight, 196, 0);
        }
        if (block == Blocks.SAND || block == Blocks.RED_SAND || block == Blocks.SANDSTONE
                || block == Blocks.TERRACOTTA) {
            return packVoxel(ambientC + 2.8f, skyLight, 245, 0);
        }
        return packVoxel(ambientC + 0.8f, skyLight, 235, 0);
    }

    private static int packVoxel(float tempC, int skyLight, int emissivity, int activeGlow) {
        int r = Mth.clamp(Math.round(ThermalPalette.encodeVoxelTemp(tempC) * 255.0f), 0, 255);
        int g = Mth.clamp(Math.round((skyLight / 15.0f) * 255.0f), 0, 255);
        int b = Mth.clamp(emissivity, 0, 255);
        int a = Mth.clamp(activeGlow, 0, 255);
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    private static void updateSpotPyrometer(
            Minecraft mc, ClientLevel level, Vec3 camPos, ThermalSignatureModel.SensorFrameParams frame) {
        Entity camEntity = mc.getCameraEntity();
        if (camEntity == null) {
            lastSpotTempC = frame.ambientTempC();
            return;
        }
        Vec3 look = camEntity.getViewVector(1.0f);
        Vec3 end = camPos.add(look.scale(SPOT_RAY_MAX));

        BlockHitResult blockHit = level.clip(new ClipContext(
                camPos, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, camEntity));
        double maxDist = blockHit.getType() == HitResult.Type.MISS
                ? SPOT_RAY_MAX
                : blockHit.getLocation().distanceTo(camPos);

        float bestTemp = Float.NaN;
        double bestDist = maxDist;
        AABB rayBounds = new AABB(camPos, end).inflate(1.5);
        for (Entity entity : level.getEntities(camEntity, rayBounds, Entity::isAlive)) {
            if (entity.isInvisible()) {
                continue;
            }
            float eTemp = classifyEntityMaskTempC(entity, frame.ambientTempC(), 1.0f);
            if (Float.isNaN(eTemp)) {
                continue;
            }
            var hit = entity.getBoundingBox().inflate(0.15).clip(camPos, end);
            if (hit.isPresent()) {
                double d = hit.get().distanceTo(camPos);
                if (d < bestDist) {
                    bestDist = d;
                    bestTemp = eTemp;
                }
            }
        }
        for (ThermalEmitter e : EMITTERS) {
            double rx = e.relX();
            double ry = e.relY();
            double rz = e.relZ();
            double proj = rx * look.x + ry * look.y + rz * look.z;
            if (proj <= 0.2 || proj >= bestDist) {
                continue;
            }
            double px = look.x * proj - rx;
            double py = look.y * proj - ry;
            double pz = look.z * proj - rz;
            double hitR = Math.max(0.6, e.extra());
            if (px * px + py * py + pz * pz <= hitR * hitR) {
                bestDist = proj;
                bestTemp = e.tempC();
            }
        }
        if (!Float.isNaN(bestTemp)) {
            lastSpotTempC = bestTemp;
            return;
        }
        if (blockHit.getType() == HitResult.Type.MISS) {
            float sunDot = (float) Math.max(0.0, look.x * lastSunDirX + look.y * lastSunDirY + look.z * lastSunDirZ);
            float sunSpike = lastSunDirY > -0.05f ? (float) Math.pow(sunDot, 16.0) * 600.0f : 0.0f;
            lastSpotTempC = frame.skyTempC() + sunSpike;
            return;
        }
        BlockPos hitPos = blockHit.getBlockPos();
        BlockState st = level.getBlockState(hitPos);
        int sky = level.getBrightness(LightLayer.SKY, hitPos.relative(blockHit.getDirection()));
        int packed = classifyBlockVoxel(st, sky, frame.ambientTempC());
        float baseC = ThermalPalette.decodeVoxelTemp((packed & 0xFF) / 255.0f);
        int activeGlow = (packed >>> 24) & 0xFF;
        if (activeGlow < 128) {
            Vec3 n = Vec3.atLowerCornerOf(blockHit.getDirection().getUnitVec3i());
            float ndl = (float) Math.max(0.0, n.x * lastSunDirX + n.y * lastSunDirY + n.z * lastSunDirZ);
            baseC += frame.solarHeatBoostC() * (sky / 15.0f) * (0.28f + 0.72f * ndl);
        }
        lastSpotTempC = baseC;
    }
}
