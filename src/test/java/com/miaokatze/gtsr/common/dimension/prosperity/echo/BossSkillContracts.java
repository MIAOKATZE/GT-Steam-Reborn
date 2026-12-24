// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.DamageSource;

/** Run the actual server timelines against a loaded flat arena. No client clocks or rendering mocks. */
public final class BossSkillContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho boss = new EntityOldEcho(world);
    private final EchoIndustrialCombat combat;
    private final MimeticCombat mirror;

    private BossSkillContracts(EchoKind kind, int phase) throws Exception {
        set(Entity.class, player, "entityUniqueID", UUID.randomUUID());
        boss.initializeEcho(kind, kind == EchoKind.DO02 ? MimeticCombat.PREFIX + "arena" : "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(boss);
        boss.setAttackTarget(player);
        if (kind == EchoKind.DO02) boss.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        combat = (EchoIndustrialCombat) get(boss, "industrialCombat");
        mirror = (MimeticCombat) get(boss, "mimetic");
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
            for (int id = 1; id <= 7; id++) {
                for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(kind, 4).industrial(id, mode);
                new BossSkillContracts(kind, 3).abort(id);
            }
        }
        new BossSkillContracts(EchoKind.DC08, 3).intercept();
        new BossSkillContracts(EchoKind.DC08, 4).interrupt();
        new BossSkillContracts(EchoKind.DC02, 1).footwork();
        for (int phase = 1; phase <= 4; phase++) {
            new BossSkillContracts(EchoKind.DC02, phase).perimeter(false);
            new BossSkillContracts(EchoKind.DC02, phase).perimeter(true);
        }
        new BossSkillContracts(EchoKind.DC02, 1).chargeRange();
        for (EchoKind kind : new EchoKind[] { EchoKind.DC02, EchoKind.DC08, EchoKind.DO02 }) {
            new BossSkillContracts(kind, 2).reflected(false);
            new BossSkillContracts(kind, 2).reflected(true);
        }
        new BossSkillContracts(EchoKind.DC08, 2).crossingProjectile();
        for (int id = 1; id <= 6; id++)
            for (int mode = 0; mode <= 2; mode++) new BossSkillContracts(EchoKind.DO02, 4).mirror(id, mode);
        check(MimeticCombat.facing(0, 1, 0) && !MimeticCombat.facing(0, 1, 180), "gaze north and south");
        check(MimeticCombat.facing(1, 0, -90) && !MimeticCombat.facing(1, 0, 90), "gaze east and west");
        System.out.println("BOSS TIMELINE PASS 14 industrial and 6 mirror skills, counterplay and interruption");
    }

    private boolean hive() {
        return boss.getKind() == EchoKind.DC08;
    }

    private void opener() throws Exception {
        int phase = boss.getCombatPhase();
        int first = phase == 2 ? 6 : phase == 3 ? 7 : phase == 4 && !hive() ? 5 : 1;
        set(combat, "cooldown", 0);
        combat.tick(player);
        check(boss.getSkillId() == first, "opener " + boss.getKind() + "/" + phase);
        check(EchoIndustrialCombat.unlocked(hive(), phase, 6) == (phase >= 2), "tier 2");
        check(EchoIndustrialCombat.unlocked(hive(), phase, 7) == (phase >= 3), "tier 3");
        check(!EchoIndustrialCombat.unlocked(hive(), phase, 8), "status is not a cast");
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
        int first = id == 6 ? 36 : id == 7 ? 50 : !hive() && id == 2 ? 30 : 40;
        check(at[0] == first, "first frame " + id);
        if (mode == 0) stand(area[0]);
        if (mode == 1) player.setPosition(54, 40, 48);
        if (mode == 2) player.capabilities.isCreativeMode = true;
        int end = id == 6 ? 96 : id == 7 ? 112 : first + 44;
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

    private void interrupt() throws Exception {
        prepare(1);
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

    private void footwork() throws Exception {
        player.setPosition(18, 40, 1);
        combat.tick(player);
        check(boss.posX > 0, "foundry steps between attacks");
        set(world, "loaded", false);
        check(!boss.arenaStep(.12, 0, 22), "no unloaded step");
        set(world, "loaded", true);
        check(!boss.arenaStep(25, 0, 22), "leash");
    }

    private void mirror(int id, int mode) throws Exception {
        int[] ids = { 6, 4, 3, 5, 2, 1 };
        set(mirror, "lastPhase", 4);
        int index = 0;
        while (ids[index] != id) index++;
        set(mirror, "cursor", index);
        set(mirror, "focus", player);
        invoke(mirror, "begin", new Class<?>[] {});
        check(boss.getSkillId() == id && boss.getAnnouncedSkill() == id, "mirror " + id);
        int[] timing = { 0, 40, 42, 52, 40, 38, 54 };
        int[] duration = { 0, 88, 96, 112, 100, 108, 116 };
        int[] at = (int[]) get(mirror, "impacts");
        check(at[0] == timing[id] && boss.mimeticDuration() == duration[id], "rig timing " + id);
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
        mirror.tick();
        check(!boss.isExposed() && boss.getSkillId() == 0, "mirror cleanup");
    }
}
