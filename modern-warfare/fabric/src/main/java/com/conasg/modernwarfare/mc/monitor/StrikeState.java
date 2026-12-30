package com.conasg.modernwarfare.mc.monitor;

import com.conasg.modernwarfare.mc.BallisticLauncherBlockEntity;
import com.conasg.modernwarfare.core.flight.FlightRoute;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.DelayedEffects;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.MlrsBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.ShotStatus;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShotTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Offensive fire-control state hosted on a {@link PanelBlockEntity} master so any wall monitor
 * switched to {@link MonitorMode#STRIKE} can aim and ripple-fire wired cruise, ballistic, MLRS,
 * and OWA drone launchers directly.
 */
public final class StrikeState {

    private static final int RIPPLE_MIN_TICKS = 6;
    private static final int RIPPLE_JITTER_TICKS = 9;

    @Nullable
    private BlockPos target;
    /** Where missiles and drones go round by on the way there. Heights mean nothing. */
    private List<BlockPos> route = List.of();
    private String status = "STANDBY";
    private int tubesWired;
    private int tubesReady;
    private int cruiseReady;
    private int ballisticReady;
    private int mlrsReady;
    private int owaReady;

    private int salvoSize;
    private int salvoFired;

    private final ConsoleShotTracker shotTracker = new ConsoleShotTracker();

    @Nullable
    public BlockPos target() {
        return target;
    }

    public String status() {
        return status;
    }

    public int tubesWired() {
        return tubesWired;
    }

    public int tubesReady() {
        return tubesReady;
    }

    public int cruiseReady() {
        return cruiseReady;
    }

    public int ballisticReady() {
        return ballisticReady;
    }

    public int mlrsReady() {
        return mlrsReady;
    }

    public int owaReady() {
        return owaReady;
    }

    public List<ConsoleShot> shots() {
        return shotTracker.shots();
    }

    public int inFlight() {
        return shotTracker.inFlightCount();
    }

    public List<BlockPos> route() {
        return route;
    }

    public void setRoute(List<BlockPos> corners) {
        route = List.copyOf(corners.size() > FlightRoute.MOST_CORNERS ? corners.subList(0, FlightRoute.MOST_CORNERS) : corners);
    }

    /** The round a launcher holds, if it can follow a route: neither rockets nor ballistic missiles can. */
    @Nullable
    private static CruiseMissileItem cruiser(LauncherBlockEntity tube) {
        return !(tube instanceof BallisticLauncherBlockEntity) && !(tube instanceof MlrsBlockEntity)
                && peekLoadedRound(tube).getItem() instanceof CruiseMissileItem round ? round : null;
    }

    /** Whether the fuel of whatever this launcher holds lasts all the way. */
    private boolean reaches(LauncherBlockEntity tube, BlockPos aim) {
        CruiseMissileItem round = cruiser(tube);
        if (round == null) {
            return true;
        }
        List<Vec3> corners = new ArrayList<>();
        corners.add(place(tube.getBlockPos()));
        corners.addAll(way());
        corners.add(place(aim));
        return FlightRoute.reaches(FlightRoute.line(corners, round.airframeConfig()).length(), round.airframeConfig());
    }

    private List<Vec3> way() {
        return route.stream().map(StrikeState::place).toList();
    }

    private static Vec3 place(BlockPos at) {
        return new Vec3(at.getX() + 0.5, 0, at.getZ() + 0.5);
    }

    public void setTarget(@Nullable BlockPos target) {
        this.target = target != null ? target.immutable() : null;
        this.status = this.target != null ? "READY" : "STANDBY";
    }

    /** Recompute launcher counts across all reachable tubes; returns true if synced counts changed. */
    public boolean refreshTubes(ServerLevel server, List<BlockPos> launcherPositions) {
        int wired = 0;
        int ready = 0;
        int cruise = 0;
        int ballistic = 0;
        int mlrs = 0;
        int owa = 0;

        for (BlockPos pos : launcherPositions) {
            if (!(server.getBlockEntity(pos) instanceof LauncherBlockEntity tube)) {
                continue;
            }
            wired++;
            ItemStack next = peekLoadedRound(tube);
            if (next.isEmpty()) {
                continue;
            }
            ready++;
            if (tube instanceof BallisticLauncherBlockEntity) {
                ballistic++;
            } else if (tube instanceof MlrsBlockEntity) {
                mlrs++;
            } else if (next.is(ModernWarfareRegistries.OWA_DRONE_ITEM)) {
                owa++;
            } else {
                cruise++;
            }
        }

        boolean changed = wired != tubesWired || ready != tubesReady
                || cruise != cruiseReady || ballistic != ballisticReady
                || mlrs != mlrsReady || owa != owaReady;
        tubesWired = wired;
        tubesReady = ready;
        cruiseReady = cruise;
        ballisticReady = ballistic;
        mlrsReady = mlrs;
        owaReady = owa;
        return changed;
    }

    private static ItemStack peekLoadedRound(LauncherBlockEntity tube) {
        var mag = tube.magazine();
        for (int i = 0; i < mag.getContainerSize(); i++) {
            ItemStack s = mag.getItem(i);
            if (!s.isEmpty()) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Ripple-fire every wired launcher at the currently programmed strike target. */
    public int launchAll(ServerLevel server, BlockPos masterPos, List<BlockPos> launcherPositions) {
        if (target == null) {
            status = "NO TARGET";
            return 0;
        }
        BlockPos aim = target;
        salvoFired = 0;
        salvoSize = 0;
        int scheduled = 0;
        int delay = 0;
        int tooFar = 0;
        List<Vec3> way = way();
        for (BlockPos tubePos : launcherPositions) {
            if (!(server.getBlockEntity(tubePos) instanceof LauncherBlockEntity tube)) {
                continue;
            }
            if (!reaches(tube, aim)) {
                tooFar++;
                continue;
            }
            if (scheduled == 0) {
                fireTube(server, masterPos, tubePos, aim, way);
            } else {
                delay += RIPPLE_MIN_TICKS + server.getRandom().nextInt(RIPPLE_JITTER_TICKS);
                BlockPos finalMaster = masterPos.immutable();
                BlockPos finalTube = tubePos.immutable();
                DelayedEffects.schedule(delay, () -> {
                    if (server.getBlockEntity(finalMaster) instanceof PanelBlockEntity panel && panel.isMaster()) {
                        panel.strikeState().fireTube(server, finalMaster, finalTube, aim, way);
                        panel.syncNow();
                    }
                });
            }
            scheduled++;
        }
        salvoSize = scheduled;
        if (scheduled == 0) {
            status = tooFar > 0 ? "NO RANGE" : "NO TUBES";
        } else if (salvoFired > 0 || !"OPENING".equals(status)) {
            status = "FIRED " + salvoFired + "/" + scheduled;
        }
        server.playSound(null, masterPos, ModernWarfareSounds.CONSOLE_LAUNCH, SoundSource.BLOCKS, 1.2f, 1.0f);
        return scheduled;
    }

    private void fireTube(ServerLevel server, BlockPos masterPos, BlockPos tubePos, BlockPos aim, List<Vec3> way) {
        if (!(server.getBlockEntity(tubePos) instanceof LauncherBlockEntity tube)) {
            return;
        }
        tube.fireAt(aim, way, missile -> {
            onLaunched(masterPos, aim, missile);
            if (server.getBlockEntity(masterPos) instanceof PanelBlockEntity panel && panel.isMaster()) {
                panel.syncNow();
            }
        });
        if (tube.isOpening()) {
            status = "OPENING";
        }
    }

    /** A tube has fired, or could not. */
    private void onLaunched(BlockPos masterPos, BlockPos aim, @Nullable CruiseMissileEntity missile) {
        if (missile == null) {
            if ("OPENING".equals(status)) {
                status = "TUBE COVERED";
            }
            return;
        }
        missile.setOriginConsole(masterPos);
        salvoFired++;
        if (salvoSize > 0) {
            status = "FIRED " + salvoFired + "/" + salvoSize;
        }
        shotTracker.track(missile.reportId(), aim);
    }

    public boolean reportShot(int shotId, ShotStatus outcome) {
        return shotTracker.report(shotId, outcome);
    }

    public boolean tickShots(ServerLevel server) {
        return shotTracker.tick(id -> server.getEntity(id) != null
                || com.conasg.modernwarfare.mc.BallisticFlightManager.get(server).isLive(id)
                || com.conasg.modernwarfare.mc.QuietFlights.isAway(server, id));
    }

    public void save(ValueOutput out) {
        if (target != null) {
            out.putLong("StrikeTarget", target.asLong());
        }
        if (!route.isEmpty()) {
            out.store("StrikeRoute", BlockPos.CODEC.listOf(), route);
        }
        out.putString("StrikeStatus", status);
        out.putInt("StrikeWired", tubesWired);
        out.putInt("StrikeReady", tubesReady);
        out.putInt("StrikeCruise", cruiseReady);
        out.putInt("StrikeBallistic", ballisticReady);
        out.putInt("StrikeMlrs", mlrsReady);
        out.putInt("StrikeOwa", owaReady);
        shotTracker.save(out);
    }

    public void load(ValueInput in) {
        target = in.getLong("StrikeTarget").map(BlockPos::of).orElse(null);
        setRoute(in.read("StrikeRoute", BlockPos.CODEC.listOf()).orElse(List.of()));
        status = in.getStringOr("StrikeStatus", "STANDBY");
        tubesWired = in.getIntOr("StrikeWired", 0);
        tubesReady = in.getIntOr("StrikeReady", 0);
        cruiseReady = in.getIntOr("StrikeCruise", 0);
        ballisticReady = in.getIntOr("StrikeBallistic", 0);
        mlrsReady = in.getIntOr("StrikeMlrs", 0);
        owaReady = in.getIntOr("StrikeOwa", 0);
        shotTracker.load(in);
    }
}
