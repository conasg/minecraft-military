package com.conasg.modernwarfare.mc.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

/** Bomber CCIP targeting reticle geometry. */
public final class BombSight {

    private static final float BOX = 1.1f;
    private static final float ARM = 0.5f;
    private static final float CROSS = 0.35f;
    private static final float T = 0.05f;
    private static final float Y = 0.05f;
    private static final int LIGHT = 0xF000F0;

    private BombSight() {
    }

    public static void draw(Matrix4f pose, VertexConsumer vc, float r, float g, float b) {
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float cx = sx * BOX, cz = sz * BOX;
                bar(vc, pose, cx, cz, cx - sx * ARM, cz, r, g, b);
                bar(vc, pose, cx, cz, cx, cz - sz * ARM, r, g, b);
            }
        }
        bar(vc, pose, -CROSS, 0, CROSS, 0, r, g, b);
        bar(vc, pose, 0, -CROSS, 0, CROSS, r, g, b);
    }

    private static void bar(VertexConsumer vc, Matrix4f pose, float x0, float z0, float x1, float z1,
                            float r, float g, float b) {
        float dx = x1 - x0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0e-4f) {
            return;
        }
        float px = -dz / len * T, pz = dx / len * T;
        vc.addVertex(pose, x0 + px, Y, z0 + pz).setColor(r, g, b, 1f).setLight(LIGHT);
        vc.addVertex(pose, x0 - px, Y, z0 - pz).setColor(r, g, b, 1f).setLight(LIGHT);
        vc.addVertex(pose, x1 - px, Y, z1 - pz).setColor(r, g, b, 1f).setLight(LIGHT);
        vc.addVertex(pose, x1 + px, Y, z1 + pz).setColor(r, g, b, 1f).setLight(LIGHT);
    }
}
