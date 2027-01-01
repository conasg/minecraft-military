package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.warhead.IlluminationWarhead;
import com.conasg.modernwarfare.core.warhead.MineWarhead;
import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.modernwarfare.mc.effects.MineEffects;
import com.conasg.modernwarfare.mc.effects.SmokeEffects;
import com.conasg.modernwarfare.mc.flare.Flares;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.Wound;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Wall;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.team.FriendlyFire;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.mc.world.BlockMaterialMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Shells and machine-gun bullets in flight. They are too many and too quick to be entities, so this moves them
 * all. A missile is a {@link TowMissileEntity}, but the jet from its warhead goes through things the way a shell does.
 */
public final class Shells {

    /** How hard a hit jerks a body about, in kilograms times blocks per second. Far more than a real bullet, but then it can be seen. */
    private static final double PUSH = 18;
    private static final double PUSH_PER_HURT = 2.5;
    private static final double PUSH_MOST = 260;
    private static final double TICK = 0.05;
    private static final int LONGEST_FLIGHT = 40;
    /** What going through a body costs a shell. */
    private static final double BODY = 1.0;
    /** How much of a burst reaches the blocks beside the one it struck. */
    private static final double BESIDE = 0.35;
    /** How far the jet from a tank's round reaches past what it struck. */
    private static final double JET_REACH = 3.0;
    /** The charge goes off this far short, so that the thing it struck does not swallow the blast. */
    private static final double SHORT = 0.3;
    /** How far below the eyes a head ends. */
    private static final double NECK = 0.16;
    /** A damaged block is as good as new after this many ticks without another hit. */
    private static final int FORGET = 1200;
    /** Being struck by one. If somebody in a vehicle is, it has been through the wall already. */
    private static final ResourceKey<DamageType> HIT = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("shell"));
    private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("bullet"));
    private static final ResourceKey<DamageType> GUNSHOT = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("gunshot"));
    private static final ResourceKey<DamageType> JET = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("tow"));
    /** The same on a player, whose armour {@link Wound} has already counted. */
    private static final ResourceKey<DamageType> HIT_WOUND = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("shell_wound"));
    private static final ResourceKey<DamageType> BULLET_WOUND = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("bullet_wound"));
    private static final ResourceKey<DamageType> GUNSHOT_WOUND = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("gunshot_wound"));
    private static final ResourceKey<DamageType> JET_WOUND = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("tow_wound"));
    /** How close to the eyes a shot has to pass to strike the head of somebody in a seat. */
    private static final double SEATED_HEAD = 0.28;
    private static final ResourceKey<DamageType> SPLINTERS =
            ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("shell_burst"));

    private static final List<Flight> FLYING = new ArrayList<>();
    private static final Map<ServerLevel, Map<BlockPos, Damage>> WORN = new HashMap<>();
    private static int nextId;

    private Shells() {
    }

    private static final class Flight {
        final int id = nextId++;
        final ServerLevel level;
        /** Null for a gun that somebody carries. */
        @Nullable
        final VehicleEntity gun;
        final Entity gunner;
        final ShellKind kind;
        Vec3 at;
        Vec3 velocity;
        double punch;
        int age;
        double flown;
        @Nullable
        BlockPos inside;

        Flight(ServerLevel level, @Nullable VehicleEntity gun, Entity gunner, ShellKind kind, Vec3 at, Vec3 velocity) {
            this.level = level;
            this.gun = gun;
            this.gunner = gunner;
            this.kind = kind;
            this.at = at;
            this.velocity = velocity;
            this.punch = kind.punch();
        }
    }

    private static final class Damage {
        double wear;
        long last;
    }

    /** Something in the way. One of the two is set. */
    private record Obstacle(double along, @Nullable Entity entity, @Nullable BlockPos block, Direction side) {
    }

    /** Knows where it came from without there being anything left to point at. */
    private static final class ShellDamage extends DamageSource implements FriendlyFire.Blast {
        private final Vec3 from;
        private final boolean blast;

        ShellDamage(Holder<DamageType> type, Entity gunner, Vec3 from, boolean blast) {
            super(type, null, gunner);
            this.from = from;
            this.blast = blast;
        }

        /** What a round that explodes does is an explosion, also the jet that goes on through the armour. */
        @Override
        public boolean isBlast() {
            return blast;
        }

        @Override
        public Vec3 getSourcePosition() {
            return from;
        }
    }

    /** Forgets every shell in the air there, for tests that must not be hit by those of the one before. */
    public static void clear(ServerLevel level) {
        FLYING.removeIf(shell -> shell.level == level);
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            FLYING.clear();
            WORN.clear();
        });
    }

    /** @param way one block long */
    static void fire(ServerLevel level, VehicleEntity gun, Entity gunner, ShellKind kind, Vec3 muzzle, Vec3 way) {
        fire(level, gun, gunner, kind, muzzle, way, Vec3.ZERO);
    }

    /** @param carried how fast the gun itself moves, in blocks per second, where that makes a difference */
    static void fire(ServerLevel level, VehicleEntity gun, Entity gunner, ShellKind kind, Vec3 muzzle, Vec3 way, Vec3 carried) {
        Flight shell = new Flight(level, gun, gunner, kind, muzzle, way.scale(kind.speed()).add(carried));
        FLYING.add(shell);
        ShellPayloads.tell(level, muzzle, new ShellPayloads.Shot(shell.id, gun.getId(), kind, muzzle, shell.velocity));
    }

    /**
     * A bullet from a gun in somebody's hands. It starts at the eye, or one held round a corner would hit the corner.
     *
     * @param quiet whether there is a suppressor on the gun
     */
    public static void fireByHand(ServerLevel level, LivingEntity shooter, ShellKind kind, Vec3 eye, Vec3 way, boolean quiet) {
        Flight bullet = new Flight(level, null, shooter, kind, eye,
                way.scale(kind.speed()).add(OnFoot.carried(shooter)).add(0, -ShellKind.GRAVITY * TICK / 2, 0)); // half a tick ahead, or it would fall too late for the marks of a scope
        FLYING.add(bullet);
        ShellPayloads.tell(level, eye, new ShellPayloads.Shot(bullet.id, shooter.getId(), kind, eye, bullet.velocity, quiet));
    }

    /** The jet from a missile's warhead: a few blocks long, and over at once. */
    static void jet(ServerLevel level, @Nullable VehicleEntity gun, Entity gunner, ShellKind kind, Vec3 from, Vec3 way) {
        fly(new Flight(level, gun, gunner, kind, from, way.scale(kind.speed())));
    }

    static boolean isShot(DamageSource source) {
        return source.is(HIT) || source.is(BULLET) || source.is(GUNSHOT) || source.is(JET)
                || source.is(HIT_WOUND) || source.is(BULLET_WOUND) || source.is(GUNSHOT_WOUND) || source.is(JET_WOUND);
    }

    /** Whether a shell from this vehicle stops for something. */
    static boolean canHit(VehicleEntity gun, Entity other) {
        return other != gun && !other.isSpectator() && (other.isPickable() || other instanceof BodyEntity) && !(other instanceof ItemEntity)
                && !(other instanceof Projectile) && !(other.getVehicle() instanceof VehicleEntity) && !gun.holds(other);
    }

    /** Whether a missile from a vehicle or from somebody's hands stops for something. */
    static boolean canHit(@Nullable VehicleEntity gun, @Nullable Entity gunner, Entity other) {
        if (gun != null) {
            return canHit(gun, other);
        }
        // Whoever shoots from inside a vehicle would otherwise hit it from outside, and with it themselves
        return (gunner == null || (other != gunner && other != gunner.getVehicle() && !(other instanceof VehicleEntity around && around.holds(gunner)))) && !other.isSpectator() && (other.isPickable() || other instanceof BodyEntity)
                && !(other instanceof ItemEntity) && !(other instanceof Projectile) && !(other.getVehicle() instanceof VehicleEntity);
    }

    private static boolean isInTheWay(Flight shell, Entity other) {
        return canHit(shell.gun, shell.gunner, other);
    }

    /** What share of the way from one point to the other it meets an entity. More than 1 if it does not. */
    static double strikes(Entity other, Vec3 from, Vec3 to) {
        if (other instanceof VehicleEntity vehicle) {
            VehicleState s = vehicle.state();
            var start = s.toLocal(Conv.core(from));
            var along = s.toLocal(Conv.core(to)).sub(start);
            double nearest = Double.POSITIVE_INFINITY;
            for (Box hull : vehicle.spec().hull()) {
                nearest = Math.min(nearest, hull.enteredAt(start, along));
            }
            for (PartSpec part : vehicle.spec().parts()) {
                nearest = Math.min(nearest, part.box().enteredAt(start, along));
            }
            return nearest;
        }
        BodyPose fallen = other instanceof BodyEntity body ? body.lies() : Ragdolls.pose(other);
        if (fallen != null) {
            return fallen.struck(Conv.core(from), Conv.core(to));
        }
        if (other instanceof LivingEntity body && Lying.is(body)) {
            return Lying.struck(body, from, to);
        }
        AABB box = other.getBoundingBox().inflate(0.1);
        return box.contains(from) ? 0 : box.clip(from, to).map(hit -> hit.distanceTo(from) / to.distanceTo(from))
                .orElse(Double.POSITIVE_INFINITY);
    }

    private static void tick() {
        // A burst can set off something that fires again
        for (Flight shell : List.copyOf(FLYING)) {
            if (!fly(shell)) {
                FLYING.remove(shell);
            }
        }
        WORN.forEach(Shells::forget);
    }

    /** @return whether it is still going */
    private static boolean fly(Flight shell) {
        ServerLevel level = shell.level;
        Vec3 from = shell.at;
        Vec3 to = from.add(shell.velocity.scale(TICK));
        if (++shell.age > LONGEST_FLIGHT || !level.isLoaded(BlockPos.containing(to))) {
            return false;
        }
        for (Obstacle o : inTheWay(shell, from, to)) {
            Vec3 where = from.lerp(to, o.along);
            if (shell.flown + where.distanceTo(from) < shell.kind.armed()) {
                bounce(shell, o, where);
                return false;
            }
            if (shell.kind.blasts() && !shell.kind.isMissile()) {
                explode(shell, where);
                return false;
            }
            if (shell.kind.bursts()) {
                burst(shell, o, where);
                return false;
            }
            if (!pierce(shell, o, where)) {
                return false;
            }
        }
        shell.at = to;
        shell.flown += from.distanceTo(to);
        shell.velocity = shell.velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
        return true;
    }

    /** Too soon for it to go off. It is still a lump of metal, and fast. */
    private static void bounce(Flight shell, Obstacle o, Vec3 where) {
        VehicleDamage.Strike strike = o.entity instanceof LivingEntity ? strike(shell, o.entity, where) : null;
        tellBurst(shell, o, where, true, strike);
        shell.level.playSound(null, where.x, where.y, where.z, ModernWarfareSounds.SHELL_THUD, SoundSource.PLAYERS, 1.0f, 0.9f);
        if (o.block != null && breaksAtATouch(shell.level.getBlockState(o.block))) {
            wear(shell, o.block, 1);
        }
    }

    /** The jet goes on into what it struck, and the charge goes off outside. */
    private static void explode(Flight shell, Vec3 where) {
        Vec3 way = shell.velocity.normalize();
        Vec3 from = where.subtract(way.scale(0.05));
        Vec3 to = where.add(way.scale(JET_REACH));
        for (Obstacle o : inTheWay(shell, from, to)) {
            if (!pierce(shell, o, from.lerp(to, o.along))) {
                break;
            }
        }
        Vec3 burst = where.subtract(way.scale(SHORT));
        switch (shell.kind.filling()) {
            case EXPLOSIVE -> OverpressureBridge.detonateShaped(shell.level, burst.x, burst.y, burst.z, shell.kind.megajoules());
            case INCENDIARY -> OverpressureBridge.detonateThermite(shell.level, burst.x, burst.y, burst.z, shell.kind.megajoules());
            case MINES -> MineEffects.scatter(shell.level, burst.x, burst.y, burst.z, MineWarhead.HOWITZER.mines(), MineWarhead.HOWITZER.spread());
            case SMOKE -> SmokeEffects.open(shell.level, burst.x, burst.y, burst.z, SmokeWarhead.HOWITZER.canisters(), SmokeWarhead.HOWITZER.spread());
            case ILLUMINATION -> Flares.light(shell.level, IlluminationWarhead.HOWITZER.kind(), burst);
        }
    }

    /** Everything along this stretch, nearest first. */
    private static List<Obstacle> inTheWay(Flight shell, Vec3 from, Vec3 to) {
        List<Obstacle> found = new ArrayList<>();
        double length = from.distanceTo(to);
        BlockGetter.traverseBlocks(from, to, found, (list, pos) -> {
            BlockState state = shell.level.getBlockState(pos);
            if (!state.isAir() && !pos.equals(shell.inside)) {
                BlockHitResult hit = state.getCollisionShape(shell.level, pos).clip(from, to, pos);
                if (hit != null) {
                    list.add(new Obstacle(hit.getLocation().distanceTo(from) / length, null, pos.immutable(), hit.getDirection()));
                }
            }
            return null;
        }, list -> null);
        for (Entity other : shell.level.getEntities(shell.gun, new AABB(from, to).inflate(1), e -> isInTheWay(shell, e))) {
            double along = strikes(other, from, to);
            if (along <= 1) {
                found.add(new Obstacle(along, other, null, Direction.UP));
            }
        }
        found.sort(Comparator.comparingDouble(Obstacle::along));
        return found;
    }

    /** A dart meets something. @return whether it comes out of the other side */
    private static boolean pierce(Flight shell, Obstacle o, Vec3 where) {
        if (o.entity != null) {
            VehicleDamage.Strike strike = strike(shell, o.entity, where);
            shell.punch -= BODY;
            boolean stopped = o.entity instanceof VehicleEntity || shell.punch < 0;
            tellBurst(shell, o, where, stopped, strike);
            return !stopped;
        }
        BlockPos pos = o.block;
        if (pos == null) {
            return true;
        }
        Wall wall = wall(shell.level.getBlockState(pos));
        shell.inside = pos;
        boolean stopped = shell.punch < wall.thickness();
        shell.punch -= wall.thickness();
        tellBurst(shell, o, where, stopped, null);
        wear(shell, pos, shell.kind.wear());
        return !stopped;
    }

    private static void burst(Flight shell, Obstacle o, Vec3 where) {
        ServerLevel level = shell.level;
        tellBurst(shell, o, where, true, o.entity == null ? null : strike(shell, o.entity, where));
        // A little way back out, or the wall it struck would hide everyone from it
        Vec3 middle = where.subtract(shell.velocity.normalize().scale(0.15));
        ShellDamage splinters = damage(shell, SPLINTERS, middle);
        double reach = shell.kind.reach();
        for (Entity other : level.getEntities(o.entity, new AABB(middle, middle).inflate(reach),
                e -> e.isAlive() && !(e instanceof VehicleEntity) && !(e instanceof ItemEntity) && !e.isSpectator())) {
            Vec3 body = other.getBoundingBox().getCenter();
            double away = Math.sqrt(other.getBoundingBox().distanceToSqr(middle));
            double hurt = shell.kind.splash(away);
            if (hurt > 0 && (sees(level, middle, body, other) || sees(level, middle, other.getEyePosition(), other))) {
                other.hurtServer(level, splinters, (float) hurt);
            }
        }
        if (o.block != null) {
            wear(shell, o.block, shell.kind.wear());
            for (Direction way : Direction.values()) {
                wear(shell, o.block.relative(way), shell.kind.wear() * BESIDE);
            }
        }
    }

    private static boolean sees(ServerLevel level, Vec3 from, Vec3 to, Entity who) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who)).getType()
                == HitResult.Type.MISS;
    }

    /** @return what it did to a vehicle, or null if it is not one */
    @Nullable
    private static VehicleDamage.Strike strike(Flight shell, Entity other, Vec3 where) {
        DamageSource source = damage(shell, shell.kind.isHandheld() ? GUNSHOT : shell.kind == ShellKind.BULLET ? BULLET : shell.kind == ShellKind.MISSILE ? JET : HIT, where.subtract(shell.velocity.normalize()));
        if (other instanceof VehicleEntity vehicle) {
            return vehicle.takeShell(shell.level, shell.kind, where, shell.velocity.normalize(), source);
        }
        if (other instanceof BodyEntity body) {
            body.strike(where, shell.velocity.normalize().scale(Math.min(PUSH_MOST, PUSH + shell.kind.onBodies() * PUSH_PER_HURT)));
            return null;
        }
        if (other instanceof Player player) {
            wound(shell.level, player, shell.kind, source, where, shell.velocity.normalize());
            Ragdolls.strike(other, where, shell.velocity.normalize().scale(Math.min(PUSH_MOST, PUSH + shell.kind.onBodies() * PUSH_PER_HURT)));
            return null;
        }
        boolean head = shell.kind.isHandheld() && other instanceof LivingEntity body
                && isHead(body, where, shell.velocity.normalize());
        other.hurtServer(shell.level, source, (float) (shell.kind.onBodies() * (head ? GunKind.HEAD : 1)));
        Ragdolls.strike(other, where, shell.velocity.normalize().scale(Math.min(PUSH_MOST, PUSH + shell.kind.onBodies() * PUSH_PER_HURT)));
        return null;
    }

    /** A shot strikes a player, in the open or in a seat. What it does depends on where, and on what they wear there. */
    static void wound(ServerLevel level, Player player, ShellKind kind, DamageSource source, Vec3 where, Vec3 way) {
        BodyPart part = struckPart(player, where, way);
        EquipmentSlot slot = part == BodyPart.HEAD ? EquipmentSlot.HEAD : part == BodyPart.TORSO ? EquipmentSlot.CHEST : part.isLeg() ? EquipmentSlot.LEGS : null;
        ItemStack worn = slot == null ? ItemStack.EMPTY : player.getItemBySlot(slot);
        Wound wound = Wound.of(kind, part, stops(worn, slot));
        ResourceKey<DamageType> type = kind.isHandheld() ? GUNSHOT_WOUND : kind == ShellKind.BULLET ? BULLET_WOUND : source.is(JET) ? JET_WOUND : HIT_WOUND;
        Vec3 from = source.getSourcePosition();
        boolean hurt = player.hurtServer(level, new ShellDamage(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type),
                source.getEntity(), from == null ? where : from, kind.blasts()), (float) wound.hurts());
        if (hurt && wound.wears() > 0 && worn.isDamageableItem()) {
            worn.hurtAndBreak((int) Math.ceil(worn.getMaxDamage() * wound.wears()), player, slot);
        }
    }

    /** What share of a bullet this piece of armour stops. Cloth stops nothing. */
    private static double stops(ItemStack worn, @Nullable EquipmentSlot slot) {
        if (slot == null || worn.isEmpty()) {
            return 0;
        }
        if (UniformItem.isUniform(worn)) {
            return slot == EquipmentSlot.LEGS ? 0 : Wound.PLATE;
        }
        double points = worn.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).compute(Attributes.ARMOR, 0, slot);
        double best = slot == EquipmentSlot.HEAD ? 3 : slot == EquipmentSlot.CHEST ? 8 : 6;
        return Wound.OTHER_ARMOUR * Math.clamp(points / best, 0, 1);
    }

    private static BodyPart struckPart(Player player, Vec3 where, Vec3 way) {
        Vec3 from = where.subtract(way);
        Vec3 to = where.add(way.scale(1.5));
        BodyPose pose = Ragdolls.pose(player);
        if (pose == null && player.isPassenger()) { // what shows of somebody in a seat
            Vec3 eye = player.getEyePosition();
            return eye.distanceTo(where.add(way.scale(eye.subtract(where).dot(way)))) < SEATED_HEAD ? BodyPart.HEAD : BodyPart.TORSO;
        }
        Vec3 feet = player.position();
        double yaw = -Math.toRadians(player.yBodyRot);
        if (pose == null && Lying.is(player)) {
            pose = BodyPose.lying(Conv.core(feet), yaw);
        } else if (pose == null) { // somebody who crouches is the same body, pressed together
            double stretch = player.getDimensions(Pose.STANDING).height() / player.getBbHeight();
            from = new Vec3(from.x, feet.y + (from.y - feet.y) * stretch, from.z);
            to = new Vec3(to.x, feet.y + (to.y - feet.y) * stretch, to.z);
            pose = BodyPose.standing(Conv.core(feet), yaw);
        }
        return pose.worst(Conv.core(from), Conv.core(to));
    }

    private static boolean isHead(LivingEntity body, Vec3 where, Vec3 way) {
        BodyPose fallen = Ragdolls.pose(body);
        if (fallen != null) {
            return fallen.met(Conv.core(where.subtract(way)), Conv.core(where.add(way))) == BodyPart.HEAD;
        }
        return Lying.is(body) ? Lying.isHead(body, where) : where.y >= body.getEyeY() - NECK;
    }

    private static ShellDamage damage(Flight shell, ResourceKey<DamageType> type, Vec3 from) {
        return new ShellDamage(shell.level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type),
                shell.gunner, from, shell.kind.blasts());
    }

    private static void tellBurst(Flight shell, Obstacle o, Vec3 where, boolean stopped,
                                  @Nullable VehicleDamage.Strike strike) {
        if (shell.kind == ShellKind.MISSILE) {
            return; // the blast hides it
        }
        int block = o.block == null ? 0 : Block.getId(shell.level.getBlockState(o.block));
        Vec3 out = strike != null ? Conv.mc(strike.out()) : o.block == null ? shell.velocity.normalize().scale(-1) : Vec3.atLowerCornerOf(o.side.getUnitVec3i());
        ShellPayloads.tell(shell.level, where, new ShellPayloads.Burst(shell.id, shell.kind, where, out, block,
                o.entity instanceof LivingEntity, stopped, strike != null && strike.through() > 0));
    }

    // --- Walls ---------------------------------------------------------------------------------

    /** Whether a block is no more than glass or leaves to a shell. */
    public static boolean breaksAtATouch(BlockState state) {
        return !state.isAir() && wall(state).toughness() <= 0;
    }

    private static Wall wall(BlockState state) {
        VoxelMaterial material = BlockMaterialMapper.classify(state);
        return Wall.of(material.blastResistance(), material.isFragile());
    }

    /** Wears a block down, and breaks it once it has had enough. */
    private static void wear(Flight shell, BlockPos pos, double amount) {
        ServerLevel level = shell.level;
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty() || !level.mayInteract(shell.gunner, pos)) {
            return;
        }
        double toughness = wall(state).toughness();
        if (Double.isInfinite(toughness)) {
            return;
        }
        Map<BlockPos, Damage> worn = WORN.computeIfAbsent(level, l -> new HashMap<>());
        Damage damage = worn.computeIfAbsent(pos.immutable(), p -> new Damage());
        damage.wear += amount;
        damage.last = level.getGameTime();
        if (damage.wear >= toughness) {
            worn.remove(pos);
            level.destroyBlockProgress(crack(pos), pos, -1);
            level.destroyBlock(pos, false, shell.gunner);
        } else {
            level.destroyBlockProgress(crack(pos), pos, (int) (9 * damage.wear / toughness));
        }
    }

    /** Cracks belong to whoever is digging. This is nobody. */
    private static int crack(BlockPos pos) {
        return Integer.MIN_VALUE | pos.hashCode();
    }

    private static void forget(ServerLevel level, Map<BlockPos, Damage> worn) {
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Damage>> it = worn.entrySet().iterator(); it.hasNext();) {
            Map.Entry<BlockPos, Damage> entry = it.next();
            if (now - entry.getValue().last > FORGET) {
                level.destroyBlockProgress(crack(entry.getKey()), entry.getKey(), -1);
                it.remove();
            }
        }
    }
}
