package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/** The camera in a ball under a drone. It is pointed at a place, and stays on that however the drone flies. */
public final class DroneCamera {

    private static final double WIDE = 60;
    private static final double CLOSE = 3;
    private static final double SEES = 256;
    private static final double SEES_FROM_ABOVE = 400;
    private static final double RESTING_PITCH = 38;
    private static final double SLEWS = 9;
    /** How far it may have flown since the picture that somebody clicks, in blocks. */
    private static final double OLDEST_PICTURE = 40;

    private final VehicleEntity vehicle;
    /** Where it is on the drone. */
    private final Vec3 mounted;
    private double yaw;
    private double pitch = RESTING_PITCH;
    private double fov = WIDE;
    private boolean thermal;
    /** The spot that it is kept on, or null while it looks ahead. */
    @Nullable
    private Vec3 watched;

    public DroneCamera(VehicleEntity vehicle, Vec3 mounted) {
        this.vehicle = vehicle;
        this.mounted = mounted;
    }

    /** As it is before a flight. */
    void reset() {
        watched = null;
        fov = WIDE;
    }

    @Nullable
    public Vec3 watched() {
        return watched;
    }

    /** Keeps it on something that somebody else follows. */
    public void keepOn(Vec3 spot) {
        watched = spot;
    }

    /**
     * Turns it, every tick.
     *
     * @param otherwise what to look at while nobody has pointed it anywhere, or null for ahead
     */
    public void aim(@Nullable Vec3 otherwise) {
        Vec3 spot = watched != null ? watched : otherwise;
        double wantedYaw = heading(vehicle.state());
        double wantedPitch = RESTING_PITCH;
        if (spot != null) {
            Vec3 way = spot.sub(eye());
            wantedYaw = Math.toDegrees(Math.atan2(-way.x(), way.z()));
            wantedPitch = Math.toDegrees(Math.atan2(-way.y(), way.horizontalLength()));
        }
        double by = watched != null ? 180 : SLEWS;
        yaw = Mth.wrapDegrees(yaw + Math.clamp(Mth.wrapDegrees(wantedYaw - yaw), -by, by));
        pitch += Math.clamp(wantedPitch - pitch, -by, by);
    }

    /** Which way a drone goes, or faces while it stands or hovers, in the game's degrees. */
    public static double heading(VehicleState s) {
        Vec3 way = s.velocity().horizontalLength() > 3 ? s.velocity() : s.forward();
        return Math.toDegrees(Math.atan2(-way.x(), way.z()));
    }

    public Vec3 eye() {
        return vehicle.state().toWorld(mounted);
    }

    /** What its feed goes by. */
    public BlockPos id() {
        return SurveyPayloads.cameraOf(vehicle.getId());
    }

    public CameraView view() {
        return new CameraView(eye(), yaw, pitch, fov, 16.0 / 9.0, reach());
    }

    /** How far the picture goes: farther from high up, or the land would be out of sight. */
    public double reach() {
        Vec3 at = eye();
        double ground = vehicle.level() instanceof ServerLevel level && level.getChunkSource().getChunkNow(Mth.floor(at.x()) >> 4, Mth.floor(at.z()) >> 4) != null
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x()), Mth.floor(at.z())) : Double.NaN;
        return Double.isNaN(ground) ? SEES : Math.clamp(150 + (at.y() - ground) * 1.25, SEES, SEES_FROM_ABOVE);
    }

    public FeedPayloads.Status status(String operator, int signal) {
        return new FeedPayloads.Status(thermal ? CameraRegistry.Optics.THERMAL_ON : CameraRegistry.Optics.THERMAL_OFF, operator, signal, FeedPayloads.Status.NONE);
    }

    /** Where to look from for somebody who saw it there, or null for where it is. */
    public Vec3 seenFrom(@Nullable Vec3 there) {
        Vec3 now = eye();
        return there == null || there.distance(now) > OLDEST_PICTURE ? now : there;
    }

    /**
     * Points it there and keeps it on whatever that shows.
     *
     * @param from where it was in the picture that somebody clicked, from {@link #seenFrom}
     * @return the way that was
     */
    public Vec3 look(ServerLevel level, Vec3 from, double toYaw, double toPitch) {
        yaw = Mth.wrapDegrees(toYaw);
        pitch = Math.clamp(toPitch, -5.0, 90.0);
        Vec3 way = view().forward();
        HitResult hit = along(level, from, way);
        watched = hit.getType() == HitResult.Type.MISS ? from.add(way.scale(SEES_FROM_ABOVE * 4)) : Conv.core(hit.getLocation());
        aim(null); // from where it is now
        return way;
    }

    public void lookAhead() {
        watched = null;
    }

    public void zoom(double to) {
        fov = Math.clamp(to, CLOSE, WIDE);
    }

    public void switchThermal() {
        thermal = !thermal;
    }

    private BlockHitResult along(ServerLevel level, Vec3 eye, Vec3 way) {
        double sees = reach();
        net.minecraft.world.phys.Vec3 from = Conv.mc(eye);
        net.minecraft.world.phys.Vec3 to = Conv.mc(eye.add(way.scale(sees)));
        // Never ask for land that is not there: that would make the whole server wait for it
        for (int i = 1; i * 8 < sees; i++) {
            double far = i * 8.0;
            net.minecraft.world.phys.Vec3 at = from.lerp(to, far / sees);
            if (level.getChunkSource().getChunkNow(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4) == null) {
                to = from.lerp(to, (far - 8) / sees);
                break;
            }
        }
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, vehicle));
    }

    /** What lies in the middle of the picture, exactly, or null if that is sky. */
    @Nullable
    public BlockPos exactly(ServerLevel level) {
        BlockHitResult hit = along(level, eye(), view().forward());
        return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
    }
}
