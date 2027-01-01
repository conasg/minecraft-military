package com.conasg.modernwarfare.mc.client.medic;

import com.conasg.modernwarfare.core.medic.Defibrillator;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.client.SightMarks;
import com.conasg.modernwarfare.mc.client.gun.GunTubeLayer;
import com.conasg.modernwarfare.mc.client.gun.GunView;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.medic.DefibrillatorItem;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The defibrillator, a paddle in each hand: in the player's own view, in the hands of others, on the ground, and what its owner
 * reads. Also marks the wounded for those who can help them.
 */
public final class Paddles {

    private static final RenderType PAINT = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/defibrillator.png"));
    private static final RenderStateDataKey<Float> PRESSES = RenderStateDataKey.create(() -> "modern_warfare defibrillator");
    private static final Map<Player, Hands> HANDS = new WeakHashMap<>();
    /** How far away teammates, and whoever holds a defibrillator, are shown the wounded. */
    private static final double TEAM_SEES = 120;
    private static final double MEDIC_SEES = 40;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFB8BDC0;
    private static final int RED = 0xFFFF5A46;
    private static final int GREEN = 0xFF8FE07A;

    /** Whether somebody's paddles are down, and since when. */
    private static final class Hands {
        private boolean used;
        private float shockAt = -100;
    }

    @Nullable
    private static ObjEntityMesh mesh;

    private Paddles() {
    }

