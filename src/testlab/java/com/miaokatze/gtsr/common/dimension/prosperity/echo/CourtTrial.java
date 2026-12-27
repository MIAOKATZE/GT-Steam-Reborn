// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

/** Read the live debuffs after the short casting animation has ended. Never synthesize a pulse. */
public final class CourtTrial {

    private CourtTrial() {}

    public static void reset(EntityOldEcho owner) {
        owner.courtCombat()
            .cancel(true);
    }

    public static void prepare(EntityOldEcho owner, int slot, EntityPlayer actor) {
        if (!CourtCombat.unlocked(owner.getCombatPhase(), slot) || !CourtCombat.targetable(owner, actor))
            throw new IllegalArgumentException("Unavailable court cast C" + slot);
    }

    public static void sample(EntityOldEcho owner, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        if (slot == CourtClock.BOIL) {
            if (age != 47 && age != 85
                && age != 209
                && (age < 48 || age > 208 || (age - 48) % CourtClock.INTERVAL != 0)) return;
        } else if (slot != CourtClock.WEIGHT
            || age != 39 && age != 40 && age != 77 && age != 220 && age != 439 && age != 440 && age != 441) return;
        Map<String, Object> status = new LinkedHashMap<>();
        status.put(
            "remaining",
            owner.courtCombat()
                .remaining(actor, slot));
        status.put("marks", owner.courtSentences(actor));
        status.put("hp", actor.getHealth());
        status.put("skill", owner.getSkillId());
        if (slot == CourtClock.WEIGHT) {
            PotionEffect slow = actor.getActivePotionEffect(Potion.moveSlowdown);
            status.put("level", slow == null ? 0 : slow.getAmplifier() + 1);
            status.put("duration", slow == null ? 0 : slow.getDuration());
        }
        out.put("C" + slot + "at" + age, status);
    }
}
