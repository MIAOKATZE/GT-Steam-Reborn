// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** Brief lips of actual paving at the bright border. Only the eight moving blades can lift a second row. */
final class ObserverScene extends BattlefieldScenes.Scene {

    private final BlockMotionSample[] tiles;
    private final double[] across, along, bearing, edge;
    private int cursor;

    ObserverScene(CombatEffects.Signal signal) {
        super(signal);
        int count = skill == ObserverClock.EXPOSURE ? 20 : skill == ObserverClock.VOLLEY ? 60 : 141;
        tiles = new BlockMotionSample[count];
        across = new double[count];
        along = new double[count];
        bearing = new double[count];
        edge = new double[count];
        int at = ObserverClock.contact(skill, 0);
        for (int i = 0; i < count; i++) {
            if (skill == ObserverClock.VOLLEY) {
                int row = i / 20, side = (i & 1) == 0 ? 1 : -1;
                across[i] = ObserverPattern.column(row, i / 4 % 5) + side * .93;
                along[i] = (i % 4 < 2 ? 1 : -1) * 1.58;
                bearing[i] = side * Math.PI / 2;
                edge[i] = ObserverClock.contact(skill, row);
            } else {
                boolean closing = skill == ObserverClock.ECLIPSE;
                edge[i] = closing ? at + i * (ObserverClock.last(skill) - at) / (count - 1D) : at;
                double radius = closing ? ObserverPattern.outer(edge[i]) - .68 : ObserverPattern.APERTURE;
                double angle = closing ? (i % 8) * Math.PI / 4 + (i / 8 % 3 - 1) * .126 : i * Math.PI / 10;
                across[i] = Math.sin(angle) * radius;
                along[i] = Math.cos(angle) * radius;
                bearing[i] = angle;
            }
        }
    }

    @Override
    int probe(WorldClient world, int budget) {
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
            double height = skill == ObserverClock.EXPOSURE ? .39 : closing ? .72 : .51;
            b.transform.translation(across[i], -.24 + height * force, along[i])
                .rotateY(bearing[i])
                .translate(0, 0, .19 * force)
                .rotateX((closing ? -.69 : -.47) * force);
            b.box(RuinBatch.Skin.PAVING, tiles[i], .94, .46, .96, 1, .11 * force);
        }
    }
}
