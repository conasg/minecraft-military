package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.jammer.JammerBatteryItem;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/** A gun. Using it is aiming it, so that doors and chests come first, as with everything else that is used. */
public final class GunItem extends Item {

    private static final int HOLDS = 72000;
    private static final float WALKS_WHILE_AIMING = 0.55f;
    private static final float WALKS_WITH_WEIGHT = 0.38f;

    private final GunKind kind;

    public GunItem(Properties properties, GunKind kind) {
        super((kind.isThrownAway() || kind.jams() ? properties.component(ModernWarfareRegistries.GUN_ROUNDS, kind.magazine()) : properties).stacksTo(1).component(DataComponents.USE_EFFECTS, new UseEffects(false, false, kind.isBeltFed() || kind.hasScope() || kind.isLauncher() ? WALKS_WITH_WEIGHT : WALKS_WHILE_AIMING)));
        this.kind = kind;
    }

    public GunKind kind() {
        return kind;
    }

    /** How many rounds are in it. */
    public static int rounds(ItemStack stack) {
        return stack.getOrDefault(ModernWarfareRegistries.GUN_ROUNDS, 0);
    }

    public static boolean isAutomatic(ItemStack stack) {
        return stack.getItem() instanceof GunItem gun && gun.kind.goesOn(stack.getOrDefault(ModernWarfareRegistries.GUN_AUTOMATIC, true));
    }

    /** Whether the rounds in it are armour-piercing. */
    public static boolean isPiercing(ItemStack stack) {
        return stack.getItem() instanceof GunItem gun && gun.kind.hasTwoRounds() && stack.getOrDefault(ModernWarfareRegistries.GUN_PIERCING, false);
    }

    /** Whether a thermal camera sits in front of its scope. */
    public static boolean hasThermal(ItemStack stack) {
        return stack.getItem() instanceof GunItem gun && gun.kind.takesThermalOptics() && stack.getOrDefault(ModernWarfareRegistries.GUN_THERMAL, false);
    }

    /** What the next shot from it will be. */
    public static ShellKind loaded(GunKind kind, ItemStack stack) {
        return kind.round(isPiercing(stack));
    }

    /** What it is loaded with, for one that takes two kinds of round by which of them is asked for. */
    public static Item ammunition(GunKind kind, boolean piercing) {
        return piercing && kind.hasTwoRounds() ? ModernWarfareRegistries.PIERCING_ROUNDS : ammunition(kind);
    }

    /** What it is loaded with. A launcher comes with its rocket in it, so that is the launcher itself. */
    public static Item ammunition(GunKind kind) {
        return switch (kind) {
            case ASSAULT_RIFLE, LIGHT_MACHINE_GUN -> ModernWarfareRegistries.RIFLE_ROUNDS;
            case MARKSMAN_RIFLE -> ModernWarfareRegistries.MARKSMAN_ROUNDS;
            case ANTI_TANK_LAUNCHER -> ModernWarfareRegistries.ANTI_TANK_LAUNCHER;
            case JAVELIN -> ModernWarfareRegistries.JAVELIN_TUBE;
            case STINGER -> ModernWarfareRegistries.STINGER_TUBE;
            case DRONE_JAMMER -> ModernWarfareRegistries.JAMMER_BATTERY;
        };
    }

    /** How many loose rounds for it somebody carries, or batteries with anything in them. */
    public static int carried(Player player, GunKind kind) {
        return carried(player, kind, false);
    }

    public static int carried(Player player, GunKind kind, boolean piercing) {
        Item wanted = ammunition(kind, piercing);
        int found = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            found += stack.is(wanted) && (!kind.jams() || rounds(stack) > 0) ? stack.getCount() : 0;
        }
        return found;
    }

    /** Whether somebody has it in hand and nothing else to do with their hands. */
    public static boolean isReadyIn(Player player) {
        return player.getMainHandItem().getItem() instanceof GunItem && player.isAlive() && !player.isSpectator()
                && !(player.getVehicle() instanceof VehicleEntity);
    }

    /** In an inventory a right click with a thermal module clips it on, and one with nothing on the mouse takes it off again. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack gun, ItemStack held, Slot slot, ClickAction click, Player player, SlotAccess mouse) {
        if (click != ClickAction.SECONDARY || !kind.takesThermalOptics() || !slot.allowModification(player)) {
            return false;
        }
        if (held.is(ModernWarfareRegistries.MOD_THERMAL_OPTICS) && !hasThermal(gun)) {
            held.shrink(1);
            gun.set(ModernWarfareRegistries.GUN_THERMAL, true);
        } else if (held.isEmpty() && hasThermal(gun)) {
            gun.remove(ModernWarfareRegistries.GUN_THERMAL);
            mouse.set(new ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS));
        } else {
            return false;
        }
        player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.5f, 0.8f);
        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !isReadyIn(player)) {
            return InteractionResult.PASS;
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return HOLDS;
    }

    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
        return false;
    }

    /** Or it would sink and come up again after every shot. */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack after) {
        return false;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return kind.jams() && rounds(stack) < kind.magazine();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return JammerBatteryItem.barWidth(stack);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return JammerBatteryItem.barColor(stack);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        if (kind.jams()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.battery", JammerBatteryItem.percent(stack)).withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.use", Component.keybind("key.attack")).withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.reload", Component.keybind("key.modern_warfare.gun_reload")).withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.charge", Component.keybind("key.use")).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (kind.isThrownAway()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.once").withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.aim", Component.keybind("key.use"), Component.keybind("key.attack"))
                    .withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.range").withStyle(ChatFormatting.GRAY));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.back_blast").withStyle(ChatFormatting.GOLD));
            return;
        }
        tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.rounds", rounds(stack), kind.magazine(),
                Component.translatable(ammunition(kind, isPiercing(stack)).getDescriptionId())).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.aim", Component.keybind("key.use"), Component.keybind("key.attack"))
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept((kind.hasThermalCamera() ? Component.translatable("tooltip.modern_warfare.gun.javelin_keys", Component.keybind("key.modern_warfare.gun_reload"),
                Component.keybind("key.modern_warfare.gun_mode"))
                : kind.hasTwoRounds() ? Component.translatable("tooltip.modern_warfare.gun.two_rounds", Component.keybind("key.modern_warfare.gun_reload"),
                Component.keybind("key.modern_warfare.gun_mode"))
                : kind.hasChoice() ? Component.translatable("tooltip.modern_warfare.gun.keys", Component.keybind("key.modern_warfare.gun_reload"),
                Component.keybind("key.modern_warfare.gun_mode"))
                : Component.translatable("tooltip.modern_warfare.gun.reload", Component.keybind("key.modern_warfare.gun_reload"))).withStyle(ChatFormatting.GRAY));
        if (kind.huntsAir()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.stinger_air").withStyle(ChatFormatting.GRAY));
        }
        if (kind.fillsTheEye()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.scope").withStyle(ChatFormatting.GRAY));
        }
        if (kind.takesThermalOptics()) {
            boolean fitted = hasThermal(stack);
            if (fitted) {
                tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.thermal", Component.keybind("key.modern_warfare.gun_thermal"))
                        .withStyle(ChatFormatting.GRAY));
            }
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun." + (fitted ? "thermal_off" : "thermal_fit")).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (kind.isBeltFed() || kind.hasScope()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.gun.rest").withStyle(ChatFormatting.GRAY));
        }
    }
}
