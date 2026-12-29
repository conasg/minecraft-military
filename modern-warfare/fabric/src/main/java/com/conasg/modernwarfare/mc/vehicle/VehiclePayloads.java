package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** What drivers tell the server, and what the server tells everyone else. */
public final class VehiclePayloads {

    /** How far a player may stray from a controller while marking its zone. */
    public static final double MARKING_REACH = 64.0;

    private VehiclePayloads() {
    }

    /** Driver to server, every tick: where my vehicle has got to. */
    public record Drive(int vehicle, VehicleState state) implements CustomPacketPayload {
        public static final Type<Drive> TYPE = new Type<>(ModernWarfare.id("vehicle_drive"));
        static final StreamCodec<RegistryFriendlyByteBuf, Drive> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    write(buf, p.state);
                },
                buf -> new Drive(buf.readVarInt(), read(buf)));

        @Override
        public Type<Drive> type() {
            return TYPE;
        }
    }

    /**
     * Server to everyone watching.
     *
     * @param jump whether to go there at once, driver included, instead of gliding
     */
    public record Move(int vehicle, VehicleState state, boolean jump) implements CustomPacketPayload {
        public static final Type<Move> TYPE = new Type<>(ModernWarfare.id("vehicle_move"));
        static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    write(buf, p.state);
                    buf.writeBoolean(p.jump);
                },
                buf -> new Move(buf.readVarInt(), read(buf), buf.readBoolean()));

        @Override
        public Type<Move> type() {
            return TYPE;
        }
    }

    /** Server to driver, whose game runs the physics: something shoved you. {@code at} is in the vehicle's space. */
    public record Push(int vehicle, Vec3 impulse, Vec3 at) implements CustomPacketPayload {
        public static final Type<Push> TYPE = new Type<>(ModernWarfare.id("vehicle_push"));
        static final StreamCodec<RegistryFriendlyByteBuf, Push> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    for (double v : new double[] {p.impulse.x(), p.impulse.y(), p.impulse.z(), p.at.x(), p.at.y(), p.at.z()}) {
                        buf.writeFloat((float) v);
                    }
                },
                buf -> new Push(buf.readVarInt(), new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()),
                        new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat())));

        @Override
        public Type<Push> type() {
            return TYPE;
        }
    }

    /** Somebody to the server: where in a vehicle I stand. {@code vehicle} is -1 once I have left. */
    public record Stand(int vehicle, Vec3 feet, Vec3 leaning, float turned, boolean inside) implements CustomPacketPayload {
        public static final Type<Stand> TYPE = new Type<>(ModernWarfare.id("vehicle_stand"));
        static final StreamCodec<RegistryFriendlyByteBuf, Stand> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    for (double v : new double[] {p.feet.x(), p.feet.y(), p.feet.z(), p.leaning.x(), p.leaning.z(), p.turned}) {
                        buf.writeFloat((float) v);
                    }
                    buf.writeBoolean(p.inside);
                },
                buf -> new Stand(buf.readVarInt(), new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()),
                        new Vec3(buf.readFloat(), 0, buf.readFloat()), buf.readFloat(), buf.readBoolean()));

        public static Stand nowhere() {
            return new Stand(-1, Vec3.ZERO, Vec3.ZERO, 0, false);
        }

        @Override
        public Type<Stand> type() {
            return TYPE;
        }
    }

    /** The server to everyone watching: where somebody else stands. To somebody themself: they went through the crew's door. */
    public record Standing(int player, Stand where) implements CustomPacketPayload {
        public static final Type<Standing> TYPE = new Type<>(ModernWarfare.id("vehicle_standing"));
        static final StreamCodec<RegistryFriendlyByteBuf, Standing> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Standing::player, Stand.CODEC, Standing::where, Standing::new);

        @Override
        public Type<Standing> type() {
            return TYPE;
        }

        /** In the game of somebody who watches. */
        public void show(Level level) {
            if (!(level.getEntity(player) instanceof Player who)) {
                return;
            }
            if (!who.isLocalPlayer()) {
                place(who, where);
            } else if (level.getEntity(where.vehicle) instanceof VehicleEntity vehicle) {
                vehicle.wentThrough(who, where.inside);
            }
        }
    }

    private static boolean place(Player who, Stand where) {
        if (who.level().getEntity(where.vehicle) instanceof VehicleEntity vehicle && vehicle.hear(who, where.feet, where.leaning, where.turned, where.inside)) {
            return true;
        }
        OnFoot.set(who, null);
        return false;
    }

    private static void stand(ServerPlayer player, Stand where) {
        OnFoot last = OnFoot.of(player);
        boolean stands = place(player, where);
        if (!stands && last == null) {
            return;
        }
        Standing news = new Standing(player.getId(), stands ? where : Stand.nowhere());
        for (ServerPlayer other : PlayerLookup.tracking(player)) {
            if (other != player) {
                ServerPlayNetworking.send(other, news);
            }
        }
    }

    /** Occupant to server: move me to the next free seat. */
    public record SwitchSeat() implements CustomPacketPayload {
        public static final Type<SwitchSeat> TYPE = new Type<>(ModernWarfare.id("vehicle_switch_seat"));
        static final StreamCodec<RegistryFriendlyByteBuf, SwitchSeat> CODEC = StreamCodec.unit(new SwitchSeat());

        @Override
        public Type<SwitchSeat> type() {
            return TYPE;
        }
    }

    /** What an occupant can switch, open or fire from their seat. */
    public enum Control {
        HEADLIGHTS, WINDOW, SMOKE, SHELLS, STOW, HORN, LAY, CRANE, FIRE, JACKS, GEAR, RADAR, RAMP, GET_OUT, EJECT,
        FLAK_MODE, FLAK_BURST, FLAK_LOCK, TAKE_CONTROLS
    }

    /** Occupant to server: designate a radar contact on the Gepard PPI scope (-1 to drop lock). */
    public record Designate(long targetId) implements CustomPacketPayload {
        public static final Type<Designate> TYPE = new Type<>(ModernWarfare.id("flak_designate"));
        static final StreamCodec<RegistryFriendlyByteBuf, Designate> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Designate::targetId, Designate::new);

        @Override
        public Type<Designate> type() {
            return TYPE;
        }
    }

    /** Occupant to server: fire button state from the Gepard PPI radar scope. */
    public record RadarFire(boolean firing) implements CustomPacketPayload {
        public static final Type<RadarFire> TYPE = new Type<>(ModernWarfare.id("flak_radar_fire"));
        static final StreamCodec<RegistryFriendlyByteBuf, RadarFire> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, RadarFire::firing, RadarFire::new);

        @Override
        public Type<RadarFire> type() {
            return TYPE;
        }
    }

    /** Occupant to server: I worked this. */
    public record Work(Control control) implements CustomPacketPayload {
        public static final Type<Work> TYPE = new Type<>(ModernWarfare.id("vehicle_work"));
        static final StreamCodec<RegistryFriendlyByteBuf, Work> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeEnum(p.control), buf -> new Work(buf.readEnum(Control.class)));

        @Override
        public Type<Work> type() {
            return TYPE;
        }
    }

    /** Player to server: the controller at {@code bay} should build between these two corners, facing this way. */
    public record MarkZone(BlockPos bay, BlockPos from, BlockPos to, int turns) implements CustomPacketPayload {
        public static final Type<MarkZone> TYPE = new Type<>(ModernWarfare.id("vehicle_mark_zone"));
        static final StreamCodec<RegistryFriendlyByteBuf, MarkZone> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, MarkZone::bay, BlockPos.STREAM_CODEC, MarkZone::from,
                BlockPos.STREAM_CODEC, MarkZone::to, ByteBufCodecs.VAR_INT, MarkZone::turns, MarkZone::new);

        @Override
        public Type<MarkZone> type() {
            return TYPE;
        }
    }

    private static void markZone(ServerPlayer player, MarkZone asked) {
        if (player.isSpectator() || !player.mayBuild() || !player.level().isLoaded(asked.bay())
                || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(asked.bay())) > MARKING_REACH * MARKING_REACH
                || !player.level().mayInteract(player, asked.from()) || !player.level().mayInteract(player, asked.to())
                || !(player.level().getBlockEntity(asked.bay()) instanceof VehicleBayBlockEntity bay)) {
            return;
        }
        BuildZone zone = BuildZone.between(asked.from().getX(), asked.from().getY(), asked.from().getZ(),
                asked.to().getX(), asked.to().getY(), asked.to().getZ());
        if (!bay.mark(zone, Math.floorMod(asked.turns(), 4))) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle_bay.out_of_reach",
                    BuildZone.LONGEST_SIDE));
            return;
        }
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle_bay.marked",
                zone.width(), zone.length()));
        if (VehicleBayMenu.isInReach(player, bay)) {
            player.openMenu(bay); // straight back to choosing what to build
        }
    }

    public static void register() {
        VehicleSeats.register();
        SeatKeeper.register();
        FirePayloads.register();
        RocketTracks.register();
        ShellPayloads.register();
        ThreatWatch.register();
        AirSensors.register();
        Parachutes.register();
        // Someone sitting inside is often what the crosshair finds first. Reach past them to the vehicle.
        UseEntityCallback.EVENT.register((player, level, hand, target, hit) ->
                target.getVehicle() instanceof VehicleEntity vehicle && !player.isPassenger()
                        ? vehicle.interact(player, hand, vehicle.position()) : InteractionResult.PASS);
        PayloadTypeRegistry.serverboundPlay().register(Drive.TYPE, Drive.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Stand.TYPE, Stand.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Standing.TYPE, Standing.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Stand.TYPE, (payload, ctx) -> stand(ctx.player(), payload));
        PayloadTypeRegistry.serverboundPlay().register(SwitchSeat.TYPE, SwitchSeat.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Work.TYPE, Work.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Designate.TYPE, Designate.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RadarFire.TYPE, RadarFire.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MarkZone.TYPE, MarkZone.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MarkZone.TYPE, (payload, ctx) -> markZone(ctx.player(), payload));
        PayloadTypeRegistry.clientboundPlay().register(Move.TYPE, Move.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Push.TYPE, Push.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Drive.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && vehicle.getId() == payload.vehicle()) {
                vehicle.driveTo(ctx.player(), payload.state());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Work.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle) {
                vehicle.work(ctx.player(), payload.control());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Designate.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && vehicle.turret() != null) {
                vehicle.turret().designate(ctx.player(), payload.targetId());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(RadarFire.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && vehicle.turret() != null) {
                vehicle.turret().radarFire(ctx.player(), payload.firing());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SwitchSeat.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle) {
                vehicle.nextSeat(ctx.player());
            }
        });
    }

    private static void write(RegistryFriendlyByteBuf buf, VehicleState s) {
        buf.writeDouble(s.position().x());
        buf.writeDouble(s.position().y());
        buf.writeDouble(s.position().z());
        for (double v : new double[] {s.rotation().x(), s.rotation().y(), s.rotation().z(), s.rotation().w(),
                s.velocity().x(), s.velocity().y(), s.velocity().z(), s.spin().x(), s.spin().y(), s.spin().z(),
                s.steer(), s.throttle()}) {
            buf.writeFloat((float) v);
        }
    }

    private static VehicleState read(RegistryFriendlyByteBuf buf) {
        Vec3 position = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Quat rotation = new Quat(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        Vec3 spin = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        return new VehicleState(position, rotation, velocity, spin, buf.readFloat(), buf.readFloat());
    }
}
