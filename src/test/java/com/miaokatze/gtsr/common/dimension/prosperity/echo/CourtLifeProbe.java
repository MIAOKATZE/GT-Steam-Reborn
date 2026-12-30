// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** An accepting, fully absorbing target. The final ordinary hit can optionally be lethal. */
final class CourtLifeProbe extends EntityPlayerMP implements WeaponDamageAccess {

    boolean nativeWindow;
    float accepted;
    private float acceptedFire;

    @Override
    public float gtsr$getLastDamage() {
        return lastDamage;
    }

    @Override
    public void gtsr$setLastDamage(float damage) {
        lastDamage = damage;
    }

    private boolean cancel, lethal;
    private EntityOldEcho encounter;
    private PotionEffect slow;
    int deaths, paid, ordinary;

    private CourtLifeProbe() {
        super(null, null, null, null);
    }

    private static CourtLifeProbe create(EntityOldEcho boss, UUID id) {
        CourtLifeProbe p = allocate(CourtLifeProbe.class);
        p.worldObj = boss.worldObj;
        p.entityUniqueID = id;
        p.maxHurtResistantTime = 20;
        p.dataWatcher = new DataWatcher(p);
        p.dataWatcher.addObject(0, (byte) 0);
        p.dataWatcher.addObject(6, 100F);
        p.capabilities = new PlayerCapabilities();
        return p;
    }

    static CourtLifeProbe join(EntityOldEcho boss, UUID id, int slot, double x) throws Exception {
        CourtLifeProbe p = create(boss, id);
        p.encounter = boss;
        p.setEntityId(slot);
        p.width = .6F;
        p.height = 1.8F;
        set(Entity.class, p, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 1));
        p.setPosition(x, 40, 0);
        p.worldObj.playerEntities.add(p);
        return p;
    }

    static void verify(EntityOldEcho boss) {
        mixedHit(boss);
        for (boolean lethal : new boolean[] { false, true }) {
            CourtLifeProbe p = create(boss, UUID.randomUUID());
            CourtJudgement marks = new CourtJudgement();
            p.cancel = true;
            marks.strike(boss, p);
            check(marks.count(p) == 0, "cancelled hit never counts");
            p.cancel = false;
            for (int i = 1; i <= 9; i++) {
                marks.strike(boss, p);
                check(marks.count(p) == i && p.deaths == 0, "fully absorbed verdict " + i);
            }
            p.lethal = lethal;
            marks.strike(boss, p);
            check(p.deaths == 1 && marks.count(p) == 0, "only one death on mark ten");
        }
    }

    private static void mixedHit(EntityOldEcho boss) {
        CourtLifeProbe p = create(boss, UUID.randomUUID());
        p.nativeWindow = true;
        p.hurtResistantTime = 16;
        p.lastDamage = 25;
        DamageSource magic = BossCombatEffects.indirectMagic(boss);
        DamageSource blast = BossCombatEffects.physical(boss)
            .setExplosion();
        check(BossCombatEffects.hitFinal(boss, p, magic, 20, blast, 10, 0), "combined hit beats old damage");
        check(
            Math.abs(p.accepted - 5) < 1e-5 && p.lastDamage == 30 && p.hurtResistantTime == 16,
            "only the excess gets through");
        float previous = p.accepted;
        check(!BossCombatEffects.hitFinal(boss, p, magic, 25, 8), "weaker follow-up rejected before fire");
        check(!BossCombatEffects.hitFinal(boss, p, magic, 20, blast, 10, 8), "equal split rejected before fire");
        check(p.accepted == previous && p.acceptedFire == 0 && p.lastDamage == 30, "rejection skips all extra damage");
        p.hurtResistantTime = 0;
        p.accepted = 0;
        check(BossCombatEffects.hitFinal(boss, p, magic, 20, blast, 10, 8), "fresh mixed hit accepted");
        check(
            p.accepted == 38 && p.acceptedFire == 8 && p.lastDamage == 30 && p.hurtResistantTime == 20,
            "extra fire leaves the combined protection window intact");
    }

    @Override
    public void setHealth(float hp) {
        dataWatcher.updateObject(6, hp);
    }

    @Override
    public void addPotionEffect(PotionEffect effect) {
        check(effect.getPotionID() == Potion.moveSlowdown.id, "unexpected potion");
        if (slow == null) slow = effect;
        else slow.combine(effect);
    }

    @Override
    public PotionEffect getActivePotionEffect(Potion kind) {
        return kind == Potion.moveSlowdown ? slow : null;
    }

    @Override
    public void removePotionEffect(int kind) {
        if (kind == Potion.moveSlowdown.id) slow = null;
    }

    void advanceEffects() {
        if (slow != null && !slow.onUpdate(this)) slow = null;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (nativeWindow) {
            boolean protectedHit = hurtResistantTime > maxHurtResistantTime / 2;
            if (protectedHit && amount <= lastDamage) return false;
            float delta = protectedHit ? amount - lastDamage : amount;
            accepted += delta;
            if (source.isFireDamage()) acceptedFire += delta;
            if (!protectedHit) hurtResistantTime = maxHurtResistantTime;
            lastDamage = amount;
            return true;
        }
        if (encounter != null && (encounter.getSkillId() != CourtClock.STASIS || amount != CourtClock.STASIS_DAMAGE)) {
            ordinary++;
            return true;
        }
        check(amount == 180 && source.isMagicDamage(), "stasis arrives as 180 indirect magic");
        if (encounter != null)
            check(encounter.getSkillTicks() == 108 && !CourtStasis.held(this), "release before verdict damage");
        if (!cancel) paid++;
        if (lethal) {
            setHealth(0);
            onDeath(source);
        }
        return !cancel;
    }

    @Override
    public void onDeath(DamageSource source) {
        if (encounter != null)
            check(getHealth() == 0 && "gtsr.verdict".equals(source.getDamageType()), "native tenth verdict death");
        deaths++;
    }
}
