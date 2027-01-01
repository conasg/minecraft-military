package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

import com.conasg.modernwarfare.core.medic.Remains;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.body.Bodies;
import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.body.BodyMenu;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

public final class BodyGameTests {

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw assertFail(message);
        }
    }

    private static ServerPlayer dressed(GameTestHelper helper) {
        ServerPlayer player = RagdollGameTests.somebody(helper);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModernWarfareRegistries.COMBAT_HELMET));
        player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
        player.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 5));
        CommsSlotContainer.setCommsItem(player, new ItemStack(ModernWarfareRegistries.TACTICAL_RADIO));
        return player;
    }

    private static BodyEntity kill(GameTestHelper helper, ServerPlayer player) {
        player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000);
        check(!player.isAlive(), "should be dead");
        return bodyNear(helper, player.position());
    }

    private static BodyEntity bodyNear(GameTestHelper helper, Vec3 at) {
        List<BodyEntity> found = helper.getLevel().getEntitiesOfClass(BodyEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(4));
        check(found.size() == 1, "one body, not " + found.size());
        return found.getFirst();
    }

    /** All they carried is on the body. Whoever takes the helmet leaves it without one, and nothing can be put on it. */
    public void theDeadAreSearched(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        ServerPlayer other = RagdollGameTests.somebody(helper);
        helper.startSequence().thenExecute(() -> {
            BodyEntity body = kill(helper, player);
            check(helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4)).isEmpty(), "nothing should lie about");
            check(body.worn(EquipmentSlot.HEAD).is(ModernWarfareRegistries.COMBAT_HELMET) && body.worn(EquipmentSlot.MAINHAND).is(Items.IRON_SWORD), "dressed as they were");
        }).thenIdle(30).thenExecute(() -> {
            BodyEntity body = bodyNear(helper, player.position());
            Vec3 beside = body.position().add(1, 0, 0);
            other.teleportTo(beside.x, beside.y, beside.z);
            other.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, body.position().add(0, 0.1, 0));
            check(Bodies.aimedAt(other) == body, "should look at it");
            check(Bodies.search(other, body) && other.containerMenu instanceof BodyMenu, "should open");
            BodyMenu menu = (BodyMenu) other.containerMenu;
            check(menu.getSlot(0).getItem().is(ModernWarfareRegistries.COMBAT_HELMET) && menu.getSlot(5).getItem().is(ModernWarfareRegistries.TACTICAL_RADIO), "the gear comes first");
            menu.clicked(0, 0, ContainerInput.QUICK_MOVE, other);
            check(other.getInventory().countItem(ModernWarfareRegistries.COMBAT_HELMET) == 1 && body.worn(EquipmentSlot.HEAD).isEmpty(), "the helmet is gone from it");
            check(!menu.getSlot(0).mayPlace(new ItemStack(Items.DIRT)), "and nothing goes on");
            menu.clickMenuButton(other, BodyMenu.TAKE_ALL);
            check(other.getInventory().countItem(Items.DIAMOND) == 5 && other.getInventory().countItem(ModernWarfareRegistries.TACTICAL_RADIO) == 1, "all the rest");
            check(body.worn(EquipmentSlot.MAINHAND).isEmpty(), "and its hands are empty");
            other.teleportTo(beside.x + 5, beside.y, beside.z);
            check(!menu.stillValid(other), "not from over there");
            body.discard();
            player.discard();
            other.discard();
        }).thenSucceed();
    }

    /** The body stays as it is when its owner respawns. It falls if the ground goes, and a hit moves it. */
    public void theBodyStaysBehind(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        BodyEntity[] body = new BodyEntity[1];
        BodyPose[] lay = new BodyPose[1];
        helper.startSequence().thenExecute(() -> body[0] = kill(helper, player)).thenIdle(160).thenExecute(() -> {
            check(body[0].ownerId() == player.getId(), "they still look at their screen");
            lay[0] = body[0].lies();
            check(lay[0].equals(Ragdolls.pose(player)), "it lies as they do");
            player.discard();
        }).thenIdle(60).thenExecute(() -> {
            check(body[0].ownerId() == -1, "they have respawned");
            check(body[0].lies().equals(lay[0]), "and it should not have moved at all");
            body[0].strike(com.conasg.modernwarfare.mc.flight.Conv.mc(lay[0].at(BodyPart.TORSO)), new Vec3(0, 220, 0));
        }).thenIdle(3).thenExecute(() -> check(body[0].lies().at(BodyPart.TORSO).y() > lay[0].at(BodyPart.TORSO).y() + 0.03, "a hit moves it")).thenIdle(70).thenExecute(() -> {
            BlockPos under = BlockPos.containing(com.conasg.modernwarfare.mc.flight.Conv.mc(body[0].lies().at(BodyPart.TORSO)));
            for (BlockPos p : BlockPos.betweenClosed(under.offset(-2, -1, -2), under.offset(2, -1, 2))) {
                helper.getLevel().setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
            lay[0] = body[0].lies();
        }).thenWaitUntil(() -> check(body[0].isRemoved() || body[0].lies().at(BodyPart.TORSO).y() < lay[0].at(BodyPart.TORSO).y() - 0.5, "waiting for it to fall")).thenExecute(() -> body[0].discard()).thenSucceed();
    }

    /** An explosion throws a body about, and it comes to rest again. */
    public void blastThrowsABody(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        BodyEntity[] body = new BodyEntity[1];
        Vec3[] from = new Vec3[1];
        helper.startSequence().thenExecute(() -> body[0] = kill(helper, player)).thenIdle(70).thenExecute(player::discard).thenIdle(5).thenExecute(() -> {
            from[0] = body[0].position();
            Vec3 at = from[0].add(-1.8, 0.2, 0);
            OverpressureEngine.detonate(helper.getLevel(), BlastSpec.builder(new com.conasg.overpressure.core.math.Vec3(at.x, at.y, at.z)).tntEquivalentKg(1)
                    .burstGeometry(BurstGeometry.SURFACE).profile(BlastProfile.BARE_CHARGE).worldScale(BlastSpec.DEFAULT_WORLD_SCALE).seed(3).build());
        }).thenIdle(60).thenExecute(() -> {
            double moved = body[0].position().distanceTo(from[0]);
            check(moved > 1.5, "it moved only " + moved);
            body[0].discard();
        }).thenSucceed();
    }

    /** Their owner gets everything back to its place, also after the world was closed in between. */
    public void theirOwnBodyGivesEverythingBack(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        helper.startSequence().thenExecute(() -> {
            BodyEntity dead = kill(helper, player);
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
            dead.saveWithoutId(out);
            BodyEntity body = new BodyEntity(ModernWarfareRegistries.BODY, helper.getLevel());
            body.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), out.buildResult()));
            dead.discard();
            check(body.lies() != null && body.lies().at(BodyPart.HEAD).distance(dead.lies().at(BodyPart.HEAD)) < 1e-6, "it should lie the same");
            check(body.worn(EquipmentSlot.HEAD).is(ModernWarfareRegistries.COMBAT_HELMET) && body.getName().getString().equals(player.getGameProfile().name()), "and be the same");
            body.setUUID(java.util.UUID.randomUUID());
            helper.getLevel().addFreshEntity(body);
            player.setHealth(20);
            Ragdolls.mark(player, false);
            check(Bodies.search(player, body), "should open");
            ((BodyMenu) player.containerMenu).clickMenuButton(player, BodyMenu.TAKE_ALL);
            check(player.getItemBySlot(EquipmentSlot.HEAD).is(ModernWarfareRegistries.COMBAT_HELMET) && player.getInventory().getItem(0).is(Items.IRON_SWORD)
                    && player.getInventory().getItem(20).is(Items.DIAMOND) && CommsSlotContainer.getCommsItem(player).is(ModernWarfareRegistries.TACTICAL_RADIO), "all where it was");
            body.discard();
            player.discard();
        }).thenSucceed();
    }

    /** However long ago somebody died, their body stays until somebody takes something, and goes half an hour after that. */
    public void aBodyGoesOnceLooted(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        long now = helper.getLevel().getGameTime();
        BodyEntity[] bodies = new BodyEntity[2];
        helper.startSequence().thenExecute(() -> {
            BodyEntity dead = kill(helper, player);
            check(saved(helper, dead).getLongOr("Looted", 0) == Remains.UNTOUCHED, "nobody has taken anything");
            bodies[0] = aged(helper, dead, now - 1_000_000, Remains.UNTOUCHED);
            dead.things().removeItem(20, 2);
            check(saved(helper, dead).getLongOr("Looted", Remains.UNTOUCHED) >= now, "now somebody has");
            bodies[1] = aged(helper, dead, now - 1_000_000, now - 36_001);
            dead.discard();
            player.discard();
        }).thenIdle(110).thenExecute(() -> {
            check(!bodies[0].isRemoved(), "should wait for somebody to loot it");
            check(bodies[1].isRemoved(), "should be gone");
            bodies[0].discard();
        }).thenSucceed();
    }

    private static CompoundTag saved(GameTestHelper helper, BodyEntity body) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        body.saveWithoutId(out);
        return out.buildResult();
    }

    private static BodyEntity aged(GameTestHelper helper, BodyEntity from, long died, long looted) {
        CompoundTag tag = saved(helper, from);
        tag.putLong("Died", died);
        tag.putLong("Looted", looted);
        BodyEntity body = new BodyEntity(ModernWarfareRegistries.BODY, helper.getLevel());
        body.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
        body.setUUID(java.util.UUID.randomUUID());
        helper.getLevel().addFreshEntity(body);
        return body;
    }

    /** With keepInventory there is a body too, dressed, but nobody can search it. */
    public void whoKeepsTheirThingsLeavesNone(GameTestHelper helper) {
        ServerPlayer player = dressed(helper);
        helper.startSequence().thenExecute(() -> {
            var rules = helper.getLevel().getGameRules();
            rules.set(GameRules.KEEP_INVENTORY, true, helper.getLevel().getServer());
            try {
                BodyEntity body = kill(helper, player);
                check(body.worn(EquipmentSlot.HEAD).is(ModernWarfareRegistries.COMBAT_HELMET), "it should look like them");
                check(player.getInventory().countItem(Items.DIAMOND) == 5, "and they keep what they had");
                ServerPlayer other = RagdollGameTests.somebody(helper);
                check(!Bodies.search(other, body) && !(other.containerMenu instanceof BodyMenu), "nobody can search it");
                other.discard();
                body.discard();
            } finally {
                rules.set(GameRules.KEEP_INVENTORY, false, helper.getLevel().getServer());
            }
            player.discard();
        }).thenSucceed();
    }
}
