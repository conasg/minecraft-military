package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Marking;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.client.flag.FlagTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The paint on one kind of vehicle, shared by all its meshes, and the emblems and flags on it. Say what the next one drawn
 * wears before drawing it.
 */
final class Paintwork {

    /** How far a marking lies above the paint, in blocks, and how much more for each block it is away. */
    private static final float ABOVE = 0.003f;
    private static final float ABOVE_FAR = 0.0004f;
    /** One smaller than this many dots on the screen is left out. */
    private static final double SMALLEST = 3;

    /** @param pieces for each corner of a triangle: where it is, then where in the picture */
    private record Painted(Marking marking, float[] pieces) {
    }

    private final String vehicle;
    private final Map<VehiclePaint, RenderType> coats = new EnumMap<>(VehiclePaint.class);
    private final Map<String, List<Painted>> markings = new HashMap<>();
    private VehiclePaint paint = VehiclePaint.FACTORY;
    private String team = "";

    Paintwork(String vehicle) {
        this.vehicle = vehicle;
        for (VehiclePaint one : VehiclePaint.values()) {
            coats.put(one, RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + one.texture(vehicle) + ".png")));
        }
    }

    /** @param markedFor the id of the team whose markings it has, or nothing */
    void wear(VehiclePaint coat, String markedFor) {
        paint = coat;
        team = markedFor;
    }

    RenderType coat() {
        return coats.get(paint);
    }

    /**
     * Draws a mesh with what is painted on it.
     *
     * @param part what the mesh is called after the vehicle's name, as in {@link Marking#mesh}
     */
    void submit(ObjEntityMesh mesh, String part, PoseStack pose, SubmitNodeCollector collector, int light) {
        mesh.submit(pose, collector, coat(), light);
        if (team.isEmpty()) {
            return;
        }
        for (Painted painted : markings.computeIfAbsent(vehicle + part, name -> cast(mesh, name))) {
            Marking marking = painted.marking;
            Vector3f middle = pose.last().pose().transformPosition(new Vector3f((float) marking.at().x(), (float) marking.at().y(), (float) marking.at().z()));
            float away = middle.length();
            double dots = marking.wide() / Math.max(1e-6, away * ObjEntityMesh.dot());
            Emblem emblem = dots < SMALLEST ? null : ClientEmblems.of(team, marking.kind());
            if (emblem == null) {
                continue;
            }
            int halved = (int) Math.clamp(Math.floor(Math.log(marking.kind().width() / dots) / Math.log(2)), 0, FlagTextures.SMALLEST);
            Identifier picture = FlagTextures.marking(emblem, marking.kind(), paint, halved);
            if (picture != null) {
                float above = ABOVE + ABOVE_FAR * away;
                collector.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(picture), (at, vc) -> {
                    Vec3 out = marking.out();
                    float[] p = painted.pieces;
                    for (int i = 0; i < p.length; i += 5) {
                        vc.addVertex(at, p[i] + (float) out.x() * above, p[i + 1] + (float) out.y() * above, p[i + 2] + (float) out.z() * above)
                                .setColor(0xFFFFFFFF).setUv(p[i + 3], p[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                                .setNormal(at, (float) out.x(), (float) out.y(), (float) out.z());
                    }
                });
            }
        }
    }

    /** Works out once where on a mesh its markings lie. */
    private List<Painted> cast(ObjEntityMesh mesh, String name) {
        List<Painted> all = new ArrayList<>();
        for (Marking marking : Marking.of(vehicle)) {
            if (!marking.mesh().equals(name)) {
                continue;
            }
            List<Marking.Corner> corners = new ArrayList<>();
            List<Vec3> triangle = new ArrayList<>();
            mesh.forEachCorner((x, y, z, nx, ny, nz, u, v) -> {
                triangle.add(new Vec3(x, y, z));
                if (triangle.size() == 3) {
                    List<Marking.Corner> piece = marking.cover(triangle.get(0), triangle.get(1), triangle.get(2));
                    for (int i = 1; i + 1 < piece.size(); i += 2) {
                        // The game draws everything as four corners
                        corners.addAll(List.of(piece.getFirst(), piece.get(i), piece.get(i + 1), piece.get(Math.min(i + 2, piece.size() - 1))));
                    }
                    triangle.clear();
                }
            });
            float[] pieces = new float[corners.size() * 5];
            for (int i = 0; i < corners.size(); i++) {
                Marking.Corner corner = corners.get(i);
                pieces[i * 5] = (float) corner.at().x();
                pieces[i * 5 + 1] = (float) corner.at().y();
                pieces[i * 5 + 2] = (float) corner.at().z();
                pieces[i * 5 + 3] = (float) corner.u();
                pieces[i * 5 + 4] = (float) corner.v();
            }
            all.add(new Painted(marking, pieces));
        }
        return all;
    }
}
