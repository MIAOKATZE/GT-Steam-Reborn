// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The lifetime of a displaced surface is a cast, not the short impact packet at each beat. */
@SideOnly(Side.CLIENT)
final class BattlefieldScenes {

    private final Map<UUID, Scene> casts = new LinkedHashMap<>();
    private final RuinBatch batch = new RuinBatch();

    boolean empty() {
        return casts.isEmpty();
    }

    void clear() {
        casts.clear();
        batch.clear();
    }

    /** MiaoBlock samples hold atlas icons. Rebuild them through the normal probe budget, without replaying cues. */
    void reload(WorldClient world) {
        Scene[] live = casts.values()
            .toArray(new Scene[0]);
        clear();
        for (Scene old : live) {
            Entity boss = world.getEntityByID(old.id);
            if (boss != null && old.uuid.equals(boss.getUniqueID())) receive(boss, old.signal);
        }
    }

    void receive(Entity entity, CombatEffects.Signal s) {
        Scene old = casts.get(s.source);
        if (old != null && old.skill == s.skill && old.serial == s.sequence / 32) {
            if (s.stage == 2 && old.skill != EntitySilentKing.SKILL_VERDICT) casts.remove(s.source);
            return;
        }
        if (s.stage > 1 || old == null && casts.size() >= 8) return;
        Scene scene;
        if (entity instanceof EntitySilentKing && s.skill == EntitySilentKing.SKILL_VERDICT) {
            scene = new VerdictScene(s);
        } else if (entity instanceof EntityOldEcho echo && s.geometry.shape == CombatGeometry.LINE) {
            if (echo.getKind() == EchoKind.DO01 && s.skill == CourtClock.FOLD) scene = new CreaseScene(s);
            else if (echo.getKind() == EchoKind.DC02 && s.skill == FoundryClock.SUNDER) scene = new SunderScene(s);
            else return;
        } else return;
        casts.put(s.source, scene);
    }

    int tick(Minecraft mc, int budget) {
        int used = 0;
        Iterator<Scene> it = casts.values()
            .iterator();
        while (it.hasNext()) {
            Scene scene = it.next();
            Entity entity = mc.theWorld.getEntityByID(scene.id);
            if (entity == null || entity.isDead
                || !scene.uuid.equals(entity.getUniqueID())
                || mc.thePlayer.getDistanceSqToEntity(entity) > CombatEffects.RANGE_SQUARED
                || !scene.sync(entity)) {
                it.remove();
                continue;
            }
            if (scene.tick >= 0 && used < budget) used += scene.probe(mc.theWorld, budget - used);
        }
        return used;
    }

    RuinBatch render(Minecraft mc, double ox, double oy, double oz, float partial) {
        batch.prepare(mc, ox, oy, oz, partial);
        try {
            for (Scene scene : casts.values()) {
                if (scene.tick < 0) continue;
                batch.frame(scene);
                if (!batch.full()) scene.draw(batch, scene.tick + partial);
            }
        } finally {
            batch.finish();
        }
        return batch;
    }

    abstract static class Scene {

        final int id, skill, serial;
        final UUID uuid;
        final CombatGeometry geometry;
        final CombatEffects.Signal signal;
        private int waiting;
        int tick = -1;
        double x, y, z, ux, uz, fx, fz;

        Scene(CombatEffects.Signal s) {
            signal = s;
            id = s.entity;
            skill = s.skill;
            serial = s.sequence / 32;
            uuid = s.source;
            geometry = s.geometry;
        }

        final boolean sync(Entity e) {
            int current, age;
            if (e instanceof EntitySilentKing king) {
                current = king.getSkillId();
                age = king.getSkillTicks();
            } else if (e instanceof EntityOldEcho echo) {
                current = echo.getSkillId();
                age = echo.getSkillTicks();
            } else return false;
            // A custom packet can precede the entity watcher update. Do not snapshot a previous anchor.
            if (current != skill) return tick < 0 && ++waiting < 12;
            if (tick < 0) orient(e);
            if (age < tick || age > 320) return false;
            tick = age;
            return true;
        }

        void orient(Entity e) {
            x = geometry.x;
            y = geometry.y;
            z = geometry.z;
            axis(geometry.tx - x, geometry.tz - z);
        }

        final void axis(double dx, double dz) {
            double length = Math.hypot(dx, dz);
            fx = length > .001 ? dx / length : 0;
            fz = length > .001 ? dz / length : 1;
            ux = fz;
            uz = -fx;
        }

        final BlockMotionSample sample(WorldClient world, double across, double along) {
            int bx = (int) Math.floor(x + across * ux + along * fx);
            int bz = (int) Math.floor(z + across * uz + along * fz);
            BlockMotionSample tile = BlockMotionSample.capture(world, bx, y + .01, bz);
            return tile != null && tile.boxCount() == 1 && Math.abs(tile.top - y) < .55 ? tile : null;
        }

        abstract int probe(WorldClient world, int budget);

        abstract void draw(RuinBatch batch, double time);

        static double unit(double t, double start, double end) {
            return Math.max(0, Math.min(1, (t - start) / (end - start)));
        }

        static double smooth(double t, double start, double end) {
            double a = unit(t, start, end);
            return a * a * (3 - 2 * a);
        }

        static double arc(double t, double start, double end) {
            return Math.sin(Math.PI * unit(t, start, end));
        }
    }
}
