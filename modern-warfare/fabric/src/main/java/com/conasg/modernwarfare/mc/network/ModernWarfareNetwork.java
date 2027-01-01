package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernengineering.core.PacketRateLimiter;
import com.conasg.modernwarfare.mc.ConsoleBlockEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.monitor.MonitorMode;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Custom payload registration and serverbound handlers (clientbound receivers live in {@code src/client}). */
public final class ModernWarfareNetwork {

    private static final double PRESENCE_BROADCAST_SQ = 48.0 * 48.0;
    private static final int MAX_WORLD_COORD = 30_000_000;

    private static final PacketRateLimiter<UUID> CURSOR_LIMITER = new PacketRateLimiter<>(10, 20L);
    private static final PacketRateLimiter<UUID> VIEWPORT_LIMITER = new PacketRateLimiter<>(8, 20L);
    private static final PacketRateLimiter<UUID> POI_LIMITER = new PacketRateLimiter<>(5, 20L);
    private static final PacketRateLimiter<UUID> TEAM_LIMITER = new PacketRateLimiter<>(10, 20L);

    private ModernWarfareNetwork() {
    }

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID pid = handler.player.getUUID();
            CURSOR_LIMITER.remove(pid);
            VIEWPORT_LIMITER.remove(pid);
            POI_LIMITER.remove(pid);
            TEAM_LIMITER.remove(pid);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            CURSOR_LIMITER.clear();
            VIEWPORT_LIMITER.clear();
            POI_LIMITER.clear();
            TEAM_LIMITER.clear();
        });
        com.conasg.modernwarfare.mc.vehicle.VehiclePayloads.register();
        com.conasg.modernwarfare.mc.grenade.RingingPayload.register();
        com.conasg.modernwarfare.mc.gun.GunHandling.register();
        com.conasg.modernwarfare.mc.stance.Lying.register();
        com.conasg.modernwarfare.mc.ragdoll.Ragdolls.register();
        com.conasg.modernwarfare.mc.medic.Wounds.register();
        com.conasg.modernwarfare.mc.body.Bodies.register();
        com.conasg.modernwarfare.mc.medic.DefibrillatorItem.register();
        com.conasg.modernwarfare.mc.mortar.MortarPayloads.register();
        com.conasg.modernwarfare.mc.jammer.DroneJamming.register();
        // S2C payload types
        PayloadTypeRegistry.clientboundPlay().register(OpenRadarPayload.TYPE, OpenRadarPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenConsolePayload.TYPE, OpenConsolePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(InterceptDebrisPayload.TYPE, InterceptDebrisPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FpvStartPayload.TYPE, FpvStartPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FpvEndPayload.TYPE, FpvEndPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MonitorPresencePayload.TYPE, MonitorPresencePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                com.conasg.modernwarfare.mc.team.TeamSyncPayload.TYPE,
                com.conasg.modernwarfare.mc.team.TeamSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                com.conasg.modernwarfare.mc.map.MapTilesPayload.TYPE,
                com.conasg.modernwarfare.mc.map.MapTilesPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                com.conasg.modernwarfare.mc.map.MapOverlayPayload.TYPE,
                com.conasg.modernwarfare.mc.map.MapOverlayPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                com.conasg.modernwarfare.mc.comms.CommsSlotSyncPayload.TYPE,
                com.conasg.modernwarfare.mc.comms.CommsSlotSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                com.conasg.modernwarfare.mc.comms.RadioMessagePayload.TYPE,
                com.conasg.modernwarfare.mc.comms.RadioMessagePayload.CODEC);

        // C2S payload types
        PayloadTypeRegistry.serverboundPlay().register(ConsoleActionPayload.TYPE, ConsoleActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DroneInputPayload.TYPE, DroneInputPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RadarConfigPayload.TYPE, RadarConfigPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MonitorActionPayload.TYPE, MonitorActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(StrikeRoutePayload.TYPE, StrikeRoutePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MonitorCursorPayload.TYPE, MonitorCursorPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AirDefenseCommandPayload.TYPE, AirDefenseCommandPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                com.conasg.modernwarfare.mc.team.TeamActionPayload.TYPE,
                com.conasg.modernwarfare.mc.team.TeamActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                com.conasg.modernwarfare.mc.map.MapViewportRequestPayload.TYPE,
                com.conasg.modernwarfare.mc.map.MapViewportRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                com.conasg.modernwarfare.mc.map.PoiActionPayload.TYPE,
                com.conasg.modernwarfare.mc.map.PoiActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                com.conasg.modernwarfare.mc.comms.RadioControlPayload.TYPE,
                com.conasg.modernwarfare.mc.comms.RadioControlPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ThermalTogglePayload.TYPE, ThermalTogglePayload.CODEC);

        // Serverbound handlers
        ServerPlayNetworking.registerGlobalReceiver(ConsoleActionPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())) {
                return;
            }
            if (ControlSessions.allows(player, payload.pos(), ControlSessions.ScreenKind.CONSOLE)
                    && player.level().getBlockEntity(payload.pos()) instanceof ConsoleBlockEntity console) {
                console.setTarget(clampTargetPos(player.level(), payload.x(), payload.y(), payload.z()));
                if (payload.launch()) {
                    console.launchAll(player.level());
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(DroneInputPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            DroneEntity drone = FpvSessions.sessionDrone(player);
            if (drone != null && drone.getId() == payload.droneId()) {
                if (payload.exit()) {
                    FpvSessions.end(player, drone.isResting()
                            ? FpvSessions.REASON_LINK_CLOSED : FpvSessions.REASON_LANDING);
                } else {
                    float yawDeg = Float.isFinite(payload.yawDeg()) ? payload.yawDeg() : 0f;
                    // MC's view forward is (-sin, cos); core's is (+sin, cos) — negate yaw.
                    drone.acceptInputs(payload.sticks(), -Math.toRadians(yawDeg));
                    if (payload.land()) {
                        drone.landOrToggleMotors();
                    }
                    if (payload.trigger()) {
                        if (drone.droneType() == DroneType.STRIKE) {
                            drone.detonateOnCommand();
                        } else {
                            drone.dropPayload();
                        }
                    }
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(ThermalTogglePayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            DroneEntity fpvDrone = FpvSessions.sessionDrone(player);
            if (fpvDrone != null) {
                if (!fpvDrone.hasThermalOptics()) {
                    player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(
                            "message.modern_warfare.thermal.fpv_missing_module"));
                    return;
                }
                boolean next = !fpvDrone.isThermalEnabled();
                fpvDrone.setThermalEnabled(next);
                player.level().playSound(null, player.blockPosition(),
                        net.minecraft.sounds.SoundEvents.LEVER_CLICK,
                        net.minecraft.sounds.SoundSource.PLAYERS,
                        0.35f, next ? 1.55f : 1.15f);
                return;
            }
            net.minecraft.world.item.ItemStack head =
                    player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
            if (com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.isThermalHelmet(head)) {
                boolean down = com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem.toggleFlippedDown(head);
                player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(
                        down ? "message.modern_warfare.thermal.goggles_down"
                                : "message.modern_warfare.thermal.goggles_up"));
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(RadarConfigPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())
                    || !ControlSessions.allows(player, payload.pos(), ControlSessions.ScreenKind.RADAR)) {
                return;
            }
            if (player.level().getBlockEntity(payload.pos()) instanceof PanelBlockEntity panel) {
                PanelBlockEntity master = panel.master();
                if (master != null) {
                    master.applyConfigToAll(payload.active(), payload.categoryMask());
                }
            } else if (player.level().getBlockEntity(payload.pos()) instanceof RadarBlockEntity radar) {
                radar.applyConfig(payload.active(), payload.categoryMask());
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(MonitorActionPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())
                    || !ControlSessions.allows(player, payload.pos(), ControlSessions.ScreenKind.RADAR)) {
                return;
            }
            if (!(player.level().getBlockEntity(payload.pos()) instanceof PanelBlockEntity panel)) {
                return;
            }
            PanelBlockEntity master = panel.master();
            if (master == null) {
                return;
            }
            switch (payload.action()) {
                case MonitorActionPayload.ACTION_SET_MODE ->
                        master.setMode(MonitorMode.byOrdinal(payload.a()));
                case MonitorActionPayload.ACTION_SET_STRIKE_TARGET -> {
                    int tx = clampCoord(payload.a());
                    int tz = clampCoord(payload.c());
                    int ty = payload.b();
                    if (ty == Integer.MIN_VALUE) {
                        ServerLevel server = player.level();
                        String tid = !master.teamId().isEmpty()
                                ? master.teamId()
                                : com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(player);
                        ty = com.conasg.modernwarfare.mc.map.ReconServerManager.resolveTargetY(
                                server, tid, tx, tz, master.getBlockPos().getY());
                    }
                    master.setStrikeTarget(clampTargetPos(player.level(), tx, ty, tz));
                }
                case MonitorActionPayload.ACTION_LAUNCH_STRIKE -> {
                    int tx = clampCoord(payload.a());
                    int tz = clampCoord(payload.c());
                    int ty = payload.b();
                    ServerLevel server = player.level();
                    if (ty == Integer.MIN_VALUE) {
                        String tid = !master.teamId().isEmpty()
                                ? master.teamId()
                                : com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(player);
                        ty = com.conasg.modernwarfare.mc.map.ReconServerManager.resolveTargetY(
                                server, tid, tx, tz, master.getBlockPos().getY());
                    }
                    master.setStrikeTarget(clampTargetPos(server, tx, ty, tz));
                    master.launchStrikeSalvo(server);
                }
                case MonitorActionPayload.ACTION_CONNECT_FPV ->
                        master.connectFpv(player, payload.a());
                case MonitorActionPayload.ACTION_RELAY_TARGET -> {
                    ServerLevel server = player.level();
                    master.relayTargetToStrikeMonitors(server,
                            clampTargetPos(server, payload.a(), payload.b(), payload.c()));
                }
                default -> {
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(StrikeRoutePayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!DimensionInterference.isScrambled(player.level())
                    && ControlSessions.allows(player, payload.pos(), ControlSessions.ScreenKind.RADAR)
                    && player.level().getBlockEntity(payload.pos()) instanceof PanelBlockEntity panel && panel.master() != null) {
                panel.master().setStrikeRoute(payload.corners().stream()
                        .map(at -> new BlockPos(clampCoord(at.getX()), 0, clampCoord(at.getZ()))).toList());
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(MonitorCursorPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())
                    || !ControlSessions.allows(player, payload.pos(), ControlSessions.ScreenKind.RADAR)) {
                return;
            }
            ServerLevel server = player.level();
            if (!Float.isFinite(payload.nx()) || !Float.isFinite(payload.ny())) {
                return;
            }
            if (payload.active() && !CURSOR_LIMITER.tryAcquire(player.getUUID(), server.getGameTime())) {
                return;
            }
            float nx = Math.max(0f, Math.min(1f, payload.nx()));
            float ny = Math.max(0f, Math.min(1f, payload.ny()));
            MonitorPresencePayload presence = new MonitorPresencePayload(
                    payload.pos(), nx, ny, payload.active(), player.getName().getString());
            Vec3 origin = Vec3.atCenterOf(payload.pos());
            for (ServerPlayer watcher : server.players()) {
                if (watcher.distanceToSqr(origin) <= PRESENCE_BROADCAST_SQ) {
                    sendToPlayer(watcher, presence);
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(AirDefenseCommandPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())
                    || !ControlSessions.allows(player, payload.monitorPos(), ControlSessions.ScreenKind.RADAR)) {
                return;
            }
            ServerLevel server = player.level();
            if (!(server.getBlockEntity(payload.monitorPos()) instanceof PanelBlockEntity panel)) {
                return;
            }
            PanelBlockEntity master = panel.master();
            if (master == null) {
                return;
            }
            switch (payload.action()) {
                case AirDefenseCommandPayload.ACTION_SET_DOCTRINE -> {
                    String[] parts = payload.text().split(",", 3);
                    LayerMode laserMode = LayerMode.byId(parts.length > 0 ? parts[0] : "");
                    LayerMode ciwsMode = LayerMode.byId(parts.length > 1 ? parts[1] : "");
                    boolean jammerEnabled = parts.length <= 2 || !"0".equals(parts[2]);
                    master.applyDoctrineToAll(
                            FireDoctrine.byOrdinal(payload.a()),
                            LayerMode.byOrdinal(payload.b()),
                            LayerMode.byOrdinal(payload.c()),
                            laserMode,
                            ciwsMode,
                            jammerEnabled);
                }
                case AirDefenseCommandPayload.ACTION_ENGAGE_TRACK -> master.engageTrack(
                        server, payload.a(), payload.b() != 0 ? payload.targetPos() : null);
                case AirDefenseCommandPayload.ACTION_ENGAGE_ALL -> master.engageAllHostiles(server);
                case AirDefenseCommandPayload.ACTION_RENAME_ASSET -> master.renameAsset(
                        server, payload.targetPos(), payload.text());
                case AirDefenseCommandPayload.ACTION_SET_PRIORITY -> master.setWeaponPriority(
                        server, WeaponPriority.byOrdinal(payload.a()));
                case AirDefenseCommandPayload.ACTION_CYCLE_SITE_MODE -> master.cycleSiteMode(
                        server, payload.targetPos());
                default -> {
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.team.TeamActionPayload.TYPE,
                (payload, ctx) -> {
                    ServerPlayer player = ctx.player();
                    if (!TEAM_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) {
                        return;
                    }
                    com.conasg.modernwarfare.mc.team.TeamManager.handleAction(player, payload);
                });

        ServerPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.map.MapViewportRequestPayload.TYPE,
                (payload, ctx) -> {
                    ServerPlayer player = ctx.player();
                    if (!VIEWPORT_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) {
                        return;
                    }
                    com.conasg.modernwarfare.mc.map.ReconServerManager.handleViewportRequest(player, payload);
                });

        ServerPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.map.PoiActionPayload.TYPE,
                (payload, ctx) -> {
                    ServerPlayer player = ctx.player();
                    if (!POI_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) {
                        return;
                    }
                    com.conasg.modernwarfare.mc.map.ReconServerManager.handlePoiAction(player, payload);
                });

        ServerPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.comms.RadioControlPayload.TYPE,
                (payload, ctx) -> com.conasg.modernwarfare.mc.comms.RadioVoiceRouter.handleControl(ctx.player(), payload));
    }

    /** Send a clientbound payload if the player's connection supports it (safe for mock GameTest players). */
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, payload.type())) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    private static final double MONITOR_CONTROL_REACH_SQ = 16.0 * 16.0;

    /** Server-side authority boundary for custom screens not backed by a container menu. */
    static boolean canControl(ServerPlayer player, BlockPos pos) {
        if (!player.level().isLoaded(pos)
                || !player.level().getWorldBorder().isWithinBounds(pos)
                || !player.level().mayInteract(player, pos)) {
            return false;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= MONITOR_CONTROL_REACH_SQ) {
            return true;
        }
        // For multi-block wall monitors, allow control when standing near any tile of the screen.
        if (player.level().getBlockEntity(pos) instanceof WallDisplayTile screen && screen.isMaster()
                && screen instanceof NetworkDevice device) {
            for (BlockPos tile : device.networkMultiblockTiles(pos)) {
                if (player.distanceToSqr(Vec3.atCenterOf(tile)) <= MONITOR_CONTROL_REACH_SQ) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int clampCoord(int v) {
        return Math.max(-MAX_WORLD_COORD, Math.min(MAX_WORLD_COORD, v));
    }

    private static BlockPos clampTargetPos(net.minecraft.world.level.Level level, int x, int y, int z) {
        int cy = Math.max(level.getMinY() - 64, Math.min(level.getMaxY() + 256, y));
        return new BlockPos(clampCoord(x), cy, clampCoord(z));
    }
}
