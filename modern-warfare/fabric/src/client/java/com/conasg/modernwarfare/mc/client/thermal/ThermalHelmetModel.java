package com.conasg.modernwarfare.mc.client.thermal;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Faceted tactical FAST ballistic helmet with ARC rails, tactical headset cups, rear counterweight
 * battery pack, front Wilcox shroud, and an articulated dual-tube LWIR thermal goggle assembly
 * that flips cleanly down over the wearer's eyes or up onto the helmet brow.
 */
public final class ThermalHelmetModel extends Model<ThermalHelmetModel.State> {

    /** Pivot angle when goggles are flipped down in front of the eyes. */
    public static final float ANGLE_DOWN_RAD = 0.0f;
    /** Pivot angle when goggles are flipped up and stowed on the upper brow (~-98.5 deg). */
    public static final float ANGLE_UP_RAD = -1.72f;

    public record State(float flipProgress) {
    }

    private final ModelPart head;
    private final ModelPart gogglePivot;

    public ThermalHelmetModel(ModelPart root) {
        super(root, RenderTypes::entityCutout);
        this.head = root.getChild("head");
        this.gogglePivot = this.head.getChild("goggle_pivot");
    }

    public ModelPart head() {
        return head;
    }

    @Override
    public void setupAnim(State state) {
        super.setupAnim(state);
        float t = Math.max(0.0f, Math.min(1.0f, state.flipProgress()));
        // Smoothstep mechanical flip easing
        float eased = t * t * (3.0f - 2.0f * t);
        this.gogglePivot.xRot = ANGLE_UP_RAD + (ANGLE_DOWN_RAD - ANGLE_UP_RAD) * eased;
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Main tactical FAST helmet shell (parented to player head origin: Y=-8 top, Y=0 chin, Z=-4 face)
        CubeListBuilder shell = CubeListBuilder.create()
                // Upper ballistic dome
                .texOffs(0, 0).addBox(-4.6f, -8.8f, -4.6f, 9.2f, 4.8f, 9.2f)
                // Top crown bevel
                .texOffs(0, 16).addBox(-3.8f, -9.35f, -3.8f, 7.6f, 0.7f, 7.6f)
                // Rear occipital ballistic skirt
                .texOffs(40, 0).addBox(-4.5f, -4.2f, 0.4f, 9.0f, 3.4f, 4.2f)
                // Angled front brow rim
                .texOffs(40, 10).addBox(-4.5f, -7.2f, -5.0f, 9.0f, 1.2f, 0.8f)
                // Left & right ARC accessory rails
                .texOffs(0, 32).addBox(-5.05f, -6.5f, -2.6f, 0.6f, 1.4f, 5.4f)
                .texOffs(0, 32).addBox(4.45f, -6.5f, -2.6f, 0.6f, 1.4f, 5.4f)
                // Left & right tactical active ear-pro headset cups
                .texOffs(20, 32).addBox(-5.35f, -4.6f, -1.6f, 1.0f, 3.0f, 3.0f)
                .texOffs(20, 32).addBox(4.35f, -4.6f, -1.6f, 1.0f, 3.0f, 3.0f)
                // Rear battery counterweight pack + status LED
                .texOffs(36, 32).addBox(-2.4f, -5.8f, 4.4f, 4.8f, 2.8f, 1.6f)
                // Front Wilcox NVG shroud mount plate
                .texOffs(56, 32).addBox(-1.4f, -7.6f, -5.3f, 2.8f, 2.2f, 0.8f);

        PartDefinition headPart = root.addOrReplaceChild("head", shell, PartPose.ZERO);

        // Articulated binocular LWIR thermal goggle bridge (pivots on front Wilcox shroud)
        CubeListBuilder goggles = CubeListBuilder.create()
                // Mount arm & horizontal bridge bar
                .texOffs(0, 48).addBox(-0.65f, -0.35f, -1.65f, 1.3f, 2.2f, 1.6f)
                .texOffs(10, 48).addBox(-3.1f, 1.55f, -1.9f, 6.2f, 0.9f, 1.0f)
                // Left & right thermal optical tube housings
                .texOffs(0, 56).addBox(-3.2f, 1.15f, -3.1f, 2.3f, 2.1f, 2.7f)
                .texOffs(0, 56).addBox(0.9f, 1.15f, -3.1f, 2.3f, 2.1f, 2.7f)
                // Coated Germanium objective lens rings (glowing dark emerald/cyan optics)
                .texOffs(20, 56).addBox(-2.95f, 1.40f, -3.45f, 1.8f, 1.6f, 0.5f)
                .texOffs(20, 56).addBox(1.15f, 1.40f, -3.45f, 1.8f, 1.6f, 0.5f)
                // Rubber eyecups facing the wearer's eyes
                .texOffs(32, 56).addBox(-2.85f, 1.45f, -0.45f, 1.6f, 1.5f, 0.7f)
                .texOffs(32, 56).addBox(1.25f, 1.45f, -0.45f, 1.6f, 1.5f, 0.7f);

        headPart.addOrReplaceChild("goggle_pivot", goggles, PartPose.offset(0.0f, -6.4f, -5.2f));

        return LayerDefinition.create(mesh, 128, 128);
    }
}
