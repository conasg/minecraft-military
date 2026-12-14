package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.Vec3d;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.UUID;

/**
 * Stored on a cable spool item while the player is routing from an anchored block face or
 * holding the loose end of a severed cable ({@code sourceCableId} present) to splice or re-anchor.
 */
public record CableAnchorData(
        BlockPos blockPos,
        double px, double py, double pz,
        double nx, double ny, double nz,
        Optional<UUID> sourceCableId
) {

    public CableAnchorData(BlockPos blockPos, double px, double py, double pz, double nx, double ny, double nz) {
        this(blockPos, px, py, pz, nx, ny, nz, Optional.empty());
    }

    public static final Codec<CableAnchorData> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    BlockPos.CODEC.fieldOf("block").forGetter(CableAnchorData::blockPos),
                    Codec.DOUBLE.fieldOf("px").forGetter(CableAnchorData::px),
                    Codec.DOUBLE.fieldOf("py").forGetter(CableAnchorData::py),
                    Codec.DOUBLE.fieldOf("pz").forGetter(CableAnchorData::pz),
                    Codec.DOUBLE.fieldOf("nx").forGetter(CableAnchorData::nx),
                    Codec.DOUBLE.fieldOf("ny").forGetter(CableAnchorData::ny),
                    Codec.DOUBLE.fieldOf("nz").forGetter(CableAnchorData::nz),
                    UUIDUtil.CODEC.optionalFieldOf("source_cable").forGetter(CableAnchorData::sourceCableId)
            ).apply(instance, CableAnchorData::new));

    public static final StreamCodec<ByteBuf, CableAnchorData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CableAnchorData decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            double px = ByteBufCodecs.DOUBLE.decode(buf);
            double py = ByteBufCodecs.DOUBLE.decode(buf);
            double pz = ByteBufCodecs.DOUBLE.decode(buf);
            double nx = ByteBufCodecs.DOUBLE.decode(buf);
            double ny = ByteBufCodecs.DOUBLE.decode(buf);
            double nz = ByteBufCodecs.DOUBLE.decode(buf);
            boolean hasSource = buf.readBoolean();
            Optional<UUID> src = hasSource ? Optional.of(UUIDUtil.STREAM_CODEC.decode(buf)) : Optional.empty();
            return new CableAnchorData(pos, px, py, pz, nx, ny, nz, src);
        }

        @Override
        public void encode(ByteBuf buf, CableAnchorData data) {
            BlockPos.STREAM_CODEC.encode(buf, data.blockPos());
            ByteBufCodecs.DOUBLE.encode(buf, data.px());
            ByteBufCodecs.DOUBLE.encode(buf, data.py());
            ByteBufCodecs.DOUBLE.encode(buf, data.pz());
            ByteBufCodecs.DOUBLE.encode(buf, data.nx());
            ByteBufCodecs.DOUBLE.encode(buf, data.ny());
            ByteBufCodecs.DOUBLE.encode(buf, data.nz());
            buf.writeBoolean(data.sourceCableId().isPresent());
            data.sourceCableId().ifPresent(id -> UUIDUtil.STREAM_CODEC.encode(buf, id));
        }
    };

    public CableEndpoint toEndpoint() {
        return CableEndpoint.pinned(
                new BlockCoord(blockPos.getX(), blockPos.getY(), blockPos.getZ()),
                new Vec3d(px, py, pz),
                new Vec3d(nx, ny, nz)
        );
    }

    public Vec3d pinPoint() {
        return new Vec3d(px, py, pz);
    }

    public static CableAnchorData fromEndpoint(CableEndpoint ep, Optional<UUID> sourceCableId) {
        BlockCoord bc = ep.anchorBlock();
        Vec3d pt = ep.pinPoint();
        Vec3d n = ep.pinNormal() != null ? ep.pinNormal() : Vec3d.UP;
        return new CableAnchorData(
                new BlockPos(bc.x(), bc.y(), bc.z()),
                pt.x(), pt.y(), pt.z(),
                n.x(), n.y(), n.z(),
                sourceCableId
        );
    }
}
