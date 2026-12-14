package com.conasg.modernengineering.api;

import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Implemented by blocks (in Modern Engineering, Modern Warfare, or third-party mods) that expose
 * explicit physical cable attachment sockets—keeping cables cleanly off front screen glass, solar
 * panels, LCD readouts, and launch hatches while giving players crisp glowing snap targets.
 */
public interface CablePortProvider {

    /**
     * A single physical cable lug on a block.
     *
     * @param localOffset    position in block-local {@code [0..1]^3} coordinates on the surface of {@code face}
     * @param face           outward surface normal direction of the port
     * @param requiredDomain {@code POWER}, {@code DATA}, or {@code null} for universal/combined lugs
     */
    record CablePort(Vec3d localOffset, Direction face, @Nullable CableDomain requiredDomain) {
        public boolean accepts(CableType type) {
            return requiredDomain == null || type.carries(requiredDomain);
        }

        public Vec3d worldPin(BlockPos pos, double cableRadius) {
            double out = cableRadius + 0.015;
            return new Vec3d(
                    pos.getX() + localOffset.x() + face.getStepX() * out,
                    pos.getY() + localOffset.y() + face.getStepY() * out,
                    pos.getZ() + localOffset.z() + face.getStepZ() * out
            );
        }
    }

    /** Returns all physical cable ports available on this block in its current {@code state}. */
    List<CablePort> cablePorts(BlockState state);

    /**
     * True if clicking {@code clickedFace} should never attach a cable (e.g. front CRT glass,
     * photovoltaic solar cells, or missile launch hatches).
     */
    default boolean blocksFace(BlockState state, Direction clickedFace) {
        return false;
    }

    /** Optional translation key shown when no port on this block accepts the held cable type. */
    default String blockedFaceMessageKey() {
        return "message.modern_engineering.port_incompatible_cable";
    }

    /**
     * Helper to rotate a port defined in canonical {@code NORTH}-facing block space (where front is
     * {@code NORTH}, back is {@code SOUTH}, left is {@code EAST}, right is {@code WEST}) into the
     * block's actual horizontal {@code facing}.
     */
    static CablePort oriented(Direction blockFacing, double localX, double localY, double localZ,
                              Direction canonicalFace, @Nullable CableDomain domain) {
        int steps = switch (blockFacing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        double x = localX;
        double z = localZ;
        Direction face = canonicalFace;
        for (int i = 0; i < steps; i++) {
            double nx = 1.0 - z;
            double nz = x;
            x = nx;
            z = nz;
            if (face.getAxis().isHorizontal()) {
                face = face.getClockWise();
            }
        }
        return new CablePort(new Vec3d(x, localY, z), face, domain);
    }

    /**
     * Standard wall-monitor port layout: Data / Combined sockets on the back center plus all four
     * rear bezel edges (left, right, top, bottom) so cables NEVER sit on the front screen glass
     * while remaining effortless to snap from any viewing angle.
     */
    static List<CablePort> wallMonitorPorts(Direction facing) {
        double backEdge = 14.5 / 16.0; // dead-center of the 3px-thick wall monitor bezel
        return List.of(
                oriented(facing, 0.5, 0.5, 1.0, Direction.SOUTH, null),
                oriented(facing, 0.0, 0.5, backEdge, Direction.WEST, null),
                oriented(facing, 1.0, 0.5, backEdge, Direction.EAST, null),
                oriented(facing, 0.5, 1.0, backEdge, Direction.UP, null),
                oriented(facing, 0.5, 0.0, backEdge, Direction.DOWN, null)
        );
    }

    /**
     * Standard dual-domain machine layout (front display/gauge is blocked): dedicated POWER (left)
     * and DATA (right) lugs on the back panel plus recessed rear-lower POWER/DATA lugs on left/right sides.
     */
    static List<CablePort> dualMachinePorts(Direction facing) {
        return List.of(
                oriented(facing, 5.0 / 16.0, 5.0 / 16.0, 1.0, Direction.SOUTH, CableDomain.POWER),
                oriented(facing, 11.0 / 16.0, 5.0 / 16.0, 1.0, Direction.SOUTH, CableDomain.DATA),
                oriented(facing, 0.0, 5.0 / 16.0, 11.0 / 16.0, Direction.WEST, CableDomain.POWER),
                oriented(facing, 1.0, 5.0 / 16.0, 11.0 / 16.0, Direction.EAST, CableDomain.DATA),
                oriented(facing, 0.5, 1.0, 12.0 / 16.0, Direction.UP, null)
        );
    }

    /**
     * Standard pedestal / ordnance turret layout: low-profile DATA/universal terminal lugs around
     * all four horizontal base sides (leaving top hatches/turrets completely clear).
     */
    static List<CablePort> pedestalPorts(double yHeight, @Nullable CableDomain domain) {
        return List.of(
                new CablePort(new Vec3d(0.5, yHeight, 0.0), Direction.NORTH, domain),
                new CablePort(new Vec3d(0.5, yHeight, 1.0), Direction.SOUTH, domain),
                new CablePort(new Vec3d(0.0, yHeight, 0.5), Direction.WEST, domain),
                new CablePort(new Vec3d(1.0, yHeight, 0.5), Direction.EAST, domain)
        );
    }
}
