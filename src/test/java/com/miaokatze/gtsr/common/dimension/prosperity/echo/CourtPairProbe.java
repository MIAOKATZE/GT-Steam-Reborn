// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityInteractEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.Clone;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;

import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;

/** Advance every server tick of a long, two-seat encounter. No writes to cooldowns, counters or skill state. */
final class CourtPairProbe {

    private final EntityOldEcho boss;
    private final World world;
    private final CourtCombat court;
    private final CourtStasis.Hooks hooks = new CourtStasis.Hooks();
    private CourtLifeProbe left, right;
    private int now, casts, deadline = 1 + 1200, waits;

    private CourtPairProbe(EntityOldEcho boss) throws Exception {
        this.boss = boss;
        world = boss.worldObj;
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        world.playerEntities.clear();
        left = CourtLifeProbe.join(boss, UUID.randomUUID(), 101, -8);
        right = CourtLifeProbe.join(boss, UUID.randomUUID(), 102, 8);
        boss.setBattlefield(0, 40, 0, true);
        check((boolean) invoke(boss, "prepareRound", new Class<?>[0]), "pair activated the courtyard");
        court = (CourtCombat) get(boss, "court");
    }

    static void verify(EntityOldEcho boss) throws Exception {
        new CourtPairProbe(boss).run();
    }

    private void until(int number, int age) {
        while (casts < number || boss.getSkillTicks() < age) {
            int skill = boss.getSkillId(), elapsed = boss.getSkillTicks();
            boolean free = skill == 0 || elapsed + 1 == CourtClock.end(skill);
            world.getWorldInfo()
                .incrementTotalWorldTime(++now);
            check(now < number * 1500, "each full wait, busy cast and release must converge");
            int a = boss.courtSentences(left), b = boss.courtSentences(right);
            left.advanceEffects();
            right.advanceEffects();
            court.tickStatus();
            court.tick();
            boolean stasis = boss.getSkillId() == CourtClock.STASIS;
            boolean start = stasis && boss.getSkillTicks() == 0;
            check(start == (now >= deadline && free), "first free cast after the full cooldown");
            if (start) {
                if (now > deadline) waits++;
                deadline = now + 1200;
                casts++;
            }
            if (!stasis || boss.getSkillTicks() != 108)
                check(boss.courtSentences(left) == a && boss.courtSentences(right) == b, "mark outside impact");
            BattleRounds.finish(world);
            check(boss.getCombatPhase() == 4 && boss.battleRound() == 0, "one survivor keeps the same round");
        }
        check(casts == number && boss.getSkillId() == CourtClock.STASIS && boss.getSkillTicks() == age, "cast clock");
    }

    private void marks(int a, int b) {
        check(boss.courtSentences(left) == a && boss.courtSentences(right) == b, "personal counts " + a + "/" + b);
    }

    private CourtLifeProbe clonePlayer(CourtLifeProbe old, boolean died) throws Exception {
        world.playerEntities.remove(old);
        CourtLifeProbe fresh = CourtLifeProbe.join(boss, old.getUniqueID(), old.getEntityId(), old.posX);
        hooks.clonePlayer(new Clone(fresh, old, died));
        check(!CourtStasis.held(old) && !CourtStasis.held(fresh), "no lock across player replacement");
        return fresh;
    }

    private void controls(boolean restrained) {
        AttackEntityEvent attack = new AttackEntityEvent(left, boss);
        EntityInteractEvent interact = new EntityInteractEvent(left, right);
        PlayerInteractEvent block = new PlayerInteractEvent(
            left,
            PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK,
            0,
            39,
            0,
            1,
            world);
        hooks.attack(attack);
        hooks.entity(interact);
        hooks.interact(block);
        check(
            attack.isCanceled() == restrained && interact.isCanceled() == restrained
                && block.isCanceled() == restrained,
            "attack and interaction gates follow the lock");
    }

