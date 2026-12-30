package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The kamikaze drone, its propeller and its launch cradle from {@code build_kamikaze_drone.py}, about 2.7 blocks long and 3.2 across.
 * Used in flight and on the launch rail, so that the one takes over from the other unseen.
 */
record OwaDroneModel(ObjEntityMesh body, ObjEntityMesh propeller, ObjEntityMesh cradle) {

    private static final RenderType RENDER_TYPE =
            RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/kamikaze_drone.png"));
    /** Puts the middle of the airframe in the middle of the entity's box. */
    private static final float LIFT = 0.265f;
    private static final float CENTRE_Z = 0.038f;
    /** The propeller hub, behind the engine. */
    private static final float HUB_Y = 0.075f;
    private static final float HUB_Z = 0.275f;

    static OwaDroneModel load(ResourceManager resources) {
        return new OwaDroneModel(ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/kamikaze_drone_body.obj")),
                ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/kamikaze_drone_prop.obj")),
                ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/kamikaze_drone_cradle.obj")));
    }

    /** Draws it for an entity whose position the pose stack is at. */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, float yaw, float pitch, float propSpin,
                boolean onCradle, int light) {
        pose(poseStack, yaw, pitch);
        if (onCradle) {
            cradle.submit(poseStack, collector, RENDER_TYPE, light);
        }
        body.submit(poseStack, collector, RENDER_TYPE, light);
        poseStack.translate(0.0f, HUB_Y, HUB_Z);
        poseStack.rotate(Axis.ZP.rotation(propSpin));
        propeller.submit(poseStack, collector, RENDER_TYPE, light);
        poseStack.popPose();
    }

    /** The cradle by itself, on its way down. */
    void submitCradle(PoseStack poseStack, SubmitNodeCollector collector, float yaw, float pitch, int light) {
        pose(poseStack, yaw, pitch);
        cradle.submit(poseStack, collector, RENDER_TYPE, light);
        poseStack.popPose();
    }

    private static void pose(PoseStack poseStack, float yaw, float pitch) {
        poseStack.pushPose();
        poseStack.translate(0.0f, LIFT, 0.0f);
        poseStack.rotate(Axis.YP.rotationDegrees(180.0f + yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(pitch));
        poseStack.translate(0.0f, 0.0f, CENTRE_Z);
    }
}
