package com.conasg.modernwarfare.mc.client.body;

import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.uniform.UniformLook;
import com.conasg.modernwarfare.mc.client.ParachuteLayer;
import com.conasg.modernwarfare.mc.uniform.Insignia;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Draws a body just as the player themself was drawn: with their skin, and whatever is still on it. A mannequin that is never in
 * the world wears it all, so that the game's own way to draw players does the rest.
 */
public final class BodyRenderer extends EntityRenderer<BodyEntity, AvatarRenderState> {

    private static final EquipmentSlot[] WORN = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private static final Map<BodyEntity, ClientMannequin> DUMMIES = new WeakHashMap<>();

    public BodyRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new AvatarRenderState();
    }

    @Override
    public boolean shouldRender(BodyEntity body, Frustum frustum, double x, double y, double z, float partial) {
        return body.lies() != null && !BodyView.isOwnEyes(body.ownerId()) && super.shouldRender(body, frustum, x, y, z, partial);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void extractRenderState(BodyEntity body, AvatarRenderState state, float partial) {
        ClientMannequin dummy = DUMMIES.computeIfAbsent(body, BodyRenderer::dummy);
        if (!body.profile().equals(dummy.getProfile())) {
            dummy.setComponent(DataComponents.PROFILE, body.profile());
        }
        for (EquipmentSlot slot : WORN) {
            if (dummy.getItemBySlot(slot) != body.worn(slot)) {
                dummy.setItemSlot(slot, body.worn(slot));
            }
        }
        dummy.setMainArm(body.mainArm());
        dummy.setPos(body.getPosition(partial));
        dummy.setOldPosAndRot();
        BodyPose pose = body.lies(partial);
        AvatarRenderer<ClientMannequin> players = (AvatarRenderer<ClientMannequin>) (EntityRenderer<?, ?>) entityRenderDispatcher.getRenderer(dummy);
        players.extractRenderState(dummy, state, partial);
        super.extractRenderState(body, state, partial);
        state.skin = Minecraft.getInstance().playerSkinRenderCache().getOrDefault(body.profile()).playerSkin(); // a mannequin only looks for it while it ticks
        state.nameTag = null;
        state.scoreText = null;
        Insignia insignia = Insignia.of(body);
        UniformLook.dress(state, insignia);
        ParachuteLayer.dress(state, insignia);
        if (pose != null) {
            RagdollView.lay(state, pose);
        }
    }

    private static ClientMannequin dummy(BodyEntity body) {
        ClientMannequin dummy = new ClientMannequin(body.level(), Minecraft.getInstance().playerSkinRenderCache());
        dummy.setId(body.getId()); // the game asks for it while drawing
        return dummy;
    }

    @Override
    public void submit(AvatarRenderState state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        entityRenderDispatcher.getRenderer(state).submit(state, pose, out, camera);
    }
}
