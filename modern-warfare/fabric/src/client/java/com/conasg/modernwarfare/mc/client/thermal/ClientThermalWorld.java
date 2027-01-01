package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernengineering.mc.GeneratorBlock;
import com.conasg.modernengineering.mc.LightFixtureBlock;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import com.conasg.modernwarfare.core.thermal.ThermalPalette;
import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CiwsBlock;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.TowMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.JammerBlock;
import com.conasg.modernwarfare.mc.LaserTurretBlock;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.RadarBlock;
import com.conasg.overpressure.mc.burn.CharredLogBlock;
import com.conasg.overpressure.mc.client.ClientBlastManager;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import com.conasg.modernwarfare.mc.body.BodyEntity;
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
    private static final double LEAST_SCAN_RADIUS = 128.0;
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
    private static float lastSunDirX = 0f;
    private static float lastSunDirY = -1f;
    private static float lastSunDirZ = 0f;
    private static float lastSpotTempC = 15.0f;

    private ClientThermalWorld() {
    }

    public static void clear() {
        EMITTERS.clear();
        ThermalView.PLAYER.forget();
    }

    /** The sensor settings of the player's own view. */
    public static ThermalSignatureModel.SensorFrameParams frameParams() {
        return ThermalView.PLAYER.frame;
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
    public static void updateFrame(
            Minecraft mc, ClientLevel level, Vec3 camPos, Vec3 lookDir, float partialTick,
            boolean spotMeter, ThermalView view) {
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

        // Active blasts (fireballs + turbulent 3D mushroom clouds) are captured pixel-exact via BlastPostEffect;
        // EMITTERS carries flying missile/rocket exhaust plumes and flaming projectiles.
        hottestSceneC = Math.max(hottestSceneC, collectBlastAgcPeak(camPos, partialTick));
        hottestSceneC = Math.max(hottestSceneC, collectEntityEmitters(mc, level, camPos, partialTick, ambientC, view));

        if (EMITTERS.size() > MAX_EMITTERS) {
            EMITTERS.sort(Comparator.comparingDouble((ThermalEmitter e) -> -e.priority()));
            EMITTERS.subList(MAX_EMITTERS, EMITTERS.size()).clear();
        }

        view.hottestC = view.hottestC < 0f ? hottestSceneC
                : view.hottestC + (hottestSceneC - view.hottestC) * 0.12f;
        view.frame = ThermalSignatureModel.computeSensorFrame(
                env, biomeTemp, camPos.y, lastSunDirY, rain, skyExposure, view.hottestC);

        if (spotMeter) {
            updateSpotPyrometer(mc, level, camPos, lookDir, view.frame);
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

    /** Contributes active explosion temperatures to AGC without spawning crude geometric blast shapes. */
    private static float collectBlastAgcPeak(Vec3 camPos, float partialTick) {
        float hottest = 0.0f;
        List<ClientBlastManager.ActiveBlastThermal> blasts = ClientBlastManager.activeThermalSources(partialTick);
        for (ClientBlastManager.ActiveBlastThermal b : blasts) {
            double rx = b.x() - camPos.x;
            double ry = b.baseY() - camPos.y;
            double rz = b.z() - camPos.z;
            if (rx * rx + ry * ry + rz * rz > 480.0 * 480.0) {
                continue;
            }
            float fbTempC = ThermalSignatureModel.blastTemperatureC(
                    b.energyMJ(), b.ageSec(), b.durationSec(), b.nuclear());
            hottest = Math.max(hottest, fbTempC);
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
            if (missile instanceof GravityBombEntity) {
                return ambientC + 6.0f;
            }
            return 240.0f;
        }
        if (entity instanceof TowMissileEntity || entity instanceof HunterMissileEntity) {
            return 420.0f;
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
        if (entity instanceof BodyEntity body) {
            float warm = ThermalSignatureModel.entityTemperatureC(ThermalSignatureModel.EntityThermalClass.PLAYER, ambientC, false, 0, 0.5f);
            return Mth.lerp((float) body.warmth(), ambientC, warm);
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
        if (block instanceof GeneratorBlock) {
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

    /**
     * Fast palette predicate passed to {@code LevelChunkSection.maybeHas(...)} so 99% of subchunks
     * are skipped in O(palette size) while charred logs, lava, fire, magma, torches, lanterns,
     * candles, and lit lamps are discovered accurately out to 80 blocks.
     */
    public static boolean isHotNonBlockEntity(BlockState state) {
        return !Float.isNaN(classifyHotNonBlockEntityTempC(state));
    }

    /**
     * Classifies non-BlockEntity hot blocks (charred logs, lava, fire, magma, torches, lanterns,
     * lit candles/lamps) for {@link ThermalEntityMaskRenderer}. Returns {@link Float#NaN} if cold.
     */
    public static float classifyHotNonBlockEntityTempC(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.LAVA || block == Blocks.LAVA_CAULDRON) {
            return 1050.0f;
        }
        if (block == Blocks.FIRE || block == Blocks.SOUL_FIRE) {
            return 720.0f;
        }
        if (block == Blocks.MAGMA_BLOCK) {
            return 470.0f;
        }
        if (block == Blocks.TORCH || block == Blocks.WALL_TORCH
                || block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH
                || block == Blocks.LANTERN || block == Blocks.SOUL_LANTERN
                || block == Blocks.JACK_O_LANTERN) {
            return 290.0f;
        }
        if (block instanceof CandleBlock) {
            return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)
                    ? 240.0f : Float.NaN;
        }
        if (block == OverpressureItems.CHARRED_LOG) {
            return state.hasProperty(CharredLogBlock.SMOLDERING) && state.getValue(CharredLogBlock.SMOLDERING)
                    ? 88.0f : Float.NaN;
        }
        if (block == Blocks.GLOWSTONE || block == Blocks.SHROOMLIGHT) {
            return 85.0f;
        }
        if (block instanceof LightFixtureBlock || block == Blocks.REDSTONE_LAMP) {
            return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)
                    ? 68.0f : Float.NaN;
        }
        if (block == Blocks.REDSTONE_TORCH || block == Blocks.REDSTONE_WALL_TORCH) {
            return (!state.hasProperty(BlockStateProperties.LIT) || state.getValue(BlockStateProperties.LIT))
                    ? 62.0f : Float.NaN;
        }
        return Float.NaN;
    }

    private static float collectEntityEmitters(
            Minecraft mc, ClientLevel level, Vec3 camPos, float partialTick, float ambientC, ThermalView view) {
        float hottest = 0.0f;
        Entity camEntity = mc.getCameraEntity();
        boolean firstPerson = view.ownEyes && mc.options.getCameraType().isFirstPerson();
        double reach = Math.max(LEAST_SCAN_RADIUS, view.entityRange);
        AABB box = new AABB(
                camPos.x - reach, camPos.y - 96.0, camPos.z - reach,
                camPos.x + reach, camPos.y + 128.0, camPos.z + reach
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
            if (distSq > reach * reach) {
                continue;
            }
            float dist = (float) Math.sqrt(distSq);

            if (entity instanceof CruiseMissileEntity missile && !(missile instanceof GravityBombEntity)) {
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
            Minecraft mc, ClientLevel level, Vec3 camPos, Vec3 look,
            ThermalSignatureModel.SensorFrameParams frame) {
        Entity camEntity = mc.getCameraEntity();
        if (camEntity == null) {
            lastSpotTempC = frame.ambientTempC();
            return;
        }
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
            boolean smoldering = st.hasProperty(CharredLogBlock.SMOLDERING)
                    && st.getValue(CharredLogBlock.SMOLDERING);
            lastSpotTempC = smoldering ? 88.0f : frame.ambientTempC() + 2.0f;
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
