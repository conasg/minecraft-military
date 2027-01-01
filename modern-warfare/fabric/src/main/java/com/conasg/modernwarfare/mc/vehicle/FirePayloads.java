package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Working a rocket launcher, a howitzer or a plane's cruise missiles, from its seat or from a tablet paired with it. */
public final class FirePayloads {

    /** How far a tablet's own radio reaches. */
    public static final double TABLET_REACH = 128.0;
    private static final StreamCodec<RegistryFriendlyByteBuf, List<BlockPos>> PLACES =
            BlockPos.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(64));

    public enum Order { ASK, TARGET, LAY, JACKS_DOWN, JACKS_UP, STOW, CRANE, FIRE_ONE, FIRE_ALL, STOP, FIRE_TOGETHER, CHANGE_ROUND }

    /** Whether the tablet can hear its launcher. */
    public enum Link { NOT_PAIRED, OUT_OF_REACH, OK }

    /** Why a target cannot be hit from here, if it cannot. A hill or an unseen problem does not stop anyone firing. */
    public enum Problem { NONE, NO_TARGET, TOO_NEAR, TOO_FAR, TILTED, CAB, HILL }

    private FirePayloads() {
    }

    /** Gunner to server, while a key is held and once when let go. */
    public record Hold(double turn, double raise, boolean fire) implements CustomPacketPayload {
        public static final Type<Hold> TYPE = new Type<>(ModernWarfare.id("launcher_hold"));
        static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeFloat((float) p.turn);
                    buf.writeFloat((float) p.raise);
                    buf.writeBoolean(p.fire);
                },
                buf -> new Hold(buf.readFloat(), buf.readFloat(), buf.readBoolean()));

        @Override
        public Type<Hold> type() {
            return TYPE;
        }
    }

    /** Anyone aboard to server: lower or raise the jacks, or work the crane on a vehicle that has one instead. */
    public record Jacks() implements CustomPacketPayload {
        public static final Type<Jacks> TYPE = new Type<>(ModernWarfare.id("launcher_jacks"));
        static final StreamCodec<RegistryFriendlyByteBuf, Jacks> CODEC = StreamCodec.unit(new Jacks());

        @Override
        public Type<Jacks> type() {
            return TYPE;
        }
    }

    /** Tablet to server. The place only matters for {@link Order#TARGET}. */
    public record Ask(Order order, int x, int z) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ModernWarfare.id("launcher_ask"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeEnum(p.order);
                    buf.writeInt(p.x);
                    buf.writeInt(p.z);
                },
                buf -> new Ask(buf.readEnum(Order.class), buf.readInt(), buf.readInt()));

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** Tablet to server: the way that a plane's cruise missiles take, as the pilot has drawn it. */
    public record Way(List<BlockPos> corners) implements CustomPacketPayload {
        public static final Type<Way> TYPE = new Type<>(ModernWarfare.id("cruise_way"));
        static final StreamCodec<RegistryFriendlyByteBuf, Way> CODEC = PLACES.map(Way::new, Way::corners);

        @Override
        public Type<Way> type() {
            return TYPE;
        }
    }

    /**
     * How the player at a mortar has to turn its wheels, as nothing else does.
     *
     * @param turn     degrees still to turn, above 0 to the left
     * @param dial     what to set on the sight for the target
     * @param distance what it is set to
     * @param reaches  whether it turns that far without being set down anew
     */
    public record Wheels(double turn, double dial, double distance, boolean reaches) {
        public boolean isSet() {
            return reaches && Math.abs(turn) < 0.5 && Math.abs(dial - distance) < 1.5;
        }
    }

    /**
     * Server to tablet: everything on its FIRE page.
     *
     * @param heading  which way the tubes point: {@code atan2(x, z)}
     * @param pod      what kind of pod is aboard, or null
     * @param usesPods whether it takes whole pods
     * @param crane    what its crane's button would do
     * @param onAim    whether they point where the plan wants
     * @param hits     where the last rockets came down, oldest first
     * @param howitzer whether it is a gun that fires shells
     * @param atOnce   how many shells it could make land at the same moment
     * @param plane    whether it is a plane with cruise missiles
     * @param wheels   for a mortar, how to turn its wheels, else null
     * @param route    where a plane's cruise missiles go round by
     * @param round    which kind of shell or rocket is chosen, or null if there is no choice
     */
    public record Status(Link link, String name, double x, double z, double heading, int rockets, int tubes,
                         @Nullable PodKind pod, boolean hasJacks, boolean usesPods, VehicleLauncher.CraneUse crane,
                         RocketLauncher.Snag snag, boolean firing, boolean laying, boolean onAim, boolean jacksWanted,
                         double jacks, Problem problem, BlockPos target, BlockPos hill, double nearest,
                         double furthest, double range, double seconds, double scatter, List<BlockPos> hits,
                         boolean howitzer, int atOnce, boolean plane, @Nullable Wheels wheels, List<BlockPos> route, @Nullable Filling round)
            implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(ModernWarfare.id("launcher_status"));
        static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.of(Status::write, Status::read);

        /** For everything but a mortar and a plane. */
        Status(Link link, String name, double x, double z, double heading, int rockets, int tubes,
               @Nullable PodKind pod, boolean hasJacks, boolean usesPods, VehicleLauncher.CraneUse crane,
               RocketLauncher.Snag snag, boolean firing, boolean laying, boolean onAim, boolean jacksWanted,
               double jacks, Problem problem, BlockPos target, BlockPos hill, double nearest,
               double furthest, double range, double seconds, double scatter, List<BlockPos> hits,
               boolean howitzer, int atOnce, boolean plane) {
            this(link, name, x, z, heading, rockets, tubes, pod, hasJacks, usesPods, crane, snag, firing, laying, onAim, jacksWanted, jacks, problem,
                    target, hill, nearest, furthest, range, seconds, scatter, hits, howitzer, atOnce, plane, null, List.of(), null);
        }

        public static Status mortar(String name, double x, double z, double heading, Problem problem, BlockPos target, double range,
                                    double seconds, double scatter, List<BlockPos> hits, Wheels wheels) {
            return new Status(Link.OK, name, x, z, heading, 0, 0, null, false, false, VehicleLauncher.CraneUse.NONE, RocketLauncher.Snag.NONE, false,
                    false, problem == Problem.NONE && wheels.isSet(), false, 0, problem, target, BlockPos.ZERO, MortarArc.NEAREST, MortarArc.FURTHEST,
                    range, seconds, scatter, hits, false, 0, false, wheels, List.of(), null);
        }

        static Status without(Link link) {
            return new Status(link, "", 0, 0, 0, 0, 0, null, false, false, VehicleLauncher.CraneUse.NONE, RocketLauncher.Snag.NONE, false, false, false, false, 0,
                    Problem.NO_TARGET, BlockPos.ZERO, BlockPos.ZERO, 0, 0, 0, 0, 0, List.of(), false, 0, false);
        }

        private static void write(RegistryFriendlyByteBuf buf, Status s) {
            buf.writeEnum(s.link);
            buf.writeUtf(s.name, 64);
            buf.writeDouble(s.x);
            buf.writeDouble(s.z);
            buf.writeFloat((float) s.heading);
            buf.writeVarInt(s.rockets);
            buf.writeVarInt(s.tubes);
            buf.writeVarInt(s.pod == null ? 0 : s.pod.ordinal() + 1);
            buf.writeBoolean(s.hasJacks);
            buf.writeBoolean(s.usesPods);
            buf.writeEnum(s.crane);
            buf.writeEnum(s.snag);
            buf.writeBoolean(s.firing);
            buf.writeBoolean(s.laying);
            buf.writeBoolean(s.onAim);
            buf.writeBoolean(s.jacksWanted);
            buf.writeFloat((float) s.jacks);
            buf.writeEnum(s.problem);
            buf.writeBlockPos(s.target);
            buf.writeBlockPos(s.hill);
            for (double v : new double[] {s.nearest, s.furthest, s.range, s.seconds, s.scatter}) {
                buf.writeFloat((float) v);
            }
            PLACES.encode(buf, s.hits);
            buf.writeBoolean(s.howitzer);
            buf.writeVarInt(s.atOnce);
            buf.writeBoolean(s.plane);
            buf.writeBoolean(s.wheels != null);
            if (s.wheels != null) {
                buf.writeFloat((float) s.wheels.turn);
                buf.writeFloat((float) s.wheels.dial);
                buf.writeFloat((float) s.wheels.distance);
                buf.writeBoolean(s.wheels.reaches);
            }
            PLACES.encode(buf, s.route);
            buf.writeVarInt(s.round == null ? 0 : s.round.ordinal() + 1);
        }

        private static Status read(RegistryFriendlyByteBuf buf) {
            return new Status(buf.readEnum(Link.class), buf.readUtf(64), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                    buf.readVarInt(), buf.readVarInt(), readPod(buf), buf.readBoolean(), buf.readBoolean(),
                    buf.readEnum(VehicleLauncher.CraneUse.class), buf.readEnum(RocketLauncher.Snag.class), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readEnum(Problem.class),
                    buf.readBlockPos(), buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), PLACES.decode(buf), buf.readBoolean(), buf.readVarInt(), buf.readBoolean(),
                    buf.readBoolean() ? new Wheels(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean()) : null, PLACES.decode(buf), readRound(buf));
        }

        @Nullable
        private static Filling readRound(RegistryFriendlyByteBuf buf) {
            int kind = buf.readVarInt();
            return kind > 0 && kind <= Filling.values().length ? Filling.values()[kind - 1] : null;
        }

        @Nullable
        private static PodKind readPod(RegistryFriendlyByteBuf buf) {
            int kind = buf.readVarInt();
            return kind > 0 && kind <= PodKind.values().length ? PodKind.values()[kind - 1] : null;
        }

        @Override
        public Type<Status> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Jacks.TYPE, Jacks.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Way.TYPE, Way.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Status.TYPE, Status.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (p, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && Double.isFinite(p.turn() + p.raise())) {
                VehicleLauncher launcher = vehicle.launcher();
                VehicleTurret turret = vehicle.turret();
                if (launcher != null) {
                    launcher.hold(ctx.player(), p.turn(), p.raise(), p.fire());
                } else if (turret != null && turret.howitzer() != null) {
                    turret.howitzer().hold(ctx.player(), p.fire());
                }
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Jacks.TYPE, (p, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && vehicle.spec().ramp().isPresent()) {
                vehicle.workRamp(ctx.player());
                return;
            }
            VehicleLauncher launcher = riddenBy(ctx.player());
            if (launcher != null && launcher.rack().crane() != null) {
                workCrane(ctx.player(), launcher);
            } else if (launcher != null) {
                workJacks(ctx.player(), launcher);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (p, ctx) ->
                ServerPlayNetworking.send(ctx.player(), answer(ctx.player(), p)));
        ServerPlayNetworking.registerGlobalReceiver(Way.TYPE, (p, ctx) -> {
            setWay(ctx.player(), p.corners());
            ServerPlayNetworking.send(ctx.player(), answer(ctx.player(), new Ask(Order.ASK, 0, 0)));
        });
    }

    static void workJacks(ServerPlayer player, VehicleLauncher launcher) {
        if (!launcher.setJacks(!launcher.rack().jacksWanted())) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.stop_first"));
        }
    }

    static void workCrane(ServerPlayer player, FireControl launcher) {
        String wrong = launcher.workCrane();
        if (wrong != null) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.crane." + wrong));
        }
    }

    @Nullable
    private static VehicleLauncher riddenBy(Player player) {
        return player.getVehicle() instanceof VehicleEntity vehicle ? vehicle.launcher() : null;
    }

    @Nullable
    private static FireControl inReach(ServerPlayer player, VehicleEntity vehicle) {
        return vehicle.damage().isWreck() || vehicle.distanceTo(player) > TABLET_REACH ? null : vehicle.fireControl();
    }

    /** Gives the plane that this player's tablet is paired with a way for its cruise missiles. */
    public static void setWay(ServerPlayer player, List<BlockPos> corners) {
        UUID paired = TacticalTabletItem.findAccessibleTablet(player).get(ModernWarfareRegistries.PAIRED_LAUNCHER);
        if (paired != null && player.level().getEntity(paired) instanceof VehicleEntity vehicle && inReach(player, vehicle) instanceof VehicleStrike strike) {
            strike.setRoute(corners);
        }
    }

    /** Does what the tablet asks, and says how things stand afterwards. */
    public static Status answer(ServerPlayer player, Ask ask) {
        ItemStack tablet = TacticalTabletItem.findAccessibleTablet(player);
        UUID paired = tablet.get(ModernWarfareRegistries.PAIRED_LAUNCHER);
        if (paired == null) {
            return Status.without(Link.NOT_PAIRED);
        }
        Entity found = player.level().getEntity(paired);
        if (found instanceof MortarEntity mortar && mortar.distanceTo(player) <= TABLET_REACH) {
            return mortar.answer(player, ask);
        }
        if (!(found instanceof VehicleEntity vehicle)) {
            return Status.without(Link.OUT_OF_REACH);
        }
        FireControl launcher = inReach(player, vehicle);
        if (launcher == null) {
            return Status.without(Link.OUT_OF_REACH);
        }
        switch (ask.order()) {
            case ASK -> {
            }
            case TARGET -> launcher.aimAt(player, ask.x(), ask.z());
            case LAY -> launcher.lay();
            case JACKS_DOWN, JACKS_UP -> launcher.setJacks(ask.order() == Order.JACKS_DOWN);
            case STOW -> launcher.stow();
            case CRANE -> workCrane(player, launcher);
            case FIRE_ONE -> launcher.fire(1);
            case FIRE_ALL -> launcher.fireAll();
            case FIRE_TOGETHER -> launcher.fireTogether();
            case STOP -> launcher.fire(0);
            case CHANGE_ROUND -> launcher.changeRound();
        }
        return launcher.status();
    }

    /** Ties the tablet in a player's tablet slot to this vehicle or mortar, if they have one. */
    public static void pairWorn(Player player, Entity vehicle) {
        ItemStack tablet = TacticalTabletItem.findAccessibleTablet(player);
        if (!tablet.isEmpty() && pair(tablet, vehicle)) {
            CommsSlotContainer.setTabletItem(player, tablet);
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.paired", vehicle.getName()));
        }
    }

    /** @return whether it was not already */
    public static boolean pair(ItemStack tablet, Entity vehicle) {
        return !vehicle.getUUID().equals(tablet.set(ModernWarfareRegistries.PAIRED_LAUNCHER, vehicle.getUUID()));
    }
}
