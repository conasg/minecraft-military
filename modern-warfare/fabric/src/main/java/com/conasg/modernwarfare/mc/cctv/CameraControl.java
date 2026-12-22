package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who is steering which camera. A camera has one operator at a time, and an operator one camera. Control
 * ends when they let go, walk away from the screen, stop responding, or the picture is lost.
 */
public final class CameraControl {

    /** The operator's screen repeats itself well within this. */
    private static final int SILENCE_TICKS = 40;
    private static final double TICK_SECONDS = 0.05;

    private record Key(ResourceKey<Level> dimension, BlockPos camera) {
    }

    private static final class Operator {
        final UUID player;
        final String name;
        final BlockPos screen;
        final CameraDrive drive = new CameraDrive();
        int lapsesAt;
        boolean moving;

        Operator(ServerPlayer player, BlockPos screen) {
            this.player = player.getUUID();
            this.name = player.getScoreboardName();
            this.screen = screen.immutable();
        }
    }

    private static final Map<Key, Operator> OPERATORS = new HashMap<>();

    private CameraControl() {
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(CameraControl::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> OPERATORS.clear());
    }

    /** The name of whoever is steering the camera, or empty. */
    public static String operatorOf(ServerLevel level, BlockPos camera) {
        Operator operator = OPERATORS.isEmpty() ? null : OPERATORS.get(new Key(level.dimension(), camera));
        return operator == null ? "" : operator.name;
    }

    /** Acts on what an operator's screen sent. Ignored unless they are at that screen and it shows the camera. */
    public static void handle(ServerPlayer player, CctvNetwork.Steer p) {
        ServerLevel level = player.level();
        if (!ControlSessions.allows(player, p.screen(), ControlSessions.ScreenKind.CCTV)
                || !(level.getBlockEntity(p.screen()) instanceof CctvMonitorBlockEntity screen)) {
            return;
        }
        Key key = new Key(level.dimension(), p.camera().immutable());
        Operator operator = OPERATORS.get(key);
        boolean mine = operator != null && operator.player.equals(player.getUUID());
        if (p.action() == CctvNetwork.Steer.RELEASE) {
            if (mine) {
                release(level.getServer(), key);
            }
            return;
        }
        if ((operator != null && !mine) || !screen.isShowing(p.camera())) {
            return;
        }
        if (p.action() == CctvNetwork.Steer.THERMAL) {
            if (camera(level, p.camera()) instanceof SecurityCameraBlockEntity camera) {
                camera.toggleThermal();
            }
            return;
        }
        if (operator == null) {
            if (p.action() != CctvNetwork.Steer.TAKE) {
                return; // Control has already lapsed; a late message must not take it back.
            }
            releaseAll(level.getServer(), player.getUUID());
            operator = new Operator(player, p.screen());
            OPERATORS.put(key, operator);
            FeedSessions.refresh(level, key.camera);
        }
        operator.lapsesAt = level.getServer().getTickCount() + SILENCE_TICKS;
        switch (p.action()) {
            case CctvNetwork.Steer.HOLD -> operator.drive.hold(p.a(), p.b(), p.c());
            case CctvNetwork.Steer.LOOK -> operator.drive.seek(p.a(), p.b());
            case CctvNetwork.Steer.ZOOM -> operator.drive.seekFov(p.a());
            default -> {
            }
        }
    }

    private static Object camera(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
    }

    private static void tick(MinecraftServer server) {
        for (Key key : List.copyOf(OPERATORS.keySet())) {
            Operator operator = OPERATORS.get(key);
            ServerLevel level = server.getLevel(key.dimension);
            ServerPlayer player = server.getPlayerList().getPlayer(operator.player);
            if (level == null || player == null || player.level() != level
                    || server.getTickCount() - operator.lapsesAt >= 0
                    || !level.isLoaded(operator.screen)
                    || !(level.getBlockEntity(operator.screen) instanceof CctvMonitorBlockEntity screen)
                    || !screen.isShowing(key.camera)) {
                release(server, key);
                continue;
            }
            if (camera(level, key.camera) instanceof SecurityCameraBlockEntity camera && camera.isPowered()) {
                CameraDrive.Aim from = camera.aim();
                CameraDrive.Aim to = operator.drive.step(from, TICK_SECONDS);
                boolean moving = !to.equals(from);
                if (moving) {
                    camera.turnTo(to);
                } else if (operator.moving) {
                    camera.showHead();
                }
                operator.moving = moving;
            }
        }
    }

    private static void releaseAll(MinecraftServer server, UUID player) {
        for (Key key : List.copyOf(OPERATORS.keySet())) {
            if (OPERATORS.get(key).player.equals(player)) {
                release(server, key);
            }
        }
    }

    private static void release(MinecraftServer server, Key key) {
        OPERATORS.remove(key);
        ServerLevel level = server.getLevel(key.dimension);
        if (level != null) {
            if (camera(level, key.camera) instanceof SecurityCameraBlockEntity camera) {
                camera.showHead();
            }
            FeedSessions.refresh(level, key.camera);
        }
    }
}
