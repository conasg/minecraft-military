package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunMotion;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The new tube on its way from somebody's back to their launcher, as others see it. It moves as in the player's own view.
 * Once it is on, the launcher's own item shows it.
 */
public final class GunTubeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    /** As in the {@code _held} models of the launchers. */
    private static final float SIZE = 1.05f;
    private static final float UP = 1 / 16f;
    /** The player themself needs it further to the side, out of their eyes. */
    private static final double CLOSER = 0.35;

    private GunTubeLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof AvatarRenderer<?> player) {
                layers.register(new GunTubeLayer(player));
            }
        });
    }

    /** Moves to where the gun in somebody's hand is, as the game does with whatever is in one. */
    public static void toGun(PoseStack pose, PlayerModel model, AvatarRenderState state) {
        toHand(pose, model, state, state.mainArm);
        pose.scale(GunMeshes.SIZE, GunMeshes.SIZE, GunMeshes.SIZE);
    }

    public static void toHand(PoseStack pose, PlayerModel model, AvatarRenderState state, HumanoidArm arm) {
        model.translateToHand(state, arm, pose);
        pose.rotate(Axis.XP.rotationDegrees(-90));
        pose.rotate(Axis.YP.rotationDegrees(180));
        pose.translate((arm == HumanoidArm.RIGHT ? 1 : -1) / 16f, 2 / 16f, -10 / 16f);
        pose.translate(0, UP, 0);
        pose.scale(SIZE, SIZE, SIZE);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yaw, float pitch) {
        GunStance.Pose stance = GunStance.of(state);
        if (stance == null || state.isInvisible || stance.tube() < 0) {
            return;
        }
        GunMotion motion = GunMotion.of(stance.kind());
        if (!motion.isMagazineThere(stance.tube())) {
            return;
        }
        pose.pushPose();
        toGun(pose, getParentModel(), state);
        double[] by = motion.carried(stance.tube(), true);
        by[0] *= CLOSER;
        GunView.carry(pose, by);
        GunMeshes.of(stance.kind()).submitMagazine(GunSetup.of(stance.kind()), pose, out, light);
        pose.popPose();
    }
}
