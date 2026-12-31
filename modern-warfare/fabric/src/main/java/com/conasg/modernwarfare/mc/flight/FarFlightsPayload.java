package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.sensing.FarShape;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** What a player may see in the air beyond the things their game has. See {@link FarFlights}. */
public record FarFlightsPayload(List<Far> all) implements CustomPacketPayload {

    /** More than anybody could tell apart. */
    static final int MOST = 200;

    /**
     * @param id       of the entity, so that the game can tell when it has the real one
     * @param paint    of an aircraft
     * @param velocity in blocks a second
     * @param turn     from the model's own space to the world
     * @param burning  whether there is a flame behind it
     * @param lit      whether an aircraft's lamps are on
     * @param falling  whether it is burning on its way down
     */
    public record Far(int id, FarShape shape, VehiclePaint paint, boolean burning, boolean lit, boolean falling, Vec3 at, Vec3 velocity, Quaternionf turn) {
    }

    private static final FarShape[] SHAPES = FarShape.values();
    private static final int BURNS = 0x80;
    private static final int LIT = 0x40;
    private static final int FALLS = 0x20;
    private static final int KIND = 0x1F;

    public static final Type<FarFlightsPayload> TYPE = new Type<>(ModernWarfare.id("far_flights"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FarFlightsPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.all.size());
                for (Far one : payload.all) {
                    buf.writeVarInt(one.id);
                    buf.writeByte(one.shape.ordinal() | (one.burning ? BURNS : 0) | (one.lit ? LIT : 0) | (one.falling ? FALLS : 0));
                    buf.writeByte(one.paint.ordinal());
                    // Half a block is far less than a dot from out there, but it must not tremble
                    buf.writeFloat((float) one.at.x);
                    buf.writeFloat((float) one.at.y);
                    buf.writeFloat((float) one.at.z);
                    buf.writeFloat((float) one.velocity.x);
                    buf.writeFloat((float) one.velocity.y);
                    buf.writeFloat((float) one.velocity.z);
                    buf.writeByte(packed(one.turn.x));
                    buf.writeByte(packed(one.turn.y));
                    buf.writeByte(packed(one.turn.z));
                    buf.writeByte(packed(one.turn.w));
                }
            },
            buf -> {
                int count = Math.min(MOST, buf.readVarInt());
                List<Far> all = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int id = buf.readVarInt();
                    int kind = buf.readUnsignedByte();
                    VehiclePaint paint = VehiclePaint.of(buf.readUnsignedByte());
                    Vec3 at = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                    Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                    Quaternionf turn = new Quaternionf(buf.readByte() / 127f, buf.readByte() / 127f, buf.readByte() / 127f, buf.readByte() / 127f).normalize();
                    all.add(new Far(id, SHAPES[Math.min(SHAPES.length - 1, kind & KIND)], paint, (kind & BURNS) != 0, (kind & LIT) != 0, (kind & FALLS) != 0, at, velocity, turn));
                }
                return new FarFlightsPayload(all);
            });

    private static int packed(float part) {
        return Math.round(Math.clamp(part, -1f, 1f) * 127);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
