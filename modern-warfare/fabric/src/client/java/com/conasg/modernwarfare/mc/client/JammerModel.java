package com.conasg.modernwarfare.mc.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Military Electronic Warfare (EW) EM Jammer emitter tower: armored steel plinth, RF amplifier
 * column, and a slowly rotating quad-panel phased EW emitter array + top dome radome.
 */
public final class JammerModel extends Model<JammerRenderer.JammerRenderState> {

    private final ModelPart rotor;

    public JammerModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.rotor = root.getChild("rotor");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Heavy olive-steel mounting plinth + RF amplifier base
        root.addOrReplaceChild("base",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-6.0f, -3.0f, -6.0f, 12.0f, 3.0f, 12.0f)
                        .texOffs(0, 16).addBox(-4.0f, -8.0f, -4.0f, 8.0f, 5.0f, 8.0f),
                PartPose.ZERO);

        // Rotating EW emitter head (4 phased array jammer panels + central RF mast + radome cap)
        PartDefinition rotor = root.addOrReplaceChild("rotor",
                CubeListBuilder.create()
                        // Central RF core column
                        .texOffs(32, 16).addBox(-2.0f, -15.0f, -2.0f, 4.0f, 7.0f, 4.0f)
                        // Top dome radome cap
                        .texOffs(0, 30).addBox(-3.5f, -18.0f, -3.5f, 7.0f, 3.0f, 7.0f)
                        .texOffs(28, 30).addBox(-2.0f, -19.5f, -2.0f, 4.0f, 1.5f, 4.0f)
                        // Violet status collar
                        .texOffs(0, 42).addBox(-3.0f, -9.2f, -3.0f, 6.0f, 1.2f, 6.0f)
                        // 4 Directional EW flat-panel jammer horns (N / S / E / W)
                        .texOffs(32, 0).addBox(-3.0f, -14.5f, -5.2f, 6.0f, 5.0f, 1.8f)
                        .texOffs(32, 0).addBox(-3.0f, -14.5f, 3.4f, 6.0f, 5.0f, 1.8f)
                        .texOffs(48, 0).addBox(-5.2f, -14.5f, -3.0f, 1.8f, 5.0f, 6.0f)
                        .texOffs(48, 0).addBox(3.4f, -14.5f, -3.0f, 1.8f, 5.0f, 6.0f),
                PartPose.ZERO);

        // Twin whip antennas on top of the radome
        rotor.addOrReplaceChild("whip_l",
                CubeListBuilder.create().texOffs(48, 16).addBox(-3.2f, -23.0f, -0.5f, 1.0f, 6.0f, 1.0f),
                PartPose.ZERO);
        rotor.addOrReplaceChild("whip_r",
                CubeListBuilder.create().texOffs(48, 16).addBox(2.2f, -23.0f, -0.5f, 1.0f, 6.0f, 1.0f),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(JammerRenderer.JammerRenderState state) {
        super.setupAnim(state);
        this.rotor.yRot = state.spinRad;
    }
}
