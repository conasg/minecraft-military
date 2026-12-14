package com.conasg.modernwarfare.mc.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.jetbrains.annotations.Nullable;

/**
 * Detailed multi-part military airframe models (Cruise Missile, dedicated Multi-Stage Ballistic
 * Missile, and Shahed-style OWA Delta-Wing Strike Drone) using octagonal coaxial cylindrical
 * fuselages, swept aerodynamic wings/fins, intakes/nozzles, and an animated OWA pusher propeller.
 */
public final class MissileModel extends Model<CruiseMissileRenderer.MissileRenderState> {

    private static final float OCT_ROT = (float) (Math.PI / 4.0);

    @Nullable
    private final ModelPart propeller;

    public MissileModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.propeller = root.hasChild("propeller") ? root.getChild("propeller") : null;
    }

    /**
     * Tactical Tomahawk/Storm-Shadow-class cruise missile (128x128 {@code cruise_missile.png}):
     * coaxial octagonal fuselage, 3-tier seeker radome + pitot tip, ventral turbojet air intake,
     * swept mid-body folding wings, cruciform tail fins, and glowing exhaust nozzle.
     */
    public static LayerDefinition createCruiseLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Main cylindrical fuselage (0° prism) + warhead collar + radome nose + exhaust
        CubeListBuilder body = CubeListBuilder.create();
        // Primary hull (z = -12 .. +12, 4x4x24)
        addBedrockBox(body, -2.0f, -2.0f, -12.0f, 4.0f, 4.0f, 24.0f, 0, 0);
        // Forward warhead collar band
        addBedrockBox(body, -2.2f, -2.2f, -11.5f, 4.4f, 4.4f, 3.0f, 32, 32);
        // Tapered 3-tier stealth seeker radome nosecone
        addBedrockBox(body, -1.6f, -1.6f, -15.5f, 3.2f, 3.2f, 3.5f, 0, 32);
        addBedrockBox(body, -1.1f, -1.1f, -18.5f, 2.2f, 2.2f, 3.0f, 0, 32);
        addBedrockBox(body, -0.55f, -0.55f, -20.5f, 1.1f, 1.1f, 2.0f, 0, 48);
        // Ventral turbojet air intake scoop & fairing (underside = negative oy)
        addBedrockBox(body, -1.2f, -3.5f, -1.0f, 2.4f, 1.6f, 8.5f, 0, 64);
        addBedrockBox(body, -0.9f, -3.2f, -2.4f, 1.8f, 1.3f, 1.6f, 0, 64);
        // Rear exhaust nozzle ring + glowing amber thruster core
        addBedrockBox(body, -1.5f, -1.5f, 12.0f, 3.0f, 3.0f, 2.4f, 48, 64);
        addBedrockBox(body, -1.0f, -1.0f, 13.8f, 2.0f, 2.0f, 1.0f, 96, 64);
        // Cruciform rear tail fins
        addBedrockBox(body, -0.4f, 2.0f, 6.0f, 0.8f, 4.2f, 5.5f, 64, 32);
        addBedrockBox(body, -0.4f, -6.2f, 6.0f, 0.8f, 4.2f, 5.5f, 64, 32);
        addBedrockBox(body, 2.0f, -0.4f, 6.0f, 4.2f, 0.8f, 5.5f, 64, 32);
        addBedrockBox(body, -6.2f, -0.4f, 6.0f, 4.2f, 0.8f, 5.5f, 64, 32);
        root.addOrReplaceChild("body", body, PartPose.ZERO);

        // 45°-rotated coaxial octagonal fuselage & radome shell so the missile reads round
        CubeListBuilder bodyDiag = CubeListBuilder.create();
        addBedrockBox(bodyDiag, -2.0f, -2.0f, -12.0f, 4.0f, 4.0f, 24.0f, 0, 0);
        addBedrockBox(bodyDiag, -1.6f, -1.6f, -15.5f, 3.2f, 3.2f, 3.5f, 0, 32);
        addBedrockBox(bodyDiag, -1.1f, -1.1f, -18.5f, 2.2f, 2.2f, 3.0f, 0, 32);
        addBedrockBox(bodyDiag, -1.5f, -1.5f, 12.0f, 3.0f, 3.0f, 2.4f, 48, 64);
        root.addOrReplaceChild("body_diag", bodyDiag, PartPose.rotation(0f, 0f, OCT_ROT));

        // Swept mid-body folding wings (angled ~14° aft for an unmistakable cruise missile silhouette)
        root.addOrReplaceChild("wing_right", CubeListBuilder.create()
                        .texOffs(64, 0).addBox(0f, -0.45f, -2.0f, 10.5f, 0.9f, 4.2f),
                PartPose.offsetAndRotation(1.8f, 0.1f, -4.5f, 0f, -0.24f, 0f));
        root.addOrReplaceChild("wing_left", CubeListBuilder.create()
                        .texOffs(64, 0).addBox(-10.5f, -0.45f, -2.0f, 10.5f, 0.9f, 4.2f),
                PartPose.offsetAndRotation(-1.8f, 0.1f, -4.5f, 0f, 0.24f, 0f));

        return LayerDefinition.create(mesh, 128, 128);
    }

    /**
     * Heavy multi-stage ballistic missile / ICBM (128x128 {@code ballistic_missile.png}):
     * ~2.8 blocks long, coaxial octagonal Stage 1 white/black roll-pattern booster, dark interstage
     * truss ring, olive/gold Stage 2 sustainer, flank conduit raceways, tapered ablative RV
     * nosecone, 4 stabilizer fins, and a flared rocket engine bell with glowing plume core.
     */
    public static LayerDefinition createBallisticLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        CubeListBuilder body = CubeListBuilder.create();
        // Stage 1 heavy booster (z = 0 .. +20, 5.2x5.2x20)
        addBedrockBox(body, -2.6f, -2.6f, 0.0f, 5.2f, 5.2f, 20.0f, 0, 0);
        // Recessed dark interstage separation collar (z = -3 .. 0)
        addBedrockBox(body, -2.2f, -2.2f, -3.0f, 4.4f, 4.4f, 3.0f, 80, 0);
        // Stage 2 olive/gold sustainer (z = -14 .. -3, 4.8x4.8x11)
        addBedrockBox(body, -2.4f, -2.4f, -14.0f, 4.8f, 4.8f, 11.0f, 0, 40);
        // Twin flank avionics conduit raceways along Stage 1 & 2
        addBedrockBox(body, 2.5f, -0.6f, -13.0f, 0.9f, 1.2f, 31.0f, 80, 0);
        addBedrockBox(body, -3.4f, -0.6f, -13.0f, 0.9f, 1.2f, 31.0f, 80, 0);
        // Multi-tier tapered ablative reentry vehicle (RV) nosecone (z = -26 .. -14)
        addBedrockBox(body, -2.0f, -2.0f, -18.0f, 4.0f, 4.0f, 4.0f, 80, 40);
        addBedrockBox(body, -1.4f, -1.4f, -22.0f, 2.8f, 2.8f, 4.0f, 80, 40);
        addBedrockBox(body, -0.8f, -0.8f, -25.0f, 1.6f, 1.6f, 3.0f, 80, 68);
        addBedrockBox(body, -0.45f, -0.45f, -26.8f, 0.9f, 0.9f, 1.8f, 80, 68);
        // Flared rocket engine bell nozzle (z = +20 .. +24) + bright thruster core
        addBedrockBox(body, -2.0f, -2.0f, 20.0f, 4.0f, 4.0f, 1.8f, 48, 76);
        addBedrockBox(body, -2.5f, -2.5f, 21.6f, 5.0f, 5.0f, 2.4f, 48, 76);
        addBedrockBox(body, -1.7f, -1.7f, 23.4f, 3.4f, 3.4f, 1.0f, 92, 84);
        // 4 heavy cruciform tail stabilizer fins (no cruise wings!)
        addBedrockBox(body, -0.45f, 2.6f, 13.0f, 0.9f, 4.8f, 7.0f, 0, 76);
        addBedrockBox(body, -0.45f, -7.4f, 13.0f, 0.9f, 4.8f, 7.0f, 0, 76);
        addBedrockBox(body, 2.6f, -0.45f, 13.0f, 4.8f, 0.9f, 7.0f, 0, 76);
        addBedrockBox(body, -7.4f, -0.45f, 13.0f, 4.8f, 0.9f, 7.0f, 0, 76);
        root.addOrReplaceChild("body", body, PartPose.ZERO);

        // 45°-rotated coaxial octagonal rocket stages & RV cone
        CubeListBuilder bodyDiag = CubeListBuilder.create();
        addBedrockBox(bodyDiag, -2.6f, -2.6f, 0.0f, 5.2f, 5.2f, 20.0f, 0, 0);
        addBedrockBox(bodyDiag, -2.2f, -2.2f, -3.0f, 4.4f, 4.4f, 3.0f, 80, 0);
        addBedrockBox(bodyDiag, -2.4f, -2.4f, -14.0f, 4.8f, 4.8f, 11.0f, 0, 40);
        addBedrockBox(bodyDiag, -2.0f, -2.0f, -18.0f, 4.0f, 4.0f, 4.0f, 80, 40);
        addBedrockBox(bodyDiag, -1.4f, -1.4f, -22.0f, 2.8f, 2.8f, 4.0f, 80, 40);
        addBedrockBox(bodyDiag, -2.5f, -2.5f, 21.6f, 5.0f, 5.0f, 2.4f, 48, 76);
        root.addOrReplaceChild("body_diag", bodyDiag, PartPose.rotation(0f, 0f, OCT_ROT));

        return LayerDefinition.create(mesh, 128, 128);
    }

    /**
     * Shahed-136 OWA swept delta-wing strike drone (128x128 {@code owa_drone.png}):
     * blended cylindrical fuselage, smooth stepped swept delta wings, angled leading-edge strakes,
     * twin vertical wingtip rudders, twin-cylinder rear engine cowling, and animated pusher prop.
     */
    public static LayerDefinition createOwaLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        CubeListBuilder body = CubeListBuilder.create();
        // Central blended cylindrical fuselage (z = -13 .. +8)
        addBedrockBox(body, -2.2f, 0.8f, -13.0f, 4.4f, 4.0f, 21.0f, 0, 0);
        // Dorsal avionics spine fairing
        addBedrockBox(body, -1.3f, 4.5f, -9.0f, 2.6f, 1.0f, 14.0f, 0, 64);
        // Tapered carbon warhead nosecone
        addBedrockBox(body, -1.7f, 1.3f, -17.0f, 3.4f, 3.0f, 4.0f, 80, 0);
        addBedrockBox(body, -1.1f, 1.9f, -19.8f, 2.2f, 2.0f, 2.8f, 80, 0);
        // Smooth stepped swept delta-wing planform (trailing edge at z = +6.5)
        addBedrockBox(body, -5.5f, 2.2f, -11.5f, 11.0f, 1.1f, 4.5f, 0, 0);
        addBedrockBox(body, -9.5f, 2.2f, -7.0f, 19.0f, 1.1f, 4.5f, 0, 0);
        addBedrockBox(body, -13.5f, 2.2f, -2.5f, 27.0f, 1.1f, 4.5f, 0, 0);
        addBedrockBox(body, -16.5f, 2.2f, 2.0f, 33.0f, 1.1f, 4.5f, 0, 0);
        // Wingtip vertical endplate stabilizers (extend above & slightly below wingtip)
        addBedrockBox(body, -17.2f, 0.4f, 1.2f, 1.0f, 6.2f, 5.6f, 80, 32);
        addBedrockBox(body, 16.2f, 0.4f, 1.2f, 1.0f, 6.2f, 5.6f, 80, 32);
        addBedrockBox(body, -17.2f, 5.6f, 3.0f, 1.0f, 2.0f, 3.8f, 80, 32);
        addBedrockBox(body, 16.2f, 5.6f, 3.0f, 1.0f, 2.0f, 3.8f, 80, 32);
        // Rear twin-cylinder MD-550 pusher engine cowling & horizontal cylinder heads
        addBedrockBox(body, -1.8f, 1.2f, 8.0f, 3.6f, 3.2f, 2.8f, 64, 64);
        addBedrockBox(body, -3.4f, 2.0f, 8.4f, 6.8f, 1.6f, 1.8f, 64, 64);
        root.addOrReplaceChild("body", body, PartPose.ZERO);

        // Angled dark leading-edge sweep strips so the delta outline reads razor-clean
        root.addOrReplaceChild("leading_right", CubeListBuilder.create()
                        .texOffs(80, 0).addBox(-0.6f, -0.6f, 0f, 1.2f, 1.2f, 20.5f),
                PartPose.offsetAndRotation(2.2f, -2.75f, -12.5f, 0f, 0.64f, 0f));
        root.addOrReplaceChild("leading_left", CubeListBuilder.create()
                        .texOffs(80, 0).addBox(-0.6f, -0.6f, 0f, 1.2f, 1.2f, 20.5f),
                PartPose.offsetAndRotation(-2.2f, -2.75f, -12.5f, 0f, -0.64f, 0f));

        // Animated 2-blade pusher propeller pivoted at the engine hub (y = -2.8 in model space, z = 11.2)
        root.addOrReplaceChild("propeller", CubeListBuilder.create()
                        // Hub spinner cone
                        .texOffs(64, 96).addBox(-0.85f, -0.85f, -0.6f, 1.7f, 1.7f, 1.8f)
                        // Twin yellow-tipped propeller blades
                        .texOffs(0, 96).addBox(-5.2f, -0.55f, 0.0f, 10.4f, 1.1f, 0.45f),
                PartPose.offset(0f, -2.8f, 11.2f));

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(CruiseMissileRenderer.MissileRenderState state) {
        super.setupAnim(state);
        if (this.propeller != null) {
            this.propeller.zRot = state.propSpinRad;
        }
    }

    static void addBedrockBox(CubeListBuilder builder, float ox, float oy, float oz,
                              float sx, float sy, float sz, int u, int v) {
        builder.texOffs(u, v).addBox(ox, -(oy + sy), oz, sx, sy, sz);
    }
}
