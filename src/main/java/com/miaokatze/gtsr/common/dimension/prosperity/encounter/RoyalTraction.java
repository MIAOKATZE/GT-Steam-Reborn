// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;

/** A short horizontal drift added to walking. No input capture, velocity impulse or change of facing. */
public final class RoyalTraction {

    private final EntitySilentKing king;
    private final EntityPlayer actor;
    private final int slot, serial, start, end;
    private final CombatGeometry field;
    private final Battlefield court;
    private final double dx, dz, stride, forwardX, forwardZ, sourceX, sourceZ;
    private int lastTick = -1;
    private double left = 4;

    private RoyalTraction(EntityPlayer p, EntitySilentKing k, int skill, int time, boolean deck) {
        actor = p;
        king = k;
        slot = skill;
        serial = k.getSkillAnnouncementSerial();
        start = time;
        end = RoyalTechniques.end(slot, 0);
        stride = 4D / (end - RoyalTechniques.impact(slot, 0) + 1);
        double x = k.getGravityX(), z = k.getGravityZ();
        double heading = x == k.posX && z == k.posZ ? Math.toRadians(k.getHomeYaw() + 90)
            : Math.atan2(z - k.posZ, x - k.posX);
        forwardX = Math.cos(heading);
        forwardZ = Math.sin(heading);
        sourceX = king.posX + RoyalTechniques.wellX(king.getHomeYaw());
        sourceZ = king.posZ + RoyalTechniques.wellZ(king.getHomeYaw());
        boolean outward = slot == EntitySilentKing.SKILL_SHOCK;
        double vx = outward ? p.posX - k.posX : -forwardZ;
        double vz = outward ? p.posZ - k.posZ : forwardX;
        double norm = Math.max(.001, Math.hypot(vx, vz));
        dx = vx / norm;
        dz = vz / norm;
        if (k.worldObj.isRemote) {
            court = new Battlefield(k.posX, k.posY, k.posZ, deck ? Battlefield.THRONE : Battlefield.LEGACY_COURT);
            field = RoyalTechniques.mark(slot, 0, x, k.getGravityY(), z, heading, time);
        } else {
            court = null;
            field = null;
        }
    }

    static RoyalTraction start(EntityPlayer p, EntitySilentKing k, int slot, int tick) {
        RoyalTraction motion = new RoyalTraction(p, k, slot, tick, false);
        if (p instanceof EntityPlayerMP mp && mp.playerNetServerHandler != null)
            CombatEffects.gravityDrift(k, mp, slot, tick);
        return motion;
    }

    public static RoyalTraction local(EntityPlayer p, EntitySilentKing k, CombatEffects.GravitySignal signal) {
        if (!p.worldObj.isRemote || k.getSkillAnnouncementSerial() != signal.sequence
            || k.getSkillId() != signal.drift
            || !RoyalTechniques.drift(signal.drift)) return null;
        return new RoyalTraction(p, k, signal.drift, signal.start, signal.deck);
    }

    public boolean current(EntityPlayer p) {
        return actor == p && p != null
            && p.worldObj == king.worldObj
            && king.isEntityAlive()
            && king.worldObj.getEntityByID(king.getEntityId()) == king
            && king.getSkillId() == slot
            && king.getSkillAnnouncementSerial() == serial
            && king.getSkillTicks() <= end
            && Battlefield.eligible(king.worldObj, p);
    }

    /** Called before ordinary client travel. The same tick cannot run twice, even on a clock correction. */
    public void predict(EntityPlayer p) {
        if (!current(p)) return;
        int tick = king.getSkillTicks();
        if (tick < start || tick <= lastTick) return;
        lastTick = tick;
        if (p.ridingEntity != null) return;
        if (slot != EntitySilentKing.SKILL_SHOCK && (!field.contains(p.posX, p.boundingBox.minY, p.posZ)
            || !field.sharesFloor(p.worldObj, p.posX, p.boundingBox.minY, p.posZ))) return;
        apply(tick);
    }

    void apply(int tick) {
        if (actor.ridingEntity != null) return;
        if (slot == EntitySilentKing.SKILL_WELL) {
            orbit(tick);
            return;
        }
        if (left <= 0) return;
        double step = Math.min(left, stride);
        left = slide(dx * step, dz * step) ? left - step : 0;
    }

    /** A horizontal, moving centre. Radial pull stays below walking speed and softens near the core. */
    private void orbit(int tick) {
        double f = Math.max(0, Math.min(1, (tick - 54) / 24D));
        f = f * f * (3 - 2 * f);
        double x = sourceX * (1 - f) + (king.getGravityX() - forwardZ * 5.5 - forwardX) * f - actor.posX;
        double z = sourceZ * (1 - f) + (king.getGravityZ() + forwardX * 5.5 - forwardZ) * f - actor.posZ;
        double pull = Math.min(1, (138 - tick) / 10D) / Math.max(2.2, Math.hypot(x, z));
        slide((x * .077 + z * .046) * pull, (z * .077 - x * .046) * pull);
    }

    private boolean inside(double x, double z) {
        double y = actor.boundingBox.minY;
        return court == null ? king.battlefieldContains(x, y, z) : court.contains(x, y, z);
    }

    /** Clip at the court edge and the first real obstacle. Never add momentum to carry a player beyond it. */
    private boolean slide(double x, double z) {
        EntityPlayer p = actor;
        if (!inside(p.posX, p.posZ)) return false;
        double fraction = 1;
        if (!inside(p.posX + x, p.posZ + z)) {
            double outside = 1;
            fraction = 0;
            for (int i = 0; i < 12; i++) {
                double mid = (outside + fraction) * .5;
                if (inside(p.posX + x * mid, p.posZ + z * mid)) fraction = mid;
                else outside = mid;
            }
        }
        AxisAlignedBB b = p.boundingBox;
        AxisAlignedBB swept = b.addCoord(x * fraction, 0, z * fraction);
        if (!EchoCombatProjectile.loaded(p.worldObj, swept.minX, swept.minZ, swept.maxX, swept.maxZ)) return false;
        for (AxisAlignedBB box : p.worldObj.getCollidingBoundingBoxes(p, swept)) {
            // Swept AABB in the actual direction. A blocked diagonal must not slide along the wall.
            double enter = 0, leave = fraction;
            if (x != 0) {
                enter = Math.max(enter, (x > 0 ? box.minX - b.maxX : box.maxX - b.minX) / x);
                leave = Math.min(leave, (x > 0 ? box.maxX - b.minX : box.minX - b.maxX) / x);
            }
            if (z != 0) {
                enter = Math.max(enter, (z > 0 ? box.minZ - b.maxZ : box.maxZ - b.minZ) / z);
                leave = Math.min(leave, (z > 0 ? box.maxZ - b.minZ : box.minZ - b.maxZ) / z);
            }
            if (leave > enter) fraction = enter;
        }
        if (fraction * Math.hypot(x, z) < 1.e-5) return false;
        // A connected player reports the drift in vanilla C03 alongside the real movement input.
        // Do not apply a second translation on the server, or send S08 teleports resetting the player's aim.
        if (!(p instanceof EntityPlayerMP mp) || mp.playerNetServerHandler == null)
            p.setPosition(p.posX + x * fraction, p.posY, p.posZ + z * fraction);
        return fraction == 1;
    }
}
