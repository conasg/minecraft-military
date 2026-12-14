package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.TransponderItem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The interrogation: does this entity answer the installation's IFF challenge? Deliberately a
 * layer on top of tracks (design note D6/D7) — the radar still <i>tracks</i> friendlies (they show
 * on the scope, in cyan), it just won't <i>engage</i> them. An empty installation code means IFF
 * is off and nothing reads friendly.
 */
public final class Iff {

    private Iff() {
    }

    public static boolean isFriendly(String installationCode, Entity e) {
        if (installationCode == null || installationCode.isEmpty()) {
            return false;
        }
        // Missiles squawk the code of the tube (or battery) that launched them.
        if (e instanceof CruiseMissileEntity missile) {
            return installationCode.equals(missile.iffCode());
        }
        // Drones squawk whatever a transponder card stamped onto them (unmanned — no crew check).
        if (e instanceof DroneEntity drone) {
            return installationCode.equals(drone.iffCode());
        }
        // A player answers if they carry a matching transponder card anywhere in their inventory.
        if (e instanceof Player player) {
            return carriesCard(player, installationCode);
        }
        // Vehicles/aircraft (Create contraptions, airplane mods, …): friendly if a matching-card
        // player crews it — riding it, or standing on/within a few blocks of it (Create machines
        // carry their players as world entities, not vanilla passengers).
        for (Entity passenger : e.getIndirectPassengers()) {
            if (passenger instanceof Player player && carriesCard(player, installationCode)) {
                return true;
            }
        }
        for (Player player : e.level().getEntitiesOfClass(Player.class, e.getBoundingBox().inflate(CREW_RADIUS))) {
            if (carriesCard(player, installationCode)) {
                return true;
            }
        }
        return false;
    }

    /** How close a card-carrying player must be to a vehicle to count as its crew. */
    private static final double CREW_RADIUS = 6.0;

    private static boolean carriesCard(Player player, String code) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof TransponderItem && code.equals(TransponderItem.codeOf(stack))) {
                return true;
            }
        }
        return false;
    }
}
