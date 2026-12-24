package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.EnumMap;
import java.util.Map;

/** Launch pods, about their own middle, with a cover over each end of every full tube. */
final class PodMeshes {

    private final RenderType paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/rocket_pod.png"));
    private final Map<PodKind, ObjEntityMesh> shells = new EnumMap<>(PodKind.class);
    private final Map<PodKind, ObjEntityMesh> covers = new EnumMap<>(PodKind.class);

    PodMeshes(ResourceManager resources) {
        for (PodKind kind : PodKind.values()) {
            shells.put(kind, VehicleMeshes.load(resources, kind.id()));
            covers.put(kind, VehicleMeshes.load(resources, kind.id() + "_cover"));
        }
    }

    /** @param full which tubes are full, one bit for each */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, PodKind kind, int full) {
        shells.get(kind).submit(poseStack, collector, paint, light);
        for (int i = 0; i < kind.tubes().size(); i++) {
            if ((full & 1 << i) != 0) {
                Vec3 mouth = kind.tubes().get(i);
                poseStack.pushPose();
                poseStack.translate(mouth.x(), mouth.y(), mouth.z());
                covers.get(kind).submit(poseStack, collector, paint, light);
                poseStack.popPose();
            }
        }
    }
}
