package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.FlightController;
import com.conasg.modernwarfare.core.flight.RailLaunch;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.warhead.Warhead;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Versioned persistence model for a resumable cruise/OWA flight. */
public record CruiseFlightSnapshot(
        MissileConfig config,
        Vec3 target,
        MissileState state,
        int phase,
        double phaseTime,
        double totalTime,
        double maxAltitude,
        @Nullable Identifier roundId,
        @Nullable BlockPos originConsole,
        String iffCode,
        @Nullable Vec3 railDirection
) {

    private static final String ROOT_KEY = "OrdnanceFlight";

    public static CruiseFlightSnapshot capture(FlightController flight, MissileConfig config, Vec3 target,
                                               @Nullable Item round, @Nullable BlockPos console, String iffCode) {
        Identifier roundId = round != null ? BuiltInRegistries.ITEM.getKey(round) : null;
        return new CruiseFlightSnapshot(config, target, flight.state(), flight.phaseIndex(),
                flight.phaseTime(), flight.totalTime(), flight.maxAltitude(), roundId, console, iffCode,
                flight.rail() != null ? flight.rail().direction() : null);
    }

    public void write(CompoundTag owner) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", FlightNbt.SNAPSHOT_VERSION);
        tag.put("Config", FlightNbt.writeMissileConfig(config));
        FlightNbt.writeVec(tag, "Target", target);
        FlightNbt.writeVec(tag, "Pos", state.position());
        FlightNbt.writeVec(tag, "Vel", state.velocity());
        tag.putInt("Phase", phase);
        tag.putDouble("PhaseTime", phaseTime);
        tag.putDouble("TotalTime", totalTime);
        tag.putDouble("MaxAlt", maxAltitude);
        if (roundId != null) {
            tag.putString("Round", roundId.toString());
        }
        if (originConsole != null) {
            tag.putLong("Console", originConsole.asLong());
        }
        tag.putString("Iff", iffCode);
        if (railDirection != null) {
            FlightNbt.writeVec(tag, "Rail", railDirection);
        }
        owner.put(ROOT_KEY, tag);
    }

    public static Optional<CruiseFlightSnapshot> read(CompoundTag owner) {
        if (!owner.contains(ROOT_KEY)) {
            return Optional.empty();
        }
        CompoundTag tag = owner.getCompoundOrEmpty(ROOT_KEY);
        if (!FlightNbt.isSupported(tag)) {
            return Optional.empty();
        }
        Identifier roundId = tag.contains("Round")
                ? Identifier.parse(tag.getStringOr("Round", "minecraft:air")) : null;
        BlockPos console = tag.contains("Console") ? BlockPos.of(tag.getLongOr("Console", 0L)) : null;
        return Optional.of(new CruiseFlightSnapshot(
                FlightNbt.readMissileConfig(tag.getCompoundOrEmpty("Config")),
                FlightNbt.readVec(tag, "Target"),
                new MissileState(FlightNbt.readVec(tag, "Pos"), FlightNbt.readVec(tag, "Vel")),
                tag.getIntOr("Phase", 0), tag.getDoubleOr("PhaseTime", 0.0), tag.getDoubleOr("TotalTime", 0.0),
                tag.getDoubleOr("MaxAlt", 0.0), roundId, console, tag.getStringOr("Iff", ""),
                tag.contains("Rail") ? FlightNbt.readVec(tag, "Rail") : null));
    }

    @Nullable
    public Item round() {
        return roundId != null ? BuiltInRegistries.ITEM.getValue(roundId) : null;
    }

    public FlightController restore(ServerLevel level, Warhead warhead) {
        FlightController flight = LaunchScenario.coldLaunch(
                state.position(), target, new LevelTerrainSampler(level), config, warhead);
        flight.restore(state, phase, phaseTime, totalTime, maxAltitude);
        if (railDirection != null) {
            flight.startOnRail(RailLaunch.resumed(state.position(), railDirection, totalTime));
        }
        return flight;
    }
}
