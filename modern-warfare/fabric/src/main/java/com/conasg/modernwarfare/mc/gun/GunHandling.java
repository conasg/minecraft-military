package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.core.gun.RateLimit;
import com.conasg.modernwarfare.core.gun.ReloadStep;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.jammer.JammerBatteryItem;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.Shells;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The server's half of shooting. A player's own game decides when the trigger is pulled, so that a shot is seen and heard
 * at once. This checks that the gun could have fired, sends the bullet off and counts the rounds.
 */
public final class GunHandling {

    /** On somebody who reloads: how many ticks it takes them. Sent to everyone near, who see their hands do it. */
    private static final AttachmentType<Integer> RELOADING = AttachmentRegistry.create(ModernWarfare.id("gun_reload"),
            b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

    /** Ticks until an empty launcher is thrown away. */
    private static final int THROWN_AFTER = 16;

    private static final Map<UUID, Hands> HANDS = new HashMap<>();

    private GunHandling() {
    }

    /** What the server remembers of somebody with a gun. */
    private static final class Hands {
        final RateLimit limit = new RateLimit();
        int slot;
        int reload = -1;
        boolean empty;
        /** Whether armour-piercing rounds go in, which may not be what is in there now. */
        boolean piercing;
        int spent;
        GunSetup gun = GunSetup.of(GunKind.ASSAULT_RIFLE);
    }

    /**
     * Player to server: a shot. The angles are the game's own.
     *
     * @param setting what the sight is set to
     */
    public record Fire(float yaw, float pitch, int setting) implements CustomPacketPayload {
        public static final Type<Fire> TYPE = new Type<>(ModernWarfare.id("gun_fire"));
        static final StreamCodec<RegistryFriendlyByteBuf, Fire> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Fire::yaw, ByteBufCodecs.FLOAT, Fire::pitch, ByteBufCodecs.VAR_INT, Fire::setting, Fire::new);

        @Override
        public Type<Fire> type() {
            return TYPE;
        }
    }

    /** Player to server: start a reload, or change between single shots and automatic fire, or to the other kind of round. */
    public record Handle(boolean reload) implements CustomPacketPayload {
        public static final Type<Handle> TYPE = new Type<>(ModernWarfare.id("gun_handle"));
        static final StreamCodec<RegistryFriendlyByteBuf, Handle> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Handle::reload, Handle::new);

