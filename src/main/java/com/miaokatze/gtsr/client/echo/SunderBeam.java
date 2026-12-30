// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.util.IIcon;

import org.joml.Matrix4d;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.SunderPose;
import com.miaokatze.gtsr.main.GTSteamReborn;

/** Visible faces of the foundry girder, including the chain links and occluded corners of the lattice. */
final class SunderBeam {

    private static final Panel[] PANELS = load();

    private SunderBeam() {}

    /** Split long faces once at atlas boundaries. The original geometry uses 1/32-block increments. */
    private static Panel[] load() {
        List<Panel> panels = new ArrayList<>();
        try (InputStream stream = SunderBeam.class.getResourceAsStream("/assets/gtsr/echo/sunder_faces.txt")) {
            if (stream == null) throw new IOException("Missing girder resource");
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII));
            for (String line; (line = reader.readLine()) != null;) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                String[] words = line.split(" ");
                int joint = Integer.parseInt(words[0]);
                int face = Integer.parseInt(words[7]), axis = face / 2, u = (axis + 1) % 3, v = (axis + 2) % 3;
                Skin material = Skin.valueOf(words[8].toUpperCase(Locale.ROOT));
                int ao = Integer.parseInt(words[9]);
                double[] bounds = new double[6];
                for (int i = 0; i < 6; i++) bounds[i] = Integer.parseInt(words[i + 1]) / 32D;
                for (double a = bounds[u]; a < bounds[u + 3]; a = Math.floor(a) + 1) {
                    for (double b = bounds[v]; b < bounds[v + 3]; b = Math.floor(b) + 1) {
                        panels.add(new Panel(joint, face, material, ao, bounds, a, b));
                    }
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            GTSteamReborn.LOG.warn("Unable to load foundry girder", ex);
        }
        return panels.toArray(new Panel[0]);
    }

    private static final class Panel {

        final int joint, face;
        final Skin skin;
        final double[] xyz = new double[12], uv = new double[8], shade = new double[4];
        final double center, rim, tip;

        Panel(int joint, int face, Skin skin, int ao, double[] bounds, double a, double b) {
            this.joint = joint;
            this.face = face;
            this.skin = skin;
            int axis = face / 2, u = (axis + 1) % 3, v = (axis + 2) % 3;
            for (int i = 0; i < 4; i++) {
                int corner = i ^ (i >> 1);
                int p = i * 3;
                xyz[p + axis] = bounds[axis];
                xyz[p + u] = (corner & 1) == 0 ? a : Math.min(Math.floor(a) + 1, bounds[u + 3]);
                xyz[p + v] = (corner & 2) == 0 ? b : Math.min(Math.floor(b) + 1, bounds[v + 3]);
                shade[i] = 1 - ((ao >> (corner * 2)) & 3) * .128;
                double x = xyz[p], y = xyz[p + 1], z = xyz[p + 2];
                uv[i * 2] = face == 0 ? -z : face == 1 ? z : face == 5 ? -x : x;
                uv[i * 2 + 1] = axis == 1 ? z : -y;
            }
            double minU = Math.floor(Math.min(uv[0], uv[4])), minV = Math.floor(Math.min(uv[1], uv[5]));
            for (int i = 0; i < 8; i += 2) {
                uv[i] -= minU;
                uv[i + 1] -= minV;
            }
            center = (xyz[0] + xyz[6]) * .5;
            rim = BattlefieldScenes.Scene.smooth(Math.abs((xyz[1] + xyz[7]) * .5), 1.46, 3.72);
            tip = BattlefieldScenes.Scene.smooth(Math.abs(center - 12), 14.36, 14.96);
        }
    }

    static void draw(RuinBatch b, SunderPose pose, double t) {
        int current = -1;
        double charge = BattlefieldScenes.Scene.smooth(t, 15, 27) * (1 - BattlefieldScenes.Scene.smooth(t, 120, 147));
        double pulse = BattlefieldScenes.Scene.unit(t, 46, 86) * 34 - 3;
        Matrix4d m = b.transform;
        for (Panel p : PANELS) {
            if (b.full()) return;
            if (current != p.joint) {
                current = p.joint;
                double pivot = current * 6;
                double sink = BattlefieldScenes.Scene.unit(t - 4 * current, 114, 129);
                double roll = (current % 2 == 1 ? .28 : -.27) * sink;
                m.set(pose.frame)
                    .translate(pivot + .12 * sink, roll * 1.73, 7.9 * sink * sink)
                    .rotateX(roll)
                    .rotateY(.136 * sink * (current % 2 == 1 ? 1 : -1))
                    .translate(-pivot, 0, -.5);
            }
            double up = p.face < 2 ? m.m01() : p.face < 4 ? m.m11() : m.m21();
            if ((p.face & 1) != 0) up = -up;
            double pass = pulse - p.center;
            double hot = charge * ((.16 + .31 * p.rim)
                * (.61 * BattlefieldScenes.Scene.smooth(pass, -1, 2) + .9 * Math.exp(-Math.abs(pass) * .55))
                + p.tip * .83);
            double front = t - 108 - (p.center + 3) / 1.5;
            if (front >= 0 && front < 7) hot += .87 * p.rim * (1 - front / 7);
            double shade = (.76 + .22 * up) * (1 + .13 * charge);
            IIcon tex = b.icon(p.skin);
            b.face(0xD00000 | Math.min(240, 164 + (int) (hot * 165)));
            for (int i = 0; i < 4; i++) {
                int color = RuinBatch.color(0xFFFFFF, shade * p.shade[i], hot);
                b.vertex(tex, p.xyz[i * 3], p.xyz[i * 3 + 1], p.xyz[i * 3 + 2], p.uv[i * 2], p.uv[i * 2 + 1], color);
            }
        }
    }
}
