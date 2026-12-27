// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;

/** Server-side control samples. These are incoming attacks, even when no health leaves the observer. */
public final class ObserverTrial {

    private ObserverTrial() {}

    public static void reset(EntityOldEcho owner) {
        owner.observerCombat()
            .cancel();
        owner.observerCombat()
            .read(new NBTTagCompound());
        owner.updateResistance();
        owner.hurtResistantTime = 0;
    }

    public static void prepare(EntityOldEcho owner, int slot, EntityPlayer actor) {
        if (slot == ObserverClock.REVERSE) owner.setHealth(owner.getMaxHealth() * .25F - 1200);
    }

    public static void sample(EntityOldEcho owner, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        if (slot == ObserverClock.REVERSE) {
            if (age != 60 && age != 120 && age != 180 && age != 360) return;
        } else if (slot != ObserverClock.SKIP && slot != ObserverClock.NEGATIVE || age != 60) return;
        String key = "M" + slot + "hit" + age;
        if (out.containsKey(key)) return;
        boolean radiation = slot == ObserverClock.SKIP;
        DamageSource source = radiation
            ? new WeaponDamageSource("gtsr.radiation", actor, actor, 0).setDamageBypassesArmor()
            : DamageSource.causePlayerDamage(actor)
                .setDamageBypassesArmor();
        float raw = radiation ? 100 : slot == ObserverClock.NEGATIVE ? 8 : 500;
        Map<String, Object> shot = new LinkedHashMap<>();
        shot.put("source", source.getDamageType());
        shot.put("raw", raw);
        shot.put("phase", owner.getCombatPhase());
        shot.put("eyeBefore", owner.getHealth());
        shot.put("shooterBefore", actor.getHealth());
        shot.put("filmBefore", flags(owner));
        shot.put("accepted", owner.attackEntityFrom(source, raw));
        shot.put("eyeAfter", owner.getHealth());
        shot.put("shooterAfter", actor.getHealth());
        shot.put("filmAfter", flags(owner));
        shot.put("tremor", owner.isConvulsing());
        shot.put("immune", owner.resistsConvulsion());
        out.put(key, shot);
    }

    private static int flags(EntityOldEcho owner) {
        return owner.getDataWatcher()
            .getWatchableObjectInt(16) & (ObserverCombat.SKIPPING | ObserverCombat.WHITE | ObserverCombat.REVERSED);
    }
}
