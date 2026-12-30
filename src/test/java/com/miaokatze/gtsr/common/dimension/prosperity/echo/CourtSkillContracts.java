// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

/** Exercise real DO-01 casts on the common native combat arena, without a renderer or synthetic damage. */
public final class CourtSkillContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho boss = new EntityOldEcho(world);
    private final CourtCombat combat;

    private CourtSkillContracts() throws Exception {
        this(4);
    }

    private CourtSkillContracts(int targetPhase) throws Exception {
        boss.initializeEcho(EchoKind.DO01, CourtCombat.PREFIX + "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(boss);
        boss.setAttackTarget(player);
        boss.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        for (int phase = 1; phase < targetPhase; phase++) {
            boss.setHealth(0);
            while (boss.getPhaseLockTicks() > 0) boss.tickPhaseTransition();
        }
        check(boss.getCombatPhase() == targetPhase, "court setup");
        combat = (CourtCombat) get(boss, "court");
        player.setPosition(10, 40, 0);
    }

    public static void verify() throws Exception {
        phases();
        CourtSkillContracts recorder = new CourtSkillContracts();
        for (int slot = 1; slot <= 15; ++slot) {
            recorder.combat.begin(slot, recorder.player);
            check(recorder.boss.getSkillId() == slot, "recordable C" + slot);
            check(get(recorder.combat, "basis") != null, "court cast anchor");
            recorder.combat.cancel();
            check(recorder.boss.getSkillId() == 0 && get(recorder.combat, "basis") == null, "court cast released");
        }
        new CourtSkillContracts().run(1, 0, 14, 64, 108);
        new CourtSkillContracts().run(2, 0, 14, 62, 112);
        new CourtSkillContracts().run(3, 0, 14, 60, 116, 96, 128, 120, 92 + 10);
        new CourtSkillContracts().run(6, 12, 13, 90, 164);
        new CourtSkillContracts().run(6, 0, 13);
        new CourtSkillContracts().run(7, 0, 14, 80, 176);
        new CourtSkillContracts().run(8, 0, 14, 58, 100, 88, 112, 118, 132);
        new CourtSkillContracts().run(9, 0, 16, 60, 112, 98, 124, 136, 152);
        new CourtSkillContracts().run(10, 0, 21, 84, 120);
        new CourtSkillContracts().run(
            10,
            0,
            5,
            148,
            144,
            160,
            144,
            172,
            144,
            184,
            144,
            200,
            200,
            212,
            200,
            224,
            200,
            236,
            200,
            248,
            200,
            260,
            200);
        new CourtSkillContracts().riftExit();
        new CourtSkillContracts().run(12, 0, 14, 58, 104, 80, 68);
        new CourtSkillContracts().run(14, 0, 14, 60, 80, 82, 92, 104, 100, 126, 112);
        new CourtSkillContracts().run(15, 0, 14, 83, 144);
        new CourtSkillContracts().rainAndTide();
        new CourtSkillContracts().boil();
        new CourtSkillContracts().overlap();
        new CourtSkillContracts().burden();
        new CourtSkillContracts().crease();
        new CourtSkillContracts().judgment();
        new CourtSkillContracts().stasisPriority();
        new CourtSkillContracts(2).quickCast();
        new CourtSkillContracts().gunStasis();
        CourtPairProbe.verify(new CourtSkillContracts().boss);
    }

    private void quickCast() throws Exception {
        EntityPlayer other = partner();
        combat.begin(CourtClock.GATE, player);
        String key = "gtsr.court.gun_quick";
        for (int t = 1; t <= CourtClock.end(CourtClock.GATE); ++t) {
            combat.gunHit();
            combat.tick();
            check(!boss.quickCourtCast(), "a shot cannot accelerate the current cast");
        }
        NBTTagCompound saved = new NBTTagCompound();
        combat.write(saved);
        CourtCombat resumed = new CourtCombat(boss);
        resumed.read(saved);
        resumed.begin(CourtClock.FOLD, player);
        float prior = damage();
        for (int t = 0; t < 112; ++t) {
            check(boss.getSkillId() == CourtClock.FOLD && boss.quickCourtCast(), "one queued cast survives a reload");
            check(boss.getSkillTicks() == t + Math.min(29, t), "only the first 29 real ticks are doubled");
            check(boss.courtPartial(.5f) == (t < 29 ? 1 : .5f), "fast interpolation ends on contact");
            resumed.gunHit();
            player.setPosition(CourtClock.crease(58), 40, 0);
            resumed.tick();
            check(damage() == prior + (t < 28 ? 0 : 144), "first hit at tick 29, no double contact");
        }
        check(boss.getSkillId() == 0 && !boss.quickCourtCast(), "unchanged sweep and recovery");
        check(key.equals(get(player, "feedback")) && key.equals(get(other, "feedback")), "one warning per player");
        resumed.begin(CourtClock.SPIKES, player);
        check(!boss.quickCourtCast(), "continuous fire cannot queue another cast during recovery");
        resumed.gunHit();
        check((key + " " + key).equals(get(player, "feedback")), "new shot after the cast can trigger again");
        resumed.cancel(true);
    }

    private void gunStasis() throws Exception {
        prepareCourt(CourtClock.CROSS);
        String key = "gtsr.court.gun_stasis";
        for (int t = 0; t < CourtClock.end(CourtClock.CROSS); ++t) {
            combat.gunHit();
            check(boss.getSkillId() == CourtClock.CROSS && boss.getSkillTicks() == t, "finish the active cast");
            combat.tick();
        }
        for (int t = 0; t < CourtClock.end(CourtClock.STASIS); ++t) {
            combat.gunHit();
            check(boss.getSkillId() == CourtClock.STASIS && boss.getSkillTicks() == t, "full stasis duration");
            check(boss.courtPartial(.5f) == .5f && CourtStasis.held(player) == CourtClock.stopped(t), "full freeze");
            combat.tick();
        }
        check(boss.getSkillId() == 0 && key.equals(get(player, "feedback")), "no retrigger during the whole cast");
        combat.gunHit();
        combat.tick();
        check(
            boss.getSkillId() == CourtClock.STASIS && (key + " " + key).equals(get(player, "feedback")),
            "another shot can immediately ready the next stasis after recovery");
        combat.cancel(true);
    }

    private static void phases() throws Exception {
        int[] unlock = { 0, 1, 1, 2, 2, 3, 3, 3, 4, 4, 4, 4, 1, 1, 2, 2 };
        int[][] order = (int[][]) get(CourtCombat.class, null, "ORDER");
        for (int p = 1; p <= 4; ++p) {
            boolean[] reached = new boolean[16];
            for (int slot : order[p - 1]) {
                check(!reached[slot] && slot != 11, "no duplicate or scheduled stasis");
                reached[slot] = true;
            }
            for (int i = 1; i <= 15; ++i) {
                check(CourtCombat.unlocked(p, i) == (p >= unlock[i]), "cumulative phase " + p + " C" + i);
                check(reached[i] == (p >= unlock[i] && i != 11), "scheduled C" + i);
            }
        }
    }

    private float damage() throws Exception {
        return (float) get(player, "damage");
    }

    private EntityPlayer partner() throws Exception {
        EntityPlayer other = allocate(player.getClass());
        invoke(other, "init", new Class<?>[] { EchoSquadArena.class }, world);
        other.setEntityId(-world.playerEntities.size());
        set(Entity.class, other, "entityUniqueID", UUID.randomUUID());
        return other;
    }

    private CourtCombat prepareCourt(int skill) throws Exception {
        set(combat, "lastPhase", 4);
        int[] order = ((int[][]) get(combat, "ORDER"))[3];
        if (skill == CourtClock.STASIS) set(combat, "stasisReady", world.getTotalWorldTime());
        else for (int i = 0; i < order.length; i++) if (order[i] == skill) set(combat, "cursor", i);
        set(combat, "delay", 0);
        combat.tick();
        check(boss.getSkillId() == skill, "fixed court cast " + skill);
        return combat;
    }

    private void run(int slot, double x, double z, int... events) throws Exception {
        player.setPosition(x, 40, z);
        combat.begin(slot, player);
        float yaw = boss.rotationYawHead;
        int amount = 0, cursor = 0;
        for (int t = 1; t <= CourtClock.end(slot); t++) {
            if (slot == 3 && t == 61) player.setPosition(12, 40, 14);
            if (slot == 3 && t == 118) player.setPosition(7, 40, 14);
            if (slot == 12 && t == 70) player.setPosition(9, 40, 14);
            if (slot == 14 && t == 80) player.setPosition(-6, 40, 14);
            if (slot == 14 && t == 102) player.setPosition(5, 40, 14);
            if (slot == 14 && t == 123) player.setPosition(0, 40, 14);
            combat.tick();
            if (cursor < events.length && t == events[cursor]) {
                amount += events[cursor + 1];
                cursor += 2;
            }
            check(
                damage() == amount && boss.courtSentences(player) == 0,
                "C" + slot + "@" + t + " expected " + amount + " HP and no marks");
            int fire = slot == CourtClock.BOLT && t >= 120 ? 10 : 0;
            check(
                (float) get(player, "fireDamage") == fire && (float) get(player, "magicDamage") == amount - fire,
                "only the third bolt adds fire at " + t);
            check(boss.rotationYawHead == yaw, "moving players never move a published axis");
            check(boss.getSkillId() == (t < CourtClock.end(slot) ? slot : 0), "end of C" + slot);
        }
        check(
            cursor == events.length && get(combat, "basis") == null
                && ((java.util.Set<?>) get(combat, "swept")).isEmpty(),
            "completed all groups");
    }

    private void riftExit() throws Exception {
        player.setPosition(5, 40, 0);
        combat.begin(CourtClock.RIFT, player);
        // The cast now points along +X. Local (0,5) is under all three cuts and is one hit per pulse.
        for (int i = 2; i < 5; ++i) check(
            CourtClock.area(CourtClock.RIFT, i)
                .contains(0, 5, 0),
            "intersection sample is inside all three finite belts");
        int expected = 0;
        for (int t = 1; t <= CourtClock.end(CourtClock.RIFT); ++t) {
            if (t == 149 || t == 201 || t == 227) player.setPosition(0, 40, 10);
            if (t == 171 || t == 223 || t == 261) player.setPosition(5, 40, 0);
            if (t == 248) player.setPosition(0, 40, 4); // Centre of the first oblique strip only.
            if (t == 148 || t == 172 || t == 184) expected += 144;
            if (t == 200 || t == 224 || t == 248 || t == 260) expected += 200;
            combat.tick();
            check(damage() == expected, "leaving a fissure stops damage until a live re-entry at tick " + t);
        }
    }

    private void rainAndTide() throws Exception {
        player.setPosition(0, 40, 14);
        EntityPlayer gap = partner(), first = partner(), last = partner();
        gap.setPosition(4, 40, 14);
        last.setPosition(-4, 40, 14);
        first.setPosition(12, 40, 14);
        combat.begin(12, player);
        for (int t = 1; t < 94; ++t) {
            if (t == 59 || t == 81) player.setPosition(-8, 40, 14);
            if (t == 69) first.setPosition(18.75, 40, 14);
            if (t == 70) {
                gap.setPosition(0, 40, 14);
                player.setPosition(16, 40, 14);
            }
            if (t == 80) {
                first.setPosition(18.751, 40, 14);
                gap.setPosition(4, 40, 14);
            }
            if (t == 91) last.setPosition(-10.75, 40, 14);
            if (t == 92) gap.setPosition(0, 40, 14);
            combat.tick();
            check(damage() == (t < 58 ? 0 : t < 80 ? 104 : 172), "one hit per wave across all five lanes");
            check((float) get(first, "damage") == (t < 69 ? 0 : 104), "last tick of first wave at outer edge");
            check((float) get(last, "damage") == (t < 91 ? 0 : 68), "last tick of second wave at inner edge");
            check((float) get(gap, "damage") == 0, "safe to cross between waves");
        }
        player.setPosition(0, 40, 14);
        combat.cancel();
        combat.begin(15, player);
        gap.setPosition(6, 40, 14);
        for (int t = 1; t <= 109; ++t) {
            if (t == 94) player.setPosition(14, 40, 18);
            combat.tick();
        }
        check((float) get(gap, "damage") == 0 && damage() == 316, "one tide hit across both fronts");
        combat.cancel(true);
    }

    private static int boilMagic(int tick) {
        return Math.min(8, Math.max(0, (tick - 48) / 20)) * 10;
    }

    private static int boilFire(int tick) {
        return (tick >= 128 ? 2 : 0) + (tick >= 208 ? 2 : 0);
    }

    private void boil() throws Exception {
        EntityPlayer gone = partner(), late = partner();
        late.setPosition(140, 40, 0);
        combat.begin(5, player);
        for (int t = 1; t <= 230; ++t) {
            if (t == 52) late.setPosition(2, 40, 0);
            if (t == 70) gone.setPosition(140, 40, 0);
            if (t == 74) gone.setPosition(-2, 40, 0);
            combat.tickStatus();
            if (t <= 85) combat.tick();
            if (t == 86) {
                combat.begin(6, player);
                player.setPosition(0, 40, 12);
            }
            if (t > 86) combat.tick();
            check(
                (float) get(player, "magicDamage") == boilMagic(t) && (float) get(player, "fireDamage") == boilFire(t)
                    && damage() == boilMagic(t) + boilFire(t)
                    && combat.count(player) == 0,
                "boil pulse " + t);
        }
        check((float) get(late, "damage") == 0 && (float) get(gone, "damage") == 10, "status binds this visit");
        combat.cancel(true);
    }

    /** Phase III chains C5 into C7. Heat tick six lands two ticks after the falling field. */
    private void overlap() throws Exception {
        world.playerEntities.clear();
        CourtLifeProbe actor = CourtLifeProbe.join(boss, UUID.randomUUID(), 36, 0);
        actor.setPosition(0, 40, 14);
        actor.nativeWindow = true;
        combat.begin(CourtClock.BOIL, actor);
        for (int t = 1; t <= 208; ++t) {
            if (actor.hurtResistantTime > 0) actor.hurtResistantTime--;
            combat.tickStatus();
            if (t == 86) combat.begin(CourtClock.FALL, actor);
            else combat.tick();
            check(actor.accepted == boilMagic(t) + boilFire(t) + (t >= 166 ? 176 : 0), "independent heat pulse " + t);
            if (t == 168) check(
                actor.hurtResistantTime == 18 && actor.gtsr$getLastDamage() == 176,
                "heat preserves protection against unrelated hits");
        }
        combat.cancel(true);
    }

    private void burden() throws Exception {
        world.playerEntities.clear();
        CourtLifeProbe actor = CourtLifeProbe.join(boss, UUID.randomUUID(), 33, 10);
        CourtLifeProbe other = CourtLifeProbe.join(boss, UUID.randomUUID(), 34, -10);
        CourtLifeProbe lateTick = CourtLifeProbe.join(boss, UUID.randomUUID(), 35, 4);
        other.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 600, 3));
        combat.begin(13, actor);
        for (int t = 1; t <= 444; t++) {
            actor.advanceEffects();
            combat.tickStatus();
            if (t <= 77) combat.tick();
            lateTick.advanceEffects();
            PotionEffect effect = actor.getActivePotionEffect(Potion.moveSlowdown);
            PotionEffect late = lateTick.getActivePotionEffect(Potion.moveSlowdown);
            if (t >= 40 && t < 440) {
                check(
                    effect != null && effect.getAmplifier() == 1 && effect.getDuration() == 441 - t,
                    "burden before owner tick " + t);
                check(
                    late != null && late.getAmplifier() == 1 && late.getDuration() == 440 - t,
                    "burden after owner tick " + t);
                check(
                    combat.remaining(actor, 13) == 440 - t && combat.remaining(lateTick, 13) == 440 - t,
                    "400 active world ticks for both orders " + t);
            } else check(effect == null && late == null, "no lingering burden");
        }
        check(
            other.getActivePotionEffect(Potion.moveSlowdown)
                .getAmplifier() == 3,
            "preserve stronger foreign slow");
        combat.begin(13, actor);
        for (int t = 1; t <= 40; t++) combat.tick();
        check(actor.getActivePotionEffect(Potion.moveSlowdown) != null, "real effect on second cast");
        combat.cancel(true);
        check(actor.getActivePotionEffect(Potion.moveSlowdown) == null, "reset strips own slow");
        check(other.getActivePotionEffect(Potion.moveSlowdown) != null, "reset preserves foreign slow");
        actor.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 575, 0));
        for (int t = 1; t <= 130; t++) {
            actor.advanceEffects();
            combat.tickStatus();
            if (t == 1 || t == 91) combat.begin(CourtClock.WEIGHT, actor);
            if (t <= 77 || t > 90) combat.tick();
        }
        PotionEffect merged = actor.getActivePotionEffect(Potion.moveSlowdown);
        check(
            merged.getAmplifier() == 1 && merged.getDuration() == 401 && combat.remaining(actor, 13) == 400,
            "burden refreshes without stacking");
        combat.cancel(true);
        PotionEffect restored = actor.getActivePotionEffect(Potion.moveSlowdown);
        check(restored.getAmplifier() == 0 && restored.getDuration() == 445, "foreign clock continued across refresh");
        combat.begin(CourtClock.WEIGHT, actor);
        for (int t = 1; t <= 40; t++) combat.tick();
        actor.removePotionEffect(Potion.moveSlowdown.id);
        combat.tickStatus();
        combat.cancel(true);
        check(actor.getActivePotionEffect(Potion.moveSlowdown) == null, "cure does not restore an old effect");
    }

    private void crease() throws Exception {
        CourtCombat court = prepareCourt(CourtClock.FOLD);
        EntityPlayer other = partner();
        other.setPosition(15, 40, 7.001);
        for (int age = 1; age <= 140; age++) {
            player.setPosition(CourtClock.crease(age), 40, 7);
            court.tick();
            check(damage() == (age < 58 ? 0 : 144), "moving crest pays once at inclusive edge " + age);
            check((float) get(other, "damage") == 0, "outside the announced edge");
            check(boss.courtSentences(player) == 0, "fold does not add a verdict");
        }
    }

    private void judgment() throws Exception {
        CourtCombat court = prepareCourt(CourtClock.STASIS);
        EntityPlayer other = partner();
        other.motionX = .3;
        EntityPlayer gone = partner(), late = partner();
        List<EntityPlayer> crowd = new ArrayList<>();
        for (int i = 0; i < 17; i++) crowd.add(partner());
        late.setPosition(140, 40, 0);
        Entity near = new com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile(world);
        near.setPosition(10, 40, 0);
        Entity far = new com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile(world);
        far.setPosition(140, 40, 0);
        for (int t = 1; t <= 112; t++) {
            if (t == 49) {
                gone.setPosition(140, 40, 0);
                late.setPosition(9, 40, 0);
            }
            if (t == 64) gone.setPosition(10, 40, 0);
            court.tick();
            check(CourtStasis.held(player) == CourtClock.stopped(t), "stasis window " + t);
            check(CourtStasis.paused(near) == CourtClock.stopped(t) && !CourtStasis.paused(far), "local projectiles");
            int paid = t < CourtClock.RESUME ? 0 : 1;
            check(boss.courtSentences(player) == paid && boss.courtSentences(other) == paid, "independent marks " + t);
            check(damage() == 180 * paid && (float) get(other, "damage") == 180 * paid, "one hit per group");
            check(boss.courtSentences(gone) == 0 && boss.courtSentences(late) == 0, "no late lock or re-capture");
            for (EntityPlayer member : crowd) {
                check(
                    CourtStasis.held(member) == CourtClock.stopped(t) && boss.courtSentences(member) == paid
                        && (float) get(member, "damage") == 180 * paid,
                    "targets beyond the first packet remain individually accountable " + t);
            }
        }
        check(other.motionX == .3, "restore original momentum before the hit");
        NBTTagCompound save = new NBTTagCompound();
        court.write(save);
        CourtCombat restored = new CourtCombat(boss);
        restored.read(save);
        check(restored.count(player) == 1, "surviving account retains its counter across save");
        CourtJudgement.cloneLife(player, player, true);
        check(restored.count(player) == 0 && restored.count(other) == 1, "only the new life starts at zero");
        court.cancel(true);
        check(boss.courtSentences(other) == 0 && !CourtStasis.held(other), "round cleanup");
        CourtLifeProbe.verify(boss);
    }

    private void stasisPriority() throws Exception {
        CourtCombat court = prepareCourt(8);
        check((long) get(court, "stasisReady") == world.getTotalWorldTime() + 1200, "initial full cooldown");
        world.getWorldInfo()
            .incrementTotalWorldTime(1200);
        for (int age = 1; age < CourtClock.end(8); age++) {
            court.tick();
            check(boss.getSkillId() == 8, "readiness cannot interrupt the active cast");
        }
        court.tick();
        check(boss.getSkillId() == 11 && boss.getSkillTicks() == 0, "first free tick starts stasis");
        check((long) get(court, "stasisReady") == world.getTotalWorldTime() + 1200, "actual start owns cooldown");
        for (int t = 0; t < 48; t++) court.tick();
        check(CourtStasis.held(player), "locked before cancellation");
        Entity shot = new com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile(world);
        for (boolean expanded : new boolean[] { false, true }) {
            boss.setBattlefield(0, 40, 0, expanded);
            int high = expanded ? 52 : 24;
            int radius = expanded ? 36 : 26;
            shot.setPosition(radius, 40 + high, 0);
            check(CourtStasis.paused(shot), "hold airborne shots up to the roof");
            check(!boss.battlefieldContains(shot.posX, shot.posY, shot.posZ), "player bounds stay on the floor");
            shot.setPosition(radius + .01, 48, 0);
            check(!CourtStasis.paused(shot), "outside the plaza");
            shot.setPosition(0, 40 + high + .01, 0);
            check(!CourtStasis.paused(shot), "above the roof");
        }
        shot.setPosition(0, 68, 0);
        check(CourtStasis.paused(shot), "in flight towards the high court");
        court.cancel();
        check(!CourtStasis.paused(shot), "shot released with the interrupted cast");
        check(!CourtStasis.held(player) && boss.courtSentences(player) == 0, "cancel without a delayed hit");
    }

}
