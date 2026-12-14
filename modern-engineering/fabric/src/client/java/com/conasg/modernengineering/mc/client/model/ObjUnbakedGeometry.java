package com.conasg.modernengineering.mc.client.model;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadTransform;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.client.renderer.v1.model.MeshQuadCollection;
import net.fabricmc.fabric.api.client.renderer.v1.model.ModelStateHelper;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;

import java.util.HashMap;
import java.util.Map;

/**
 * Bakes a Wavefront {@link ObjMesh} into a Fabric {@link MeshQuadCollection}, supporting
 * arbitrary angled geometry, beveled/chamfered faces, per-vertex normals, UVs, and standard
 * Minecraft blockstate rotations via {@link ModelStateHelper}.
 */
public final class ObjUnbakedGeometry implements UnbakedGeometry {

    private static final int BAKE_FLAGS = MutableQuadView.BAKE_NORMALIZED | MutableQuadView.BAKE_FLIP_V;

    private final ObjMesh mesh;

    public ObjUnbakedGeometry(ObjMesh mesh) {
        this.mesh = mesh;
    }

    @Override
    public QuadCollection bake(TextureSlots slots, ModelBaker baker, ModelState modelState, ModelDebugName debugName) {
        MutableMesh mutableMesh = Renderer.get().mutableMesh();
        QuadEmitter emitter = mutableMesh.emitter();
        QuadTransform transform = ModelStateHelper.asQuadTransform(modelState, baker.materials());
        emitter.pushTransform(transform);

        Map<String, Material.Baked> resolvedMaterials = new HashMap<>();
        float[] pos = mesh.positions();
        float[] uvs = mesh.uvs();
        float[] norms = mesh.normals();

        for (ObjMesh.Face face : mesh.faces()) {
            Material.Baked material = resolvedMaterials.computeIfAbsent(face.material(),
                    mat -> resolveMaterial(slots, baker, debugName, mat));

            int[] pIdx = {face.p0(), face.p1(), face.p2(), face.p3()};
            int[] tIdx = {face.t0(), face.t1(), face.t2(), face.t3()};
            int[] nIdx = {face.n0(), face.n1(), face.n2(), face.n3()};

            // Compute geometric face normal as fallback and for nominalFace classification
            float ax = pos[pIdx[1] * 3] - pos[pIdx[0] * 3];
            float ay = pos[pIdx[1] * 3 + 1] - pos[pIdx[0] * 3 + 1];
            float az = pos[pIdx[1] * 3 + 2] - pos[pIdx[0] * 3 + 2];
            float bx = pos[pIdx[2] * 3] - pos[pIdx[0] * 3];
            float by = pos[pIdx[2] * 3 + 1] - pos[pIdx[0] * 3 + 1];
            float bz = pos[pIdx[2] * 3 + 2] - pos[pIdx[0] * 3 + 2];
            float gx = ay * bz - az * by;
            float gy = az * bx - ax * bz;
            float gz = ax * by - ay * bx;
            float gLen = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
            if (gLen > 1e-6f) {
                gx /= gLen;
                gy /= gLen;
                gz /= gLen;
            } else {
                gx = 0f;
                gy = 1f;
                gz = 0f;
            }

            float avgNx = 0f;
            float avgNy = 0f;
            float avgNz = 0f;

            for (int i = 0; i < 4; i++) {
                int pi = pIdx[i] * 3;
                emitter.pos(i, pos[pi], pos[pi + 1], pos[pi + 2]);
                emitter.color(i, 0xFFFFFFFF);

                if (tIdx[i] >= 0) {
                    int ti = tIdx[i] * 2;
                    emitter.uv(i, uvs[ti], uvs[ti + 1]);
                } else {
                    emitter.uv(i, 0f, 0f);
                }

                float nx, ny, nz;
                if (nIdx[i] >= 0) {
                    int ni = nIdx[i] * 3;
                    nx = norms[ni];
                    ny = norms[ni + 1];
                    nz = norms[ni + 2];
                } else {
                    nx = gx;
                    ny = gy;
                    nz = gz;
                }
                emitter.normal(i, nx, ny, nz);
                avgNx += nx;
                avgNy += ny;
                avgNz += nz;
            }

            emitter.nominalFace(Direction.getApproximateNearest(avgNx, avgNy, avgNz));
            emitter.cullFace(null);
            emitter.shadeMode(ShadeMode.ENHANCED);
            emitter.materialBake(material, BAKE_FLAGS);
            emitter.emit();
        }

        emitter.popTransform();
        return new MeshQuadCollection(mutableMesh.immutableCopy());
    }

    private static Material.Baked resolveMaterial(TextureSlots slots, ModelBaker baker,
                                                  ModelDebugName debugName, String materialName) {
        if (slots.getMaterial(materialName) != null) {
            return baker.materials().resolveSlot(slots, materialName, debugName);
        }
        if (slots.getMaterial("all") != null) {
            return baker.materials().resolveSlot(slots, "all", debugName);
        }
        if (slots.getMaterial("particle") != null) {
            return baker.materials().resolveSlot(slots, "particle", debugName);
        }
        return baker.materials().resolveSlot(slots, materialName, debugName);
    }
}
