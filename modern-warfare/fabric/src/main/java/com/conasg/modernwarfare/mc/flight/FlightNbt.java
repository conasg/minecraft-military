package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import net.minecraft.nbt.CompoundTag;

/** Shared, version-ready NBT codecs for persisted flight state. */
public final class FlightNbt {

    public static final int SNAPSHOT_VERSION = 1;

    private FlightNbt() {
    }

    public static boolean isSupported(CompoundTag tag) {
        return !tag.contains("Version") || tag.getIntOr("Version", 0) <= SNAPSHOT_VERSION;
    }

    public static void writeVec(CompoundTag tag, String key, Vec3 value) {
        CompoundTag vector = new CompoundTag();
        vector.putDouble("x", value.x());
        vector.putDouble("y", value.y());
        vector.putDouble("z", value.z());
        tag.put(key, vector);
    }

    public static Vec3 readVec(CompoundTag tag, String key) {
        CompoundTag vector = tag.getCompoundOrEmpty(key);
        return new Vec3(vector.getDoubleOr("x", 0.0), vector.getDoubleOr("y", 0.0), vector.getDoubleOr("z", 0.0));
    }

    public static CompoundTag writeMissileConfig(MissileConfig config) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("gravity", config.gravity());
        tag.putDouble("maxThrustAccel", config.maxThrustAccel());
        tag.putDouble("dragCoeff", config.dragCoeff());
        tag.putDouble("aeroTurnCoeff", config.aeroTurnCoeff());
        tag.putDouble("maxLateralG", config.maxLateralG());
        tag.putDouble("ejectSpeed", config.ejectSpeed());
        tag.putDouble("ignitionDelay", config.ignitionDelay());
        tag.putDouble("clearanceHeight", config.clearanceHeight());
        tag.putDouble("tipOverTime", config.tipOverTime());
        tag.putDouble("acquisitionExitSpeed", config.acquisitionExitSpeed());
        tag.putDouble("cruiseClearance", config.cruiseClearance());
        tag.putDouble("lookAhead", config.lookAhead());
        tag.putDouble("maxClimbAngleRad", config.maxClimbAngleRad());
        tag.putDouble("maxDescentAngleRad", config.maxDescentAngleRad());
        tag.putDouble("terminalRange", config.terminalRange());
        tag.putDouble("popUpHeight", config.popUpHeight());
        tag.putDouble("commitRange", config.commitRange());
        tag.putDouble("hitRadius", config.hitRadius());
        tag.putDouble("maxFlightTime", config.maxFlightTime());
        tag.putDouble("minWorldY", config.minWorldY());
        tag.putDouble("burnTime", config.burnTime());
        tag.putDouble("coastDragCoeff", config.coastDragCoeff());
        tag.putDouble("turnDrag", config.turnDrag());
        tag.putDouble("seekerLag", config.seekerLag());
        return tag;
    }

    public static MissileConfig readMissileConfig(CompoundTag tag) {
        return new MissileConfig(
                tag.getDoubleOr("gravity", 0.0), tag.getDoubleOr("maxThrustAccel", 0.0), tag.getDoubleOr("dragCoeff", 0.0),
                tag.getDoubleOr("aeroTurnCoeff", 0.0), tag.getDoubleOr("maxLateralG", 0.0), tag.getDoubleOr("ejectSpeed", 0.0),
                tag.getDoubleOr("ignitionDelay", 0.0), tag.getDoubleOr("clearanceHeight", 0.0), tag.getDoubleOr("tipOverTime", 0.0),
                tag.getDoubleOr("acquisitionExitSpeed", 0.0), tag.getDoubleOr("cruiseClearance", 0.0), tag.getDoubleOr("lookAhead", 0.0),
                tag.getDoubleOr("maxClimbAngleRad", 0.0), tag.getDoubleOr("maxDescentAngleRad", 0.0), tag.getDoubleOr("terminalRange", 0.0),
                tag.getDoubleOr("popUpHeight", 0.0), tag.getDoubleOr("commitRange", 0.0), tag.getDoubleOr("hitRadius", 0.0),
                tag.getDoubleOr("maxFlightTime", 0.0), tag.getDoubleOr("minWorldY", 0.0),
                tag.getDoubleOr("burnTime", Double.POSITIVE_INFINITY),
                tag.getDoubleOr("coastDragCoeff", tag.getDoubleOr("dragCoeff", 0.0)),
                tag.getDoubleOr("turnDrag", 0.0), tag.getDoubleOr("seekerLag", 0.0));
    }

    public static CompoundTag writeBallisticConfig(BallisticConfig config) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("gravity", config.gravity());
        tag.putDouble("boostAccel", config.boostAccel());
        tag.putDouble("burnTime", config.burnTime());
        tag.putDouble("pitchOverStart", config.pitchOverStart());
        tag.putDouble("dragCoeff", config.dragCoeff());
        tag.putDouble("ejectSpeed", config.ejectSpeed());
        tag.putDouble("minLoftDeg", config.minLoftDeg());
        tag.putDouble("maxLoftDeg", config.maxLoftDeg());
        tag.putDouble("hitRadius", config.hitRadius());
        tag.putDouble("maxFlightTime", config.maxFlightTime());
        tag.putDouble("minWorldY", config.minWorldY());
        tag.putDouble("reentryHandoff", config.reentryHandoff());
        tag.putBoolean("railLaunch", config.railLaunch());
        tag.putDouble("coastTime", config.coastTime());
        tag.putDouble("steering", config.steering());
        return tag;
    }

    public static BallisticConfig readBallisticConfig(CompoundTag tag) {
        return new BallisticConfig(
                tag.getDoubleOr("gravity", 0.0), tag.getDoubleOr("boostAccel", 0.0), tag.getDoubleOr("burnTime", 0.0),
                tag.getDoubleOr("pitchOverStart", 0.0), tag.getDoubleOr("dragCoeff", 0.0), tag.getDoubleOr("ejectSpeed", 0.0),
                tag.getDoubleOr("minLoftDeg", 0.0), tag.getDoubleOr("maxLoftDeg", 0.0), tag.getDoubleOr("hitRadius", 0.0),
                tag.getDoubleOr("maxFlightTime", 0.0), tag.getDoubleOr("minWorldY", 0.0), tag.getDoubleOr("reentryHandoff", 0.0),
                tag.getBooleanOr("railLaunch", false), tag.getDoubleOr("coastTime", 0.0), tag.getDoubleOr("steering", 0.0));
    }
}
