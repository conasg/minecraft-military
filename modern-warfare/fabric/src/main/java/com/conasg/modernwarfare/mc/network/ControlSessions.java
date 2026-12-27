package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ConsoleBlockEntity;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-issued capability for custom screens that are not backed by a container menu. */
public final class ControlSessions {
    private static final int IDLE_TIMEOUT_TICKS = 20 * 60 * 5;

    public enum ScreenKind {
        CONSOLE,
        RADAR,
        CAMERA,
        CCTV,
        DRONE,
        COMBAT_DRONE
    }

    private record Session(ResourceKey<Level> dimension, BlockPos pos, ScreenKind kind, int expiresAt) {
        boolean matches(ServerPlayer player, BlockPos requestedPos, ScreenKind requestedKind) {
            return dimension.equals(player.level().dimension())
                    && kind == requestedKind
                    && (pos.equals(requestedPos) || samePanelMultiblock(player, pos, requestedPos))
                    && !expired(player.level().getServer().getTickCount())
                    && ModernWarfareNetwork.canControl(player, requestedPos)
                    && blockStillMatches(player, requestedPos);
        }

        boolean expired(int tick) {
            return tick - expiresAt >= 0;
        }

        private boolean samePanelMultiblock(ServerPlayer player, BlockPos a, BlockPos b) {
            if (kind != ScreenKind.RADAR || !player.level().isLoaded(a) || !player.level().isLoaded(b)) {
                return false;
            }
            if (player.level().getBlockEntity(a) instanceof PanelBlockEntity pa
                    && player.level().getBlockEntity(b) instanceof PanelBlockEntity pb) {
                return pa.masterPos().equals(pb.masterPos());
            }
            return false;
        }

        private boolean blockStillMatches(ServerPlayer player, BlockPos checkPos) {
            if (!player.level().isLoaded(checkPos)) {
                return false;
            }
            return switch (kind) {
                case CONSOLE -> player.level().getBlockEntity(checkPos) instanceof ConsoleBlockEntity;
                case RADAR -> player.level().getBlockEntity(checkPos) instanceof PanelBlockEntity
                        || player.level().getBlockEntity(checkPos) instanceof RadarBlockEntity;
                case CAMERA -> player.level().getBlockEntity(checkPos) instanceof SecurityCameraBlockEntity;
                case CCTV -> player.level().getBlockEntity(checkPos) instanceof CctvMonitorBlockEntity;
                case DRONE -> player.level().getBlockEntity(checkPos) instanceof DroneTerminalBlockEntity;
                case COMBAT_DRONE -> player.level().getBlockEntity(checkPos) instanceof StrikeMonitorBlockEntity;
            };
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private ControlSessions() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(ControlSessions::onServerTick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> revoke(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SESSIONS.clear());
    }

    public static boolean authorize(ServerPlayer player, BlockPos pos, ScreenKind kind) {
        Session session = new Session(player.level().dimension(), pos.immutable(), kind,
                player.level().getServer().getTickCount() + IDLE_TIMEOUT_TICKS);
        if (!session.matches(player, pos, kind)) {
            return false;
        }
        SESSIONS.put(player.getUUID(), session);
        return true;
    }

    public static boolean allows(ServerPlayer player, BlockPos pos, ScreenKind kind) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.matches(player, pos, kind)) {
            SESSIONS.remove(player.getUUID());
            return false;
        }
        SESSIONS.put(player.getUUID(), new Session(session.dimension, session.pos, session.kind,
                player.level().getServer().getTickCount() + IDLE_TIMEOUT_TICKS));
        return true;
    }

    public static void revoke(UUID playerId) {
        SESSIONS.remove(playerId);
    }

    private static void onServerTick(MinecraftServer server) {
        int tick = server.getTickCount();
        SESSIONS.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Session session = entry.getValue();
            return player == null || session.expired(tick)
                    || !session.matches(player, session.pos, session.kind);
        });
    }
}
