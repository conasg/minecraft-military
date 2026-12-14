package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.Warhead;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Shared, versioned state for entity-phase and virtual ballistic flights. */
public record BallisticFlightSnapshot(
        int missionId,
        Identifier roundId,
        double launchY,
        BallisticConfig config,
        MissileState state,
        Vec3 target,
        double loftRad,
        double azimuthRad,
        double elapsed,
        @Nullable BlockPos originConsole,
        String iffCode
) {

    private static final String ENTITY_ROOT_KEY = "OrdnanceBallistic";
    private static final String ENTITY_ID_KEY = "MissionId";
    private static final String MISSION_ID_KEY = "Id";

    public static BallisticFlightSnapshot captureEntity(
            int missionId, BallisticMissile flight, Item round, double launchY,
            @Nullable BlockPos originConsole, String iffCode) {
        return capture(missionId, flight, round, launchY, originConsole, iffCode);
    }

    public static BallisticFlightSnapshot captureMission(
            int missionId, BallisticMissile flight, Item round,
            @Nullable BlockPos originConsole, String iffCode) {
        return capture(missionId, flight, round, 0, originConsole, iffCode);
    }

    private static BallisticFlightSnapshot capture(
            int missionId, BallisticMissile flight, Item round, double launchY,
            @Nullable BlockPos originConsole, String iffCode) {
        return new BallisticFlightSnapshot(
                missionId, BuiltInRegistries.ITEM.getKey(round), launchY,
                flight.config(), flight.state(), flight.target(), flight.loftRad(),
                flight.azimuthRad(), flight.totalTime(), originConsole, iffCode);
    }

    public void writeEntity(CompoundTag owner) {
        owner.put(ENTITY_ROOT_KEY, write(ENTITY_ID_KEY, true));
    }

    public CompoundTag writeMission() {
        return write(MISSION_ID_KEY, false);
    }

    private CompoundTag write(String idKey, boolean includeLaunchY) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", FlightNbt.SNAPSHOT_VERSION);
        tag.putInt(idKey, missionId);
        tag.putString("Round", roundId.toString());
        if (includeLaunchY) {
            tag.putDouble("LaunchY", launchY);
        }
        tag.putDouble("Loft", loftRad);
        tag.putDouble("Azimuth", azimuthRad);
        tag.putDouble("Elapsed", elapsed);
        tag.put("Config", FlightNbt.writeBallisticConfig(config));
        FlightNbt.writeVec(tag, "Pos", state.position());
        FlightNbt.writeVec(tag, "Vel", state.velocity());
        FlightNbt.writeVec(tag, "Target", target);
        if (originConsole != null) {
            tag.putLong("Console", originConsole.asLong());
        }
        tag.putString("Iff", iffCode);
        return tag;
    }

    public static Optional<BallisticFlightSnapshot> readEntity(CompoundTag owner) {
        if (!owner.contains(ENTITY_ROOT_KEY)) {
            return Optional.empty();
        }
        return read(owner.getCompoundOrEmpty(ENTITY_ROOT_KEY), ENTITY_ID_KEY, true);
    }

    public static Optional<BallisticFlightSnapshot> readMission(CompoundTag tag) {
        return read(tag, MISSION_ID_KEY, false);
    }

    private static Optional<BallisticFlightSnapshot> read(
            CompoundTag tag, String idKey, boolean includeLaunchY) {
        if (!FlightNbt.isSupported(tag)) {
            return Optional.empty();
        }
        Identifier roundId = Identifier.parse(tag.getStringOr("Round", "minecraft:air"));
        BlockPos console = tag.contains("Console") ? BlockPos.of(tag.getLongOr("Console", 0L)) : null;
        return Optional.of(new BallisticFlightSnapshot(
                tag.getIntOr(idKey, 0), roundId, includeLaunchY ? tag.getDoubleOr("LaunchY", 0.0) : 0,
                FlightNbt.readBallisticConfig(tag.getCompoundOrEmpty("Config")),
                new MissileState(FlightNbt.readVec(tag, "Pos"), FlightNbt.readVec(tag, "Vel")),
                FlightNbt.readVec(tag, "Target"), tag.getDoubleOr("Loft", 0.0), tag.getDoubleOr("Azimuth", 0.0),
                tag.getDoubleOr("Elapsed", 0.0), console, tag.getStringOr("Iff", "")));
    }

    public Item round() {
        return BuiltInRegistries.ITEM.getValue(roundId);
    }

    public BallisticMissile restore(TerrainSampler terrain, Warhead warhead) {
        return new BallisticMissile(
                config, warhead, terrain, target, loftRad, azimuthRad, state, elapsed);
    }
}
