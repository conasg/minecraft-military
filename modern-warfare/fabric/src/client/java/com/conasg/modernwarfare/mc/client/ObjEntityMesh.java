package com.conasg.modernwarfare.mc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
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
    public static final ObjEntityMesh EMPTY = new ObjEntityMesh(new float[0], new float[0], new float[0], List.of());

    private final float[] positions;
    private final float[] uvs;
    private final float[] normals;
    private final List<Face> faces;

    private record Face(
            int p0, int p1, int p2, int p3,
            int t0, int t1, int t2, int t3,
            int n0, int n1, int n2, int n3
    ) {
    }

    private ObjEntityMesh(float[] positions, float[] uvs, float[] normals, List<Face> faces) {
        this.positions = positions;
        this.uvs = uvs;
        this.normals = normals;
        this.faces = faces;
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

    /** Queues this mesh at the current pose with no overlay or tint. */
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType, int packedLight) {
        if (!faces.isEmpty()) {
            collector.submitCustomGeometry(poseStack, renderType,
                    (pose, vc) -> render(pose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
        }
    }

    /** Queues only the faces that begin below {@code height}, for something being built from the ground up. */
    public void submitBelow(PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType, int packedLight,
                            float height) {
        List<Face> built = faces.stream().filter(f -> Math.min(Math.min(positions[f.p0 * 3 + 1], positions[f.p1 * 3 + 1]),
                Math.min(positions[f.p2 * 3 + 1], positions[f.p3 * 3 + 1])) < height).toList();
        new ObjEntityMesh(positions, uvs, normals, built).submit(poseStack, collector, renderType, packedLight);
    }

    public boolean isEmpty() {
        return faces.isEmpty();
    }

    /**
     * Emits all faces into {@code vc} using {@code NEW_ENTITY} quad format
     * ({@code POSITION_COLOR_TEX_OVERLAY_LIGHT_NORMAL}).
     */
    public void render(PoseStack.Pose pose, VertexConsumer vc, int packedLight, int packedOverlay, int argbColor) {
        for (Face f : faces) {
            emitVertex(pose, vc, f.p0, f.t0, f.n0, packedLight, packedOverlay, argbColor);
            emitVertex(pose, vc, f.p1, f.t1, f.n1, packedLight, packedOverlay, argbColor);
            emitVertex(pose, vc, f.p2, f.t2, f.n2, packedLight, packedOverlay, argbColor);
            emitVertex(pose, vc, f.p3, f.t3, f.n3, packedLight, packedOverlay, argbColor);
        }
    }

    private void emitVertex(PoseStack.Pose pose, VertexConsumer vc,
                            int pi, int ti, int ni,
                            int packedLight, int packedOverlay, int argbColor) {
        int pOff = pi * 3;
        float x = positions[pOff];
        float y = positions[pOff + 1];
        float z = positions[pOff + 2];

        float u = 0f;
        float v = 0f;
        if (ti >= 0) {
            int tOff = ti * 2;
            u = uvs[tOff];
            v = 1.0f - uvs[tOff + 1]; // Flip OBJ bottom-left V to PNG top-left V
        }

        float nx = 0f;
        float ny = 1f;
        float nz = 0f;
        if (ni >= 0) {
            int nOff = ni * 3;
            nx = normals[nOff];
            ny = normals[nOff + 1];
            nz = normals[nOff + 2];
        }

        vc.addVertex(pose, x, y, z)
                .setColor(argbColor)
                .setUv(u, v)
                .setOverlay(packedOverlay)
                .setLight(packedLight)
                .setNormal(pose, nx, ny, nz);
    }

    public static ObjEntityMesh parse(BufferedReader reader) throws IOException {
        List<Float> posList = new ArrayList<>();
        List<Float> uvList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<Face> faces = new ArrayList<>();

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

                if (count == 3) {
                    faces.add(new Face(
                            p[0], p[1], p[2], p[2],
                            t[0], t[1], t[2], t[2],
                            n[0], n[1], n[2], n[2]));
                } else if (count == 4) {
                    faces.add(new Face(
                            p[0], p[1], p[2], p[3],
                            t[0], t[1], t[2], t[3],
                            n[0], n[1], n[2], n[3]));
                } else {
                    for (int i = 1; i + 1 < count; i++) {
                        faces.add(new Face(
                                p[0], p[i], p[i + 1], p[i + 1],
                                t[0], t[i], t[i + 1], t[i + 1],
                                n[0], n[i], n[i + 1], n[i + 1]));
                    }
                }
            }
        }

        return new ObjEntityMesh(
                toFloatArray(posList),
                toFloatArray(uvList),
                toFloatArray(normList),
                List.copyOf(faces)
        );
    }

    private static int resolveIndex(String token, int count) {
        int raw = Integer.parseInt(token);
        return raw < 0 ? count + raw : raw - 1;
    }

    private static float[] toFloatArray(List<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }
}
