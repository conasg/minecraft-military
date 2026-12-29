package com.conasg.modernwarfare.mc.client.jammer;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.client.gun.GunMeshes;
import com.conasg.modernwarfare.mc.client.gun.GunTubeLayer;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;

/** The lamps on the jammer in somebody's hands, which shine while it is on. */
public final class JammerLampLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    private static final RenderStateDataKey<Boolean> LIT = RenderStateDataKey.create(() -> "modern_warfare jammer lamps");

    private JammerLampLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof AvatarRenderer<?> player) {
                layers.register(new JammerLampLayer(player));
            }
        });
    }

    public static void mark(Avatar avatar, AvatarRenderState state) {
        state.setData(LIT, avatar instanceof Player player && JammerSound.isOn(player)
                && player.getMainHandItem().getItem() instanceof GunItem gun && gun.kind().jams());
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yaw, float pitch) {
        if (!Boolean.TRUE.equals(state.getData(LIT)) || state.isInvisible) {
            return;
        }
        pose.pushPose();
        GunTubeLayer.toGun(pose, getParentModel(), state);
        GunMeshes.of(GunKind.DRONE_JAMMER).submitLamps(pose, out);
        pose.popPose();
    }
}
