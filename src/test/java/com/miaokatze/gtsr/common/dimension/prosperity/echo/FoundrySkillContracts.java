// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

/** Native terrain, damage and cancellation tests for each tool of DC-02. */
final class FoundrySkillContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho boss = new EntityOldEcho(world);
    private final FoundryCombat combat;

    private FoundrySkillContracts(int phase) throws Exception {
        boss.initializeEcho(EchoKind.DC02, "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(boss);
        boss.setAttackTarget(player);
        combat = (FoundryCombat) get(boss, "industrialCombat");
        for (int i = 1; i < phase; i++) {
            boss.setHealth(0);
            while (boss.getPhaseLockTicks() > 0) boss.tickPhaseTransition();
        }
        check(boss.getCombatPhase() == phase, "setup phase " + phase);
        player.setPosition(10, 40, 0);
    }

    static void verify() throws Exception {
        new FoundrySkillContracts(1).rotation();
        for (int phase = 1; phase <= 4; phase++) {
            new FoundrySkillContracts(phase).opener();
            new FoundrySkillContracts(phase).perimeter(false);
            new FoundrySkillContracts(phase).perimeter(true);
        }
        for (int id = 1; id <= 11; id++) {
            int phase = id < 3 ? 1 : id < 5 ? 2 : id < 8 ? 3 : 4;
            for (int mode = 0; mode < 3; mode++) new FoundrySkillContracts(phase).timeline(id, mode);
            new FoundrySkillContracts(phase).abort(id);
            new FoundrySkillContracts(phase).reload(id, FoundryClock.contact(id, 0) - 1, 0);
        }
        new FoundrySkillContracts(3).reload(5, 77, 46);
        new FoundrySkillContracts(3).reload(6, 48, 25);
        new FoundrySkillContracts(3).reload(7, 90, 48);
        new FoundrySkillContracts(4).reload(8, 78, 54);
        new FoundrySkillContracts(4).reload(9, 55, 0);
        new FoundrySkillContracts(4).reload(9, 80, 38);
        new FoundrySkillContracts(3).reload(6, 60, 55);
        new FoundrySkillContracts(4).reload(10, 101, 98);
        new FoundrySkillContracts(4).reload(11, 109, 82);
        new FoundrySkillContracts(4).reload(11, 130, 119);
        new FoundrySkillContracts(2).reload(1, 59, 39);
        new FoundrySkillContracts(2).reload(2, 52, 48);
        new FoundrySkillContracts(2).reflected(false);
        new FoundrySkillContracts(2).reflected(true);
        new FoundrySkillContracts(1).footwork();
        new FoundrySkillContracts(1).chargeRange();
        new FoundrySkillContracts(1).blockedCharge();
        new FoundrySkillContracts(1).clippedCharge("pit");
        new FoundrySkillContracts(1).clippedCharge("missingNeighbor");
        new FoundrySkillContracts(4).shoulderGroup();
        new FoundrySkillContracts(1).chargeShift();
        for (double side : new double[] { 0, -5.99, 5.99, 6.01 }) new FoundrySkillContracts(1).shoulder(side);
        new FoundrySkillContracts(4).hammer(false);
        new FoundrySkillContracts(1).hammer(true);
        new FoundrySkillContracts(1).hammerWave();
        new FoundrySkillContracts(2).leaveEmbers();
        for (int id : new int[] { 1, 11 }) new FoundrySkillContracts(4).missingStrike(id);
        new FoundrySkillContracts(4).sunder();
        new FoundrySkillContracts(4).sunderBoundary();
        new FoundrySkillContracts(2).brace();
        new FoundrySkillContracts(2).chargeInArmor(false);
        new FoundrySkillContracts(2).chargeInArmor(true);
        for (double gap : new double[] { 1.76, 4, 5.4, 7, 9.5, 12.6, 14, 15, 16, 17, 18 })
            new FoundrySkillContracts(2).afterArmoredCharge(gap);
        new FoundrySkillContracts(3).sealedFurnace();
        new FoundrySkillContracts(2).pincer(false);
        new FoundrySkillContracts(2).pincer(true);
        new FoundrySkillContracts(3).pour();
        new FoundrySkillContracts(3).vent(true);
        new FoundrySkillContracts(3).vent(false);
        new FoundrySkillContracts(3).threeWaves();
        new FoundrySkillContracts(4).lash();
        new FoundrySkillContracts(4).rimLanding();
        new FoundrySkillContracts(3).sweep(5);
        new FoundrySkillContracts(4).sweep(8);
        new FoundrySkillContracts(4).jam("wall");
        new FoundrySkillContracts(4).jam("missingNeighbor");
        for (String barrier : new String[] { "", "wall", "pit", "rim", "missingNeighbor" })
            new FoundrySkillContracts(4).tow(barrier);
        new FoundrySkillContracts(4).collapse();
        new FoundrySkillContracts(4).noElbow();
        new FoundrySkillContracts(4).newRound();
        System.out.println("FOUNDRY PASS 11 tools, paired contacts, heat, terrain stops, reload and round isolation");
    }

    private void prepare(int id) {
        combat.begin(id, player);
        check(boss.getSkillId() == id && boss.getAnnouncedSkill() == id, "matched watch " + id);
    }

    private void rotation() {
        for (int phase = 1; phase <= 4; phase++) {
            if (phase > 1) boss.setHealth(0);
            check(boss.getCombatPhase() == phase && boss.isEntityAlive(), "live transition " + phase);
            int[] completed = new int[12];
            int missing = 0, turns = 0;
            for (int id = 1; id <= 11; id++) if (FoundryCombat.unlocked(phase, id)) missing++;
            for (int tick = 0; tick < 10000; tick++) {
                int before = boss.getSkillId(), age = boss.getSkillTicks();
                if (before == 0) {
                    // Hold each range for several moves so a short-range tool is not skipped on every lap.
                    double range = turns / 8 % 2 == 0 ? 8 : 12;
                    player.setPosition(boss.posX + (boss.posX > 0 ? -range : range), 40, boss.posZ);
                }
                boss.onLivingUpdate();
                int id = boss.getSkillId();
                if (id == before) continue;
                if (id != 0) check(
                    boss.getPhaseLockTicks() == 0 && FoundryCombat.unlocked(phase, id),
                    "illegal tool " + id + " in phase " + phase);
                else {
                    check(age + 1 == FoundryClock.recovery(before), "unfinished move " + before);
                    if (++completed[before] == 2) missing--;
                    if (missing == 0 && !combat.hot()) break;
                    turns++;
                }
            }
            check(!combat.hot() && boss.getSkillId() == 0, "rotation did not settle in phase " + phase);
            for (int id = 1; id <= 11; id++) if (FoundryCombat.unlocked(phase, id))
                check(completed[id] >= 2, "tool " + id + " did not recur in phase " + phase);
        }
    }

    private void opener() {
        int phase = boss.getCombatPhase();
        combat.cooldown = 0;
        combat.tick(player);
        check(boss.getSkillId() == new int[] { 0, 1, 2, 5, 8 }[phase], "opening tool " + phase);
        String slots = new String[] { "", "ab", "abcd", "abcdefg", "abefghijk" }[phase];
        for (int i = 0; i <= 12; i++) {
            boolean available = slots.indexOf('a' + i - 1) >= 0;
            check(FoundryCombat.unlocked(phase, i) == available, "phase " + phase + " slot " + i);
        }
    }

    private void timeline(int slot, int mode) throws Exception {
        int[] first = { 0, 40, 40, 32, 42, 46, 32, 42, 46, 72, 62, 108 };
        int[] last = { 0, 58, 70, 1031, 63, 102, 68, 115, 100, 118, 84, 130 };
        int[] end = { 0, 87, 126, 116, 114, 151, 123, 154, 155, 148, 143, 193 };
        int[] totals = { 0, 51, 48, 0, 46, 58, 55, 72, 54, 38, 106, 119 };
        check(
            first[slot] == FoundryClock.contact(slot, 0) && last[slot] == FoundryClock.through(slot)
                && end[slot] == FoundryClock.end(slot)
                && FoundryClock.contact(slot, slot == 6 || slot == 7 ? 3 : slot == 1 || slot >= 9 ? 2 : 1) < 0,
            "contact window " + slot);
        prepare(slot);
        if (slot == 4) player.setPosition(7.8, 40, 0);
        if (mode == 1) player.setPosition(54, 40, 48);
        if (mode == 2) player.capabilities.isCreativeMode = true;
        int recover = slot == 3 ? 32 : end[slot];
        for (int t = 1; t <= recover; t++) {
            advance(1);
            if (t < first[slot]) check(damage() == 0, "no early impact " + slot);
            check(boss.getSkillId() == (t < recover ? slot : 0), "recovery " + slot + "/" + t);
            if (slot == 3) check(combat.brace() == (t == 32), "armour " + t);
            if (slot == 6) check(boss.isExposed() == (t >= 32 && t <= 86), "exposure " + t);
        }
        for (int age = 0; age < (slot == 3 ? 1000 : 60); age++) combat.tickTimers();
        check(damage() == (mode == 0 ? totals[slot] : 0), "total " + slot + "/" + mode + " got " + damage());
        int[] explosions = { 0, 0, 0, 0, 0, 0, 48, 0, 0, 0, 26, 32 };
        int[] fire = { 0, 12, 0, 0, 0, 12, 7, 12, 0, 0, 16, 5 };
        check((float) get(player, "explosionDamage") == (mode == 0 ? explosions[slot] : 0), "blast " + slot);
        check((float) get(player, "fireDamage") == (mode == 0 ? fire[slot] : 0), "fire including embers " + slot);
        check((float) get(player, "magicDamage") == (mode == 0 && slot == 5 ? 14 : 0), "molten sweep " + slot);
        check(!boss.isExposed() && !combat.brace(), "no stale state " + slot);
    }

    private void abort(int id) throws Exception {
        prepare(id);
        advance(1);
        if (boss.getCombatPhase() == 4) boss.setDead();
        else boss.setHealth(0);
        check(boss.getSkillId() == 0 && (boss.isDead || boss.getPhaseLockTicks() == 60), "interrupt " + id);
        check(combat.footprints().length == 0 && !boss.isExposed() && get(combat, "embers") == null, "clean " + id);
    }

    private void reflected(boolean transition) throws Exception {
        set(player, transition ? "reflectToPhase" : "reflect", true);
        prepare(2);
        advance(50);
        check(transition ? boss.getPhaseLockTicks() == 60 : boss.isDead, "reflected shoulder");
        check(boss.getSkillId() == 0 && !boss.isExposed() && combat.footprints().length == 0, "no delayed impact");
    }

    private float damage() throws Exception {
        return (float) get(player, "damage");
    }

    private EntityPlayer partner() throws Exception {
        EntityPlayer other = allocate(player.getClass());
        invoke(other, "init", new Class<?>[] { EchoSquadArena.class }, world);
        // Unsafe allocation skips the vanilla entity-id counter. Entity.equals uses this id, not the UUID.
        other.setEntityId(-world.playerEntities.size());
        set(Entity.class, other, "entityUniqueID", UUID.randomUUID());
        return other;
    }

    private void advance(int steps) {
        for (int i = 0; i < steps; i++) {
            combat.tickTimers();
            combat.tick(player);
        }
    }

    private void footwork() throws Exception {
        player.setPosition(18, 40, 1);
        combat.tick(player);
        check(boss.posX > 0, "foundry steps between attacks");
        set(world, "loaded", false);
        check(!boss.arenaStep(.12, 0, 22), "no unloaded step");
        set(world, "loaded", true);
        check(!boss.arenaStep(25, 0, 22), "leash");
    }

    private void perimeter(boolean airborne) throws Exception {
        combat.cooldown = 0;
        boss.setPosition(22, 40, 0);
        boss.setBattlefield(0, 40, 0, false);
        player.setPosition(32, airborne ? 45 : 40, 0);
        for (int i = 0; i < 400; i++) {
            combat.tickTimers();
            combat.tick(player);
            if (boss.isExposed()) check(boss.getSkillId() == 6, "only intentional venting at the edge");
        }
        check(damage() > 0, "a stationary target cannot out-range the entire phase");
    }

    private void chargeRange() throws Exception {
        combat.cooldown = 0;
        player.setPosition(17, 40, 0);
        combat.tick(player);
        check(boss.getSkillId() == 2, "charge instead of a short opening stomp");
        combat.cancel();
        boss.setPosition(22, 40, 0);
        player.setPosition(31, 40, 0);
        check(
            !(boolean) invoke(combat, "canCharge", new Class<?>[] { EntityPlayer.class, double.class }, player, 9D),
            "charge cannot advance through the edge of the arena");
        player.setPosition(39, 40, 0);
        prepare(1);
        CombatGeometry[] area = combat.footprints();
        check(area.length == 1 && area[0].contains(39, 40, 0) && !area[0].contains(39.01, 40, 0), "outer hammer rim");
        player.setPosition(39, 40, 12);
        for (int i = 0; i < 84; i++) combat.tick(player);
        check(damage() == 0 && !boss.isExposed(), "sidestep the marked blast without a free opening");
    }

    private void shoulder(double side) throws Exception {
        boss.rotationYaw = 90;
        prepare(2);
        player.setPosition(10, 40, side);
        advance(1);
        check(Math.abs(boss.rotationYaw - 90) <= 18, "no instant about-face");
        advance(38);
        check(
            boss.rotationYaw == -90 && boss.rotationYawHead == -90 && boss.renderYawOffset == -90,
            "head and body follow the original lane");
        check(boss.posX == 0 && damage() == 0, "shoulders stay planted during windup");
        advance(10);
        check(Math.abs(boss.posX - 5.4) < .001 && damage() == 0, "no hit ahead of the advancing front");
        advance(1);
        boolean hit = Math.abs(side) <= 6;
        float expected = hit ? 48 : 0;
        check(damage() == expected, "first shoulder contact " + side);
        if (hit) {
            check(player.motionX > .7 && player.velocityChanged, "drive follows the locked shoulder");
            if (side != 0) check(player.motionZ * side > 0, "glance deflects out of the lane");
        }
        advance(19);
        check(!boss.isExposed(), "the thirtieth step is still pending");
        advance(1);
        check(Math.abs(boss.posX - 18) < .001 && damage() == expected, "one contact over 30 steps");
        check(boss.foundryExposureTicks() == (hit ? 0 : 55), "only a complete miss opens the core");
        if (!hit) {
            advance(54);
            check(boss.foundryExposureTicks() == 1 && boss.isExposed(), "last vulnerable tick");
            combat.tickTimers();
            check(!boss.isExposed() && boss.foundryExposureTicks() == 0, "no stale open furnace");
        }
    }

    private void blockedCharge() throws Exception {
        boss.setPosition(-12, 40, 0);
        player.setPosition(4, 40, 0);
        prepare(2);
        set(world, "wall", true);
        advance(52);
        double stop = boss.posX;
        check(stop > -12 && boss.boundingBox.maxX <= 0 && boss.getSkillTicks() == 70, "brake at column");
        set(world, "wall", false);
        advance(20);
        check(boss.posX == stop && damage() == 0 && !boss.isExposed(), "blocked shoulder cannot restart or vent");
    }

    private void clippedCharge(String hazard) throws Exception {
        // Advance towards the edge of a bridge (x >= 3) or into the absent chunk (x < 0).
        boolean bridge = hazard.equals("pit");
        int sign = bridge ? 1 : -1;
        boss.setBattlefield(0, 40, 0, false);
        boss.setPosition(-11 * sign, 40, 0);
        player.setPosition(5 * sign, 40, 0);
        set(world, hazard, true);
        prepare(2);
        CombatGeometry lane = combat.footprints()[0];
        int steps = bridge ? 14 : 7; // 10.4-wide chassis supported, 13.5-wide shoulder span loaded.
        double stop = sign * (-11 + steps * .6);
        check(Math.abs(lane.tx - stop - 4.5 * sign) < 1E-6, "tell clipped at " + hazard);
        set(world, hazard, false); // A restored bridge or loaded chunk may not extend a published warning.
        advance(40 + steps);
        check(Math.abs(boss.posX - stop) < 1E-6 && boss.getSkillTicks() == 40 + steps, "last safe stride " + hazard);
        advance(1);
        check(boss.getSkillTicks() == 70 && combat.footprints().length == 0, "withdraw lane " + hazard);
        advance(55);
        check(Math.abs(boss.posX - stop) < 1E-6 && damage() == 0 && !boss.isExposed(), "no overshoot " + hazard);
    }

    private void shoulderGroup() throws Exception {
        EntityPlayer last = partner();
        prepare(2);
        player.setPosition(3, 40, -3.5);
        last.setPosition(22.49, 40, 3.5);
        advance(40);
        check(damage() == 48 && (float) get(last, "damage") == 0, "stationary shoulder at tick 40");
        player.setPosition(10, 40, 9);
        advance(15);
        player.setPosition(22.49, 40, -3.5);
        advance(14);
        check(damage() == 48 && (float) get(last, "damage") == 0, "no contact beyond the last stride");
        advance(1);
        check(damage() == 48 && (float) get(last, "damage") == 48 && !boss.isExposed(), "one hit per player");
    }

    private void chargeShift() throws Exception {
        prepare(2);
        set(player, "reflectToPhase", true);
        advance(50);
        check(boss.getPhaseLockTicks() == 60 && boss.getSkillId() == 0, "reflected shoulder cancels the cast");
        check(get(combat, "groupContacts") == null && !boss.isExposed(), "no contacts after transition");
    }

    private void hammer(boolean interrupt) throws Exception {
        EntityPlayer other = partner();
        prepare(1);
        CombatGeometry g = combat.footprints()[0];
        check(g.x == 9 && g.z == 0 && g.radius == 8 && FoundryClock.end(1) == 87, "hammer face");
        other.setPosition(9, 40, 8.01);
        advance(39);
        check(damage() == 0, "hammer has no leading hit");
        advance(1);
        check(damage() == 39 && (float) get(other, "damage") == 0, "direct physical amount and outside edge");
        other.setPosition(9, 40, 0);
        if (interrupt) boss.setHealth(0);
        for (int age = 1; age <= 60; age++) {
            combat.tickTimers();
            if (!interrupt && boss.getSkillId() != 0) combat.tick(player);
            check(damage() == 39 + (interrupt ? 0 : 4 * (age / 20)), "three ember ticks only " + age);
        }
        check((float) get(other, "damage") == 0 && get(combat, "embers") == null, "cold withdrawal");
    }

    private void hammerWave() throws Exception {
        EntityPlayer outside = partner(), bore = partner(), edge = partner();
        prepare(1);
        player.setPosition(9, 40, 8);
        edge.setPosition(9, 40, 14);
        outside.setPosition(9, 40, -14.01);
        bore.setPosition(9, 40, -5.49);
        advance(57);
        CombatGeometry zone = combat.footprints()[0];
        check(zone.inner == 5.5 && zone.radius == 14 && zone.x == 9 && zone.z == 0, "locked quake band");
        check(damage() == 39 && (float) get(edge, "damage") == 0, "wave has its own warning");
        player.setPosition(9, 40, 5.5);
        advance(1);
        check(damage() == 62 && (float) get(edge, "damage") == 23, "both annular edges");
        check((float) get(edge, "explosionDamage") == 20 && (float) get(edge, "fireDamage") == 3, "hot wave");
        for (int i = 0; i < 61; i++) combat.tickTimers();
        check(damage() == 74 && (float) get(edge, "damage") == 23, "wave does not reapply embers");
        check((float) get(outside, "damage") == 0 && (float) get(bore, "damage") == 51, "safe bore and exterior");
    }

    private void leaveEmbers() throws Exception {
        EntityPlayer other = partner();
        boss.setBattlefield(0, 40, 0, false);
        other.setPosition(9, 40, 0);
        prepare(1);
        advance(58);
        player.setPosition(32.01, 40, 0);
        advance(1);
        player.setPosition(9, 40, 0);
        advance(1);
        check(damage() == 39 && (float) get(other, "damage") == 43, "leaving extinguishes only that player's burn");
        check(
            world.playerEntities.remove(other) && world.playerEntities.get(0) == player,
            "only the partner disconnects");
        advance(1);
        world.playerEntities.add(other);
        advance(25);
        check(get(combat, "embers") == null && (float) get(other, "damage") == 43, "no burn on reconnect");
    }

    private void missingStrike(int id) throws Exception {
        boss.setBattlefield(0, 40, 0, false);
        boss.setPosition(-18, 40, 0);
        // Hammer ends in the unloaded chunk. Both ends of the girder are loaded but the middle is absent.
        player.setPosition(id == 1 ? -9 : 8, 40, 0);
        prepare(id);
        advance(FoundryClock.contact(id, 0) - 1);
        set(world, "missingNeighbor", true);
        advance(1);
        set(world, "missingNeighbor", false);
        advance(20);
        check(damage() == 0 && get(combat, "embers") == null, "no late hit across an unloaded chunk " + id);
    }

    private void sunderBoundary() throws Exception {
        EntityPlayer outside = partner();
        boss.setBattlefield(0, 40, 0, false);
        boss.setPosition(6, 40, 0);
        player.setPosition(32, 45, 0);
        outside.setPosition(32.01, 40, 0);
        prepare(11);
        advance(108);
        check(damage() == 82 && (float) get(outside, "damage") == 0, "girder clipped to arena at 32 and +5");
    }

    private void sunder() throws Exception {
        EntityPlayer other = partner();
        prepare(11);
        CombatGeometry g = combat.footprints()[0];
        check(g.x == -3 && g.tx == 35 && g.radius == 9 && FoundryClock.end(11) == 193, "18 by 38");
        player.setPosition(31, 40, 9);
        other.setPosition(12, 40, -9.01);
        advance(107);
        check(damage() == 0, "no blow while lifting");
        advance(1);
        check(damage() == 82 && (float) get(other, "damage") == 0, "girder contact");
        other.setPosition(12, 40, -12);
        EntityPlayer safe = partner();
        safe.setPosition(12, 40, -12.01);
        advance(21);
        check(damage() == 82 && (float) get(other, "damage") == 0, "second fracture warning");
        check(combat.footprints()[0].radius == 12, "wider second fracture");
        advance(1);
        check(damage() == 119 && (float) get(other, "damage") == 37 && (float) get(safe, "damage") == 0, "fault");
        advance(63);
        check(
            boss.getSkillId() == 0 && damage() == 119 && (float) get(other, "damage") == 37,
            "no embers after the fault");
    }

    private void reload(int id, int tick, float taken) throws Exception {
        String label = boss.getKind() + "/" + id + " saved at " + tick;
        EntityPlayer pending = id == 2 ? partner() : null;
        if (pending != null) {
            // One player at the first contact, one waiting for the end of the charge.
            player.setPosition(10, 40, 0);
            pending.setPosition(20, 40, 0);
        }
        prepare(id);
        advance(tick);
        check(damage() == taken && (pending == null || (float) get(pending, "damage") == 0), label);
        NBTTagCompound n = new NBTTagCompound();
        boss.writeEntityToNBT(n);
        EntityOldEcho restored = new EntityOldEcho(world);
        restored.readEntityFromNBT(n);
        restored.setPosition(boss.posX, boss.posY, boss.posZ);
        world.loadedEntityList.remove(boss);
        world.spawnEntityInWorld(restored);
        check(restored.getSkillId() == 0 && !restored.isExposed(), "reload drops active cast " + label);
        check(restored.getAnnouncedSkill() == id, "last announcement preserved " + label);
        FoundryCombat next = (FoundryCombat) get(restored, "industrialCombat");
        check((int) get(next, "lastSkill") == id && next.footprints().length == 0, "rotation restored " + label);
        check(
            get(next, "groupContacts") == null && get(next, "embers") == null
                && next.hot() == (id == 5 && tick >= 46 || id == 7 && tick >= 42),
            "no pending effects " + label);
        int until = id == 1 ? 101 : id == 2 ? 73 : tick + 34;
        for (int t = tick + 1; t <= until; t++) {
            next.tickTimers();
            // Embers can outlive the hammer. Keep their clock running without starting a new attack.
            if (t < FoundryClock.end(id)) next.tick(player);
            check(
                restored.getSkillId() == 0 && damage() == taken
                    && (pending == null || (float) get(pending, "damage") == 0),
                "no unannounced strike on reload " + label + " at " + t);
        }
        check(world.loadedEntityList.size() == 1, "no delayed projectile " + label);
    }

    private void brace() throws Exception {
        prepare(3);
        player.setPosition(0, 40, 7);
        DamageSource side = DamageSource.causePlayerDamage(player)
            .setDamageBypassesArmor();
        advance(31);
        float open = loss(side);
        advance(1);
        check(open > 0 && Math.abs(loss(side) - .65F * open) < .1F, "both sides share the closed plates");
        player.setPosition(0, 40, -7);
        for (int i = 1; i <= 999; i++) {
            combat.tickTimers();
            check(boss.foundryArmored() && boss.foundryArmorTicks() == 1000 - i, "independent timer " + i);
        }
        check(Math.abs(loss(side) - .65F * open) < .1F, "last closed frame");
        combat.tickTimers();
        check(loss(side) == open && damage() == 0, "armour opens without a shockwave");
        check(!boss.foundryArmored(), "expiry is visible");
        for (int i = 0; i < 200; i++) {
            combat.begin(3, player);
            check(boss.getSkillId() == 0, "cannot refresh during cooldown");
            combat.tickTimers();
        }
        prepare(3);
    }

    private void chargeInArmor(boolean dodge) throws Exception {
        prepare(3);
        advance(32);
        prepare(2);
        if (dodge) player.setPosition(10, 40, 7);
        advance(69);
        check(boss.foundryArmored() && !boss.isExposed(), "armour follows the charge");
        advance(1);
        check(boss.foundryArmored() != dodge && boss.isExposed() == dodge, "clean miss breaks the seal");
        check(damage() == (dodge ? 0 : 48), "shoulder keeps one contact");
        boss.setHealth(0);
        check(!boss.foundryArmored() && !combat.brace() && !boss.isExposed(), "no armour across a phase");
    }

    private void afterArmoredCharge(double gap) {
        prepare(3);
        advance(33);
        check(boss.getSkillId() == 2, "initial charge under armour");
        advance(FoundryClock.recovery(2));
        check(combat.brace() && boss.getSkillId() == 0, "armour survives shoulder contact");
        player.setPosition(boss.posX - gap, 40, boss.posZ);
        for (int tick = 0; tick < 31 && boss.getSkillId() == 0; tick++) advance(1);
        int next = boss.getSkillId();
        check(combat.brace() && (gap > 17 ? next == 2 : next == 1 || next == 4), "follow-up at " + gap);
    }

    private void sealedFurnace() throws Exception {
        prepare(3);
        advance(32);
        for (int id : new int[] { 3, 5, 6, 7 }) {
            combat.begin(id, player);
            check(boss.getSkillId() == 0 && combat.brace(), "cannot open a sealed furnace " + id);
        }
        advance(1);
        // The wider dies now reach the player at ten blocks, ahead of the hammer on the phase-three route.
        check(boss.getSkillId() == 4 && boss.getSkillTicks() == 0 && combat.brace(), "immediate armoured pincer");
        NBTTagCompound tag = new NBTTagCompound();
        combat.write(tag);
        combat.read(tag);
        check(boss.foundryArmorTicks() == 999 && boss.getSkillId() == 0, "reload resumes only the timer");
        prepare(1);
        player.setPosition(9, 40, 0);
        advance(40);
        check(combat.brace() && damage() == 39, "hammer lands under sealed plates");
        combat.nextRound();
        check(!boss.foundryArmored(), "no armour in a fresh round");
    }

    private float loss(DamageSource hit) {
        float before = boss.getHealth();
        boss.hurtResistantTime = 0;
        check(boss.attackEntityFrom(hit, 100), "real contact");
        return before - boss.getHealth();
    }

    private void pincer(boolean reflected) throws Exception {
        EntityPlayer other = partner(), seam = partner();
        prepare(4);
        player.setPosition(7.8, 40, 9.4);
        other.setPosition(7.8, 40, -9.4);
        seam.setPosition(7.8, 40, 0);
        set(player, "reflectToPhase", reflected);
        advance(42);
        check(damage() == 46 && (float) get(other, "damage") == (reflected ? 0 : 46), "simultaneous dies");
        if (reflected) {
            check(boss.getPhaseLockTicks() == 60 && combat.footprints().length == 0, "no second die after shift");
            return;
        }
        check(player.motionZ < -1 && other.motionZ > 1, "opposing pressure");
        player.setPosition(7.8, 40, 0);
        advance(20);
        check((float) get(seam, "damage") == 0, "the seam is still open");
        advance(1);
        check((float) get(seam, "damage") == 46 && damage() == 46, "only one shared contact at the seam");
        EntityPlayer late = partner();
        late.setPosition(7.8, 40, 0);
        advance(50);
        check((float) get(late, "damage") == 0, "withdrawal is harmless");
    }

    private void pour() throws Exception {
        EntityPlayer last = partner();
        last.setPosition(13, 40, 6.01);
        prepare(7);
        advance(42);
        check(damage() == 20 && combat.hot(), "first step in molten slag burns immediately");
        EntityPlayer late = partner();
        for (int age = 1; age <= 73; age++) {
            player.setPosition(13, 40, age % 2 == 0 ? 0 : 7);
            late.setPosition(13, 40, age == 18 || age == 46 || age == 73 || age == 1 ? 6 : 7);
            if (age == 73) last.setPosition(30, 40, 6);
            advance(1);
            check(
                damage() == 20 * (1 + age / 28) + 4 * (age / 20) && (float) get(last, "damage") == (age == 73 ? 20 : 0),
                "one contact per hot window " + age);
        }
        EntityPlayer cold = partner();
        cold.setPosition(13, 40, 0);
        for (int age = 1; age <= 60; age++) {
            combat.tickTimers();
            if (boss.getSkillId() != 0) combat.tick(player);
            check((float) get(last, "damage") == 20 + 4 * (age / 20), "last entrant's clock " + age);
            check((float) get(late, "damage") == 52, "cold intervals and no rekindle after expiry");
        }
        check((float) get(cold, "damage") == 0 && damage() == 72, "hardened slag is safe");
        combat.begin(5, player);
        combat.begin(7, player);
        check(boss.getSkillId() == 0, "no second pour until venting");
        combat.tick(player);
        check(boss.getSkillId() == 6, "hot furnace chooses vent");
    }

    private void vent(boolean consume) {
        prepare(5);
        advance(46);
        check(combat.hot(), "first live jet heats the furnace");
        combat.cancel();
        prepare(6);
        advance(31);
        check(combat.hot() && !boss.isExposed(), "sealed until tick 32");
        advance(1);
        check(!combat.hot() && boss.foundryExposureTicks() == 55, "doors release heat");
        if (consume) {
            player.setPosition(6, 40, 0);
            DamageSource source = DamageSource.causePlayerDamage(player)
                .setDamageBypassesArmor();
            float first = loss(source), second = loss(source);
            check(Math.abs(first - second - boss.getMaxHealth() * .025) < .2, "one core counter");
            check(!boss.isExposed(), "counter closes the core");
        }
        advance(54);
        check(boss.isExposed() != consume, "last open tick");
        advance(1);
        check(!boss.isExposed(), "normal release at tick 87");
    }

    private void sweep(int slot) throws Exception {
        EntityPlayer safe = partner(), wake = partner(), rim = partner();
        prepare(slot);
        int start = FoundryClock.contact(slot, 0), last = FoundryClock.through(slot);
        int distance = FoundryClock.inner(slot), outer = FoundryClock.outer(slot);
        safe.setPosition(distance - .01, 40, 0);
        wake.setPosition(outer + .01, 40, 0);
        rim.setPosition(outer, 40, 0);
        advance((start + last) / 2);
        check(damage() == (slot == 5 ? 46 : 54) && (float) get(rim, "damage") == damage(), "outer edge " + slot);
        check((float) get(safe, "damage") == 0 && (float) get(wake, "damage") == 0, "both safe radii " + slot);
        advance(6);
        wake.setPosition(13, 40, 0);
        advance(last - (start + last) / 2 - 6);
        check((float) get(wake, "damage") == 0, "a cold wake cannot catch up " + slot);
        safe.setPosition(12, 40, 0);
        advance(FoundryClock.end(slot) - last);
        check((float) get(safe, "damage") == 0, "retraction is safe " + slot);
    }

    private void jam(String hazard) throws Exception {
        double x = hazard.equals("wall") ? -4 : 4;
        boss.setPosition(x, 40, 0);
        player.setPosition(x + 13, 40, 0);
        prepare(8);
        set(world, hazard, true);
        set(world, "forbidMissingReads", true);
        advance(56);
        int stop = boss.foundryFlags() >>> 1;
        check(stop >= 46 && stop <= 56 && combat.footprints().length == 0, "stopped arm " + hazard);
        set(world, hazard, false);
        advance(55);
        check(boss.foundryFlags() >>> 1 == stop && damage() == 0, "no hit past former obstacle " + hazard);
        advance(44);
        check(boss.foundryFlags() == 0, "arm released " + hazard);
    }

    private void tow(String barrier) throws Exception {
        double start = switch (barrier) {
            case "wall" -> -8;
            case "pit" -> -6;
            case "rim" -> 19;
            case "missingNeighbor" -> 9;
            default -> 0;
        };
        double sign = barrier.equals("missingNeighbor") ? -1 : 1;
        boss.setBattlefield(0, 40, 0, false);
        boss.setPosition(start, 40, 0);
        player.setPosition(start + 10 * sign, 40, 0);
        prepare(9);
        CombatGeometry landing = combat.footprints()[0];
        boolean obstacle = !barrier.isEmpty() && !barrier.equals("rim");
        if (obstacle) set(world, barrier, true);
        advance(36);
        check(boss.posX == start && boss.posZ == 0, "hook before pull " + barrier);
        advance(36);
        double dx = boss.posX - start, dz = boss.posZ;
        if (obstacle) {
            check(FoundryClock.stopped(boss.foundryFlags()) > 36 && Math.hypot(dx, dz) < 10, "stopped pull " + barrier);
            check(combat.footprints().length == 0, "withdraw missed landing");
            set(world, barrier, false);
        } else {
            check(Math.abs(boss.posX - landing.x) < .001 && dz == 0, "published landing " + barrier);
            check(barrier.isEmpty() ? Math.abs(dx - 10) < .001 : dx > 5 && dx < 6, "lock or rim clip " + barrier);
            check(damage() == 38 && player.motionX > 1 && player.motionY > 0, "eject from chassis " + barrier);
        }
        advance(FoundryClock.end(9) - 72);
        check(boss.posX - start == dx && boss.posZ == dz, "fixed landing " + barrier);
        check(damage() == (obstacle ? 0 : barrier.isEmpty() ? 38 : 86), "no phantom follow-up " + barrier);
    }

    private void rimLanding() throws Exception {
        boss.setBattlefield(0, 40, 0, false);
        player.setPosition(32, 40, 0);
        prepare(9);
        CombatGeometry landing = combat.footprints()[0];
        check(landing.contains(32, 40, 0), "catch an unmoving player on the rim");
        advance(72);
        check(Math.abs(boss.posX - landing.x) < .001 && damage() == 38, "impact stays on its published mark");
        check(Math.hypot(boss.posX + 6.75, 6.75) <= boss.battlefieldRadius(), "shoulders stay within the arena");
    }

    private void lash() throws Exception {
        EntityPlayer rim = partner(), far = partner(), safe = partner(), rear = partner();
        player.setPosition(0, 40, 14);
        prepare(9);
        check(Math.abs(FoundryClock.towLength(boss.foundryFlags()) - 14) < .01, "locked travel");
        player.setPosition(0, 40, 20);
        rim.setPosition(0, 40, 34);
        far.setPosition(0, 40, 34.01);
        safe.setPosition(0, 40, 4.99);
        rear.setPosition(0, 40, 5);
        advance(71);
        check(damage() == 0, "no contact while reeling in");
        advance(1);
        check(damage() == 38 && Math.abs(boss.posZ - 14) < 1E-6, "land at lock even after target moves");
        advance(28);
        check(damage() == 38 && (float) get(rim, "damage") == 0, "whip not yet across centre");
        advance(1);
        check(damage() == 86 && (float) get(rim, "damage") == 48, "one hit from each independent contact");
        advance(47);
        check(damage() == 86 && (float) get(rim, "damage") == 48, "whip does not tick or repeat on return");
        check((float) get(rear, "damage") == 38, "rear landing rim, outside the sweep");
        check((float) get(safe, "damage") == 0 && (float) get(far, "damage") == 0, "rear seam and far rim");
    }

    private void threeWaves() throws Exception {
        EntityPlayer close = partner(), outer = partner();
        player.setPosition(12, 40, 0);
        close.setPosition(6.99, 40, 0);
        outer.setPosition(30.01, 40, 0);
        prepare(6);
        advance(31);
        check(damage() == 0 && !boss.isExposed(), "full vent warning");
        advance(1);
        check(damage() == 25 && (float) get(close, "damage") == 25, "first pressure disk");
        player.setPosition(0, 40, 21);
        advance(17);
        check(damage() == 25, "no damage between beats");
        advance(1);
        check(damage() == 55 && (float) get(close, "damage") == 25, "hollow second wave");
        player.setPosition(-30, 40, 0);
        advance(18);
        check(damage() == 90 && (float) get(outer, "damage") == 0, "outer edge in all directions");
        check((float) get(player, "explosionDamage") == 78 && (float) get(player, "fireDamage") == 12, "three vents");
        check((float) get(close, "damage") == 25 && boss.isExposed(), "inner counter window remains");
    }

    private void collapse() throws Exception {
        EntityPlayer rim = partner(), after = partner();
        prepare(10);
        rim.setPosition(22, 40, 10);
        after.setPosition(22.001, 40, 0);
        advance(61);
        check(damage() == 0 && (float) get(rim, "damage") == 0, "no tip damage");
        advance(1);
        check(damage() == 64 && (float) get(rim, "damage") == 64, "one breastplate impact");
        after.setPosition(26, 40, 13);
        rim.setPosition(26, 40, 13.01);
        advance(21);
        check(damage() == 68 && (float) get(after, "damage") == 0, "full rebound warning");
        advance(1);
        check(damage() == 98 && (float) get(after, "damage") == 30, "rebound has a wider footprint");
        advance(58);
        check(damage() == 106 && (float) get(after, "damage") == 30 && boss.getSkillId() == 10, "safe recovery");
        check((float) get(rim, "damage") == 76, "step across the new rim");
    }

    private void noElbow() {
        for (int id : new int[] { 3, 4 }) {
            combat.begin(id, player);
            check(boss.getSkillId() == 0 && !combat.brace(), "two-handed action retired " + id);
        }
    }

    private void newRound() throws Exception {
        prepare(7);
        advance(49);
        int serial = (int) get(combat, "serial");
        combat.cancel();
        FoundryCombat next = combat.nextRound();
        check(!next.hot() && next.cooldown == 50 && boss.foundryFlags() == 0, "clean furnace");
        next.begin(5, player);
        check((int) get(next, "serial") == serial + 1 && boss.getSkillId() == 5, "ordered round restart");
        for (int i = 0; i < 60; i++) next.tickTimers();
        check(damage() == 20, "no old fire");
    }
}
