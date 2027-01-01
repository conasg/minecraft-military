package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.EnumMap;
import java.util.Map;

/** What a bomber drone carries, under the drone and on its way down. A bomblet is part of the drone's own model. */
final class PayloadMeshes {

    private static final double CAN = 0.068;
    private static final double BALL = 0.092;

    private final Map<DronePayload, ObjEntityMesh> meshes = new EnumMap<>(DronePayload.class);
    private final RenderType grenades = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/grenades.png"));
    private final RenderType charges = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/charges.png"));

    PayloadMeshes(ResourceManager resources) {
        for (DronePayload payload : DronePayload.values()) {
            if (payload != DronePayload.BOMBLET) {
                String name = payload.grenade() != null ? payload.grenade().item() : payload.id();
                meshes.put(payload, ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/" + name + ".obj")));
            }
        }
    }

    /** Half as thick as it is, lying on its side. */
    static double half(DronePayload payload) {
        if (payload.mine() != null) {
            return payload.mine().height() / 2;
        }
        return payload == DronePayload.FRAG ? BALL : CAN;
    }

    /** Draws it round its own middle, lying with its nose or its fuse toward +Z. */
    void submit(DronePayload payload, PoseStack poseStack, SubmitNodeCollector collector, int light) {
        ObjEntityMesh mesh = meshes.get(payload);
        if (mesh == null) {
            return;
        }
        poseStack.pushPose();
        if (payload.mine() != null) {
            poseStack.translate(0, -half(payload), 0);
        } else if (payload.grenade() != null) {
            poseStack.rotate(Axis.XP.rotationDegrees(90));
        }
        mesh.submit(poseStack, collector, payload.mine() != null ? charges : grenades, light);
        poseStack.popPose();
    }
}
