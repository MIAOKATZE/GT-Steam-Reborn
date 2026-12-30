// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

/** Watch the same locked mark used by the cast. No packet-dependent input, sound or movement state. */
final class RoyalCue {

    private static EntitySilentKing caster;
    private static CombatGeometry mark;
    private static int serial, skill;

    private RoyalCue() {}

    static void clear() {
        caster = null;
        mark = null;
    }

    static void tick(Minecraft mc, EntitySilentKing king) {
        int slot = king == null ? 0 : king.getSkillId();
        if (king == null
            || slot != EntitySilentKing.SKILL_ECHO && slot != EntitySilentKing.SKILL_CROWN
                && slot != EntitySilentKing.SKILL_WELL
            || !king.isEntityAlive()
            || king.worldObj != mc.theWorld
            || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive()) {
            clear();
            return;
        }
        int id = king.getSkillAnnouncementSerial();
        if (caster == king && serial == id && skill == slot) return;
        caster = king;
        skill = slot;
        serial = id;
        double x = king.getGravityX(), z = king.getGravityZ();
        mark = RoyalTechniques.mark(skill, 0, x, king.getGravityY(), z, Math.atan2(z - king.posZ, x - king.posX), 0);
    }

    static double age(EntityPlayer p, int id, float partial) {
        return caster != null && p != null
            && id == skill
            && caster.worldObj == p.worldObj
            && p.isEntityAlive()
            && caster.isEntityAlive()
            && caster.getSkillId() == id
            && caster.getSkillAnnouncementSerial() == serial ? caster.getSkillTicks() + partial : -1;
    }

    static boolean inside(EntityPlayer p) {
        return mark.contains(p.posX, p.boundingBox.minY, p.posZ);
    }

    /** The camera relaxes as the well crosses the stage. Aim and movement retain their native inputs. */
    static float shift(EntityPlayer p, float partial) {
        if (caster == null) return 0;
        if (skill == EntitySilentKing.SKILL_WELL) {
            double t = age(p, skill, partial);
            if (t < 54 || t > 99 || !inside(p)) return 0;
            return (float) (.92 * BossRigMotion.smooth((t - 54) / 17) * (1 - BossRigMotion.smooth((t - 71) / 28)));
        }
        double remaining = EntitySilentKing.METEOR_IMPACT_TICKS - age(p, EntitySilentKing.SKILL_CROWN, partial);
        if (remaining < 0 || remaining > 10) return 0;
        double proximity = BattlePulse.proximity(mark, p.posX, p.boundingBox.minY, p.posZ);
        return (float) (1.35 * proximity * BossRigMotion.smooth(1 - remaining / 10));
    }
}
