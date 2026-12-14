package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Vec3d;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable wire/disk snapshot of a {@link CableState}, shared by {@code SavedData} persistence
 * and client synchronization packets.
 */
public record CableSnapshot(
        UUID id,
        CableType type,
        CableEndpoint start,
        CableEndpoint end,
        double nominalRestLength,
        double restLength,
        List<Vec3d> nodes,
        boolean sleeping
) {

    private static final Codec<Vec3d> VEC3D_CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.DOUBLE.fieldOf("x").forGetter(Vec3d::x),
                    Codec.DOUBLE.fieldOf("y").forGetter(Vec3d::y),
                    Codec.DOUBLE.fieldOf("z").forGetter(Vec3d::z)
            ).apply(instance, Vec3d::new));

    private static final Codec<BlockCoord> BLOCK_COORD_CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.INT.fieldOf("x").forGetter(BlockCoord::x),
                    Codec.INT.fieldOf("y").forGetter(BlockCoord::y),
                    Codec.INT.fieldOf("z").forGetter(BlockCoord::z)
            ).apply(instance, BlockCoord::new));

    private static final Codec<CableEndpoint> ENDPOINT_CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.BOOL.fieldOf("pinned").forGetter(CableEndpoint::pinned),
                    BLOCK_COORD_CODEC.optionalFieldOf("block").forGetter(e -> Optional.ofNullable(e.anchorBlock())),
                    VEC3D_CODEC.optionalFieldOf("point").forGetter(e -> Optional.ofNullable(e.pinPoint())),
                    VEC3D_CODEC.optionalFieldOf("normal").forGetter(e -> Optional.ofNullable(e.pinNormal()))
            ).apply(instance, (pinned, block, point, normal) ->
                    pinned && block.isPresent() && point.isPresent()
                            ? CableEndpoint.pinned(block.get(), point.get(), normal.orElse(Vec3d.UP))
                            : CableEndpoint.free()));

    public static final Codec<CableSnapshot> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    UUIDUtil.CODEC.fieldOf("id").forGetter(CableSnapshot::id),
                    Codec.STRING.xmap(CableType::byId, CableType::id).fieldOf("type").forGetter(CableSnapshot::type),
                    ENDPOINT_CODEC.fieldOf("start").forGetter(CableSnapshot::start),
                    ENDPOINT_CODEC.fieldOf("end").forGetter(CableSnapshot::end),
                    Codec.DOUBLE.optionalFieldOf("nominal_rest_length").forGetter(s -> Optional.of(s.nominalRestLength())),
                    Codec.DOUBLE.fieldOf("rest_length").forGetter(CableSnapshot::restLength),
                    VEC3D_CODEC.listOf().fieldOf("nodes").forGetter(CableSnapshot::nodes),
                    Codec.BOOL.optionalFieldOf("sleeping", true).forGetter(CableSnapshot::sleeping)
            ).apply(instance, (id, type, start, end, nom, rest, nodes, sleeping) ->
                    new CableSnapshot(id, type, start, end, nom.orElse(rest), rest, nodes, sleeping)));

    public static final StreamCodec<ByteBuf, CableSnapshot> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CableSnapshot decode(ByteBuf buf) {
            UUID id = UUIDUtil.STREAM_CODEC.decode(buf);
            CableType type = CableType.byId(ByteBufCodecs.STRING_UTF8.decode(buf));
            CableEndpoint start = decodeEndpoint(buf);
            CableEndpoint end = decodeEndpoint(buf);
            double nominalRest = buf.readDouble();
            double restLength = buf.readDouble();
            boolean sleeping = buf.readBoolean();
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<Vec3d> nodes = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                nodes.add(new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            }
            return new CableSnapshot(id, type, start, end, nominalRest, restLength, nodes, sleeping);
        }

        @Override
        public void encode(ByteBuf buf, CableSnapshot snap) {
            UUIDUtil.STREAM_CODEC.encode(buf, snap.id());
            ByteBufCodecs.STRING_UTF8.encode(buf, snap.type().id());
            encodeEndpoint(buf, snap.start());
            encodeEndpoint(buf, snap.end());
            buf.writeDouble(snap.nominalRestLength());
            buf.writeDouble(snap.restLength());
            buf.writeBoolean(snap.sleeping());
            ByteBufCodecs.VAR_INT.encode(buf, snap.nodes().size());
            for (Vec3d p : snap.nodes()) {
                buf.writeDouble(p.x());
                buf.writeDouble(p.y());
                buf.writeDouble(p.z());
            }
        }
    };

    private static CableEndpoint decodeEndpoint(ByteBuf buf) {
        boolean pinned = buf.readBoolean();
        if (!pinned) {
            return CableEndpoint.free();
        }
        int bx = buf.readInt();
        int by = buf.readInt();
        int bz = buf.readInt();
        Vec3d pt = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3d n = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return CableEndpoint.pinned(new BlockCoord(bx, by, bz), pt, n);
    }

    private static void encodeEndpoint(ByteBuf buf, CableEndpoint ep) {
        buf.writeBoolean(ep.pinned());
        if (ep.pinned() && ep.anchorBlock() != null && ep.pinPoint() != null) {
            buf.writeInt(ep.anchorBlock().x());
            buf.writeInt(ep.anchorBlock().y());
            buf.writeInt(ep.anchorBlock().z());
            buf.writeDouble(ep.pinPoint().x());
            buf.writeDouble(ep.pinPoint().y());
            buf.writeDouble(ep.pinPoint().z());
            Vec3d n = ep.pinNormal() != null ? ep.pinNormal() : Vec3d.UP;
            buf.writeDouble(n.x());
            buf.writeDouble(n.y());
            buf.writeDouble(n.z());
        }
    }

    public static CableSnapshot fromState(CableState state) {
        return new CableSnapshot(
                state.id(),
                state.type(),
                state.start(),
                state.end(),
                state.nominalRestLength(),
                state.restLength(),
                List.of(state.nodes()),
                state.isSleeping()
        );
    }

    public CableState toState() {
        return new CableState(
                id,
                type,
                start,
                end,
                nominalRestLength,
                restLength,
                nodes.toArray(Vec3d[]::new),
                sleeping
        );
    }
}
