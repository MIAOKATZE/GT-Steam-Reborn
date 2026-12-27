// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

/** Isolated takes on the generated DC-10. Neither movement nor the skill clock is simulated. */
public final class KingTrial {

    private KingTrial() {}

    public static void reset(EntitySilentKing king, int phase) {
        king.cancelAttacks();
        // Reuse the existing two rows between takes. Only a post-escort IV take begins with an empty hall.
        if (phase == 4 || king.guardsAwake() || king.getGuardCount() > 0) king.court.dismiss(king);
        NBTTagCompound n = new NBTTagCompound();
        king.writeEntityToNBT(n);
        n.setInteger("state", EntitySilentKing.ACTIVE);
        n.setString("CustomName", "缄王");
        n.setInteger("kingPhase", phase);
        n.setInteger("lockTicks", 0);
        n.setInteger("singularityWindow", 0);
        n.setInteger("pullCycle", 0);
        n.setBoolean("enraged", false);
        if (phase == 4) {
            n.setInteger("royalDecree", 2);
            n.setLong("royalDeadSeats", RoyalRetinue.ALL);
        }
        n.setFloat("HealF", EntitySilentKing.MAX_HEALTH * (5 - phase) * .25F);
        king.readEntityFromNBT(n);
        if (phase < 4) king.court.maintain(king, null);
        idle(king);
    }

    public static void idle(EntitySilentKing king) {
        if (king.getSkillId() == EntitySilentKing.SKILL_NONE) king.nextSkill = 10;
    }

    public static void prepare(EntitySilentKing king, int slot, EntityPlayer actor) {
        if (slot == EntitySilentKing.SKILL_EDICT) {
            if (king.guardsAwake()) king.court.dismiss(king);
            king.court.maintain(king, null);
        }
        idle(king);
    }

    public static void cast(EntitySilentKing king, int slot, EntityPlayer actor) {
        if (king.getSkillId() != 0 || king.getLockTicks() != 0 || king.getCombatPhase() < RoyalTechniques.phase(slot))
            throw new IllegalStateException("King busy or technique locked");
        king.beginSkill(slot, actor);
        if (king.getSkillId() != slot) throw new IllegalStateException("King refused cast " + slot);
    }

    public static void sample(EntitySilentKing king, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        if (slot != EntitySilentKing.SKILL_EDICT) {
            if (age != 0 && age != RoyalTechniques.impact(slot, 0)
                && age != RoyalTechniques.end(slot, RoyalTechniques.count(slot) - 1)
                && age != RoyalTechniques.length(slot) - 2) return;
            Map<String, Object> sample = new LinkedHashMap<>();
            sample.put("skill", king.getSkillId());
            sample.put("exposed", king.isExposed());
            sample.put("x", actor.posX);
            sample.put("y", actor.posY);
            sample.put("z", actor.posZ);
            out.put("royal" + age, sample);
            return;
        }
        String key = "oath" + age;
        boolean kill = age >= 250 && age < 350 && age % 2 == 0;
        if (out.containsKey(key)
            || !kill && age != 0 && age != 39 && age != 40 && age != 80 && age != 240 && age != 350) return;
        int living = 0, asleep = 0;
        EntityResidualOathguard target = null;
        for (Object e : king.worldObj.loadedEntityList) {
            if (!(e instanceof EntityResidualOathguard g) || !g.isEntityAlive()
                || !g.isKingSummon(king.getUniqueID())
                || !king.ownsSummonedGuard(g.getUniqueID())) continue;
            living++;
            if (g.isKingSummonDormant()) asleep++;
            else if (target == null || g.royalSeat() < target.royalSeat()) target = g;
        }
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("living", living);
        sample.put("dormant", asleep);
        sample.put("before", king.getGuardCount());
        sample.put("sealed", king.isEntityInvulnerable());
        if (kill && target != null) {
            sample.put("seat", target.royalSeat());
            sample
                .put("hit", target.attackEntityFrom(DamageSource.causePlayerDamage(actor), target.getMaxHealth() * 4));
            sample.put("dead", !target.isEntityAlive());
        }
        sample.put("after", king.getGuardCount());
        sample.put("stillSealed", king.isEntityInvulnerable());
        // Death of the last guard makes the next high-tier cast eligible immediately.
        // Preserve this take's recovery frames instead of letting the next cast enter them.
        if (kill && king.getGuardCount() == 0) idle(king);
        out.put(key, sample);
    }
}
