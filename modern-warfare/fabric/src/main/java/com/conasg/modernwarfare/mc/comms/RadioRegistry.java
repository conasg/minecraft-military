package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.mc.LongRangeAntennaBlock;
import com.conasg.modernengineering.mc.ShortRangeAntennaBlock;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Field relays, and the antennas that bring pictures into a base, remembered so that a radio link can be
 * worked out while the land they stand on is not loaded.
 */
public final class RadioRegistry extends SavedData {

    public static final Codec<FieldPower> POWER_CODEC = RecordCodecBuilder.create(in -> in.group(
            Codec.DOUBLE.fieldOf("charge").forGetter(FieldPower::charge),
            Codec.LONG.fieldOf("as_of").forGetter(FieldPower::asOf),
            Codec.DOUBLE.fieldOf("sunlight").forGetter(FieldPower::sunlight),
            Codec.DOUBLE.fieldOf("draw").forGetter(FieldPower::draw)
    ).apply(in, FieldPower::new));

    /** @param overburden how much rock or roof is above it, as {@link CommsWorldRegistry#sampleOverburden} */
    public record Relay(BlockPos pos, String team, FieldPower power, boolean running, double overburden) {
        private static final Codec<Relay> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Relay::pos),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Relay::team),
                POWER_CODEC.fieldOf("power").forGetter(Relay::power),
                Codec.BOOL.fieldOf("running").forGetter(Relay::running),
                Codec.DOUBLE.fieldOf("overburden").forGetter(Relay::overburden)
        ).apply(in, Relay::new));
    }

    /** An antenna wired to a screen. */
    public record Receiver(BlockPos pos, String team, double range, double overburden) {
        private static final Codec<Receiver> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Receiver::pos),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Receiver::team),
                Codec.DOUBLE.fieldOf("range").forGetter(Receiver::range),
                Codec.DOUBLE.fieldOf("overburden").forGetter(Receiver::overburden)
        ).apply(in, Receiver::new));
    }

    /**
     * A base station, as it was when it last ran.
     *
     * @param charge percent of its battery, or -1 where nothing needs power
     */
    public record Base(BlockPos pos, String team, boolean running, int charge, List<Receiver> antennas) {
        private static final Codec<Base> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Base::pos),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Base::team),
                Codec.BOOL.fieldOf("running").forGetter(Base::running),
                Codec.INT.optionalFieldOf("charge", -1).forGetter(Base::charge),
                Receiver.CODEC.listOf().fieldOf("antennas").forGetter(Base::antennas)
        ).apply(in, Base::new));

        /** Of its best antenna, 0 if it has none. */
        public double range() {
            return antennas.stream().mapToDouble(Receiver::range).max().orElse(0);
        }
    }

    private static final Codec<RadioRegistry> CODEC = RecordCodecBuilder.create(in -> in.group(
            Relay.CODEC.listOf().fieldOf("relays").forGetter(r -> List.copyOf(r.relays.values())),
            Receiver.CODEC.listOf().fieldOf("receivers").forGetter(r -> List.copyOf(r.receivers.values())),
            Base.CODEC.listOf().optionalFieldOf("bases", List.of()).forGetter(r -> List.copyOf(r.bases.values()))
    ).apply(in, RadioRegistry::new));

    private static final SavedDataType<RadioRegistry> TYPE = new SavedDataType<>(
            ModernWarfare.id("radio"), RadioRegistry::new, CODEC, DataFixTypes.LEVEL);

    private final Map<BlockPos, Relay> relays = new HashMap<>();
    private final Map<BlockPos, Receiver> receivers = new HashMap<>();
    private final Map<BlockPos, Base> bases = new HashMap<>();

    private RadioRegistry() {
    }

    private RadioRegistry(List<Relay> savedRelays, List<Receiver> savedReceivers, List<Base> savedBases) {
        savedRelays.forEach(r -> relays.put(r.pos, r));
        savedReceivers.forEach(r -> receivers.put(r.pos, r));
        savedBases.forEach(b -> bases.put(b.pos, b));
    }

    public static RadioRegistry get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public void put(Relay relay) {
        if (!relay.equals(relays.put(relay.pos, relay))) {
            setDirty();
        }
    }

    public void removeRelay(BlockPos pos) {
        if (relays.remove(pos) != null) {
            setDirty();
        }
    }

    /** A team's relays whose land is not loaded; the loaded ones speak for themselves. */
    List<Relay> unloadedRelays(ServerLevel level, String team) {
        return relays.values().stream().filter(r -> r.team.equals(team) && !level.isLoaded(r.pos)).toList();
    }

    public void put(Receiver receiver) {
        if (!receiver.equals(receivers.put(receiver.pos, receiver))) {
            setDirty();
        }
    }

    public void removeReceiver(BlockPos pos) {
        if (receivers.remove(pos) != null) {
            setDirty();
        }
    }

    /** Antennas a team's cameras can send to. */
    public List<Receiver> receivers(ServerLevel level, String team) {
        if (receivers.values().removeIf(r -> level.isLoaded(r.pos) && !isAntenna(level.getBlockState(r.pos).getBlock()))) {
            setDirty();
        }
        return receivers.values().stream().filter(r -> r.team.equals(team)).toList();
    }

    public void put(Base base) {
        if (!base.equals(bases.put(base.pos, base))) {
            setDirty();
        }
    }

    public void removeBase(BlockPos pos) {
        if (bases.remove(pos) != null) {
            setDirty();
        }
    }

    /** All base stations, whether their land is loaded or not. */
    public List<Base> bases(ServerLevel level) {
        if (bases.values().removeIf(b -> level.isLoaded(b.pos) && !(level.getBlockState(b.pos).getBlock() instanceof BaseStationBlock))) {
            setDirty();
        }
        return List.copyOf(bases.values());
    }

    public List<Base> bases(ServerLevel level, String team) {
        return bases(level).stream().filter(b -> b.team.equals(team)).toList();
    }

    public static boolean isAntenna(Block block) {
        return block instanceof ShortRangeAntennaBlock || block instanceof LongRangeAntennaBlock;
    }
}
