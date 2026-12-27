// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;

/** TestLab only. Start real timelines without substituting any hit, damage surface, or client effect. */
public final class EchoTrial {

    private EchoTrial() {}

    public static void cast(EntityOldEcho boss, int slot, EntityPlayer actor) {
        if (boss.isCourtBattle()) {
            CourtTrial.prepare(boss, slot, actor);
            boss.courtCombat()
                .begin(slot, actor);
        } else if (boss.isObserverBattle()) {
            ObserverTrial.prepare(boss, slot, actor);
            boss.observerCombat()
                .begin(slot, actor);
        } else {
            boolean hive = boss.getKind() == EchoKind.DC08;
            if (!EchoIndustrialCombat.unlocked(hive, boss.getCombatPhase(), slot))
                throw new IllegalStateException("Locked industrial cast " + slot);
            if (hive) HiveTrial.prepare(boss, slot, actor);
            boss.industrial()
                .begin(slot, actor);
        }
    }

    public static CombatGeometry[] footprints(EntityOldEcho boss) {
        return boss.industrial()
            .footprints();
    }

    public static void sample(EntityOldEcho boss, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        if (boss.isCourtBattle()) CourtTrial.sample(boss, actor, slot, age, out);
        else if (boss.isObserverBattle()) ObserverTrial.sample(boss, actor, slot, age, out);
        else if (boss.getKind() == EchoKind.DC08) HiveTrial.sample(boss, actor, slot, age, out);
        else if (age == 0 || age == FoundryClock.contact(slot, 0)
            || age == FoundryClock.contact(slot, 1)
            || age == FoundryClock.contact(slot, 2)
            || slot == FoundryClock.VENT && (age == FoundryClock.contact(slot, 0) + FoundryClock.EXPOSED - 1
                || age == FoundryClock.contact(slot, 0) + FoundryClock.EXPOSED)
            || age == FoundryClock.through(slot)
            || age == FoundryClock.through(slot) + 1
            || age == FoundryClock.end(slot)) {
                out.put(
                    "foundry" + age,
                    new double[] { boss.posX, boss.posY, boss.posZ, boss.industrial()
                        .brace() ? 1 : 0, boss.foundryFlags(), boss.foundryExposureTicks() });
            }
    }
}
