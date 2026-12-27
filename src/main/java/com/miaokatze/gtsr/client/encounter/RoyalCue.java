// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;

/** Read the existing court packets. A single cast may have four footprints and a concurrent falling star. */
public final class RoyalCue {

    private static final ResourceLocation BREACH = new ResourceLocation("gtsr", "king.silence.breach");
    private static EntitySilentKing caster;
    private static CombatGeometry field, star;
    private static double orbit = Math.PI;
    private static int cast = -1, direction;
    private static boolean heard;
    private static float prior, quiet;

    private RoyalCue() {}

    public static double heading(EntitySilentKing king) {
        return king == caster ? orbit : Math.PI;
    }

    public static int side(EntitySilentKing king) {
        return king == caster ? direction : 0;
    }

    static int aisle(int sequence) {
        return ((sequence / 32 + (sequence & 31) / 4) & 1) == 0 ? 1 : -1;
    }

    static double firstAngle(double radians, int beat, boolean reverse) {
        return radians - (reverse ? -1 : 1) * beat * Math.PI / 2;
    }

    static void clear() {
        caster = null;
        field = star = null;
        orbit = Math.PI;
        cast = -1;
        direction = 0;
        heard = false;
        prior = quiet = 0;
    }

    public static void receive(Minecraft mc, CombatEffects.Signal s) {
        if (mc.theWorld == null || !(mc.theWorld.getEntityByID(s.entity) instanceof EntitySilentKing king)) return;
        if (s.stage == 2) {
            if (king != caster) return;
            if (s.skill == EntitySilentKing.SKILL_CROWN) star = null;
            else if (s.sequence / 32 == cast) {
                field = null;
                direction = 0;
                orbit = Math.PI;
                heard = false;
            }
            return;
        }
        if (s.stage != 0) return;
        if (caster != king) {
            clear();
            caster = king;
        }
        CombatGeometry g = s.geometry;
        if (s.skill == EntitySilentKing.SKILL_CROWN) {
            star = g;
            return;
        }
        if (s.sequence / 32 != cast) {
            cast = s.sequence / 32;
            direction = 0;
            orbit = Math.PI;
            heard = false;
            field = null;
        }
        if (s.skill == EntitySilentKing.SKILL_ORBIT && g.shape == CombatGeometry.POINT) {
            orbit = firstAngle(
                Math.atan2(g.z - king.posZ, g.x - king.posX),
                (s.sequence & 31) / 4,
                king.getCombatPhase() == 4);
        } else if (s.skill == EntitySilentKing.SKILL_EDICT) direction = aisle(s.sequence);
        else if (s.skill == EntitySilentKing.SKILL_PULSE) {
            field = g;
            heard = false;
        }
    }

    static void listen(PlaySoundEvent17 event) {
        if (field != null && event.result != null && BREACH.equals(event.result.getPositionedSoundLocation()))
            heard = true;
    }

    static boolean heard() {
        return heard && field != null;
    }

    static float silence(float partial) {
        return prior + (quiet - prior) * partial;
    }

    static void tick(Minecraft mc, EntitySilentKing king) {
        if (caster == null) return;
        if (king != caster || mc.thePlayer == null || !mc.thePlayer.isEntityAlive() || !caster.isEntityAlive()) {
            clear();
            return;
        }
        if (mc.isGamePaused()) return;
        prior = quiet;
        if (king.getMeteorTicks() < 0) star = null;
        if (king.getSkillId() != EntitySilentKing.SKILL_PULSE || field == null) {
            quiet = Math.max(0, quiet - .18F);
            return;
        }
        EntityPlayer p = mc.thePlayer;
        int t = king.getSkillTicks();
        int remaining = RoyalSilence.contact(field.inner > 0 ? 0 : 1) - t;
        boolean inside = remaining > 0 && remaining <= RoyalSilence.LISTEN
            && field.contains(p.posX, p.boundingBox.minY, p.posZ);
        quiet = inside ? Math.min(quiet + .24F, (float) RoyalSilence.hush(RoyalSilence.LISTEN + 1 - remaining))
            : Math.max(0, quiet - .18F);
    }

    /** The approaching shadow draws breath over the last half-second only. */
    static float approach(EntityPlayer p, float partial) {
        if (star == null || caster == null || caster.getMeteorTicks() < 0) return 0;
        double remaining = EntitySilentKing.METEOR_IMPACT_TICKS - caster.getMeteorTicks() - partial;
        if (remaining < 0 || remaining > 10) return 0;
        double proximity = BattlePulse.proximity(star, p.posX, p.boundingBox.minY, p.posZ);
        return (float) (proximity * BossRigMotion.smooth(1 - remaining / 10));
    }
}
