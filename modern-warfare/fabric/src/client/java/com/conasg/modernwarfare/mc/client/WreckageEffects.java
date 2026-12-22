package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.network.InterceptDebrisPayload;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** What is left of a missile shot down in the air: a dirty smoke burst and burning pieces raining down. */
final class WreckageEffects {

    @FunctionalInterface
    interface GlowSink {
        void add(Vec3 pos, float size, float alpha);
    }

    private static final double GRAVITY = 18.0;
    private static final double AIR_DRAG = 0.35;
    private static final double SMOKE_SPACING = 0.8;

    private static final class Piece {
        Vec3 pos;
        Vec3 velocity;
        float size;
        float burn;
        double unspent;
        int puffs;
    }

    private static final List<Piece> PIECES = new ArrayList<>();

    private WreckageEffects() {
    }

    static void clear() {
        PIECES.clear();
    }

    static void burst(InterceptDebrisPayload hit) {
        float size = hit.size();
        for (int i = 0; i < Math.round(34 * size) + 8; i++) {
            float shade = 0.16f + SmokePuffs.RNG.nextFloat() * 0.20f;
            SmokePuffs.add(hit.pos().add(SmokePuffs.jitter(0.4 * size)),
                    SmokePuffs.jitter(5.0 + 4.0 * size).add(hit.velocity().scale(0.10)), 1.7f, 0.5f * size + 0.2f,
                    (1.7f + SmokePuffs.RNG.nextFloat() * 1.4f) * (0.6f + 0.6f * size),
                    6.0f + SmokePuffs.RNG.nextFloat() * 6.0f, SmokePuffs.Look.grey(shade, 0.66f).hot(0.9f), 0f, 0);
        }
        for (int i = 0; i < Math.round(9 * size) + 4; i++) {
            Piece piece = new Piece();
            piece.pos = hit.pos();
            piece.velocity = hit.velocity().scale(0.35 + 0.45 * SmokePuffs.RNG.nextDouble())
                    .add(SmokePuffs.jitter(8.0));
            piece.size = (0.4f + 0.6f * SmokePuffs.RNG.nextFloat()) * (0.6f + 0.4f * size);
            piece.burn = 1.5f + SmokePuffs.RNG.nextFloat() * 4.0f;
            PIECES.add(piece);
        }
    }

    static void update(ClientLevel level, double dt, GlowSink glows) {
        for (Iterator<Piece> it = PIECES.iterator(); it.hasNext(); ) {
            Piece piece = it.next();
            Vec3 from = piece.pos;
            piece.velocity = piece.velocity.scale(Math.exp(-AIR_DRAG * dt)).add(0.0, -GRAVITY * dt, 0.0);
            piece.pos = from.add(piece.velocity.scale(dt));
            piece.burn -= (float) dt;
            smoke(piece, from);
            if (piece.burn > 0f) {
                float flicker = 0.75f + 0.5f * SmokePuffs.RNG.nextFloat();
                glows.add(piece.pos, 0.34f * piece.size * flicker, Mth.clamp(piece.burn, 0f, 1f) * 0.9f);
                glows.add(piece.pos, 0.85f * piece.size * flicker, Mth.clamp(piece.burn, 0f, 1f) * 0.35f);
            }
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(piece.pos.x), Mth.floor(piece.pos.z));
            if (piece.pos.y <= ground) {
                for (int i = 0; i < 4; i++) {
                    SmokePuffs.add(new Vec3(piece.pos.x, ground + 0.2, piece.pos.z),
                            SmokePuffs.jitter(1.6).add(0, 1.5, 0), 2.0f, 0.2f, 0.9f * piece.size + 0.3f,
                            1.8f, SmokePuffs.Look.grey(0.45f, 0.45f), 0f, 0);
                }
                it.remove();
            }
        }
    }

    private static void smoke(Piece piece, Vec3 from) {
        Vec3 step = piece.pos.subtract(from);
        double length = step.length();
        double at = SMOKE_SPACING - piece.unspent;
        while (at <= length) {
            float shade = piece.burn > 0f ? 0.20f : 0.42f;
            SmokePuffs.add(from.add(step.scale(at / length)), SmokePuffs.jitter(0.4), 1.5f, 0.14f * piece.size,
                    0.95f * piece.size, 1.8f + SmokePuffs.RNG.nextFloat() * 1.6f,
                    SmokePuffs.Look.grey(shade, piece.burn > 0f ? 0.55f : 0.28f), 0f, ++piece.puffs);
            at += SMOKE_SPACING;
        }
        piece.unspent = length - (at - SMOKE_SPACING);
    }
}