    public static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ModernWarfare.id("defibrillator"), Unbaked.CODEC);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof AvatarRenderer<?> player) {
                layers.register(new OtherHand(player));
            }
        });
    }

    private static ObjEntityMesh mesh() {
        if (mesh == null) {
            mesh = ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(), ModernWarfare.id("models/entity/defibrillator.obj"));
        }
        return mesh;
    }

    /** The files may have changed. */
    private static void forget() {
        mesh = null;
    }

    private static boolean holds(Player player) {
        return player.getMainHandItem().getItem() instanceof DefibrillatorItem;
    }

    public static boolean takesBothHands() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && holds(player);
    }

    /** How far they are pressed down, from 0 to 1. */
    private static float press(Player player, float partial) {
        Hands hands = HANDS.computeIfAbsent(player, p -> new Hands());
        float now = player.tickCount + partial;
        boolean uses = player.isUsingItem() && holds(player);
        if (hands.used && !uses) {
            hands.shockAt = now;
        }
        hands.used = uses;
        return (float) Defibrillator.press(uses ? player.getTicksUsingItem() + partial : now - hands.shockAt, !uses);
    }

    // --- The player's own view -------------------------------------------------------------------

    /** @return whether they were drawn, so that nothing else is */
    public static boolean submit(PoseStack pose, SubmitNodeCollector out, int light, float partial, float lowered, GunView.Arms arms) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !holds(player)) {
            return false;
        }
        float press = press(player, partial);
        float shakes = player.isUsingItem() ? 0.0016f * player.getTicksUsingItem() / Defibrillator.CHARGES : 0;
        float now = player.tickCount + partial;
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * Mth.lerp(press, 0.235f, 0.120f) + shakes * Mth.sin(now * 5 + side), Mth.lerp(press, -0.235f, -0.165f) - 0.6f * lowered + shakes * Mth.cos(now * 6),
                    Mth.lerp(press, -0.50f, -0.74f));
            pose.rotate(Axis.YP.rotationDegrees(side * Mth.lerp(press, 24, 8)));
            pose.rotate(Axis.XP.rotationDegrees(Mth.lerp(press, 22, -12)));
            pose.rotate(Axis.ZP.rotationDegrees(side * Mth.lerp(press, -14, -6)));
            mesh().submitWhole(pose, out, PAINT, light);
            GunView.reach(pose, arms, side > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT, new Vector3f(0, -0.005f, 0.012f), new Vector3f(side * 0.25f, -0.50f, 0.85f));
            pose.popPose();
        }
        return true;
    }

    // --- In the hands of others ------------------------------------------------------------------

    public static void mark(Avatar avatar, AvatarRenderState state, float partial) {
        state.setData(PRESSES, avatar instanceof Player player && holds(player) && !avatar.isVisuallySwimming() ? press(player, partial) : null);
    }

    /** Both arms ahead, and then out toward the body in front of them. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        Float press = state.getData(PRESSES);
        if (press == null) {
            return;
        }
        float down = Mth.lerp(press, -0.45f, Math.clamp(model.head.xRot, -0.4f, 0.7f) - 1.50f);
        if (!state.isCrouching) { // they bend down over the body, as far as the game bends whoever crouches
            model.head.y += 4.2f * press;
            model.body.y += 3.2f * press;
            model.body.xRot += 0.5f * press;
            model.rightArm.y += 3.2f * press;
            model.leftArm.y += 3.2f * press;
            model.rightLeg.z += 4 * press;
            model.leftLeg.z += 4 * press;
        }
        model.rightArm.setRotation(down, Mth.lerp(press, -0.10f, -0.22f), 0);
        model.leftArm.setRotation(down, Mth.lerp(press, 0.10f, 0.22f), 0);
    }

    /** The game itself only draws what is in one hand. */
    private static final class OtherHand extends RenderLayer<AvatarRenderState, PlayerModel> {

        OtherHand(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yaw, float pitch) {
            if (state.getData(PRESSES) == null || state.isInvisible) {
                return;
            }
            pose.pushPose();
            GunTubeLayer.toHand(pose, getParentModel(), state, state.mainArm.getOpposite());
            mesh().submitWhole(pose, out, PAINT, light);
            pose.popPose();
        }
    }

    /** What the item's file asks for with the type {@code modern_warfare:defibrillator}. */
    record Unbaked(boolean both) implements NoDataSpecialModelRenderer.Unbaked {
        static final MapCodec<Unbaked> CODEC = Codec.BOOL.optionalFieldOf("both", false).xmap(Unbaked::new, Unbaked::both);

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
            forget();
            return new Held(both);
        }
    }

    private record Held(boolean both) implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
            for (int side = both ? -1 : 1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(0.5f + (both ? 0.08f * side : 0), 0.5f, 0.5f);
                mesh().submitWhole(pose, out, PAINT, light);
                pose.popPose();
            }
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            out.accept(new Vector3f(0.35f, 0.30f, 0.38f));
            out.accept(new Vector3f(0.65f, 0.60f, 0.60f));
        }
    }

    // --- What is read ------------------------------------------------------------------------------

    public static void draw(GuiGraphicsExtractor g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || Wounds.is(player)) {
            return;
        }
        boolean medic = holds(player);
        markWounded(g, mc, player, medic, partial);
        if (!medic) {
            return;
        }
        int shocks = DefibrillatorItem.shocks(player.getMainHandItem());
        boolean works = shocks > 0 || player.hasInfiniteMaterials();
        int x = g.guiWidth() / 2 + 98;
        int y = g.guiHeight() - 20;
        g.text(mc.font, Component.translatable("gui.modern_warfare.defibrillator.shocks", shocks), x, y, shocks <= 2 ? RED : WHITE, true);
        g.text(mc.font, Component.translatable("gui.modern_warfare.defibrillator." + (player.isUsingItem() ? "charging" : works ? "ready" : "empty")), x, y + 10,
                works ? GREEN : GREY, true);
        Player wounded = works ? Wounds.aimedAt(player) : null;
        if (wounded != null) {
            int middle = g.guiWidth() / 2;
            int low = g.guiHeight() / 2 + 18;
            if (player.isUsingItem()) {
                int done = (int) (60 * Math.min(1, (player.getTicksUsingItem() + partial) / Defibrillator.CHARGES));
                g.fill(middle - 30, low + 2, middle + 30, low + 5, 0x90000000);
                g.fill(middle - 30, low + 2, middle - 30 + done, low + 5, GREEN);
            } else {
                g.centeredText(mc.font, Component.translatable("gui.modern_warfare.defibrillator.revive", mc.options.keyUse.getTranslatedKeyMessage(), wounded.getDisplayName()), middle, low, WHITE);
            }
        }
    }

    /** A red cross over each of them, with how long they have and how far away they are. */
    private static void markWounded(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer player, boolean medic, float partial) {
        TeamRecord team = ClientTeamState.team();
        for (Player other : player.level().players()) {
            Wounds.Time time = Wounds.time(other);
            double away = other.distanceTo(player);
            boolean friend = team != null && team.rankOf(other.getUUID()) != null;
            if (other == player || time == null || !(friend ? away < TEAM_SEES : medic && away < MEDIC_SEES)) {
                continue;
            }
            Vec3 at = other.getPosition(partial).add(0, 0.9, 0);
            SightMarks.Spot spot = SightMarks.spot(g, Conv.core(at));
            if (spot == null) {
                continue;
            }
            int colour = (player.tickCount / 8) % 2 == 0 ? 0xFFE23B2E : 0xFFFF6A5C;
            g.fill(spot.x() - 6, spot.y() - 6, spot.x() + 7, spot.y() + 7, 0xB0101214);
            g.fill(spot.x() - 1, spot.y() - 4, spot.x() + 2, spot.y() + 5, colour);
            g.fill(spot.x() - 4, spot.y() - 1, spot.x() + 5, spot.y() + 2, colour);
            g.fill(spot.x() - 6, spot.y() + 8, spot.x() + 7, spot.y() + 9, 0x80000000);
            g.fill(spot.x() - 6, spot.y() + 8, spot.x() - 6 + (int) Math.round(13 * time.left(mc.level.getGameTime() + partial)), spot.y() + 9, WHITE);
            g.centeredText(mc.font, other.getName().getString() + "  " + (int) Math.round(away) + " m", spot.x(), spot.y() + 12, WHITE);
        }
    }
}
