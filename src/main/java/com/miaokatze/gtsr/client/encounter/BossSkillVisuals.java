// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** Cast counters drive short particle bursts. The title reads the current action even between announcements. */
public final class BossSkillVisuals {

    private static WorldClient world;
    private static final Map<UUID, Casts> casts = new HashMap<>();

    private static final class Casts {

        final int[] kingCounters = new int[7];
        final int[] remaining = new int[8];
        int serial, active;
        boolean seen;

        void pulse(int id) {
            if (id >= 1 && id <= remaining.length) remaining[id - 1] = 24;
        }
    }

    private BossSkillVisuals() {}

    public static void clear() {
        world = null;
        casts.clear();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (world != mc.theWorld) {
            casts.clear();
            world = mc.theWorld;
        }
        if (world == null || mc.thePlayer == null) {
            clear();
            return;
        }
        if (mc.isGamePaused()) return;
        for (Casts c : casts.values()) c.seen = false;
        for (Object object : world.loadedEntityList) {
            if (!(object instanceof Entity)) continue;
            Entity e = (Entity) object;
            boolean king = e instanceof EntitySilentKing;
            if (!king && !(e instanceof EntityOldEcho && ((EntityOldEcho) e).getKind()
                .hasBossBar())) continue;
            if (e.isDead || mc.thePlayer.getDistanceSqToEntity(e) > 128 * 128) continue;
            boolean active = king ? ((EntitySilentKing) e).getEncounterState() == 2
                : ((EntityOldEcho) e).getEncounterState() == EntityOldEcho.COMBAT;
            if (!active) continue;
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
        int primary = 0, secondary = 0;
        if (entity instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) entity;
            if (king.getLockTicks() == 0) {
                primary = king.getSkillId();
                if (king.getMeteorTicks() >= 0) secondary = EntitySilentKing.SKILL_CROWN;
            }
        } else if (entity instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) entity;
            if (echo.getPhaseLockTicks() == 0) {
                primary = echo.getSkillId();
                if (echo.hasReinforcedBones()) secondary = 8;
            }
        }
        return heading(code, name, primary, secondary);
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
        if (name.equals(key)) name = StatCollector.translateToLocal("echo.warning." + code);
        return "  §7·  §f§l" + name + "§r";
    }

}
