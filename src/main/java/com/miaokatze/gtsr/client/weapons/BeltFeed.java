// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraftforge.client.model.IModelCustom;
import net.minecraftforge.client.model.obj.Face;
import net.minecraftforge.client.model.obj.GroupObject;
import net.minecraftforge.client.model.obj.Vertex;
import net.minecraftforge.client.model.obj.WavefrontObject;

import com.miaokatze.gtsr.common.weapons.WeaponKind;

/** Centres of the authored cartridges from the receiver to the box, with one hidden stop at each end. */
enum BeltFeed {

    T20(3.6F, .0501, 352, new double[] { -.026, -.124, -.222, -.319, -.344, -.344 },
        new double[] { .036, .036, .036, .017, -.081, -.180 }),
    LM12(1, .0204, 160, new double[] { -.072, -.115, -.158, -.201, -.244, -.273, -.280, -.280, -.280 },
        new double[] { .028, .028, .028, .028, .022, -.009, -.051, -.094, -.137 });

    final double[] x, y;
    final int slots;
    private final float cycle;
    private final double half;
    private final int faces;

    BeltFeed(float cycle, double half, int faces, double[] x, double[] y) {
        this.cycle = cycle;
        this.half = half;
        this.faces = faces;
        this.x = x;
        this.y = y;
        slots = x.length - 2;
    }

    static BeltFeed of(WeaponKind kind) {
        return kind == WeaponKind.T20 ? T20 : LM12;
    }

    // Select a complete cartridge, including the bands and primer, once per model load. Foreign layouts keep
    // the resource pack's original whole belt. No edits to shared Forge faces or to the compiled weapon mesh.
    GroupObject cartridge(IModelCustom model) {
        if (!(model instanceof WavefrontObject obj)) return null;
        for (GroupObject group : obj.groupObjects) {
            if (!"belt".equals(group.name)) continue;
            GroupObject round = new GroupObject("cartridge", group.glDrawingMode);
            for (Face face : group.faces) if (inside(face)) round.faces.add(face);
            return round.faces.size() == faces ? round : null;
        }
        return null;
    }

    private boolean inside(Face face) {
        for (Vertex v : face.vertices)
            if (Math.abs(v.x - x[slots]) > half || Math.abs(v.y - y[slots]) > half) return false;
        return true;
    }

    float progress(float age) {
        return WeaponMotion.ease(age / cycle);
    }

    // The receipt already excludes the fired round. It still travels into the receiver during the stroke.
    int first(float progress) {
        return progress < 1 ? 0 : 1;
    }

    double offset(double[] axis, int destination, float progress) {
        return axis[destination + 1] * (1 - (double) progress) + axis[destination] * progress - axis[slots];
    }
}
