package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Tracks loaded batteries and coordinates fire across batteries sharing a wired radar. */
public final class BatteryInstallation {

    private static final Set<BatteryInstallation> ACTIVE = new HashSet<>();

    private final BatteryBlockEntity owner;
    private final RadarLinks radarLinks;
    private final BooleanSupplier readyToEngage;
    private final Supplier<Vec3> muzzlePosition;

    public BatteryInstallation(BatteryBlockEntity owner, RadarLinks radarLinks,
                               BooleanSupplier readyToEngage, Supplier<Vec3> muzzlePosition) {
        this.owner = owner;
        this.radarLinks = radarLinks;
        this.readyToEngage = readyToEngage;
        this.muzzlePosition = muzzlePosition;
    }

    public void connect() {
        ACTIVE.add(this);
    }

    public void disconnect() {
        ACTIVE.remove(this);
    }

    public static List<BatteryBlockEntity> activeBatteries() {
        List<BatteryBlockEntity> batteries = new ArrayList<>(ACTIVE.size());
        for (BatteryInstallation installation : ACTIVE) {
            batteries.add(installation.owner);
        }
        return List.copyOf(batteries);
    }

    /** Every threat with a live interceptor from this wired installation. */
    public Set<Integer> engagedThreats() {
        Set<Integer> engaged = new HashSet<>();
        for (BatteryInstallation installation : ACTIVE) {
            if (isActiveSibling(installation) && sharesRadarWith(installation)) {
                engaged.addAll(installation.owner.engagedTargetIds());
            }
        }
        return engaged;
    }

    /** Whether another ready battery has a shorter (or tie-break-winning) shot on this threat. */
    public boolean hasBetterShot(Entity threat, double ownerTime, MissileConfig config) {
        Vec3 threatPosition = threat.position();
        Vec3 threatVelocity = threat.getDeltaMovement().scale(20.0);
        for (BatteryInstallation installation : ACTIVE) {
            if (installation == this
                    || installation.owner.getClass() != owner.getClass()
                    || !isActiveSibling(installation)
                    || !sharesRadarWith(installation)
                    || !installation.readyToEngage.getAsBoolean()) {
                continue;
            }
            Optional<InterceptSolver.Solution> solution = InterceptSolver.solve(
                    Conv.core(installation.muzzlePosition.get()), config.terminalSpeed(),
                    Conv.core(threatPosition), Conv.core(threatVelocity));
            if (solution.isEmpty() || solution.get().time() > config.maxFlightTime()) {
                continue;
            }
            double siblingTime = solution.get().time();
            if (siblingTime < ownerTime - 1.0e-6
                    || (Math.abs(siblingTime - ownerTime) <= 1.0e-6
                    && installation.owner.getBlockPos().asLong() < owner.getBlockPos().asLong())) {
                return true;
            }
        }
        return false;
    }

    private boolean isActiveSibling(BatteryInstallation installation) {
        return !installation.owner.isRemoved() && installation.owner.getLevel() == owner.getLevel();
    }

    private boolean sharesRadarWith(BatteryInstallation installation) {
        return installation == this || radarLinks.sharesRadarWith(installation.radarLinks);
    }
}
