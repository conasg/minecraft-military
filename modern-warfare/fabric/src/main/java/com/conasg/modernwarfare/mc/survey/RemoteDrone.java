package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** What a vehicle without any seats has instead of a crew. Everything here is on the server. */
public interface RemoteDrone {

    /** Whose it is, or empty. */
    String team();

    /** Whether its engine runs: it flies, or is about to. */
    boolean isAway();

    /** @param grounded whether any of its wheels touches the ground */
    DriverInput fly(ServerLevel level, VehicleState now, boolean grounded);

    void tick(ServerLevel level);

    /** Shot down or burnt out. */
    void lost(ServerLevel level);

    void save(ValueOutput out);

    void load(ValueInput in);
}
