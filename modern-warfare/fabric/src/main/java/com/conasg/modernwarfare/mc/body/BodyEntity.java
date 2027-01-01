package com.conasg.modernwarfare.mc.body;

import com.conasg.modernwarfare.core.medic.Remains;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.core.ragdoll.Obstacles;
import com.conasg.modernwarfare.core.ragdoll.Ragdoll;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.RagdollPayloads;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.uniform.Insignia;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.BlastReceiver;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.api.RadiationSource;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody's body, exactly as it came to lie, with all they carried. It is there from the moment they die. Until they respawn
 * it lies just as their own ragdoll does, and then it has that to itself. At rest it costs nothing, and it falls on only if what
 * it lies on goes, or something hits it.
 */
public final class BodyEntity extends Entity implements BlastReceiver, RadiationSource {

    /** The places: 36 in the inventory as the game counts them, then boots to helmet, the other hand, radio, tablet, parachute and one to spare. */
    public static final int SLOTS = 45;
    static final int FEET = 36;
    static final int OFF_HAND = 40;
    static final int RADIO = 41;
    static final int TABLET = 42;
    static final int PARACHUTE = 43;

    private static final EquipmentSlot[] SHOWN = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private static final List<EntityDataAccessor<ItemStack>> DATA_WORN = worn();
    private static final EntityDataAccessor<ResolvableProfile> DATA_PROFILE = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.RESOLVABLE_PROFILE);
    private static final EntityDataAccessor<HumanoidArm> DATA_ARM = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.HUMANOID_ARM);
    private static final EntityDataAccessor<Long> DATA_DIED = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.LONG);
    /** The number of the player whose body it is, for as long as they have not respawned. */
    private static final EntityDataAccessor<Integer> DATA_OWNER = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.INT);
    /** With {@code keepInventory} they lie there dressed, but nobody can search them. */
    private static final EntityDataAccessor<Boolean> DATA_BARE = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final AttachmentType<BodyPose> POSE = AttachmentRegistry.create(ModernWarfare.id("body_pose"),
            b -> b.persistent(RagdollPayloads.SAVED_POSE).syncWith(RagdollPayloads.POSE, AttachmentSyncPredicate.all()));

    private static final double CALM = 1.5;
    private static final int LOOKS = 20;
    private static final int LOOKS_FOR_VEHICLES = 4;
    private static final double VEHICLE_MOVES = 0.5;
    private static final int CLEAR_OF_VEHICLE = 40;
    /** How far under a part something may be that it lies on. */
    private static final double LIES_ON = 0.35;
    /** Blocks per second for each kPa of a blast, above what it shrugs off. */
    private static final double PER_KPA = 0.4;
    private static final double SHRUGS_OFF = 12;
    private static final double SEEN_FROM = 200;

    private final SimpleContainer things = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            count();
            show();
        }
    };
    private int hand;
    /** How many things are on it, to notice when somebody takes some. */
    private int count;
    /** When somebody last took something, or {@link Remains#UNTOUCHED}. */
    private long looted = Remains.UNTOUCHED;
    /** The world was closed while it was still falling. */
    private boolean falls;
    @Nullable
    private ServerPlayer owner;
    @Nullable
    private VehicleEntity leaves;
    @Nullable
    private Ragdoll doll;
    private int resting;
    /** Which parts lie on something: one bit for each, or -1 if nobody has looked yet. */
    private int liesOn = -1;
    private int sinceHeard = 100;
    @Nullable
    private BodyPose before;
    @Nullable
    private BodyPose now;

    /** Makes the attachment known before anybody joins. A game is only ever sent those that both knew by then. */
    static void register() {
        // calling this is enough: it makes the game load this class
    }

    private static List<EntityDataAccessor<ItemStack>> worn() {
        List<EntityDataAccessor<ItemStack>> all = new ArrayList<>();
        for (int i = 0; i < SHOWN.length; i++) {
            all.add(SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.ITEM_STACK));
        }
        return all;
    }

    public BodyEntity(EntityType<? extends BodyEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Whatever they carried must have been put into {@link #things} already, unless they keep it. */
    static BodyEntity of(ServerPlayer player, boolean keeps) {
        BodyEntity body = new BodyEntity(ModernWarfareRegistries.BODY, player.level());
        body.owner = player;
        body.hand = player.getInventory().getSelectedSlot();
        body.entityData.set(DATA_PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
        body.entityData.set(DATA_ARM, player.getMainArm());
        body.entityData.set(DATA_DIED, player.level().getGameTime());
        body.entityData.set(DATA_OWNER, player.getId());
        Insignia.copy(player, body);
        body.leaves = player.getRootVehicle() instanceof VehicleEntity vehicle ? vehicle : null;
        body.resting = -CLEAR_OF_VEHICLE;
        body.setPos(player.position());
        BodyPose pose = Ragdolls.pose(player);
        body.lie(pose != null ? pose : BodyPose.standing(Conv.core(player.position()), -Math.toRadians(player.yBodyRot)));
        if (keeps) {
            for (int i = 0; i < SHOWN.length; i++) {
                body.entityData.set(DATA_WORN.get(i), player.getItemBySlot(SHOWN[i]).copy());
            }
            body.entityData.set(DATA_BARE, true);
        }
        return body;
    }

    public SimpleContainer things() {
        return things;
    }

    /** Whether anybody may look for what is on it. */
    public boolean isSearchable() {
        return !entityData.get(DATA_BARE);
    }

    private void count() {
        int left = 0;
        for (ItemStack stack : things.getItems()) {
            left += stack.getCount();
        }
        if (left < count) {
            looted = level().getGameTime();
        }
        count = left;
    }

    /** Whoever takes the helmet off a body leaves it without one. */
    private void show() {
        if (!isSearchable() || level().isClientSide()) {
            return;
        }
        for (int i = 0; i < SHOWN.length; i++) {
            entityData.set(DATA_WORN.get(i), things.getItem(i == 0 ? hand : i == 1 ? OFF_HAND : FEET + i - 2).copy());
        }
        Insignia.wears(this, things.getItem(RADIO).getItem() instanceof TacticalRadioItem, !things.getItem(PARACHUTE).isEmpty());
    }

    public ResolvableProfile profile() {
        return entityData.get(DATA_PROFILE);
    }

    public HumanoidArm mainArm() {
        return entityData.get(DATA_ARM);
    }

    public ItemStack worn(EquipmentSlot slot) {
        for (int i = 0; i < SHOWN.length; i++) {
            if (SHOWN[i] == slot) {
                return entityData.get(DATA_WORN.get(i));
            }
        }
        return ItemStack.EMPTY;
    }

    /** The number of the dead player who still looks at their screen, or -1. */
    public int ownerId() {
        return entityData.get(DATA_OWNER);
    }

    /** How much warmer than its surroundings it is, from 1 to 0. */
    public double warmth() {
        return Remains.warmth((double) (level().getGameTime() - entityData.get(DATA_DIED)));
    }

    @Override
    public Component getName() {
        return profile().name().map(Component::literal).map(Component.class::cast).orElseGet(super::getName);
    }

    /** How it lies. Null only as long as a game has not been told. */
    @Nullable
    public BodyPose lies() {
        return getAttached(POSE);
    }

    /** The same between two ticks, in the player's game. */
    @Nullable
    public BodyPose lies(float partial) {
        return before == null || now == null ? lies() : before == now ? now : before.lerp(now, partial);
    }

    private void lie(BodyPose pose) {
        setAttached(POSE, pose);
    }

    // --- Falling -----------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            before = now == null ? lies() : now;
            now = lies();
            return;
        }
        if (isRemoved()) {
            return;
        }
        sinceHeard++;
        if (tickCount % 100 == 0 && Remains.isOver(level.getGameTime(), entityData.get(DATA_DIED), looted, things.isEmpty(), ModernWarfareConfig.bodyMinutes())) {
            discard();
            return;
        }
        if (followOwner()) {
            return;
        }
        BodyPose pose = lies();
        if (pose == null) {
            discard();
            return;
        }
        if (falls) {
            falls = false;
            wake(pose);
        }
        if (doll == null || doll.calm() > CALM) {
            rest(level, pose);
        } else {
            fall(level, pose, doll);
        }
    }

    /** @return whether their own ragdoll still says how it lies */
    private boolean followOwner() {
        if (owner == null) {
            return false;
        }
        BodyPose pose = owner.isRemoved() || owner.isAlive() ? null : Ragdolls.pose(owner);
        Ragdoll theirs = pose == null ? null : Ragdolls.doll(owner);
        if (pose != null && theirs != null) {
            doll = theirs;
            if (!pose.equals(lies())) {
                lie(pose);
                setPos(owner.position());
            }
            return true;
        }
        if (!owner.isRemoved() && !owner.isAlive() && doll == null) {
            entityData.set(DATA_OWNER, -1); // died where nobody can fall: in the seat of an aircraft
        }
        if (owner.isRemoved() || owner.isAlive()) {
            owner = null;
            entityData.set(DATA_OWNER, -1);
        }
        if (doll == null) {
            doll = new Ragdoll(lies(), false, random.nextLong());
            if (leaves != null) {
                doll.carry(leaves.state().velocity());
            }
        }
        return false;
    }

    private void rest(ServerLevel level, BodyPose pose) {
        resting++;
        if (resting % LOOKS_FOR_VEHICLES == 0 && !level.getEntitiesOfClass(VehicleEntity.class, getBoundingBox().inflate(3),
                v -> v.state().velocity().length() > VEHICLE_MOVES).isEmpty()) {
            wake(pose);
        } else if (resting % LOOKS == 0 || liesOn < 0) {
            int before = liesOn;
            liesOn = supports(Ragdolls.around(level, pose, com.conasg.modernwarfare.core.math.Vec3.ZERO, null, new ArrayList<>()), pose);
            if (before >= 0 && (before & ~liesOn) != 0) {
                wake(pose);
            }
        }
    }

    private static int supports(Obstacles around, BodyPose pose) {
        int found = 0;
        for (BodyPart part : BodyPart.values()) {
            var at = pose.at(part);
            double floor = around.floor(at.x(), at.z(), at.y() + 0.1);
            if (!Double.isNaN(floor) && at.y() - floor < part.half().length() + LIES_ON) {
                found |= 1 << part.ordinal();
            }
        }
        return found;
    }

    private Ragdoll wake(BodyPose pose) {
        if (doll == null || doll.calm() > CALM) {
            doll = new Ragdoll(pose, false, random.nextLong());
        }
        liesOn = -1;
        return doll;
    }

    private void fall(ServerLevel level, BodyPose pose, Ragdoll doll) {
        if (leaves != null && ++resting >= 0) {
            leaves = null;
        }
        List<VehicleEntity> vehicles = new ArrayList<>();
        Obstacles around = Ragdolls.around(level, pose, doll.velocity().scale(Ragdoll.TICK * 1.5), leaves, vehicles);
        doll.tick(around);
        BodyPose next = doll.pose();
        lie(next);
        setPos(Ragdolls.feet(next, around));
        if (sinceHeard > 4 && Ragdolls.thud(level, position(), doll.slap())) {
            sinceHeard = 0;
        }
    }

    // --- What moves it -----------------------------------------------------------------------------

    /** @param push kilograms times blocks per second */
    public void strike(Vec3 where, Vec3 push) {
        BodyPose pose = lies();
        if (owner != null && Ragdolls.pose(owner) != null) {
            Ragdolls.strike(owner, where, push);
        } else if (pose != null) {
            wake(pose).strike(Conv.core(where), Conv.core(push));
        }
    }

    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        Vec3 origin = new Vec3(blast.origin().x(), blast.origin().y(), blast.origin().z());
        Vec3 away = position().add(0, 0.2, 0).subtract(origin);
        double pressure = BlastPhysics.peakOverpressureKPa(blast, Math.max(0.5, away.length())) * openness;
        if (pressure > SHRUGS_OFF) {
            pushFromExplosion(away.normalize().scale((pressure - SHRUGS_OFF) * PER_KPA / 20));
        }
    }

    /** Whoever still looks at their screen after dying is pushed themself. */
    @Override
    public void pushFromExplosion(Vec3 push) {
        BodyPose pose = lies();
        Vec3 velocity = Ragdolls.thrown(push);
        if (pose != null && owner == null && velocity.length() > 2.5) {
            wake(pose).hurl(Conv.core(velocity), 0.2);
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    /** People look for what is on it with {@link Bodies}, which knows how it lies. */
    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public float radiationUSvH() {
        float sum = 0;
        for (ItemStack stack : things.getItems()) {
            sum += stack.isEmpty() ? 0 : OverpressureRadiation.getSingleItemEmissionUSvH(stack) * stack.getCount();
        }
        return sum;
    }

    /** It reaches as far as a body can, however it lies. */
    @Override
    protected AABB makeBoundingBox(Vec3 at) {
        return new AABB(at.x - 0.9, at.y, at.z - 0.9, at.x + 0.9, at.y + 0.6, at.z + 0.9);
    }

    /** As far as the player would be. The game would go by how flat it is. */
    @Override
    public boolean shouldRenderAtSqrDistance(double squared) {
        double reach = SEEN_FROM * getViewScale();
        return squared < reach * reach;
    }

    // --- Saved ---------------------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        for (EntityDataAccessor<ItemStack> one : DATA_WORN) {
            builder.define(one, ItemStack.EMPTY);
        }
        builder.define(DATA_PROFILE, Mannequin.DEFAULT_PROFILE);
        builder.define(DATA_ARM, HumanoidArm.RIGHT);
        builder.define(DATA_DIED, 0L);
        builder.define(DATA_OWNER, -1);
        builder.define(DATA_BARE, false);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.store("Profile", ResolvableProfile.CODEC, profile());
        out.putLong("Died", entityData.get(DATA_DIED));
        out.putBoolean("LeftHanded", mainArm() == HumanoidArm.LEFT);
        out.putInt("Hand", hand);
        out.putBoolean("Bare", !isSearchable());
        out.putLong("Looted", looted);
        out.putBoolean("Falls", falls || (doll != null && doll.calm() <= CALM));
        net.minecraft.world.ContainerHelper.saveAllItems(out, things.getItems());
        if (!isSearchable()) {
            for (int i = 0; i < SHOWN.length; i++) {
                out.store("Worn" + i, ItemStack.OPTIONAL_CODEC, entityData.get(DATA_WORN.get(i)));
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(DATA_PROFILE, in.read("Profile", ResolvableProfile.CODEC).orElse(Mannequin.DEFAULT_PROFILE));
        entityData.set(DATA_DIED, in.getLongOr("Died", level().getGameTime()));
        entityData.set(DATA_ARM, in.getBooleanOr("LeftHanded", false) ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
        hand = Math.clamp(in.getIntOr("Hand", 0), 0, 8);
        entityData.set(DATA_BARE, in.getBooleanOr("Bare", false));
        looted = in.getLongOr("Looted", Remains.UNTOUCHED);
        falls = in.getBooleanOr("Falls", false);
        net.minecraft.world.ContainerHelper.loadAllItems(in, things.getItems());
        count();
        if (!isSearchable()) {
            for (int i = 0; i < SHOWN.length; i++) {
                entityData.set(DATA_WORN.get(i), in.read("Worn" + i, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
            }
        } else {
            show();
        }
    }
}
