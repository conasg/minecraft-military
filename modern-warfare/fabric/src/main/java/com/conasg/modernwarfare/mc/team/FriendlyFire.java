package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * What a team that has turned friendly fire off is spared: direct shots and blows by its own people. Never an explosion, or
 * a team could call in a strike on its own position and walk away from it.
 */
public final class FriendlyFire {
    /** Hurts everybody, whoever set it off. */
    public static final TagKey<DamageType> HURTS_FRIENDS = TagKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("hurts_friends"));

    private FriendlyFire() {
    }

    /** Damage that knows more about what did it than its type says. */
    public interface Blast {
        boolean isBlast();
    }

    public static boolean isBlast(DamageSource source) {
        return source.is(HURTS_FRIENDS) || (source instanceof Blast blast && blast.isBlast());
    }

    /** Whether a shot or blow at something does nothing, as only teammates of whoever it comes from are aboard. */
    public static boolean spares(ServerLevel level, Entity carrier, DamageSource source) {
        if (!(source.getEntity() instanceof Player attacker) || isBlast(source)) {
            return false;
        }
        List<Player> aboard = carrier.getPassengers().stream().filter(Player.class::isInstance).map(Player.class::cast).toList();
        return !aboard.isEmpty()
                && !TeamManager.teamOf(level, attacker.getUUID()).map(TeamRecord::friendlyFire).orElse(true)
                && aboard.stream().allMatch(one -> TeamManager.sameTeam(level, one.getUUID(), attacker.getUUID()));
    }
}
