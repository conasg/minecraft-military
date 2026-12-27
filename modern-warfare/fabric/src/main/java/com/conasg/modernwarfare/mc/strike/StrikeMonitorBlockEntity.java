package com.conasg.modernwarfare.mc.strike;

import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernwarfare.core.strike.StrikePilot;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.WallScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Finds its team's combat drones by radio. Everybody in front of it sees what the one working at it sees, and with nobody
 * at it the picture of a drone in the air.
 */
public final class StrikeMonitorBlockEntity extends WallScreenBlockEntity {

    private static final int LOOKS_FOR_DRONES = 20;
    private static final int MOST = 8;
    private static final int TELLS_VIEWERS = 5;
    private static final int LEFT_ALONE = 15;

    private List<VehicleEntity> drones = List.of();
    @Nullable
    private UUID worker;
    private long workedAt;
    private int shown = -1;
    private StrikePayloads.View view = StrikePayloads.View.CAMERA;
    private List<ServerPlayer> viewers = List.of();
    /** In a player's own game: what the server last said is on it. */
    private StrikePayloads.@Nullable Shows heard;

    public StrikeMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.COMBAT_DRONE_MONITOR_BE, pos, state);
    }

    @Override
    public String networkDeviceType() {
        return "COMBAT DRONES";
    }

    @Override
    public String networkStatusDetail() {
        return "DRONES:" + drones.size();
    }

    public StrikeMonitorBlockEntity master() {
        return masterTile() instanceof StrikeMonitorBlockEntity m ? m : this;
    }

    boolean isOn() {
        return isWorking();
    }

    @Override
    public void inheritDisplayState(WallDisplayTile donor) {
        if (donor instanceof StrikeMonitorBlockEntity other) {
            setTeamId(other.teamId());
            setChangedAndSync();
        }
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, StrikeMonitorBlockEntity monitor) {
        if (level instanceof ServerLevel server && monitor.isMaster()) {
            monitor.tick(server);
        }
    }

    private void tick(ServerLevel level) {
        if (runPower(level)) {
            setChangedAndSync();
        }
        if (!isWorking()) {
            return;
        }
        if ((level.getGameTime() + getBlockPos().asLong()) % LOOKS_FOR_DRONES == 0) {
            findDrones(level);
        }
        showToViewers(level);
    }

    public void hear(StrikePayloads.Shows news) {
        heard = news;
    }

    public StrikePayloads.@Nullable Shows heard() {
        return heard;
    }

    // --- Its drones ---

    private void findDrones(ServerLevel level) {
        String team = teamId();
        if (team.isEmpty()) {
            drones = List.of();
            return;
        }
        drones = level.getEntities(ModernWarfareRegistries.TB2, one -> !one.damage().isWreck() && one.remote() instanceof StrikeDrone drone && drone.answers(level, team, getBlockPos())).stream()
                .map(VehicleEntity.class::cast).sorted(Comparator.comparingInt(VehicleEntity::getId)).limit(MOST).toList();
    }

    @Nullable
    StrikeDrone drone(ServerLevel level, int id) {
        for (VehicleEntity one : drones) {
            if (one.getId() == id && !one.isRemoved() && !one.damage().isWreck() && one.level() == level && one.remote() instanceof StrikeDrone drone && drone.team().equals(teamId())) {
                return drone;
            }
        }
        return null;
    }

    /** Whoever works at it has it for their team. */
    void claim(ServerLevel level, String team) {
        setTeamId(team);
        findDrones(level);
    }

    void open(ServerPlayer player) {
        if (!isWorking()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.survey.no_power"));
            return;
        }
        StrikeSessions.open(player, this);
    }

    // --- What is on the wall ---

    void isUsedBy(ServerPlayer player, int drone, StrikePayloads.View on) {
        long now = player.level().getGameTime();
        if (player.getUUID().equals(worker) || !isWorkedAt(now)) {
            worker = player.getUUID();
            workedAt = now;
            shown = drone;
            view = on;
        }
    }

    void isLeftBy(ServerPlayer player) {
        if (player.getUUID().equals(worker)) {
            worker = null;
        }
    }

    private boolean isWorkedAt(long now) {
        return worker != null && now - workedAt < LEFT_ALONE;
    }

    private void showToViewers(ServerLevel level) {
        if (!isWorkedAt(level.getGameTime())) {
            StrikeDrone now = drone(level, shown);
            if (now == null || now.pilot().phase() == StrikePilot.Phase.PARKED) {
                shown = drones.stream().filter(one -> one.remote() != null && one.remote().isAway()).map(VehicleEntity::getId).findFirst().orElse(-1);
            }
            view = StrikePayloads.View.CAMERA;
        }
        if ((level.getGameTime() + getBlockPos().asLong()) % TELLS_VIEWERS == 0) {
            viewers = level.players().stream().filter(this::canSee).toList();
            if (!viewers.isEmpty()) {
                StrikePayloads.Shows now = shows(level, false, "");
                viewers.forEach(player -> ModernWarfareNetwork.sendToPlayer(player, now));
            }
        }
        StrikeDrone drone = viewers.isEmpty() ? null : drone(level, shown);
        if (drone != null) {
            for (ServerPlayer player : viewers) {
                if (!player.isRemoved() && player.level() == level) {
                    StrikeSessions.watch(player, drone, view);
                }
            }
        }
    }

    StrikePayloads.Shows shows(ServerLevel level, boolean opens, String answer) {
        List<StrikePayloads.Drone> all = drones.stream().map(one -> drone(level, one.getId())).filter(java.util.Objects::nonNull).map(one -> one.report(level)).toList();
        StrikeDrone on = drone(level, shown);
        return new StrikePayloads.Shows(getBlockPos(), opens, all, answer, shown, on != null && on.isLinked() ? view : StrikePayloads.View.MAP);
    }
}
