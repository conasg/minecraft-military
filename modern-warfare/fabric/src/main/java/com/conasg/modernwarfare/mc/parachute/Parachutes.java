package com.conasg.modernwarfare.mc.parachute;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Who hangs under a parachute, and who is on their way out of an aircraft on its ejection seat. Everybody near sees it. The
 * game of the player themself does the moving ({@code Canopy} in core), as with all walking and falling.
 */
public final class Parachutes {

    /** How long a seat's rocket and the climb after it last before it lets go of the pilot and their parachute opens. */
    public static final int SEAT_TICKS = 16;
    /** For the first moments after opening, somebody still touching the ground has not landed. */
    private static final int LEAVES_GROUND = 6;
    private static final double SINKS_INTO = 0.4;

    /**
     * @param seat  whether they still sit on the ejection seat, instead of hanging under the canopy
     * @param since the world's clock when that began
     */
    public record Ride(boolean seat, long since) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Ride> CODEC = StreamCodec.of((buf, r) -> {
            buf.writeBoolean(r.seat);
            buf.writeVarLong(r.since);
        }, buf -> new Ride(buf.readBoolean(), buf.readVarLong()));

        /** Ticks since it began. */
        public double age(Player player, float partialTick) {
            return Math.max(0, player.level().getGameTime() - since + partialTick);
        }
    }

    /** Somebody falling pulls the handle. */
    public record Pull() implements CustomPacketPayload {
        public static final Type<Pull> TYPE = new Type<>(ModernWarfare.id("parachute_pull"));
        static final StreamCodec<RegistryFriendlyByteBuf, Pull> CODEC = StreamCodec.unit(new Pull());

        @Override
        public Type<Pull> type() {
            return TYPE;
        }
    }

    private static final AttachmentType<Ride> RIDE = AttachmentRegistry.create(ModernWarfare.id("parachute"),
            b -> b.syncWith(Ride.CODEC, AttachmentSyncPredicate.all()));

    private Parachutes() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Pull.TYPE, Pull.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Pull.TYPE, (payload, ctx) -> open(ctx.player()));
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(Parachutes::tick));
    }

    /** Null for somebody with nothing of the kind about them. */
    @Nullable
    public static Ride of(Player player) {
        return player.getAttached(RIDE);
    }

    /** Whether they are on an ejection seat that has not let go of them yet. */
    public static boolean isSeated(Player player) {
        Ride ride = of(player);
        return ride != null && ride.seat;
    }

    /** The one on somebody's back. The game only knows this of its own player: for others see {@code Insignia}. */
    public static ItemStack worn(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST); // where it was worn before it had a place of its own
        return chest.is(ModernWarfareRegistries.PARACHUTE) ? chest : CommsSlotContainer.getParachute(player);
    }

    public static boolean isWorn(Player player) {
        return !worn(player).isEmpty();
    }

    /** Whether somebody could open one here, whoever's it is. */
    public static boolean canOpen(Player player) {
        return !player.onGround() && !player.isPassenger() && !player.getAbilities().flying && !player.isInWater() && !player.isInLava()
                && !player.isSpectator() && !player.isFallFlying() && !player.onClimbable() && of(player) == null;
    }

    /** They open the one on their back. */
    public static void open(ServerPlayer player) {
        ItemStack pack = worn(player);
        if (canOpen(player) && !pack.isEmpty()) {
            pack.hurtAndBreak(1, player.level(), player, item -> {
            });
            CommsSlotContainer.syncToClient(player);
            fill(player);
        }
    }

    /** They leave an aircraft by its ejection seat, which has a parachute of its own. */
    public static void eject(Player player) {
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.setAttached(RIDE, new Ride(true, player.level().getGameTime()));
    }

    /** A canopy opens above them, whether they had one or not. */
    public static void fill(Player player) {
        player.setAttached(RIDE, new Ride(false, player.level().getGameTime()));
        player.level().playSound(null, player.getX(), player.getY() + 3, player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.9f, 1.25f);
    }

    /** Every tick, for everybody. */
    public static void tick(Player player) {
        Ride ride = of(player);
        if (ride == null) {
            return;
        }
        player.resetFallDistance();
        boolean gone = !player.isAlive() || player.isPassenger() || player.isSpectator() || player.isFallFlying() || player.getAbilities().flying;
        double age = ride.age(player, 0);
        if (ride.seat && !gone) {
            if (age >= SEAT_TICKS) {
                fill(player);
            }
            return;
        }
        if (gone || (age > LEAVES_GROUND && (player.onGround() || player.getFluidHeight(net.minecraft.tags.FluidTags.WATER) > SINKS_INTO || player.isInLava()))) {
            player.removeAttached(RIDE);
            if (!gone) {
                player.level().playSound(null, player.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
            }
        }
    }
}
