package com.conasg.modernwarfare.mc.client.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.client.body.BodyView;
import com.conasg.modernwarfare.mc.client.mixin.LivingEntityAccessor;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.RagdollPayloads;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws people who fell over as the server says they lie, one tick behind, so that there is always a next pose to move toward.
 * For the player it is also where they are and what they see: their eyes go along with their head.
 */
public final class RagdollView {

    private record Drawn(BodyPose pose, float weight, boolean own, boolean flat) {
    }

    private static final RenderStateDataKey<Drawn> DRAWN = RenderStateDataKey.create(() -> ModernWarfare.id("ragdoll").toString());
    /** Ticks in which they go over from how the game draws them, and back. */
    private static final int COMES = 2;
    private static final int GOES = 7;
    /** Ticks without news after which somebody must be up again. */
    private static final int FORGET = 60;
    /** More poses than this in waiting came late, and are caught up on. */
    private static final int WAITING = 3;
    /** How fast the eyes follow the head. Just as fast would make people sick. */
    private static final float EYES_FOLLOW = 15;
    private static final Map<Integer, Fallen> ALL = new HashMap<>();

    private static final class Fallen {
        private final ArrayDeque<RagdollPayloads.Lies> waiting = new ArrayDeque<>();
        private BodyPose before;
        private BodyPose now;
        private Vec3 root;
        private int age;
        private int quiet;
        private int leaving = -1;
        /** Whether they lay on the ground when they were hit. */
        private boolean lay;
        private RagdollPayloads.@Nullable Up up;
        @Nullable
        private Player who;

        private Fallen(RagdollPayloads.Lies first) {
            before = first.pose();
            now = first.pose();
            root = first.root();
        }

        private BodyPose pose(float partial) {
            return before.lerp(now, partial);
        }

        /** Whether the game's own pose, which they come from or go back to, is the one for crawling. */
        private boolean isFlat() {
            return leaving < 0 ? lay && age <= COMES : up != null && up.lie();
        }

        private float weight(float partial) {
            float in = Math.min(1, (age + partial) / COMES);
            return leaving < 0 ? in : Mth.smoothstep(Math.clamp(1 - (leaving + partial) / GOES, 0, 1));
        }
    }

    /** What somebody wore while they were alive. When they die the game drops it all, and their body would lie there bare. */
    private record Worn(ItemStack head, ItemStack chest, ItemStack legs, ItemStack feet) {
    }

    private static final Map<Player, Worn> WORN = new WeakHashMap<>();
    private static final Quaternionf eyes = new Quaternionf();
    private static long eyesAt;

