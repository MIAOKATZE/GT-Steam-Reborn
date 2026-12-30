// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

/** Local decisions only. No world registry or squad searches while idle or winding up. */
final class EchoSquadCombat {

    private static final int MAX_HEALS = 3;
    private final EntityOldEcho owner;
    private final AuthoredEchoAbilities abilities;
    private EntityOldEcho patient, screened;
    private double goalX, goalY, goalZ;
    private long reservedUntil;
    private int healsReceived, healLock, nextScreenCheck;
    private int lostSince = -1, lostTarget;

    EchoSquadCombat(EntityOldEcho owner, AuthoredEchoAbilities abilities) {
        this.owner = owner;
        this.abilities = abilities;
    }

    static boolean sameSite(String a, String b) {
        if (a.equals(b)) return true;
        int ai = a.indexOf(":spawn:"), bi = b.indexOf(":spawn:");
        int length = ai < 0 ? a.length() : ai;
        return length > 0 && length == (bi < 0 ? b.length() : bi) && a.regionMatches(0, b, 0, length);
    }

    private boolean sameLevel(EntityOldEcho ally) {
        return Math.abs(owner.posY - ally.posY) <= (owner.getKind()
            .flies()
            || ally.getKind()
                .flies() ? 5 : 2);
    }

    private static boolean front(EchoKind kind) {
        return kind == EchoKind.DR09 || kind == EchoKind.DI10 || kind == EchoKind.DI07;
    }

    private static boolean flank(EchoKind kind) {
        return kind == EchoKind.DR01 || kind == EchoKind.DR04
            || kind == EchoKind.DI04
            || kind == EchoKind.DR18
            || kind == EchoKind.DI12;
    }

    static int select(EchoKind kind, double distance) {
        return kind == EchoKind.DI11 && distance > 3.6 ? 2 : 1;
    }

    static boolean canStrike(EchoKind kind, double distance, double reach, int budget) {
        if (kind == EchoKind.DI07 && budget <= 0) reach = 5;
        if (kind == EchoKind.DI01 && distance < 2.4 || kind == EchoKind.DR20 && distance < 2.1) return false;
        return distance <= reach;
    }

    int tick(EntityPlayer target, int cooldown) {
        if (healLock > 0) healLock--;
        int id = owner.getSkillId();
        if (id != 0) {
            int tick = owner.getSkillTicks() + 1;
            owner.skill(id, tick);
            abilities.tickSkill(tick);
            // Thorns can cross the wound threshold *inside* a contact. Keep that interruption's recovery.
            if (owner.getSkillId() == 0) return abilities.cooldown(id);
            if (tick < abilities.duration(id)) return cooldown;
            cancel();
            owner.skill(0, 0);
            return abilities.cooldown(id);
        }
        owner.getLookHelper()
            .setLookPositionWithEntity(target, 30, 30);
        boolean navigate = (owner.ticksExisted + owner.getEntityId()) % 10 == 0;
        if (cooldown > 0 && !navigate) return cooldown;
        EchoKind kind = owner.getKind();
        double dx = owner.posX - target.posX, dz = owner.posZ - target.posZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        int index = select(kind, distance);
        double reach = abilities.range(index);
        boolean visible = Math.abs(owner.posY - target.posY) <= (kind.flies() ? 5 : 2) && owner.canEntityBeSeen(target);
        if (visible && (!kind.stationary() || distance <= reach)) lostSince = -1;
        else if (lostSince == -1 || lostTarget != target.getEntityId()) {
            lostSince = owner.ticksExisted;
            lostTarget = target.getEntityId();
        } else if (owner.ticksExisted - lostSince >= 60) {
            // A stationary defender must not fixate on someone behind cover while a new threat approaches.
            lostSince = -1;
            owner.setAttackTarget(null);
            owner.getNavigator()
                .clearPathEntity();
            return 12;
        }
        if (cooldown <= 0) {
            if (kind == EchoKind.DR11 && visible) patient = choosePatient(target);
            if (patient != null
                || visible && canStrike(kind, distance, reach, owner.summonsRemaining()) && hasOpening(target, index)) {
                if (patient != null)
                    patient.squad.reservedUntil = owner.worldObj.getTotalWorldTime() + abilities.duration(index);
                owner.skill(index, 0);
                owner.announceSkill(index);
                abilities.begin(target, index, patient);
                if (front(kind)) rally(target);
                return 0;
            }
            cooldown = 5 + (owner.getEntityId() & 3);
        }
        if (navigate && !kind.stationary()) position(target, distance, dx, dz, reach, visible);
        return cooldown;
    }

