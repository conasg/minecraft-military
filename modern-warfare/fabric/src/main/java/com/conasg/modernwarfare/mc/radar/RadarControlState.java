package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;

/** Persistent operator policy and runtime power state for one radar installation. */
public final class RadarControlState {

    private boolean active = true;
    private int categoryMask = TargetCategory.defaultMask();
    private String iffCode = "";
    private FireDoctrine doctrine = FireDoctrine.FREE;
    private LayerMode samMode = LayerMode.AUTO;
    private LayerMode abmMode = LayerMode.AUTO;
    private LayerMode laserMode = LayerMode.AUTO;
    private LayerMode ciwsMode = LayerMode.AUTO;
    private boolean jammerEnabled = true;
    private WeaponPriority weaponPriority = WeaponPriority.SMART;
    private final RadarEnergyStorage energy;
    private boolean powered = true;
    private boolean requiresPower;

    public RadarControlState(int energyCapacity, int maxReceive, Runnable onEnergyChanged) {
        this.energy = new RadarEnergyStorage(energyCapacity, maxReceive, onEnergyChanged);
    }

    /** Begin one server sweep, consuming upkeep when required. */
    public boolean beginSweep(boolean requiresPower, int upkeepFe) {
        this.requiresPower = requiresPower;
        if (!active) {
            return false;
        }
        if (requiresPower && !energy.drain(upkeepFe)) {
            powered = false;
            return false;
        }
        powered = true;
        return true;
    }

    /** Apply operator policy and report whether existing tracks must be invalidated. */
    public boolean applyConfig(boolean active, int categoryMask) {
        int sanitizedMask = TargetCategory.sanitizeMask(categoryMask);
        boolean invalidateTracks = !active || this.categoryMask != sanitizedMask;
        this.active = active;
        this.categoryMask = sanitizedMask;
        return invalidateTracks;
    }

    public boolean active() {
        return active;
    }

    public int categoryMask() {
        return categoryMask;
    }

    public String iffCode() {
        return iffCode;
    }

    public void setIffCode(String iffCode) {
        this.iffCode = iffCode == null ? "" : iffCode;
    }

    public FireDoctrine doctrine() {
        return doctrine;
    }

    public LayerMode samMode() {
        return samMode;
    }

    public LayerMode abmMode() {
        return abmMode;
    }

    public LayerMode laserMode() {
        return laserMode;
    }

    public LayerMode ciwsMode() {
        return ciwsMode;
    }

    public boolean jammerEnabled() {
        return jammerEnabled;
    }

    public void applyDoctrine(FireDoctrine doctrine, LayerMode samMode, LayerMode abmMode,
                              LayerMode laserMode, LayerMode ciwsMode, boolean jammerEnabled) {
        this.doctrine = doctrine != null ? doctrine : FireDoctrine.FREE;
        this.samMode = samMode != null ? samMode : LayerMode.AUTO;
        this.abmMode = abmMode != null ? abmMode : LayerMode.AUTO;
        this.laserMode = laserMode != null ? laserMode : LayerMode.AUTO;
        this.ciwsMode = ciwsMode != null ? ciwsMode : LayerMode.AUTO;
        this.jammerEnabled = jammerEnabled;
    }

    public WeaponPriority weaponPriority() {
        return weaponPriority;
    }

    public void setWeaponPriority(WeaponPriority priority) {
        weaponPriority = priority;
    }

    public boolean operational() {
        return active && (!requiresPower || powered);
    }

    public EnergyStorage energy() {
        return energy;
    }

    public boolean drainEnergy(int amount) {
        return energy.drain(amount);
    }

    public int energyStored() {
        return energy.storedInt();
    }

    public boolean powered() {
        return powered;
    }

    public boolean requiresPower() {
        return requiresPower;
    }

    public void save(ValueOutput out) {
        out.putBoolean("Active", active);
        out.putInt("Categories", categoryMask);
        if (!iffCode.isEmpty()) {
            out.putString("IffCode", iffCode);
        }
        out.putString("Doctrine", doctrine.id());
        out.putString("SamMode", samMode.id());
        out.putString("AbmMode", abmMode.id());
        out.putString("LaserMode", laserMode.id());
        out.putString("CiwsMode", ciwsMode.id());
        out.putBoolean("JammerOn", jammerEnabled);
        out.putString("WeaponPriority", weaponPriority.id());
        out.putInt("Energy", energy.storedInt());
    }

    public void load(ValueInput in) {
        active = in.getBooleanOr("Active", true);
        categoryMask = in.getIntOr("Categories", TargetCategory.defaultMask());
        iffCode = in.getStringOr("IffCode", "");
        doctrine = FireDoctrine.byId(in.getStringOr("Doctrine", FireDoctrine.FREE.id()));
        samMode = LayerMode.byId(in.getStringOr("SamMode", LayerMode.AUTO.id()));
        abmMode = LayerMode.byId(in.getStringOr("AbmMode", LayerMode.AUTO.id()));
        laserMode = LayerMode.byId(in.getStringOr("LaserMode", LayerMode.AUTO.id()));
        ciwsMode = LayerMode.byId(in.getStringOr("CiwsMode", LayerMode.AUTO.id()));
        jammerEnabled = in.getBooleanOr("JammerOn", true);
        weaponPriority = WeaponPriority.byId(in.getStringOr("WeaponPriority", ""));
        energy.setStored(in.getIntOr("Energy", 0));
    }

    public void saveRuntime(ValueOutput out) {
        out.putBoolean("Powered", powered);
        out.putBoolean("RequiresPower", requiresPower);
    }

    public void loadRuntime(ValueInput in) {
        powered = in.getBooleanOr("Powered", true);
        requiresPower = in.getBooleanOr("RequiresPower", false);
    }
}
