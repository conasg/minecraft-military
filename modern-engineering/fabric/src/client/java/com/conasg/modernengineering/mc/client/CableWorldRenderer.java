package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableInitializer;
import com.conasg.modernengineering.core.CableRaycast;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.CableAnchorData;
import com.conasg.modernengineering.mc.CableCuttersItem;
import com.conasg.modernengineering.mc.CableSpoolItem;
import com.conasg.modernengineering.mc.CableTensionerItem;
import com.conasg.modernengineering.mc.CableTesterItem;
import com.conasg.modernengineering.mc.ConcealedWiringToolItem;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.LevelTopologyContext;
import com.conasg.modernengineering.mc.LevelVoxelCollider;
import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Renders all synchronized flexible cables, Cutter cut/delete highlights, Spool splice/snap
 * indicators + live tensioned previews, and x-ray Circuit Tracer overlays through walls.
 */
final class CableWorldRenderer {

    private record CableDrawItem(CableState state, Vec3d[] nodes, int overrideRgb, boolean fullBright, int segHighlight) {
    }

    private static final double VIEW_DISTANCE = 160.0;

    private static CableState cachedPreview;
    private static Vec3d lastPreviewStart;
    private static Vec3d lastPreviewEnd;
    private static CableType lastPreviewType;
    private static CableTension lastPreviewTension;
    private static long lastPreviewTick = -1L;

    private CableWorldRenderer() {
    }

    static void clearPreview() {
        cachedPreview = null;
        lastPreviewStart = null;
        lastPreviewEnd = null;
        lastPreviewType = null;
        lastPreviewTension = null;
        lastPreviewTick = -1L;
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }

        boolean shadowPass = IrisRenderGuard.isShadowPass();
        var allEntries = ClientCableStore.entries();
        if (shadowPass && allEntries.isEmpty()) {
            return;
        }

        Vec3 cam = mc.gameRenderer.mainCamera().position();
        Vec3d camPos = new Vec3d(cam.x, cam.y, cam.z);
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        long gameTime = level.getGameTime();
        PoseStack poseStack = new PoseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();

