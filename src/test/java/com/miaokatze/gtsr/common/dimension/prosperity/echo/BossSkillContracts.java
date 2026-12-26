// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;

/** Run the actual server timelines against a loaded flat arena. No client clocks or rendering mocks. */
public final class BossSkillContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho boss = new EntityOldEcho(world);
    private final EchoIndustrialCombat combat;
    private final ObserverCombat mirror;

    private BossSkillContracts(EchoKind kind, int phase) throws Exception {
        set(Entity.class, player, "entityUniqueID", UUID.randomUUID());
        String prefix = kind == EchoKind.DO02 ? ObserverCombat.PREFIX : kind == EchoKind.DO01 ? CourtCombat.PREFIX : "";
        boss.initializeEcho(kind, prefix + "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(boss);
        boss.setAttackTarget(player);
        if (boss.isFinalBattle()) boss.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        combat = (EchoIndustrialCombat) get(boss, "industrialCombat");
        mirror = (ObserverCombat) get(boss, "observer");
        for (int i = 1; i < phase; i++) {
            boss.setHealth(0);
            while (boss.getPhaseLockTicks() > 0) boss.tickPhaseTransition();
        }
        check(boss.getCombatPhase() == phase, "setup phase " + phase);
        player.setPosition(10, 40, 0);
    }

    public static void verify() throws Exception {
        for (EchoKind kind : new EchoKind[] { EchoKind.DC02, EchoKind.DC08 }) {
            for (int phase = 1; phase <= 4; phase++) new BossSkillContracts(kind, phase).opener();
            for (int id = 1; id <= (kind == EchoKind.DC02 ? 11 : 10); id++) {
                for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(kind, 4).industrial(id, mode);
                new BossSkillContracts(kind, 3).abort(id);
                if (id >= 8) {
                    new BossSkillContracts(kind, 4).reload(id, 29, 0);
                    new BossSkillContracts(kind, 4).escape(id);
                }
            }
        }
        new BossSkillContracts(EchoKind.DC08, 3).intercept();
        for (int id : new int[] { 1, 5, 8 }) new BossSkillContracts(EchoKind.DC08, 4).interrupt(id);
        new BossSkillContracts(EchoKind.DC08, 4).choir();
        for (int mode = 0; mode < 4; mode++) new BossSkillContracts(EchoKind.DC08, 4).responses(mode);
        for (int id = 3; id <= 4; id++) new BossSkillContracts(EchoKind.DC08, 4).release(id);
        new BossSkillContracts(EchoKind.DC08, 4).split(false);
        new BossSkillContracts(EchoKind.DC08, 1).split(true);
        for (String barrier : new String[] { "wall", "missingNeighbor" })
            new BossSkillContracts(EchoKind.DC08, 3).splitBarrier(barrier);
        new BossSkillContracts(EchoKind.DC08, 2).splitCancellation();
        new BossSkillContracts(EchoKind.DC08, 1).splitOverlap();
        new BossSkillContracts(EchoKind.DC08, 1).splitCover();
        for (int legacy : new int[] { 3, 4 }) new BossSkillContracts(EchoKind.DC08, 4).splitSequence(legacy);
        new BossSkillContracts(EchoKind.DC08, 2).reload(2, 39, 0);
        new BossSkillContracts(EchoKind.DC08, 2).reload(2, 60, 30);
        new BossSkillContracts(EchoKind.DC02, 2).reload(1, 39, 0);
        new BossSkillContracts(EchoKind.DC02, 2).reload(1, 59, 39);
        new BossSkillContracts(EchoKind.DC02, 2).reload(2, 39, 0);
        new BossSkillContracts(EchoKind.DC02, 2).reload(2, 52, 48);
        for (long seed : new long[] { 0, 4709, -17291 }) {
            BossSkillContracts first = new BossSkillContracts(EchoKind.DC08, 4);
            BossSkillContracts replay = new BossSkillContracts(EchoKind.DC08, 4);
            check(
                first.splitTrace(seed)
                    .equals(replay.splitTrace(seed)),
                "H2 replay seed " + seed);
        }
        new BossSkillContracts(EchoKind.DC08, 3).muteOnShift();
        new BossSkillContracts(EchoKind.DC08, 4).hiveIdentity();
        new BossSkillContracts(EchoKind.DC08, 3).catwalk();
        new BossSkillContracts(EchoKind.DC08, 4).sharedPods();
        new BossSkillContracts(EchoKind.DC02, 3).reflectedRail();
        new BossSkillContracts(EchoKind.DC08, 3).broodShift();
        new BossSkillContracts(EchoKind.DC02, 1).footwork();
        for (int phase = 1; phase <= 4; phase++) {
            new BossSkillContracts(EchoKind.DC02, phase).perimeter(false);
            new BossSkillContracts(EchoKind.DC02, phase).perimeter(true);
        }
        new BossSkillContracts(EchoKind.DC02, 1).chargeRange();
        new BossSkillContracts(EchoKind.DC02, 1).blockedCharge();
        new BossSkillContracts(EchoKind.DC02, 1).clippedCharge("pit");
        new BossSkillContracts(EchoKind.DC02, 1).clippedCharge("missingNeighbor");
        new BossSkillContracts(EchoKind.DC02, 4).shoulderGroup();
        new BossSkillContracts(EchoKind.DC02, 1).chargeShift();
        for (double side : new double[] { 0, -3.49, 3.49, 3.51 }) {
            new BossSkillContracts(EchoKind.DC02, 1).shoulder(side);
        }
        new BossSkillContracts(EchoKind.DC02, 4).tooling();
        new BossSkillContracts(EchoKind.DC02, 4).hammer(false);
        new BossSkillContracts(EchoKind.DC02, 1).hammer(true);
        new BossSkillContracts(EchoKind.DC02, 2).leaveEmbers();
        for (int id : new int[] { 1, 11 }) new BossSkillContracts(EchoKind.DC02, 4).missingStrike(id);
        new BossSkillContracts(EchoKind.DC02, 4).sunder();
        new BossSkillContracts(EchoKind.DC02, 4).sunderBoundary();
        for (EchoKind kind : new EchoKind[] { EchoKind.DC02, EchoKind.DC08, EchoKind.DO02 }) {
            new BossSkillContracts(kind, 2).reflected(false);
            new BossSkillContracts(kind, 2).reflected(true);
        }
        new BossSkillContracts(EchoKind.DC08, 2).crossingProjectile();
        for (int id = 1; id <= 8; id++)
            for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(EchoKind.DO02, 4).mirror(id, mode);
        for (double rise : new double[] { 0, 1.25, 4.75, 5 })
            new BossSkillContracts(EchoKind.DO02, 3).inversion(rise, true);
        new BossSkillContracts(EchoKind.DO02, 3).inversion(0, false);
        for (int phase = 1; phase <= 4; phase++) for (int interrupt : new int[] { -1, 0, 1, 47, 48, 59, 60 })
            new BossSkillContracts(EchoKind.DO02, phase).undrawn(phase, interrupt);
        for (int skill : new int[] { 1, 2, 3, 5, 6, 7, 8 }) new BossSkillContracts(EchoKind.DO01, 4).planes(skill);
        new BossSkillContracts(EchoKind.DO01, 4).crease();
        new BossSkillContracts(EchoKind.DO01, 4).judgment();
        new BossSkillContracts(EchoKind.DO01, 4).stasisPriority();
        CourtPairProbe.verify(new BossSkillContracts(EchoKind.DO01, 4).boss);
        new BossSkillContracts(EchoKind.DO02, 4).rewind();
        for (int route = 0; route <= 3; route++) new BossSkillContracts(EchoKind.DO02, 4).forecast(route);
        for (int phase = 1; phase <= 4; phase++) {
            new BossSkillContracts(EchoKind.DO02, phase).interference(false);
            new BossSkillContracts(EchoKind.DO02, phase).interference(true);
        }
        check(ObserverClock.facing(0, 1, 0) && !ObserverClock.facing(0, 1, 180), "gaze north and south");
        check(ObserverClock.facing(1, 0, -90) && !ObserverClock.facing(1, 0, 90), "gaze east and west");
        System.out.println("BOSS TIMELINE PASS 21 industrial and 8 mirror skills, counterplay and interruption");
    }

    private boolean hive() {
        return boss.getKind() == EchoKind.DC08;
    }

    private void opener() throws Exception {
        int phase = boss.getCombatPhase();
        int first = phase == 2 ? 6 : phase == 3 ? 7 : phase == 4 ? (hive() ? 8 : 11) : 1;
        set(combat, "cooldown", 0);
        combat.tick(player);
        check(boss.getSkillId() == first, "opener " + boss.getKind() + "/" + phase);
        check(EchoIndustrialCombat.unlocked(hive(), phase, 6) == (phase >= 2), "tier 2");
        check(EchoIndustrialCombat.unlocked(hive(), phase, 7) == (phase >= 3), "tier 3");
        for (int id = 8; id <= 10; id++)
            check(EchoIndustrialCombat.unlocked(hive(), phase, id) == (phase >= id - 6), "phase gate " + id);
        check(EchoIndustrialCombat.unlocked(hive(), phase, 11) == (!hive() && phase == 4), "terminal girder");
        check(!EchoIndustrialCombat.unlocked(hive(), phase, 12), "undeclared skill");
    }

    private void prepare(int id) throws Exception {
        invoke(combat, "prepare", new Class<?>[] { int.class, EntityPlayer.class }, id, player);
        check(boss.getSkillId() == id && boss.getAnnouncedSkill() == id, "matched watch " + id);
    }

    private float damage() throws Exception {
        return (float) get(player, "damage");
    }

    private void stand(CombatGeometry g) {
        double x = g.x, z = g.z;
        if (g.shape == CombatGeometry.LINE) {
            x = .6 * g.x + .4 * g.tx;
            z = .6 * g.z + .4 * g.tz;
        } else if (g.shape == CombatGeometry.CONE) {
            double d = Math.max(.001, Math.hypot(g.tx - x, g.tz - z));
            x += 8 * (g.tx - x) / d;
            z += 8 * (g.tz - z) / d;
        } else x += (g.inner + g.radius) * .5;
        player.setPosition(x, g.y, z);
        check(g.contains(x, g.y, z), "interior of " + g.shape);
    }

    private void industrial(int id, int mode) throws Exception {
        prepare(id);
        int[] at = (int[]) get(combat, "strikes");
        CombatGeometry[] area = (CombatGeometry[]) get(combat, "warnings");
        if (hive()) {
            int[] beats = (int[]) get(combat, "beats");
            int count = (int) get(combat, "warningCount");
            int[][] expected = { {}, { 40, 56, 72 }, { 40, 72, 72 }, { 40, 60, 76 }, { 40, 56, 76 }, { 40, 56, 76 },
                { 36, 54, 72, 86 }, { 50, 70, 90 }, { 30, 45, 60, 75, 90 }, { 30, 30, 46, 46, 62, 62, 78, 78, 94 },
                { 36, 108 } };
            check(count == expected[id].length, "hive footprint count " + id);
            for (int i = 0; i < count; i++) {
                check(at[i] == expected[id][i], "hive strike " + id + "/" + i);
                check(HiveClock.contact(id, beats[i]) == at[i], "hive contact " + id + "/" + i);
            }
        } else {
            int[] beats = (int[]) get(combat, "beats");
            int count = (int) get(combat, "warningCount");
            int[][] expected = { {}, { 40 }, { 40 }, { 40, 56, 72, 82 }, { 40, 56, 72 }, { 40, 60, 80 },
                { 36, 36, 54, 54, 72, 86 }, { 50, 70, 90, 104 }, { 30, 30, 45, 60, 60, 75, 90 }, { 30, 45, 60, 76, 91 },
                { 36, 50, 66, 82, 98, 112 }, { 108 } };
            check(count == expected[id].length, "foundry footprint count " + id);
            for (int i = 0; i < count; i++) {
                check(at[i] == expected[id][i], "foundry strike " + id + "/" + i);
                check(FoundryClock.contact(id, beats[i]) == at[i], "shared contact " + id + "/" + i);
            }
        }
        int first = id == 11 ? 108 : id == 6 || id == 10 ? 36 : id == 7 ? 50 : id >= 8 ? 30 : 40;
        check(at[0] == first, "first frame " + id);
        if (mode == 0) stand(area[0]);
        if (mode == 1) player.setPosition(54, 40, 48);
        if (mode == 2) player.capabilities.isCreativeMode = true;
        int end = hive() ? HiveClock.end(id) : FoundryClock.end(id);
        for (int t = 1; t <= end; t++) {
            combat.tickTimers();
            combat.tick(player);
            if (t < first) check(damage() == 0, "late strikes only " + id);
            if (t < end && (id != 2 || hive())) check(boss.getSkillId() == id, "hold action " + id);
        }
        check(boss.getSkillId() == 0, "recovery " + id);
        check((damage() > 0) == (mode == 0), "industrial hit " + boss.getKind() + "/" + id + "/" + mode);
        if (mode == 1 && !hive() && id >= 3 && id <= 10) check(boss.isExposed(), "whiff opens " + id);
        if (mode == 1 && hive() && id == 6) check(boss.isExposed(), "wing wheel missed");
    }

    private void abort(int id) throws Exception {
        prepare(id);
        combat.tick(player);
        boss.setHealth(0);
        check(boss.getSkillId() == 0 && boss.getPhaseLockTicks() == 60, "shift interrupts " + id);
        check((int) get(combat, "warningCount") == 0 && !boss.isExposed(), "no leftover strikes");
    }

    private void reflected(boolean transition) throws Exception {
        set(player, transition ? "reflectToPhase" : "reflect", true);
        if (mirror == null) {
            prepare(2);
            stand(((CombatGeometry[]) get(combat, "warnings"))[0]);
        } else {
            set(mirror, "focus", player);
            invoke(mirror, "begin", new Class<?>[] {});
            stand(((CombatGeometry[]) get(mirror, "marks"))[0]);
        }
        for (int i = 0; i < 105 && !boss.isDead && boss.getPhaseLockTicks() == 0; i++) {
            if (mirror == null) combat.tick(player);
            else mirror.tick();
        }
        check(transition ? boss.getPhaseLockTicks() == 60 : boss.isDead, "reflected " + boss.getKind());
        check(boss.getSkillId() == 0 && !boss.isExposed(), "no recovery after reflected hit");
        check(
            (int) (mirror == null ? get(combat, "warningCount") : get(mirror, "count")) == 0,
            "reflected hit clears warnings");
    }

    private void crossingProjectile() throws Exception {
        EchoCombatProjectile.fire(boss, 0, 42, 0, 10, 42, 0, .5, 3, 2, 0, 3);
        EchoCombatProjectile bolt = (EchoCombatProjectile) world.loadedEntityList.get(1);
        boss.setHealth(0);
        bolt.onUpdate();
        check(bolt.isDead && !bolt.hasExploded() && damage() == 0, "projectile cannot cross a phase boundary");
    }

    private void intercept() throws Exception {
        prepare(7);
        CombatGeometry[] areas = (CombatGeometry[]) get(combat, "warnings");
        for (int t = 1; t <= 90; t++) {
            CombatGeometry mark = areas[t <= 50 ? 0 : t <= 70 ? 1 : 2];
            player.setPosition(mark.x, 40, mark.z);
            combat.tick(player);
        }
        check(damage() == 0 && boss.isExposed(), "sealing at least two pods exposes hive");
        check(world.loadedEntityList.size() == 1, "no add from a sealed egg");
    }

    private void interrupt(int id) throws Exception {
        prepare(id);
        DamageSource source = DamageSource.causePlayerDamage(player);
        player.setPosition(20, 40, 0);
        combat.damaged(source, false);
        player.setPosition(7.5, 40, 7.5);
        check(boss.contact(source, false) && !boss.contact(source, true), "melee at a visible corner of the hive");
        combat.damaged(source, true);
        combat.damaged(source, false);
        check(!boss.isExposed(), "first hit only");
        advance(HiveClock.contact(id, 0) - 1);
        combat.damaged(source, false);
        check(boss.isExposed() && boss.getSkillId() == 0, "channel broken");
        check((int) get(combat, "warningCount") == 0, "interrupt cancels the phase-four blast");
        combat.damaged(source, false);
        check(!boss.isExposed(), "single counter");
        advance(28);
        check(children() == 0 && damage() == 0, "broken channel cannot finish later");
    }

    private void perimeter(boolean airborne) throws Exception {
        set(combat, "cooldown", 0);
        boss.setPosition(22, 40, 0);
        boss.setBattlefield(0, 40, 0, false);
        player.setPosition(32, airborne ? 45 : 40, 0);
        for (int i = 0; i < 400; i++) {
            combat.tickTimers();
            combat.tick(player);
            check(
                !boss.isExposed(),
                "no free counter while standing on a distant mark " + boss
                    .getCombatPhase() + "/" + boss.getSkillId() + "/" + i);
        }
        check(damage() > 0, "a stationary target cannot out-range the entire phase");
    }

    private void chargeRange() throws Exception {
        set(combat, "cooldown", 0);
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
        CombatGeometry[] area = (CombatGeometry[]) get(combat, "warnings");
        check((int) get(combat, "warningCount") == 1 && !area[0].contains(39, 40, 0), "no distant aftershock");
        player.setPosition(39, 40, 8);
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
        boolean hit = Math.abs(side) <= 3.5;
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
        CombatGeometry lane = ((CombatGeometry[]) get(combat, "warnings"))[0];
        int steps = bridge ? 14 : 7; // 10.4-wide chassis supported, 13.5-wide shoulder span loaded.
        double stop = sign * (-11 + steps * .6);
        check(Math.abs(lane.tx - stop - 4.5 * sign) < 1E-6, "tell clipped at " + hazard);
        set(world, hazard, false); // A restored bridge or loaded chunk may not extend a published warning.
        advance(40 + steps);
        check(Math.abs(boss.posX - stop) < 1E-6 && boss.getSkillTicks() == 40 + steps, "last safe stride " + hazard);
        advance(1);
        check(boss.getSkillTicks() == 70 && (int) get(combat, "visible") == 0, "withdraw lane " + hazard);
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

    private void tooling() throws Exception {
        prepare(6);
        player.setPosition(10, 40, -10);
        advance(36);
        check(player.motionZ > .5 && player.motionX == 0, "left jaw closes");
        player.setPosition(10, 40, 5);
        advance(18);
        check(player.motionZ < -.3 && player.motionX == 0, "opposite jaw closes");
        combat.cancel();
        player.setPosition(10, 40, 0);
        prepare(7);
        advance(50);
        check(player.motionX > .8, "long shot outward");
        player.setPosition(19, 40, 0);
        advance(40);
        check(player.motionX < -.5, "return stroke travels back to the furnace");
    }

    private void hammer(boolean interrupt) throws Exception {
        EntityPlayer other = partner();
        prepare(1);
        CombatGeometry g = ((CombatGeometry[]) get(combat, "warnings"))[0];
        check(g.x == 9 && g.z == 0 && g.radius == 3.6 && FoundryClock.end(1) == 87, "hammer face");
        other.setPosition(9, 40, 3.61);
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
        CombatGeometry g = ((CombatGeometry[]) get(combat, "warnings"))[0];
        check(g.x == -3 && g.tx == 27 && g.radius == 4.5 && FoundryClock.end(11) == 193, "9 by 30");
        player.setPosition(27, 40, 4.5);
        other.setPosition(12, 40, -4.51);
        advance(107);
        check(damage() == 0, "no blow while lifting");
        advance(1);
        check(damage() == 82 && (float) get(other, "damage") == 0, "girder contact");
        other.setPosition(12, 40, 0);
        advance(85);
        check(boss.getSkillId() == 0 && damage() == 82 && (float) get(other, "damage") == 0, "cold fault");
    }

    private void split(boolean wall) throws Exception {
        EntityPlayer other = partner();
        if (wall) {
            boss.setPosition(-9, 40, 0);
            set(world, "wall", true);
        }
        prepare(2);
        CombatGeometry[] pair = (CombatGeometry[]) get(combat, "warnings");
        double x = wall ? 5 : 14;
        check(pair[0].x == x && pair[0].radius == 4 && HiveClock.end(2) == 116, "mother sac");
        check(pair[1].z == 7 && pair[2].z == -7 && pair[1].radius == 3, "sibling directions");
        player.setPosition(x, 40, 0);
        other.setPosition(x, 40, 7);
        advance(32);
        if (!wall) check((int) get(combat, "visible") == 7, "both landing shadows before the split");
        advance(8);
        check(damage() == (wall ? 0 : 30) && (float) get(other, "damage") == 0, "mother only");
        player.setPosition(x, 40, -7);
        advance(31);
        check(damage() == (wall ? 0 : 30) && (float) get(other, "damage") == 0, "no damage in flight");
        advance(1);
        check(damage() == (wall ? 0 : 50) && (float) get(other, "damage") == (wall ? 0 : 20), "split contact");
        advance(44);
        check(world.loadedEntityList.size() == 1 && get(combat, "spores") == null, "no legacy volley");
    }

    private void splitBarrier(String barrier) throws Exception {
        EntityPlayer other = partner();
        boss.setPosition(3.5, 40, 0);
        player.setPosition(3.5, 40, 10);
        prepare(2);
        player.setPosition(-3.5, 40, 14);
        other.setPosition(10.5, 40, 14);
        advance(40);
        set(world, barrier, true);
        advance(22); // The western sac has now crossed x=0. Its sibling stays entirely east.
        set(world, barrier, false);
        int[] at = (int[]) get(combat, "strikes");
        check(at[1] == -1 && at[2] == 72 && ((int) get(combat, "visible") & 6) == 4, "one child lost " + barrier);
        advance(10);
        check(damage() == 0 && (float) get(other, "damage") == 20, "surviving arc alone hits " + barrier);
    }

    private void splitCancellation() throws Exception {
        boss.setPosition(-12, 40, 0);
        prepare(2);
        player.setPosition(2, 40, 0);
        advance(31);
        check((int) get(combat, "visible") == 1, "no early child marks");
        advance(1);
        check((int) get(combat, "visible") == 7, "child marks revealed before mother lands");
        set(world, "wall", true);
        advance(8);
        check((int) get(combat, "visible") == 0 && damage() == 0, "late obstruction withdraws all three marks");
        set(world, "wall", false);
        player.setPosition(2, 40, 7);
        advance(32);
        check(damage() == 0, "no orphan after the obstruction is cleared");
    }

    private void splitOverlap() throws Exception {
        EntityPlayer other = partner();
        prepare(2);
        player.setPosition(6, 40, 0);
        DamageSource hit = DamageSource.causePlayerDamage(player);
        check(boss.contact(hit, false), "valid hive counter distance");
        combat.damaged(hit, false);
        combat.damaged(hit, false);
        check(boss.getSkillId() == 2 && !boss.isExposed(), "melee interruption applies only to channels");
        CombatGeometry[] zones = (CombatGeometry[]) get(combat, "warnings");
        // Normally seven blocks apart from the parent. Force overlap to isolate per-player deduplication.
        zones[2] = zones[1];
        player.setPosition(14, 40, 0);
        other.setPosition(14, 40, 0);
        advance(40);
        player.setPosition(14, 40, 7);
        other.setPosition(14, 40, 7);
        advance(32);
        check(damage() == 50 && (float) get(other, "damage") == 50, "one mother plus one child per player");
    }

    private void splitCover() throws Exception {
        // The one-block parapet at x=0 intersects the blast ray, never the flight or the hive's eye ray.
        EntityPlayer open = partner();
        boss.setPosition(-14.25, 40, .5);
        player.setPosition(-.25, 40, .5);
        prepare(2);
        set(world, "parapet", true);
        for (int beat = 0; beat < 2; beat++) {
            double z = .5 + 7 * beat;
            player.setPosition(1.75, 41, z);
            open.setPosition(-2.25, 41, z);
            check(boss.canEntityBeSeen(player), "cover below hive eye ray");
            advance(beat == 0 ? 40 : 32);
            check(damage() == 0 && (float) get(open, "damage") == (beat == 0 ? 30 : 50), "blast cover " + beat);
        }
    }

    private void splitSequence(int legacy) throws Exception {
        float expected = 0;
        int bodies = 1;
        for (int id : new int[] { 2, legacy, 2 }) {
            player.setPosition(14, 40, 0);
            prepare(id);
            player.setPosition(22, 40, 14);
            for (int t = 1; t <= HiveClock.end(id); t++) {
                if (id == 2 && t == 40) {
                    player.setPosition(14, 40, 0);
                    expected += 30;
                }
                if (id == 2 && t == 72) {
                    player.setPosition(14, 40, 7);
                    expected += 20;
                }
                advance(1);
                // The flat arena retains dead entries. Tick live bolts across the handover to the next cast.
                for (Object raw : world.loadedEntityList)
                    if (raw instanceof EchoCombatProjectile bolt && !bolt.isDead) bolt.onUpdate();
                check(damage() == expected, "H2 / legacy " + legacy + " / H2 damage at " + id + "/" + t);
            }
            if (id == legacy) bodies += legacy == 3 ? 24 : 16;
            check(world.loadedEntityList.size() == bodies, "only the legacy slot spawns projectiles " + id);
            check(boss.getSkillId() == 0 && get(combat, "groupContacts") == null, "no inherited split group " + id);
        }
    }

    private List<Double> splitTrace(long seed) throws Exception {
        // H2 does not choose random targets. Reproduce varied cast axes and check that dodging cannot steer them.
        world.rand.setSeed(seed);
        double angle = world.rand.nextDouble() * 2 * Math.PI;
        double dx = Math.cos(angle), dz = Math.sin(angle);
        player.setPosition(dx * 10, 40, dz * 10);
        prepare(2);
        player.setPosition(-dx * 10, 40, -dz * 10);
        advance(39);
        List<Double> trace = new ArrayList<>();
        CombatGeometry[] zones = (CombatGeometry[]) get(combat, "warnings");
        for (int i = 0; i < 3; i++) {
            CombatGeometry g = zones[i];
            double side = i == 0 ? 0 : i == 1 ? -7 : 7;
            check(
                Math.abs(g.x - 14 * dx - side * dz) < 1E-6 && Math.abs(g.z - 14 * dz + side * dx) < 1E-6,
                "locked H2 axis " + seed + "/" + i);
            trace.add(g.x);
            trace.add(g.z);
            trace.add(g.tx);
            trace.add(g.tz);
        }
        player.setPosition(14 * dx, 40, 14 * dz);
        advance(1);
        check(damage() == 30, "seeded mother contact " + seed);
        player.setPosition(14 * dx - 7 * dz, 40, 14 * dz + 7 * dx);
        advance(32);
        check(damage() == 50, "seeded child contact " + seed);
        return trace;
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

    private void reload(int id, int tick, float taken) throws Exception {
        String label = boss.getKind() + "/" + id + " saved at " + tick;
        EntityPlayer pending = id == 2 ? partner() : null;
        if (pending != null) {
            // One player at the first contact, one waiting for the split or the end of the charge.
            player.setPosition(hive() ? 14 : 10, 40, 0);
            pending.setPosition(hive() ? 14 : 20, 40, hive() ? 7 : 0);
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
        EchoIndustrialCombat next = (EchoIndustrialCombat) get(restored, "industrialCombat");
        check((int) get(next, "lastSkill") == id && (int) get(next, "warningCount") == 0, "rotation restored " + label);
        check(
            (int) get(next, "visible") == 0 && get(next, "groupContacts") == null
                && get(next, "embers") == null
                && get(next, "spores") == null,
            "no pending effects " + label);
        int until = id == 1 ? 101 : id == 2 ? 73 : id == 11 ? 109 : tick + 34;
        for (int t = tick + 1; t <= until; t++) {
            next.tickTimers();
            // Embers can outlive the hammer. Keep their clock running without starting a new attack.
            if (id != 1 || t < FoundryClock.end(1)) next.tick(player);
            check(
                restored.getSkillId() == 0 && damage() == taken
                    && (pending == null || (float) get(pending, "damage") == 0),
                "no unannounced strike on reload " + label + " at " + t);
        }
        check(world.loadedEntityList.size() == 1, "no delayed projectile " + label);
    }

    private void advance(int steps) {
        for (int i = 0; i < steps; i++) {
            combat.tickTimers();
            combat.tick(player);
        }
    }

    // Walk every tick between these waypoints. These paths start at the original aim point, stay inside
    // the arena and require at most ordinary sprint speed, including the last-phase follow-up.
    private void escape(int id) throws Exception {
        prepare(id);
        if (!hive()) {
            if (id == 8)
                walk(new double[][] { { 30, 0, 0 }, { 45, 0, 3.8 }, { 60, 0, 3.8 }, { 75, 3.8, 3.8 }, { 90, 5, 4 } });
            if (id == 9) walk(new double[][] { { 60, 5.5, 0 }, { 76, 7.5, 0 } });
            if (id == 10) walk(new double[][] { { 36, 6.6, 0 }, { 50, 6.6, 0 }, { 66, 5.4, 4 }, { 82, 6.2, 6.2 } });
            if (id == 11) walk(new double[][] { { 48, 0, 5 }, { 108, 0, 5 } });
        } else {
            if (id == 8) walk(new double[][] { { 30, 0, 0 }, { 45, 0, 4 }, { 60, 0, 8 }, { 75, 4, 8 }, { 90, 4, 4 } });
            if (id == 9) walk(
                new double[][] { { 30, 0, 1.5 }, { 46, 0, -1.5 }, { 62, -1.5, -1.5 }, { 78, 1.5, -1.5 },
                    { 94, 1.5, -5.5 } });
            if (id == 10) walk(new double[][] { { 36, 5.5, 0 }, { 108, 9, 0 } });
        }
        check((boss.posX != 0 || boss.posZ != 0) == (id != 11), "mobile cast " + id);
        check(damage() == 0, "sprint route " + boss.getKind() + "/" + id);
        if (hive() && id == 8) check(world.loadedEntityList.size() == 1, "all five nests sealed");
    }

    private void walk(double[][] waypoints) {
        int t = 0;
        for (double[] point : waypoints) {
            int steps = (int) point[0] - t;
            double dx = (10 + point[1] - player.posX) / steps, dz = (point[2] - player.posZ) / steps;
            check(Math.hypot(dx, dz) <= .28, "reachable waypoint");
            for (int i = 0; i < steps; i++) {
                player.setPosition(player.posX + dx, 40, player.posZ + dz);
                advance(1);
                t++;
            }
        }
        while (boss.getSkillId() != 0 && t++ < FoundryClock.end(FoundryClock.SUNDER)) advance(1);
        check(boss.getSkillId() == 0, "finished sprint");
    }

    private int children() {
        int count = 0;
        for (Object raw : world.loadedEntityList) if (raw instanceof EntityOldEcho) {
            EntityOldEcho child = (EntityOldEcho) raw;
            if (!child.isEntityAlive() || !child.isSummonedBy(boss)) continue;
            check(child.summonsRemaining() == 0 && child.getAttackTarget() == player, "owned and focused");
            count++;
        }
        return count;
    }

    private EntityPlayer partner() throws Exception {
        EntityPlayer other = allocate(player.getClass());
        invoke(other, "init", new Class<?>[] { EchoSquadArena.class }, world);
        // Unsafe allocation skips the vanilla entity-id counter. Entity.equals uses this id, not the UUID.
        other.setEntityId(-world.playerEntities.size());
        set(Entity.class, other, "entityUniqueID", UUID.randomUUID());
        return other;
    }

    private void sharedPods() throws Exception {
        EntityPlayer other = partner();
        prepare(8);
        other.setPosition(10, 40, 4);
        advance(30);
        check(damage() == 0 && (float) get(other, "damage") > 0, "shelter protects only the occupant");
        advance(15);
        check(children() == 0 && damage() > 0, "second player can seal the next egg");
        advance(45);
        check(boss.isExposed() && children() > 0, "team seals counted once per pod, remaining nests still hatch");
    }

    private void reflectedRail() throws Exception {
        EntityPlayer other = partner();
        prepare(8);
        CombatGeometry[] areas = (CombatGeometry[]) get(combat, "warnings");
        stand(areas[0]);
        other.setPosition(10, 40, 6);
        check(areas[1].contains(other.posX, other.posY, other.posZ), "partner stands in simultaneous rail");
        set(player, "reflectToPhase", true);
        advance(30);
        check(boss.getPhaseLockTicks() > 0 && (float) get(other, "damage") == 0, "shift cancels sibling strike");
    }

    private List<Object[]> listen(String... events) {
        List<String> filter = java.util.Arrays.asList(events);
        List<Object[]> heard = new ArrayList<>();
        world.addWorldAccess(
            (IWorldAccess) Proxy.newProxyInstance(
                IWorldAccess.class.getClassLoader(),
                new Class<?>[] { IWorldAccess.class },
                (proxy, method, args) -> {
                    if (method.getName()
                        .equals("playSound") && filter.contains(args[0])) heard.add(args);
                    return null;
                }));
        return heard;
    }

    private EntityOldEcho voice(int slot) {
        EntityOldEcho singer = new EntityOldEcho(world);
        singer.initializeEcho(EchoKind.DR18, "", slot * 3, 40, 7, false);
        singer.markSummoned(boss, 1200);
        world.spawnEntityInWorld(singer);
        return singer;
    }

    /** Target stands on the locked centre, inside all five lines and outside the opening ring. */
    private void responses(int mode) throws Exception {
        List<Object[]> heard = listen("gtsr:hive.answer");
        EntityOldEcho[] singers = new EntityOldEcho[6];
        if (mode != 3) for (int i = 0; i < singers.length; i++) singers[i] = voice(i + 1);
        prepare(10);
        int mask = mode == 3 ? 0 : 31;
        check(boss.hiveVoiceMask() == mask, "five voices maximum");
        int expected = 0, notes = 0;
        for (int t = 1; t <= 128; t++) {
            if (mode == 1 && t == 56) {
                check(singers[2].hiveVoice() == 3, "third voice already warned");
                singers[2].setDead();
                mask &= ~4;
            }
            if (mode == 2 && t == 27) {
                for (EntityOldEcho singer : singers) singer.setDead();
                mask = 0;
            }
            advance(1);
            if (mode == 1 && t == 56) {
                check(singers[2].hiveVoice() == 0 && ((int) get(combat, "visible") & 8) == 0, "line withdrawn now");
            }
            for (int i = 0; i < 5; i++) {
                int contact = 48 + i * 12;
                if (t == contact && (mask & 1 << i) != 0) {
                    mask &= ~(1 << i);
                    expected += 72;
                    check(heard.size() == ++notes, "one answer on its assigned beat");
                    Object[] sound = heard.get(notes - 1);
                    check(
                        (double) sound[1] == singers[i].posX && (double) sound[3] == singers[i].posZ,
                        "answer comes from the correct singer");
                }
                if (singers[i] != null) {
                    int active = t >= contact - 20 && (mask & 1 << i) != 0 ? i + 1 : 0;
                    check(singers[i].hiveVoice() == active, "response window " + i + "/" + t);
                }
            }
            if (t == 108) expected += 72;
            check(heard.size() == notes && damage() == expected, "no shifted or phantom response " + mode + "/" + t);
            check(boss.hiveVoiceMask() == mask, "active voice mask " + mode + "/" + t);
            if (singers[5] != null) check(singers[5].hiveVoice() == 0, "sixth singer never substitutes");
        }
        check(get(combat, "choir") == null && boss.getSkillId() == 0, "choir released");
    }

    private void catwalk() throws Exception {
        player.setPosition(5.5, 44, .5);
        CombatGeometry mark = new CombatGeometry(CombatGeometry.POINT, 5.5, 48, .5, 0, 0, 6, 2);
        check(mark.sharesFloor(world, player.posX, player.posY, player.posZ), "open column remains playable");
        set(world, "eastBlocked", true);
        check(!mark.sharesFloor(world, player.posX, player.posY, player.posZ), "solid floor separates the two layers");
        player.setPosition(5.5, 47, .5);
        check(mark.sharesFloor(world, player.posX, player.posY, player.posZ), "stairs remain on the same level");
    }

    private void hiveIdentity() throws Exception {
        EntityOldEcho other = new EntityOldEcho(world);
        other.initializeEcho(EchoKind.DC08, "arena", 12, 40, 0, false);
        world.spawnEntityInWorld(other);
        EntityOldEcho singer = voice(1);
        EntityOldEcho outsider = new EntityOldEcho(world);
        outsider.initializeEcho(EchoKind.DR11, "", 8, 40, 7, false);
        outsider.markSummoned(other, 1200);
        world.spawnEntityInWorld(outsider);
        HiveChoir second = new HiveChoir(other, java.util.Collections.singletonList(outsider));
        second.prepare(1);
        prepare(10);
        advance(28);
        check(singer.hiveVoice() == 1 && outsider.hiveVoice() == 1, "two active first singers");
        check(singer.hiveSingerOf(boss.getEntityId()) && !singer.hiveSingerOf(other.getEntityId()), "local voice");
        check(
            !outsider.hiveSingerOf(boss.getEntityId()) && outsider.hiveSingerOf(other.getEntityId()),
            "foreign voice");
        check(!boss.hiveSingerOf(0), "hive mask is not a singer");
        combat.cancel();
        check(!singer.hiveSingerOf(boss.getEntityId()) && outsider.hiveVoice() == 1, "independent cancellation");
        second.clear();
        int limit = (1 << 29) - 1;
        outsider.getDataWatcher()
            .updateObject(16, HiveChoir.tag(limit, 5));
        check(outsider.hiveVoice() == 5 && outsider.hiveSingerOf(limit), "unsigned tag decoding");
        check(HiveChoir.tag(-1, 1) == 0 && HiveChoir.tag(limit + 1, 1) == 0, "no wrapped actor id");
        outsider.getDataWatcher()
            .updateObject(16, 0);
        EchoCombatProjectile.fire(outsider, 8, 41, 7, 9, 40, 0, 1, 6, 1, 0, 3);
        EchoCombatProjectile bolt = (EchoCombatProjectile) world.loadedEntityList
            .get(world.loadedEntityList.size() - 1);
        check(!bolt.isHiveSpore() && bolt.getPalette() == 3, "DR-11 shares the colour but not the spore effect");
    }

    private void muteOnShift() throws Exception {
        EntityOldEcho singer = voice(1);
        prepare(10);
        advance(28);
        check(singer.hiveVoice() == 1, "responding singer");
        boss.setHealth(0);
        check(
            singer.hiveVoice() == 0 && boss.hiveVoiceMask() == 0 && get(combat, "choir") == null,
            "phase change clears both ends of the link");
    }

    private void release(int id) throws Exception {
        List<Object[]> heard = listen("gtsr:hive.release");
        List<Object[]> bursts = listen("gtsr:hive.spore");
        prepare(id);
        int shots = 0, volleys = 0;
        for (int t = 1; t <= 76; t++) {
            advance(1);
            int age = t - 40;
            if (age >= 0 && age % 12 == 0 && age / 12 < (id == 4 ? 4 : 3)) {
                shots += id == 3 ? 6 + age / 6 : 4;
                volleys++;
            }
            check(heard.size() == volleys && world.loadedEntityList.size() == shots + 1, "live salvos " + id + "/" + t);
        }
        for (Object raw : world.loadedEntityList) if (raw instanceof EchoCombatProjectile bolt) {
            check(bolt.isHiveSpore() && bolt.getPalette() == 3, "marked spore retains its native palette");
            check(
                Math.abs(bolt.posX - 3.08373) < .001 && Math.abs(bolt.posY - 44.14534) < .001 && bolt.posZ == 0,
                "spore emerges at the launcher face");
            check(
                Math.abs(
                    Math.sqrt(bolt.motionX * bolt.motionX + bolt.motionY * bolt.motionY + bolt.motionZ * bolt.motionZ)
                        - 1.05)
                    < .00001,
                "original release speed");
        }
        HiveSpores group = (HiveSpores) get(combat, "spores");
        group.burst(1, 40, 1);
        group.burst(2, 40, 2);
        group.burst(12, 40, 1);
        group.burst(25, 40, 1);
        check(bursts.size() == 2, "merge local ruptures, preserve a second direction");
        combat.cancel();
        float before = damage();
        for (Object raw : world.loadedEntityList) if (raw instanceof EchoCombatProjectile bolt) {
            bolt.onUpdate();
            check(bolt.isDead && !bolt.hasExploded(), "cancel pending spore");
        }
        check(damage() == before && bursts.size() == 2, "cancelled spore stays silent");
    }

    private void choir() throws Exception {
        prepare(8);
        player.setPosition(21, 40, -5);
        advance(30);
        check(children() == 1, "first hatchling");
        advance(12);
        check(children() == 6, "single wave before second pod");
        advance(62);
        check(children() == 30, "five tide waves");
        prepare(1);
        advance(84);
        check(children() == 32, "combined cap");
        prepare(5);
        advance(84);
        EntityOldEcho child = (EntityOldEcho) world.loadedEntityList.get(1);
        check(child.isPotionActive(net.minecraft.potion.Potion.resistance), "blessed by hive");
        player.setPosition(10, 40, 0);
        prepare(10);
        check((int) get(combat, "warningCount") == 7, "five linked singers between two pulses");
        float before = damage();
        advance(47);
        child.setDead();
        advance(1);
        check(damage() == before, "defeated singer cannot strike");
        advance(12);
        check(damage() > before, "next living singer strikes");
        boss.setDead();
        check(children() == 0 && boss.getSkillId() == 0, "owner removal cancels the whole choir");
    }

    private void broodShift() throws Exception {
        EntityOldEcho foreign = new EntityOldEcho(world);
        foreign.initializeEcho(EchoKind.DR04, "", 5, 40, 0, false);
        foreign.markSummoned(new EntityOldEcho(world), 1200);
        world.spawnEntityInWorld(foreign);
        prepare(1);
        player.setPosition(HiveClock.ductX(5), 40, HiveClock.ductZ(5));
        boss.setPosition(4, 40, -3);
        advance(61);
        check(children() > 6, "second wave active");
        for (Object raw : world.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho unit) || !unit.isSummonedBy(boss)) continue;
            boolean mouth = false;
            for (int i = 0; i < HiveClock.DUCTS; i++)
                if (unit.posX == HiveClock.ductX(i) && unit.posZ == HiveClock.ductZ(i)) mouth = true;
            check(mouth && unit.getDistanceSqToEntity(player) >= 16, "brood uses a free fixed outlet");
        }
        boss.setHealth(0);
        check(children() == 0 && foreign.isEntityAlive(), "phase shift removes only this brood");
        check((int) get(combat, "broodCount") == 0, "queued hatchlings cleared");
    }

    private CourtCombat prepareCourt(int skill) throws Exception {
        CourtCombat court = (CourtCombat) get(boss, "court");
        int[] cursor = { 0, 6, 2, 7, 4, 3, 5, 1, 0 };
        set(court, "lastPhase", 4);
        if (skill == CourtClock.STASIS) set(court, "stasisReady", world.getTotalWorldTime());
        else set(court, "cursor", cursor[skill]);
        set(court, "delay", 0);
        court.tick();
        check(boss.getSkillId() == skill, "fixed court cast " + skill);
        return court;
    }

    private void planes(int skill) throws Exception {
        List<Object[]> locks = listen("gtsr:entity.do-01.lock");
        List<Object[]> hits = listen("gtsr:entity.do-01.impact", "gtsr:entity.do-01.sentence");
        CourtCombat court = prepareCourt(skill);
        CombatGeometry[] zones = (CombatGeometry[]) get(court, "zones");
        CombatGeometry[] initial = zones.clone();
        float yaw = boss.rotationYawHead;
        int count = (int) get(court, "count");
        check(count == CourtClock.zones(skill), "court plane count");
        for (int t = 1; t < CourtClock.end(skill); t++) {
            player.setPosition(10, 40, t * .24);
            court.tick();
            check(boss.rotationYawHead == yaw, "all casts hold their axis");
            int locked = 0, sounded = 0;
            for (int i = 0; i < CourtClock.count(skill); i++) {
                if (t >= CourtClock.freeze(skill, i)) locked++;
                if (t >= CourtClock.contact(skill, i)) sounded++;
            }
            check(locks.size() == locked && hits.size() == sounded, "one audio event per beat " + skill + "/" + t);
            for (int i = 0; i < count; i++) {
                check(zones[i] == initial[i], "moving targets cannot redirect a published footprint");
                if (t == CourtClock.zoneContact(skill, i)) {
                    CombatGeometry zone = zones[i];
                    Object[] event = hits.get(sounded - 1);
                    String sample = sounded == CourtClock.count(skill) ? "sentence" : "impact";
                    check(("gtsr:entity.do-01." + sample).equals(event[0]), "one terminal seal " + skill + "/" + t);
                    double x = zone.shape == CombatGeometry.LINE ? (zone.x + zone.tx) * .5 : zone.x;
                    double z = zone.shape == CombatGeometry.LINE ? (zone.z + zone.tz) * .5 : zone.z;
                    check(
                        Math.abs((double) event[1] - x) < .001 && Math.abs((double) event[3] - z) < .001,
                        "sound at the frozen plane");
                }
            }
            check(boss.courtSentences(player) == 0, "ordinary contacts do not mark a player");
        }
        court.tick();
        check(boss.getSkillId() == 0 && zones[0] == null, "no leaked plane");
        boss.rotationYawHead = yaw + 90;
        court.tick();
        check(boss.rotationYawHead == yaw && boss.rotationYaw == yaw, "hold orientation between casts");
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

    private void rewind() throws Exception {
        EntityPlayer other = partner();
        set(world, "eastBlocked", true);
        set(mirror, "lastPhase", 4);
        set(mirror, "cursor", 3);
        set(mirror, "delay", 40);
        // The players cross exactly at t=20. Only the second player started on the raised slab.
        for (int t = 0; t <= 40; t++) {
            player.setPosition(-4.5 + t * .25, 40, .5);
            other.setPosition(5.5 - t * .25, t == 0 ? 47 : 40, .5);
            mirror.tick();
        }
        check(boss.getSkillId() == 7 && get(mirror, "focus") == other, "crossing selects the nearer player");
        CombatGeometry[] marks = (CombatGeometry[]) get(mirror, "marks");
        List<Object[]> keys = listen("gtsr:entity.do-02.key");
        player.setPosition(5.5, 44, .5);
        other.setPosition(-12, 40, -14);
        float before = 0;
        for (int t = 0; t <= 77; t++) {
            if (t > 0) mirror.tick();
            int contacts = t < 29 ? 0 : 1 + (t - 29) / 12;
            check(keys.size() == contacts, "one rewind key at actual contact " + t);
            for (int i = 0; i < 5; i++) {
                check((marks[i] != null) == (i == 0 || t >= 11 + 12 * i), "individual lock " + t + "/" + i);
                if (t != 29 + 12 * i) continue;
                CombatGeometry g = marks[i];
                check(g.x == -4.5 + 2.5 * i && g.z == .5 && g.y == (i == 4 ? 47 : 40), "historic feet " + i);
                Object[] key = keys.get(i);
                check(
                    (double) key[1] == g.x && (double) key[2] == g.y + .25 && (double) key[3] == g.z,
                    "rewind key follows its footprint " + i);
                if (i == 4) check(before == damage(), "upper footprint cannot hit the lower floor");
                before = damage();
            }
        }
        world.playerEntities.removeIf(p -> p == other);
        mirror.tick();
        check(boss.getSkillId() == 0 && get(mirror, "focus") == null, "disconnect clears the captured identity");
    }

    private void forecast(int route) throws Exception {
        set(mirror, "delay", 20);
        for (int t = 0; t <= 20; t++) {
            // Straight, sudden stop, double back, and a sprint past the projection cap.
            double steps = route == 0 ? t : route == 1 ? Math.min(t, 10) : route == 2 ? Math.min(t, 20 - t) : 3 * t;
            player.setPosition(10, 40, 2 + steps * .25);
            mirror.tick();
        }
        double[] end = { 7, 4.5, 2, 17 }, projected = { 16, 9, 2, 35 };
        CombatGeometry[] marks = (CombatGeometry[]) get(mirror, "marks");
        check(boss.getSkillId() == 8 && marks[0].x == 10 && marks[0].z == projected[route], "forecast " + route);
        player.setPosition(-10, 40, -9);
        for (int t = 1; t <= 98; t++) {
            mirror.tick();
            if (t == 29 || t == 45) {
                double z = t == 29 ? projected[route] : 2;
                double yaw = Math.toDegrees(Math.atan2(-10, z));
                double pitch = Math.toDegrees(Math.atan2(boss.height * .5, Math.hypot(10, z)));
                check(
                    Math.abs(boss.rotationYawHead - yaw) < .001 && Math.abs(boss.rotationPitch - pitch) < .001,
                    "eye follows the forecast and the old point, not the moving player");
            }
        }
        check(marks[1].x == 10 && marks[1].z == 2, "one second back");
        CombatGeometry axis = marks[2];
        check(axis.contains(10, 40, end[route]) && axis.contains(10, 40, 2), "axis through both steps");
        if (route != 2) check(axis.x == 10 && axis.tx == 10, "axis parallel to recorded travel");
        check(
            marks[3].x == 10 && marks[3].z == end[route]
                && marks[3].inner == 8
                && marks[4].x == 10
                && marks[4].z == end[route]
                && marks[4].radius == 8.5,
            "ring and closure");
    }

    private void interference(boolean blackout) throws Exception {
        int phase = boss.getCombatPhase();
        int[] cursor = { 0, 2, 2, 1, 3 };
        set(mirror, "lastPhase", phase);
        set(mirror, "cursor", cursor[phase]);
        set(mirror, "delay", 10);
        for (int t = 0; t <= 10; t++) mirror.tick();
        CombatGeometry[] marks = (CombatGeometry[]) get(mirror, "marks");
        CombatGeometry first = marks[0];
        check(boss.getSkillId() == 7 && marks[1] == null, "rewind opens with a single lock");
        set(boss, "resistanceClock", blackout ? 239 : 0);
        invoke(boss, "updateResistance", new Class<?>[] {});
        boolean immune = phase == 4 || blackout;
        check(boss.resistsConvulsion() == immune, "eye resistance " + phase);
        player.inventory = new net.minecraft.entity.player.InventoryPlayer(player);
        check(boss.attackEntityFrom(new EntityDamageSource("gtsr.radiation", player), 10), "accepted 1225 hit");
        check(boss.isConvulsing() != immune && !boss.hasReactorScar(), "beam is not a reactor strike");
        for (int t = 1; t <= 29; t++) mirror.tick();
        check(boss.getSkillId() == 7 && first == marks[0] && damage() > 0, "published step survives a beam");
        double miss = Math.hypot(marks[1].x - 10, marks[1].z);
        check(Math.abs(miss - (immune ? 0 : 26)) < .001, "only the next prediction can miss " + phase);
        if (phase < 4) boss.setHealth(0);
        else boss.setDead();
        check(
            boss.getSkillId() == 0 && marks[0] == null
                && marks[1] == null
                && ((java.util.Map<?, ?>) get(mirror, "trails")).isEmpty(),
            "phase change or death clears all trails");
    }

    private void inversion(double rise, boolean bound) throws Exception {
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        if (bound) boss.setBattlefield(0, 40, 0, rise > 0);
        check((boolean) invoke(boss, "prepareRound", new Class<?>[0]), "observer round active");
        set(mirror, "delay", 0);
        mirror.tick();
        check(boss.getSkillId() == 3, "phase three starts with inversion");
        int impact = ObserverClock.contact(3, 0);
        for (int t = 1; t < impact; t++) mirror.tick();
        player.setPosition(18, 40 + rise, 0);
        // This absorbing target normally skips the knockback of a freshly accepted vanilla hit.
        set(Entity.class, player, "rand", new java.util.Random(1));
        player.getAttributeMap()
            .registerAttribute(SharedMonsterAttributes.knockbackResistance);
        player.motionY = rise == 0 ? -.0784 : .42;
        player.knockBack(boss, 36, -1, 0);
        double nativeLift = player.motionY;
        mirror.tick();
        check(damage() > 0 && player.velocityChanged, "first ring connects");
        if (!bound) {
            check(player.motionY == nativeLift + .65, "unbound inversion keeps native recoil");
            return;
        }
        if (rise < 2) check(player.motionY == .65, "inversion still lifts a grounded or jumping target");
        do {
            player.setPosition(player.posX, player.posY + player.motionY, player.posZ);
            player.motionY = (player.motionY - .08) * .9800000190734863;
            BattleRounds.finish(world);
            check(
                boss.inBattlefield(player) && boss.battleRound() == 0 && boss.getCombatPhase() == 3,
                "inversion must not evict the last player at rise " + rise);
        } while (player.motionY > 0);
        player.setPosition(18, 45.01, 0);
        BattleRounds.finish(world);
        check(boss.battleRound() == 1 && boss.getCombatPhase() == 1, "a real exit still resets immediately");
    }

    private void undrawn(int phase, int interrupt) throws Exception {
        EntityPlayer other = (EntityPlayer) EchoSquadArena.create().playerEntities.get(0);
        other.worldObj = world;
        world.playerEntities.add(other);
        player.inventory = new net.minecraft.entity.player.InventoryPlayer(player);
        set(boss, "resistanceClock", 0);
        invoke(boss, "updateResistance", new Class<?>[] {});
        if (interrupt == 0)
            check(boss.attackEntityFrom(new EntityDamageSource("gtsr.radiation", player), 10), "pre-lock beam");
        int[][] order = (int[][]) get(mirror, "ROTATIONS");
        int slot = -1;
        for (int i = 0; i < order[phase - 1].length; i++) if (order[phase - 1][i] == ObserverClock.BLADE) slot = i;
        check(slot >= 0, "blade available from phase one");
        set(mirror, "lastPhase", phase);
        set(mirror, "cursor", slot);
        set(mirror, "focus", player);
        invoke(mirror, "begin", new Class<?>[0]);
        boolean misses = phase < 4 && interrupt >= 0 && interrupt < 48;
        for (int t = 1; t <= 105; t++) {
            // Cross the original mark and the other player, then continue moving through the visual draw.
            player.setPosition(10 - t * .23, 40, t * .13);
            other.setPosition(10, 40, 0);
            if (interrupt == t - 1 && interrupt > 0)
                check(boss.attackEntityFrom(new EntityDamageSource("gtsr.radiation", player), 10), "mid-cast beam");
            mirror.tick();
            check(damage() == (t >= 48 && !misses ? 64 : 0), "one wound " + phase + "/" + interrupt + "/" + t);
            check((float) get(other, "damage") == 0 && !boss.isExposed(), "no replacement or counter");
            if (t == 60 && !misses) {
                CombatGeometry cut = ((CombatGeometry[]) get(mirror, "marks"))[0];
                check(Math.abs(cut.x - (10 - 48 * .23)) < .0001 && cut.z == 48 * .13, "draw targets t48");
            }
        }
        check(boss.getSkillId() == 0, "blade retires");
    }

    private void mirror(int id, int mode) throws Exception {
        int[] ids = { 8, 6, 4, 7, 3, 5, 2, 1 };
        set(mirror, "lastPhase", 4);
        int index = 0;
        while (ids[index] != id) index++;
        set(mirror, "cursor", index);
        invoke(mirror, "record", new Class<?>[] { EntityPlayer.class }, player);
        set(mirror, "focus", player);
        invoke(mirror, "begin", new Class<?>[] {});
        check(boss.getSkillId() == id && boss.getAnnouncedSkill() == id, "mirror " + id);
        int[] timing = { 0, 30, 32, 43, 48, 38, 54, 29, 29 };
        int[] duration = { 0, 88, 96, 112, 105, 108, 116, 100, 120 };
        int[] at = (int[]) get(mirror, "impacts");
        check(
            at[0] == timing[id] && boss.observerDuration() == duration[id] && ObserverClock.end(id) == duration[id],
            "rig timing " + id);
        String channel = "gtsr:entity.do-02.";
        List<Object[]> sounds = listen(channel + "impact", channel + "key", channel + "erase");
        String[] score = { "", "ie", "eki", "kie", "", "eke", mode == 0 ? "ii" : "kk", "kkkkk", "eeeee" };
        int[] expected = { 0, 2, 3, 3, 1, 3, 2, 5, 5 };
        check((int) get(mirror, "count") == expected[id], "number of contacts " + id);
        CombatGeometry[] marks = (CombatGeometry[]) get(mirror, "marks");
        if (mode == 0 || id == 6) {
            stand(marks[0]);
            player.rotationYaw = mode == 0 ? 90 : -90;
        } else player.setPosition(-14, 40, 22);
        if (mode == 2) player.capabilities.isCreativeMode = true;
        for (int t = 1; t < duration[id]; t++) {
            mirror.tick();
            if (t < timing[id]) check(damage() == 0, "no premature mirror damage");
        }
        boolean locked = id == ObserverClock.BLADE;
        check((damage() > 0) == (mode == 0 || locked && mode == 1), "mirror impact " + id + "/" + mode);
        check(boss.isExposed() == (!locked && mode == 1), "eye counter " + id + "/" + mode);
        check(sounds.size() == (mode == 2 || locked ? 0 : expected[id]), "one projection sound per contact " + id);
        for (int i = 0; i < sounds.size(); i++) {
            String event = (String) sounds.get(i)[0];
            check(event.charAt(channel.length()) == score[id].charAt(i), "eye timbre " + id + "/" + mode + "/" + i);
        }
        mirror.tick();
        check(!boss.isExposed() && boss.getSkillId() == 0, "mirror cleanup");
    }
}
