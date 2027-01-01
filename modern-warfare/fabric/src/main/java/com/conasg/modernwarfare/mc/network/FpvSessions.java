package com.conasg.modernwarfare.mc.network;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernwarfare.core.drone.LinkQuality;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import com.conasg.modernwarfare.mc.DroneControllerItem;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-side FPV control sessions: one per operator. */
public final class FpvSessions {

    public static final String REASON_SIGNAL_LOST = "gui.modern_warfare.fpv.reason.signal_lost";
    public static final String REASON_JAMMED = "gui.modern_warfare.fpv.reason.jammed";
    /** From here on the pilot is told why the signal is bad. */
    private static final double SHOWS_JAMMING = 0.1;
    public static final String REASON_LINK_CLOSED = "gui.modern_warfare.fpv.reason.link_closed";
    public static final String REASON_LANDING = "gui.modern_warfare.fpv.reason.landing";
    public static final String REASON_BATTERY_DEAD = "gui.modern_warfare.fpv.reason.battery_dead";
    public static final String REASON_CONTROLLER_DOWN = "gui.modern_warfare.fpv.reason.controller_down";
    public static final String REASON_OPERATOR_HIT = "gui.modern_warfare.fpv.reason.operator_hit";

    private static final class Session {
        final UUID droneUuid;
        final LinkQuality.Tracker tracker = new LinkQuality.Tracker();

        Session(UUID droneUuid) {
            this.droneUuid = droneUuid;
        }
    }

    /** On a player who is flying a drone. Sent to everyone near, who see them in goggles with a controller. */
    private static final AttachmentType<Boolean> PILOTING = AttachmentRegistry.create(ModernWarfare.id("piloting"),
            b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private FpvSessions() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(FpvSessions::onServerTick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> disconnect(handler.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SESSIONS.clear());
    }

    public static boolean start(ServerPlayer player, DroneEntity drone) {
        if (DimensionInterference.isScrambled(player.level()) || DimensionInterference.isScrambled(drone.level())) {
            player.sendOverlayMessage(DimensionInterference.scrambledMessage(player.level(), "FPV"));
            return false;
        }
        if (drone.operator() != null && !player.getUUID().equals(drone.operator())) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.in_use"));
            return false;
        }
        drone.setOperator(player.getUUID());
        drone.setSignal(1.0);
        SESSIONS.put(player.getUUID(), new Session(drone.getUUID()));
        player.setAttached(PILOTING, true);
        ModernWarfareNetwork.sendToPlayer(player, new FpvStartPayload(drone.getId()));
        return true;
    }

    /** Whether this player is flying a drone. Works on both sides. */
    public static boolean isPiloting(Player player) {
        return player.hasAttached(PILOTING);
    }

    public static boolean isActive(UUID playerId) {
        return SESSIONS.containsKey(playerId);
    }

    public static void end(ServerPlayer player, String reasonKey) {
        closeRemovedSession(player, SESSIONS.remove(player.getUUID()), reasonKey);
    }