        @Override
        public Type<Handle> type() {
            return TYPE;
        }
    }

    /** Player to server: switch the torch or laser on their gun. */
    public record Shine(boolean on) implements CustomPacketPayload {
        public static final Type<Shine> TYPE = new Type<>(ModernWarfare.id("gun_shine"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shine> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Shine::on, Shine::new);

        @Override
        public Type<Shine> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Shine.TYPE, Shine.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Shine.TYPE, (p, ctx) -> shine(ctx.player(), p.on()));
        PayloadTypeRegistry.serverboundPlay().register(Fire.TYPE, Fire.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Handle.TYPE, Handle.CODEC);
        GunSeeker.register();
        ServerPlayNetworking.registerGlobalReceiver(Fire.TYPE, (p, ctx) -> fire(ctx.player(), p.yaw(), p.pitch(), p.setting()));
        ServerPlayNetworking.registerGlobalReceiver(Handle.TYPE, (p, ctx) -> {
            if (p.reload()) {
                reload(ctx.player());
            } else {
                changeMode(ctx.player());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(GunHandling::tick));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HANDS.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> HANDS.clear());
    }

    /** @return whether a bullet left the gun */
    public static boolean fire(ServerPlayer player, float yaw, float pitch, int setting) {
        ItemStack stack = player.getMainHandItem();
        if (!GunItem.isReadyIn(player) || !(stack.getItem() instanceof GunItem gun) || !Float.isFinite(yaw + pitch) || GunItem.rounds(stack) <= 0) {
            return false;
        }
        Hands hands = HANDS.computeIfAbsent(player.getUUID(), id -> new Hands());
        GunKind kind = gun.kind();
        if (kind.jams()) {
            return false; // see DroneJamming
        }
        if (com.conasg.modernwarfare.mc.ragdoll.Ragdolls.is(player) || (kind.isLauncher() && Lying.is(player))) {
            return false; // it would burn their legs
        }
        if (kind.locksOn()) {
            if (hands.reload >= 0 || !isAimed(player, kind)) {
                return false;
            }
            Entity target = GunSeeker.lockedTarget(player);
            if (target == null) {
                return false;
            }
            Vec3 aimWay = way(Math.clamp(-pitch, -90f, 90f), yaw);
            Vec3 muzzle = player.getEyePosition().add(aimWay.scale(0.8));
            if (kind.huntsAir()) {
                Vec3 launchWay = way(Math.clamp(-pitch + 8, -85f, 85f), yaw);
                CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, player.level());
                missile.setPos(muzzle);
                missile.interceptFromShoulder(launchWay.scale(InterceptorProfiles.MANPADS.ejectSpeed()), target);
                missile.setIffCode(TeamManager.teamIdOf(player));
                player.level().addFreshEntity(missile);
                ShellPayloads.tell(player.level(), muzzle, new ShellPayloads.Shot(missile.getId(), player.getId(), ShellKind.STINGER, muzzle, launchWay));
            } else {
                boolean topAttack = stack.getOrDefault(ModernWarfareRegistries.GUN_AUTOMATIC, true);
                Vec3 launchWay = way(Math.clamp(-pitch + (topAttack ? 14 : 3), -85f, 85f), yaw);
                HunterMissileEntity fired = HunterMissileEntity.launchByHand(player.level(), player, muzzle, launchWay, target, topAttack);
                ShellPayloads.tell(player.level(), muzzle, new ShellPayloads.Shot(fired.getId(), player.getId(), ShellKind.JAVELIN, muzzle, launchWay));
            }
            BlastRoom.blow(player, aimWay, true);
            stack.set(ModernWarfareRegistries.GUN_ROUNDS, 0);
            if (!player.hasInfiniteMaterials()) {
                dropTube(player);
            }
            GunSeeker.clear(player);
            player.level().gameEvent(player, GameEvent.PROJECTILE_SHOOT, player.position());
            return true;
        }
        if (hands.reload >= 0 || !hands.limit.allows(player.level().getServer().getTickCount(), kind)) {
            return false;
        }
        GunSetup setup = GunItem.setup(kind, stack);
        boolean aimed = isAimed(player, kind);
        if (kind.isThrownAway() && !aimed) {
            return false;
        }
        stack.set(ModernWarfareRegistries.GUN_ROUNDS, GunItem.rounds(stack) - 1);
        Vec3 moves = player.getKnownMovement();
        double strays = setup.spread(aimed, moves.horizontalDistance() * 20, GunRest.supportOf(player, aimed, moves.horizontalDistance()), !player.onGround(), GunItem.isShining(stack));
        RandomSource random = player.getRandom();
        // Evenly over a disc, or most bullets would go close to its middle
        double off = strays * Math.sqrt(random.nextDouble());
        double turn = random.nextDouble() * Math.TAU;
        double up = Math.clamp(-pitch, -90f, 90f) + setup.raise(setting) + off * Math.sin(turn);
        double across = yaw + off * Math.cos(turn) / Math.max(0.05, Math.cos(Math.toRadians(pitch)));
        Shells.fireByHand(player.level(), player, GunItem.loaded(kind, stack), player.getEyePosition(), OnFoot.tilt(player, way(up, across)), setup.suppressed());
        if (kind.isThrownAway()) {
            BlastRoom.blow(player, OnFoot.tilt(player, way(Math.clamp(-pitch, -90f, 90f), yaw)));
        }
        if (!setup.suppressed()) {
            player.level().gameEvent(player, GameEvent.PROJECTILE_SHOOT, player.position());
        }
        return true;
    }

    public static void shine(ServerPlayer player, boolean on) {
        ItemStack stack = player.getMainHandItem();
        if (GunItem.isReadyIn(player) && GunItem.isShining(stack) != on && GunItem.toggle(stack)) {
            player.level().playSound(player, player.blockPosition(), ModernWarfareSounds.RIFLE_EMPTY, SoundSource.PLAYERS, 0.2f, 1.6f);
        }
    }

    /** The game's own way of doing this is too coarse for somebody 500 blocks away. */
    private static Vec3 way(double up, double across) {
        double level = Math.cos(Math.toRadians(up));
        return new Vec3(-Math.sin(Math.toRadians(across)) * level, Math.sin(Math.toRadians(up)), Math.cos(Math.toRadians(across)) * level);
    }

    private static boolean isAimed(ServerPlayer player, GunKind kind) {
        return player.isUsingItem() && player.getUseItem().getItem() instanceof GunItem && player.getTicksUsingItem() >= GunItem.setup(kind, player.getUseItem()).aimTicks() - 1;
    }

    /** @return whether there is anything to put in */
    public static boolean reload(ServerPlayer player) {
        return reload(player, false);
    }

    /** @param other whether to change to the other kind of round */
    public static boolean reload(ServerPlayer player, boolean other) {
        ItemStack stack = player.getMainHandItem();
        Hands hands = HANDS.computeIfAbsent(player.getUUID(), id -> new Hands());
        if (!GunItem.isReadyIn(player) || !(stack.getItem() instanceof GunItem gun) || gun.kind().isThrownAway() || hands.reload >= 0) {
            return false;
        }
        boolean changes = changes(player, gun.kind(), stack, other);
        if ((other && !changes) || (!changes && (GunItem.rounds(stack) >= GunItem.setup(gun.kind(), stack).magazine() || !hasMore(player, gun.kind(), stack)))) {
            return false;
        }
        hands.piercing = GunItem.isPiercing(stack) != changes;
        hands.gun = GunItem.setup(gun.kind(), stack);
        hands.slot = player.getInventory().getSelectedSlot();
        hands.empty = GunItem.rounds(stack) == 0;
        hands.reload = 0;
        player.setAttached(RELOADING, hands.gun.reloadTicks(hands.empty));
        return true;
    }

    /**
     * Whether a reload would put the other kind of round in: because its owner asks for that, or because the gun is empty and
     * there are no more of the kind that was in it.
     */
    public static boolean changes(Player player, GunKind kind, ItemStack gun, boolean asked) {
        if (!kind.hasTwoRounds()) {
            return false;
        }
        boolean piercing = GunItem.isPiercing(gun);
        if (player.hasInfiniteMaterials()) {
            return asked;
        }
        return (asked || (GunItem.rounds(gun) == 0 && GunItem.carried(player, kind, piercing) == 0)) && GunItem.carried(player, kind, !piercing) > 0;
    }

    /** Whether somebody has anything to put into their gun. A battery must have more in it than the one that comes out. */
    public static boolean hasMore(Player player, GunKind kind, ItemStack gun) {
        return player.hasInfiniteMaterials() || (kind.jams() ? JammerBatteryItem.fullest(player, gun) >= 0 : GunItem.carried(player, kind, GunItem.isPiercing(gun)) > 0);
    }

    /** How many ticks this player's reload takes, or 0 if they are not at one. */
    public static int reloadOf(Entity player) {
        return player.getAttachedOrElse(RELOADING, 0);
    }

    private static void changeMode(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof GunItem gun && gun.kind().hasTwoRounds()) {
            reload(player, true);
        } else if (stack.getItem() instanceof GunItem gun && gun.kind().hasChoice()) {
            stack.set(ModernWarfareRegistries.GUN_AUTOMATIC, !stack.getOrDefault(ModernWarfareRegistries.GUN_AUTOMATIC, true));
        }
    }

    /** Drops an empty launcher beside its owner. In creative mode they have another one at once. */
    private static void throwAway(ServerPlayer player, ItemStack launcher) {
        if (player.hasInfiniteMaterials()) {
            launcher.set(ModernWarfareRegistries.GUN_ROUNDS, 1);
            return;
        }
        launcher.shrink(1);
        dropTube(player);
    }

    /** An empty tube falls beside its owner. */
    private static void dropTube(ServerPlayer player) {
        Vec3 side = Vec3.directionFromRotation(0, player.getYRot() + 70);
        Vec3 from = player.getEyePosition().add(side.scale(0.4)).add(0, -0.4, 0);
        ItemEntity tube = new ItemEntity(player.level(), from.x, from.y, from.z, new ItemStack(ModernWarfareRegistries.EMPTY_LAUNCHER_TUBE),
                side.x * 0.16, 0.12, side.z * 0.16);
        tube.setPickUpDelay(40);
        player.level().addFreshEntity(tube);
        player.level().playSound(null, player.blockPosition(), ModernWarfareSounds.RIFLE_RUSTLE, SoundSource.PLAYERS, 0.7f, 0.85f);
    }

    private static void tick(ServerPlayer player) {
        ItemStack inHand = player.getMainHandItem();
        Hands current = HANDS.get(player.getUUID());
        boolean seeking = GunItem.isReadyIn(player) && inHand.getItem() instanceof GunItem gun && gun.kind().locksOn()
                && GunItem.rounds(inHand) > 0 && (current == null || current.reload < 0) && isAimed(player, gun.kind());
        boolean airOnly = inHand.getItem() instanceof GunItem gun && gun.kind().huntsAir();
        GunSeeker.tick(player, seeking, airOnly);
        if (inHand.getItem() instanceof GunItem gun && gun.kind().isThrownAway() && GunItem.rounds(inHand) == 0) {
            Hands its = HANDS.computeIfAbsent(player.getUUID(), id -> new Hands());
            if (++its.spent >= THROWN_AFTER) {
                its.spent = 0;
                throwAway(player, inHand);
            }
            return;
        }
        Hands hands = HANDS.get(player.getUUID());
        if (hands == null || hands.reload < 0) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!GunItem.isReadyIn(player) || !(stack.getItem() instanceof GunItem gun) || gun.kind() != hands.gun.kind()
                || player.getInventory().getSelectedSlot() != hands.slot) {
            hands.reload = -1; // put away half way through
            player.removeAttached(RELOADING);
            return;
        }
        ReloadStep step = hands.gun.stepAt(++hands.reload, hands.empty);
        if (step != null) { // the player's own game has played it already
            player.level().playSound(player, player.blockPosition(), sound(hands.gun.kind(), step), SoundSource.PLAYERS, 0.7f, 1.0f);
        }
        if (hands.reload >= hands.gun.reloadTicks(hands.empty)) {
            hands.reload = -1;
            player.removeAttached(RELOADING);
            fill(player, stack, hands.gun.kind(), hands.piercing);
        }
    }

    private static void fill(ServerPlayer player, ItemStack gun, GunKind kind, boolean piercing) {
        if (kind.jams()) {
            JammerBatteryItem.swap(player, gun);
            return;
        }
        if (GunItem.isPiercing(gun) != piercing) {
            if (!player.hasInfiniteMaterials() && GunItem.carried(player, kind, piercing) == 0) {
                return; // they have got rid of them meanwhile
            }
            ItemStack out = new ItemStack(GunItem.ammunition(kind, !piercing), GunItem.rounds(gun));
            gun.set(ModernWarfareRegistries.GUN_ROUNDS, 0);
            gun.set(ModernWarfareRegistries.GUN_PIERCING, piercing);
            if (!player.hasInfiniteMaterials() && !out.isEmpty()) {
                player.getInventory().placeItemBackInInventory(out, Prediction.SERVER_ONLY);
            }
        }
        int magazine = GunItem.setup(kind, gun).magazine();
        int wanted = magazine - GunItem.rounds(gun);
        int missing = player.hasInfiniteMaterials() ? 0 : wanted;
        for (int i = 0; i < player.getInventory().getContainerSize() && missing > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(GunItem.ammunition(kind, piercing))) {
                int taken = Math.min(missing, stack.getCount());
                stack.shrink(taken);
                missing -= taken;
            }
        }
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, magazine - missing);
    }

    public static SoundEvent sound(GunKind kind, ReloadStep step) {
        boolean belt = kind.isBeltFed();
        return switch (step) {
            case OPEN -> ModernWarfareSounds.LIGHT_MACHINE_GUN_OPEN;
            case OUT -> belt ? ModernWarfareSounds.LIGHT_MACHINE_GUN_BOX_OUT : ModernWarfareSounds.RIFLE_MAGAZINE_OUT;
            case IN -> kind.locksOn() ? ModernWarfareSounds.JAVELIN_TUBE_IN : belt ? ModernWarfareSounds.LIGHT_MACHINE_GUN_BOX_IN : ModernWarfareSounds.RIFLE_MAGAZINE_IN;
            case CLOSE -> ModernWarfareSounds.LIGHT_MACHINE_GUN_CLOSE;
            case BOLT -> kind.jams() ? ModernWarfareSounds.JAMMER_START : belt ? ModernWarfareSounds.LIGHT_MACHINE_GUN_BOLT : ModernWarfareSounds.RIFLE_BOLT;
        };
    }
}
