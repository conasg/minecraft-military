package com.conasg.modernwarfare.mc.jammer;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.jammer.JammerBeam;
import com.conasg.modernwarfare.core.jammer.LinkStrain;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What handheld jammers do to drones. Works out who is in whose beam, wears their links down, and lets them go once a link
 * breaks. Whatever carries a radio link asks {@link #interference} how much of its signal is gone.
 */
public final class DroneJamming {

    /** On somebody whose jammer is on. Sent to everyone near, who see the lamps and hear it. */
    private static final AttachmentType<Boolean> ON = AttachmentRegistry.create(ModernWarfare.id("jammer_on"),
            b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
    /** The radio of a large drone is steadier than that of a small one. */
    private static final double LARGE = 0.35;
    /** An attack drone listens to satellites only. Drowning those out takes twice as long. */
    private static final double SATELLITES = 0.5;

    private static final Map<UUID, Beam> BEAMS = new HashMap<>();
    private static final Map<Entity, LinkStrain> LINKS = new HashMap<>();

    private DroneJamming() {
    }

    /** What the server remembers of a jammer that is on. */
    private static final class Beam {
        int used;
        News told = News.NOTHING;
    }

    /** Player to server: the trigger is pulled or let go. */
    public record Transmit(boolean on) implements CustomPacketPayload {
        public static final Type<Transmit> TYPE = new Type<>(ModernWarfare.id("jammer_transmit"));
        static final StreamCodec<RegistryFriendlyByteBuf, Transmit> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Transmit::on, Transmit::new);

        @Override
        public Type<Transmit> type() {
            return TYPE;
        }
    }

    /**
     * Server to whoever holds the jammer: what it does.
     *
     * @param drones  how many are in the beam
     * @param percent how far the link of the one that is closest to breaking is worn down; 100 once it has broken
     */
    public record News(int drones, int percent) implements CustomPacketPayload {
        public static final Type<News> TYPE = new Type<>(ModernWarfare.id("jammer_news"));
        public static final News NOTHING = new News(0, 0);
        static final StreamCodec<RegistryFriendlyByteBuf, News> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, News::drones, ByteBufCodecs.VAR_INT, News::percent, News::new);

        @Override
        public Type<News> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Transmit.TYPE, Transmit.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(News.TYPE, News.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Transmit.TYPE, (p, ctx) -> transmit(ctx.player(), p.on()));
        ServerTickEvents.END_SERVER_TICK.register(DroneJamming::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> BEAMS.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            BEAMS.clear();
            LINKS.clear();
        });
        JammerCharging.register();
    }

    /** Whether this player's jammer is on. Both sides of the game know. */
    public static boolean isOn(Player player) {
        return player.getAttachedOrElse(ON, false);
    }

    /** How much of its signal a drone loses to handheld jammers, from 0 to 1. */
    public static double interference(Entity drone) {
        LinkStrain link = LINKS.get(drone);
        return link == null ? 0 : link.interference();
    }

    /** @return whether it is on now */
    public static boolean transmit(ServerPlayer player, boolean on) {
        if (!on || !canTransmit(player)) {
            switchOff(player);
            return false;
        }
        if (BEAMS.putIfAbsent(player.getUUID(), new Beam()) == null) {
            player.setAttached(ON, true);
        }
        return true;
    }

    private static void switchOff(ServerPlayer player) {
        Beam beam = BEAMS.remove(player.getUUID());
        if (beam != null) {
            player.removeAttached(ON);
            tell(player, beam, News.NOTHING);
        }
    }

    private static boolean canTransmit(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return GunItem.isReadyIn(player) && stack.getItem() instanceof GunItem gun && gun.kind().jams() && GunItem.rounds(stack) > 0
                && GunHandling.reloadOf(player) == 0;
    }

    private static void tick(MinecraftServer server) {
        if (!BEAMS.isEmpty()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Beam beam = BEAMS.get(player.getUUID());
                if (beam == null) {
                    continue;
                }
                if (!canTransmit(player)) {
                    switchOff(player);
                    continue;
                }
                tell(player, beam, sweep(player));
                if (++beam.used >= GunKind.JAMMER_TICKS) {
                    beam.used = 0;
                    ItemStack stack = player.getMainHandItem();
                    stack.set(ModernWarfareRegistries.GUN_ROUNDS, GunItem.rounds(stack) - 1);
                }
            }
        }
        LINKS.entrySet().removeIf(one -> {
            Entity drone = one.getKey();
            LinkStrain link = one.getValue();
            link.tick();
            if (drone.isRemoved() || link.isOver()) {
                return true;
            }
            if (link.isBroken()) {
                giveWay(drone);
            }
            return false;
        });
    }

    /** Everything in the beam feels it. */
    private static News sweep(ServerPlayer player) {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        AABB ahead = new AABB(eye, eye.add(look.scale(JammerBeam.REACH))).inflate(JammerBeam.REACH * Math.sin(Math.toRadians(JammerBeam.EDGE)));
        int drones = 0;
        int most = 0;
        for (Entity drone : level.getEntities(player, ahead, DroneJamming::hasLink)) {
            Vec3 at = HunterMissileEntity.middle(drone);
            double strength = JammerBeam.strength(Conv.core(eye), Conv.core(look), Conv.core(at));
            if (strength <= 0 || !getsThrough(level, eye, at)) {
                continue;
            }
            LinkStrain link = LINKS.computeIfAbsent(drone, d -> new LinkStrain());
            link.feel(strength, resistance(drone));
            drones++;
            most = Math.max(most, link.isBroken() ? 100 : Math.min(99, (int) Math.ceil(100 * link.strain())));
        }
        return new News(drones, most);
    }

    private static void tell(ServerPlayer player, Beam beam, News news) {
        if (!news.equals(beam.told) && ServerPlayNetworking.canSend(player, News.TYPE)) {
            ServerPlayNetworking.send(player, news);
        }
        beam.told = news;
    }

    /** Whether it is a drone in the air, or one on the ground that somebody is connected to. */
    private static boolean hasLink(Entity one) {
        if (!one.isAlive()) {
            return false;
        }
        if (one instanceof DroneEntity drone) {
            return !drone.isCrippled() && (drone.isFlying() || drone.operator() != null);
        }
        if (one instanceof OwaDroneEntity drone) {
            return !drone.isCrippled();
        }
        return one instanceof VehicleEntity vehicle && vehicle.remote() != null && vehicle.isAway();
    }

    private static double resistance(Entity one) {
        if (one instanceof DroneEntity drone) {
            return drone.ewResistance();
        }
        return one instanceof OwaDroneEntity drone ? 1 - SATELLITES * (1 - drone.munitionConfig().ewResistance()) : LARGE;
    }

    /** Its link is gone. The large ones notice by themselves, as nobody hears them any more. */
    private static void giveWay(Entity one) {
        if (one instanceof DroneEntity drone && !drone.hasLostLink() && drone.operator() != null) {
            drone.setSignal(0);
            drone.loseLink();
        } else if (one instanceof OwaDroneEntity drone && !drone.isJamSpoofed() && one.level() instanceof ServerLevel level) {
            drone.applyJamDisruption(level, false);
        }
    }

    /** Radio goes through leaves, glass and smoke, but not through walls and hills. */
    private static boolean getsThrough(ServerLevel level, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()) {
            @Override
            public VoxelShape getBlockShape(BlockState state, BlockGetter world, BlockPos pos) {
                return state.is(BlockTags.LEAVES) ? Shapes.empty() : super.getBlockShape(state, world, pos);
            }
        });
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(to) < 1.5;
    }
}
