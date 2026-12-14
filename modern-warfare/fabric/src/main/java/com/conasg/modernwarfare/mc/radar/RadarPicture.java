package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Owns a radar's IFF, hostile glow, contact-audio, and client-scope presentation state. */
public final class RadarPicture {

    private final RadarBlockEntity owner;
    private final Set<Integer> glowing = new HashSet<>();
    private final Set<Integer> friendlyIds = new HashSet<>();
    private final Set<Long> knownTracks = new HashSet<>();
    private List<ScopeBlip> blips = new ArrayList<>();
    private int ammoLoaded;
    private int ammoCapacity;

    public RadarPicture(RadarBlockEntity owner) {
        this.owner = owner;
    }

    public void update(ServerLevel level, Collection<Track> tracks, String iffCode) {
        interrogate(level, tracks, iffCode);
        if (!glowing.isEmpty()) {
            releaseGlow(level);
        }
        blipNewContacts(level, tracks);
    }

    public void snapshot(ServerLevel level, Collection<Track> tracks, double range) {
        BlockPos radarPos = owner.getBlockPos();
        net.minecraft.world.phys.Vec3 center = net.minecraft.world.phys.Vec3.atCenterOf(radarPos);
        Set<Integer> engaged = new HashSet<>();
        int loaded = 0;
        int capacity = 0;
        for (BatteryBlockEntity battery : BatteryBlockEntity.activeBatteries()) {
            if (battery.getLevel() == level && battery.isLinkedTo(radarPos)) {
                engaged.addAll(battery.engagedTargetIds());
                loaded += battery.loadedCount();
                capacity += BatteryBlockEntity.CAPACITY;
            }
        }
        ammoLoaded = loaded;
        ammoCapacity = capacity;

        List<ScopeBlip> next = new ArrayList<>();
        for (Track track : tracks) {
            next.add(new ScopeBlip(track.id(),
                    (float) (track.position().x() - center.x),
                    (float) (track.position().z() - center.z),
                    (float) track.velocity().x(), (float) track.velocity().z(),
                    (float) track.confidence(), engaged.contains((int) track.id()), false,
                    friendlyIds.contains((int) track.id())));
        }
        AABB area = new AABB(radarPos).inflate(range);
        for (Entity entity : level.getEntities((Entity) null, area,
                candidate -> candidate instanceof CruiseMissileEntity missile
                        && missile.isInterceptor() && candidate.isAlive())) {
            net.minecraft.world.phys.Vec3 velocity = entity.getDeltaMovement().scale(20.0);
            next.add(new ScopeBlip(entity.getId(),
                    (float) (entity.getX() - center.x), (float) (entity.getZ() - center.z),
                    (float) velocity.x, (float) velocity.z, 1.0f, false, true, true));
        }
        blips = next;
    }

    public void clear(ServerLevel level) {
        releaseGlow(level);
        friendlyIds.clear();
        knownTracks.clear();
        blips = new ArrayList<>();
    }

    public boolean isFriendly(int trackId) {
        return friendlyIds.contains(trackId);
    }

    public List<ScopeBlip> blips() {
        return blips;
    }

    public int ammoLoaded() {
        return ammoLoaded;
    }

    public int ammoCapacity() {
        return ammoCapacity;
    }

    public void saveClientSnapshot(ValueOutput out) {
        ScopeBlip.saveAll(out, "Blips", blips);
        out.putInt("AmmoLoaded", ammoLoaded);
        out.putInt("AmmoCapacity", ammoCapacity);
    }

    public void loadClientSnapshot(ValueInput in) {
        blips = ScopeBlip.loadAll(in, "Blips");
        ammoLoaded = in.getIntOr("AmmoLoaded", 0);
        ammoCapacity = in.getIntOr("AmmoCapacity", 0);
    }

    private void interrogate(ServerLevel level, Collection<Track> tracks, String iffCode) {
        friendlyIds.clear();
        if (iffCode.isEmpty()) {
            return;
        }
        for (Track track : tracks) {
            if (track.id() < 0) {
                if (iffCode.equals(BallisticFlightManager.get(level).squawk((int) track.id()))) {
                    friendlyIds.add((int) track.id());
                }
            } else {
                Entity entity = level.getEntity((int) track.id());
                if (entity != null && Iff.isFriendly(iffCode, entity)) {
                    friendlyIds.add((int) track.id());
                }
            }
        }
    }

    private void updateGlow(ServerLevel level, Collection<Track> tracks) {
        Set<Integer> current = new HashSet<>();
        for (Track track : tracks) {
            if (!friendlyIds.contains((int) track.id())) {
                current.add((int) track.id());
            }
        }
        for (int id : current) {
            if (glowing.add(id)) {
                RadarGlowRegistry.claim(level, id, owner);
            }
        }
        glowing.removeIf(id -> {
            if (!current.contains(id)) {
                RadarGlowRegistry.release(level, id, owner);
                return true;
            }
            return false;
        });
    }

    private void blipNewContacts(ServerLevel level, Collection<Track> tracks) {
        boolean fresh = false;
        Set<Long> current = new HashSet<>();
        for (Track track : tracks) {
            current.add(track.id());
            fresh |= !knownTracks.contains(track.id());
        }
        knownTracks.clear();
        knownTracks.addAll(current);
        if (fresh) {
            level.playSound(null, owner.getBlockPos(), ModernWarfareSounds.RADAR_DETECT, SoundSource.BLOCKS,
                    ModernWarfareSounds.DETECT_VOLUME, ModernWarfareSounds.DETECT_PITCH);
        }
    }

    private void releaseGlow(ServerLevel level) {
        for (int id : glowing) {
            RadarGlowRegistry.release(level, id, owner);
        }
        glowing.clear();
    }
}
