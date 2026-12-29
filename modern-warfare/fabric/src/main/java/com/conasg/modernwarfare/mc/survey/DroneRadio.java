package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernwarfare.core.comms.RfAttenuation;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A drone's link to its people: whose it is, where they listen, and how well they hear it. */
public final class DroneRadio {

    /** How far it reaches in the open, in blocks. Field Relays carry it further and a dish anywhere. */
    public static final double REACH = 1200;
    private static final double STEADY = 0.35;

    private final VehicleEntity vehicle;
    private String team = "";
    @Nullable
    private BlockPos base;
    private int signal;

    public DroneRadio(VehicleEntity vehicle) {
        this.vehicle = vehicle;
    }

    public String team() {
        return team;
    }

    @Nullable
    public BlockPos base() {
        return base;
    }

    /** Percent of it getting through. */
    public int signal() {
        return signal;
    }

    public void belongTo(String to, @Nullable BlockPos at) {
        if (!to.isEmpty()) {
            team = to;
        }
        base = at == null ? null : at.immutable();
    }

    /** For one that is right beside its people. */
    void besideBase() {
        signal = 100;
    }

    /** Works out whether its people can hear it. */
    public void listen(ServerLevel level) {
        signal = base == null ? 0 : heardAt(level, base);
    }

    /** How well it would be heard by a screen standing there. */
    public int heardAt(ServerLevel level, BlockPos there) {
        if (team.isEmpty() || DimensionInterference.isScrambled(level)) {
            return 0;
        }
        Vec3 mast = Vec3.atCenterOf(there.above(2));
        double best = CommsWorldRegistry.evaluatePointToPoint(level, team, mast, REACH, STEADY, vehicle.position(), REACH, STEADY).snr();
        EngineeringNetworkApi.UavLinkStatus antenna = EngineeringNetworkApi.evaluateUavLink(level, there, vehicle.blockPosition(),
                RadioPropagation.AntennaTier.SATELLITE, true);
        if (antenna.linked()) {
            best = Math.max(best, antenna.signalPercent() / 100.0);
        }
        best *= 1 - DroneJamming.interference(vehicle);
        return best < RfAttenuation.SQUELCH_CUTOFF ? 0 : Math.clamp(Math.round(best * 100), 1, 100);
    }

    public void save(ValueOutput out) {
        out.putString("SurveyTeam", team);
        if (base != null) {
            out.putLong("SurveyBase", base.asLong());
        }
    }

    public void load(ValueInput in) {
        team = in.getStringOr("SurveyTeam", "");
        base = in.getLong("SurveyBase").map(BlockPos::of).orElse(null);
    }
}
