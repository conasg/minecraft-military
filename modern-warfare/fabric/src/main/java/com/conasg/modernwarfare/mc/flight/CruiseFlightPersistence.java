package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.core.flight.FlightController;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Owns the entity-side state and policy needed to persist a resumable cruise/OWA flight.
 * Interceptors and ballistic arcs are deliberately transient here; ballistic persistence belongs
 * to the flight manager instead.
 */
public final class CruiseFlightPersistence {

    @Nullable
    private Vec3 target;
    @Nullable
    private Item round;
    private boolean loadedFromDisk;

    /** Remember the resolved target used to reconstruct the launch scenario after a reload. */
    public void setTarget(Vec3 target) {
        this.target = target;
    }

    /** Remember the fired round so its configured warhead can be recovered after a reload. */
    public void setRound(Item round) {
        this.round = round;
    }

    /** Mark that entity NBT was read, even if it contained no resumable cruise snapshot. */
    public void markLoadedFromDisk() {
        loadedFromDisk = true;
    }

    public boolean wasLoadedFromDisk() {
        return loadedFromDisk;
    }

    /** Save only flight kinds whose complete reconstruction inputs are available. */
    public void save(CompoundTag tag, @Nullable Flight flight, MissileConfig config,
                     @Nullable BlockPos originConsole, String iffCode, boolean interceptor) {
        if (!(flight instanceof FlightController controller) || interceptor
                || flight.status().isTerminal() || target == null) {
            return;
        }
        CruiseFlightSnapshot.capture(controller, config, target, round, originConsole, iffCode).write(tag);
    }

    /**
     * Restore a saved flight and retain its reconstruction inputs for the next save.
     *
     * @param fitted what was put into it at the bench, its warhead above all
     */
    public Optional<RestoredFlight> restore(CompoundTag tag, TerrainSampler land, MunitionConfig fitted) {
        return CruiseFlightSnapshot.read(tag).map(snapshot -> {
            target = snapshot.target();
            round = snapshot.round();
            Warhead warhead = WarheadRegistry.defaultWarhead();
            if (round instanceof CruiseMissileItem) {
                ItemStack stack = new ItemStack(round);
                MunitionConfig.write(stack, fitted);
                warhead = CruiseMissileItem.warheadOf(stack);
            }
            return new RestoredFlight(
                    snapshot.restore(land, warhead), snapshot.config(), warhead,
                    snapshot.originConsole(), snapshot.iffCode());
        });
    }

    /** Flight authority and launch metadata rebuilt from one valid snapshot. */
    public record RestoredFlight(
            FlightController controller,
            MissileConfig config,
            Warhead warhead,
            @Nullable BlockPos originConsole,
            String iffCode
    ) {
    }
}
