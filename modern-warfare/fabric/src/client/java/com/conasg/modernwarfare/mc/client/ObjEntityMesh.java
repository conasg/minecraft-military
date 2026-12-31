package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Reusable Wavefront {@code .obj} mesh loader and {@link VertexConsumer} renderer for Blender-authored
 * entity models (e.g. airframes and spinning propellers). Supports quads, triangles (emitted as
 * degenerate quads for Minecraft's {@code QUADS} entity pipeline), per-vertex normals, and automatic
 * OBJ-to-PNG V-coordinate flipping.
 */
public final class ObjEntityMesh {

    private static final Logger LOGGER = LoggerFactory.getLogger(ObjEntityMesh.class);
    public static final ObjEntityMesh EMPTY = new ObjEntityMesh(new float[0]);

    /**
     * Numbers kept for each face: four corners of place, texture and normal, then the plane it lies in, its middle, how
     * far it reaches from there, and the side of a square as large as it is.
     */
    private static final int CORNER = 8;
    private static final int PLANE = 4 * CORNER;
    private static final int MIDDLE = PLANE + 4;
    private static final int REACH = MIDDLE + 3;
    private static final int SIZE = REACH + 1;
    private static final int STRIDE = SIZE + 1;
    /**
     * How far behind a face the eye may be, in blocks, before the face is left out. The picture sways as the player
     * walks, so the eye is not exactly where the pose says.
     */
    private static final float SWAY = 0.2f;
    /** A bend in a quad larger than this, in blocks, means it has no single plane. */
    private static final float BENT = 0.002f;
    /** Faces no larger than a square with this side, in blocks, do not show in a shadow. */
    private static final float NO_SHADOW = 0.045f;

    /** Set while the game draws an entity in a menu, where there is no camera and every face counts. */
    private static boolean inMenu;
    private static final int[] TRIANGLES = {0, 1, 2, 0, 2, 3};

    /** The largest faces first. */
    private final float[] faces;
    private final float middleX;
    private final float middleY;
    private final float middleZ;
    private final float reach;

    private ObjEntityMesh(float[] faces) {
        this.faces = faces;
        float[] low = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] high = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (int f = 0; f < faces.length; f += STRIDE) {
            for (int c = f; c < f + PLANE; c += CORNER) {
                for (int axis = 0; axis < 3; axis++) {
                    low[axis] = Math.min(low[axis], faces[c + axis]);
                    high[axis] = Math.max(high[axis], faces[c + axis]);
                }
            }
        }
        middleX = (low[0] + high[0]) / 2;
        middleY = (low[1] + high[1]) / 2;
        middleZ = (low[2] + high[2]) / 2;
        reach = faces.length == 0 ? 0 : (float) Math.hypot(Math.hypot(high[0] - low[0], high[1] - low[1]), high[2] - low[2]) / 2;
    }

    public static ObjEntityMesh load(ResourceManager resourceManager, Identifier location) {
        Optional<Resource> resource = resourceManager.getResource(location);
        if (resource.isEmpty()) {
            LOGGER.error("Missing entity OBJ mesh resource: {}", location);
            return EMPTY;
        }
        try (BufferedReader reader = resource.get().openAsReader()) {
            return parse(reader);
        } catch (IOException e) {
            LOGGER.error("Failed to load entity OBJ mesh {}", location, e);
            return EMPTY;
        }
    }

    /**
     * Queues this mesh at the current pose with no overlay or tint. In the world it leaves out whatever the camera there
     * cannot see.
     */
    public void submit(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int packedLight) {
        submitLarge(poseStack, collector, renderType, packedLight, 0);
    }

    /** Queues every face, for something in a hand, where the pose does not say where the camera is. */
    public void submitWhole(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int packedLight) {
        if (!isEmpty()) {
            collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> renderAll(pose, vc, packedLight));
        }
    }

    /** Queues every face with its paint coloured, as {@code 0xAARRGGBB}. For small things only. */
    public void submitTinted(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int packedLight, int colour) {
        if (!isEmpty()) {
            collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> renderAll(pose, vc, packedLight, colour));
        }
    }

    /** Queues only the faces larger than a square with this side. */
    public void submitLarge(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int packedLight, float side) {
        if (!isEmpty()) {
            boolean oneSided = renderType.pipeline().isCull();
            if (inMenu) {
                collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> renderAll(pose, vc, packedLight));
            } else {
                collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> render(pose, vc, packedLight, oneSided, side));
            }
        }
    }

    /** Queues only the faces that begin below {@code height}, for something being built from the ground up. */
    public void submitBelow(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int packedLight,
                            float height) {
        float[] built = new float[faces.length];
        int length = 0;
        for (int f = 0; f < faces.length; f += STRIDE) {
            if (Math.min(Math.min(faces[f + 1], faces[f + CORNER + 1]),
                    Math.min(faces[f + 2 * CORNER + 1], faces[f + 3 * CORNER + 1])) < height) {
                System.arraycopy(faces, f, built, length, STRIDE);
                length += STRIDE;
            }
        }
        new ObjEntityMesh(Arrays.copyOf(built, length)).submit(poseStack, collector, renderType, packedLight);
    }

    /** What {@link #forEachCorner} hands over. */
    public interface Corner {
        /** @param u where in the texture the middle of its face is, as v */
        void take(float x, float y, float z, float normalX, float normalY, float normalZ, float u, float v);
    }

    /** Goes through all faces as triangles, for something that keeps them on the graphics card. */
    public void forEachCorner(Corner corner) {
        for (int f = 0; f < faces.length; f += STRIDE) {
            float u = 0;
            float v = 0;
            for (int c = f; c < f + PLANE; c += CORNER) {
                u += faces[c + 3] / 4;
                v += faces[c + 4] / 4;
            }
            for (int which : TRIANGLES) {
                int c = f + which * CORNER;
                corner.take(faces[c], faces[c + 1], faces[c + 2], faces[c + 5], faces[c + 6], faces[c + 7], u, v);
            }
        }
    }

    public boolean isEmpty() {
        return faces.length == 0;
    }

    /**
     * Emits what the camera can see into {@code vc}: not the faces that look away from it, lie behind it or are smaller
     * than a dot on the screen. The sun sees other faces than the player does, so a shadow gets both sides.
     *
     * @param pose     with the camera at its origin
     * @param oneSided whether the back of a face is never drawn
     * @param least    leaves out faces smaller than a square with this side
     */
    public void render(PoseStack.Pose pose, VertexConsumer vc, int light, boolean oneSided, float least) {
        Matrix4f at = pose.pose();
        Vector3f eye = at.invertAffine(new Matrix4f()).transformPosition(new Vector3f());
        float nearest = Math.max(0, eye.distance(middleX, middleY, middleZ) - reach);
        boolean shadow = IrisRenderGuard.isShadowPass();
        boolean facing = oneSided && !shadow && at.determinant() > 0;
        float smallest = Math.max(least, nearest * dot());
        if (shadow) {
            smallest = Math.max(smallest, NO_SHADOW);
        }

        // How far ahead of the camera something is: aheadX * x + aheadY * y + aheadZ * z + ahead
        Vector3fc forward = Minecraft.getInstance().gameRenderer.mainCamera().forwardVector();
        float aheadX = forward.x() * at.m00() + forward.y() * at.m01() + forward.z() * at.m02();
        float aheadY = forward.x() * at.m10() + forward.y() * at.m11() + forward.z() * at.m12();
        float aheadZ = forward.x() * at.m20() + forward.y() * at.m21() + forward.z() * at.m22();
        float ahead = forward.x() * at.m30() + forward.y() * at.m31() + forward.z() * at.m32();

        Vector3f place = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int f = 0; f < faces.length; f += STRIDE) {
            if (faces[f + SIZE] < smallest) {
                return;
            }
            if (facing && faces[f + PLANE] * eye.x + faces[f + PLANE + 1] * eye.y + faces[f + PLANE + 2] * eye.z
                    + SWAY < faces[f + PLANE + 3]) {
                continue;
            }
            if (!shadow && aheadX * faces[f + MIDDLE] + aheadY * faces[f + MIDDLE + 1] + aheadZ * faces[f + MIDDLE + 2]
                    + ahead < -faces[f + REACH] - SWAY) {
                continue;
            }
            for (int c = f; c < f + PLANE; c += CORNER) {
                if (c == f || faces[c + 5] != faces[c - 3] || faces[c + 6] != faces[c - 2] || faces[c + 7] != faces[c - 1]) {
                    pose.transformNormal(faces[c + 5], faces[c + 6], faces[c + 7], normal);
                }
                at.transformPosition(faces[c], faces[c + 1], faces[c + 2], place);
                vc.addVertex(place.x, place.y, place.z, 0xFFFFFFFF, faces[c + 3], faces[c + 4], OverlayTexture.NO_OVERLAY,
                        light, normal.x, normal.y, normal.z);
            }
        }
    }

    /** Emits every face. */
    private void renderAll(PoseStack.Pose pose, VertexConsumer vc, int light) {
        renderAll(pose, vc, light, 0xFFFFFFFF);
    }

    private void renderAll(PoseStack.Pose pose, VertexConsumer vc, int light, int colour) {
        for (int f = 0; f < faces.length; f += STRIDE) {
            emit(f, pose, vc, light, colour);
        }
    }

    private void emit(int f, PoseStack.Pose pose, VertexConsumer vc, int light, int colour) {
        Vector3f place = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int c = f; c < f + PLANE; c += CORNER) {
            pose.transformNormal(faces[c + 5], faces[c + 6], faces[c + 7], normal);
            pose.pose().transformPosition(faces[c], faces[c + 1], faces[c + 2], place);
            vc.addVertex(place.x, place.y, place.z, colour, faces[c + 3], faces[c + 4], OverlayTexture.NO_OVERLAY,
                    light, normal.x, normal.y, normal.z);
        }
    }

    /** Whether what is queued from now on is for a menu. */
    public static void setInMenu(boolean value) {
        inMenu = value;
    }

    /** The height of one dot on the screen, seen from one block away. Smaller when a sight magnifies. */
    public static float dot() {
        Minecraft mc = Minecraft.getInstance();
        return 2 * (float) Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2) / Math.max(1, mc.getWindow().getHeight());
    }

    /** One face, laid out as {@link #faces} needs it. Three corners make a quad whose last two are the same. */
    private static float[] face(List<Float> places, List<Float> uvs, List<Float> normals, int[] p, int[] t, int[] n, int... corners) {
        float[] out = new float[STRIDE];
        for (int i = 0; i < 4; i++) {
            int from = corners[Math.min(i, corners.length - 1)];
            int c = i * CORNER;
            for (int axis = 0; axis < 3; axis++) {
                out[c + axis] = places.get(p[from] * 3 + axis);
                out[c + 5 + axis] = n[from] >= 0 ? normals.get(n[from] * 3 + axis) : axis == 1 ? 1 : 0;
                out[MIDDLE + axis] += out[c + axis] / 4;
            }
            if (t[from] >= 0) {
                out[c + 3] = uvs.get(t[from] * 2);
                // An OBJ counts from the bottom of the picture, a PNG from the top
                out[c + 4] = 1.0f - uvs.get(t[from] * 2 + 1);
            }
        }
        Vector3f middle = new Vector3f(out[MIDDLE], out[MIDDLE + 1], out[MIDDLE + 2]);
        Vector3f across = new Vector3f(out[2 * CORNER], out[2 * CORNER + 1], out[2 * CORNER + 2]).sub(out[0], out[1], out[2]);
        Vector3f over = new Vector3f(out[3 * CORNER], out[3 * CORNER + 1], out[3 * CORNER + 2])
                .sub(out[CORNER], out[CORNER + 1], out[CORNER + 2]);
        Vector3f way = across.cross(over);
        out[SIZE] = (float) Math.sqrt(way.length() / 2);
        boolean flat = way.lengthSquared() > 1e-14f;
        if (flat) {
            way.normalize();
        }
        for (int c = 0; c < PLANE; c += CORNER) {
            Vector3f arm = new Vector3f(out[c], out[c + 1], out[c + 2]).sub(middle);
            out[REACH] = Math.max(out[REACH], arm.length());
            flat &= Math.abs(arm.dot(way)) < BENT;
        }
        if (flat) {
            out[PLANE] = way.x;
            out[PLANE + 1] = way.y;
            out[PLANE + 2] = way.z;
            out[PLANE + 3] = way.dot(middle);
        }
        // Otherwise the plane stays all zeros, which every eye is in front of
        return out;
    }

    public static ObjEntityMesh parse(BufferedReader reader) throws IOException {
        List<Float> posList = new ArrayList<>();
        List<Float> uvList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<float[]> faces = new ArrayList<>();

        String line;
        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("v ")) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 4) {
                    posList.add(Float.parseFloat(parts[1]));
                    posList.add(Float.parseFloat(parts[2]));
                    posList.add(Float.parseFloat(parts[3]));
                }
            } else if (line.startsWith("vt ")) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 3) {
                    uvList.add(Float.parseFloat(parts[1]));
                    uvList.add(Float.parseFloat(parts[2]));
                }
            } else if (line.startsWith("vn ")) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 4) {
                    normList.add(Float.parseFloat(parts[1]));
                    normList.add(Float.parseFloat(parts[2]));
                    normList.add(Float.parseFloat(parts[3]));
                }
            } else if (line.startsWith("f ")) {
                String[] parts = line.split("\\s+");
                int count = parts.length - 1;
                if (count < 3) {
                    continue;
                }
                int posCount = posList.size() / 3;
                int uvCount = uvList.size() / 2;
                int normCount = normList.size() / 3;

                int[] p = new int[count];
                int[] t = new int[count];
                int[] n = new int[count];
                for (int i = 0; i < count; i++) {
                    String[] idx = parts[i + 1].split("/", -1);
                    p[i] = resolveIndex(idx[0], posCount);
                    t[i] = (idx.length > 1 && !idx[1].isEmpty()) ? resolveIndex(idx[1], uvCount) : -1;
                    n[i] = (idx.length > 2 && !idx[2].isEmpty()) ? resolveIndex(idx[2], normCount) : -1;
                }

                if (count == 4) {
                    faces.add(face(posList, uvList, normList, p, t, n, 0, 1, 2, 3));
                } else {
                    for (int i = 1; i + 1 < count; i++) {
                        faces.add(face(posList, uvList, normList, p, t, n, 0, i, i + 1));
                    }
                }
            }
        }

        faces.sort(Comparator.comparingDouble(f -> -f[SIZE]));
        float[] all = new float[faces.size() * STRIDE];
        for (int i = 0; i < faces.size(); i++) {
            System.arraycopy(faces.get(i), 0, all, i * STRIDE, STRIDE);
        }
        return new ObjEntityMesh(all);
    }

    private static int resolveIndex(String token, int count) {
        int raw = Integer.parseInt(token);
        return raw < 0 ? count + raw : raw - 1;
    }
}
