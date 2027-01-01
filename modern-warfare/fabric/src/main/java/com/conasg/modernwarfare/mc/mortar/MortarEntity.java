package com.conasg.modernwarfare.mc.mortar;

import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.mortar.Landing;
import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.mortar.MortarLay;
import com.conasg.modernwarfare.core.mortar.MortarRound;
import com.conasg.modernwarfare.core.vehicle.ShellArc;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.IlluminationWarhead;
import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.modernwarfare.core.warhead.ThermiteWarhead;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.overpressure.mc.api.BlastReceiver;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.RocketTracks;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Random;

/**
 * A mortar that stands on the ground. One player looks through its sight and turns its wheels, and anybody can drop rounds
 * into it. It remembers the target that a tablet picked, but nothing on it turns by itself.
 */
public final class MortarEntity extends Entity implements BlastReceiver {

    /** What became of the last round. */
    public enum Report { NONE, FLYING, UNSEEN, SEEN }

    public static final double SHELL_POWER = 1.2;
    public static final double SHELL_RADIUS = 3.0;
    /** How far somebody may stand from it and still turn its wheels. */
    private static final double REACH = 3.5;
    /** Ticks without a word from whoever is at the sight. */
    private static final int LETS_GO = 20;
    /** Who hears the correction called out. */
    private static final double CALLED = 12;
    private static final double OPEN_SKY = 24;
    private static final double BREAKS = 260;
    private static final int FIRST_DISTANCE = 150;
    private static final int HITS_KEPT = 12;
    /** Ticks after which nothing can still be in the air. */
    private static final int LONGEST_FLIGHT = 600;
    private static final byte DROPPED = 60;

