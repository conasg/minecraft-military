package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.io.ByteArrayOutputStream;

/**
 * Server -> Client: live RLE-compressed 3D voxel density volume ({@value #VOL_X}×{@value #VOL_Y}×{@value #VOL_Z})
 * for active gas and tactical smoke plumes so client raymarching matches indoor doorways, rooms,
 * and closed airtight walls 1:1 with server physics.
 */
public record GasVolumePayload(
        int plumeId,
        boolean remove,
        int minX,
        int minY,
        int minZ,
        int sizeX,
        int sizeY,
        int sizeZ,
        int colorRgb,
        float fade,
        byte[] rleVoxels) implements CustomPacketPayload {

    /** Blocks. A smoke screen has to show from as far as the land behind it. */
    public static final double SEEN_FROM = 420;
    public static final int VOL_X = 24;
    public static final int VOL_Y = 12;
    public static final int VOL_Z = 24;
    public static final int VOL_TOTAL = VOL_X * VOL_Y * VOL_Z; // 6,912 bytes raw

    /** Added to {@code fade} for a volume that is on fire: it glows instead of being lit by the sky. */
    public static final float BURNING = 1.0f;

    public static final Type<GasVolumePayload> TYPE = new Type<>(Overpressure.id("gas_volume"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GasVolumePayload> CODEC =
            StreamCodec.of(GasVolumePayload::encode, GasVolumePayload::decode);

    public static GasVolumePayload removal(int plumeId) {
        return new GasVolumePayload(plumeId, true, 0, 0, 0, 1, 1, 1, 0, 0.0f, new byte[0]);
    }

    public static byte[] rleEncode(byte[] raw) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(1024, raw.length));
        int i = 0;
        while (i < raw.length) {
            byte val = raw[i];
            int run = 1;
            while (i + run < raw.length && run < 255 && raw[i + run] == val) {
                run++;
            }
            out.write(run);
            out.write(val & 0xFF);
            i += run;
        }
        return out.toByteArray();
    }

    public static byte[] rleDecode(byte[] rle, int expectedLen) {
        byte[] out = new byte[expectedLen];
        int dst = 0;
        for (int i = 0; i + 1 < rle.length && dst < expectedLen; i += 2) {
            int run = rle[i] & 0xFF;
            byte val = rle[i + 1];
            int end = Math.min(expectedLen, dst + run);
            for (int k = dst; k < end; k++) {
                out[k] = val;
            }
            dst = end;
        }
        return out;
    }

    private static void encode(RegistryFriendlyByteBuf buf, GasVolumePayload p) {
        buf.writeVarInt(p.plumeId);
        buf.writeBoolean(p.remove);
        if (!p.remove) {
            buf.writeVarInt(p.minX);
            buf.writeVarInt(p.minY);
            buf.writeVarInt(p.minZ);
            buf.writeVarInt(p.sizeX);
            buf.writeVarInt(p.sizeY);
            buf.writeVarInt(p.sizeZ);
            buf.writeInt(p.colorRgb);
            buf.writeFloat(p.fade);
            buf.writeByteArray(p.rleVoxels);
        }
    }

    private static GasVolumePayload decode(RegistryFriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean rem = buf.readBoolean();
        if (rem) {
            return removal(id);
        }
        return new GasVolumePayload(
                id, false,
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readInt(),
                buf.readFloat(),
                buf.readByteArray(VOL_TOTAL * 2)
        );
    }

    @Override
    public Type<GasVolumePayload> type() {
        return TYPE;
    }
}
