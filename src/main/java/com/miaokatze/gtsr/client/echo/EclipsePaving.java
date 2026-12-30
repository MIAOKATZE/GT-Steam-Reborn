// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.Arrays;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** The observer uproots contiguous rows of the actual world grid. Never edit blocks or load chunks. */
final class EclipsePaving extends BattlefieldScenes.Scene {

    private static final int ID = ObserverClock.ECLIPSE;
    private static final int SIDE = 2 * (int) ObserverPattern.ringOuter(ID, 2) + 1, CELLS = SIDE * SIDE;
    private static final int SWEEP = ObserverClock.contact(ID, 0), FIRST = ObserverClock.contact(ID, 1),
        SECOND = ObserverClock.contact(ID, 2), LIFE = 13;
    private static final double HALF = Math.toRadians(ObserverPattern.HALF_LEAF);
    private final BlockMotionSample[] tiles = new BlockMotionSample[CELLS];
    private final int[] order = new int[3 * CELLS];
    private int size, first, cursor;

    EclipsePaving(CombatEffects.Signal signal) {
        super(signal);
    }

    @Override
    void orient(Entity e) {
        super.orient(e);
        double aim = Math.atan2(fx, fz);
        // Orient the boxes like their source blocks. Only the damage mask turns with the cast.
        axis(0, 1);
        double left = Math.floor(x) + .5 - x - SIDE / 2;
        double back = Math.floor(z) + .5 - z - SIDE / 2;
        for (int cell = 0; cell < CELLS; cell++) {
            double dx = left + cell % SIDE, dz = back + cell / SIDE;
            double radius = Math.sqrt(dx * dx + dz * dz);
            if (radius < 4 || radius > SIDE / 2) continue;
            double angle = Math.IEEEremainder(Math.atan2(dx, dz) - aim, Math.PI / 4);
            for (int beat = 0; beat <= 2; beat++) {
                double at = arrival(beat, radius, angle);
                // Index by sixteenths of a tick, then cell. Two hits can reuse the same atlas sample.
                if (at >= 0) order[size++] = (int) (at * 16 + .5) * CELLS + cell;
            }
        }
        Arrays.sort(order, 0, size);
    }

    static double arrival(int beat, double radius, double angle) {
        if (beat == 0) {
            // Follow the leading edge. Leave room for the corners of a block beside each open corridor.
            double start = ObserverPattern.outer(SWEEP) - ObserverPattern.DEPTH + .8;
            int lock = ObserverClock.through(ID, 0);
            double progress = (start - radius) / (ObserverPattern.outer(SWEEP) - ObserverPattern.outer(lock));
            if (progress < 0 || progress > 1 || (HALF - Math.abs(angle)) * radius < .76) return -1;
            return SWEEP + progress * (lock - SWEEP);
        }
        double inner = ObserverPattern.ringInner(ID, beat), outer = ObserverPattern.ringOuter(ID, beat);
        double row = 4 * (beat == 1 ? outer - radius : radius - inner) / (outer - inner);
        // Four banks of paving. The broken strips between them reveal the expanding fault line.
        if (row < 0 || row >= 4 || Math.abs(row - Math.floor(row) - .5) > .32) return -1;
        return ObserverClock.contact(ID, beat) + 2 * row;
    }

    private double start(int i) {
        return (order[i] / CELLS) / 16.;
    }

    @Override
    int probe(WorldClient world, int budget) {
        while (first < size && tick >= start(first) + LIFE) first++;
        cursor = Math.max(cursor, first);
        int used = 0;
        while (cursor < size && used < budget) {
            int cell = order[cursor++] % CELLS;
            if (tiles[cell] != null) continue;
            double dx = Math.floor(x) + .5 - x + cell % SIDE - SIDE / 2;
            double dz = Math.floor(z) + .5 - z + cell / SIDE - SIDE / 2;
            tiles[cell] = sample(world, dx, dz);
            used++;
        }
        return used;
    }

    @Override
    void draw(RuinBatch b, double time) {
        for (int i = first; i < cursor && start(i) <= time; i++) {
            int cell = order[i] % CELLS;
            BlockMotionSample tile = tiles[cell];
            if (tile == null || b.detail == 2 && (cell & 1) != 0) continue;
            double at = start(i), age = (time - at) / LIFE;
            double force = MiaoBlockMotion.pulse(age);
            if (force < .01) continue;
            double dx = tile.centerX - x, dz = tile.centerZ - z;
            double r = Math.sqrt(dx * dx + dz * dz);
            double nx = dx / r, nz = dz / r;
            // Wide banks curl with the wave. A few broken teeth leave the crest above neighbouring slabs.
            double tooth = ((cell * 48271 ^ cell * 79 >>> 3) & 31) / 31.;
            boolean slam = at >= FIRST;
            double height = slam ? 2.05 + 2.35 * tooth : 1.24 + 1.47 * tooth;
            double kick = (at >= SECOND ? 1 : -1) * force;
            double travel = (slam ? 1.14 : .68) * kick;
            double tilt = (.55 + .81 * tooth) * kick;
            b.transform.translation(dx + nx * travel, tile.top - y - .47 + height * force, dz + nz * travel)
                .rotate(tilt, nz, 0, -nx);
            b.box(RuinBatch.Skin.PAVING, tile, .98, .93, .98, .93 + .12 * tooth, force * (slam ? .52 : .28));
        }
    }
}
