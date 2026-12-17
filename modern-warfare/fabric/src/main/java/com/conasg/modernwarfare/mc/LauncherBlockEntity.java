package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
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
public class LauncherBlockEntity extends WireTerminalBlockEntity implements ExtendedMenuProvider<BlockPos> {

    @Nullable
    private BlockPos target;
    private boolean wasPowered;
    /** IFF code stamped onto every missile this tube fires (programmed by a transponder card). */
    private String iffCode = "";

    /** Loaded rounds (reload by hand, hopper, or Create belt). */
    protected final WarfareMagazine magazine;

    /** Which rounds this tube takes — the cruise tube rejects the (heavier) ballistic rounds. */
    public boolean acceptsRound(ItemStack stack) {
        return stack.getItem() instanceof CruiseMissileItem
                && !(stack.getItem() instanceof BallisticMissileItem);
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
        return isLoaded() ? "LOADED" : "EMPTY";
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
     * Fire a missile at {@code target}, consuming the loaded round. Returns the spawned missile, or
     * {@code null} (no-op) if there's no target, no missile loaded, or we're on the client. Shared by
     * the redstone edge and the console (the console tags the returned missile to track its outcome).
     */
    @Nullable
    public CruiseMissileEntity fireAt(@Nullable BlockPos target) {
        if (target == null || !(getLevel() instanceof ServerLevel server) || !isLoaded()) {
            return null;
        }
        if (DimensionInterference.isScrambled(server)) {
            Broadcasts.nearby(server, DimensionInterference.scrambledMessage(server, "LAUNCHER"),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 0.55f);
            return null;
        }
        // The loaded round decides everything: warhead AND airframe (a cruise round flies the
        // default profile; an OWA drone round flies the slow Shahed profile from the same tube).
        ItemStack round = magazine.getStackInSlot(0);
        CruiseMissileItem roundItem = round.getItem() instanceof CruiseMissileItem cmi ? cmi : null;
        CruiseMissileEntity missile = roundItem != null
                ? roundItem.spawnAirframe(server)
                : new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, server);
        Vec3 launchPos = Vec3.atCenterOf(getBlockPos().above());
        missile.setPos(launchPos.x, launchPos.y, launchPos.z);
        missile.launch(Vec3.atCenterOf(target),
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
        // The OWA attack drone has its own launch bark; cruise rounds get the missile bark.
        server.playSound(null, getBlockPos(),
                missile instanceof OwaDroneEntity ? ModernWarfareSounds.OWA_LAUNCH : ModernWarfareSounds.MISSILE_LAUNCH,
                SoundSource.BLOCKS, ModernWarfareSounds.LAUNCH_VOLUME, ModernWarfareSounds.MISSILE_LAUNCH_PITCH);
        return missile;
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
    }
}