        // Fast batched shadow-pass path: skip all tool raycasts, x-ray overlays, concealed wires, and previews.
        if (shadowPass) {
            List<CableDrawItem> solidBatch = new ArrayList<>();
            for (ClientCableStore.Entry entry : allEntries) {
                CableState state = entry.state();
                if (state.type().isConcealed() || !state.bounds(VIEW_DISTANCE).contains(camPos)) {
                    continue;
                }
                solidBatch.add(new CableDrawItem(state, entry.interpolatedNodes(gameTime, partialTick), -1, false, -1));
            }
            if (!solidBatch.isEmpty()) {
                poseStack.pushPose();
                poseStack.translate(-cam.x, -cam.y, -cam.z);
                collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE, (poseEntry, vc) -> {
                    for (CableDrawItem item : solidBatch) {
                        CableTubeDraw.drawCable(poseEntry.pose(), vc, level, item.nodes(), item.state().spec(),
                                item.state().start(), item.state().end(), -1, false, -1);
                    }
                });
                poseStack.popPose();
            }
            return;
        }

        Vec3 eyeMc = player.getEyePosition(partialTick);
        Vec3 lookMc = player.getLookAngle();
        Vec3d eye = new Vec3d(eyeMc.x, eyeMc.y, eyeMc.z);
        Vec3d look = new Vec3d(lookMc.x, lookMc.y, lookMc.z);

        // 1. Check cutter targeting
        CableRaycast.Hit cutterHit = null;
        boolean cutterRemoveWhole = false;
        if (isHoldingCutters(player)) {
            cutterHit = CableRaycast.raycast(eye, look, CableCuttersItem.CUT_REACH, 0.12, ClientCableStore.states());
            if (cutterHit != null) {
                for (ClientCableStore.Entry entry : ClientCableStore.entries()) {
                    if (entry.state().id().equals(cutterHit.cableId())) {
                        cutterRemoveWhole = player.isShiftKeyDown() || entry.state().isCompletelyLoose();
                        break;
                    }
                }
            }
        }

        // 1b. Check Cable Tensioner targeting (highlights aimed intact physical cable in crisp cyan!)
        UUID tensionerCableId = null;
        if (isHoldingTensioner(player)) {
            CableRaycast.Hit tHit = CableRaycast.raycast(eye, look, CableTensionerItem.REACH, 0.14, ClientCableStore.states());
            if (tHit != null) {
                for (ClientCableStore.Entry entry : ClientCableStore.entries()) {
                    if (entry.state().id().equals(tHit.cableId())
                            && entry.state().isIntactLink()
                            && !entry.state().type().isConcealed()) {
                        tensionerCableId = tHit.cableId();
                        break;
                    }
                }
            }
        }

        // 2. Check Circuit Tracer & Concealed Wiring Tool state
        ItemStack heldTester = findTester(player);
        ItemStack heldWiringTool = findConcealedWiringTool(player);
        boolean revealConcealed = heldWiringTool != null || heldTester != null || isHoldingCutters(player);
        CircuitGraph.TraceResult activeTrace = null;
        if (heldTester != null) {
            activeTrace = computeClientTrace(mc, level, heldTester, eye, look);
        }

        // 3. Check spool dangling-cable targeting (matches ANY dangling cable!)
        ItemStack heldSpool = findAnySpool(player);
        CableState spliceTarget = null;
        if (heldSpool != null) {
            List<CableState> dangling = new ArrayList<>();
            for (CableState c : ClientCableStore.states()) {
                if (c.start().pinned() ^ c.end().pinned()) {
                    dangling.add(c);
                }
            }
            if (!dangling.isEmpty()) {
                CableRaycast.Hit hit = CableRaycast.raycast(eye, look, CableSpoolItem.GRAB_REACH, 0.14, dangling);
                if (hit != null) {
                    for (CableState c : dangling) {
                        if (c.id().equals(hit.cableId())) {
                            spliceTarget = c;
                            break;
                        }
                    }
                }
            }
        }

        // 4. Batch-render all visible world cables (1 draw submission for solid + 1 for x-ray overlays)
        UUID hitCableId = cutterHit != null ? cutterHit.cableId() : null;
        int hitSeg = cutterHit != null ? cutterHit.segmentIndex() : -1;
        UUID spliceTargetId = spliceTarget != null ? spliceTarget.id() : null;
        int traceColor = (activeTrace != null && activeTrace.domain() == CableDomain.POWER) ? 0xFFCC28 : 0x2BFF7A;

        List<CableDrawItem> solidBatch = new ArrayList<>();
        List<CableDrawItem> xrayBatch = new ArrayList<>();

        for (ClientCableStore.Entry entry : allEntries) {
            CableState state = entry.state();
            if (!state.bounds(VIEW_DISTANCE).contains(camPos)) {
                continue;
            }
            if (state.type().isConcealed()) {
                if (!revealConcealed) {
                    continue;
                }
                Vec3d[] nodes = state.nodes();
                boolean isCutterTarget = state.id().equals(hitCableId);
                boolean isTraced = activeTrace != null && activeTrace.cableIds().contains(state.id());
                int concealedRgb = isCutterTarget ? 0xFF2A1F : (isTraced ? traceColor : 0x2CF0C8);
                xrayBatch.add(new CableDrawItem(state, nodes, concealedRgb, true, -1));
                continue;
            }
            Vec3d[] nodes = entry.interpolatedNodes(gameTime, partialTick);
            boolean isCutterTarget = state.id().equals(hitCableId);
            boolean isTensionerTarget = state.id().equals(tensionerCableId);
            boolean isSpliceTarget = state.id().equals(spliceTargetId);
            boolean isTraced = activeTrace != null && activeTrace.cableIds().contains(state.id());

            int overrideRgb = -1;
            boolean fullBright = false;
            int segHighlight = -1;

            if (isCutterTarget) {
                if (cutterRemoveWhole) {
                    overrideRgb = 0xFF2A1F;
                    fullBright = true;
                } else {
                    segHighlight = hitSeg;
                }
            } else if (isTensionerTarget) {
                overrideRgb = player.isShiftKeyDown() ? 0xFFB830 : 0x38E6FF;
                fullBright = true;
            } else if (isSpliceTarget) {
                overrideRgb = 0x38E878;
                fullBright = true;
            }

            solidBatch.add(new CableDrawItem(state, nodes, overrideRgb, fullBright, segHighlight));
            if (isTraced) {
                xrayBatch.add(new CableDrawItem(state, nodes, traceColor, false, -1));
            }
        }

        if (!solidBatch.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(-cam.x, -cam.y, -cam.z);
            collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE, (poseEntry, vc) -> {
                for (CableDrawItem item : solidBatch) {
                    CableTubeDraw.drawCable(poseEntry.pose(), vc, level, item.nodes(), item.state().spec(),
                            item.state().start(), item.state().end(), item.overrideRgb(), item.fullBright(), item.segHighlight());
                }
            });
            poseStack.popPose();
        }
        if (!xrayBatch.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(-cam.x, -cam.y, -cam.z);
            collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE_XRAY, (poseEntry, vc) -> {
                for (CableDrawItem item : xrayBatch) {
                    CableTubeDraw.drawCable(poseEntry.pose(), vc, level, item.nodes(), item.state().spec(),
                            item.state().start(), item.state().end(), item.overrideRgb(), true, -1);
                    if (item.fullBright()) {
                        Vec3d[] nodes = item.nodes();
                        CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, nodes[0], 0.07, item.overrideRgb());
                        CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, nodes[nodes.length - 1], 0.07, item.overrideRgb());
                    }
                }
            });
            poseStack.popPose();
        }

        // 5. Render x-ray node markers on traced glands & anchor endpoints
        if (activeTrace != null && !activeTrace.isEmpty()) {
            final CircuitGraph.TraceResult fTrace = activeTrace;
            final int fTraceRgb = traceColor;
            poseStack.pushPose();
            poseStack.translate(-cam.x, -cam.y, -cam.z);
            collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE_XRAY, (poseEntry, vc) -> {
                for (BlockCoord g : fTrace.glandBlocks()) {
                    CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, g.center(), 0.14, fTraceRgb);
                }
                for (BlockCoord a : fTrace.anchorBlocks()) {
                    if (!fTrace.glandBlocks().contains(a)) {
                        CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, a.center(), 0.085, fTraceRgb);
                    }
                }
            });
            poseStack.popPose();
        }

        // 6. Render crisp snap-slot marker(s) whenever holding any spool and aiming at a block
        if (heldSpool != null && spliceTarget == null) {
            HitResult hitResult = mc.hitResult;
            if (hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = bhr.getBlockPos();
                BlockState blockState = level.getBlockState(pos);
                if (!blockState.getCollisionShape(level, pos).isEmpty()) {
                    CableType heldType = ((CableSpoolItem) heldSpool.getItem()).cableType();
                    CableAnchorData snap = CableSpoolItem.computeAnchor(
                            level, pos, blockState, bhr.getDirection(), bhr.getLocation(), heldType);

                    // If the block declares explicit ports, show all compatible sockets through X-ray
                    // so the player immediately sees rear/side lugs (even when looking at front glass!)
                    if (blockState.getBlock() instanceof CablePortProvider provider) {
                        List<CablePortProvider.CablePort> ports = provider.cablePorts(blockState);
                        double r = heldType.spec().radius();
                        poseStack.pushPose();
                        poseStack.translate(-cam.x, -cam.y, -cam.z);
                        collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE_XRAY, (poseEntry, vc) -> {
                            for (CablePortProvider.CablePort port : ports) {
                                Vec3d p = port.worldPin(pos, r);
                                boolean compat = port.accepts(heldType);
                                int col;
                                if (!compat) {
                                    col = 0x553030;
                                } else if (port.requiredDomain() == CableDomain.POWER) {
                                    col = 0xFFCC28;
                                } else if (port.requiredDomain() == CableDomain.DATA) {
                                    col = 0xFF8828;
                                } else {
                                    col = 0x4CF2C8;
                                }
                                double size = (snap != null && p.distanceToSq(snap.pinPoint()) < 0.002) ? 0.068 : 0.042;
                                CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, p, size, col);
                            }
                            if (snap == null) {
                                // Red indicator on blocked face (e.g. front monitor glass)
                                Vec3 loc = bhr.getLocation();
                                CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc,
                                        new Vec3d(loc.x, loc.y, loc.z), 0.055, 0xFF3636);
                            }
                        });
                        poseStack.popPose();
                    } else if (snap != null) {
                        Vec3d markerPt = snap.pinPoint();
                        int markerRgb = heldType.domain() == CableDomain.DATA ? 0xFF9C38 : 0x4CF2C8;
                        poseStack.pushPose();
                        poseStack.translate(-cam.x, -cam.y, -cam.z);
                        collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE, (poseEntry, vc) ->
                                CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, markerPt, 0.048, markerRgb));
                        poseStack.popPose();
                    }
                }
            }
        }

        // 7. Render live draped placement / splice preview if holding an anchored spool
        submitPlacementPreview(mc, level, player, cam, poseStack, collector, partialTick, gameTime, spliceTarget);

        // 8. Render crisp x-ray preview when holding the short-range Internal Wiring Tool
        if (heldWiringTool != null) {
            submitConcealedPreview(mc, level, player, heldWiringTool, cam, poseStack, collector, partialTick);
        }
    }

    private static CircuitGraph.TraceResult computeClientTrace(
            Minecraft mc, Level level, ItemStack testerStack, Vec3d eye, Vec3d look
    ) {
        LevelTopologyContext topo = new LevelTopologyContext(level);
        CableRaycast.Hit hit = CableRaycast.raycast(eye, look, CableTesterItem.TRACE_REACH, 0.14, ClientCableStore.states());
        if (hit != null) {
            for (CableState c : ClientCableStore.states()) {
                if (c.id().equals(hit.cableId())) {
                    return CircuitGraph.traceFromCable(c, ClientCableStore.states(), topo);
                }
            }
        }
        if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos bp = bhr.getBlockPos();
            BlockCoord coord = new BlockCoord(bp.getX(), bp.getY(), bp.getZ());
            String mode = CableTesterItem.modeOf(testerStack);
            if ("data".equals(mode)) {
                return CircuitGraph.traceFromBlock(coord, CableDomain.DATA, ClientCableStore.states(), topo);
            }
            if ("power".equals(mode)) {
                return CircuitGraph.traceFromBlock(coord, CableDomain.POWER, ClientCableStore.states(), topo);
            }
            CircuitGraph.TraceResult p = CircuitGraph.traceFromBlock(coord, CableDomain.POWER, ClientCableStore.states(), topo);
            if (!p.cableIds().isEmpty()) {
                return p;
            }
            return CircuitGraph.traceFromBlock(coord, CableDomain.DATA, ClientCableStore.states(), topo);
        }
        return null;
    }

    private static void submitPlacementPreview(
            Minecraft mc,
            Level level,
            LocalPlayer player,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float partialTick,
            long gameTime,
            CableState spliceTarget
    ) {
        ItemStack spoolStack = findAnchoredSpool(player);
        if (spoolStack == null) {
            clearPreview();
            return;
        }
        CableSpoolItem spool = (CableSpoolItem) spoolStack.getItem();
        CableAnchorData anchor = spoolStack.get(ModernEngineeringRegistries.CABLE_ANCHOR);
        if (anchor == null) {
            clearPreview();
            return;
        }
        CableType type = spool.cableType();

        CableEndpoint endEndpoint;
        BlockPos targetBlockPos = null;
        boolean splicingPreview = false;
        if (spliceTarget != null
                && (anchor.sourceCableId().isEmpty() || !anchor.sourceCableId().get().equals(spliceTarget.id()))) {
            endEndpoint = spliceTarget.start().pinned() ? spliceTarget.start() : spliceTarget.end();
            splicingPreview = true;
        } else {
            HitResult hitResult = mc.hitResult;
            if (hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = bhr.getBlockPos();
                BlockState blockState = level.getBlockState(pos);
                CableEndpoint snapped = !blockState.getCollisionShape(level, pos).isEmpty()
                        ? CableSpoolItem.toEndpoint(level, pos, blockState, bhr.getDirection(), bhr.getLocation(), type)
                        : null;
                if (snapped != null) {
                    endEndpoint = snapped;
                    targetBlockPos = pos;
                } else {
                    endEndpoint = handEndpoint(player, partialTick);
                }
            } else {
                endEndpoint = handEndpoint(player, partialTick);
            }
        }

        Vec3d startPt = anchor.pinPoint();
        Vec3d endPt = endEndpoint.pinPoint();
        double dist = startPt.distanceTo(endPt);
        if (dist < 0.2 || dist > type.spec().maxSpan() * 1.4) {
            return;
        }
        boolean tooFar = dist > type.spec().maxSpan();
        CableTension tension = targetBlockPos != null
                ? CableSpoolItem.resolveAutoTension(level, anchor.blockPos(), targetBlockPos)
                : CableTension.NORMAL;
        boolean drape = targetBlockPos != null
                ? CableSpoolItem.shouldDrapeToGround(level, anchor.blockPos(), targetBlockPos)
                : true;

        boolean needsSolve = cachedPreview == null
                || lastPreviewType != type
                || lastPreviewTension != tension
                || lastPreviewStart == null || lastPreviewStart.distanceToSq(startPt) > 0.0004
                || lastPreviewEnd == null || (lastPreviewEnd.distanceToSq(endPt) > 0.0025 && gameTime - lastPreviewTick >= 2)
                || gameTime - lastPreviewTick >= 10;

        if (needsSolve) {
            cachedPreview = CableInitializer.createPreview(
                    type,
                    anchor.toEndpoint(),
                    endEndpoint,
                    tension,
                    drape,
                    new LevelVoxelCollider(level)
            );
            lastPreviewStart = startPt;
            lastPreviewEnd = endPt;
            lastPreviewType = type;
            lastPreviewTension = tension;
            lastPreviewTick = gameTime;
        }

        if (cachedPreview == null) {
            return;
        }
        Vec3d[] previewNodes = cachedPreview.nodes();
        int previewColor = tooFar ? 0xEE3322 : (splicingPreview ? 0x38E878 : 0x3CE6B8);

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE, (poseEntry, vc) ->
                CableTubeDraw.drawCable(poseEntry.pose(), vc, level, previewNodes, type.spec(),
                        cachedPreview.start(), cachedPreview.end(), previewColor, true, -1));
        poseStack.popPose();
    }

    private static CableEndpoint handEndpoint(LocalPlayer player, float partialTick) {
        Vec3 hand = player.getEyePosition(partialTick)
                .add(player.getLookAngle().scale(0.65))
                .add(0.0, -0.28, 0.0);
        Vec3d pt = new Vec3d(hand.x, hand.y, hand.z);
        return CableEndpoint.pinned(new BlockCoord(pt.floorX(), pt.floorY(), pt.floorZ()), pt, Vec3d.UP);
    }

    private static boolean isHoldingCutters(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).getItem() instanceof CableCuttersItem) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHoldingTensioner(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).getItem() instanceof CableTensionerItem) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack findTester(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof CableTesterItem) {
                return stack;
            }
        }
        return null;
    }

    private static ItemStack findAnySpool(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof CableSpoolItem) {
                return stack;
            }
        }
        return null;
    }

    private static void submitConcealedPreview(
            Minecraft mc,
            Level level,
            LocalPlayer player,
            ItemStack toolStack,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float partialTick
    ) {
        CableAnchorData anchor = toolStack.get(ModernEngineeringRegistries.CABLE_ANCHOR);
        BlockPos aimedPos = null;
        HitResult hitResult = mc.hitResult;
        if (hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos bp = bhr.getBlockPos();
            if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
                aimedPos = bp;
            }
        }
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);

        if (anchor == null) {
            // Show subtle target highlight on aimed block before anchoring
            if (aimedPos != null) {
                Vec3d pt = new Vec3d(aimedPos.getX() + 0.5, aimedPos.getY() + 0.5, aimedPos.getZ() + 0.5);
                poseStack.pushPose();
                poseStack.translate(-cam.x, -cam.y, -cam.z);
                collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE_XRAY, (poseEntry, vc) ->
                        CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, pt, 0.085, 0x38FF9C));
                poseStack.popPose();
            }
            return;
        }

        BlockPos fromPos = anchor.blockPos();
        Vec3d startPt = new Vec3d(fromPos.getX() + 0.5, fromPos.getY() + 0.5, fromPos.getZ() + 0.5);

        boolean snappedToBlock = aimedPos != null;
        Vec3d endPt;
        if (snappedToBlock) {
            endPt = new Vec3d(aimedPos.getX() + 0.5, aimedPos.getY() + 0.5, aimedPos.getZ() + 0.5);
        } else {
            // Looking into open air beyond range: trail a clean line from the anchor to the held tool
            // off to the side of the screen (never draw a snap-square glued to the crosshair!).
            Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
            right = right.lengthSqr() < 1e-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
            Vec3 camUp = right.cross(look).normalize();
            double side = (player.getOffhandItem() == toolStack && player.getMainHandItem() != toolStack) ? -0.32 : 0.32;
            Vec3 tip = eye.add(look.scale(0.75)).add(right.scale(side)).add(camUp.scale(-0.26));
            endPt = new Vec3d(tip.x, tip.y, tip.z);
        }

        double dist = startPt.distanceTo(endPt);
        boolean tooFar = dist > ConcealedWiringToolItem.MAX_SPAN;
        boolean alreadyLinked = snappedToBlock && hasClientConcealedLink(fromPos, aimedPos);
        int col = tooFar ? 0xFF3636 : (alreadyLinked ? 0xFFB830 : 0x38FF9C);
        Vec3d[] pts = new Vec3d[]{startPt, endPt};
        BlockCoord endCoord = snappedToBlock
                ? new BlockCoord(aimedPos.getX(), aimedPos.getY(), aimedPos.getZ())
                : new BlockCoord(endPt.floorX(), endPt.floorY(), endPt.floorZ());
        CableEndpoint epA = CableEndpoint.pinned(new BlockCoord(fromPos.getX(), fromPos.getY(), fromPos.getZ()), startPt, Vec3d.UP);
        CableEndpoint epB = CableEndpoint.pinned(endCoord, endPt, Vec3d.UP);
        final boolean drawEndMarker = snappedToBlock;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, ModernEngineeringRenderTypes.CABLE_XRAY, (poseEntry, vc) -> {
            CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, startPt, 0.095, 0x38FF9C);
            if (dist >= 0.25) {
                CableTubeDraw.drawCable(poseEntry.pose(), vc, level, pts, CableType.CONCEALED.spec(),
                        epA, epB, col, true, -1);
                if (drawEndMarker) {
                    CableTubeDraw.drawSnapMarker(poseEntry.pose(), vc, endPt, 0.085, col);
                }
            }
        });
        poseStack.popPose();
    }

    private static boolean hasClientConcealedLink(BlockPos a, BlockPos b) {
        BlockCoord ca = new BlockCoord(a.getX(), a.getY(), a.getZ());
        BlockCoord cb = new BlockCoord(b.getX(), b.getY(), b.getZ());
        for (CableState c : ClientCableStore.states()) {
            if (!c.type().isConcealed() || !c.isIntactLink()) {
                continue;
            }
            BlockCoord s = c.start().anchorBlock();
            BlockCoord e = c.end().anchorBlock();
            if ((ca.equals(s) && cb.equals(e)) || (ca.equals(e) && cb.equals(s))) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack findConcealedWiringTool(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof ConcealedWiringToolItem) {
                return stack;
            }
        }
        return null;
    }

    private static ItemStack findAnchoredSpool(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof CableSpoolItem && stack.has(ModernEngineeringRegistries.CABLE_ANCHOR)) {
                return stack;
            }
        }
        return null;
    }
}
