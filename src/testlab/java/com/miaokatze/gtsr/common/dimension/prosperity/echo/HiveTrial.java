// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;

/** Count real bodies, including eggs. Actor damage follows the ordinary player or weapon path. */
public final class HiveTrial {

    private HiveTrial() {}

    public static void reset(EntityOldEcho owner) {
        HiveCombat hive = (HiveCombat) owner.industrial();
        hive.remove();
        NBTTagCompound clean = new NBTTagCompound();
        clean.setInteger("industrialCombatSerial", owner.getSkillAnnouncementSerial() % 1000000);
        hive.read(clean);
        owner.hurtResistantTime = 0;
    }

    public static void prepare(EntityOldEcho owner, int slot, EntityPlayer actor) {
        if (slot != 5 && slot != 10) return;
        double dx = actor.posX - owner.posX, dz = actor.posZ - owner.posZ, length = Math.max(.001, Math.hypot(dx, dz));
        HiveFormation formation = new HiveFormation(owner, 12, dx / length, dz / length, 0);
        int n = slot == 5 ? 5 : 12;
        for (int i = 0; i < formation.sites.length && n > 0; i++) {
            int index = slot == 5 ? (i * 5 + 13) % formation.sites.length : i;
            if (HiveBrood.spawn(owner, actor, 12, formation.sites[index], index, true)) n--;
        }
        if (n > 0) throw new IllegalStateException("H" + slot + " lacks " + n + " legal starting positions");
    }

    public static void sample(EntityOldEcho owner, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        if (slot == 7 && age == 122 || slot == 10 && age >= 80 && age <= 190 && age % 10 == 0)
            breakOne(owner, actor, slot, age, out);
        if (age != 0 && age != HiveClock.end(slot) && !key(slot, age)) return;
        String key = "H" + slot + "at" + age;
        if (out.containsKey(key)) return;
        HiveCombat combat = (HiveCombat) owner.industrial();
        int eggs = 0, workers = 0, guards = 0, jelly = 0, worms = 0, singing = 0, blessed = 0, moving = 0;
        for (Object raw : owner.worldObj.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho body) || body.brood == null
                || !body.isEntityAlive()
                || body.battleOwner() != owner) continue;
            if (HiveBrood.egg(body)) eggs++;
            else if (body.getKind() == EchoKind.DR18) workers++;
            else if (body.getKind() == EchoKind.DR14) jelly++;
            else if (body.getKind() == EchoKind.DR04) worms++;
            else if (body.getKind() == EchoKind.DR09) guards++;
            if (HiveBrood.enhanced(body)) singing++;
            if (HiveBrood.rooted(body) && !HiveBrood.egg(body)) moving++;
            if (body.isPotionActive(Potion.resistance) && body.isPotionActive(Potion.regeneration)
                && body.isPotionActive(Potion.damageBoost)) blessed++;
        }
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("eggs", eggs);
        facts.put("worms", worms);
        facts.put("workers", workers);
        facts.put("guards", guards);
        facts.put("water", jelly);
        facts.put("moving", moving);
        facts.put("blessed", blessed);
        facts.put("singing", singing);
        facts.put("roster", combat.choir.count());
        facts.put("shield", combat.invulnerable());
        facts.put("exposure", owner.hiveExposureTicks());
        if (slot == 9) facts.put(
            "silk",
            actor.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.movementSpeed)
                .getModifier(HiveSilk.ID) != null);
        out.put(key, facts);
    }

    /** Optional stress take. All 48 workers take one real lethal hit, then their full death clocks run. */
    public static void sweep(EntityOldEcho owner, EntityPlayer actor, int age, Map<String, Object> out) {
        int present = 0, killed = 0;
        for (Object raw : new java.util.ArrayList<>(owner.worldObj.loadedEntityList)) {
            if (!(raw instanceof EntityOldEcho child) || child.brood == null
                || child.getKind() != EchoKind.DR18
                || child.isDead
                || child.battleOwner() != owner) continue;
            present++;
            if (age == 200 && child.isEntityAlive()) {
                child.attackEntityFrom(DamageSource.causePlayerDamage(actor), child.getMaxHealth() * 2);
                if (!child.isEntityAlive()) killed++;
            }
        }
        out.put("sweep" + age, new int[] { present, killed, ((HiveCombat) owner.industrial()).choir.count() });
    }

    private static boolean key(int slot, int tick) {
        for (int i = 0; HiveClock.contact(slot, i) >= 0; i++) {
            int age = tick - HiveClock.contact(slot, i);
            if (age >= -1 && age <= 1 || slot == 7 && age >= 199 && age <= 201 || slot == 11 && age == 40) return true;
        }
        return switch (slot) {
            case 5 -> tick == 199 || tick == 200;
            case 7 -> tick == 122;
            case 9 -> tick == 44 || tick == 45 || tick == 77 || tick == 78 || tick == 128;
            case 10 -> tick >= 80 && tick <= 200 && tick % 10 == 0;
            default -> false;
        };
    }

    private static void breakOne(EntityOldEcho owner, EntityPlayer actor, int slot, int age, Map<String, Object> out) {
        String key = "H" + slot + "kill" + age;
        if (out.containsKey(key)) return;
        for (Object raw : owner.worldObj.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho child) || child.brood == null
                || !child.isEntityAlive()
                || child.battleOwner() != owner
                || !(slot == 7 ? HiveBrood.egg(child) : HiveBrood.enhanced(child))) continue;
            DamageSource source = slot == 7 ? new WeaponDamageSource("gtsr.bullet", actor, actor, 0).setProjectile()
                : DamageSource.causePlayerDamage(actor);
            child.attackEntityFrom(source, child.getMaxHealth() * 2);
            out.put(key, !child.isEntityAlive());
            return;
        }
    }
}
