package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.WallScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Knows its pads, and through them its drones, and keeps the route that was flown last. Everybody in front of it sees
 * what the one working at it sees. With nobody at it, it shows the picture of a drone in the air by itself.
 */
public final class DroneTerminalBlockEntity extends WallScreenBlockEntity {

    private static final int LOOKS_FOR_PADS = 20;
    private static final int MOST_PADS = 8;
    private static final int TELLS_VIEWERS = 10;
    /** Without a word for so many ticks nobody is working at it. */
    private static final int LEFT_ALONE = 15;

    private List<LandingPadBlockEntity> pads = List.of();
    @Nullable
    private Route last;
    /** Who decides what is on the wall, and when they were last heard. */
    @Nullable
    private UUID worker;
    private long workedAt;
    private boolean worksOnMap;
    /** The pad whose drone is on the wall. */
    @Nullable
    private BlockPos shown;
    private List<ServerPlayer> viewers = List.of();
    /** In a player's own game: what the server last said is on it. */
    @Nullable
    private SurveyPayloads.Shows heard;

    public DroneTerminalBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.DRONE_TERMINAL_BE, pos, state);
    }

    @Override
    public String networkDeviceType() {
        return "RECON MONITOR";
    }

    @Override
    public String networkStatusDetail() {
        return "PADS:" + pads.size();
    }

    public DroneTerminalBlockEntity master() {
        return masterTile() instanceof DroneTerminalBlockEntity m ? m : this;
    }

    @Override
    public void inheritDisplayState(WallDisplayTile donor) {
        if (donor instanceof DroneTerminalBlockEntity other) {
            last = other.last;
            shown = other.shown;
            setTeamId(other.teamId());
            setChangedAndSync();
        }
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, DroneTerminalBlockEntity terminal) {
        if (level instanceof ServerLevel server && terminal.isMaster()) {
            terminal.tick(server);
        }
    }

    private void tick(ServerLevel level) {
        if (runPower(level)) {
            setChangedAndSync();
        }
        if (level.getGameTime() % LOOKS_FOR_PADS == 0) {
            findPads(level);
        }
        if (isWorking()) {
            showToViewers(level);
        }
    }

    public void hear(SurveyPayloads.Shows news) {
        heard = news;
    }

    @Nullable
    public SurveyPayloads.Shows heard() {
        return heard;
    }

    // --- What is on the wall ---

    /** Somebody works at it: on the map, or looking through a drone's camera. */
    void isUsedBy(ServerPlayer player, BlockPos padAt, boolean onMap) {
        long now = player.level().getGameTime();
        if (player.getUUID().equals(worker) || !isWorkedAt(now)) {
            worker = player.getUUID();
            workedAt = now;
            worksOnMap = onMap;
            shown = padAt;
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

    /** The drone on the wall. Left alone, it turns to one that is in the air. */
    @Nullable
    private SurveyDrone shownDrone(ServerLevel level) {
        SurveyDrone now = shown == null ? null : drone(level, shown);
        if (isWorkedAt(level.getGameTime()) || (now != null && now.isAway())) {
            return now;
        }
        for (LandingPadBlockEntity pad : pads) {
            SurveyDrone other = drone(level, pad.getBlockPos());
            if (other != null && other.isAway()) {
                shown = pad.getBlockPos();
                return other;
            }
        }
        return now;
    }

    private boolean showsPicture(ServerLevel level, @Nullable SurveyDrone drone) {
        return drone != null && drone.isAway() && drone.isLinked() && !(worksOnMap && isWorkedAt(level.getGameTime()));
    }

    private void showToViewers(ServerLevel level) {
        if ((level.getGameTime() + getBlockPos().asLong()) % TELLS_VIEWERS == 0) {
            viewers = level.players().stream().filter(this::canSee).toList();
            if (!viewers.isEmpty()) {
                SurveyPayloads.Shows now = shows(level, false, "");
                viewers.forEach(player -> ModernWarfareNetwork.sendToPlayer(player, now));
            }
        }
        SurveyDrone drone = viewers.isEmpty() ? null : shownDrone(level);
        if (drone != null && showsPicture(level, drone)) {
            for (ServerPlayer player : viewers) {
                if (!player.isRemoved() && player.level() == level) {
                    FeedSessions.watch(player, drone.camera().id(), drone.camera().view(), drone.cameraStatus());
                }
            }
        }
    }

    private void findPads(ServerLevel level) {
        pads = EngineeringNetworkApi.reachableDataBlockEntities(level, getBlockPos(), LandingPadBlockEntity.class, networkIdentity()).stream().map(LandingPadBlockEntity::master).distinct()
                .sorted(Comparator.comparingDouble(pad -> pad.getBlockPos().distSqr(getBlockPos()))).limit(MOST_PADS).toList();
    }

    void open(ServerPlayer player) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (!isWorking()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.survey.no_power"));
            return;
        }
        findPads(server);
        TerminalSessions.open(player, this);
    }

    @Nullable
    LandingPadBlockEntity pad(BlockPos at) {
        return pads.stream().filter(pad -> pad.getBlockPos().equals(at) && !pad.isRemoved()).findFirst().orElse(null);
    }

    /** The drone of one of its pads. */
    @Nullable
    SurveyDrone drone(ServerLevel level, BlockPos padAt) {
        LandingPadBlockEntity pad = pad(padAt);
        VehicleEntity one = pad == null ? null : pad.drone(level);
        return one == null ? null : one.survey();
    }

    /** Whoever sits at it has its pads too, and what they find goes to that team. */
    void claim(String team) {
        setTeamId(team);
        for (LandingPadBlockEntity pad : pads) {
            pad.setTeamId(team);
        }
    }

    void letGoOfAll(ServerPlayer player) {
        for (LandingPadBlockEntity pad : pads) {
            VehicleEntity one = pad.isRemoved() ? null : pad.drone(player.level());
            SurveyDrone drone = one == null ? null : one.survey();
            if (drone != null) {
                drone.letGo(player);
            }
        }
    }

    void keep(Route route) {
        last = route;
        setChanged();
    }

    SurveyPayloads.Shows shows(ServerLevel level, boolean opens, String answer) {
        boolean picture = showsPicture(level, shownDrone(level));
        List<SurveyPayloads.Pad> all = new ArrayList<>();
        for (LandingPadBlockEntity pad : pads) {
            if (pad.isRemoved()) {
                continue;
            }
            VehicleEntity one = pad.drone(level);
            SurveyDrone drone = one == null ? null : one.survey();
            all.add(new SurveyPayloads.Pad(pad.getBlockPos(), pad.callsign().isEmpty() ? "PAD " + (all.size() + 1) : pad.callsign(), (float) pad.litres(), pad.isBereaved(),
                    Optional.ofNullable(drone).map(d -> d.report(level))));
        }
        return new SurveyPayloads.Shows(getBlockPos(), opens, all, Optional.ofNullable(last), answer, Optional.ofNullable(shown), picture);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        SurveyDrone.saveRoute(out, last);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        last = SurveyDrone.loadRoute(in);
    }
}
