package com.conasg.modernwarfare.mc.client.uniform;

import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.core.uniform.GoggleFlip;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.client.gun.GunView;
import com.conasg.modernwarfare.mc.uniform.CbrnItem;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.conasg.modernwarfare.mc.uniform.Insignia;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/** How players look in uniform, and how they pull their night vision down and push it up. */
public final class UniformLook {
    private static final RenderStateDataKey<Float> HAND = RenderStateDataKey.create(() -> "modern_warfare hand at goggles");
    private static final float PX = UniformRenderer.PX;

    /** Where the left tube of the goggles is held, from their hinge. */
    private static final Vector3f GRIP = new Vector3f(-1.9f, -2.9f, -2.4f);
    /** The eye, from the neck, and how much smaller players are than their model. */
    private static final float EYE = 3.65f;
    private static final float SIZE = 0.9375f;
    private static final float OUT_OF_SIGHT = 5;
    /** Where the hand comes from, and the elbow stays, before the player's own eyes. */
    private static final Vector3f BELOW = new Vector3f(-0.34f, -0.62f, -0.30f);
    private static final Vector3f ELBOW = new Vector3f(-0.62f, -0.76f, 0.20f);

    private static final Map<Player, Goggles> ALL = new WeakHashMap<>();

    /** Those of one player, and how they were a tick ago. */
    private static final class Goggles {
        private final GoggleFlip flip;
        private double hand;
        private double swing;

        private Goggles(boolean down) {
            flip = new GoggleFlip(down);
            swing = flip.swing();
        }

        private float hand(float partial) {
            return (float) Mth.lerp(partial, hand, flip.hand());
        }

        private float swing(float partial) {
            return (float) Mth.lerp(partial, swing, flip.swing());
        }
    }

    private UniformLook() {
    }

