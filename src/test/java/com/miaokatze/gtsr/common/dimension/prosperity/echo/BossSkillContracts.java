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
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.world.IWorldAccess;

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
            for (int id = 1; id <= 10; id++) {
                for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(kind, 4).industrial(id, mode);
                new BossSkillContracts(kind, 3).abort(id);
                if (id >= 8) {
                    new BossSkillContracts(kind, 4).reload(id);
                    new BossSkillContracts(kind, 4).escape(id);
                }
            }
        }
        new BossSkillContracts(EchoKind.DC08, 3).intercept();
        for (int id : new int[] { 1, 5, 8 }) new BossSkillContracts(EchoKind.DC08, 4).interrupt(id);
        new BossSkillContracts(EchoKind.DC08, 4).choir();
        for (int mode = 0; mode < 4; mode++) new BossSkillContracts(EchoKind.DC08, 4).responses(mode);
        for (int id = 2; id <= 4; id++) new BossSkillContracts(EchoKind.DC08, 4).release(id);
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
        new BossSkillContracts(EchoKind.DC02, 1).chargeShift();
        for (double side : new double[] { 0, -5.49, 5.49, 5.51 }) {
            new BossSkillContracts(EchoKind.DC02, 1).shoulder(side);
        }
        new BossSkillContracts(EchoKind.DC02, 4).tooling();
        new BossSkillContracts(EchoKind.DC02, 4).aftershock();
        for (EchoKind kind : new EchoKind[] { EchoKind.DC02, EchoKind.DC08, EchoKind.DO02 }) {
            new BossSkillContracts(kind, 2).reflected(false);
            new BossSkillContracts(kind, 2).reflected(true);
        }
        new BossSkillContracts(EchoKind.DC08, 2).crossingProjectile();
        for (int id = 1; id <= 8; id++)
            for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(EchoKind.DO02, 4).mirror(id, mode);
        for (int skill = 1; skill <= 8; skill++) {
            new BossSkillContracts(EchoKind.DO01, 4).planes(skill, false);
            new BossSkillContracts(EchoKind.DO01, 4).planes(skill, true);
        }
        for (int skill : new int[] { 1, 2, 8 }) new BossSkillContracts(EchoKind.DO01, 4).outrun(skill);
        new BossSkillContracts(EchoKind.DO01, 4).judgment();
        new BossSkillContracts(EchoKind.DO02, 4).rewind();
        for (int route = 0; route <= 3; route++) new BossSkillContracts(EchoKind.DO02, 4).forecast(route);
        for (int phase = 1; phase <= 4; phase++) {
            new BossSkillContracts(EchoKind.DO02, phase).interference(false);
            new BossSkillContracts(EchoKind.DO02, phase).interference(true);
        }
        check(ObserverClock.facing(0, 1, 0) && !ObserverClock.facing(0, 1, 180), "gaze north and south");
        check(ObserverClock.facing(1, 0, -90) && !ObserverClock.facing(1, 0, 90), "gaze east and west");
        System.out.println("BOSS TIMELINE PASS 20 industrial and 8 mirror skills, counterplay and interruption");
    }

    private boolean hive() {
        return boss.getKind() == EchoKind.DC08;
    }

    private void opener() throws Exception {
        int phase = boss.getCombatPhase();
        int first = phase == 2 ? 6 : phase == 3 ? 7 : phase == 4 ? (hive() ? 8 : 10) : 1;
        set(combat, "cooldown", 0);
        combat.tick(player);
        check(boss.getSkillId() == first, "opener " + boss.getKind() + "/" + phase);
        check(EchoIndustrialCombat.unlocked(hive(), phase, 6) == (phase >= 2), "tier 2");
        check(EchoIndustrialCombat.unlocked(hive(), phase, 7) == (phase >= 3), "tier 3");
        for (int id = 8; id <= 10; id++)
            check(EchoIndustrialCombat.unlocked(hive(), phase, id) == (phase >= id - 6), "phase gate " + id);
        check(!EchoIndustrialCombat.unlocked(hive(), phase, 11), "undeclared skill");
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
            int[][] expected = { {}, { 40, 56, 72 }, { 40, 60 }, { 40, 60, 76 }, { 40, 56, 76 }, { 40, 56, 76 },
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
            int[][] expected = { {}, { 40, 62, 76 }, { 30 }, { 40, 56, 72, 82 }, { 40, 56, 72 }, { 40, 60, 80 },
                { 36, 36, 54, 54, 72, 86 }, { 50, 70, 90, 104 }, { 30, 30, 45, 60, 60, 75, 90 }, { 30, 45, 60, 76, 91 },
                { 36, 50, 66, 82, 98, 112 } };
            check(count == expected[id].length, "foundry footprint count " + id);
            for (int i = 0; i < count; i++) {
                check(at[i] == expected[id][i], "foundry strike " + id + "/" + i);
                check(FoundryClock.contact(id, beats[i]) == at[i], "shared contact " + id + "/" + i);
            }
        }
        int first = id == 6 || id == 10 ? 36 : id == 7 ? 50 : id >= 8 || !hive() && id == 2 ? 30 : 40;
        check(at[0] == first, "first frame " + id);
        if (mode == 0) stand(area[0]);
        if (mode == 1) player.setPosition(54, 40, 48);
        if (mode == 2) player.capabilities.isCreativeMode = true;
        int end = id == 10 ? 128 : id >= 8 ? 104 : id == 6 ? 96 : id == 7 ? 112 : first + 44;
        for (int t = 1; t <= end; t++) {
            combat.tickTimers();
            combat.tick(player);
            if (t < first) check(damage() == 0, "late strikes only " + id);
            if (t < end && (id != 2 || hive())) check(boss.getSkillId() == id, "hold action " + id);
        }
        check(boss.getSkillId() == 0, "recovery " + id);
        check((damage() > 0) == (mode == 0), "industrial hit " + boss.getKind() + "/" + id + "/" + mode);
        if (mode == 1 && !hive() && id >= 2) check(boss.isExposed(), "whiff opens " + id);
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
        player.setPosition(7.5, 40, 7.5);
        DamageSource source = DamageSource.causePlayerDamage(player);
        check(boss.contact(source, false) && !boss.contact(source, true), "melee at a visible corner of the hive");
        combat.damaged(source, false);
        check(!boss.isExposed(), "first hit only");
        combat.damaged(source, false);
        check(boss.isExposed() && boss.getSkillId() == 0, "channel broken");
        check((int) get(combat, "warningCount") == 0, "interrupt cancels the phase-four blast");
        combat.damaged(source, false);
        check(!boss.isExposed(), "single counter");
    }

    private void perimeter(boolean airborne) throws Exception {
        set(combat, "cooldown", 0);
        boss.setPosition(22, 40, 0);
        player.setPosition(airborne ? 22 : 46, airborne ? 46 : 40, 0);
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
        check(area[1].contains(39, 40, 0), "remote aftershock locked to the original target");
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
        advance(28);
        check(
            boss.rotationYaw == -90 && boss.rotationYawHead == -90 && boss.renderYawOffset == -90,
            "head and body follow the original lane");
        check(boss.posX == 0 && damage() == 0, "shoulders stay planted during windup");
        advance(6);
        check(Math.abs(boss.posX - 3.9) < .001 && damage() == 0, "no hit ahead of the advancing front");
        advance(1);
        boolean hit = Math.abs(side) <= 5.5;
        float expected = hit ? 42 : 0;
        check(damage() == expected, "first shoulder contact " + side);
        if (hit) {
            check(player.motionX > .7 && player.velocityChanged, "drive follows the locked shoulder");
            if (side != 0) check(player.motionZ * side > 0, "glance deflects out of the lane");
        }
        advance(16);
        check(!boss.isExposed(), "the 24th step is still pending");
        advance(1);
        check(Math.abs(boss.posX - 15.6) < .001 && damage() == expected, "one contact over 24 steps");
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
        advance(40);
        double stop = boss.posX;
        check(stop > -12 && boss.boundingBox.maxX <= 0 && boss.getSkillTicks() == 54, "brake at column");
        set(world, "wall", false);
        advance(20);
        check(boss.posX == stop && damage() == 0 && !boss.isExposed(), "blocked shoulder cannot restart or vent");
    }

    private void chargeShift() throws Exception {
        prepare(2);
        set(player, "reflectToPhase", true);
        advance(36);
        check(boss.getPhaseLockTicks() == 60 && boss.getSkillId() == 0, "reflected shoulder cancels the cast");
        check(get(combat, "chargeContacts") == null && !boss.isExposed(), "no contacts after transition");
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

    private void aftershock() throws Exception {
        player.setPosition(24, 40, 0);
        prepare(1);
        advance(53);
        check(boss.hasFoundryAftershock() && damage() == 0, "distant arm stays cocked");
        advance(1);
        check(damage() > 0 && boss.getSkillId() == 1, "distant contact on tick 54");
        combat.cancel();
        check(!boss.hasFoundryAftershock(), "cancel removes the distant arm");
        player.setPosition(8, 40, 0);
        prepare(1);
        check(!boss.hasFoundryAftershock(), "subsequent near slam cannot play the far arm");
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

    private void reload(int id) throws Exception {
        prepare(id);
        advance(29);
        NBTTagCompound n = new NBTTagCompound();
        boss.writeEntityToNBT(n);
        EntityOldEcho restored = new EntityOldEcho(world);
        restored.readEntityFromNBT(n);
        check(restored.getSkillId() == 0 && !restored.isExposed(), "reload drops active cast " + id);
        check(restored.getAnnouncedSkill() == id, "last announcement preserved");
        EchoIndustrialCombat next = (EchoIndustrialCombat) get(restored, "industrialCombat");
        check((int) get(next, "lastSkill") == id && (int) get(next, "warningCount") == 0, "rotation restored");
        for (int t = 0; t < 34; t++) {
            next.tickTimers();
            next.tick(player);
        }
        check(damage() == 0 && restored.getSkillId() == 0, "no unannounced strike on reload");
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
        } else {
            if (id == 8) walk(new double[][] { { 30, 0, 0 }, { 45, 0, 4 }, { 60, 0, 8 }, { 75, 4, 8 }, { 90, 4, 4 } });
            if (id == 9) walk(
                new double[][] { { 30, 0, 1.5 }, { 46, 0, -1.5 }, { 62, -1.5, -1.5 }, { 78, 1.5, -1.5 },
                    { 94, 1.5, -5.5 } });
            if (id == 10) walk(new double[][] { { 36, 5.5, 0 }, { 108, 9, 0 } });
        }
        check(boss.posX != 0 || boss.posZ != 0, "mobile cast " + id);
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
        while (boss.getSkillId() != 0 && t++ < 130) advance(1);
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

    private CourtCombat prepareCourt(int skill, boolean tracking) throws Exception {
        CourtCombat court = (CourtCombat) get(boss, "court");
        int[] cursor = { 0, 6, 2, 7, 4, 3, 5, 1, 0 };
        set(court, "lastPhase", 4);
        set(court, "cursor", cursor[skill]);
        set(court, "delay", 0);
        if (tracking) {
            boss.provokeCourt();
            boss.provokeCourt();
        }
        court.tick();
        check(boss.getSkillId() == skill && boss.isTrackingStrike() == tracking, "court opener " + skill);
        return court;
    }

    private void planes(int skill, boolean tracking) throws Exception {
        int[][] strikes = { {}, { 64 }, { 50, 72 }, { 44, 60, 76 }, { 52, 58, 64, 70, 76 }, { 52, 80 }, { 56, 80 },
            { 48, 62, 76, 90 }, { 60, 80, 100 } };
        List<Object[]> locks = listen("gtsr:entity.do-01.lock");
        List<Object[]> hits = listen("gtsr:entity.do-01.impact", "gtsr:entity.do-01.sentence");
        List<Object[]> latches = listen("gtsr:entity.do-01.provoke");
        CourtCombat court = prepareCourt(skill, tracking);
        CombatGeometry[] zones = (CombatGeometry[]) get(court, "zones");
        CombatGeometry[] initial = zones.clone(), held = zones.clone(), pending = zones.clone();
        if (tracking) boss.provokeCourt();
        float yaw = boss.rotationYawHead;
        int count = (int) get(court, "count");
        check(count == (skill == 8 ? 4 : strikes[skill].length), "plane count");
        for (int t = 1; t < CourtClock.end(skill); t++) {
            player.setPosition(10, 40, t * .24);
            court.tick();
            if (t == 3) check((boss.rotationYawHead != yaw) == tracking, "only provocation turns the eye");
            if (!tracking) check(boss.rotationYawHead == yaw, "ordinary plane holds its axis");
            int locked = 0, sounded = 0;
            for (int at : strikes[skill]) {
                if (t >= at - 6) locked++;
                if (t >= at) sounded++;
            }
            check(locks.size() == locked && hits.size() == sounded, "one audio event per beat " + skill + "/" + t);
            for (int i = 0; i < count; i++) {
                int at = strikes[skill][skill == 8 && i == 3 ? 2 : i];
                check(CourtClock.zoneContact(skill, i) == at, "zone clock");
                if (t == at - 7) held[i] = zones[i];
                if (t >= at - 6) check(zones[i] == held[i], "last six ticks immutable " + skill + "/" + i);
                if (!tracking) check(zones[i] == initial[i], "unprovoked footprint stays fixed");
                if (tracking && t == at - 7) check(zones[i] != initial[i], "moving footprint " + i);
                if (tracking && skill == 4 && i > 0) {
                    if (t == at - 12) pending[i] = zones[i];
                    if (t == at - 7) check(
                        zones[i] != pending[i] && zones[i - 1] == held[i - 1],
                        "later rift follows while previous rift stays frozen");
                }
                if (t == at) {
                    CombatGeometry zone = zones[i];
                    Object[] event = hits.get(sounded - 1);
                    String sample = sounded == strikes[skill].length ? "sentence" : "impact";
                    check(("gtsr:entity.do-01." + sample).equals(event[0]), "one terminal seal " + skill + "/" + t);
                    double x = zone.shape == CombatGeometry.LINE ? (zone.x + zone.tx) * .5 : zone.x;
                    double z = zone.shape == CombatGeometry.LINE ? (zone.z + zone.tz) * .5 : zone.z;
                    check(
                        Math.abs((double) event[1] - x) < .001 && Math.abs((double) event[3] - z) < .001,
                        "sound at the frozen plane");
                }
            }
        }
        court.tick();
        check(latches.size() == (tracking ? 1 : 0), "one arming sound");
        check(
            boss.getSkillId() == 0 && !boss.isTrackingStrike() && !boss.isProvoked() && zones[0] == null,
            "planes released without stockpiling pursuit");
        float lastYaw = boss.rotationYawHead;
        boss.rotationYawHead = lastYaw + 90;
        court.tick();
        check(boss.rotationYawHead == lastYaw && boss.rotationYaw == lastYaw, "hold orientation between casts");
    }

    /** Start a normal sprint at the first brake, without a teleport, leap or movement buff. */
    private void outrun(int skill) throws Exception {
        player.setPosition(24, 40, 0);
        CourtCombat court = prepareCourt(skill, true);
        for (int t = 1; t < CourtClock.end(skill); t++) {
            double dx = 0, dz = 0;
            if (t >= CourtClock.brake(skill, 0) && t <= CourtClock.contact(skill, 0)) {
                if (skill == 1) dz = .28;
                else dx = .28;
            }
            if (skill == 8 && t >= CourtClock.brake(8, 2) && t <= 100) dx = dz = .28 / Math.sqrt(2);
            player.setPosition(player.posX + dx, 40, player.posZ + dz);
            court.tick();
        }
        check(damage() == 0 && boss.courtSentences(player) == 0, "sprint escapes pursuit " + skill);
    }

    private void judgment() throws Exception {
        CourtCombat court = prepareCourt(8, false);
        EntityPlayer other = partner();
        other.setPosition(30, 40, 0);
        for (int t = 1; t <= 100; t++) {
            if (t == 81) other.setPosition(10, 40, 0);
            court.tick();
            int first = t < 60 ? 0 : t < 100 ? 1 : 2;
            int second = t < 80 ? 0 : t < 100 ? 1 : 2;
            check(
                boss.courtSentences(player) == first && boss.courtSentences(other) == second,
                "independent sentences even at the crossing " + t);
        }
        check(damage() == 384 && (float) get(other, "damage") == 384, "two paid contacts each");
        boss.setDead();
        check((int) get(court, "count") == 0 && get(court, "focus") == null, "death releases all planes");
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
        int[] timing = { 0, 30, 32, 43, 40, 38, 54, 29, 29 };
        int[] duration = { 0, 88, 96, 112, 100, 108, 116, 100, 120 };
        int[] at = (int[]) get(mirror, "impacts");
        check(
            at[0] == timing[id] && boss.observerDuration() == duration[id] && ObserverClock.end(id) == duration[id],
            "rig timing " + id);
        String channel = "gtsr:entity.do-02.";
        List<Object[]> sounds = listen(channel + "impact", channel + "key", channel + "erase");
        String[] score = { "", "ie", "eki", "kie", "kki", "eke", mode == 0 ? "ii" : "kk", "kkkkk", "eeeee" };
        int[] expected = { 0, 2, 3, 3, 3, 3, 2, 5, 5 };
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
        check((damage() > 0) == (mode == 0), "mirror impact " + id + "/" + mode);
        check(boss.isExposed() == (mode == 1), "eye counter " + id + "/" + mode);
        check(sounds.size() == (mode == 2 ? 0 : expected[id]), "one projection sound per contact " + id);
        for (int i = 0; i < sounds.size(); i++) {
            String event = (String) sounds.get(i)[0];
            check(event.charAt(channel.length()) == score[id].charAt(i), "eye timbre " + id + "/" + mode + "/" + i);
        }
        mirror.tick();
        check(!boss.isExposed() && boss.getSkillId() == 0, "mirror cleanup");
    }
}
