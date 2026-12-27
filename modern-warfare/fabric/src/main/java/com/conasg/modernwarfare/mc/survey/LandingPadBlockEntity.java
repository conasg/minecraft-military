package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** One of the four parts of a pad. The master remembers its drone, wherever that is, and fills its tank whenever it stands here. */
public final class LandingPadBlockEntity extends WireTerminalBlockEntity {

    public static final int LITRES = 60;
    private static final int POUR = 5;
    private static final int CHECKS = 10;
    /** Litres that run over between two checks. */
    private static final double FLOWS = 0.25;

    private double litres;
    @Nullable
    private UUID drone;
    /** Whether the last one it had was shot down, until there is a new one. */
    private boolean bereaved;

    public LandingPadBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.LANDING_PAD_BE, pos, state);
    }

    @Override
    public String networkDeviceType() {
        return "LANDING PAD";
    }

    @Override
    public String networkStatusDetail() {
        return drone == null ? "EMPTY" : "DRONE PAIRED";
    }

    public double litres() {
        return litres;
    }

    /** The part that does the work for all four. */
    LandingPadBlockEntity master() {
        return level != null && level.getBlockEntity(LandingPadBlock.master(getBlockPos(), getBlockState())) instanceof LandingPadBlockEntity one ? one : this;
    }

    @Override
    public BlockPos networkCanonicalPos(BlockPos self) {
        return LandingPadBlock.master(self, getBlockState());
    }

    /** The middle of the whole pad, on top. */
    Vec3 middle() {
        return LandingPadBlock.middle(getBlockPos(), getBlockState());
    }

    boolean isBereaved() {
        return bereaved;
    }

    /** Its drone, on it or in the air, or null if it has none or nobody knows where that is. */
    @Nullable
    VehicleEntity drone(ServerLevel level) {
        return drone != null && level.getEntity(drone) instanceof VehicleEntity one && !one.isRemoved() && !one.damage().isWreck() && one.survey() != null ? one : null;
    }

    void lose(UUID which) {
        if (which.equals(drone)) {
            drone = null;
            bereaved = true;
            setChanged();
        }
    }

    void tick(ServerLevel level) {
        if ((level.getGameTime() + getBlockPos().asLong()) % CHECKS != 0) {
            return;
        }
        VehicleEntity here = standing(level);
        SurveyDrone guest = here == null ? null : here.survey();
        if (here == null || guest == null) {
            return;
        }
        if (!here.getUUID().equals(drone)) {
            VehicleEntity old = drone(level);
            SurveyDrone away = old == null ? null : old.survey();
            if (away != null && away.isAway()) {
                return; // it is coming back here
            }
            drone = here.getUUID();
            bereaved = false;
            setChanged();
            level.playSound(null, getBlockPos(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.6f, 1.6f);
        }
        guest.belongTo(teamId(), getBlockPos());
        double fills = Math.min(FLOWS, Math.min(litres, here.spec().fuel().litres() - here.fuel().litres()));
        if (fills > 0 && !here.damage().isHoled()) {
            here.takeFuel(fills);
            litres -= fills;
            setChanged();
        }
    }

    @Nullable
    private VehicleEntity standing(ServerLevel level) {
        List<VehicleEntity> all = level.getEntitiesOfClass(VehicleEntity.class, new AABB(middle(), middle()).inflate(0.8, 0.6, 0.8),
                v -> v.survey() != null && !v.survey().isAway() && !v.damage().isWreck() && v.state().up().y() > 0.9
                        && Math.abs(v.getX() - middle().x) < 0.8 && Math.abs(v.getZ() - middle().z) < 0.8);
        return all.isEmpty() ? null : all.getFirst();
    }

    /** Somebody pours a can in, or crouching, draws one out. */
    void pour(ServerLevel level, Player player, ItemStack can) {
        boolean out = player.isSecondaryUseActive();
        int room = (int) (out ? litres : LITRES - litres);
        int moved = Math.min(Math.min(POUR, out ? JerrycanItem.space(can) : JerrycanItem.litres(can)), room);
        if (moved > 0) {
            litres += out ? -moved : moved;
            if (out || !player.hasInfiniteMaterials()) {
                JerrycanItem.setLitres(can, JerrycanItem.litres(can) + (out ? moved : -moved));
            }
            setChanged();
            level.playSound(null, getBlockPos(), out ? SoundEvents.BUCKET_FILL : SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7f, 0.9f);
        }
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.landing_pad.diesel", (int) litres, LITRES));
    }

    void tell(Player player) {
        if (level instanceof ServerLevel server) {
            VehicleEntity one = drone(server);
            SurveyDrone mine = one == null ? null : one.survey();
            String how = mine == null ? "empty" : mine.isAway() ? "away" : "ready";
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.landing_pad." + how, (int) litres, LITRES));
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putDouble("Litres", litres);
        out.storeNullable("Drone", UUIDUtil.CODEC, drone);
        out.putBoolean("Bereaved", bereaved);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        litres = in.getDoubleOr("Litres", 0);
        drone = in.read("Drone", UUIDUtil.CODEC).orElse(null);
        bereaved = in.getBooleanOr("Bereaved", false);
    }
}
