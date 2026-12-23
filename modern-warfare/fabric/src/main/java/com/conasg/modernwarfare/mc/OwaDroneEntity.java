package com.conasg.modernwarfare.mc;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * The one-way attack drone (Shahed-136 style): a slow, cheap, long-legged member of the cruise-missile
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

    public OwaDroneEntity(EntityType<? extends OwaDroneEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            prevPropSpinRad = propSpinRad;
            double speedBps = getDeltaMovement().length() * 20.0;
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

    /** How far the engine has run up: 0 stopped, 1 full speed. */
    public float engineSpool() {
        return Math.max(0.0f, spool);
    }

    public float propSpinRad(float partialTick) {
        return prevPropSpinRad + (propSpinRad - prevPropSpinRad) * partialTick;
    }

    @Override
    protected String broadcastName() {
        return "Strike drone";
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
