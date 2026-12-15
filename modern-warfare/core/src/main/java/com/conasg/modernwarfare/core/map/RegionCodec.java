package com.conasg.modernwarfare.core.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compact GZIP-compressed binary codec for {@code 32×32}-chunk region files and delta network batches.
 */
public final class RegionCodec {

    private static final int MAGIC = 0x4D574D50; // "MWMP"
    private static final int VERSION = 1;

    private RegionCodec() {
    }

    public record RegionKey(int rx, int rz) {
        public static RegionKey ofChunk(int cx, int cz) {
            return new RegionKey(Math.floorDiv(cx, 32), Math.floorDiv(cz, 32));
        }

        public String fileName() {
            return "r." + rx + "." + rz + ".mwmap";
        }
    }

    public static byte[] encodeTiles(Collection<ChunkTile> tiles) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(tiles.size());
            for (ChunkTile tile : tiles) {
                tile.writeTo(out);
            }
        }
        return raw.toByteArray();
    }

    public static List<ChunkTile> decodeTiles(byte[] compressed) throws IOException {
        if (compressed == null || compressed.length == 0) {
            return List.of();
        }
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(compressed)))) {
            int magic = in.readInt();
            if (magic != MAGIC) {
                throw new IOException("Invalid map region magic: " + Integer.toHexString(magic));
            }
            int ver = in.readInt();
            if (ver != VERSION) {
                throw new IOException("Unsupported map region version: " + ver);
            }
            int count = in.readInt();
            if (count < 0 || count > 4096) {
                throw new IOException("Invalid tile count: " + count);
            }
            List<ChunkTile> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                out.add(ChunkTile.readFrom(in));
            }
            return out;
        }
    }
}
