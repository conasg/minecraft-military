package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/** The ground as a cruise missile or an attack drone knows it. It never makes the server load land to find out. */
public final class CruiseTerrain implements TerrainSampler {

    /** How much higher than the last ground it knew the unknown may be. */
    private static final double CAREFUL = 16;

    private final ServerLevel level;
    private final LevelTerrainSampler land;
    private double known;
    private boolean unseen;

    /** @param known a height to begin with */
    public CruiseTerrain(ServerLevel level, double known) {
        this.level = level;
        this.land = new LevelTerrainSampler(level);
        this.known = known;
    }

    /** While nobody can see it, it flies at one height and there is nothing to run into. */
    public void setUnseen(boolean unseen) {
        this.unseen = unseen;
    }

    private boolean isKnown(double x, double z) {
        return level.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
    }

    @Override
    public double groundHeight(double x, double z) {
        return unseen ? level.getMinY() : land.groundHeight(x, z);
    }

    @Override
    public double groundAhead(double x, double z) {
        if (unseen) {
            return known;
        }
        if (!isKnown(x, z)) {
            return known + CAREFUL;
        }
        known = land.groundHeight(x, z);
        return known;
    }

    /** The highest ground on the first blocks of its way, or NaN if some of that is not loaded yet. */
    public double highest(Vec3 from, Vec3 way, double blocks) {
        double most = level.getMinY();
        for (double far = 0; far <= blocks; far += 2) {
            double x = from.x() + way.x() * far;
            double z = from.z() + way.z() * far;
            if (!isKnown(x, z)) {
                return Double.NaN;
            }
            most = Math.max(most, land.groundHeight(x, z));
        }
        return most;
    }
}
