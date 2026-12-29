package com.conasg.modernwarfare.mc.vehicle;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The vehicles of one world. The game looks for things in a box by asking only the 16-block sections up to two blocks
 * around it, and files everything under the section its middle is in. So it does not find the tail of something long,
 * and no click or shell would touch it. The game helps itself in the same way with the parts of its dragon.
 */
public final class LargeEntities {

    private final List<VehicleEntity> all = new ArrayList<>();

    /** A world that keeps such a list. */
    public interface Holder {
        LargeEntities modernWarfare$largeEntities();
    }

    static void remember(VehicleEntity vehicle) {
        List<VehicleEntity> known = ((Holder) vehicle.level()).modernWarfare$largeEntities().all;
        if (known.stream().noneMatch(one -> one == vehicle)) {
            // One that was out of sight comes back as a new object with the old number, which to the game makes the two equal
            known.removeIf(one -> one.isRemoved() || one.getId() == vehicle.getId());
            known.add(vehicle);
        }
    }

    /** Adds those that the game has missed to what it has found. */
    public <T extends Entity> void addMissing(EntityTypeTest<Entity, T> wanted, AABB box, Predicate<? super T> willDo, List<? super T> found, int most) {
        for (VehicleEntity vehicle : List.copyOf(all)) { // whoever asks may take one away
            if (found.size() >= most) {
                return;
            }
            if (vehicle.isRemoved() || !vehicle.getBoundingBox().intersects(box)) {
                continue;
            }
            T one = wanted.tryCast(vehicle);
            if (one != null && !found.contains(one) && willDo.test(one)) {
                found.add(one);
            }
        }
    }

    public void addMissing(Entity except, AABB box, Predicate<? super Entity> willDo, List<Entity> found) {
        addMissing(EntityTypeTest.forClass(Entity.class), box, one -> one != except && willDo.test(one), found, Integer.MAX_VALUE);
    }
}
