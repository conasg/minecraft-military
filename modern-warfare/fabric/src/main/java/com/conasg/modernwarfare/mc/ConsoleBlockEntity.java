package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShotTracker;
import com.conasg.modernwarfare.mc.wiring.CableNetwork;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.List;

/**
 * A cruise-missile fire-control console. Holds the dialled-in target (synced for the face) and, on
 * launch, salvo-fires every wired tube. It also tracks the missiles <i>it</i> launched and their
 * status — IN FLIGHT → HIT / SIGNAL LOST — so the operator can follow a salvo. Only shots fired from
 * this console appear (the missile carries an origin-console reference); redstone / command launches
 * don't show up here. Statuses are deliberately coarse: "signal lost" covers crash, expiry, or being
 * shot down without saying which.
 */
public class ConsoleBlockEntity extends WireTerminalBlockEntity {

    /**
     * Ripple fire: tubes in a salvo launch one after another, not as one merged bang — the first
     * on the button press, each following tube after a short, slightly ragged interval (real
     * launchers sequence too; and staggered launches mean staggered impacts on the receiving end).
     */
    private static final int RIPPLE_MIN_TICKS = 6;
    private static final int RIPPLE_JITTER_TICKS = 9; // + 0..8 random per step

    // Transient salvo bookkeeping for the face/status line ("FIRED k/n").
    private int salvoSize;
    private int salvoFired;

    // Wired-tube readiness, recomputed periodically and synced so the UI can show the
    // possible salvo ("TUBES 2 READY / 3 WIRED") before the button is pressed.
    private static final int TUBE_SCAN_INTERVAL = 20;
    private int tubeScanTimer; // starts at 0 -> first tick scans immediately
    private int tubesWired;
    private int tubesReady;

    public static final long POWER_CAPACITY = 2_000L;
    public static final long POWER_DRAW_PER_TICK = 4L;

    private final class ConsoleEnergy extends ThrottledEnergyStorage {
        ConsoleEnergy() {
            super(ConsoleBlockEntity.this, POWER_CAPACITY, 256L, 0L);
        }

        boolean consume(long delta) {
            if (amount < delta) return false;
            amount -= delta;
            markEnergyChanged();
            return true;
        }
    }

    private final ConsoleEnergy screenEnergy = new ConsoleEnergy();
    private boolean screenPowered = true;
    private boolean clientScreenPowered = true;

    @Nullable
    private BlockPos target;
    private String status = "STANDBY";
    private final ConsoleShotTracker shotTracker = new ConsoleShotTracker();

