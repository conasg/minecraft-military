package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfare;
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
import java.util.TreeSet;

/**
 * Every security camera placed in a dimension, with what a screen needs to know about it. Screens can list
 * and aim cameras from here without loading the land they stand on.
 */
public final class CameraRegistry extends SavedData {

    /** Distance from the pivot to the front of the lens, so the housing is never in the picture. */
    private static final double LENS_REACH = 0.42;
    private static final double FIELD_OF_VIEW = 50.0;
    private static final double RANGE = 96.0;

    /**
     * @param powered whether it had power when last loaded
     */
    public record Entry(BlockPos pos, String name, String group, String team, float yaw, float pitch,
                        boolean powered) {

        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.STRING.optionalFieldOf("group", "").forGetter(Entry::group),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Entry::team),
                Codec.FLOAT.fieldOf("yaw").forGetter(Entry::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Entry::pitch),
                Codec.BOOL.optionalFieldOf("powered", true).forGetter(Entry::powered)
        ).apply(in, Entry::new));

        public CameraView view() {
            Vec3 pivot = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            CameraView atPivot = new CameraView(pivot, yaw, pitch, FIELD_OF_VIEW, ScreenGrid.PICTURE_ASPECT, RANGE);
            return new CameraView(pivot.add(atPivot.forward().scale(LENS_REACH)), yaw, pitch,
                    FIELD_OF_VIEW, ScreenGrid.PICTURE_ASPECT, RANGE);
        }

        public ScreenPlan.Camera listing() {
            return new ScreenPlan.Camera(pos.asLong(), name, group);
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

    /** Goes up whenever anything here changes, so screens can tell without comparing. */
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

    void put(Entry entry) {
        if (!entry.equals(entries.put(entry.pos, entry))) {
            changed();
        }
    }

    void remove(BlockPos pos) {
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
