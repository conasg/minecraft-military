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
 * Military High-Energy Laser (HEL) optical dome turret model: armored bolted pedestal,
 * octagonal cylindrical housing with a smoothly rounded stepped dome cap, and a pitch-stabilized
 * jet-black front optical aperture face where the beam emits.
 */
public final class LaserTurretModel extends Model<LaserTurretRenderer.LaserRenderState> {

    private final ModelPart turret;
    private final ModelPart emitter;

    public LaserTurretModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.turret = root.getChild("turret");
        this.emitter = turret.getChild("emitter");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // --- Stationary armored pedestal (y = 0 at ground, -Y is UP) ---
        root.addOrReplaceChild("base", CubeListBuilder.create()
                // Heavy armored base plate
                .texOffs(0, 0).addBox(-7f, -2.5f, -7f, 14f, 2.5f, 14f)
                // 4 bolted stabilizer foot pads
                .texOffs(64, 0).addBox(-7.8f, -3f, -7.8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(4.8f, -3f, -7.8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(-7.8f, -3f, 4.8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(4.8f, -3f, 4.8f, 3f, 3f, 3f)
                // Lower power & cryo-chiller housing
                .texOffs(0, 20).addBox(-5.5f, -5.8f, -5.5f, 11f, 3.3f, 11f)
                // Side cooling vent louvers
                .texOffs(64, 10).addBox(-6f, -5.2f, -3.5f, 1f, 2.2f, 7f)
                .texOffs(64, 10).addBox(5f, -5.2f, -3.5f, 1f, 2.2f, 7f)
                // Azimuth slew bearing ring
                .texOffs(64, 22).addBox(-4.5f, -7.2f, -4.5f, 9f, 1.4f, 9f),
                PartPose.ZERO);

        // --- Rotating cylindrical housing + rounded dome top (pivot at y = -7.2) ---
        PartDefinition turret = root.addOrReplaceChild("turret", CubeListBuilder.create()
                // Primary cylindrical body (0° prism)
                .texOffs(0, 38).addBox(-4.6f, -9.2f, -4.6f, 9.2f, 9.2f, 9.2f)
                // Rounded dome Tier 1 (0° prism)
                .texOffs(0, 60).addBox(-4.1f, -11.0f, -4.1f, 8.2f, 1.8f, 8.2f)
                // Rounded dome Tier 2 (0° prism)
                .texOffs(0, 74).addBox(-3.2f, -12.4f, -3.2f, 6.4f, 1.4f, 6.4f)
                // Rounded dome Cap (0° prism)
                .texOffs(0, 86).addBox(-2.0f, -13.3f, -2.0f, 4.0f, 0.9f, 4.0f)
                // Side armored thermal-management cheek pods
                .texOffs(64, 10).addBox(-5.4f, -7.8f, -2.5f, 1.0f, 5.5f, 5.0f)
                .texOffs(64, 10).addBox(4.4f, -7.8f, -2.5f, 1.0f, 5.5f, 5.0f)
                // Rear laser power-conditioning pack
                .texOffs(64, 22).addBox(-3.2f, -8.0f, -5.5f, 6.4f, 5.8f, 1.4f),
                PartPose.offset(0f, -7.2f, 0f));

        // 45°-rotated coaxial octagonal prism shells to form a smooth military cylinder + rounded dome
        turret.addOrReplaceChild("cylinder_diag", CubeListBuilder.create()
                .texOffs(0, 38).addBox(-4.6f, -9.2f, -4.6f, 9.2f, 9.2f, 9.2f)
                .texOffs(0, 60).addBox(-4.1f, -11.0f, -4.1f, 8.2f, 1.8f, 8.2f)
                .texOffs(0, 74).addBox(-3.2f, -12.4f, -3.2f, 6.4f, 1.4f, 6.4f)
                .texOffs(0, 86).addBox(-2.0f, -13.3f, -2.0f, 4.0f, 0.9f, 4.0f),
                PartPose.rotation(0f, (float) (Math.PI / 4.0), 0f));

        // --- Pitching black optical aperture face on the front (+Z) of the cylinder ---
        turret.addOrReplaceChild("emitter", CubeListBuilder.create()
                // Dark armored optical bezel collar protruding cleanly from cylinder face
                .texOffs(64, 38).addBox(-3.1f, -2.8f, 2.2f, 6.2f, 5.6f, 2.6f)
                // Deep matte-black optical glass window face (where the red laser beam emits)
                .texOffs(64, 52).addBox(-2.5f, -2.2f, 4.55f, 5.0f, 4.4f, 0.6f)
                // Recessed inner circular optical emitter ring + secondary FLIR lens bezel
                .texOffs(88, 52).addBox(-1.4f, -1.4f, 4.85f, 2.8f, 2.8f, 0.5f),
                PartPose.offset(0f, -8.8f, 0f));

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(LaserTurretRenderer.LaserRenderState state) {
        super.setupAnim(state);
        turret.yRot = state.yawRad;
        // Clamp pitch slightly so the black aperture stays cleanly nestled on the curved dome face
        emitter.xRot = Math.max(-0.35f, Math.min(1.05f, state.pitchRad));
    }
}
