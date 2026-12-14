package com.conasg.modernengineering.api;

import com.conasg.modernengineering.core.NetworkIdentity;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * Public interface implemented by any {@code BlockEntity} (in Modern Engineering, Modern Warfare,
 * or third-party mods) that participates in the physical + wireless Data network.
 * <p>
 * Devices implementing this interface are automatically discovered by {@link EngineeringNetworkApi} and
 * displayed with live status &amp; signal-loss tracking on the Data Network Monitor.
 */
public interface NetworkDevice {

    /** Short category tag, e.g. {@code "radar"}, {@code "launcher"}, {@code "camera"}, {@code "battery"}. */
    String networkDeviceType();

    /** Human-readable name displayed on monitors (e.g. {@code "North Radar"} or {@code "Battery Bank"}). */
    String networkDisplayName();

    /**
     * Default named VLAN and optional Network Key (defaults to {@link NetworkIdentity#OPEN}).
     * Note: per-block identities assigned via the Network Configurator override this default.
     */
    default NetworkIdentity networkIdentity() {
        return NetworkIdentity.OPEN;
    }

    /** Current live status of this device. */
    default DeviceStatus networkStatus() {
        return DeviceStatus.ONLINE;
    }

    /** Optional short telemetry readout shown on the Data Network Monitor (e.g. {@code "84% Batt"} or {@code "ACTIVE"}). */
    default String networkStatusDetail() {
        return "";
    }

    /**
     * Canonical position identifying this logical device on monitors and in VLAN/mute storage.
     * Multi-block devices (such as wall monitors) override this to return their master tile's
     * position so wiring multiple tiles never creates duplicate rows.
     */
    default BlockPos networkCanonicalPos(BlockPos self) {
        return self;
    }

    /**
     * All block positions belonging to this multi-block device. Multi-block screens return all
     * their tiles so cables attached to any tile bridge seamlessly across the whole display.
     */
    default List<BlockPos> networkMultiblockTiles(BlockPos self) {
        return List.of(self);
    }

    /**
     * True if directly touching blocks of the exact same block class form a bolted-together stack
     * that bridges in {@link com.conasg.modernengineering.core.CircuitGraph} without requiring cables
     * between each unit (e.g. Battery Banks, Solar Panels, SAM Batteries, Missile Silos).
     */
    default boolean bridgesTouchingSameBlock() {
        return false;
    }
}
