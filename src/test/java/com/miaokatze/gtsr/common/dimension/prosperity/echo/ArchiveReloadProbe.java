// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.check;

import java.util.function.DoubleSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;

import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;

/** A chunk reload keeps the round, but every new contact requires a fresh warning. */
final class ArchiveReloadProbe {

    private final EchoSquadArena world;
    private final EntityPlayer player;
    private final DoubleSupplier damage;
    private final CourtStasis.Hooks hooks = new CourtStasis.Hooks();
    private final TickEvent.WorldTickEvent end;
    private EntityOldEcho boss;

    private ArchiveReloadProbe(EchoSquadArena world, EntityPlayer player, DoubleSupplier damage) {
        this.world = world;
        this.player = player;
        this.damage = damage;
        end = new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.END, world);
    }

    static void verify(EchoSquadArena world, EntityPlayer player, DoubleSupplier damage) {
        ArchiveReloadProbe probe = new ArchiveReloadProbe(world, player, damage);
        probe.start(EchoKind.DO02);
        probe.reload(ObserverClock.BLADE, ObserverClock.WOUND - 1);
        probe.until(ObserverClock.BLADE, ObserverClock.WOUND - 1);
        double before = damage.getAsDouble();
        probe.reload(ObserverClock.BLADE, ObserverClock.DRAW - 1);
        check(damage.getAsDouble() == before + ObserverClock.BLADE_DAMAGE, "one wound before drawing the blade");
        probe.start(EchoKind.DO01);
        probe.enterPhase(2);
        probe.reload(CourtClock.FOLD, CourtClock.FOLD_START - 1);
        probe.enterPhase(4);
        probe.until(CourtClock.STASIS, CourtClock.RESUME);
        check(probe.boss.courtSentences(probe.player) == 1, "one paid sentence before the interrupted cast");
        probe.reload(CourtClock.STASIS, CourtClock.RESUME - 1);
        probe.until(CourtClock.STASIS, CourtClock.RESUME);
        check(probe.boss.courtSentences(probe.player) == 2, "only the next complete stop adds another sentence");
    }

    private void start(EchoKind kind) {
        if (boss != null) {
            boss.setDead();
            BattleRounds.finish(world);
            world.loadedEntityList.remove(boss);
        }
        String prefix = kind == EchoKind.DO01 ? CourtCombat.PREFIX : ObserverCombat.PREFIX;
        boss = new EntityOldEcho(world);
        boss.initializeEcho(kind, prefix + "reload", 0, kind == EchoKind.DO01 ? 68 : 46.25, 0, false);
        boss.setBattlefield(0, 40, 0, true);
        world.spawnEntityInWorld(boss);
        player.setPosition(-4, 40, 0);
        for (int i = 0; i < EntityOldEcho.DEMONSTRATION_BIRTH_TICKS; i++) tick();
        check(!boss.awakening(), "birth finishes before the reload test");
    }

    private void enterPhase(int phase) {
        for (int i = boss.getCombatPhase(); i < phase; i++) {
            boss.setHealth(0);
            for (int left = boss.getPhaseLockTicks(); left > 0; left--) boss.tickPhaseTransition();
        }
        check(boss.getCombatPhase() == phase, "archive combat phase " + phase);
    }

    private void tick() {
        world.getWorldInfo()
            .incrementTotalWorldTime(world.getTotalWorldTime() + 1);
        boss.onLivingUpdate();
        hooks.expired(end);
        BattleRounds.finish(world);
    }

    private void until(int skill, int age) {
        for (int t = 0; t < CourtClock.COOLDOWN + 400; t++) {
            tick();
            if (boss.getSkillId() == skill && boss.getSkillTicks() == age) return;
        }
        throw new AssertionError("no natural cast " + boss.getKind() + "/" + skill + " at " + age);
    }

    private void reload(int skill, int age) {
        until(skill, age);
        boolean frozen = boss.isCourtBattle() && skill == CourtClock.STASIS;
        check(CourtStasis.held(player) == frozen, "expected snapshot before save");
        double received = damage.getAsDouble();
        int serial = boss.getSkillAnnouncementSerial(), marks = boss.courtSentences(player);
        NBTTagCompound saved = new NBTTagCompound();
        boss.writeToNBT(saved);
        check(saved.getInteger("echoSkill") == skill && saved.getInteger("echoSkillTicks") == age, "live cast saved");
        EntityOldEcho old = boss;
        world.loadedEntityList.remove(old);
        boss = new EntityOldEcho(world);
        boss.readFromNBT(saved);
        world.spawnEntityInWorld(boss);
        hooks.expired(end);
        check(!CourtStasis.held(player) && boss.getSkillId() == 0 && boss.getSkillTicks() == 0, "no stale cast");
        check(
            old.getUniqueID()
                .equals(boss.getUniqueID()) && boss.battleRound() == old.battleRound()
                && boss.getHealth() == old.getHealth()
                && boss.courtSentences(player) == marks,
            "preserve the live round");
        if (frozen) {
            NBTTagCompound restored = new NBTTagCompound();
            boss.writeToNBT(restored);
            long due = saved.getLong("courtStasisReady");
            check(
                due > world.getTotalWorldTime() && restored.getLong("courtStasisReady") == due,
                "keep stasis deadline");
        }
        for (int t = 0; t < 40 && boss.getSkillId() == 0; t++) tick();
        check(
            boss.getSkillAnnouncementSerial() == serial + 1 && boss.getSkillId() > 0 && boss.getSkillTicks() == 0,
            "the next cast must start with a fresh warning");
        check(
            damage.getAsDouble() == received && boss.courtSentences(player) == marks,
            "no late or duplicate contact from the discarded cast");
    }
}
