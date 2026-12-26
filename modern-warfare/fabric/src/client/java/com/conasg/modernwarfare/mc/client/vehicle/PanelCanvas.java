package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.MapView;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;

import java.util.ArrayList;
import java.util.List;

/** Things that shine on a control panel: flat shapes and words, in blocks from its middle, with y upwards. */
final class PanelCanvas {

    /** For plain coloured shapes that shine whatever the light. The game itself has no white picture to use. */
    static final RenderType SHINING = RenderTypes.eyes(ModernWarfare.id("textures/entity/white.png"));
    /** Just clear of the paint behind it. */
    private static final float ABOVE = 0.003f;

    private static final float STEP = 0.0015f;

    private record Shape(float[] x, float[] y, float z, int colour) {
    }

    private record Words(String text, double x, double y, double tall, double widest, int align, float z, int colour) {
    }

    private float above = ABOVE;
    private final List<Shape> shapes = new ArrayList<>();
    private final List<Words> words = new ArrayList<>();

    /** Whatever is drawn from now on lies over what is there already. */
    void over() {
        above += STEP;
    }

    /** An upright oblong, from its lower left corner. */
    void rect(double x, double y, double width, double height, int colour) {
        shapes.add(new Shape(new float[] {(float) x, (float) (x + width), (float) (x + width), (float) x},
                new float[] {(float) y, (float) y, (float) (y + height), (float) (y + height)}, above, colour));
    }

    /** Anything without dents, given by its corners around a point. */
    void shape(double x, double y, List<MapView.Spot> corners, int colour) {
        for (int i = 1; i + 1 < corners.size(); i += 2) {
            // Four corners at a time from the first. A shape with an odd number ends in one that has two of them in one place
            MapView.Spot[] four = {corners.getFirst(), corners.get(i), corners.get(i + 1), corners.get(Math.min(i + 2, corners.size() - 1))};
            float[] xs = new float[4];
            float[] ys = new float[4];
            for (int k = 0; k < 4; k++) {
                xs[k] = (float) (x + four[k].right());
                ys[k] = (float) (y + four[k].up());
            }
            shapes.add(new Shape(xs, ys, above, colour));
        }
    }

    /** The edge of one. */
    void frame(double x, double y, double width, double height, double thick, int colour) {
        rect(x, y, width, thick, colour);
        rect(x, y + height - thick, width, thick, colour);
        rect(x, y + thick, thick, height - 2 * thick, colour);
        rect(x + width - thick, y + thick, thick, height - 2 * thick, colour);
    }

    /** A thick line. */
    void line(double x0, double y0, double x1, double y1, double thick, int colour) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length < 1e-6) {
            return;
        }
        double ax = -(y1 - y0) / length * thick / 2;
        double ay = (x1 - x0) / length * thick / 2;
        shapes.add(new Shape(new float[] {(float) (x0 - ax), (float) (x1 - ax), (float) (x1 + ax), (float) (x0 + ax)},
                new float[] {(float) (y0 - ay), (float) (y1 - ay), (float) (y1 + ay), (float) (y0 + ay)}, above, colour));
    }

    /** How much of something there is, from 0 to 1. */
    void bar(double x, double y, double width, double height, double share, int colour) {
        frame(x, y, width, height, 0.0015, colour);
        rect(x + 0.003, y + 0.003, Math.max(0, (width - 0.006) * Math.clamp(share, 0.0, 1.0)), height - 0.006, colour);
    }

    /**
     * Words beside a point.
     *
     * @param y      their middle
     * @param widest they shrink rather than be longer than this
     * @param align  -1 to begin there, 0 to be centred, 1 to end there
     */
    void text(String text, double x, double y, double tall, double widest, int align, int colour) {
        words.add(new Words(text, x, y, tall, widest, align, above, colour));
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector) {
        if (!shapes.isEmpty()) {
            collector.submitCustomGeometry(poseStack, SHINING, (pose, vc) -> {
                for (Shape s : shapes) {
                    for (int i = 0; i < 4; i++) {
                        vc.addVertex(pose, s.x[i], s.y[i], s.z).setColor(s.colour).setUv(0.5f, 0.5f)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
                    }
                }
            });
        }
        Font font = Minecraft.getInstance().font;
        for (Words w : words) {
            int wide = Math.max(1, font.width(w.text));
            float scale = (float) Math.min(w.tall / 7, w.widest / wide); // capitals are seven pixels high
            poseStack.pushPose();
            poseStack.translate(w.x - (w.align + 1) / 2.0 * wide * scale, w.y + 3.5 * scale, w.z);
            poseStack.scale(scale, -scale, scale);
            collector.submitText(poseStack, 0, 0, Component.literal(w.text).getVisualOrderText(), false,
                    Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, w.colour, 0, 0);
            poseStack.popPose();
        }
    }
}
