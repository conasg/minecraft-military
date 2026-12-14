package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Unified flexible utility cable carrying BOTH Power and Data (AE2-style):
 * <ul>
 *   <li>Click any block or device to anchor, then click subsequent blocks to auto-chain spans
 *       ({@code A -> B -> C -> D}). Sneak + right-click air (or click the same point again) to stop.</li>
 *   <li>Context-aware smart tension: pulls {@code TAUT} indoors, on racks, and between machines,
 *       while draping with natural catenary sag on outdoor Insulators, Antennas, and long spans
 *       (adjustable anytime with the dedicated {@link CableTensionerItem}).</li>
 *   <li>Click anywhere on a machine, monitor, or Conduit Gland to auto-snap cleanly to the nearest
 *       rear/side terminal socket — zero port-type rejections.</li>
 *   <li>Right-click severed dangling ends to grab and splice them back together.</li>
 * </ul>
 */
public final class CableSpoolItem extends Item {

    public static final double GRAB_REACH = 6.5;

    private final CableType cableType;

    public CableSpoolItem(Properties properties, CableType cableType) {
        super(properties);
        this.cableType = cableType;
    }

    public CableType cableType() {
        return cableType;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();

        if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
            // 1. Aiming at a severed dangling cable -> grab / splice!
            InteractionResult spliceResult = tryGrabOrSplice(serverLevel, player, stack);
            if (spliceResult != null) {
                return spliceResult;
            }
        }

        BlockPos clickedPos = context.getClickedPos();
        BlockState state = level.getBlockState(clickedPos);
        if (state.getCollisionShape(level, clickedPos).isEmpty()) {
            return InteractionResult.PASS;
        }

