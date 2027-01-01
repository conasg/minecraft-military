package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.DroneType;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Detailed tactical carbon-fiber X-frame FPV quadcopter (128x128 {@code drone.png}) with 45°
 * angled arms, copper-wound brushless motor bells, counter-rotating 2-blade propellers, top LiPo
 * battery pack, front FPV camera, rear VTX antenna, and role-specific payloads (EO/IR recon
 * gimbal, contact-fuzed RPG/HE strike warhead, or droppable belly bomblet).
 */
public final class DroneModel extends Model<DroneRenderer.DroneRenderState> {

    private final ModelPart[] rotors;
    private final ModelPart payloadSurveillance;
    private final ModelPart payloadStrike;
    /** How high a bomber stands on its longer legs, in blocks, so that there is room under its belly. */
    static final float LEGS = 0.2f;
    /** Where the holder under a bomber ends, in blocks above the drone's own bottom. */
    static final float HOLDER = 0.025f;

    private final ModelPart payloadBomber;
    private final ModelPart bomberFrame;

    public DroneModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        ModelPart body = root.getChild("body");
        this.rotors = new ModelPart[] {
                body.getChild("rotor_fl"),
                body.getChild("rotor_fr"),
                body.getChild("rotor_bl"),
                body.getChild("rotor_br")
        };
        this.payloadSurveillance = body.getChild("payload_surveillance");
        this.payloadStrike = body.getChild("payload_strike");
        this.payloadBomber = body.getChild("payload_bomber");
        this.bomberFrame = body.getChild("bomber_frame");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        CubeListBuilder bodyBuilder = CubeListBuilder.create();
        // Double-deck carbon-fiber central frame & electronics stack
        addBedrockBox(bodyBuilder, -2.4f, 1.2f, -3.2f, 4.8f, 0.8f, 6.4f, 0, 0);
        addBedrockBox(bodyBuilder, -2.2f, 2.7f, -2.8f, 4.4f, 0.7f, 5.6f, 0, 0);
        // 4 aluminum standoffs between decks
        addBedrockBox(bodyBuilder, -2.0f, 2.0f, -2.5f, 0.6f, 0.7f, 0.6f, 0, 96);
        addBedrockBox(bodyBuilder, 1.4f, 2.0f, -2.5f, 0.6f, 0.7f, 0.6f, 0, 96);
        addBedrockBox(bodyBuilder, -2.0f, 2.0f, 1.9f, 0.6f, 0.7f, 0.6f, 0, 96);
        addBedrockBox(bodyBuilder, 1.4f, 2.0f, 1.9f, 0.6f, 0.7f, 0.6f, 0, 96);
        // Flight controller / ESC core
        addBedrockBox(bodyBuilder, -1.6f, 2.0f, -1.8f, 3.2f, 0.7f, 3.6f, 0, 32);
        // Top-mounted LiPo battery pack (black wrap + yellow label)
        addBedrockBox(bodyBuilder, -1.8f, 3.4f, -2.2f, 3.6f, 1.5f, 4.6f, 64, 0);
        // Front armored FPV camera cage + bright cyan optical lens (front = -Z)
        addBedrockBox(bodyBuilder, -1.3f, 1.9f, -4.0f, 2.6f, 1.6f, 1.2f, 0, 0);
        addBedrockBox(bodyBuilder, -0.75f, 2.2f, -4.35f, 1.5f, 1.0f, 0.5f, 96, 32);
        // Rear VTX cloverleaf antenna mast & tip
        addBedrockBox(bodyBuilder, -0.3f, 3.2f, 2.6f, 0.6f, 3.0f, 0.6f, 0, 96);
        addBedrockBox(bodyBuilder, -0.75f, 5.9f, 2.15f, 1.5f, 1.1f, 1.5f, 32, 96);
        // Rear navigation LEDs (green left, red right)
        addBedrockBox(bodyBuilder, -2.0f, 1.8f, 3.1f, 0.8f, 0.6f, 0.4f, 64, 96);
        addBedrockBox(bodyBuilder, 1.2f, 1.8f, 3.1f, 0.8f, 0.6f, 0.4f, 96, 96);
        // 4 brushless motor bells + landing skid pads at the 4 corners (±5.6, ±5.6)
        addMotorBell(bodyBuilder, -5.6f, -5.6f);
        addMotorBell(bodyBuilder, 5.6f, -5.6f);
        addMotorBell(bodyBuilder, -5.6f, 5.6f);
        addMotorBell(bodyBuilder, 5.6f, 5.6f);

        PartDefinition body = root.addOrReplaceChild("body", bodyBuilder, PartPose.ZERO);

