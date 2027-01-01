package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Sighting;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.core.survey.SightingLog;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.launch.LaunchTube;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** What a drone makes out below it by itself. It sees what stands in the open, never what is under a roof. */
final class SurveyEyes {

    /** Everything this near its own pad belongs to its own people. */
    private static final double AT_HOME = 96;

    private SurveyEyes() {
    }

    static void look(ServerLevel level, VehicleEntity drone, String team, Vec3 home, double sees, SightingLog log) {
        long now = level.getServer().overworld().getGameTime();
        BlockPos at = drone.blockPosition();
        int reach = Mth.ceil(sees / 16);
        for (int cx = (at.getX() >> 4) - reach; cx <= (at.getX() >> 4) + reach; cx++) {
            for (int cz = (at.getZ() >> 4) - reach; cz <= (at.getZ() >> 4) + reach; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity one : chunk.getBlockEntities().values()) {
                    Sighting.Kind kind = kindOf(one);
                    BlockPos pos = one.getBlockPos();
                    if (kind != null && !(one instanceof WireTerminalBlockEntity w && !team.isEmpty() && team.equals(w.teamId()))
                            && isSeen(pos.getX(), pos.getZ(), at, sees, home) && isOpen(level, pos.getX(), pos.getY() + 1, pos.getZ())) {
                        log.see(new Sighting("block/" + pos.asLong(), kind, pos.getX(), pos.getZ(), now));
                    }
                }
            }
        }
        AABB below = new AABB(at.getX() - sees, level.getMinY(), at.getZ() - sees, at.getX() + sees, drone.getY(), at.getZ() + sees);
        for (VehicleEntity one : level.getEntitiesOfClass(VehicleEntity.class, below, v -> v != drone && !v.damage().isWreck())) {
            if (!Iff.isFriendly(team, one) && isSeen(one.getX(), one.getZ(), at, sees, home) && isOpen(level, one.getBlockX(), Mth.ceil(one.getBoundingBox().maxY), one.getBlockZ())) {
                log.see(new Sighting("entity/" + one.getUUID(), one.spec().turret().flatMap(TurretSpec::radar).isPresent()
                        ? Sighting.Kind.MOBILE_AIR_DEFENCE : Sighting.Kind.VEHICLE, one.getBlockX(), one.getBlockZ(), now));
            }
        }
        for (Player one : level.getEntitiesOfClass(Player.class, below, p -> p.isAlive() && !p.isSpectator() && !p.isInvisible() && !p.isPassenger())) {
            if (!com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(one).equals(team) && isSeen(one.getX(), one.getZ(), at, sees, home)
                    && isOpen(level, one.getBlockX(), Mth.ceil(one.getBoundingBox().maxY), one.getBlockZ())) {
                log.see(new Sighting("entity/" + one.getUUID(), Sighting.Kind.PERSON, one.getBlockX(), one.getBlockZ(), now));
            }
        }
    }

    private static boolean isSeen(double x, double z, BlockPos from, double sees, Vec3 home) {
        return Math.hypot(x - from.getX(), z - from.getZ()) <= sees && Math.hypot(x - home.x(), z - home.z()) > AT_HOME;
    }

    /** Whether nothing covers this place, trees included. */
    private static boolean isOpen(ServerLevel level, int x, int y, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) <= y + 1;
    }

    @Nullable
    private static Sighting.Kind kindOf(BlockEntity one) {
        if (one instanceof RadarBlockEntity) {
            return Sighting.Kind.RADAR;
        }
        if (one instanceof JammerBlockEntity) {
            return Sighting.Kind.JAMMER;
        }
        if (one instanceof BatteryBlockEntity || one instanceof CiwsBlockEntity || one instanceof LaserTurretBlockEntity) {
            return Sighting.Kind.AIR_DEFENCE;
        }
        return one instanceof LauncherBlockEntity || one instanceof LaunchTube ? Sighting.Kind.LAUNCHER : null;
    }
}