        CableAnchorData clickedAnchor = computeAnchor(level, clickedPos, state, context.getClickedFace(),
                context.getClickLocation(), cableType);
        if (clickedAnchor == null) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.gland_wrong_face"));
            }
            return InteractionResult.FAIL;
        }

        CableAnchorData existing = stack.get(ModernEngineeringRegistries.CABLE_ANCHOR);

        if (existing == null) {
            if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                String denyKey = CableWorldManager.get(serverLevel)
                        .checkPinCapacity(serverLevel, clickedPos, clickedAnchor.pinPoint(), cableType, null);
                if (denyKey != null) {
                    player.sendOverlayMessage(Component.translatable(denyKey));
                    return InteractionResult.FAIL;
                }
                stack.set(ModernEngineeringRegistries.CABLE_ANCHOR, clickedAnchor);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_set", clickedPos.toShortString()));
                level.playSound(null, clickedAnchor.px(), clickedAnchor.py(), clickedAnchor.pz(),
                        SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.6f, 1.3f);
            }
            return InteractionResult.SUCCESS;
        }

        double dist = existing.pinPoint().distanceTo(clickedAnchor.pinPoint());
        if (dist < 0.25) {
            if (!level.isClientSide()) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
            }
            return InteractionResult.SUCCESS;
        }
        if (dist > cableType.spec().maxSpan()) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.too_far",
                        (int) cableType.spec().maxSpan()));
            }
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
            if (!LightSwitchBlock.validateAndAuthorizeDoorLink(serverLevel, existing.blockPos(), clickedPos, player)) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                return InteractionResult.FAIL;
            }
            CableWorldManager manager = CableWorldManager.get(serverLevel);
            UUID ignoreId = existing.sourceCableId().orElse(null);

            String denyStart = manager.checkPinCapacity(serverLevel, existing.blockPos(), existing.pinPoint(), cableType, ignoreId);
            if (denyStart != null) {
                player.sendOverlayMessage(Component.translatable(denyStart));
                return InteractionResult.FAIL;
            }
            String denyEnd = manager.checkPinCapacity(serverLevel, clickedPos, clickedAnchor.pinPoint(), cableType, ignoreId);
            if (denyEnd != null) {
                player.sendOverlayMessage(Component.translatable(denyEnd));
                return InteractionResult.FAIL;
            }

            CableTension tension = resolveAutoTension(serverLevel, existing.blockPos(), clickedPos);
            boolean drape = shouldDrapeToGround(serverLevel, existing.blockPos(), clickedPos);
            boolean wasReanchor = existing.sourceCableId().isPresent();
            existing.sourceCableId().ifPresent(id -> manager.removeCableSilent(serverLevel, id));

            CableEndpoint start = existing.toEndpoint();
            CableEndpoint end = clickedAnchor.toEndpoint();
            manager.placeCable(serverLevel, cableType, start, end, tension, drape);

            if (!wasReanchor && player.isShiftKeyDown()) {
                // Opt-in Sneak-chaining: keep destination anchored to string A -> B -> C poles quickly
                stack.set(ModernEngineeringRegistries.CABLE_ANCHOR, clickedAnchor);
                player.sendOverlayMessage(Component.translatable(
                        "message.modern_engineering.placed_chained", String.format("%.1f", dist)));
            } else {
                // Default: single clean span and release anchor immediately
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(wasReanchor
                        ? Component.translatable("message.modern_engineering.reanchored")
                        : Component.translatable("message.modern_engineering.placed", String.format("%.1f", dist)));
            }
            level.playSound(null, clickedAnchor.px(), clickedAnchor.py(), clickedAnchor.pz(),
                    SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7f, 1.2f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && stack.has(ModernEngineeringRegistries.CABLE_ANCHOR)) {
            if (!level.isClientSide()) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 0.9f);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
            InteractionResult spliceResult = tryGrabOrSplice(serverLevel, player, stack);
            if (spliceResult != null) {
                return spliceResult;
            }
        }
        return InteractionResult.PASS;
    }

    @Nullable
    private InteractionResult tryGrabOrSplice(ServerLevel level, Player player, ItemStack stack) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        CableWorldManager manager = CableWorldManager.get(level);
        CableState targeted = manager.findTargetedDangling(
                new Vec3d(eye.x, eye.y, eye.z),
                new Vec3d(look.x, look.y, look.z),
                GRAB_REACH
        );
        if (targeted == null) {
            return null;
        }

        CableEndpoint targetPinned = targeted.start().pinned() ? targeted.start() : targeted.end();
        CableAnchorData existing = stack.get(ModernEngineeringRegistries.CABLE_ANCHOR);

        if (existing == null) {
            CableAnchorData grabbed = CableAnchorData.fromEndpoint(targetPinned, Optional.of(targeted.id()));
            stack.set(ModernEngineeringRegistries.CABLE_ANCHOR, grabbed);
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.grabbed_loose"));
            Vec3d pt = targetPinned.pinPoint();
            level.playSound(null, pt.x(), pt.y(), pt.z(),
                    SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.55f, 1.4f);
            return InteractionResult.SUCCESS;
        }

        if (existing.sourceCableId().isPresent() && existing.sourceCableId().get().equals(targeted.id())) {
            stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
            return InteractionResult.SUCCESS;
        }

        double dist = existing.pinPoint().distanceTo(targetPinned.pinPoint());
        if (dist < 0.25) {
            stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
            return InteractionResult.SUCCESS;
        }
        if (dist > cableType.spec().maxSpan()) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.too_far",
                    (int) cableType.spec().maxSpan()));
            return InteractionResult.FAIL;
        }

        BlockPos targetBlock = targetPinned.anchorBlock() != null
                ? new BlockPos(targetPinned.anchorBlock().x(), targetPinned.anchorBlock().y(), targetPinned.anchorBlock().z())
                : existing.blockPos();
        CableTension tension = resolveAutoTension(level, existing.blockPos(), targetBlock);
        boolean drape = shouldDrapeToGround(level, existing.blockPos(), targetBlock);
        existing.sourceCableId().ifPresent(id -> manager.removeCableSilent(level, id));
        manager.removeCableSilent(level, targeted.id());
        manager.placeCable(level, cableType, existing.toEndpoint(), targetPinned, tension, drape);
        stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
        player.sendOverlayMessage(Component.translatable("message.modern_engineering.spliced"));
        Vec3d mid = existing.pinPoint().lerp(targetPinned.pinPoint(), 0.5);
        level.playSound(null, mid.x(), mid.y(), mid.z(),
                SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.45f, 1.75f);
        return InteractionResult.SUCCESS;
    }

    /**
     * Simple, predictable placement tension:
     * <ul>
     *   <li>{@code Cable Rack <-> Cable Rack} -> {@link CableTension#TAUT} (straight along the rail).</li>
     *   <li>Everything else -> {@link CableTension#NORMAL} (natural gravity; use the Cable Tensioner
     *       tool anytime to pull any cable taut or add extra slack).</li>
     * </ul>
     */
    public static CableTension resolveAutoTension(Level level, BlockPos a, BlockPos b) {
        Block ba = level.getBlockState(a).getBlock();
        Block bb = level.getBlockState(b).getBlock();
        if (ba instanceof CableRackBlock && bb instanceof CableRackBlock) {
            return CableTension.TAUT;
        }
        return CableTension.NORMAL;
    }

    /**
     * Cables flow naturally onto the floor/ground by default EXCEPT on dedicated aerial pole runs
     * (Ceramic Insulators / Antennas) or straight Cable Rack rails.
     */
    public static boolean shouldDrapeToGround(Level level, BlockPos a, BlockPos b) {
        Block ba = level.getBlockState(a).getBlock();
        Block bb = level.getBlockState(b).getBlock();
        if (ba instanceof CableRackBlock && bb instanceof CableRackBlock) {
            return false;
        }
        if (isOverheadPoleBlock(ba) || isOverheadPoleBlock(bb)) {
            return false;
        }
        return true;
    }

    private static boolean isOverheadPoleBlock(Block b) {
        return b instanceof InsulatorBlock
                || b instanceof PoleTransformerBlock
                || b instanceof SubstationTransformerBlock
                || b instanceof HvBushingBlock
                || b instanceof ShortRangeAntennaBlock
                || b instanceof LongRangeAntennaBlock
                || b instanceof SatelliteDishBlock;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        CableAnchorData anchor = stack.get(ModernEngineeringRegistries.CABLE_ANCHOR);
        if (anchor != null) {
            if (anchor.sourceCableId().isPresent()) {
                tooltip.accept(Component.translatable("tooltip.modern_engineering.spool.grabbed"));
            } else {
                tooltip.accept(Component.translatable("tooltip.modern_engineering.spool.anchored", anchor.blockPos().toShortString()));
            }
        } else {
            tooltip.accept(Component.translatable("tooltip.modern_engineering.spool.cable"));
        }
    }

    @Nullable
    public static CableAnchorData computeAnchor(BlockPos pos, BlockState state, Direction face,
                                                Vec3 clickLoc, CableType cableType) {
        return computeAnchor(null, pos, state, face, clickLoc, cableType);
    }

    /**
     * Computes a crisp snapped attachment point for the given block. Clicking ANY face of a
     * {@link CablePortProvider} or {@link ConduitGlandBlock} automatically picks the cleanest
     * exposed terminal socket — zero frustrating face-rejection errors.
     */
    @Nullable
    public static CableAnchorData computeAnchor(@Nullable Level level, BlockPos pos, BlockState state,
                                                Direction face, Vec3 clickLoc, CableType cableType) {
        double radius = cableType.spec().radius();
        if (state.getBlock() instanceof InsulatorBlock) {
            Vec3d tip = InsulatorBlock.attachmentTip(pos, state, radius);
            Direction dir = state.getValue(InsulatorBlock.FACING);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(),
                    dir.getStepX(), dir.getStepY(), dir.getStepZ());
        }
        if (state.getBlock() instanceof JunctionHubBlock) {
            Vec3d tip = JunctionHubBlock.attachmentTip(pos, state, radius);
            Direction dir = state.getValue(JunctionHubBlock.FACING);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(),
                    dir.getStepX(), dir.getStepY(), dir.getStepZ());
        }
        if (state.getBlock() instanceof CableRackBlock) {
            Vec3d tip = CableRackBlock.attachmentPoint(pos, state, cableType.domain(), radius);
            Direction dir = state.getValue(CableRackBlock.FACING);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(),
                    dir.getStepX(), dir.getStepY(), dir.getStepZ());
        }
        if (state.getBlock() instanceof ConduitGlandBlock) {
            Direction.Axis axis = state.getValue(ConduitGlandBlock.AXIS);
            Direction portFace = face;
            if (face.getAxis() != axis) {
                // Zero-fuss snap: clicking a side of a Conduit Gland snaps to the nearest exposed axial port face
                Direction posDir = ConduitGlandBlock.positiveDirection(axis);
                Direction negDir = ConduitGlandBlock.negativeDirection(axis);
                boolean posExp = isPortExposed(level, pos, posDir);
                boolean negExp = isPortExposed(level, pos, negDir);
                if (posExp && !negExp) {
                    portFace = posDir;
                } else if (negExp && !posExp) {
                    portFace = negDir;
                } else {
                    Vec3d clickVec = new Vec3d(clickLoc.x, clickLoc.y, clickLoc.z);
                    Vec3d posPt = ConduitGlandBlock.attachmentPoint(pos, state, posDir, cableType);
                    Vec3d negPt = ConduitGlandBlock.attachmentPoint(pos, state, negDir, cableType);
                    portFace = (posPt != null && negPt != null
                            && posPt.distanceToSq(clickVec) <= negPt.distanceToSq(clickVec)) ? posDir : negDir;
                }
            }
            Vec3d tip = ConduitGlandBlock.attachmentPoint(pos, state, portFace, cableType);
            if (tip == null) {
                return null;
            }
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(),
                    portFace.getStepX(), portFace.getStepY(), portFace.getStepZ());
        }
        if (state.getBlock() instanceof BreakerPanelBlock) {
            Vec3d tip = BreakerPanelBlock.attachmentPoint(pos, state, clickLoc, radius);
            Direction dir = state.getValue(BreakerPanelBlock.FACING);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(),
                    dir.getStepX(), dir.getStepY(), dir.getStepZ());
        }
        if (state.getBlock() instanceof ShortRangeAntennaBlock) {
            Vec3d tip = ShortRangeAntennaBlock.coaxFeedPoint(pos, radius);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(), 0.0, 1.0, 0.0);
        }
        if (state.getBlock() instanceof LongRangeAntennaBlock) {
            BlockPos base = LongRangeAntennaBlock.basePosOf(pos, state);
            Vec3d tip = LongRangeAntennaBlock.coaxFeedPoint(base, radius);
            return new CableAnchorData(base, tip.x(), tip.y(), tip.z(), 0.0, 1.0, 0.0);
        }
        if (state.getBlock() instanceof SatelliteDishBlock) {
            Vec3d tip = SatelliteDishBlock.coaxFeedPoint(pos, radius);
            return new CableAnchorData(pos, tip.x(), tip.y(), tip.z(), 0.0, 1.0, 0.0);
        }
        if (state.getBlock() instanceof CablePortProvider provider) {
            List<CablePortProvider.CablePort> ports = provider.cablePorts(state);
            if (!ports.isEmpty()) {
                Vec3d clickVec = new Vec3d(clickLoc.x, clickLoc.y, clickLoc.z);
                boolean faceBlocked = provider.blocksFace(state, face);
                CablePortProvider.CablePort bestSameFace = null;
                double bestSameFaceScore = Double.MAX_VALUE;
                CablePortProvider.CablePort bestExposed = null;
                double bestExposedScore = Double.MAX_VALUE;
                CablePortProvider.CablePort bestFallback = null;
                double bestFallbackScore = Double.MAX_VALUE;

                for (CablePortProvider.CablePort port : ports) {
                    if (!port.accepts(cableType)) {
                        continue;
                    }
                    Vec3d pin = port.worldPin(pos, radius);
                    double d2 = pin.distanceToSq(clickVec);
                    boolean exposed = isPortExposed(level, pos, port.face());

                    if (!faceBlocked && port.face() == face && d2 < bestSameFaceScore) {
                        bestSameFaceScore = d2;
                        bestSameFace = port;
                    }
                    if (exposed && d2 < bestExposedScore) {
                        bestExposedScore = d2;
                        bestExposed = port;
                    }
                    if (d2 < bestFallbackScore) {
                        bestFallbackScore = d2;
                        bestFallback = port;
                    }
                }
                CablePortProvider.CablePort chosen = bestSameFace != null
                        ? bestSameFace
                        : (bestExposed != null ? bestExposed : bestFallback);
                if (chosen == null) {
                    return null;
                }
                Vec3d pin = chosen.worldPin(pos, radius);
                Direction pf = chosen.face();
                return new CableAnchorData(pos, pin.x(), pin.y(), pin.z(),
                        pf.getStepX(), pf.getStepY(), pf.getStepZ());
            }
        }

        double lx = clickLoc.x - pos.getX();
        double ly = clickLoc.y - pos.getY();
        double lz = clickLoc.z - pos.getZ();

        switch (face.getAxis()) {
            case X -> {
                ly = snapFaceCoord(ly);
                lz = snapFaceCoord(lz);
            }
            case Y -> {
                lx = snapFaceCoord(lx);
                lz = snapFaceCoord(lz);
            }
            case Z -> {
                lx = snapFaceCoord(lx);
                ly = snapFaceCoord(ly);
            }
        }

        double offset = radius + 0.015;
        double px = pos.getX() + lx + face.getStepX() * offset;
        double py = pos.getY() + ly + face.getStepY() * offset;
        double pz = pos.getZ() + lz + face.getStepZ() * offset;
        return new CableAnchorData(pos, px, py, pz, face.getStepX(), face.getStepY(), face.getStepZ());
    }

    private static boolean isPortExposed(@Nullable Level level, BlockPos pos, Direction face) {
        if (level == null) {
            return true;
        }
        BlockPos neighbor = pos.relative(face);
        BlockState ns = level.getBlockState(neighbor);
        return ns.getCollisionShape(level, neighbor).isEmpty();
    }

    private static double snapFaceCoord(double v) {
        if (v < 0.30) {
            return 3.0 / 16.0;
        }
        if (v > 0.70) {
            return 13.0 / 16.0;
        }
        return 0.5;
    }

    @Nullable
    public static CableEndpoint toEndpoint(@Nullable Level level, BlockPos pos, BlockState state, Direction face,
                                           Vec3 clickLoc, CableType cableType) {
        CableAnchorData data = computeAnchor(level, pos, state, face, clickLoc, cableType);
        if (data == null) {
            return null;
        }
        return CableEndpoint.pinned(
                new BlockCoord(pos.getX(), pos.getY(), pos.getZ()),
                data.pinPoint(),
                new Vec3d(data.nx(), data.ny(), data.nz())
        );
    }
}
