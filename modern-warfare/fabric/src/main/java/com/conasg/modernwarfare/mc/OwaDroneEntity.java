package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.flight.CradleDrop;
import com.conasg.modernwarfare.core.flight.RailLaunch;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The one-way attack drone: a slow, cheap, long-legged member of the cruise-missile
 * family — launched from a rail; same console salvos, guidance core and warhead seam; only the airframe differs
 * (see {@link OwaDroneItem#airframeConfig()}). Slow cruise means minutes of exposure to air defence
 * and small-arms fire; the fragile composite airframe can be shot down by players (bows, crossbows,
 * or gun mods) as well as CIWS/HEL/SAMs.
 */
public class OwaDroneEntity extends CruiseMissileEntity {

    /** Small, slow, low: seen at well under nominal radar range (between a quad and a missile). */
    public static final double SIGNATURE = 0.65;

    /** Probability a lethal bullet/projectile hit cripples the drone into a flaming tumble vs mid-air cook-off. */
    private static final double SMALL_ARMS_TUMBLE_CHANCE = 0.55;

    /** Base pusher-propeller spin rate in cruise (revolutions per tick). */
    private static final float BASE_PROP_REV_PER_TICK = 1.25f;

    /** How the propeller stands while the engine is off (radians). */
    public static final float PARKED_PROP = (float) Math.toRadians(28.0);
    private static final float SPOOL_STEP = 1.0f / 18.0f;

    /** Client-side integrated propeller phase (radians) so RPM surges smoothly during terminal dive. */
    private float propSpinRad = PARKED_PROP;
    private float prevPropSpinRad = PARKED_PROP;
    private float spool = -1.0f;

    /** Seen by each game for itself: whether the launch cradle is still under it, for how long the booster has burnt, and its fall. */
    private boolean onCradle;
    private int boosted;
    @Nullable
    private CradleDrop cradleDrop;
    private int cradleFell;
    private float cradleYaw;
    private float cradlePitch;

    public OwaDroneEntity(EntityType<? extends OwaDroneEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            prevPropSpinRad = propSpinRad;
            double speedBps = getDeltaMovement().length() * 20.0;
            tickCradle(speedBps);
            boolean running = speedBps > 0.06 || isLeavingLauncher();
            if (spool < 0.0f) { // first seen: starting up on the launcher, or already flying
                spool = running && !isLeavingLauncher() ? 1.0f : 0.0f;
            }
            if (running) {
                spool = Math.min(1.0f, spool + SPOOL_STEP);
                double rpmMult = 1.0 + Math.clamp((speedBps - 20.0) / 16.0, 0.0, 0.95);
                propSpinRad += (float) (BASE_PROP_REV_PER_TICK * spool * rpmMult * Math.PI * 2.0);
            }
        }
    }

    private void tickCradle(double speed) {
        if (isLeavingLauncher() && !isMotorBurning() && speed < 0.5) {
            onCradle = true;
        }
        CradleDrop drop = cradleDrop;
        if (onCradle && isMotorBurning() && ++boosted > RailLaunch.BOOST * 20) {
            onCradle = false;
            // As fast as it is seen to move here, or the cradle would shoot ahead of it
            Vec3 moved = position().subtract(xo, yo, zo);
            cradleDrop = new CradleDrop(Conv.core(position()), Conv.core(moved.scale(20)), Conv.core(belly(nose(1))));
            cradlePitch = getXRot();
            cradleYaw = getYRot();
        }
        if (drop != null) {
            Vec3 at = Conv.mc(drop.at(++cradleFell / 20.0));
            if (at.y < level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x), Mth.floor(at.z)) || cradleFell > 300) {
                for (int i = 0; i < 8; i++) {
                    level().addParticle(ParticleTypes.POOF, at.x, at.y + 0.4, at.z, (random.nextDouble() - 0.5) * 0.2, 0.05, (random.nextDouble() - 0.5) * 0.2);
                }
                cradleDrop = null;
            }
        }
    }

    /** The way its belly faces. */
    public static Vec3 belly(Vec3 nose) {
        return nose.scale(nose.y).subtract(0, 1, 0).normalize();
    }

    public boolean isOnCradle() {
        return onCradle;
    }

    /** Where its cradle is while that falls, or null. */
    @Nullable
    public FallenCradle fallingCradle(float partialTick) {
        CradleDrop drop = cradleDrop;
        if (drop == null) {
            return null;
        }
        double time = (cradleFell - 1 + partialTick) / 20.0;
        return new FallenCradle(Conv.mc(drop.at(time)), cradleYaw, cradlePitch - (float) drop.tumble(time));
    }

    public record FallenCradle(Vec3 at, float yaw, float pitch) {
    }

    /** How far the engine has run up: 0 stopped, 1 full speed. */
    public float engineSpool() {
        return Math.max(0.0f, spool);
    }

    public float propSpinRad(float partialTick) {
        return prevPropSpinRad + (propSpinRad - prevPropSpinRad) * partialTick;
    }

    @Override
    protected String broadcastName() {
        return "Kamikaze drone";
    }

    @Override
    public float maxAirframeHealth() {
        return 10.0f;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public float getPickRadius() {
        return 0.15f;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isInvulnerableToBase(source) || amount <= 0f) {
            return false;
        }
        return applyPointDefenseDamage(level, amount, SMALL_ARMS_TUMBLE_CHANCE);
    }
}
