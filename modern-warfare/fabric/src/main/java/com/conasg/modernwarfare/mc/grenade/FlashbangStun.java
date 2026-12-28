package com.conasg.modernwarfare.mc.grenade;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;

import java.util.Map;
import java.util.WeakHashMap;

/** Creatures that stand there blinded and do nothing. Only the server's own thread may ask. */
public final class FlashbangStun {

    /** Blind ones, and those too big to care. */
    static final TagKey<EntityType<?>> UNAFFECTED = TagKey.create(Registries.ENTITY_TYPE, ModernWarfare.id("flashbang_proof"));

    /** Until which tick of the world's clock. */
    private static final Map<Mob, Long> STUNNED = new WeakHashMap<>();

    private FlashbangStun() {
    }

    static void stun(ServerLevel level, Mob mob, int ticks) {
        if (ticks <= 0) {
            return;
        }
        STUNNED.merge(mob, level.getGameTime() + ticks, Math::max);
        mob.setTarget(null);
        mob.getNavigation().stop();
        if (mob instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
        }
    }

    public static boolean isStunned(LivingEntity one) {
        if (STUNNED.isEmpty() || !(one instanceof Mob mob) || !(one.level() instanceof ServerLevel level)) {
            return false;
        }
        Long until = STUNNED.get(mob);
        if (until == null) {
            return false;
        }
        if (level.getGameTime() < until) {
            return true;
        }
        STUNNED.remove(mob);
        return false;
    }
}