    private RagdollView() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RagdollPayloads.Lies.TYPE, (p, ctx) -> {
            Fallen known = ALL.get(p.player());
            if (known == null || known.leaving >= 0) {
                known = new Fallen(p);
                known.lay = ctx.player().level().getEntity(p.player()) instanceof Player player && player.getSwimAmount(1) > 0.5f;
                ALL.put(p.player(), known);
                if (ctx.player().getId() == p.player()) {
                    eyesAt = 0;
                }
            }
            known.quiet = 0;
            known.waiting.add(p);
            if (ctx.player().level().getEntity(p.player()) instanceof Player player) {
                Ragdolls.mark(player, true);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(RagdollPayloads.Up.TYPE, (p, ctx) -> {
            Fallen known = ALL.get(p.player());
            if (known != null) {
                known.up = p;
            } else if (ctx.player().level().getEntity(p.player()) instanceof Player player) {
                Ragdolls.mark(player, false);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(RagdollView::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            ALL.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        for (Player player : mc.level.players()) {
            if (player.isAlive()) {
                WORN.put(player, new Worn(player.getItemBySlot(EquipmentSlot.HEAD), player.getItemBySlot(EquipmentSlot.CHEST),
                        player.getItemBySlot(EquipmentSlot.LEGS), player.getItemBySlot(EquipmentSlot.FEET)));
            }
        }
        for (Iterator<Map.Entry<Integer, Fallen>> all = ALL.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Integer, Fallen> entry = all.next();
            Fallen f = entry.getValue();
            Player player = mc.level.getEntity(entry.getKey()) instanceof Player p ? p : null;
            if (f.who != null && player != null && f.who != player) { // back to life, as somebody new
                all.remove();
                continue;
            }
            f.who = player;
            f.age++;
            f.before = f.now;
            while (f.waiting.size() > WAITING) {
                f.waiting.poll();
            }
            RagdollPayloads.Lies next = f.waiting.poll();
            if (next != null) {
                f.now = next.pose();
                f.root = next.root();
            } else if (f.leaving >= 0) {
                f.leaving++;
            } else if (f.up != null) {
                f.leaving = 0;
                if (player != null) {
                    rise(player, f.up);
                }
            } else {
                f.quiet++;
            }
            if (player instanceof LivingEntityAccessor game) {
                // To the game they crawl while they are down, and it takes longer to forget that than they take to stand
                float flat = f.isFlat() ? 1 : 0;
                game.modernWarfare$setFlat(flat);
                game.modernWarfare$setFlatBefore(flat);
            }
            if (player == null || f.leaving > GOES || f.quiet > FORGET) {
                if (player != null) {
                    Ragdolls.mark(player, false);
                }
                all.remove();
            } else if (f.leaving < 0) {
                Ragdolls.mark(player, true);
                if (player == mc.player) {
                    player.setPos(f.root);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.resetFallDistance();
                    if (mc.options.getCameraType().isFirstPerson() && player.isAlive()) {
                        face(player, f.now);
                    }
                }
            }
        }
    }

    /** Back on their feet, from here on their own game moves them again. */
    private static void rise(Player player, RagdollPayloads.Up up) {
        Ragdolls.mark(player, false);
        if (!player.isAlive()) {
            return;
        }
        player.yBodyRot = up.yaw();
        player.yBodyRotO = up.yaw();
        if (player instanceof LocalPlayer) {
            player.setPos(up.at());
            player.setOldPosAndRot();
            player.setDeltaMovement(Vec3.ZERO);
            Lying.want(player, up.lie());
        }
    }

    /** Through their own eyes they look wherever the head does, so that they still do once they stand. */
    private static void face(Player player, BodyPose pose) {
        com.conasg.modernwarfare.core.math.Vec3 ahead = pose.turn(BodyPart.HEAD).rotate(new com.conasg.modernwarfare.core.math.Vec3(0, 0, 1));
        float yaw = (float) -Math.toDegrees(Math.atan2(ahead.x(), ahead.z()));
        player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * Math.clamp((float) ahead.horizontalLength() * 1.5f - 0.5f, 0, 1));
        player.setXRot((float) -Math.toDegrees(Math.asin(Math.clamp(ahead.y(), -1, 1))));
    }

    /** Whether the player themself is off their feet. */
    public static boolean isOwn() {
        return Ragdolls.is(Minecraft.getInstance().player);
    }

    /** They see their own arms and legs fly past. */
    public static boolean showsOwnBody() {
        LocalPlayer player = Minecraft.getInstance().player;
        Fallen f = player == null ? null : ALL.get(player.getId());
        return f != null && f.leaving < 0 && f.age > 0;
    }

    // --- The eyes ------------------------------------------------------------------------------

    /** What the camera needs: where the eyes are, how they are turned, and how much that counts. */
    public record Eyes(Vec3 at, Vec3 middle, Quaternionf turn, float weight) {
    }

    @Nullable
    public static Eyes eyes(LocalPlayer player, float partial, Quaternionf usual) {
        Fallen f = ALL.get(player.getId());
        if (f == null) {
            return null;
        }
        BodyPose pose = f.pose(partial);
        Quaternionf head = turn(pose.turn(BodyPart.HEAD)).rotateY(Mth.PI);
        long clock = System.nanoTime();
        if (eyesAt == 0) {
            eyes.set(usual);
        } else {
            eyes.slerp(head, 1 - (float) Math.exp(-(clock - eyesAt) * 1e-9 * EYES_FOLLOW));
        }
        eyesAt = clock;
        com.conasg.modernwarfare.core.math.Vec3 at = pose.place(BodyPart.HEAD, new com.conasg.modernwarfare.core.math.Vec3(0, 0.04, 0.10));
        return new Eyes(Conv.mc(at), Conv.mc(pose.at(BodyPart.TORSO)), new Quaternionf(eyes), f.weight(partial));
    }

    /**
     * How high above their feet the game should have the eyes of somebody who fell. By itself it would lower them to the
     * ground, and raise them again only after they stand. 0 leaves that to the game.
     */
    public static float eyeHeight(LocalPlayer player, float before) {
        Fallen f = ALL.get(player.getId());
        if (f == null || player.isPassenger()) {
            return 0;
        }
        return f.leaving < 0 && f.age <= COMES ? before : player.getEyeHeight(f.isFlat() ? Pose.SWIMMING : Pose.STANDING);
    }

    // --- The body ------------------------------------------------------------------------------

    public static void mark(Avatar avatar, AvatarRenderState state, float partial) {
        Fallen f = avatar instanceof Player ? ALL.get(avatar.getId()) : null;
        if (f == null) {
            state.setData(DRAWN, null);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean own = avatar == mc.player && mc.options.getCameraType().isFirstPerson();
        state.setData(DRAWN, new Drawn(f.pose(partial), f.weight(partial), own, f.isFlat()));
        state.swimAmount = f.isFlat() ? 1 : 0;
        state.isCrouching = false;
        state.isVisuallySwimming = f.isFlat();
        state.isFallFlying = false;
        state.deathTime = 0;
        state.pose = f.isFlat() ? Pose.SWIMMING : Pose.STANDING;
        Worn worn = avatar instanceof Player player && !player.isAlive() ? WORN.get(player) : null;
        BodyEntity body = BodyView.of(avatar);
        if (body != null) { // somebody may have taken something off it already
            worn = new Worn(body.worn(EquipmentSlot.HEAD), body.worn(EquipmentSlot.CHEST), body.worn(EquipmentSlot.LEGS), body.worn(EquipmentSlot.FEET));
        }
        if (worn != null) {
            state.headEquipment = worn.head;
            state.chestEquipment = worn.chest;
            state.legsEquipment = worn.legs;
            state.feetEquipment = worn.feet;
        }
        if (own) {
            state.nameTag = null;
            state.headEquipment = ItemStack.EMPTY;
        }
    }

    /** The same for the body somebody left behind. */
    public static void lay(AvatarRenderState state, BodyPose pose) {
        state.setData(DRAWN, new Drawn(pose, 1, false, false));
        state.swimAmount = 0;
        state.isCrouching = false;
        state.isVisuallySwimming = false;
        state.isFallFlying = false;
        state.deathTime = 0;
        state.pose = Pose.STANDING;
    }

    /** Puts every part of the model where the body has it. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        Drawn drawn = state.getData(DRAWN);
        model.head.visible = drawn == null || !drawn.own; // their own eyes are inside it
        if (drawn == null) {
            return;
        }
        // The game turns the model round, lays it down if they crawl, stands it on its head and makes it a little smaller.
        // All of that is undone here
        Quaternionf laid = new Quaternionf().rotationY((float) Math.toRadians(180 - state.bodyRot)).rotateX(drawn.flat ? -Mth.HALF_PI : 0).invert();
        Vector3f shifted = drawn.flat ? new Vector3f(0, -1, 0.3f) : new Vector3f();
        Quaternionf head = new Quaternionf().rotationZ(-Mth.PI);
        Quaternionf back = new Quaternionf(head).mul(laid);
        for (BodyPart part : BodyPart.values()) {
            ModelPart drawnPart = switch (part) {
                case TORSO -> model.body;
                case HEAD -> model.head;
                case RIGHT_ARM -> model.rightArm;
                case LEFT_ARM -> model.leftArm;
                case RIGHT_LEG -> model.rightLeg;
                case LEFT_LEG -> model.leftLeg;
            };
            com.conasg.modernwarfare.core.math.Vec3 joint = part == BodyPart.TORSO
                    ? new com.conasg.modernwarfare.core.math.Vec3(0, part.half().y(), 0) : part.joint();
            com.conasg.modernwarfare.core.math.Vec3 at = drawn.pose.place(part, joint);
            Vector3f place = laid.transform(new Vector3f((float) (at.x() - state.x), (float) (at.y() - state.y), (float) (at.z() - state.z)))
                    .div(state.scale).sub(shifted).rotate(head).div(0.9375f).add(0, 1.501f, 0).mul(16);
            Quaternionf turn = new Quaternionf(back).mul(turn(drawn.pose.turn(part))).rotateX(Mth.PI);
            float w = drawn.weight;
            if (w < 1) {
                turn = new Quaternionf().rotationZYX(drawnPart.zRot, drawnPart.yRot, drawnPart.xRot).slerp(turn, w);
                place = new Vector3f(drawnPart.x, drawnPart.y, drawnPart.z).lerp(place, w);
            }
            Vector3f angles = turn.getEulerAnglesZYX(new Vector3f());
            drawnPart.setPos(place.x, place.y, place.z);
            drawnPart.setRotation(angles.x, angles.y, angles.z);
        }
    }

    private static Quaternionf turn(Quat q) {
        return new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w());
    }
}
