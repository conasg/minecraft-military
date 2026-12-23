package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernwarfare.core.warhead.Warhead;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Holds one attack drone on a 45 degree rail and launches it from exactly where it sits. */
public class DroneRailBlockEntity extends LauncherBlockEntity {

    /** Where a mounted drone is, from the middle of the block's floor; see {@code build_drone_rail.py}. */
    private static final double FORWARD = 0.46;
    private static final double UP = 1.035;
    /** The air that has to be free: this far along the drone's path, and this far to either side of it. */
    private static final int CLEAR_LENGTH = 9;
    private static final double HALF_SPAN = 0.9;
    private static final double BODY_HEIGHT = 0.265;

    public DroneRailBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.DRONE_RAIL_BE, pos, state);
    }

    @Override
    public boolean acceptsRound(ItemStack stack) {
        return stack.getItem() instanceof OwaDroneItem;
    }

    private Direction facing() {
        return getBlockState().getValue(DroneRailBlock.FACING);
    }

    /** The position of a mounted drone, as an entity. */
    public Vec3 mount() {
        return Vec3.atBottomCenterOf(getBlockPos()).add(facing().getUnitVec3().scale(FORWARD)).add(0.0, UP, 0.0);
    }

    private Vec3 upTheRail() {
        return facing().getUnitVec3().add(0.0, 1.0, 0.0).normalize();
    }

    /** Whether nothing solid is in the drone's way. */
    private boolean isPathClear(ServerLevel level) {
        Vec3 along = upTheRail();
        Vec3 side = facing().getClockWise().getUnitVec3().scale(HALF_SPAN);
        Vec3 from = mount().add(0.0, BODY_HEIGHT, 0.0);
        for (int half = 0; half <= CLEAR_LENGTH * 2; half++) {
            for (int wing = -1; wing <= 1; wing++) {
                BlockPos at = BlockPos.containing(from.add(along.scale(half * 0.5)).add(side.scale(wing)));
                if (!at.equals(getBlockPos()) && !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    protected LaunchGate.Answer askToLaunch(ServerLevel server) {
        return isPathClear(server) ? LaunchGate.Answer.GO : LaunchGate.Answer.STUCK;
    }

    @Override
    protected void reportBlocked(ServerLevel server) {
        Broadcasts.nearby(server, Component.translatable("message.modern_warfare.broadcast.rail_blocked",
                getBlockPos().toShortString()), Vec3.atCenterOf(getBlockPos()));
    }

    @Override
    protected void send(CruiseMissileEntity missile, Vec3 target, MissileConfig config, Warhead warhead) {
        Vec3 mount = mount();
        missile.setPos(mount.x, mount.y, mount.z);
        missile.launchFromRail(upTheRail(), target, config, warhead);
    }

    @Override
    public String networkDeviceType() {
        return "DRONE RAIL";
    }

    @Override
    public String networkStatusDetail() {
        return getLevel() instanceof ServerLevel server && !isPathClear(server) ? "BLOCKED"
                : isLoaded() ? "LOADED" : "EMPTY";
    }

    @Override
    protected String scrambledName() {
        return "DRONE RAIL";
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.drone_rail");
    }
}