    public ConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.CONSOLE_BE, pos, state);
    }

    public EnergyStorage getScreenEnergy() {
        return screenEnergy;
    }

    public boolean isScreenPowered() {
        return (level != null && level.isClientSide()) ? clientScreenPowered : screenPowered;
    }

    @Override
    public String networkDeviceType() {
        return "FIRE CONSOLE";
    }

    @Override
    public String networkStatusDetail() {
        return status + "  TUBES:" + tubesReady + "/" + tubesWired;
    }

    @Nullable
    public BlockPos target() {
        return target;
    }

    public String status() {
        return status;
    }

    /** Localized display text for the persisted legacy status token. */
    public Component statusComponent() {
        if (status.startsWith("FIRED ")) {
            String[] counts = status.substring("FIRED ".length()).split("/", 2);
            if (counts.length == 2) {
                return Component.translatable("status.modern_warfare.console.fired", counts[0], counts[1]);
            }
        }
        return switch (status) {
            case "STANDBY" -> Component.translatable("status.modern_warfare.console.standby");
            case "READY" -> Component.translatable("status.modern_warfare.console.ready");
            case "NO TARGET" -> Component.translatable("status.modern_warfare.console.no_target");
            case "NO TUBES" -> Component.translatable("status.modern_warfare.console.no_tubes");
            default -> Component.literal(status); // Retain unknown status text from older/custom saves.
        };
    }

    public List<ConsoleShot> shots() {
        return shotTracker.shots();
    }

    /** Launch tubes currently reachable through the network (synced for the UI). */
    public int tubesWired() {
        return tubesWired;
    }

    /** Of those, how many hold a round — the salvo this console could fire right now. */
    public int tubesReady() {
        return tubesReady;
    }

    /** Number of tracked shots still airborne (for the face tally). */
    public int inFlight() {
        return shotTracker.inFlightCount();
    }

    /** Store a new aim-point (server-side) and sync it to the face display. */
    public void setTarget(BlockPos target) {
        if (DimensionInterference.isScrambled(level)) {
            this.status = "SCRAMBLED";
            sync();
            return;
        }
        this.target = target;
        this.status = "READY";
        if (level != null && !level.isClientSide()) {
            level.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
        }
        sync();
    }

    /**
     * Salvo-fire every wired launch tube at the current target: the first round leaves on the
     * button press, the rest ripple out at short ragged intervals. Returns the number of tubes
     * scheduled into the salvo (each registers its shot on the board as it actually fires).
     */
    public int launchAll(ServerLevel server) {
        if (DimensionInterference.isScrambled(server)) {
            this.status = "SCRAMBLED";
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.55f);
            sync();
            return 0;
        }
        if (target == null) {
            this.status = "NO TARGET";
            sync();
            return 0;
        }
        BlockPos aim = target;
        List<BlockPos> tubes = CableNetwork.findLaunchers(server, getBlockPos());
        this.salvoFired = 0;
        this.salvoSize = 0;
        int scheduled = 0;
        int delay = 0;
        for (BlockPos tubePos : tubes) {
            if (!(server.getBlockEntity(tubePos) instanceof LauncherBlockEntity)) {
                continue;
            }
            if (scheduled == 0) {
                fireTube(server, tubePos, aim);
            } else {
                delay += RIPPLE_MIN_TICKS + server.getRandom().nextInt(RIPPLE_JITTER_TICKS);
                BlockPos consolePos = getBlockPos();
                DelayedEffects.schedule(delay, () -> {
                    // The fire order dies with the console (broken mid-salvo = no more launches).
                    if (server.getBlockEntity(consolePos) instanceof ConsoleBlockEntity console) {
                        console.fireTube(server, tubePos, aim);
                    }
                });
            }
            scheduled++;
        }
        this.salvoSize = scheduled;
        if (scheduled == 0) {
            this.status = "NO TUBES";
        } else if (salvoFired > 0 || !"OPENING".equals(status)) {
            this.status = "FIRED " + salvoFired + "/" + scheduled;
        }
        server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_LAUNCH,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 1.0f);
        sync();
        return scheduled;
    }

    /** Fire one tube of the salvo now, registering its shot on the board. */
    private void fireTube(ServerLevel server, BlockPos tubePos, BlockPos aim) {
        if (!(server.getBlockEntity(tubePos) instanceof LauncherBlockEntity tube)) {
            return; // tube broken since the salvo was ordered
        }
        tube.fireAt(aim, missile -> onLaunched(aim, missile));
        if (tube.isOpening()) {
            this.status = "OPENING";
        }
    }

    /** A tube has fired, or could not. */
    private void onLaunched(BlockPos aim, @Nullable CruiseMissileEntity missile) {
        if (missile == null) {
            if ("OPENING".equals(status)) {
                this.status = "TUBE COVERED";
                sync();
            }
            return;
        }
        missile.setOriginConsole(getBlockPos());
        // reportId: entity id for a cruise shot; the stable (negative) mission id for a
        // ballistic shot, which survives the midcourse despawn/respawn.
        shotTracker.track(missile.reportId(), aim);
        salvoFired++;
        this.status = "FIRED " + salvoFired + "/" + Math.max(salvoSize, salvoFired);
        sync();
    }

    /** A launched missile reporting its outcome back (HIT / LOST). */
    public void reportShot(int missileId, ShotStatus result) {
        if (shotTracker.report(missileId, result)) {
            sync();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ConsoleBlockEntity console) {
        console.tickServer((ServerLevel) level);
    }

    private void tickServer(ServerLevel level) {
        boolean changed = false;
        boolean wasPowered = screenPowered;
        screenPowered = !ModernWarfareConfig.requirePower() || screenEnergy.consume(POWER_DRAW_PER_TICK);
        if (screenPowered != wasPowered) {
            changed = true;
        }
        if (!screenPowered) {
            if (changed) sync();
            return;
        }
        if (DimensionInterference.isScrambled(level)) {
            if (tubesWired != 0 || tubesReady != 0 || !"SCRAMBLED".equals(status)) {
                tubesWired = 0;
                tubesReady = 0;
                status = "SCRAMBLED";
                sync();
            }
            return;
        }
        if (--tubeScanTimer <= 0) {
            tubeScanTimer = TUBE_SCAN_INTERVAL;
            int wired = 0;
            int ready = 0;
            for (BlockPos tubePos : CableNetwork.findLaunchers(level, getBlockPos())) {
                if (level.getBlockEntity(tubePos) instanceof LauncherBlockEntity tube) {
                    wired++;
                    if (tube.isLoaded()) {
                        ready++;
                    }
                }
            }
            if (wired != tubesWired || ready != tubesReady) {
                tubesWired = wired;
                tubesReady = ready;
                changed = true;
            }
        }
        // A ballistic shot with no entity may be coasting virtually in the flight manager.
        changed |= shotTracker.tick(missileId -> level.getEntity(missileId) != null
                || BallisticFlightManager.isLive(level, missileId)
                || QuietFlights.isAway(level, missileId));
        if (changed) {
            sync();
        }
    }

    private void sync() {
        setChangedAndSync();
    }

    private void write(ValueOutput out) {
        if (target != null) {
            out.putLong("Target", target.asLong());
        }
        out.putString("Status", status);
        shotTracker.save(out);
        out.putInt("TubesWired", tubesWired);
        out.putInt("TubesReady", tubesReady);
        out.putBoolean("ScrPwr", isScreenPowered());
        out.putLong("ScrEnergy", screenEnergy.getAmount());
    }

    private void read(ValueInput in) {
        this.target = in.getLong("Target").map(BlockPos::of).orElse(null);
        this.status = in.getStringOr("Status", "STANDBY");
        shotTracker.load(in);
        this.tubesWired = in.getIntOr("TubesWired", 0);
        this.tubesReady = in.getIntOr("TubesReady", 0);
        this.clientScreenPowered = in.getBooleanOr("ScrPwr", true);
        this.screenEnergy.setStored(in.getLongOr("ScrEnergy", 0L));
        if (level == null || !level.isClientSide()) {
            this.screenPowered = !ModernWarfareConfig.requirePower() || this.screenEnergy.getAmount() >= POWER_DRAW_PER_TICK;
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        write(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        read(in);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        write(out);
    }
}
