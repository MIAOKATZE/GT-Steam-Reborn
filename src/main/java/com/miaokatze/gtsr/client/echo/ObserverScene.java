// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** Lift the sampled paving at a blade or mirror strike, and at each returning ring. */
final class ObserverScene extends BattlefieldScenes.Scene {

    private static final int DISK = 28, SWEEP = 8 * 18, RING = 32, ROW = ObserverPattern.COLUMNS * 4;
    private final BlockMotionSample[] tiles;
    private final double[] across, along, bearing, edge;
    private int cursor;

    ObserverScene(CombatEffects.Signal signal) {
        super(signal);
        int beats = ObserverClock.count(skill, 4);
        int first = skill == ObserverClock.EXPOSURE ? DISK : SWEEP;
        int count = skill == ObserverClock.VOLLEY ? beats * ROW : first + (beats - 1) * RING;
        tiles = new BlockMotionSample[count];
        across = new double[count];
        along = new double[count];
        bearing = new double[count];
        edge = new double[count];
        int at = ObserverClock.contact(skill, 0);
        for (int i = 0; i < count; i++) {
            if (skill == ObserverClock.VOLLEY) {
                int row = i / ROW, side = (i & 1) == 0 ? 1 : -1;
                across[i] = ObserverPattern.column(row, i / 4 % ObserverPattern.COLUMNS)
                    + side * (ObserverPattern.HALF_WIDTH - .18);
                along[i] = (i % 4 < 2 ? 1 : -1) * ObserverPattern.HALF_LENGTH * .68;
                bearing[i] = side * Math.PI / 2;
                edge[i] = ObserverClock.contact(skill, row);
            } else {
                double radius, angle;
                if (i >= first) {
                    int j = (i - first) % RING;
                    int beat = 1 + (i - first) / RING;
                    if (skill == ObserverClock.ECLIPSE) {
                        // Four staggered rows follow the fracture. Keep edge[] sorted for late trackers.
                        int row = j / 8;
                        double inner = ObserverPattern.ringInner(skill, beat);
                        double span = ObserverPattern.ringOuter(skill, beat) - inner;
                        radius = inner + span * (beat == 1 ? 3.5 - row : row + .5) / 4;
                        angle = (j % 8) * Math.PI / 4 + (row % 2 == 0 ? -.11 : .11);
                        edge[i] = ObserverClock.contact(skill, beat) + 1 + 2 * row;
                    } else {
                        radius = j % 4 == 0 ? ObserverPattern.ringInner(skill, beat) + .36
                            : ObserverPattern.ringOuter(skill, beat) - .36;
                        angle = j * Math.PI * 2 / RING;
                        edge[i] = ObserverClock.contact(skill, beat);
                    }
                } else if (skill == ObserverClock.ECLIPSE) {
                    edge[i] = at + (i / 8) * (ObserverClock.through(skill, 0) - at) / (SWEEP / 8 - 1D);
                    radius = ObserverPattern.outer(edge[i]) - ObserverPattern.DEPTH + .74;
                    angle = (i % 8) * Math.PI / 4 + (i / 8 % 3 - 1) * .15;
                } else {
                    edge[i] = at;
                    radius = ObserverPattern.APERTURE;
                    angle = i * Math.PI * 2 / DISK;
                }
                across[i] = Math.sin(angle) * radius;
                along[i] = Math.cos(angle) * radius;
                bearing[i] = angle;
            }
        }
    }

    @Override
    int probe(WorldClient world, int budget) {
        // Late trackers spend their first tile budget on the current sweep instead of discarded impacts.
        while (cursor < tiles.length && edge[cursor] + 12 <= tick) cursor++;
        int before = cursor;
        while (cursor < tiles.length && cursor - before < budget) {
            tiles[cursor] = sample(world, across[cursor], along[cursor]);
            cursor++;
        }
        return cursor - before;
    }

    @Override
    void draw(RuinBatch b, double time) {
        if (time < edge[0] || time > edge[edge.length - 1] + 12) return;
        boolean closing = skill == ObserverClock.ECLIPSE;
        for (int i = 0; i < cursor && edge[i] <= time; i++) {
            if (tiles[i] == null || b.detail == 2 && ((closing ? i / 8 : i) & 1) != 0) continue;
            double t = (time - edge[i]) / 12;
            if (t >= 1) continue;
            double force = MiaoBlockMotion.pulse(t) * (.78 + .19 * Math.cos(i * 5.13));
            boolean slam = closing && i >= SWEEP;
            double height = slam ? 1.63 : closing ? .94 : .65;
            double kick = slam && i < SWEEP + RING ? -force : force;
            b.transform.translation(across[i], -.24 + height * force, along[i])
                .rotateY(bearing[i])
                .translate(0, 0, (slam ? .73 : closing ? -.38 : .19) * kick)
                .rotateX((slam ? 1.31 : closing ? -.89 : -.57) * kick);
            b.box(RuinBatch.Skin.PAVING, tiles[i], .94, .46, .96, 1, .11 * force);
        }
    }
}
