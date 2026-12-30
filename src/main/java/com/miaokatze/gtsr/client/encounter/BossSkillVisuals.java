// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossReadout;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** Cast counters drive short particle bursts. The title reads the current action even between announcements. */
public final class BossSkillVisuals {

    private static WorldClient world;
    private static EntityOldEcho nearest;
    private static EntitySilentKing nearestKing;
    private static final Map<UUID, Casts> casts = new HashMap<>();

    private static final class Casts {

        final int[] kingCounters = new int[EntitySilentKing.CAST_SLOTS];
        final int[] remaining = new int[EntitySilentKing.CAST_SLOTS];
        int serial, active;
        boolean seen;

        void pulse(int id) {
            if (id >= 1 && id <= remaining.length) remaining[id - 1] = 24;
        }
    }

    private BossSkillVisuals() {}

    public static void clear() {
        world = null;
        clearTargets();
        casts.clear();
    }

    private static void clearTargets() {
        nearest = null;
        nearestKing = null;
        CubeRuneParticle.clearTargets();
    }

    static EntitySilentKing king(Minecraft mc) {
        return nearestKing != null && nearestKing.worldObj == mc.theWorld && !nearestKing.isDead ? nearestKing : null;
    }

    static EntityOldEcho nearest(Minecraft mc) {
        return nearest != null && nearest.worldObj == mc.theWorld && nearest.isEntityAlive() ? nearest : null;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (world != mc.theWorld) {
            clear();
            world = mc.theWorld;
        }
        if (world == null || mc.thePlayer == null) {
            clear();
            return;
        }
        if (mc.isGamePaused()) return;
        clearTargets();
        double closest = Double.MAX_VALUE, closestKing = 55 * 55;
        for (Casts c : casts.values()) c.seen = false;
        for (Object object : world.loadedEntityList) {
            if (!(object instanceof EntityEncounterBase e) || e.isDead) continue;
            CubeRuneParticle.collect(e);
            boolean king = e instanceof EntitySilentKing;
            if (!king && !(e instanceof EntityOldEcho)) continue;
            double distance = mc.thePlayer.getDistanceSqToEntity(e);
            // The HUD also covers awakening, before the first active cast or site packet.
            if (e instanceof EntitySilentKing candidate && distance < closestKing
                && world.provider instanceof WorldProviderProsperityRuins
                && !candidate.awaitingChallenge()
                && candidate.getEncounterState() != EntitySilentKing.DEFEATED) {
                nearestKing = candidate;
                closestKing = distance;
            }
            if (!e.isEntityAlive() || distance > 128 * 128) continue;
            if (king) {
                if (((EntitySilentKing) e).getEncounterState() != EntitySilentKing.ACTIVE) continue;
            } else {
                EntityOldEcho echo = (EntityOldEcho) e;
                if (echo.getEncounterState() != EntityOldEcho.COMBAT || echo.isApparition()
                    || !echo.isCourtBattle() && !echo.getKind()
                        .hasBossBar())
                    continue;
                // Reuse this tick's scan. A closer minor encounter cannot hide a final boss or the player's hit count.
                boolean inRange = echo.isCourtBattle() ? distance <= 112 * 112 : distance < 64 * 64;
                if (inRange && (nearest == null
                    || (echo.isFinalBattle() == nearest.isFinalBattle() ? distance < closest : echo.isFinalBattle()))) {
                    nearest = echo;
                    closest = distance;
                }
            }
            Casts c = casts.get(e.getUniqueID());
            boolean fresh = c == null;
            if (fresh) {
                if (casts.size() >= 32) continue;
                c = new Casts();
                casts.put(e.getUniqueID(), c);
            }
            c.seen = true;
            int skill = king ? ((EntitySilentKing) e).getSkillId() : ((EntityOldEcho) e).getSkillId();
            boolean meteor = king && ((EntitySilentKing) e).getMeteorTicks() >= 0;
            boolean shifting = king ? ((EntitySilentKing) e).getLockTicks() > 0
                : ((EntityOldEcho) e).getPhaseLockTicks() > 0;
            if (shifting) Arrays.fill(c.remaining, 0);
            else {
                for (int i = 0; i < c.remaining.length; i++) if (c.remaining[i] > 0) c.remaining[i]--;
                if (skill != c.active) c.pulse(skill);
            }
            c.active = skill;
            if (e instanceof EntityOldEcho && ((EntityOldEcho) e).hasReinforcedBones()) {
                // Watched duration keeps this armor shell alive for the full server immunity window.
                for (int i = 0; i < 4; i++) {
                    double angle = e.ticksExisted * .14 + i * Math.PI / 2;
                    world.spawnParticle(
                        "crit",
                        e.posX + Math.cos(angle) * (e.width * .65),
                        e.posY + e.height * (.25 + i * .16),
                        e.posZ + Math.sin(angle) * (e.width * .65),
                        0,
                        .025,
                        0);
                }
            }
            if (king) {
                EntitySilentKing k = (EntitySilentKing) e;
                for (int i = 0; i < c.kingCounters.length; i++) {
                    int counter = k.getSkillCastSerial(i + 1);
                    if (!fresh && !shifting && counter != c.kingCounters[i]) c.pulse(i + 1);
                    c.kingCounters[i] = counter;
                }
                if (fresh && !shifting && meteor) c.pulse(EntitySilentKing.SKILL_CROWN);
            } else {
                EntityOldEcho echo = (EntityOldEcho) e;
                int serial = echo.getSkillAnnouncementSerial();
                if (!fresh && !shifting && serial != c.serial) c.pulse(echo.getAnnouncedSkill());
                c.serial = serial;
            }
        }
        Iterator<Casts> it = casts.values()
            .iterator();
        while (it.hasNext()) if (!it.next().seen) it.remove();
    }

    public static int recentMask(Entity entity) {
        Casts c = casts.get(entity.getUniqueID());
        int mask = 0;
        if (c != null) for (int i = 0; i < c.remaining.length; i++) if (c.remaining[i] > 0) mask |= 1 << i;
        return mask;
    }

    static String title(Entity entity, String code, String name) {
        return heading(code, name, BossReadout.primary(entity), BossReadout.secondary(entity));
    }

    static String heading(String code, String name, int primary, int secondary) {
        String title = "§l" + name + "§r";
        if (primary > 0) title += label(code, primary);
        if (secondary > 0 && secondary != primary) title += label(code, secondary);
        return title;
    }

    private static String label(String code, int skill) {
        String key = "echo.skill." + code + "." + skill;
        String name = StatCollector.translateToLocal(key);
        if (name.equals(key)) return "";
        return "  §7·  §f§l" + name + "§r";
    }

}
