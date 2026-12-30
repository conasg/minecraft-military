package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Shooting at places on the map: what the tablet's FIRE page and the gunner's trigger work. A rocket launcher does it
 * its own way ({@link VehicleLauncher}), and so does a howitzer ({@link VehicleHowitzer}).
 */
public abstract class FireControl {

    /** Slower than this it counts as standing still. */
    static final double PARKED = 0.3;
    static final int UNKNOWN = Integer.MIN_VALUE;
    private static final int HITS_KEPT = 36;

    final VehicleEntity vehicle;
    String team = "";
    @Nullable
    Vec3 target;
    private final Deque<BlockPos> hits = new ArrayDeque<>();

    FireControl(VehicleEntity vehicle) {
        this.vehicle = vehicle;
    }

    /** What keeps it from firing. */
    public abstract Snag snag();

    /** Works out again how to hit the target. */
    abstract void replan();

    /** Turns to where the plan says. */
    public abstract void lay();

    /** Level and facing forwards, for the road. */
    public abstract void stow();

    /** Fires this many, one after the other. 0 stops it. */
    public abstract void fire(int count);

    /** Fires as many as it can so that they all land at once. */
    public void fireTogether() {
    }

    /** Changes over to another kind of shell, if it has any. */
    public void changeRound() {
    }

    /** Fires until it is told to stop, or there is nothing left. */
    public abstract void fireAll();

    /** Lowers or raises its jacks. @return whether it could */
    public boolean setJacks(boolean down) {
        return false;
    }

    /** Works its crane. @return what is wrong, as the end of a message's name, or null */
    @Nullable
    public String workCrane() {
        return "none";
    }

    /** Where a plan wants the launcher or gun, in degrees, and how far off the target is. */
    record Aim(double turn, double raise, double range) {
    }

    /** What a gunner's panel needs, in whole numbers that can be sent. */
    static List<Integer> packedAim(Snag snag, @Nullable Aim aim) {
        return aim == null ? List.of(snag.ordinal()) : List.of(snag.ordinal(), (int) Math.round((aim.turn() + 180) * 100),
                (int) Math.round(aim.raise() * 100) + 9000, (int) Math.round(aim.range()));
    }

    abstract FirePayloads.Status status();

    /** Picks a point on the map and works out how to hit it. */
    public void aimAt(ServerPlayer player, int x, int z) {
        team = TeamManager.teamIdOf(player);
        target = new Vec3(x + 0.5, ground(x, z, unknownGround()), z + 0.5);
        replan();
    }

    /** What to take for the height of land that nobody has seen: as high as here. */
    int unknownGround() {
        return (int) Math.round(vehicle.getY());
    }

    /** How high the land is there: as it stands if loaded, else as the team last mapped it. */
    int ground(int x, int z, int otherwise) {
        ServerLevel level = (ServerLevel) vehicle.level();
        if (level.hasChunk(x >> 4, z >> 4)) {
            return (int) Math.ceil(new LevelTerrainSampler(level).groundHeight(x + 0.5, z + 0.5));
        }
        return ReconServerManager.resolveTargetY(level, team, x, z, otherwise);
    }

    /** The same for working out whether a hill is in the way: NaN where nobody knows. */
    double height(double x, double z) {
        int y = ground((int) Math.floor(x), (int) Math.floor(z), UNKNOWN);
        return y == UNKNOWN ? Double.NaN : y;
    }

    /** The trigger in the gunner's seat has been pulled: the first pull turns it to the target. */
    void pull(ServerPlayer gunner) {
        if (snag() == Snag.OFF_AIM) {
            lay();
        }
        if (snag() != Snag.NONE) {
            gunner.sendOverlayMessage(Component.translatable(message(snag())));
        }
    }

    String message(Snag snag) {
        return "message.modern_warfare.launcher." + snag.name().toLowerCase(Locale.ROOT);
    }

    /** One of ours came down. */
    void landed(BlockPos at) {
        hits.addLast(at);
        while (hits.size() > HITS_KEPT) {
            hits.removeFirst();
        }
    }

    List<BlockPos> hits() {
        return List.copyOf(hits);
    }
}