        // Two continuous 45°-angled carbon-fiber X-frame spars connecting opposing motors
        body.addOrReplaceChild("x_arm_a", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-0.65f, -0.45f, -8.2f, 1.3f, 0.9f, 16.4f),
                PartPose.offsetAndRotation(0f, -1.65f, 0f, 0f, (float) (Math.PI / 4.0), 0f));
        body.addOrReplaceChild("x_arm_b", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-0.65f, -0.45f, -8.2f, 1.3f, 0.9f, 16.4f),
                PartPose.offsetAndRotation(0f, -1.65f, 0f, 0f, (float) (-Math.PI / 4.0), 0f));

        // 4 spinning 2-blade propellers positioned cleanly above each brushless motor bell
        addRotor(body, "rotor_fl", -5.6f, 3.15f, -5.6f);
        addRotor(body, "rotor_fr", 5.6f, 3.15f, -5.6f);
        addRotor(body, "rotor_bl", -5.6f, 3.15f, 5.6f);
        addRotor(body, "rotor_br", 5.6f, 3.15f, 5.6f);

        // --- Role-specific underbelly payloads (toggled in setupAnim) ---
        // 1. Surveillance: stabilized EO/IR spherical optical gimbal pod beneath belly
        CubeListBuilder surv = CubeListBuilder.create();
        addBedrockBox(surv, -1.4f, -0.6f, -2.0f, 2.8f, 1.8f, 2.8f, 0, 0);
        addBedrockBox(surv, -0.9f, -0.3f, -2.35f, 1.8f, 1.2f, 0.5f, 96, 32);
        body.addOrReplaceChild("payload_surveillance", surv, PartPose.ZERO);

        // 2. Strike (kamikaze): forward-slung olive/red HE warhead + twin copper contact-fuze prongs
        CubeListBuilder strike = CubeListBuilder.create();
        addBedrockBox(strike, -1.35f, -1.1f, -4.6f, 2.7f, 2.2f, 6.2f, 0, 64);
        addBedrockBox(strike, -0.95f, -0.7f, -6.2f, 1.9f, 1.4f, 1.6f, 0, 64);
        // Twin protruding copper impact-fuze wire prongs
        addBedrockBox(strike, -0.7f, -0.15f, -7.6f, 0.3f, 0.3f, 1.6f, 32, 96);
        addBedrockBox(strike, 0.4f, -0.15f, -7.6f, 0.3f, 0.3f, 1.6f, 32, 96);
        body.addOrReplaceChild("payload_strike", strike, PartPose.ZERO);

        // 3. Bomber: longer legs and a holder, and the orange-banded bomblet. PayloadMeshes draws whatever else it carries
        CubeListBuilder frame = CubeListBuilder.create();
        addBedrockBox(frame, -1.2f, 0.4f, -1.2f, 2.4f, 0.8f, 2.4f, 0, 0);
        for (int side = -1; side <= 1; side += 2) {
            for (int end = -1; end <= 1; end += 2) {
                addBedrockBox(frame, side * 5.6f - 0.3f, -16 * LEGS, end * 5.6f - 0.3f, 0.6f, 16 * LEGS, 0.6f, 0, 0);
            }
            addBedrockBox(frame, side * 5.6f - 0.35f, -16 * LEGS, -6.6f, 0.7f, 0.5f, 13.2f, 0, 0);
        }
        body.addOrReplaceChild("bomber_frame", frame, PartPose.ZERO);
        CubeListBuilder bomber = CubeListBuilder.create();
        addBedrockBox(bomber, -1.1f, -2.2f, -1.1f, 2.2f, 2.6f, 2.2f, 64, 64);
        addBedrockBox(bomber, -0.65f, -2.8f, -0.65f, 1.3f, 0.7f, 1.3f, 0, 96);
        body.addOrReplaceChild("payload_bomber", bomber, PartPose.ZERO);

        return LayerDefinition.create(mesh, 128, 128);
    }

    private static void addMotorBell(CubeListBuilder builder, float cx, float cz) {
        // Cylindrical brushless motor bell (copper stator visible around middle)
        addBedrockBox(builder, cx - 1.0f, 1.7f, cz - 1.0f, 2.0f, 1.3f, 2.0f, 0, 32);
        // Short landing foot pad under each motor arm
        addBedrockBox(builder, cx - 0.55f, 0.0f, cz - 0.55f, 1.1f, 1.3f, 1.1f, 0, 0);
    }

    private static void addRotor(PartDefinition body, String name, float px, float py, float pz) {
        CubeListBuilder rotor = CubeListBuilder.create();
        // Central metallic spinner nut
        rotor.texOffs(0, 96).addBox(-0.55f, -0.45f, -0.55f, 1.1f, 0.65f, 1.1f);
        // Real slim aerodynamic 2-blade propeller (crossed thin twin blades — no solid black block!)
        rotor.texOffs(40, 32).addBox(-3.9f, -0.22f, -0.48f, 7.8f, 0.25f, 0.96f);
        rotor.texOffs(40, 32).addBox(-0.48f, -0.20f, -3.9f, 0.96f, 0.25f, 7.8f);
        body.addOrReplaceChild(name, rotor, PartPose.offset(px, -py, pz));
    }

    @Override
    public void setupAnim(DroneRenderer.DroneRenderState state) {
        super.setupAnim(state);
        payloadSurveillance.visible = state.droneType == DroneType.SURVEILLANCE;
        payloadStrike.visible = state.droneType == DroneType.STRIKE;
        payloadBomber.visible = state.droneType == DroneType.BOMBER && state.payload == DronePayload.BOMBLET;
        bomberFrame.visible = state.droneType == DroneType.BOMBER;

        if (state.spool <= 0.02f) {
            return;
        }
        for (int i = 0; i < rotors.length; i++) {
            float dir = (i % 2 == 0) ? 1f : -1f;
            rotors[i].yRot = state.rotorSpinRad * dir + i;
        }
    }

    private static void addBedrockBox(CubeListBuilder builder, float ox, float oy, float oz,
                                      float sx, float sy, float sz, int u, int v) {
        builder.texOffs(u, v).addBox(ox, -(oy + sy), oz, sx, sy, sz);
    }
}
