package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernengineering.mc.CoalGeneratorBlock;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lightweight client-side thermal state tracker that feeds {@link ThermalPostEffect} and
 * {@link ThermalEntityMaskRenderer} with zero CPU voxel-grid scanning:
 * <ul>
 *   <li>Computes per-frame environmental AGC, daytime solar washout, and true Minecraft sun vector ({@code Z = 0}).</li>
 *   <li>Collects volumetric aerial emitters (Overpressure fireballs, mushroom caps/stems, and missile exhaust plumes).</li>
 *   <li>Classifies live entities and running block-entities (generators, furnaces, radars, campfires) for the
 *       pixel-exact 3D thermal mask pass.</li>
 * </ul>
 */
public final class ClientThermalWorld {

    public static final int MAX_EMITTERS = 48;
    private static final double ENTITY_SCAN_RADIUS = 128.0;
    private static final double SPOT_RAY_MAX = 96.0;

    /**
     * One world-space volumetric thermal plume packed into 3 {@code vec4}s for {@code thermal.fsh}:
     * {@code (relX, relY, relZ, tempC)}, {@code (p1x, p1y, p1z, shapeCode)},
     * {@code (p2x, p2y, p2z, extra)}.
     */
    public record ThermalEmitter(
            float relX, float relY, float relZ, float tempC,
            float p1x, float p1y, float p1z, float shapeAndGlow,
            float p2x, float p2y, float p2z, float extra,
            float priority) {
    }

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

    public static float spotTempC() {
        return lastSpotTempC;
    }

    public static List<ThermalEmitter> emitters() {
        return EMITTERS;
    }

    /**
     * Updates dynamic aerial emitters, sun direction, and AGC parameters for the current frame.
     * Invoked only when thermal vision is active (zero overhead when off).
     */
    public static void updateFrame(Minecraft mc, ClientLevel level, Vec3 camPos, float partialTick) {
        updateSunVector(level, camPos);

        EMITTERS.clear();
        float hottestSceneC = 20.0f;

        ThermalSignatureModel.EnvironmentKind env = environmentOf(level);
        BlockPos camBlock = BlockPos.containing(camPos.x, camPos.y, camPos.z);
        float biomeTemp = level.getBiome(camBlock).value().getBaseTemperature();
        float rain = level.getRainLevel(partialTick);
        float skyExposure = level.getBrightness(LightLayer.SKY, camBlock) / 15.0f;

        ThermalSignatureModel.SensorFrameParams prelim = ThermalSignatureModel.computeSensorFrame(
                env, biomeTemp, camPos.y, lastSunDirY, rain, skyExposure, 40.0f);
        float ambientC = prelim.ambientTempC();

        hottestSceneC = Math.max(hottestSceneC, collectBlastEmitters(camPos, partialTick));
        hottestSceneC = Math.max(hottestSceneC, collectEntityEmitters(mc, level, camPos, partialTick, ambientC));

        if (EMITTERS.size() > MAX_EMITTERS) {
            EMITTERS.sort(Comparator.comparingDouble((ThermalEmitter e) -> -e.priority()));
            EMITTERS.subList(MAX_EMITTERS, EMITTERS.size()).clear();
        }

        if (!hasSmoothedAgc) {
            smoothedHottestC = hottestSceneC;
            hasSmoothedAgc = true;
        } else {
            smoothedHottestC += (hottestSceneC - smoothedHottestC) * 0.12f;
        }
        lastFrameParams = ThermalSignatureModel.computeSensorFrame(
                env, biomeTemp, camPos.y, lastSunDirY, rain, skyExposure, smoothedHottestC);

        // Only run the spot pyrometer raycast for the FPV drone camera OSD
        if (ThermalPostEffect.isFpvThermalActive()) {
            updateSpotPyrometer(mc, level, camPos, lastFrameParams);
        }
    }

    private static void updateSunVector(ClientLevel level, Vec3 camPos) {
        try {
            float sunAngleRad = level.environmentAttributes()
                    .getValue(EnvironmentAttributes.SUN_ANGLE, camPos) * ((float) Math.PI / 180.0f);
            // Minecraft's sun travels strictly in the X-Y plane (Z = 0)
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

            // 1. Blazing incandescent fireball core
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

            // 2. Buoyant hot mushroom cap (superheated combustion gases cooling as they rise)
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

                // 3. Rising hot thermal stem column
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
     * Classifies a live entity's physical surface temperature in Celsius for
     * {@link ThermalEntityMaskRenderer}, or returns {@link Float#NaN} if thermally passive.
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

    /**
     * Classifies running machines, radars, furnaces, and lit campfires (from chunk block-entities)
     * so they glow accurately in 3D thermal vision even when not emitting bright orange light.
     * Returns {@link Float#NaN} for cold or inactive blocks.
     */
    public static float classifyHotBlockEntityTempC(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CampfireBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? 540.0f : Float.NaN;
        }
        if (block instanceof CoalGeneratorBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? 240.0f : Float.NaN;
        }
        if (block instanceof IndustrialMachineBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? 165.0f : Float.NaN;
        }
        if (block instanceof AbstractFurnaceBlock) {
            boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
            return lit ? (block == Blocks.BLAST_FURNACE ? 460.0f : 320.0f) : Float.NaN;
        }
        if (block instanceof LaserTurretBlock) {
            return 125.0f;
        }
        if (block instanceof RadarBlock || block instanceof JammerBlock || block instanceof CiwsBlock) {
            return 72.0f;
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
        BlockState st = level.getBlockState(blockHit.getBlockPos());
        float hotBlock = classifyHotBlockEntityTempC(st);
        if (!Float.isNaN(hotBlock)) {
            lastSpotTempC = hotBlock;
            return;
        }
        Block block = st.getBlock();
        if (block == Blocks.LAVA || block == Blocks.LAVA_CAULDRON) {
            lastSpotTempC = 1050.0f;
        } else if (block == Blocks.FIRE || block == Blocks.SOUL_FIRE) {
            lastSpotTempC = 720.0f;
        } else if (block == Blocks.MAGMA_BLOCK) {
            lastSpotTempC = 470.0f;
        } else if (block == OverpressureItems.CHARRED_LOG) {
            lastSpotTempC = 145.0f;
        } else if (block == Blocks.WATER || block == Blocks.BUBBLE_COLUMN) {
            lastSpotTempC = Math.min(frame.ambientTempC() - 5.5f, 11.0f);
        } else if (block == Blocks.ICE || block == Blocks.PACKED_ICE || block == Blocks.BLUE_ICE) {
            lastSpotTempC = -9.0f;
        } else if (block == Blocks.SNOW || block == Blocks.SNOW_BLOCK) {
            lastSpotTempC = -5.5f;
        } else {
            int sky = level.getBrightness(LightLayer.SKY, blockHit.getBlockPos().relative(blockHit.getDirection()));
            Vec3 n = Vec3.atLowerCornerOf(blockHit.getDirection().getUnitVec3i());
            float ndl = (float) Math.max(0.0, n.x * lastSunDirX + n.y * lastSunDirY + n.z * lastSunDirZ);
            lastSpotTempC = frame.ambientTempC() + frame.solarHeatBoostC() * (sky / 15.0f) * (0.28f + 0.72f * ndl);
        }
    }
}
