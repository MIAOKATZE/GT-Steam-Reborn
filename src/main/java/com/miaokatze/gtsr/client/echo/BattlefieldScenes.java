// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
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
        return casts.isEmpty() && !HiveScene.hasLights();
    }

    void clear() {
        casts.clear();
        HiveScene.clearLights();
        batch.clear();
    }

    /** MiaoBlock samples hold atlas icons. Rebuild them through the normal probe budget, without replaying cues. */
    void reload(WorldClient world) {
        Scene[] live = casts.values()
            .toArray(new Scene[0]);
        clear();
        for (Scene old : live) {
            Entity boss = world.getEntityByID(old.id);
            if (boss == null || !old.uuid.equals(boss.getUniqueID())) continue;
            if (old instanceof HiveScene hive) {
                // Each lane has its own confirmation and cancellation. The first signal cannot recreate them.
                hive.reload();
                casts.put(hive.uuid, hive);
            } else receive(boss, old.signal);
        }
    }

    void receive(Entity entity, CombatEffects.Signal s) {
        if (entity instanceof EntitySilentKing king && s.skill == EntitySilentKing.SKILL_SEAL) king.receiveNail(s);
        Scene old = casts.get(s.source);
        if (old != null && old.skill == s.skill && old.serial == s.sequence / 32) {
            if (old instanceof HiveScene hive) hive.receive(s);
            else if (s.stage == 2 && !(old instanceof VerdictScene)) casts.remove(s.source);
            return;
        }
        if (s.stage > 1 || old == null && casts.size() >= 8) return;
        Scene scene;
        if (entity instanceof EntitySilentKing) {
            if (s.skill == EntitySilentKing.SKILL_VERDICT) scene = new VerdictScene(s);
            else if (s.skill > 0 && s.skill != EntitySilentKing.SKILL_THRONE) scene = new RoyalScene(s);
            else return;
        } else if (entity instanceof EntityOldEcho echo) {
            EchoKind kind = echo.getKind();
            if (kind == EchoKind.DC08 && HiveScene.accepts(s.skill)) scene = new HiveScene(s);
            else if (kind == EchoKind.DO02 && s.skill == ObserverClock.ECLIPSE) scene = new EclipsePaving(s);
            else if (kind == EchoKind.DO02 && ObserverClock.terrain(s.skill)) scene = new ObserverScene(s);
            else if (kind == EchoKind.DC02 && s.skill >= 3 && s.skill <= 10) scene = new FoundryScene(s);
            else if (s.geometry.shape != CombatGeometry.LINE) return;
            else if (kind == EchoKind.DO01 && s.skill == CourtClock.FOLD) scene = new CreaseScene(s);
            else if (kind == EchoKind.DO01 && s.skill > 0 && s.skill != CourtClock.STASIS) scene = new CourtScene(s);
            else if (kind == EchoKind.DC02 && s.skill == FoundryClock.SUNDER) scene = new SunderScene(s);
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
                if (!batch.full()) scene.draw(batch, scene.tick + scene.tickStep * partial);
            }
        } finally {
            batch.finish();
        }
        for (Scene scene : casts.values()) {
            if (scene.tick < 0) continue;
            if (scene instanceof RoyalScene royal) royal.ink(mc, ox, oy, oz, partial);
            else if (scene instanceof CourtScene court) court.lights(mc, ox, oy, oz, partial);
            else if (scene instanceof FoundryScene foundry) foundry.plume(mc, ox, oy, oz, partial);
            else if (scene instanceof SunderScene sunder) sunder.heat(mc, ox, oy, oz, partial);
        }
        if (HiveScene.hasLights()) HiveScene.lights(mc, ox, oy, oz, partial);
        return batch;
    }

    abstract static class Scene {

        final int id, skill, serial;
        final UUID uuid;
        final CombatGeometry geometry;
        final CombatEffects.Signal signal;
        private int waiting;
        int tick = -1;
        float tickStep = 1;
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
                if (this instanceof CourtScene || this instanceof CreaseScene) tickStep = echo.courtPartial(1);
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