    private static final EntityDataAccessor<Float> DATA_MIDDLE = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TURNED = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DISTANCE = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_FIRM = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_GUNNER = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.INT);
    /** Which way the target lies and what to set for it, or NaN. */
    private static final EntityDataAccessor<Float> DATA_BEARING = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIAL = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_REPORT = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.INT);
    /** Along, left, and 1 if there was a target. */
    private static final EntityDataAccessor<Vector3fc> DATA_LANDING = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.VECTOR3);

    /** What is in the last round that was dropped in: a {@link Filling}. */
    private static final EntityDataAccessor<Integer> DATA_FILLING = SynchedEntityData.defineId(MortarEntity.class, EntityDataSerializers.INT);

    private static final List<Filling> ROUNDS = List.of(Filling.EXPLOSIVE, Filling.INCENDIARY, Filling.SMOKE, Filling.ILLUMINATION);

    private final Random dice = new Random();
    private final MortarRound round = new MortarRound();
    private MortarLay lay = new MortarLay(0, 0, FIRST_DISTANCE, 0);
    private String team = "";
    @Nullable
    private BlockPos target;
    private int left;
    private int further;
    private int heard;
    private int flying;
    private long firedAt;
    /** Which way the sight pointed for each round in the air, the oldest first. */
    private final Deque<Double> headings = new ArrayDeque<>();
    private final Deque<BlockPos> hits = new ArrayDeque<>();

    // Only for drawing
    private float turnedBefore;
    private float turnedNow;
    private float distanceBefore = FIRST_DISTANCE;
    private float distanceNow = FIRST_DISTANCE;
    private int dropped = -1;

    public MortarEntity(EntityType<? extends MortarEntity> type, Level level) {
        super(type, level);
    }

    public static MortarEntity put(ServerLevel level, Vec3 at, Player by) {
        MortarEntity mortar = new MortarEntity(ModernWarfareRegistries.MORTAR_ENTITY, level);
        mortar.setPos(at);
        mortar.lay = new MortarLay(-Math.toRadians(by.getYRot()), 0, FIRST_DISTANCE, 0);
        mortar.share();
        level.addFreshEntity(mortar);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.8f, 0.7f);
        return mortar;
    }

    // --- What it shows --------------------------------------------------------------------------

    public double heading(float partialTick) {
        return entityData.get(DATA_MIDDLE) + Mth.lerp(partialTick, turnedBefore, turnedNow);
    }

    /** What the sight is set to, in blocks. */
    public double distance(float partialTick) {
        return Mth.lerp(partialTick, distanceBefore, distanceNow);
    }

    public double turned() {
        return entityData.get(DATA_TURNED);
    }

    public double middle() {
        return entityData.get(DATA_MIDDLE);
    }

    public boolean isFirm() {
        return entityData.get(DATA_FIRM);
    }

    public boolean isGunner(Entity who) {
        return entityData.get(DATA_GUNNER) == who.getId();
    }

    /** The number of whoever is at the sight, or -1. */
    public int gunner() {
        return entityData.get(DATA_GUNNER);
    }

    /** Which way the target lies, or NaN without one. */
    public double bearing() {
        return entityData.get(DATA_BEARING);
    }

    /** What to set for the target, or NaN if it is out of reach. */
    public double dial() {
        return entityData.get(DATA_DIAL);
    }

    public Report report() {
        return Report.values()[Math.clamp(entityData.get(DATA_REPORT), 0, Report.values().length - 1)];
    }

    public Landing landing() {
        Vector3fc at = entityData.get(DATA_LANDING);
        return new Landing(at.z() > 0, Math.round(at.x()), Math.round(at.y()));
    }

    /** Ticks since a round was dropped in, or -1 if none is in there. */
    public float dropped(float partialTick) {
        return dropped < 0 ? -1 : dropped + partialTick;
    }

    /** What is in the last round. */
    public Filling filling() {
        return Filling.of(entityData.get(DATA_FILLING));
    }

    private void share() {
        entityData.set(DATA_MIDDLE, (float) lay.middle());
        entityData.set(DATA_TURNED, (float) lay.turned());
        entityData.set(DATA_DISTANCE, (float) lay.distance());
        entityData.set(DATA_FIRM, lay.isFirm(isSoft()));
    }

    // --- Every tick -----------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            turnedBefore = turnedNow;
            distanceBefore = distanceNow;
            turnedNow = entityData.get(DATA_TURNED);
            distanceNow = entityData.get(DATA_DISTANCE);
            if (tickCount <= 1) {
                turnedBefore = turnedNow;
                distanceBefore = distanceNow;
            }
            dropped = dropped < 0 || dropped >= MortarRound.FALLS ? -1 : dropped + 1;
            return;
        }
        setDeltaMovement(0, onGround() ? -0.04 : Math.max(-2, getDeltaMovement().y - 0.04), 0);
        move(MoverType.SELF, getDeltaMovement());
        crank(level);
        if (round.tick()) {
            fire(level);
        }
        if (flying > 0 && level.getGameTime() - firedAt > LONGEST_FLIGHT) {
            forget();
        }
    }

    private void crank(ServerLevel level) {
        if (gunner() < 0) {
            return;
        }
        Entity who = level.getEntity(gunner());
        if (who == null || !who.isAlive() || who.isPassenger() || who.distanceTo(this) > REACH || ++heard > LETS_GO) {
            leave();
            return;
        }
        lay.crank(left, further);
        share();
    }

    /** What the player at the sight does with the wheels. */
    public void hold(ServerPlayer player, int toLeft, int toFurther, boolean leaves) {
        if (!isGunner(player)) {
            return;
        }
        heard = 0;
        left = Integer.signum(toLeft);
        further = Integer.signum(toFurther);
        if (leaves) {
            leave();
        }
    }

    private void leave() {
        entityData.set(DATA_GUNNER, -1);
        left = 0;
        further = 0;
    }

    private void forget() {
        flying = 0;
        headings.clear();
        if (report() == Report.FLYING) {
            entityData.set(DATA_REPORT, Report.UNSEEN.ordinal());
        }
    }

    // --- Hands on it ----------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 where) {
        ItemStack held = player.getItemInHand(hand);
        boolean loads = isRound(held);
        boolean tablet = held.getItem() instanceof TacticalTabletItem;
        if (hand != InteractionHand.MAIN_HAND && !loads) {
            return InteractionResult.PASS;
        }
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return InteractionResult.SUCCESS;
        }
        if (loads) {
            return load(level, player, held) ? InteractionResult.SUCCESS_SERVER : InteractionResult.CONSUME;
        } else if (tablet) {
            FirePayloads.pair(held, this);
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.paired", getName()));
        } else if (player.isSecondaryUseActive()) {
            pickUp(level, player);
        } else if (gunner() >= 0 && !isGunner(player)) {
            say(player, "in_use");
        } else {
            FirePayloads.pairWorn(player, this);
            entityData.set(DATA_GUNNER, player.getId());
            heard = 0;
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean isRound(ItemStack held) {
        return fillingOf(held) != null;
    }

    /** What is in this round, or null if it does not go into a mortar. */
    @Nullable
    public static Filling fillingOf(ItemStack held) {
        for (Filling kind : ROUNDS) {
            if (held.is(item(kind))) {
                return kind;
            }
        }
        return null;
    }

    private static Item item(Filling kind) {
        return switch (kind) {
            case EXPLOSIVE -> ModernWarfareRegistries.MORTAR_ROUND;
            case INCENDIARY -> ModernWarfareRegistries.MORTAR_INCENDIARY_ROUND;
            case SMOKE -> ModernWarfareRegistries.MORTAR_SMOKE_ROUND;
            case ILLUMINATION -> ModernWarfareRegistries.MORTAR_ILLUMINATION_ROUND;
            case MINES -> throw new IllegalArgumentException("No mortar round has " + kind);
        };
    }

    private static void say(Player player, String what) {
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.mortar." + what));
    }

    /** @return whether it went in */
    public boolean load(ServerLevel level, Player player, ItemStack held) {
        Filling kind = fillingOf(held);
        if (kind == null || round.isBusy()) {
            return false;
        }
        if (!isOpen(level)) {
            say(player, "blocked");
            return false;
        }
        round.drop();
        entityData.set(DATA_FILLING, kind.ordinal());
        held.consume(1, player);
        team = TeamManager.teamIdOf(player);
        level.broadcastEntityEvent(this, DROPPED);
        Vec3 mouth = muzzle();
        level.playSound(null, mouth.x, mouth.y, mouth.z, ModernWarfareSounds.MORTAR_DROP, SoundSource.PLAYERS, 0.8f, 0.97f + dice.nextFloat() * 0.06f);
        return true;
    }

    private void pickUp(ServerLevel level, Player player) {
        if (round.isLoaded()) {
            say(player, "loaded");
            return;
        }
        if (gunner() >= 0 && !isGunner(player)) {
            say(player, "in_use");
            return;
        }
        if (!player.hasInfiniteMaterials() || !player.getInventory().contains(getPickResult())) {
            if (!player.getInventory().add(getPickResult())) {
                spawnAtLocation(level, getPickResult());
            }
        }
        level.playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 0.8f);
        discard();
    }

    @Override
    public void handleEntityEvent(byte event) {
        if (event == DROPPED) {
            dropped = 0;
        } else {
            super.handleEntityEvent(event);
        }
    }

    // --- Firing ---------------------------------------------------------------------------------

    private Vec3 muzzle() {
        return position().add(Conv.mc(MortarArc.muzzle(lay.heading(), lay.distance())));
    }

    /** Whether nothing hangs over it that the round would hit at once. */
    private boolean isOpen(ServerLevel level) {
        Vec3 from = muzzle();
        double loft = MortarArc.loft(lay.distance());
        Vec3 way = new Vec3(Math.sin(lay.heading()) * Math.cos(loft), Math.sin(loft), Math.cos(lay.heading()) * Math.cos(loft));
        return new LevelTerrainSampler(level).groundHeight(from.x, from.z) <= from.y
                && level.clip(new ClipContext(from, from.add(way.scale(OPEN_SKY)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                .getType() == HitResult.Type.MISS;
    }

    private void fire(ServerLevel level) {
        double sideways = Math.atan2(spread() * MortarArc.scatterAcross(lay.distance()), lay.distance());
        double heading = lay.heading() + sideways;
        double distance = lay.distance() + spread() * MortarArc.scatterAlong(lay.distance());
        ShellArc arc = MortarArc.over(distance, warhead(filling()).fuzeHeight());
        Vec3 from = position().add(Conv.mc(MortarArc.muzzle(heading, distance)));
        Vec3 aim = position().add(Math.sin(heading) * distance, 0, Math.cos(heading) * distance);
        var shell = BallisticLaunches.spawn(level, from, new BallisticSolver.Solution(arc.loft(), heading, arc.seconds(), from.y, Conv.core(aim)),
                Conv.core(aim), arc.flight(),
                item(filling()), warhead(filling()), new LevelTerrainSampler(level), team);
        RocketTracks.follow(shell.missionId(), this);
        Vec3 way = new Vec3(Math.sin(heading) * Math.cos(arc.loft()), Math.sin(arc.loft()), Math.cos(heading) * Math.cos(arc.loft()));
        ShellPayloads.tell(level, from, new MortarPayloads.Shot(from, way));
        flying++;
        firedAt = level.getGameTime();
        headings.addLast(lay.heading());
        entityData.set(DATA_REPORT, Report.FLYING.ordinal());
        lay.shake(isSoft(), dice);
        share();
    }

    /** Most rounds fall within 1 of where they should, none beyond 2.5. */
    private double spread() {
        return Math.clamp(dice.nextGaussian(), -2.5, 2.5);
    }

    public static Warhead warhead(Filling kind) {
        return switch (kind) {
            case EXPLOSIVE -> new HighExplosiveWarhead(SHELL_POWER, SHELL_RADIUS, true);
            case INCENDIARY -> ThermiteWarhead.MORTAR;
            case SMOKE -> SmokeWarhead.MORTAR;
            case ILLUMINATION -> IlluminationWarhead.MORTAR;
            case MINES -> throw new IllegalArgumentException("No mortar round has " + kind);
        };
    }

    /** Whether the plate can dig into what is under it. */
    private boolean isSoft() {
        return level().getBlockState(BlockPos.containing(getX(), getY() - 0.1, getZ())).is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    /** One of its rounds came down. Only if somebody saw it does anyone learn where. */
    public void landed(ServerLevel level, BlockPos at) {
        flying = Math.max(0, flying - 1);
        Double heading = headings.pollFirst();
        Vec3 hit = Vec3.atCenterOf(at);
        if (!Spotters.saw(level, team, hit)) {
            entityData.set(DATA_REPORT, Report.UNSEEN.ordinal());
            return;
        }
        hits.addLast(at);
        while (hits.size() > HITS_KEPT) {
            hits.removeFirst();
        }
        var here = Conv.core(position());
        Landing landing = target != null ? Landing.from(here, Conv.core(Vec3.atCenterOf(target)), Conv.core(hit))
                : Landing.from(here, heading == null ? lay.heading() : heading, Conv.core(hit));
        entityData.set(DATA_LANDING, new Vector3f(landing.along(), landing.left(), landing.marked() ? 1 : 0));
        entityData.set(DATA_REPORT, Report.SEEN.ordinal());
        for (ServerPlayer player : level.players()) {
            if (player.distanceTo(this) < CALLED && !isGunner(player) && TeamManager.teamIdOf(player).equals(team)) {
                player.sendOverlayMessage(told(landing));
            }
        }
    }

    /** Such as "Last round: 20 short, 10 left". */
    public static Component told(Landing landing) {
        String side = landing.left() == 0 ? "none" : landing.left() > 0 ? "left" : "right";
        Component across = Component.translatable("gui.modern_warfare.mortar.side." + side, Math.abs(landing.left()));
        if (!landing.marked()) {
            return Component.translatable("gui.modern_warfare.mortar.landed", landing.along(), across);
        }
        if (landing.along() == 0) {
            return Component.translatable(landing.left() == 0 ? "gui.modern_warfare.mortar.hit" : "gui.modern_warfare.mortar.last", across);
        }
        Component along = Component.translatable("gui.modern_warfare.mortar." + (landing.along() > 0 ? "over" : "short"), Math.abs(landing.along()));
        return landing.left() == 0 ? Component.translatable("gui.modern_warfare.mortar.last", along)
                : Component.translatable("gui.modern_warfare.mortar.last_both", along, across);
    }

    // --- The tablet -----------------------------------------------------------------------------

    /** Does what the tablet's FIRE page asks. It can only pick or forget a target. */
    public FirePayloads.Status answer(ServerPlayer player, FirePayloads.Ask ask) {
        if (ask.order() == FirePayloads.Order.TARGET) {
            team = TeamManager.teamIdOf(player);
            aimAt(new BlockPos(ask.x(), ground(ask.x(), ask.z()), ask.z()));
        } else if (ask.order() == FirePayloads.Order.STOW) {
            aimAt(null);
        }
        BlockPos at = target;
        double across = at == null ? 0 : Math.hypot(at.getX() + 0.5 - getX(), at.getZ() + 0.5 - getZ());
        FirePayloads.Problem problem = at == null ? FirePayloads.Problem.NO_TARGET : !Double.isNaN(dial()) ? FirePayloads.Problem.NONE
                : across < MortarArc.NEAREST * 1.5 ? FirePayloads.Problem.TOO_NEAR : FirePayloads.Problem.TOO_FAR;
        double turn = at == null ? 0 : Math.toDegrees(MortarLay.toTurn(lay.heading(), bearing()));
        boolean good = problem == FirePayloads.Problem.NONE;
        return FirePayloads.Status.mortar(getName().getString(), getX(), getZ(), lay.heading(), problem, at == null ? BlockPos.ZERO : at,
                across, good ? MortarArc.at(dial()).seconds() : 0, good ? 2 * MortarArc.scatterAlong(dial()) : 0, List.copyOf(hits),
                new FirePayloads.Wheels(turn, good ? dial() : 0, lay.distance(), at == null || MortarLay.reaches(lay.middle(), bearing())));
    }

    private int ground(int x, int z) {
        ServerLevel level = (ServerLevel) level();
        return level.hasChunk(x >> 4, z >> 4) ? (int) Math.ceil(new LevelTerrainSampler(level).groundHeight(x + 0.5, z + 0.5))
                : ReconServerManager.resolveTargetY(level, team, x, z, getBlockY());
    }

    private void aimAt(@Nullable BlockPos at) {
        target = at;
        if (at == null) {
            entityData.set(DATA_BEARING, Float.NaN);
            entityData.set(DATA_DIAL, Float.NaN);
            return;
        }
        double dx = at.getX() + 0.5 - getX();
        double dz = at.getZ() + 0.5 - getZ();
        OptionalDouble dial = MortarArc.dialFor(Math.hypot(dx, dz), at.getY() - getY());
        entityData.set(DATA_BEARING, (float) Math.atan2(dx, dz));
        entityData.set(DATA_DIAL, (float) dial.orElse(Double.NaN));
    }

    // --- What harms it --------------------------------------------------------------------------

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(ModernWarfareRegistries.MORTAR);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (!isRemoved() && source.isDirect() && source.getEntity() instanceof Player player && player.isCreative()) {
            discard();
            return true;
        }
        return false;
    }

    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        double away = Math.max(0.3, position().add(0, 0.5, 0).distanceTo(new Vec3(blast.origin().x(), blast.origin().y(), blast.origin().z())));
        if (!isRemoved() && BlastPhysics.peakOverpressureKPa(blast, away) * openness > BREAKS) {
            level.playSound(null, blockPosition(), SoundEvents.ITEM_BREAK.value(), SoundSource.BLOCKS, 1.0f, 0.6f);
            discard();
        }
    }

    // --- Keeping it -----------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_MIDDLE, 0f);
        builder.define(DATA_TURNED, 0f);
        builder.define(DATA_DISTANCE, (float) FIRST_DISTANCE);
        builder.define(DATA_FIRM, false);
        builder.define(DATA_GUNNER, -1);
        builder.define(DATA_BEARING, Float.NaN);
        builder.define(DATA_DIAL, Float.NaN);
        builder.define(DATA_REPORT, 0);
        builder.define(DATA_LANDING, new Vector3f());
        builder.define(DATA_FILLING, 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        lay = new MortarLay(in.getDoubleOr("Middle", 0), in.getDoubleOr("Turned", 0), in.getDoubleOr("Distance", FIRST_DISTANCE), in.getIntOr("Rounds", 0));
        team = in.getStringOr("Team", "");
        aimAt(in.read("Target", BlockPos.CODEC).orElse(null));
        share();
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putDouble("Middle", lay.middle());
        out.putDouble("Turned", lay.turned());
        out.putDouble("Distance", lay.distance());
        out.putInt("Rounds", lay.rounds());
        out.putString("Team", team);
        out.storeNullable("Target", BlockPos.CODEC, target);
    }
}
