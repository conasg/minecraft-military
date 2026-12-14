package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.DetectableTarget;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

/** One logical ballistic shot, transitioning between a live entity and a virtual flight. */
public final class BallisticMission {

    private final int id;
    @Nullable
    private BallisticMissile flight;
    @Nullable
    private BallisticMissileEntity entity;
    private Item round = Items.AIR;
    @Nullable
    private BlockPos originConsole;
    private String iffCode;
    private MunitionConfig munitionConfig = MunitionConfig.EMPTY;
    private boolean mirvDeployed;

    public BallisticMission(int id, String iffCode) {
        this.id = id;
        this.iffCode = normalizeIff(iffCode);
    }

    public int id() {
        return id;
    }

    @Nullable
    public BallisticMissile flight() {
        return flight;
    }

    public Item round() {
        return round;
    }

    @Nullable
    public BlockPos originConsole() {
        return originConsole;
    }

    public String iffCode() {
        return iffCode;
    }

    public MunitionConfig munitionConfig() {
        return munitionConfig;
    }

    public void setMunitionConfig(MunitionConfig cfg) {
        this.munitionConfig = cfg != null ? cfg : MunitionConfig.EMPTY;
    }

    public boolean isMarv() {
        return munitionConfig.marv();
    }

    public boolean isPendingMirvSplit() {
        return !mirvDeployed && munitionConfig.warheads().size() >= 2;
    }

    public void markMirvDeployed() {
        this.mirvDeployed = true;
    }

    public void attachEntity(BallisticMissileEntity entity) {
        this.flight = null;
        this.entity = entity;
    }

    public void restoreEntity(BallisticMissileEntity entity, Item round,
                              @Nullable BlockPos originConsole, String iffCode) {
        attachEntity(entity);
        updateMetadata(round, originConsole, iffCode);
    }

    public void detachEntity(BallisticMissileEntity entity) {
        if (this.entity == entity) {
            this.entity = null;
        }
    }

    public void adopt(BallisticMissile flight, Item round,
                      @Nullable BlockPos originConsole, String iffCode) {
        this.entity = null;
        this.flight = flight;
        updateMetadata(round, originConsole, iffCode);
    }

    /** Ends the virtual phase and returns its flight for a reentry entity. */
    public BallisticMissile beginEntityPhase() {
        BallisticMissile current = Objects.requireNonNull(flight, "mission is not virtual");
        flight = null;
        return current;
    }

    @Nullable
    public BallisticMissileEntity liveEntity() {
        return entity != null && entity.isAlive() ? entity : null;
    }

    @Nullable
    public Vec3 position() {
        if (flight != null) {
            return flight.state().position();
        }
        BallisticMissileEntity live = liveEntity();
        return live != null ? Conv.core(live.position()) : null;
    }

    @Nullable
    public Vec3 velocity() {
        if (flight != null) {
            return flight.state().velocity();
        }
        BallisticMissileEntity live = liveEntity();
        return live != null ? Conv.core(live.getDeltaMovement().scale(20.0)) : null;
    }

    public Vec3 acceleration() {
        if (flight != null) {
            return new Vec3(0, -flight.config().gravity(), 0);
        }
        BallisticMissileEntity live = liveEntity();
        if (live != null && !live.isBoosting()) {
            return new Vec3(0, -BallisticConfig.defaults().gravity(), 0);
        }
        return Vec3.ZERO;
    }

    @Nullable
    public DetectableTarget virtualContact() {
        if (flight == null || flight.status() != FlightStatus.FLYING) {
            return null;
        }
        return new DetectableTarget(id, flight.state().position(), flight.state().velocity());
    }

    public Optional<BallisticFlightSnapshot> snapshot() {
        if (flight == null || flight.status().isTerminal()) {
            return Optional.empty();
        }
        return Optional.of(BallisticFlightSnapshot.captureMission(
                id, flight, round, originConsole, iffCode));
    }

    private void updateMetadata(Item round, @Nullable BlockPos originConsole, String iffCode) {
        this.round = round;
        this.originConsole = originConsole;
        this.iffCode = normalizeIff(iffCode);
    }

    private static String normalizeIff(String iffCode) {
        return iffCode == null ? "" : iffCode;
    }
}
