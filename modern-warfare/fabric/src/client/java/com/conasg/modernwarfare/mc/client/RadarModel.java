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
 * Detailed multi-part military radar models (Short-Range Tactical and Medium-Range Surveillance)
 * with curved faceted parabolic reflectors, feed-horn tripods, rear transceiver/counterweight
 * housings, top IFF interrogator bars, and smoothly sweeping {@code dish} turrets.
 */
public final class RadarModel extends Model<RadarBlockRenderer.RadarRenderState> {

    private final ModelPart dish;

    public RadarModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.dish = root.getChild("dish");
    }

    /**
     * Short-range tactical air-defence radar (~2.5 blocks tall):
     * armored pedestal + bolted feet + 3-segment curved parabolic dish + tripod feed horn + IFF bar.
     */
    public static LayerDefinition createShortLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // --- Stationary armored pedestal (y = 0 at ground, negative Y is UP) ---
        PartDefinition base = root.addOrReplaceChild("base", CubeListBuilder.create()
                // Heavy base plinth
                .texOffs(0, 0).addBox(-7f, -2.5f, -7f, 14f, 2.5f, 14f)
                // 4 bolted stabilizer foot pads
                .texOffs(64, 0).addBox(-8f, -3f, -8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(5f, -3f, -8f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(-8f, -3f, 5f, 3f, 3f, 3f)
                .texOffs(64, 0).addBox(5f, -3f, 5f, 3f, 3f, 3f)
                // Armored electronics cabinet
                .texOffs(0, 20).addBox(-5f, -9.5f, -5f, 10f, 7f, 10f)
                // Side cooling louver grilles
                .texOffs(64, 16).addBox(-5.5f, -8.5f, -3.5f, 1f, 5f, 7f)
                .texOffs(64, 16).addBox(4.5f, -8.5f, -3.5f, 1f, 5f, 7f)
                // Front armored hatch / junction box
                .texOffs(84, 16).addBox(-3f, -8.5f, 4.7f, 6f, 5f, 1f)
                // Slewing collar + reinforced central mast with cross flanges
                .texOffs(42, 20).addBox(-3.5f, -11.5f, -3.5f, 7f, 2f, 7f)
                .texOffs(42, 32).addBox(-2f, -21f, -2f, 4f, 9.5f, 4f)
                .texOffs(64, 32).addBox(-2.8f, -20.5f, -0.6f, 5.6f, 9f, 1.2f)
                .texOffs(64, 32).addBox(-0.6f, -20.5f, -2.8f, 1.2f, 9f, 5.6f),
                PartPose.ZERO);

        // --- Rotating azimuth turret at y = -21 ---
        PartDefinition dish = root.addOrReplaceChild("dish", CubeListBuilder.create()
                // Turntable drum & yoke cradle
                .texOffs(42, 20).addBox(-3.5f, -3f, -3.5f, 7f, 3f, 7f)
                // Left/right trunnion cheek arms
                .texOffs(64, 0).addBox(-4.2f, -9f, -2f, 1.4f, 7f, 4f)
                .texOffs(64, 0).addBox(2.8f, -9f, -2f, 1.4f, 7f, 4f)
                // Rear transceiver & counterweight housing
                .texOffs(0, 40).addBox(-4f, -10f, -6.5f, 8f, 6.5f, 5f)
                // Rear cooling fin pack
                .texOffs(64, 16).addBox(-3f, -9.2f, -7.3f, 6f, 4.8f, 1f)
                // Elevation hinge shaft
                .texOffs(64, 32).addBox(-4.8f, -8.5f, -1f, 9.6f, 2f, 2f),
                PartPose.offset(0f, -21f, 0f));

        // --- Skyward-tilted parabolic dish assembly (~9° elevation) ---
        PartDefinition head = dish.addOrReplaceChild("head", CubeListBuilder.create()
                // Center parabolic mesh reflector panel
                .texOffs(0, 64).addBox(-5f, -6.5f, -0.8f, 10f, 12f, 1.6f)
                // Top & bottom structural framing rails on center section
                .texOffs(64, 48).addBox(-5f, -7.3f, -1.2f, 10f, 1f, 2.2f)
                .texOffs(64, 48).addBox(-5f, 5.3f, -1.2f, 10f, 1f, 2.2f)
                // Rear spine truss
                .texOffs(64, 32).addBox(-1.2f, -6.8f, -2.2f, 2.4f, 12.6f, 1.5f)
                // Top IFF interrogator bar + mounting risers
                .texOffs(64, 48).addBox(-6.5f, -10.2f, -0.6f, 13f, 1.4f, 1.2f)
                .texOffs(64, 32).addBox(-3.5f, -9f, -0.5f, 1f, 2f, 1f)
                .texOffs(64, 32).addBox(2.5f, -9f, -0.5f, 1f, 2f, 1f)
                // Red aviation obstruction beacon on top
                .texOffs(104, 0).addBox(-0.8f, -11.8f, -0.8f, 1.6f, 1.6f, 1.6f)
                // Central microwave feed horn emitter & waveguide collar
                .texOffs(84, 0).addBox(-1.3f, -1.8f, 5.4f, 2.6f, 2.6f, 2.4f)
                .texOffs(104, 16).addBox(-0.9f, -1.4f, 4.4f, 1.8f, 1.8f, 1.2f),
                PartPose.offsetAndRotation(0f, -8f, 1.8f, 0.16f, 0f, 0f));

        // Curved left & right parabolic wing panels (angled +19° / -19° forward toward the feed horn)
        head.addOrReplaceChild("left_wing", CubeListBuilder.create()
                .texOffs(28, 64).addBox(-7f, -6f, -0.7f, 7f, 11f, 1.4f)
                .texOffs(64, 48).addBox(-7f, -6.8f, -1.0f, 7f, 0.9f, 2.0f)
                .texOffs(64, 48).addBox(-7f, 4.8f, -1.0f, 7f, 0.9f, 2.0f)
                .texOffs(64, 48).addBox(-7.4f, -6.5f, -1.0f, 0.9f, 12f, 2.0f),
                PartPose.offsetAndRotation(-4.8f, 0f, 0f, 0f, 0.33f, 0f));

        head.addOrReplaceChild("right_wing", CubeListBuilder.create()
                .texOffs(28, 64).addBox(0f, -6f, -0.7f, 7f, 11f, 1.4f)
                .texOffs(64, 48).addBox(0f, -6.8f, -1.0f, 7f, 0.9f, 2.0f)
                .texOffs(64, 48).addBox(0f, 4.8f, -1.0f, 7f, 0.9f, 2.0f)
                .texOffs(64, 48).addBox(6.5f, -6.5f, -1.0f, 0.9f, 12f, 2.0f),
                PartPose.offsetAndRotation(4.8f, 0f, 0f, 0f, -0.33f, 0f));

        // 3-strut tripod supporting the central microwave feed horn
        head.addOrReplaceChild("strut_top", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.45f, -0.45f, 0f, 0.9f, 0.9f, 7.6f),
                PartPose.offsetAndRotation(0f, -5.8f, 0.4f, -0.68f, 0f, 0f));

        head.addOrReplaceChild("strut_bl", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.45f, -0.45f, 0f, 0.9f, 0.9f, 8.2f),
                PartPose.offsetAndRotation(-4.5f, 4.4f, 0.5f, 0.56f, 0.54f, 0f));

        head.addOrReplaceChild("strut_br", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.45f, -0.45f, 0f, 0.9f, 0.9f, 8.2f),
                PartPose.offsetAndRotation(4.5f, 4.4f, 0.5f, 0.56f, -0.54f, 0f));

        return LayerDefinition.create(mesh, 128, 128);
    }

    /**
     * Medium-range hilltop surveillance radar (~3.4 blocks tall, ~2.4 blocks wide sweeping dish):
     * heavy buttressed tower base + twin transceiver pods + 5-segment parabolic lattice reflector +
     * dual-boom feed horn + wide IFF linear array.
     */
    public static LayerDefinition createMediumLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // --- Heavy hilltop foundation & lattice mast ---
        PartDefinition base = root.addOrReplaceChild("base", CubeListBuilder.create()
                // Massive concrete/steel anchor slab
                .texOffs(0, 0).addBox(-8f, -3f, -8f, 16f, 3f, 16f)
                // Heavy armored transceiver bunker cabinet
                .texOffs(0, 20).addBox(-6f, -11f, -6f, 12f, 8f, 12f)
                // Recessed vent grilles & front service doors
                .texOffs(64, 16).addBox(-6.5f, -9.8f, -4f, 1f, 5.5f, 8f)
                .texOffs(64, 16).addBox(5.5f, -9.8f, -4f, 1f, 5.5f, 8f)
                .texOffs(84, 16).addBox(-4f, -10f, 5.6f, 8f, 6f, 1f)
                // Reinforced central mast core + 4 heavy angle-iron corner posts
                .texOffs(48, 32).addBox(-2.5f, -26f, -2.5f, 5f, 15f, 5f)
                .texOffs(64, 32).addBox(-3.4f, -25.5f, -3.4f, 1.4f, 14.5f, 1.4f)
                .texOffs(64, 32).addBox(2.0f, -25.5f, -3.4f, 1.4f, 14.5f, 1.4f)
                .texOffs(64, 32).addBox(-3.4f, -25.5f, 2.0f, 1.4f, 14.5f, 1.4f)
                .texOffs(64, 32).addBox(2.0f, -25.5f, 2.0f, 1.4f, 14.5f, 1.4f)
                // Structural tower collars
                .texOffs(42, 20).addBox(-4f, -15f, -4f, 8f, 1.6f, 8f)
                .texOffs(42, 20).addBox(-4f, -20.5f, -4f, 8f, 1.6f, 8f)
                .texOffs(42, 20).addBox(-4.2f, -26f, -4.2f, 8.4f, 2f, 8.4f),
                PartPose.ZERO);

        // 4 diagonal steel outrigger buttresses anchoring the cabinet to the plinth
        base.addOrReplaceChild("buttress_n", CubeListBuilder.create()
                .texOffs(64, 0).addBox(-1.2f, -6f, -1f, 2.4f, 6.5f, 2f),
                PartPose.offsetAndRotation(0f, -2.5f, -6.5f, 0.35f, 0f, 0f));
        base.addOrReplaceChild("buttress_s", CubeListBuilder.create()
                .texOffs(64, 0).addBox(-1.2f, -6f, -1f, 2.4f, 6.5f, 2f),
                PartPose.offsetAndRotation(0f, -2.5f, 6.5f, -0.35f, 0f, 0f));
        base.addOrReplaceChild("buttress_e", CubeListBuilder.create()
                .texOffs(64, 0).addBox(-1f, -6f, -1.2f, 2f, 6.5f, 2.4f),
                PartPose.offsetAndRotation(6.5f, -2.5f, 0f, 0f, 0f, -0.35f));
        base.addOrReplaceChild("buttress_w", CubeListBuilder.create()
                .texOffs(64, 0).addBox(-1f, -6f, -1.2f, 2f, 6.5f, 2.4f),
                PartPose.offsetAndRotation(-6.5f, -2.5f, 0f, 0f, 0f, 0.35f));

        // --- Heavy rotating azimuth turret at y = -26 ---
        PartDefinition dish = root.addOrReplaceChild("dish", CubeListBuilder.create()
                // Heavy slewing ring drum
                .texOffs(42, 20).addBox(-4.5f, -3.5f, -4.5f, 9f, 3.5f, 9f)
                // Wide dual-trunnion cradle arms
                .texOffs(64, 0).addBox(-6f, -11.5f, -2.5f, 2f, 9f, 5f)
                .texOffs(64, 0).addBox(4f, -11.5f, -2.5f, 2f, 9f, 5f)
                // Twin rear radar transmitter & chiller pods
                .texOffs(0, 40).addBox(-6f, -12.5f, -8.5f, 12f, 7.5f, 6f)
                .texOffs(64, 16).addBox(-5f, -11.5f, -9.3f, 4.5f, 5.5f, 1f)
                .texOffs(64, 16).addBox(0.5f, -11.5f, -9.3f, 4.5f, 5.5f, 1f)
                // Heavy horizontal elevation trunnion axle
                .texOffs(64, 32).addBox(-7f, -10.5f, -1.2f, 14f, 2.4f, 2.4f),
                PartPose.offset(0f, -26f, 0f));

        // --- Skyward-tilted 5-segment curved surveillance array (~8° elevation) ---
        PartDefinition head = dish.addOrReplaceChild("head", CubeListBuilder.create()
                // Center parabolic lattice reflector panel
                .texOffs(0, 64).addBox(-5.5f, -8f, -0.9f, 11f, 16f, 1.8f)
                // Top & bottom heavy edge girders
                .texOffs(64, 48).addBox(-5.5f, -9f, -1.3f, 11f, 1.2f, 2.6f)
                .texOffs(64, 48).addBox(-5.5f, 7.8f, -1.3f, 11f, 1.2f, 2.6f)
                // Rear vertical & horizontal structural truss spine
                .texOffs(64, 32).addBox(-1.5f, -8.5f, -2.8f, 3f, 17f, 2f)
                .texOffs(64, 48).addBox(-11f, -1.2f, -2.6f, 22f, 2.4f, 1.8f)
                // Wide top IFF linear interrogator bar + 3 mounting risers
                .texOffs(64, 48).addBox(-9.5f, -12.8f, -0.8f, 19f, 1.8f, 1.6f)
                .texOffs(64, 32).addBox(-6.5f, -11.2f, -0.6f, 1.2f, 2.6f, 1.2f)
                .texOffs(64, 32).addBox(-0.6f, -11.2f, -0.6f, 1.2f, 2.6f, 1.2f)
                .texOffs(64, 32).addBox(5.3f, -11.2f, -0.6f, 1.2f, 2.6f, 1.2f)
                // Dual red aviation warning beacons
                .texOffs(104, 0).addBox(-9.5f, -14.6f, -0.8f, 1.6f, 1.8f, 1.6f)
                .texOffs(104, 0).addBox(7.9f, -14.6f, -0.8f, 1.6f, 1.8f, 1.6f)
                // High-power microwave feed horn radiator & waveguide
                .texOffs(84, 0).addBox(-1.8f, -2f, 7.6f, 3.6f, 3.2f, 3.2f)
                .texOffs(104, 16).addBox(-1.2f, -1.4f, 6.2f, 2.4f, 2.2f, 1.6f),
                PartPose.offsetAndRotation(0f, -10.5f, 2.4f, 0.14f, 0f, 0f));

        // Inner left & right parabolic wing sections (±12°)
        PartDefinition innerL = head.addOrReplaceChild("inner_left", CubeListBuilder.create()
                .texOffs(28, 64).addBox(-8f, -7.5f, -0.8f, 8f, 15f, 1.6f)
                .texOffs(64, 48).addBox(-8f, -8.5f, -1.1f, 8f, 1.1f, 2.2f)
                .texOffs(64, 48).addBox(-8f, 7.4f, -1.1f, 8f, 1.1f, 2.2f),
                PartPose.offsetAndRotation(-5.3f, 0f, 0f, 0f, 0.21f, 0f));

        PartDefinition innerR = head.addOrReplaceChild("inner_right", CubeListBuilder.create()
                .texOffs(28, 64).addBox(0f, -7.5f, -0.8f, 8f, 15f, 1.6f)
                .texOffs(64, 48).addBox(0f, -8.5f, -1.1f, 8f, 1.1f, 2.2f)
                .texOffs(64, 48).addBox(0f, 7.4f, -1.1f, 8f, 1.1f, 2.2f),
                PartPose.offsetAndRotation(5.3f, 0f, 0f, 0f, -0.21f, 0f));

        // Outer left & right parabolic wing tips (additional ±13° -> deep 25° parabolic curve!)
        innerL.addOrReplaceChild("outer_left", CubeListBuilder.create()
                .texOffs(28, 64).addBox(-7f, -6.5f, -0.7f, 7f, 13f, 1.4f)
                .texOffs(64, 48).addBox(-7f, -7.4f, -1.0f, 7f, 1.0f, 2.0f)
                .texOffs(64, 48).addBox(-7f, 6.4f, -1.0f, 7f, 1.0f, 2.0f)
                .texOffs(64, 48).addBox(-7.6f, -7.4f, -1.0f, 1.0f, 14.8f, 2.0f),
                PartPose.offsetAndRotation(-7.8f, 0f, 0f, 0f, 0.23f, 0f));

        innerR.addOrReplaceChild("outer_right", CubeListBuilder.create()
                .texOffs(28, 64).addBox(0f, -6.5f, -0.7f, 7f, 13f, 1.4f)
                .texOffs(64, 48).addBox(0f, -7.4f, -1.0f, 7f, 1.0f, 2.0f)
                .texOffs(64, 48).addBox(0f, 6.4f, -1.0f, 7f, 1.0f, 2.0f)
                .texOffs(64, 48).addBox(6.6f, -7.4f, -1.0f, 1.0f, 14.8f, 2.0f),
                PartPose.offsetAndRotation(7.8f, 0f, 0f, 0f, -0.23f, 0f));

        // Heavy 4-strut converging feed-horn boom assembly
        head.addOrReplaceChild("boom_tl", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.55f, -0.55f, 0f, 1.1f, 1.1f, 10.6f),
                PartPose.offsetAndRotation(-5.5f, -7.2f, 0.5f, -0.60f, 0.44f, 0f));
        head.addOrReplaceChild("boom_tr", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.55f, -0.55f, 0f, 1.1f, 1.1f, 10.6f),
                PartPose.offsetAndRotation(5.5f, -7.2f, 0.5f, -0.60f, -0.44f, 0f));
        head.addOrReplaceChild("boom_bl", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.55f, -0.55f, 0f, 1.1f, 1.1f, 10.6f),
                PartPose.offsetAndRotation(-5.5f, 6.5f, 0.5f, 0.56f, 0.44f, 0f));
        head.addOrReplaceChild("boom_br", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-0.55f, -0.55f, 0f, 1.1f, 1.1f, 10.6f),
                PartPose.offsetAndRotation(5.5f, 6.5f, 0.5f, 0.56f, -0.44f, 0f));

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(RadarBlockRenderer.RadarRenderState state) {
        super.setupAnim(state);
        this.dish.yRot = state.operational ? state.dishYawRad : 0f;
    }
}
