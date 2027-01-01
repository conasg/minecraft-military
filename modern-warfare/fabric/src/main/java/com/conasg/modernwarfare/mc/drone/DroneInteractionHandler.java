package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.DroneControllerItem;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.TransponderItem;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Item interaction policy for deployed drones, separate from flight and damage simulation. */
public final class DroneInteractionHandler {

    private DroneInteractionHandler() {
    }

    @Nullable
    public static InteractionResult interact(DroneEntity drone, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof TransponderItem) {
            TransponderItem.program(held, player, drone.level(),
                    Component.translatable("control.modern_warfare.drone"), drone::setIffCode);
            return InteractionResult.SUCCESS;
        }
        if (held.getItem() instanceof DroneControllerItem) {
            if (DimensionInterference.isScrambled(drone.level())) {
                if (!drone.level().isClientSide()) {
                    player.sendOverlayMessage(DimensionInterference.scrambledMessage(drone.level(), "UAV LINK"));
                }
                return InteractionResult.FAIL;
            }
            if (!drone.level().isClientSide()) {
                held.set(ModernWarfareRegistries.PAIRED_DRONE, drone.getUUID());
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.paired"));
            }
            return InteractionResult.SUCCESS;
        }
        DronePayload load = DroneDrops.of(held);
        if (load != null && drone.droneType() == com.conasg.modernwarfare.mc.DroneType.BOMBER && drone.operator() == null) {
            if (!drone.level().isClientSide()) {
                DronePayload before = drone.payload();
                Component name = held.getHoverName();
                if (drone.loadPayload(load)) {
                    held.consume(1, player);
                    if (before != null && !player.hasInfiniteMaterials()) {
                        player.getInventory().placeItemBackInInventory(new ItemStack(DroneDrops.item(before)), Prediction.SERVER_ONLY);
                    }
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.payload_loaded", name));
                } else {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.pylon_armed", name));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (held.is(ModernWarfareRegistries.MOD_ECCM) && drone.operator() == null) {
            if (!drone.level().isClientSide()) {
                if (!drone.isEccmHardened()) {
                    drone.setEccmHardened(true);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                    player.sendOverlayMessage(Component.literal("Drone upgraded with ECCM Hardening"));
                } else {
                    player.sendOverlayMessage(Component.literal("Drone already has ECCM Hardening"));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (held.is(ModernWarfareRegistries.MOD_THERMAL_OPTICS) && drone.operator() == null) {
            if (!drone.level().isClientSide()) {
                if (!drone.hasThermalOptics()) {
                    drone.setHasThermalOptics(true);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.thermal_installed"));
                } else {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.thermal_already_installed"));
                }
            }
            return InteractionResult.SUCCESS;
        }
        com.conasg.modernwarfare.mc.munition.CommsLinkKind heldComms =
                com.conasg.modernwarfare.mc.munition.CommsLinkKind.fromModuleStack(held);
        if (heldComms != null && drone.operator() == null) {
            if (drone.level() instanceof net.minecraft.server.level.ServerLevel server) {
                com.conasg.modernwarfare.mc.munition.CommsLinkKind prev = drone.commsLink();
                if (prev == heldComms) {
                    player.sendOverlayMessage(Component.literal("Drone already has " + heldComms.displayName()));
                } else {
                    drone.setCommsLink(heldComms);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                        if (prev.item() != null) {
                            drone.spawnAtLocation(server, new ItemStack(prev.item()));
                        }
                    }
                    player.sendOverlayMessage(Component.literal("Drone comms set to " + heldComms.displayName()));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (held.isEmpty() && drone.operator() == null && (drone.isResting() || player.isShiftKeyDown())) {
            if (!drone.level().isClientSide()) {
                ItemStack repacked = new ItemStack(repackItem(drone));
                if (drone.isEccmHardened()
                        || drone.hasThermalOptics()
                        || drone.commsLink() != com.conasg.modernwarfare.mc.munition.CommsLinkKind.SHORT
                        || !drone.iffCode().isEmpty()) {
                    com.conasg.modernwarfare.mc.munition.MunitionConfig.write(repacked,
                            new com.conasg.modernwarfare.mc.munition.MunitionConfig(
                                    java.util.List.of(), drone.isEccmHardened(), false, false, false,
                                    drone.commsLink(), drone.iffCode(), drone.hasThermalOptics()));
                }
                player.getInventory().placeItemBackInInventory(repacked, Prediction.SERVER_ONLY);
                DronePayload carried = drone.payload();
                if (carried != null) {
                    player.getInventory().placeItemBackInInventory(new ItemStack(DroneDrops.item(carried)), Prediction.SERVER_ONLY);
                }
                drone.discard();
            }
            return InteractionResult.SUCCESS;
        }
        return null;
    }

    private static Item repackItem(DroneEntity drone) {
        return switch (drone.droneType()) {
            case STRIKE -> ModernWarfareRegistries.DRONE_STRIKE_ITEM;
            case BOMBER -> ModernWarfareRegistries.DRONE_BOMBER_ITEM;
            case SURVEILLANCE -> ModernWarfareRegistries.DRONE_ITEM;
        };
    }
}
