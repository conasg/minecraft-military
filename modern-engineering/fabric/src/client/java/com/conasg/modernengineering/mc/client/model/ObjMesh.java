package com.conasg.modernengineering.mc.client.model;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Immutable Wavefront {@code .obj} mesh representation in Minecraft block space {@code [0, 1]^3}.
 * Supports arbitrary quads, triangles, convex n-gons, per-vertex normals, UVs, and {@code usemtl}
 * material slot names (which resolve against the companion model JSON's {@code "textures"} map).
 */
public record ObjMesh(
        float[] positions,
        float[] uvs,
        float[] normals,
        List<Face> faces
) {
    /**
     * A single quad or triangle face (triangles store {@code v3 == v2}).
     * Position/UV/normal indices are 0-based indices into the corresponding vertex arrays, or {@code -1} if absent.
     */
    public record Face(
            String material,
            int p0, int p1, int p2, int p3,
            int t0, int t1, int t2, int t3,
            int n0, int n1, int n2, int n3
    ) {
    }

    public static ObjMesh parse(BufferedReader reader) throws IOException {
        List<Float> posList = new ArrayList<>();
        List<Float> uvList = new ArrayList<>();
        List<Float> normList = new ArrayList<>();
        List<Face> faces = new ArrayList<>();
        String currentMaterial = "all";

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
            } else if (line.startsWith("usemtl ")) {
                String mat = line.substring(7).trim();
                if (!mat.isEmpty()) {
                    currentMaterial = mat;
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
                    faces.add(new Face(currentMaterial,
                            p[0], p[1], p[2], p[2],
                            t[0], t[1], t[2], t[2],
                            n[0], n[1], n[2], n[2]));
                } else if (count == 4) {
                    faces.add(new Face(currentMaterial,
                            p[0], p[1], p[2], p[3],
                            t[0], t[1], t[2], t[3],
                            n[0], n[1], n[2], n[3]));
                } else {
                    // Fan-triangulate convex n-gons
                    for (int i = 1; i + 1 < count; i++) {
                        faces.add(new Face(currentMaterial,
                                p[0], p[i], p[i + 1], p[i + 1],
                                t[0], t[i], t[i + 1], t[i + 1],
                                n[0], n[i], n[i + 1], n[i + 1]));
                    }
                }
            }
        }

        return new ObjMesh(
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
