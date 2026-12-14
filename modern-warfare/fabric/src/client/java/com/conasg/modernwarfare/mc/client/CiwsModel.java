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
 * Iconic Phalanx / C-RAM CIWS turret model: armored dark-slate barbette pedestal, rotating
 * carriage with tall white "R2-D2" Ku-band tracking radome, under-slung 20mm ammo drum, and a
 * pitching, high-speed spinning 6-barrel M61A1 Vulcan Gatling cannon.
 */
public final class CiwsModel extends Model<CiwsRenderer.CiwsRenderState> {

    private final ModelPart turret;
    private final ModelPart gun;
    private final ModelPart barrels;

    public CiwsModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.turret = root.getChild("turret");
        this.gun = turret.getChild("gun");
        this.barrels = gun.getChild("barrels");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // --- Stationary armored barbette pedestal (y = 0 at ground, -Y is UP) ---
        root.addOrReplaceChild("base", CubeListBuilder.create()
                // Heavy armored base plinth
                .texOffs(0, 0).addBox(-7.2f, -2.5f, -7.2f, 14.4f, 2.5f, 14.4f)
                // 4 bolted stabilizer pads
                .texOffs(64, 0).addBox(-8f, -3f, -8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(5f, -3f, -8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(-8f, -3f, 5f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(5f, -3f, 5f, 3f, 3f, 3f)
                // Lower deck mount & electronics housing
                .texOffs(0, 20).addBox(-5.8f, -6.0f, -5.8f, 11.6f, 3.5f, 11.6f)
                // Slew bearing ring
                .texOffs(64, 14).addBox(-4.8f, -7.2f, -4.8f, 9.6f, 1.2f, 9.6f),
                PartPose.ZERO);

        // --- Rotating azimuth carriage + iconic white "R2-D2" Ku-band radome (pivot y = -7.2) ---
        PartDefinition turret = root.addOrReplaceChild("turret", CubeListBuilder.create()
                // Turntable floor & twin side armored trunnion arms
                .texOffs(0, 20).addBox(-5.2f, -1.8f, -5.2f, 10.4f, 1.8f, 10.4f)
                .texOffs(64, 28).addBox(-5.6f, -10.5f, -3.2f, 1.8f, 9.0f, 6.4f)
                .texOffs(64, 28).addBox(3.8f, -10.5f, -3.2f, 1.8f, 9.0f, 6.4f)
                // Rear servo & hydraulic counterweight pack
                .texOffs(64, 14).addBox(-4.2f, -9.8f, -5.8f, 8.4f, 7.6f, 3.0f)
                // Radome bridge yoke above gun
                .texOffs(64, 0).addBox(-4.4f, -12.0f, -3.6f, 8.8f, 2.0f, 7.2f)
                // Iconic WHITE Phalanx R2-D2 cylindrical radome + rounded dome top (0° prism)
                .texOffs(0, 42).addBox(-3.8f, -20.5f, -3.8f, 7.6f, 8.5f, 7.6f)
                .texOffs(0, 62).addBox(-3.3f, -22.2f, -3.3f, 6.6f, 1.7f, 6.6f)
                .texOffs(0, 74).addBox(-2.4f, -23.4f, -2.4f, 4.8f, 1.2f, 4.8f)
                .texOffs(0, 84).addBox(-1.4f, -24.1f, -1.4f, 2.8f, 0.7f, 2.8f),
                PartPose.offset(0f, -7.2f, 0f));

        // 45°-rotated white radome coaxial shell so the R2-D2 dome reads as a smooth cylinder
        turret.addOrReplaceChild("radome_diag", CubeListBuilder.create()
                .texOffs(0, 42).addBox(-3.8f, -20.5f, -3.8f, 7.6f, 8.5f, 7.6f)
                .texOffs(0, 62).addBox(-3.3f, -22.2f, -3.3f, 6.6f, 1.7f, 6.6f)
                .texOffs(0, 74).addBox(-2.4f, -23.4f, -2.4f, 4.8f, 1.2f, 4.8f)
                .texOffs(0, 84).addBox(-1.4f, -24.1f, -1.4f, 2.8f, 0.7f, 2.8f),
                PartPose.rotation(0f, (float) (Math.PI / 4.0), 0f));

        // --- Pitching M61A1 Vulcan 20mm receiver + ammo drum (pivot at y = -6.8 inside carriage) ---
        PartDefinition gun = turret.addOrReplaceChild("gun", CubeListBuilder.create()
                // Heavy armored rotary breech & gun shroud
                .texOffs(64, 48).addBox(-2.4f, -2.4f, -3.2f, 4.8f, 4.8f, 7.2f)
                // Cylindrical under-slung 20mm ammunition drum beneath the receiver
                .texOffs(64, 66).addBox(-3.2f, 1.8f, -2.4f, 6.4f, 4.6f, 5.6f)
                // Forward barrel collar housing
                .texOffs(96, 48).addBox(-2.0f, -2.0f, 3.8f, 4.0f, 4.0f, 1.4f),
                PartPose.offset(0f, -6.8f, 0.4f));

        // --- High-speed spinning 6-barrel M61A1 Vulcan Gatling cluster ---
        CubeListBuilder barrelBuilder = CubeListBuilder.create();
        float ringR = 1.05f;
        for (int i = 0; i < 6; i++) {
            double ang = i * (Math.PI / 3.0);
            float bx = (float) (Math.cos(ang) * ringR) - 0.35f;
            float by = (float) (Math.sin(ang) * ringR) - 0.35f;
            barrelBuilder.texOffs(96, 60).addBox(bx, by, 4.8f, 0.7f, 0.7f, 11.2f);
        }
        // Mid barrel support clamp & muzzle clamp ring
        barrelBuilder.texOffs(96, 48).addBox(-1.65f, -1.65f, 9.6f, 3.3f, 3.3f, 0.9f);
        barrelBuilder.texOffs(96, 48).addBox(-1.65f, -1.65f, 14.4f, 3.3f, 3.3f, 1.1f);
        gun.addOrReplaceChild("barrels", barrelBuilder, PartPose.ZERO);

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(CiwsRenderer.CiwsRenderState state) {
        super.setupAnim(state);
        turret.yRot = state.yawRad;
        gun.xRot = Math.max(-0.25f, Math.min(1.22f, state.pitchRad));
        barrels.zRot = state.barrelRollRad;
    }
}
