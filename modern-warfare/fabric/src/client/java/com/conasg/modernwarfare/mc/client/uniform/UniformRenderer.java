package com.conasg.modernwarfare.mc.client.uniform;

import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.client.FpvPilotLayer;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.conasg.modernwarfare.mc.uniform.CbrnItem;
import com.conasg.modernwarfare.mc.uniform.Insignia;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Draws uniforms on whoever wears them. */
public final class UniformRenderer implements ArmorRenderer {
    static final float PX = 1 / 16f;
    /** The goggles' hinge on the head and how far they fold up, as in {@code build_uniform.py}. */
    static final float HINGE_Y = 6.6f * PX;
    static final float HINGE_Z = -5.35f * PX;
    static final float FOLDED = 98;

    static final RenderStateDataKey<Insignia> INSIGNIA = RenderStateDataKey.create(() -> "modern_warfare insignia");
    static final RenderStateDataKey<Float> SWING = RenderStateDataKey.create(() -> "modern_warfare goggles");
    /** Of an arm 3 instead of 4 wide. */
    private static final float SLIM = 0.784f;

    public static void register() {
        ArmorRenderer.register(new UniformRenderer(), ModernWarfareRegistries.COMBAT_HELMET, ModernWarfareRegistries.THERMAL_HELMET,
                ModernWarfareRegistries.BODY_ARMOUR, ModernWarfareRegistries.COMBAT_TROUSERS, ModernWarfareRegistries.COMBAT_BOOTS,
                IndustrialMachines.CAMO_CBRN_HELMET, IndustrialMachines.CAMO_CBRN_CHESTPLATE, IndustrialMachines.CAMO_CBRN_LEGGINGS, IndustrialMachines.CAMO_CBRN_BOOTS);
    }

    @Override
    public void render(PoseStack pose, SubmitNodeCollector out, ItemStack stack, HumanoidRenderState state, EquipmentSlot slot, int light,
                       HumanoidModel<HumanoidRenderState> body) {
        UniformMeshes meshes = UniformMeshes.get();
        CamoPattern pattern = UniformItem.camoOf(stack);
        RenderType paint = meshes.paint(pattern);
        Insignia insignia = state.getData(INSIGNIA);
        boolean suit = stack.getItem() instanceof CbrnItem;
        switch (slot) {
            case HEAD -> {
                on(body.head, pose);
                meshes.helmet.submit(pose, out, paint, light);
                if (insignia != null && insignia.isInTeam()) {
                    meshes.helmetTape.submitTinted(pose, out, paint, light, insignia.colour());
                }
                if (suit) {
                    meshes.hood.submit(pose, out, paint, light);
                    meshes.respirator.submit(pose, out, paint, light);
                }
                if (stack.getItem() instanceof ThermalHelmetItem) {
                    meshes.mount.submit(pose, out, paint, light);
                    if (!state.getDataOrDefault(FpvPilotLayer.PILOTING, false)) {
                        goggles(pose, state.getDataOrDefault(SWING, ThermalHelmetItem.isFlippedDown(stack) ? 1f : 0f));
                        meshes.goggles.submit(pose, out, paint, light);
                    }
                }
                pose.popPose();
            }
            case CHEST -> {
                on(body.body, pose);
                meshes.vest.submit(pose, out, paint, light);
                if (suit) {
                    meshes.hem.submit(pose, out, paint, light);
                }
                TeamRank rank = insignia == null || !insignia.isInTeam() ? null : insignia.rank();
                if (rank != null) {
                    Patches.submitRank(pose, out, light, rank, pattern);
                }
                if (insignia != null && insignia.radio() && !insignia.parachute()) { // the pack is in its place
                    meshes.radio.submit(pose, out, paint, light);
                }
                pose.popPose();
                boolean slim = state instanceof AvatarRenderState avatar && avatar.skin.model() == PlayerModelType.SLIM;
                double distance = Math.sqrt(state.distanceToCameraSq);
                for (boolean right : new boolean[]{true, false}) {
                    on(right ? body.rightArm : body.leftArm, pose);
                    sleeve(pose, out, light, pattern, insignia, right, slim, suit, distance, false);
                    pose.popPose();
                }
            }
            case LEGS -> pair(meshes.legs, pose, out, light, paint, body);
            case FEET -> pair(suit ? meshes.overboots : meshes.boots, pose, out, light, paint, body);
            default -> {
            }
        }
    }

    /** One sleeve with its tape and flag, on an arm that the pose is already at. */
    static void sleeve(PoseStack pose, SubmitNodeCollector out, int light, CamoPattern pattern, @Nullable Insignia insignia, boolean right, boolean slim,
                       boolean gloved, double distance, boolean ownEyes) {
        UniformMeshes meshes = UniformMeshes.get();
        RenderType paint = meshes.paint(pattern);
        if (slim) {
            // The outer half of the arm is narrower. Its middle lies half a dot further in
            int side = right ? 1 : -1;
            pose.translate(side * 0.5f * PX, 0, 0);
            pose.scale(SLIM, 1, 1);
            pose.translate(-side * PX, 0, 0);
        }
        if (ownEyes) {
            meshes.sleeves.of(right).submitWhole(pose, out, paint, light);
            if (gloved) {
                meshes.gloves.of(right).submitWhole(pose, out, paint, light);
            }
        } else {
            meshes.sleeves.of(right).submit(pose, out, paint, light);
            if (gloved) {
                meshes.gloves.of(right).submit(pose, out, paint, light);
            }
        }
        if (insignia != null && insignia.isInTeam()) {
            meshes.sleeveTapes.of(right).submitTinted(pose, out, paint, light, insignia.colour());
            Patches.submitFlag(pose, out, light, insignia.team(), right, distance);
        }
    }

    /** Moves from the head to the goggles on their hinge. */
    static void goggles(PoseStack pose, float swing) {
        pose.translate(0, HINGE_Y, HINGE_Z);
        pose.rotate(Axis.XP.rotationDegrees(FOLDED * (1 - swing)));
    }

    private static void pair(UniformMeshes.Pair pair, PoseStack pose, SubmitNodeCollector out, int light, RenderType paint,
                             HumanoidModel<HumanoidRenderState> body) {
        for (boolean right : new boolean[]{true, false}) {
            on(right ? body.rightLeg : body.leftLeg, pose);
            pair.of(right).submit(pose, out, paint, light);
            pose.popPose();
        }
    }

    /** Goes to a limb. The game's models hang upside down and mirrored, ours stand upright. */
    static void on(ModelPart limb, PoseStack pose) {
        pose.pushPose();
        limb.translateAndRotate(pose);
        pose.rotate(Axis.ZP.rotationDegrees(180));
    }
}