    public static void register() {
        UniformRenderer.register();
        MaskSound.register();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && !mc.isPaused()) {
                mc.level.players().forEach(UniformLook::tick);
            }
        });
    }

    private static void tick(Player player) {
        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!ThermalHelmetItem.isThermalHelmet(helmet)) {
            ALL.remove(player);
            return;
        }
        boolean down = ThermalHelmetItem.isFlippedDown(helmet);
        Goggles goggles = ALL.computeIfAbsent(player, p -> new Goggles(down));
        goggles.hand = goggles.flip.hand();
        goggles.swing = goggles.flip.swing();
        if (goggles.flip.advance(1, down)) {
            player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS,
                    0.45f, down ? 1.40f : 1.75f, false);
        }
    }

    /** Whether somebody looks through night vision goggles. On the way down there is nothing to see yet. */
    public static boolean isNightVisionOn(@Nullable Player player) {
        Goggles goggles = player == null ? null : ALL.get(player);
        return goggles != null && goggles.flip.isAtTheEyes();
    }

    /** Notes what somebody has on. */
    public static void mark(Player player, AvatarRenderState state, float partial) {
        Goggles goggles = ALL.get(player);
        dress(state, Insignia.of(player));
        if (goggles != null) {
            state.setData(UniformRenderer.SWING, goggles.swing(partial));
            state.setData(HAND, goggles.hand(partial));
        }
    }

    /** The same for a body, whose goggles no longer move. */
    public static void dress(AvatarRenderState state, @Nullable Insignia insignia) {
        state.setData(UniformRenderer.INSIGNIA, insignia);
        state.setData(UniformRenderer.SWING, ThermalHelmetItem.isFlippedDown(state.headEquipment) ? 1f : 0f);
        state.setData(HAND, 0f);
        if (UniformItem.isUniform(state.headEquipment)) {
            state.showHat = false; // hair would stick out through it
        }
        if (UniformItem.isUniform(state.chestEquipment)) {
            // Diamond trousers protect as ever, but under the uniform
            CamoPattern pattern = UniformItem.camoOf(state.chestEquipment);
            state.legsEquipment = covered(state.legsEquipment, ModernWarfareRegistries.COMBAT_TROUSERS, pattern);
            state.feetEquipment = covered(state.feetEquipment, ModernWarfareRegistries.COMBAT_BOOTS, pattern);
            // The outer layer of the skin would stick out at the corners
            state.showJacket = false;
            state.showLeftSleeve = false;
            state.showRightSleeve = false;
        }
        if (UniformItem.isUniform(state.legsEquipment)) {
            state.showLeftPants = false;
            state.showRightPants = false;
        }
    }

    private static ItemStack covered(ItemStack worn, UniformItem by, CamoPattern pattern) {
        if (worn.isEmpty() || UniformItem.isUniform(worn)) {
            return worn;
        }
        ItemStack cover = new ItemStack(by);
        cover.set(ModernWarfareRegistries.CAMO, pattern);
        return cover;
    }

    /** The left hand goes up to the goggles, wherever the head looks. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        float hand = state.getDataOrDefault(HAND, 0f);
        if (hand <= 0) {
            return;
        }
        // The game's models have y down and x to the left
        ModelPart head = model.head;
        Vector3f way = grip(state.getDataOrDefault(UniformRenderer.SWING, 0f)).mul(-16, -16, 16)
                .rotateX(head.xRot).rotateY(head.yRot).add(head.x, head.y, head.z).sub(model.leftArm.x, model.leftArm.y, model.leftArm.z).normalize();
        ModelPart arm = model.leftArm;
        arm.xRot = Mth.lerp(hand, arm.xRot, -(float) Math.acos(Math.clamp(way.y, -1f, 1f)));
        arm.yRot = Mth.lerp(hand, arm.yRot, (float) Math.atan2(-way.x, -way.z));
        arm.zRot = Mth.lerp(hand, arm.zRot, 0);
    }

    /** Where the hand holds the goggles, from the neck, in blocks. */
    private static Vector3f grip(float swing) {
        return new Vector3f(GRIP).mul(PX).rotateX((float) Math.toRadians(UniformRenderer.FOLDED * (1 - swing)))
                .add(0, UniformRenderer.HINGE_Y, UniformRenderer.HINGE_Z);
    }

    /** Whether the player's own left hand is busy with the goggles. */
    public static boolean isHandBusy() {
        Goggles goggles = own();
        return goggles != null && goggles.flip.isBusy();
    }

    @Nullable
    private static Goggles own() {
        Player player = Minecraft.getInstance().player;
        return player == null ? null : ALL.get(player);
    }

    /** What the player sees of it themselves. */
    public static void submitOwn(PoseStack pose, SubmitNodeCollector out, int light, float partial, GunView.Arms arms) {
        Goggles goggles = own();
        if (goggles == null || !goggles.flip.isBusy()) {
            return;
        }
        float swing = goggles.swing(partial);
        float hand = goggles.hand(partial);
        Vector3f grip = grip(swing).sub(0, EYE * PX, 0).mul(SIZE);
        // The model of the arm is as long as in a hand, so it has to reach from below
        GunView.reach(pose, arms, HumanoidArm.LEFT, new Vector3f(BELOW).lerp(grip, hand), ELBOW);
        if (!goggles.flip.isAtTheEyes()) {
            pose.pushPose();
            pose.scale(SIZE, SIZE, SIZE);
            // From above with the hand, as they do not show up there before
            pose.translate(0, (-EYE + OUT_OF_SIGHT * (1 - hand)) * PX, 0);
            UniformRenderer.goggles(pose, swing);
            UniformMeshes.get().goggles.submitWhole(pose, out, UniformMeshes.get().paint(CamoPattern.WOODLAND), light);
            pose.popPose();
        }
    }

    public static boolean isOwnArmCovered() {
        Player player = Minecraft.getInstance().player;
        return player != null && UniformItem.isUniform(player.getItemBySlot(EquipmentSlot.CHEST));
    }

    /** The sleeve on the player's own arm, as they see it. */
    public static void submitOwnSleeve(PoseStack pose, SubmitNodeCollector out, int light, ModelPart arm, boolean right) {
        Player player = Minecraft.getInstance().player;
        ItemStack worn = player == null ? ItemStack.EMPTY : player.getItemBySlot(EquipmentSlot.CHEST);
        if (player == null || !UniformItem.isUniform(worn)) {
            return;
        }
        UniformRenderer.on(arm, pose);
        UniformRenderer.sleeve(pose, out, light, UniformItem.camoOf(worn), Insignia.of(player), right,
                Minecraft.getInstance().player.getSkin().model() == PlayerModelType.SLIM, worn.getItem() instanceof CbrnItem, 0, true);
        pose.popPose();
    }
}
