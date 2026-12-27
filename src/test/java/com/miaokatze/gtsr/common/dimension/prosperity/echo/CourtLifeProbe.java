// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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

import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** An accepting, fully absorbing target. The final ordinary hit can optionally be lethal. */
final class CourtLifeProbe extends EntityPlayerMP implements WeaponDamageAccess {

    boolean nativeWindow;
    float accepted;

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

    static CourtLifeProbe join(EntityOldEcho boss, UUID id, int slot, double x) throws Exception {
        CourtLifeProbe p = allocate(CourtLifeProbe.class);
        p.encounter = boss;
        p.worldObj = boss.worldObj;
        p.entityUniqueID = id;
        p.setEntityId(slot);
        p.dataWatcher = new DataWatcher(p);
        p.dataWatcher.addObject(0, (byte) 0);
        p.dataWatcher.addObject(6, 100F);
        p.capabilities = new PlayerCapabilities();
        p.width = .6F;
        p.height = 1.8F;
        set(Entity.class, p, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 1));
        p.setPosition(x, 40, 0);
        p.worldObj.playerEntities.add(p);
        return p;
    }

    static void verify(EntityOldEcho boss) {
        for (boolean lethal : new boolean[] { false, true }) {
            CourtLifeProbe p = allocate(CourtLifeProbe.class);
            p.worldObj = boss.worldObj;
            p.entityUniqueID = UUID.randomUUID();
            p.dataWatcher = new DataWatcher(p);
            p.dataWatcher.addObject(6, 100F);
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
            if (hurtResistantTime > 10 && amount <= lastDamage) return false;
            accepted += hurtResistantTime > 10 ? amount - lastDamage : amount;
            if (hurtResistantTime <= 10) hurtResistantTime = 20;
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