    private List<EntityOldEcho> neighbors(Entity center, int radius) {
        return owner.worldObj.getEntitiesWithinAABB(EntityOldEcho.class, center.boundingBox.expand(radius, 6, radius));
    }

    // Count active windups on the victim, including the distant sniper. A heal does not consume a damage slot.
    private boolean hasOpening(EntityPlayer target, int index) {
        int active = 0;
        for (EntityOldEcho ally : neighbors(target, 30)) {
            if (ally.getSkillId() == 0 || ally.getAttackTarget() != target
                || !ally.isEntityAlive()
                || !ally.getKind()
                    .isMinor()
                || ally.squad.patient != null) continue;
            // Overlapping cages and separate broods share the display limit, but never recruit each other.
            if (++active >= 3 || owner.sameSquad(ally) && abilities.conflicts(index, ally.squad.abilities))
                return false;
        }
        return true;
    }

    void rally(EntityPlayer target) {
        int called = 0;
        for (EntityOldEcho ally : neighbors(owner, 12)) {
            if (!owner.sameSquad(ally) || !sameLevel(ally)
                || owner.getDistanceSqToEntity(ally) > 144
                || !ally.canAssist(target)
                || !owner.canEntityBeSeen(ally)) continue;
            ally.setAttackTarget(target);
            if (++called == 2) return;
        }
    }

    private EntityOldEcho choosePatient(EntityPlayer target) {
        EntityOldEcho best = null;
        double score = 0;
        for (EntityOldEcho ally : neighbors(owner, 10)) {
            if (!owner.sameSquad(ally) || !sameLevel(ally)
                || ally.getKind() == EchoKind.DR11
                || ally.isSummonedEcho() && !owner.isSummonedEcho()
                || ally.getAttackTarget() != target
                || ally.squad.reservedUntil > owner.worldObj.getTotalWorldTime()
                || ally.squad.healLock > 0
                || ally.squad.healsReceived >= MAX_HEALS
                || owner.getDistanceSqToEntity(ally) > 100
                || !owner.canEntityBeSeen(ally)) continue;
            double missing = 1 - ally.getHealth() / ally.getMaxHealth();
            if (missing < .12) continue;
            double priority = missing + (front(ally.getKind()) ? .15 : 0);
            if (priority > score) {
                best = ally;
                score = priority;
            }
        }
        return best;
    }

    boolean finishHeal() {
        EntityOldEcho ally = patient;
        releasePatient();
        if (ally == null || !owner.sameSquad(ally)
            || !sameLevel(ally)
            || ally.getAttackTarget() != owner.getAttackTarget()
            || ally.squad.healLock > 0
            || ally.squad.healsReceived >= MAX_HEALS
            || owner.worldObj.getEntityByID(ally.getEntityId()) != ally
            || ally.getHealth() >= ally.getMaxHealth()
            || owner.getDistanceSqToEntity(ally) > 100
            || !owner.canEntityBeSeen(ally)) return false;
        float before = ally.getHealth();
        ally.heal(
            Math.min(
                ally.getKind()
                    .hasBossBar() ? 24 : 12,
                ally.getMaxHealth() * .18F));
        if (ally.getHealth() <= before) return false;
        ally.playSound("gtsr:entity.dr-11.healed", .76F, 1);
        ally.squad.healsReceived++;
        ally.squad.healLock = 120;
        return true;
    }

    private void releasePatient() {
        if (patient != null) patient.squad.reservedUntil = 0;
        patient = null;
    }

