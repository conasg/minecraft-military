package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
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
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Who is sitting at which Drone Terminal. Tells them how their drones are doing, and passes on what they want. */
public final class TerminalSessions {

    private static final int TELLS_EVERY = 4;
    /** Without a word for so many ticks they have gone. */
    private static final int GONE = 60;

    private static final class Sitting {
        final BlockPos terminal;
        int spokeAt;
        /** The pad whose drone's camera they look through, or null. */
        @Nullable
        BlockPos looksThrough;

        Sitting(BlockPos terminal, int now) {
            this.terminal = terminal;
            this.spokeAt = now;
        }
    }

    private static final Map<UUID, Sitting> SITTING = new HashMap<>();

    private TerminalSessions() {
    }

    public static void register() {
        SurveyPayloads.register();
        SurveyFlights.register();
        ServerTickEvents.END_SERVER_TICK.register(TerminalSessions::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SITTING.clear());
    }

    public static void open(ServerPlayer player, DroneTerminalBlockEntity terminal) {
        BlockPos at = terminal.getBlockPos();
        if (!ControlSessions.authorize(player, at, ControlSessions.ScreenKind.DRONE)) {
            return;
        }
        SITTING.put(player.getUUID(), new Sitting(at, player.level().getServer().getTickCount()));
        terminal.claim(TeamManager.teamIdOf(player));
        ModernWarfareNetwork.sendToPlayer(player, terminal.shows(player.level(), true, ""));
    }

    public static void handle(ServerPlayer player, SurveyPayloads.Order order) {
        Sitting sitting = SITTING.get(player.getUUID());
        if (sitting == null || !order.isSound() || !sitting.terminal.equals(order.terminal())
                || !ControlSessions.allows(player, order.terminal(), ControlSessions.ScreenKind.DRONE)
                || !(player.level().getBlockEntity(order.terminal()) instanceof DroneTerminalBlockEntity terminal)) {
            return;
        }
        ServerLevel level = player.level();
        sitting.spokeAt = level.getServer().getTickCount();
        SurveyDrone drone = terminal.drone(level, order.pad());
        if (order.act() == SurveyPayloads.Act.CLOSE) {
            leave(player, terminal);
            return;
        }
        if (drone == null) {
            return;
        }
        String team = TeamManager.teamIdOf(player);
        switch (order.act()) {
            case STAY -> {
                sitting.looksThrough = order.a() > 0 ? order.pad() : null;
                terminal.isUsedBy(player, order.pad(), sitting.looksThrough == null);
                drone.hear(player);
            }
            case FLY -> order.route().ifPresent(route -> fly(player, terminal, drone, route, order.pad(), team));
            case CLOSE -> {
            }
            default -> {
                if (drone.isLinked()) {
                    obey(player, level, drone, order, terminal, team);
                } else {
                    answer(player, terminal, "no_link");
                }
            }
        }
    }

    private static void obey(ServerPlayer player, ServerLevel level, SurveyDrone drone, SurveyPayloads.Order order, DroneTerminalBlockEntity terminal, String team) {
        if (!drone.isFreeFor(player)) {
            answer(player, terminal, "in_use");
            return;
        }
        switch (order.act()) {
            case RECALL -> {
                drone.recall();
                answer(player, terminal, "recalled");
            }
            case TAKE -> drone.take(player);
            case LET_GO -> drone.letGo(player);
            case STEER -> drone.steer(player, order.a(), order.b(), order.c() > 0);
            case LOOK -> drone.camera().look(level, drone.camera().seenFrom(order.eye().map(Conv::core).orElse(null)), order.a(), order.b());
            case AHEAD -> drone.camera().lookAhead();
            case ZOOM -> drone.camera().zoom(order.a());
            case THERMAL -> drone.camera().switchThermal();
            case MARK -> {
                BlockPos spot = drone.camera().exactly(level);
                boolean marked = spot != null && ReconServerManager.mapOf(level, team).upsertPoi(new TacticalPoi(UUID.randomUUID(), "TARGET", spot.getX(), spot.getZ(),
                        TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.TARGET, player.getScoreboardName(), level.getServer().overworld().getGameTime(), "MARKED FROM A DRONE"), true);
                answer(player, terminal, marked ? "marked" : "nothing_there");
            }
            default -> {
            }
        }
    }

    private static void fly(ServerPlayer player, DroneTerminalBlockEntity terminal, SurveyDrone drone, Route route, BlockPos pad, String team) {
        ServerLevel level = player.level();
        if (drone.isAway() && !drone.isLinked()) {
            answer(player, terminal, "no_link");
            return;
        }
        if (!drone.isAway()) {
            drone.belongTo(team, pad);
        }
        boolean wasAway = drone.isAway();
        String wrong = drone.send(level, route);
        if (wrong == null) {
            terminal.keep(route);
            level.playSound(null, terminal.getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 1.2f);
        }
        answer(player, terminal, wrong != null ? wrong : wasAway ? "changed" : "launched");
    }

    private static void answer(ServerPlayer player, DroneTerminalBlockEntity terminal, String what) {
        ModernWarfareNetwork.sendToPlayer(player, terminal.shows(player.level(), false, what));
    }

    private static void leave(ServerPlayer player, @Nullable DroneTerminalBlockEntity terminal) {
        SITTING.remove(player.getUUID());
        if (terminal != null) {
            terminal.letGoOfAll(player);
            terminal.isLeftBy(player);
        }
    }

    private static void tick(MinecraftServer server) {
        if (SITTING.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (UUID id : java.util.List.copyOf(SITTING.keySet())) {
            Sitting sitting = SITTING.get(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                SITTING.remove(id);
                continue;
            }
            DroneTerminalBlockEntity terminal = player.level().getBlockEntity(sitting.terminal) instanceof DroneTerminalBlockEntity one ? one : null;
            if (terminal == null || !terminal.isMaster() || now - sitting.spokeAt > GONE || !ControlSessions.allows(player, sitting.terminal, ControlSessions.ScreenKind.DRONE)) {
                leave(player, terminal);
                continue;
            }
            if (now % TELLS_EVERY == 0) {
                ModernWarfareNetwork.sendToPlayer(player, terminal.shows(player.level(), false, ""));
            }
            SurveyDrone drone = sitting.looksThrough == null ? null : terminal.drone(player.level(), sitting.looksThrough);
            if (drone != null && drone.isLinked()) {
                FeedSessions.watch(player, drone.camera().id(), drone.camera().view(), drone.cameraStatus());
            }
        }
    }
}
