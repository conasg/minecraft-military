package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.drone.DronePayloadController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Maintains and submits the bomber's continuously computed impact-point sight. */
final class BomberSightRenderer {
    private static final double VELOCITY_SMOOTHING = 0.2;

    private static Vec3 smoothedVelocity;
    private static Vec3 previousImpact;
    private static Vec3 currentImpact;
    private static long sampledTick = Long.MIN_VALUE;
    private static int droneId;

    private BomberSightRenderer() {
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        DroneEntity bomber = FpvController.active() ? FpvController.drone() : null;
        if (!hasActiveSight(bomber) || mc.level == null) {
            currentImpact = null;
            return;
        }

        long gameTime = mc.level.getGameTime();
        if (currentImpact == null || bomber.getId() != droneId) {
            smoothedVelocity = bomber.dropVelocity();
            previousImpact = currentImpact = projectImpact(mc, bomber, smoothedVelocity);
            sampledTick = gameTime;
            droneId = bomber.getId();
        } else if (gameTime != sampledTick) {
            sampledTick = gameTime;
            smoothedVelocity = smoothedVelocity.lerp(bomber.dropVelocity(), VELOCITY_SMOOTHING);
            previousImpact = currentImpact;
            currentImpact = projectImpact(mc, bomber, smoothedVelocity);
        }

        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        Vec3 impact = previousImpact.lerp(currentImpact, partialTick);
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        PoseStack poseStack = new PoseStack();
        poseStack.translate(impact.x - camera.x, impact.y - camera.y, impact.z - camera.z);
        ctx.submitNodeCollector().submitCustomGeometry(poseStack, ModernWarfareRenderTypes.BOMB_SIGHT,
                (entry, vc) -> BombSight.draw(entry.pose(), vc, 1.0f, 0.69f, 0.0f));
    }

    private static boolean hasActiveSight(DroneEntity drone) {
        return drone != null && drone.droneType() == DroneType.BOMBER && drone.hasPayload()
                && FpvController.bellyCam();
    }

    private static Vec3 projectImpact(Minecraft mc, DroneEntity bomber, Vec3 velocity) {
        return BombletEntity.projectImpact(mc.level, bomber.position().add(0, -DronePayloadController.BELOW, 0), velocity);
    }
}
