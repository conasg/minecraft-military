package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.comms.RadioRegistry;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Every security camera placed in a dimension, with what a screen needs to know about it. Screens can list
 * and aim cameras from here without loading the land they stand on.
 */
public final class CameraRegistry extends SavedData {

    /** Distance from the pivot to the front of the lens, so the housing is never in the picture. */
    private static final double LENS_REACH = 0.42;

    /**
     * @param powered whether it had power when last loaded
     * @param optics  what it can see by, and what it is set to
     * @param field   its battery and radio, if it stands alone in the field
     */
    public record Entry(BlockPos pos, String name, String group, String team, CameraDrive.Aim aim,
                        boolean powered, Optics optics, Optional<Field> field) {

        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.STRING.optionalFieldOf("group", "").forGetter(Entry::group),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Entry::team),
                Codec.DOUBLE.fieldOf("yaw").forGetter(e -> e.aim.yaw()),
                Codec.DOUBLE.fieldOf("pitch").forGetter(e -> e.aim.pitch()),
                Codec.DOUBLE.optionalFieldOf("fov", CameraDrive.WIDE_FOV).forGetter(e -> e.aim.fov()),
                Codec.BOOL.optionalFieldOf("powered", true).forGetter(Entry::powered),
                Codec.STRING.optionalFieldOf("optics", Optics.DAYLIGHT.name()).forGetter(e -> e.optics.name()),
                Field.CODEC.optionalFieldOf("field").forGetter(Entry::field)
        ).apply(in, (pos, name, group, team, yaw, pitch, fov, powered, optics, field) -> new Entry(pos, name, group, team,
                new CameraDrive.Aim(yaw, pitch, fov), powered, Optics.byName(optics), field)));

        /** What its battery holds now, 0 to 1, or -1 for a camera on a cable. */
        public double battery(ServerLevel level) {
            return field.map(f -> f.power.chargeAt(level.getGameTime(), level.getDefaultClockTime())
                    / FieldPower.CAPACITY).orElse(-1.0);
        }

        /** Whether it is on. In unloaded land a battery is worked out; anything else is as it was last seen. */
        public boolean isRunning(ServerLevel level) {
            if (field.isEmpty() || level.isLoaded(pos)) {
                return powered;
            }
            return FieldPower.runs(battery(level) * FieldPower.CAPACITY, powered);
        }

        public CameraView view() {
            Vec3 pivot = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            double range = CameraDrive.rangeAt(aim.fov());
            CameraView atPivot = new CameraView(pivot, aim.yaw(), aim.pitch(), aim.fov(),
                    ScreenGrid.PICTURE_ASPECT, range);
            return new CameraView(pivot.add(atPivot.forward().scale(LENS_REACH)), aim.yaw(), aim.pitch(),
                    aim.fov(), ScreenGrid.PICTURE_ASPECT, range);
        }

        /** Whether a screen would list it the same way. Where it points changes too often to count. */
        private boolean listsLike(Entry other) {
            return powered == other.powered && name.equals(other.name) && group.equals(other.group)
                    && team.equals(other.team);
        }

        public ScreenPlan.Camera listing() {
            return new ScreenPlan.Camera(pos.asLong(), name, group);
        }
    }

    /** @param overburden how much roof or rock is above it, which weakens its radio */
    public record Field(FieldPower power, double overburden) {
        private static final Codec<Field> CODEC = RecordCodecBuilder.create(in -> in.group(
                RadioRegistry.POWER_CODEC.fieldOf("power").forGetter(Field::power),
                Codec.DOUBLE.fieldOf("overburden").forGetter(Field::overburden)
        ).apply(in, Field::new));
    }

    /** A camera sees daylight. With a thermal module fitted it can be switched to see heat instead. */
    public enum Optics {
        DAYLIGHT, THERMAL_OFF, THERMAL_ON;

        public boolean hasThermal() {
            return this != DAYLIGHT;
        }

        static Optics byName(String name) {
            for (Optics o : values()) {
                if (o.name().equals(name)) {
                    return o;
                }
            }
            return DAYLIGHT;
        }
    }

    private static final SavedDataType<CameraRegistry> TYPE = new SavedDataType<>(
            ModernWarfare.id("cameras"), CameraRegistry::new,
            Entry.CODEC.listOf().xmap(CameraRegistry::new, r -> List.copyOf(r.entries.values())),
            DataFixTypes.LEVEL);

    private final Map<BlockPos, Entry> entries = new HashMap<>();
    private int revision;

    private CameraRegistry() {
    }

    private CameraRegistry(List<Entry> saved) {
        saved.forEach(e -> entries.put(e.pos, e));
    }

    public static CameraRegistry get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Goes up whenever a camera comes, goes, or is listed differently, so screens can tell without comparing. */
    public int revision() {
        return revision;
    }

    public Collection<Entry> all() {
        return entries.values();
    }

    @Nullable
    public Entry at(BlockPos pos) {
        return entries.get(pos);
    }

    public void put(Entry entry) {
        Entry old = entries.put(entry.pos, entry);
        if (old == null || !entry.listsLike(old)) {
            changed();
        } else if (!entry.equals(old)) {
            setDirty();
        }
    }

    public void remove(BlockPos pos) {
        if (entries.remove(pos) != null) {
            changed();
        }
    }

    /** Forgets a camera whose block vanished without telling anyone, for example through a world edit. */
    void forgetIfGone(ServerLevel level, BlockPos pos) {
        if (entries.containsKey(pos) && level.isLoaded(pos)
                && !(level.getBlockState(pos).getBlock() instanceof SecurityCameraBlock)) {
            remove(pos);
        }
    }

    private void changed() {
        revision++;
        setDirty();
    }

    /** "Camera 3": the first number the team has not used. */
    String freshName(String team) {
        for (int n = 1; ; n++) {
            String name = "Camera " + n;
            if (entries.values().stream().noneMatch(e -> e.team.equals(team) && e.name.equalsIgnoreCase(name))) {
                return name;
            }
        }
    }

    List<String> groupsOf(String team) {
        TreeSet<String> groups = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        entries.values().stream().filter(e -> e.team.equals(team) && !e.group.isEmpty()).forEach(e -> groups.add(e.group));
        return List.copyOf(groups);
    }
}
