package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.Marking;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Paint for one vehicle of any size. Used on a parked one, and used up by it. */
public final class VehiclePaintKitItem extends Item {

    private static final int MIST = 60;
    private static final int[] COLOURS = {0x8B9298, 0x59633F, 0xB39D74, 0xDFE4E5};

    private final VehiclePaint paint;

    public VehiclePaintKitItem(Properties properties, VehiclePaint paint) {
        super(properties.stacksTo(16));
        this.paint = paint;
    }

    /** Whether it could be painted. Tells the player why not. */
    boolean paint(ServerLevel level, Player player, ItemStack kit, VehicleEntity vehicle) {
        Component name = Component.translatable("paint.modern_warfare." + paint.id());
        String team = VehicleEntity.markingsOf(level, player.getUUID());
        boolean marked = Marking.of(vehicle.spec().id()).isEmpty() || vehicle.markedFor().equals(team);
        String trouble = vehicle.damage().isWreck() ? "wreck" : !vehicle.isParked() ? "moving" : vehicle.paint() == paint && marked ? "same" : null;
        if (trouble != null) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.paint." + trouble, name));
            return false;
        }
        vehicle.setPaint(paint);
        vehicle.markFor(team);
        kit.consume(1, player);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DYE_USE, SoundSource.PLAYERS, 1.0f, 0.8f);
        Box hull = vehicle.spec().bounds();
        DustParticleOptions mist = new DustParticleOptions(COLOURS[paint.ordinal()], 1.6f);
        double turn = Math.toRadians(vehicle.state().yawDegrees());
        for (int i = 0; i < MIST; i++) {
            // Along both sides
            double out = (level.getRandom().nextBoolean() ? hull.maxX() : hull.minX()) * 1.05;
            double along = hull.minZ() + (hull.maxZ() - hull.minZ()) * level.getRandom().nextDouble();
            double up = 0.3 + (hull.maxY() - 0.3) * level.getRandom().nextDouble();
            level.sendParticles(mist, vehicle.getX() + out * Math.cos(turn) - along * Math.sin(turn), vehicle.getY() + up,
                    vehicle.getZ() + out * Math.sin(turn) + along * Math.cos(turn), 1, 0.1, 0.1, 0.1, 0);
        }
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.paint.applied", name));
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.vehicle_paint_kit").withStyle(ChatFormatting.GRAY));
    }
}