    public static void disconnect(ServerPlayer player) {
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) {
            releaseDrone(player.level().getServer(), player.getUUID(), session);
        }
    }

    public static void onDroneDestroyed(DroneEntity drone) {
        if (!(drone.level() instanceof ServerLevel server)) {
            return;
        }
        SESSIONS.entrySet().removeIf(entry -> {
            if (!entry.getValue().droneUuid.equals(drone.getUUID())) {
                return false;
            }
            ServerPlayer player = server.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                notifyEnd(player, REASON_SIGNAL_LOST);
            }
            return true;
        });
    }

    @Nullable
    public static DroneEntity sessionDrone(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return null;
        }
        return player.level().getEntity(session.droneUuid) instanceof DroneEntity drone ? drone : null;
    }

    @Nullable
    private static DroneEntity findDrone(MinecraftServer server, UUID droneUuid) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(droneUuid) instanceof DroneEntity drone && !drone.isRemoved()) {
                return drone;
            }
        }
        return null;
    }

    private static void releaseDrone(MinecraftServer server, UUID playerId, Session session) {
        DroneEntity drone = findDrone(server, session.droneUuid);
        if (drone != null && playerId.equals(drone.operator())) {
            drone.setOperator(null);
        }
    }

    private static void onServerTick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) {
            return;
        }
        SESSIONS.entrySet().removeIf(entry -> tickSession(server, entry.getKey(), entry.getValue()));
    }

    private static boolean tickSession(MinecraftServer server, UUID playerId, Session session) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null || player.isRemoved() || !player.isAlive() || com.conasg.modernwarfare.mc.medic.Wounds.is(player)) {
            if (player != null) {
                player.removeAttached(PILOTING);
            }
            releaseDrone(server, playerId, session);
            return true;
        }
        DroneEntity drone = findDrone(server, session.droneUuid);
        if (drone == null) {
            notifyEnd(player, REASON_SIGNAL_LOST);
            return true;
        }
        if (drone.level() != player.level()) {
            return closeActiveSession(player, session, REASON_LINK_CLOSED);
        }
        if (DimensionInterference.isScrambled(player.level())) {
            drone.setSignal(0.0);
            drone.loseLink();
            return closeActiveSession(player, session, REASON_SIGNAL_LOST);
        }
        if (drone.hasLostLink() || !playerId.equals(drone.operator())) {
            return closeActiveSession(player, session, drone.batteryCharge() <= 0
                    ? REASON_BATTERY_DEAD : DroneJamming.interference(drone) >= 1 ? REASON_JAMMED : REASON_SIGNAL_LOST);
        }
        boolean holding = player.getMainHandItem().getItem() instanceof DroneControllerItem
                && drone.getUUID().equals(player.getMainHandItem().get(ModernWarfareRegistries.PAIRED_DRONE));
        if (!holding) {
            return closeActiveSession(player, session, REASON_CONTROLLER_DOWN);
        }
        if (player.hurtTime > 0) {
            return closeActiveSession(player, session, REASON_OPERATOR_HIT);
        }

        drone.tickJamDecay();
        ServerLevel serverLevel = (ServerLevel) drone.level();
        String teamId = com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(player);
        double directRange = drone.commsLink().antennaTier() == RadioPropagation.AntennaTier.LONG
                ? RadioPropagation.LONG_RANGE_MAX
                : Math.max(RadioPropagation.SHORT_RANGE_MAX, drone.config().linkRange());
        double jamRes = drone.isEccmHardened() ? 0.85 : 0.0;
        var meshLink = com.conasg.modernwarfare.mc.comms.CommsWorldRegistry.evaluatePointToPoint(
                serverLevel, teamId,
                player.position(), directRange, jamRes,
                drone.position(), directRange, jamRes);

        EngineeringNetworkApi.UavLinkStatus status = EngineeringNetworkApi.evaluateUavLink(
                serverLevel, player.blockPosition(), drone.blockPosition(),
                drone.commsLink().antennaTier(), true);

        double engQuality = 0.0;
        if (status.linked()) {
            if (status.activeTier() == RadioPropagation.AntennaTier.SATELLITE) {
                engQuality = status.signalPercent() / 100.0;
            } else {
                double distance = player.position().distanceTo(drone.position());
                double effectiveRange = Math.max(RadioPropagation.SHORT_RANGE_MAX, status.effectiveMaxRange());
                engQuality = Math.min(LinkQuality.quality(distance, effectiveRange), status.signalPercent() / 100.0);
            }
        }

        double bestRaw = Math.max(engQuality, meshLink.snr());
        String badge;
        if (meshLink.relayed() && meshLink.snr() >= engQuality) {
            badge = "RELAY " + meshLink.hops() + "H";
        } else {
            badge = switch (status.activeTier()) {
                case SATELLITE -> "SATCOM";
                case LONG -> "RF-L 850m";
                case SHORT, NONE -> "RF-S 150m";
            };
        }
        double jam = Math.max(drone.jamInterference(), DroneJamming.interference(drone));
        drone.setActiveLinkLabel(jam > SHOWS_JAMMING ? DroneEntity.JAMMED : badge);

        // Smooth through dwell tracker (0m = full quality, >100m = dead link)
        double syntheticDist = bestRaw <= 0.01 ? 200.0 : (1.0 - bestRaw) * 100.0;
        double quality = session.tracker.update(syntheticDist, 100.0, 1.0 / 20);
        if (bestRaw > 0.01) {
            quality = Math.min(quality, bestRaw);
        }
        double jammedQuality = Math.max(0.0, quality * (1.0 - jam));
        drone.setSignal(jammedQuality);
        if (!session.tracker.lost()) {
            return false;
        }
        drone.loseLink();
        return closeActiveSession(player, session, REASON_SIGNAL_LOST);
    }

    private static boolean closeActiveSession(ServerPlayer player, Session session, String reasonKey) {
        releaseDrone(player.level().getServer(), player.getUUID(), session);
        notifyEnd(player, reasonKey);
        return true;
    }

    private static void closeRemovedSession(ServerPlayer player, @Nullable Session session, String reasonKey) {
        if (session != null) {
            releaseDrone(player.level().getServer(), player.getUUID(), session);
        }
        notifyEnd(player, reasonKey);
    }

    private static void notifyEnd(ServerPlayer player, String reasonKey) {
        player.removeAttached(PILOTING);
        ModernWarfareNetwork.sendToPlayer(player, new FpvEndPayload(reasonKey));
    }
}
