package com.conasg.modernwarfare.mc.strike;

import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who works at which Combat Drone Monitor. Tells them how their drones are doing, and passes on what they do. */
public final class StrikeSessions {

    /** Often, as somebody is flying by it. */
    private static final int TELLS_EVERY = 2;
    private static final int GONE = 60;

    private static final class Sitting {
        private final BlockPos monitor;
        private int spokeAt;
        private int drone = -1;
        private StrikePayloads.View view = StrikePayloads.View.MAP;

        private Sitting(BlockPos monitor, int now) {
            this.monitor = monitor;
            this.spokeAt = now;
        }
    }

    private static final Map<UUID, Sitting> SITTING = new HashMap<>();

    private StrikeSessions() {
    }

    public static void register() {
        StrikePayloads.register();
        ServerTickEvents.END_SERVER_TICK.register(StrikeSessions::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SITTING.clear());
    }

    public static void open(ServerPlayer player, StrikeMonitorBlockEntity monitor) {
        BlockPos at = monitor.getBlockPos();
        if (!ControlSessions.authorize(player, at, ControlSessions.ScreenKind.COMBAT_DRONE)) {
            return;
        }
        SITTING.put(player.getUUID(), new Sitting(at, player.level().getServer().getTickCount()));
        monitor.claim(player.level(), TeamManager.teamIdOf(player));
        ModernWarfareNetwork.sendToPlayer(player, monitor.shows(player.level(), true, ""));
    }

    public static void handle(ServerPlayer player, StrikePayloads.Order order) {
        Sitting sitting = SITTING.get(player.getUUID());
        if (sitting == null || !order.isSound() || !sitting.monitor.equals(order.monitor())
                || !ControlSessions.allows(player, order.monitor(), ControlSessions.ScreenKind.COMBAT_DRONE)
                || !(player.level().getBlockEntity(order.monitor()) instanceof StrikeMonitorBlockEntity monitor)) {
            return;
        }
        ServerLevel level = player.level();
        sitting.spokeAt = level.getServer().getTickCount();
        if (order.act() == StrikePayloads.Act.CLOSE) {
            leave(player, monitor);
            return;
        }
        StrikeDrone drone = monitor.drone(level, order.drone());
        if (order.act() == StrikePayloads.Act.STAY) {
            if (sitting.drone != order.drone()) {
                StrikeDrone before = monitor.drone(level, sitting.drone);
                if (before != null) {
                    before.letGo(player);
                }
            }
            sitting.drone = order.drone();
            sitting.view = StrikePayloads.View.values()[Math.clamp((int) order.a(), 0, 2)];
            monitor.isUsedBy(player, sitting.drone, sitting.view);
            if (drone != null) {
                drone.answerTo(level, monitor.getBlockPos());
                drone.hear(player);
            }
            return;
        }
        if (drone == null) {
            return;
        }
        if (order.act() == StrikePayloads.Act.LET_GO) {
            drone.letGo(player);
            return;
        }
        String wrong = drone.isLinked() ? obey(player, level, drone, order) : "no_link";
        if (wrong != null) {
            ModernWarfareNetwork.sendToPlayer(player, monitor.shows(level, false, wrong));
        }
    }

    /** @return what to tell them, or null */
    @Nullable
    private static String obey(ServerPlayer player, ServerLevel level, StrikeDrone drone, StrikePayloads.Order order) {
        return switch (order.act()) {
            case TAKE -> drone.take(level, player);
            case TAKE_CAMERA -> drone.takeCamera(player);
            case AUTOPILOT -> {
                drone.toAutopilot(player);
                yield null;
            }
            case STEER -> {
                drone.steer(player, order.a(), order.b(), order.c() > 0);
                yield null;
            }
            case HOME -> {
                if (!drone.maySend(player)) {
                    yield "in_use";
                }
                drone.sendHome(player);
                yield "returning";
            }
            default -> drone.mayAim(player) ? aim(player, level, drone, order) : "in_use";
        };
    }

    @Nullable
    private static String aim(ServerPlayer player, ServerLevel level, StrikeDrone drone, StrikePayloads.Order order) {
        switch (order.act()) {
            case LOOK -> drone.look(level, order.a(), order.b(), order.c() > 0, order.eye().map(Conv::core).orElse(null));
            case AHEAD -> drone.lookAhead();
            case ZOOM -> drone.camera().zoom(order.a());
            case THERMAL -> drone.camera().switchThermal();
            case DROP -> {
                String wrong = drone.drop(level, player);
                return wrong == null ? "dropped" : wrong;
            }
            case MARK -> {
                BlockPos spot = drone.camera().exactly(level);
                boolean marked = spot != null && ReconServerManager.mapOf(level, TeamManager.teamIdOf(player)).upsertPoi(new TacticalPoi(UUID.randomUUID(), "TARGET", spot.getX(), spot.getZ(),
                        TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.TARGET, player.getScoreboardName(), level.getServer().overworld().getGameTime(), "MARKED FROM A DRONE"), true);
                return marked ? "marked" : "nothing_there";
            }
            default -> {
            }
        }
        return null;
    }

    private static void leave(ServerPlayer player, @Nullable StrikeMonitorBlockEntity monitor) {
        Sitting sitting = SITTING.remove(player.getUUID());
        if (monitor != null && sitting != null) {
            StrikeDrone drone = monitor.drone(player.level(), sitting.drone);
            if (drone != null) {
                drone.letGo(player);
            }
            monitor.isLeftBy(player);
        }
    }

    private static void tick(MinecraftServer server) {
        if (SITTING.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (UUID id : List.copyOf(SITTING.keySet())) {
            Sitting sitting = SITTING.get(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                SITTING.remove(id);
                continue;
            }
            StrikeMonitorBlockEntity monitor = player.level().getBlockEntity(sitting.monitor) instanceof StrikeMonitorBlockEntity one ? one : null;
            if (monitor == null || !monitor.isMaster() || !monitor.isOn() || now - sitting.spokeAt > GONE || !ControlSessions.allows(player, sitting.monitor, ControlSessions.ScreenKind.COMBAT_DRONE)) {
                leave(player, monitor);
                continue;
            }
            if (now % TELLS_EVERY == 0) {
                ModernWarfareNetwork.sendToPlayer(player, monitor.shows(player.level(), false, ""));
            }
            StrikeDrone drone = monitor.drone(player.level(), sitting.drone);
            if (drone != null) {
                watch(player, drone, sitting.view);
            }
        }
    }

    static void watch(ServerPlayer player, StrikeDrone drone, StrikePayloads.View view) {
        if (!drone.isLinked() || view == StrikePayloads.View.MAP) {
            return;
        }
        if (view == StrikePayloads.View.NOSE) {
            FeedSessions.watch(player, drone.noseId(), drone.ahead(), drone.status());
        } else {
            FeedSessions.watch(player, drone.camera().id(), drone.camera().view(), drone.status());
        }
    }
}