    private void firstLock() {
        until(1, 47);
        controls(false);
        left.motionX = .25;
        Entity[] effects = { new EntityWeaponProjectile(world), new EntityWeaponSingularity(world),
            new EntityContainmentField(world) };
        for (Entity effect : effects) {
            effect.setPosition(-3, 60, 0);
            effect.motionX = .5;
            effect.ticksExisted = 7;
        }
        for (int t = 48; t < 108; t++) {
            if (t > 48) {
                left.setPosition(-7, 40, 2);
                left.motionX = 1;
            }
            until(1, t);
            controls(true);
            check(left.posX == -8 && left.posZ == 0 && left.motionX == 0, "no movement during the lock");
            for (Entity effect : effects) {
                effect.ticksExisted++;
                effect.onUpdate();
                check(
                    !effect.isDead && effect.posX == -3 && effect.motionX == .5 && effect.ticksExisted == 7,
                    "projectiles, singularities and beams retain their age and momentum");
            }
        }
        until(1, 108);
        controls(false);
        check(left.motionX == .25, "pre-lock momentum restored");
        for (Entity effect : effects) check(!CourtStasis.paused(effect), "no residual pause");
    }

    private void unloadedCaster(int cast, boolean reuseId) throws Exception {
        until(cast, 47);
        left.motionX = .25;
        right.motionZ = -.5;
        until(cast, 60);
        Entity shot = new EntityWeaponProjectile(world);
        shot.setPosition(0, 41, 0);
        TickEvent.WorldTickEvent end = new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.END, world);
        hooks.expired(end);
        check(CourtStasis.held(left) && CourtStasis.held(right) && CourtStasis.paused(shot), "live caster keeps STOP");
        check(world.loadedEntityList.remove(boss) && boss.isEntityAlive(), "unload without killing the court");
        if (reuseId) {
            EntityOldEcho replacement = new EntityOldEcho(world);
            replacement.setEntityId(boss.getEntityId());
            world.loadedEntityList.add(replacement);
        }
        hooks.expired(end);
        check(
            !CourtStasis.held(left) && !CourtStasis.held(right) && !CourtStasis.paused(shot),
            "an absent caster cancels all holds and projectile pauses on the first world edge");
        check(
            ((java.util.List<?>) get(CourtStasis.class, "ACTIVE")).isEmpty()
                && ((java.util.Map<?, ?>) get(CourtStasis.class, "HELD")).isEmpty(),
            "no stale server freeze");
        check(left.motionX == .25 && right.motionZ == -.5, "both original velocities restored");
        controls(false);
        if (reuseId) world.loadedEntityList.remove(world.getEntityByID(boss.getEntityId()));
        world.loadedEntityList.add(boss);
        until(cast, 108);
        marks(1, 8);
        check(left.paid == 1 && right.paid == 8, "an unloaded cast cannot resume its unpaid strike");
    }

    private void run() throws Exception {
        firstLock();
        marks(1, 1);
        check(left.ordinary + right.ordinary > 0 && left.paid == 1 && right.paid == 1, "only stasis adds marks");

        until(2, 52);
        right.setPosition(512, 64, -128);
        right.motionZ = .75;
        right.fallDistance = 5;
        until(2, 60);
        check(
            right.posX == 512 && right.posY == 64
                && right.posZ == -128
                && right.motionZ == .75
                && right.fallDistance == 5,
            "same-world ejection beyond tracking range retains the destination's position and motion");
        right.setPosition(8, 40, 0);
        check(CourtStasis.held(left) && !CourtStasis.held(right), "leaving only cancels one's own lock");
        until(2, 108);
        marks(2, 1);

        until(3, 60);
        CourtLifeProbe old = right;
        hooks.logout(new PlayerEvent.PlayerLoggedOutEvent(old));
        world.playerEntities.remove(old);
        right = CourtLifeProbe.join(boss, old.getUniqueID(), old.getEntityId(), 8);
        NBTTagCompound saved = (NBTTagCompound) old.getEntityData()
            .copy();
        for (Object key : saved.func_150296_c()) right.getEntityData()
            .setTag((String) key, saved.getTag((String) key));
        check(!CourtStasis.held(old) && !CourtStasis.held(right), "reconnect never inherits an active lock");
        until(3, 108);
        marks(3, 1);

        until(4, 60);
        hooks.transfer(new PlayerEvent.PlayerChangedDimensionEvent(right, 0, 1));
        right = clonePlayer(right, false);
        until(4, 108);
        marks(4, 1);

        until(5, 60);
        CourtLifeProbe offDuty = right;
        hooks.logout(new PlayerEvent.PlayerLoggedOutEvent(offDuty));
        world.playerEntities.remove(offDuty);
        right = CourtLifeProbe.join(boss, UUID.randomUUID(), offDuty.getEntityId(), 8);
        until(5, 108);
        marks(5, 0);
        until(6, 108);
        marks(6, 1);
        world.playerEntities.remove(right);
        right = offDuty;
        world.playerEntities.add(right);
        until(9, 108);
        marks(9, 4);

        until(10, 107);
        check(CourtStasis.held(left) && CourtStasis.held(right), "two independent pending verdicts");
        until(10, 108);
        marks(0, 5);
        check(left.paid == 10 && left.deaths == 1 && !left.isEntityAlive(), "one native tenth-mark death");
        check(right.deaths == 0 && right.isEntityAlive(), "the other player survived the same strike");
        CourtLifeProbe previousLife = left;
        left = clonePlayer(left, true);
        until(11, 108);
        check(boss.courtSentences(previousLife) == 0, "a delayed read of the dead actor cannot touch a new life");
        marks(1, 6);

        until(12, 60);
        right.setHealth(0);
        hooks.died(new LivingDeathEvent(right, DamageSource.fall));
        right = clonePlayer(right, true);
        until(12, 108);
        marks(2, 0);
        check(now > 12000 && waits > 0, "over ten minutes including a busy cooldown deadline");

        // Force neither damage nor marks. The two accounts now reach ten on alternating casts.
        int executions = 1;
        for (int i = 20; i <= 60; i += 10) {
            until(i, 108);
            marks(0, 8);
            check(left.paid == 10 && left.deaths == 1 && right.isEntityAlive(), "left life ended exactly once");
            executions += left.deaths;
            left = clonePlayer(left, true);
            if (i == 60) break;
            until(i + 2, 108);
            marks(2, 0);
            check(right.paid == 10 && right.deaths == 1 && left.isEntityAlive(), "right life ended exactly once");
            executions += right.deaths;
            right = clonePlayer(right, true);
        }
        check(executions == 10, "ten separate executions in one uninterrupted round");
        until(61, 107);
        right.setPosition(512, 64, -128);
        right.motionX = -.75;
        until(61, 108);
        check(
            !CourtStasis.held(right) && right.motionX == -.75 && right.paid == 8,
            "a teleport on the release tick cancels only the absent target");
        marks(1, 8);
        right.setPosition(8, 40, 0);
        unloadedCaster(62, false);
        unloadedCaster(63, true);
        until(64, 60);
        check(CourtStasis.held(left) && CourtStasis.held(right), "final pair held before leaving");
        right.setPosition(37, 40, 0);
        BattleRounds.finish(world);
        check(boss.battleRound() == 0 && boss.courtSentences(right) == 8, "one departure does not reset");
        left.setPosition(-37, 40, 0);
        BattleRounds.finish(world);
        check(
            boss.battleRound() == 1 && boss.getCombatPhase() == 1 && boss.getHealth() == boss.getMaxHealth(),
            "last departure resets the active court immediately");
        check(!CourtStasis.held(left) && !CourtStasis.held(right) && boss.getSkillId() == 0, "no orphaned holds");
        check(court.count(left) == 0 && court.count(right) == 0, "retired cast forgot both lives");
        marks(0, 0);
        BattleRounds.finish(world);
        check(boss.battleRound() == 1, "no repeated empty round reset");
        left.setPosition(-8, 40, 0);
        right.setPosition(8, 40, 0);
        check((boolean) invoke(boss, "prepareRound", new Class<?>[0]), "a fresh attempt can start");
        CourtCombat fresh = (CourtCombat) get(boss, "court");
        for (int i = 0; i < 120; i++) {
            world.getWorldInfo()
                .incrementTotalWorldTime(++now);
            fresh.tick();
        }
        check(left.paid == 1 && right.paid == 8, "cancelled blades cannot hit the fresh attempt");
        marks(0, 0);
    }
}
