package com.conasg.modernwarfare.mc;

import java.util.List;
import java.util.function.Consumer;
import com.conasg.modernwarfare.mc.launch.TubeDoors;
import com.conasg.modernwarfare.mc.launch.LaunchTubeBlock;
import com.conasg.modernwarfare.mc.launch.LaunchTube;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a launch tube's designated target, its redstone edge, and its single loaded cruise missile.
 */
public class LauncherBlockEntity extends WireTerminalBlockEntity
        implements ExtendedMenuProvider<BlockPos>, LaunchTube {

    @Nullable
    private BlockPos target;
    private boolean wasPowered;
    /** IFF code stamped onto every missile this tube fires (programmed by a transponder card). */
    private String iffCode = "";

    /** Loaded rounds (reload by hand, hopper, or Create belt). */
    protected final WarfareMagazine magazine;
    protected final TubeDoors doors = new TubeDoors(this);
    /** The launch that is waiting for the doors. */
    @Nullable
    private FireOrder order;

    /** {@code result} is told the missile that left, or null if none did. */
    private record FireOrder(BlockPos target, List<com.conasg.modernwarfare.core.math.Vec3> route, Consumer<@Nullable CruiseMissileEntity> result) {
    }

    /** Which rounds this tube takes — the cruise tube rejects the (heavier) ballistic rounds. */
    public boolean acceptsRound(ItemStack stack) {
        return stack.getItem() instanceof CruiseMissileItem
                && !(stack.getItem() instanceof BallisticMissileItem)
                && !(stack.getItem() instanceof OwaDroneItem);
    }

    @Override
    public String networkDeviceType() {
        return "MISSILE SILO";
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        return isLoaded()
                ? com.conasg.modernengineering.api.DeviceStatus.ONLINE
                : com.conasg.modernengineering.api.DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        return doors.areStuck() ? "COVERED" : isOpening() ? "OPENING" : isLoaded() ? "LOADED" : "EMPTY";
    }

    @Override
    public boolean bridgesTouchingSameBlock() {
        return true;
    }

    public LauncherBlockEntity(BlockPos pos, BlockState state) {
        this(ModernWarfareRegistries.LAUNCHER_BE, pos, state);
    }

    protected LauncherBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                  BlockPos pos, BlockState state) {
        this(type, pos, state, 1);
    }

    protected LauncherBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                  BlockPos pos, BlockState state, int magazineSize) {
        super(type, pos, state);
        this.magazine = new WarfareMagazine(magazineSize, this::acceptsRound, this::setChanged);
    }

    public void setTarget(BlockPos target) {
        this.target = target;
        setChanged();
    }

    @Nullable
    public BlockPos getTarget() {
        return target;
    }

    public boolean wasPowered() {
        return wasPowered;
    }

    public void setWasPowered(boolean powered) {
        if (this.wasPowered != powered) {
            this.wasPowered = powered;
            setChanged();
        }
    }

    @Override
    public WarfareMagazine magazine() {
        return magazine;
    }

    public WarfareMagazine getItemHandler() {
        return magazine;
    }

    public String iffCode() {
        return !iffCode.isEmpty() ? iffCode : teamId();
    }

    public void setIffCode(String code) {
        if (code != null && code.startsWith("t_")) {
            setTeamId(code);
            this.iffCode = "";
        } else {
            this.iffCode = code == null ? "" : code;
        }
        setChanged();
    }

    /**
     * Hardware-required IFF rule: bare munitions (no IFF Transponder installed in the Assembly
     * Bench) squawk {@code ""} so friendly air defenses treat them as unknown tracks unless
     * deconflicted via {@code WPN HOLD} / {@code EMCON}. Installed transponders squawk the
     * launching team's ID (or legacy custom code).
     */
    protected String resolveOutboundIff(com.conasg.modernwarfare.mc.munition.MunitionConfig cfg) {
        if (!cfg.hasIff()) {
            return "";
        }
        String code = cfg.iffCode();
        if (TransponderItem.TEAM_IFF_MARKER.equals(code) || code.startsWith("t_")) {
            String effective = iffCode();
            return !effective.isEmpty() ? effective : code;
        }
        return code;
    }

    public boolean isLoaded() {
        return !magazine.isEmpty();
    }

    /**
     * Fire at {@code target}, using up a loaded round. Returns the missile, or {@code null} if nothing left
     * the tube, or not yet: a covered tube opens its doors first.
     */
    @Nullable
    public final CruiseMissileEntity fireAt(@Nullable BlockPos target) {
        return fireAt(target, List.of(), missile -> { });
    }

    /** As {@link #fireAt(BlockPos)}; {@code result} hears how it ended, now or once the doors have opened. */
    @Nullable
    public final CruiseMissileEntity fireAt(@Nullable BlockPos target,
                                            Consumer<@Nullable CruiseMissileEntity> result) {
        return fireAt(target, List.of(), result);
    }

    /** The same, but it first goes round by these places. Anything that flies an arc goes straight there. */
    @Nullable
    public final CruiseMissileEntity fireAt(@Nullable BlockPos target, List<com.conasg.modernwarfare.core.math.Vec3> route,
                                            Consumer<@Nullable CruiseMissileEntity> result) {
        if (target == null || !(getLevel() instanceof ServerLevel server) || !isLoaded()) {
            result.accept(null);
            return null;
        }
        if (DimensionInterference.isScrambled(server)) {
            Broadcasts.nearby(server, DimensionInterference.scrambledMessage(server, scrambledName()),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 0.55f);
            result.accept(null);
            return null;
        }
        switch (askToLaunch(server)) {
            case GO -> {
                order = null;
                CruiseMissileEntity missile = launch(server, target);
                if (missile != null) {
                    missile.follow(route);
                }
                result.accept(missile);
                return missile;
            }
            case WAIT -> order = new FireOrder(target, route, result);
            case STUCK -> {
                reportBlocked(server);
                result.accept(null);
            }
        }
        return null;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LauncherBlockEntity tube) {
        if (level instanceof ServerLevel server) {
            tube.doors.tick(server);
            FireOrder waiting = tube.order;
            if (waiting != null) {
                if (tube.doors.areStuck()) {
                    tube.order = null;
                    waiting.result.accept(null);
                } else {
                    tube.fireAt(waiting.target, waiting.route, waiting.result);
                }
            }
            LaunchTubeBlock.refresh(server, pos, tube.magazine);
        }
    }

    @Override
    public TubeDoors doors() {
        return doors;
    }

    /** Whether a launch is waiting for the doors. */
    public boolean isOpening() {
        return order != null;
    }

    /** Whether the way out is clear. WAIT means it soon may be: ask again next tick. */
    protected LaunchGate.Answer askToLaunch(ServerLevel server) {
        return doors.ask(server);
    }

    protected void reportBlocked(ServerLevel server) {
        doors.reportBlocked(server);
    }

    protected String scrambledName() {
        return "LAUNCHER";
    }

    /** Sends the loaded round on its way. Null if it cannot reach {@code target}. */
    @Nullable
    protected CruiseMissileEntity launch(ServerLevel server, BlockPos target) {
        // The loaded round decides everything: warhead AND airframe.
        ItemStack round = magazine.getStackInSlot(0);
        CruiseMissileItem roundItem = round.getItem() instanceof CruiseMissileItem cmi ? cmi : null;
        CruiseMissileEntity missile = roundItem != null
                ? roundItem.spawnAirframe(server)
                : new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, server);
        send(missile, Vec3.atCenterOf(target),
                roundItem != null ? roundItem.airframeConfig() : MissileConfig.defaults(),
                CruiseMissileItem.warheadOf(round));
        com.conasg.modernwarfare.mc.munition.MunitionConfig cfg =
                com.conasg.modernwarfare.mc.munition.MunitionConfig.of(round);
        missile.setMunitionConfig(cfg);
        if (!(missile instanceof OwaDroneEntity) && !(missile instanceof BallisticMissileEntity)) {
            missile.enableBuiltInChaff();
        }
        missile.setRoundItem(round.getItem()); // recovers the warhead if the flight is saved+reloaded
        missile.setIffCode(resolveOutboundIff(cfg)); // hardware-required IFF: bare rounds squawk ""
        server.addFreshEntity(missile);
        magazine.extractItem(0, 1, false);
        return missile;
    }

    /** Puts the missile where it starts and gives it its orders. */
    protected void send(CruiseMissileEntity missile, Vec3 target, MissileConfig config, Warhead warhead) {
        Vec3 launchPos = Vec3.atCenterOf(getBlockPos().above());
        missile.setPos(launchPos.x, launchPos.y, launchPos.z);
        missile.launch(target, config, warhead);
    }

    // --- menu (single loading slot) ---

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return getBlockPos();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.launcher");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new LauncherMenu(containerId, playerInventory, getBlockPos());
    }

    @Override
    protected void dropOwnedContents(Level level, BlockPos pos) {
        magazine.dropContents(level, pos);
        if (level instanceof ServerLevel server) {
            doors.shut(server);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (target != null) {
            out.putInt("TargetX", target.getX());
            out.putInt("TargetY", target.getY());
            out.putInt("TargetZ", target.getZ());
        }
        out.putBoolean("WasPowered", wasPowered);
        if (!iffCode.isEmpty()) {
            out.putString("IffCode", iffCode);
        }
        magazine.save(out.child("Magazine"));
        doors.save(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (in.getInt("TargetX").isPresent()) {
            target = new BlockPos(in.getIntOr("TargetX", 0), in.getIntOr("TargetY", 0), in.getIntOr("TargetZ", 0));
        }
        wasPowered = in.getBooleanOr("WasPowered", false);
        this.iffCode = in.getStringOr("IffCode", "");
        in.child("Magazine").ifPresent(magazine::load);
        doors.load(in);
    }
}
