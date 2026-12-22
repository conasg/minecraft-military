package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * A Blender-built turret: a fixed base, a mount that turns, and a head that tilts about the point the
 * block entity aims from. Head parts face +Z.
 */
final class TurretMeshes {

    private final RenderType renderType;
    private final ObjEntityMesh base;
    private final ObjEntityMesh mount;
    private final ObjEntityMesh head;
    private final float pivotY;

    TurretMeshes(String name, double pivotY) {
        this.renderType = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/block/" + name + ".png"));
        this.base = load(name + "_base");
        this.mount = load(name + "_mount");
        this.head = load(name + "_head");
        this.pivotY = (float) pivotY;
    }

    static ObjEntityMesh load(String mesh) {
        return ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(),
                ModernWarfare.id("models/entity/" + mesh + ".obj"));
    }

    /** Draws the turret and leaves {@code poseStack} at the head, for parts that move with it. */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, float yawRad, float pitchRad, int light) {
        poseStack.translate(0.5f, 0.0f, 0.5f);
        base.submit(poseStack, collector, renderType, light);
        poseStack.rotate(Axis.YP.rotation(yawRad));
        mount.submit(poseStack, collector, renderType, light);
        poseStack.translate(0.0f, pivotY, 0.0f);
        poseStack.rotate(Axis.XP.rotation(-pitchRad));
        head.submit(poseStack, collector, renderType, light);
    }

    RenderType renderType() {
        return renderType;
    }
}