    boolean interruptHeal() {
        if (patient == null) return false;
        cancel();
        owner.skill(0, 0);
        return true;
    }

    void cancel() {
        screened = null;
        releasePatient();
        abilities.cancel();
    }

    boolean blocks(Entity attacker) {
        return abilities.blocks(attacker);
    }

    private boolean canScreen(EntityOldEcho ally, EntityPlayer target) {
        EchoKind kind = ally.getKind();
        return (kind == EchoKind.DR11 || kind == EchoKind.DI08 || kind == EchoKind.DR03 || kind == EchoKind.DR14)
            && owner.sameSquad(ally)
            && sameLevel(ally)
            && ally.getAttackTarget() == target
            && owner.getDistanceSqToEntity(ally) <= 100
            && owner.canEntityBeSeen(ally);
    }

    private void screen(EntityPlayer target) {
        if (screened == null && owner.ticksExisted < nextScreenCheck) return;
        if (screened != null && owner.worldObj.getEntityByID(screened.getEntityId()) == screened
            && canScreen(screened, target)) return;
        screened = null;
        nextScreenCheck = owner.ticksExisted + 40;
        for (EntityOldEcho ally : neighbors(owner, 10)) {
            if (!canScreen(ally, target)) continue;
            screened = ally;
            break;
        }
    }

    private void position(EntityPlayer target, double distance, double dx, double dz, double reach, boolean visible) {
        EchoKind kind = owner.getKind();
        int side = ((owner.getEntityId() + owner.getSkillAnnouncementSerial()) & 1) == 0 ? -1 : 1;
        double ux = distance < .01 ? side : dx / distance, uz = distance < .01 ? 0 : dz / distance;
        double spacing = 0, lateral = 0;
        if (visible) {
            if (front(kind)) {
                spacing = kind == EchoKind.DR09 ? 1.7 : 3;
                screen(target);
                if (screened != null) {
                    double ax = screened.posX - target.posX, az = screened.posZ - target.posZ;
                    double len = Math.max(.1, Math.sqrt(ax * ax + az * az));
                    ux = ax / len;
                    uz = az / len;
                }
            } else if (flank(kind)) {
                // Commit to a side while closing. Inside reach recover outwards, never orbit the victim indefinitely.
                lateral = side * Math.min(2.8, reach * .55);
                if (kind.flies()) spacing = reach * .57;
            } else {
                spacing = Math.min(13, reach * .68);
                lateral = side * (kind == EchoKind.DR14 || kind == EchoKind.DI08 ? 3 : 1.4);
            }
        }
        double x = target.posX + ux * spacing - uz * lateral, z = target.posZ + uz * spacing + ux * lateral;
        if (kind.flies()) {
            double y = target.posY + (kind == EchoKind.DR18 ? 1.5 : 1);
            owner.flyToward(x, y, z, Math.min(.36, Math.sqrt(owner.getDistanceSq(x, y, z)) * .1));
            return;
        }
        if (visible && owner.getDistanceSq(x, target.posY, z) < 1) {
            owner.getNavigator()
                .clearPathEntity();
            return;
        }
        if (!owner.getNavigator()
            .noPath() && Math.abs(goalX - x) + Math.abs(goalY - target.posY) + Math.abs(goalZ - z) < 1) return;
        goalX = x;
        goalY = target.posY;
        goalZ = z;
        if (!visible || !owner.getNavigator()
            .tryMoveToXYZ(x, target.posY, z, flank(kind) ? 1.18 : 1)) owner.getNavigator()
                .tryMoveToEntityLiving(target, 1);
    }

    void write(NBTTagCompound n) {
        if (healsReceived == 0) return;
        n.setInteger("echoMends", healsReceived);
        n.setInteger("echoMendLock", healLock);
    }

    void read(NBTTagCompound n) {
        healsReceived = Math.max(0, Math.min(MAX_HEALS, n.getInteger("echoMends")));
        healLock = Math.max(0, Math.min(120, n.getInteger("echoMendLock")));
    }
}
