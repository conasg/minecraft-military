package com.conasg.modernwarfare.mc.body;

import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Leaves the bodies of players behind, and lets others look for what is on them. */
public final class Bodies {

    /** Player to server: what is on this body? */
    public record Search(int body) implements CustomPacketPayload {
        public static final Type<Search> TYPE = new Type<>(ModernWarfare.id("search_body"));
        static final StreamCodec<RegistryFriendlyByteBuf, Search> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Search::body, Search::new);

        @Override
        public Type<Search> type() {
            return TYPE;
        }
    }

    /** From the eyes, in blocks. */
    private static final double REACH = 3.2;
    /** Somebody else may have pushed it a little by the time the server hears. */
    private static final double LEEWAY = 1.5;

    private Bodies() {
    }

    public static void register() {
        BodyEntity.register();
        PayloadTypeRegistry.serverboundPlay().register(Search.TYPE, Search.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Search.TYPE, (p, ctx) -> {
            if (ctx.player().level().getEntity(p.body()) instanceof BodyEntity body) {
                search(ctx.player(), body);
            }
        });
    }

    /** Somebody dies, and all they carry stays on them. What is cursed to vanish is left to the game. */
    public static void leave(ServerLevel level, ServerPlayer player) {
        if (ModernWarfareConfig.bodyMinutes() <= 0 || player.isSpectator()) {
            return;
        }
        boolean keeps = level.getGameRules().get(GameRules.KEEP_INVENTORY);
        BodyEntity body = BodyEntity.of(player, keeps);
        if (!level.addFreshEntity(body) || keeps) {
            return;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            int to = i <= BodyEntity.OFF_HAND ? i : BodyEntity.SLOTS - 1;
            if (!stack.isEmpty() && body.things().getItem(to).isEmpty() && !EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
                body.things().setItem(to, stack.copy());
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        body.things().setItem(BodyEntity.RADIO, CommsSlotContainer.getCommsItem(player).copy());
        body.things().setItem(BodyEntity.TABLET, CommsSlotContainer.getTabletItem(player).copy());
        body.things().setItem(BodyEntity.PARACHUTE, CommsSlotContainer.getParachute(player).copy());
        CommsSlotContainer.setCommsItem(player, ItemStack.EMPTY);
        CommsSlotContainer.setTabletItem(player, ItemStack.EMPTY);
        CommsSlotContainer.setParachute(player, ItemStack.EMPTY);
    }

    static boolean isInReach(Player player, BodyEntity body) {
        return !body.isRemoved() && player.isAlive() && !player.isSpectator() && !Ragdolls.is(player)
                && player.level() == body.level() && player.getEyePosition().distanceTo(body.position()) < REACH + LEEWAY;
    }

    /** @return whether they may */
    public static boolean search(ServerPlayer player, BodyEntity body) {
        if (!body.isSearchable() || !isInReach(player, body)) {
            return false;
        }
        player.openMenu(new ExtendedMenuProvider<Integer>() {
            @Override
            public Integer getScreenOpeningData(ServerPlayer who) {
                return body.getId();
            }

            @Override
            public Component getDisplayName() {
                return body.getName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player who) {
                return new BodyMenu(id, inventory, body);
            }
        });
        return true;
    }

    /** The body somebody looks at from close by, in any game, or null. */
    @Nullable
    public static BodyEntity aimedAt(Player by) {
        Vec3 eye = by.getEyePosition();
        Vec3 to = eye.add(by.getLookAngle().scale(REACH));
        BodyEntity best = null;
        double nearest = 1;
        for (BodyEntity body : by.level().getEntitiesOfClass(BodyEntity.class, new AABB(eye, to).inflate(1.5))) {
            BodyPose pose = body.lies();
            double share = pose == null ? 2 : pose.struck(Conv.core(eye), Conv.core(to));
            if (share < nearest) {
                nearest = share;
                best = body;
            }
        }
        Vec3 reached = eye.lerp(to, nearest);
        return best == null || by.level().clip(new net.minecraft.world.level.ClipContext(eye, reached, net.minecraft.world.level.ClipContext.Block.OUTLINE,
                net.minecraft.world.level.ClipContext.Fluid.NONE, by)).getLocation().distanceToSqr(eye) < reached.distanceToSqr(eye) - 0.02 ? null : best;
    }
}
