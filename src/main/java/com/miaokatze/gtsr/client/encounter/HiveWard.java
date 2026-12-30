// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** A tessellated honeycomb. Live cells share their borders, then separate and fall on the last voice. */
final class HiveWard {

    private static final int GOLD = 0xffce57, WAX = 0xff9e2c, PEARL = 0xfff6b4;
    private static final Map<EntityOldEcho, HiveWard> ACTIVE = new WeakHashMap<>();
    private static final Cell[] SHELL = cells(24, 13), DISTANT = cells(16, 9);
    private int seen;
    private int broken = -1;

    private HiveWard() {}

    static void draw(EntityOldEcho queen, float partial) {
        if (SingularityShaderCompat.isRenderingShadowPass()) return;
        int tick = queen.ticksExisted;
        HiveWard ward = ACTIVE.get(queen);
        if (queen.hiveVoiceMask() > 0) {
            if (ward == null) ACTIVE.put(queen, ward = new HiveWard());
            ward.seen = tick;
            ward.broken = -1;
        } else {
            if (ward == null) return;
            if (ward.broken < 0) ward.broken = ward.seen + 1;
            if (tick - ward.broken >= 15 || queen.getCombatPhase() != 4) {
                ACTIVE.remove(queen);
                return;
            }
        }
        double time = tick + partial;
        double collapse = ward.broken < 0 ? -1 : HiveClock.clamp((time - ward.broken) / 15);
        double x = RenderManager.renderPosX + ActiveRenderInfo.objectX
            - queen.lastTickPosX
            - partial * (queen.posX - queen.lastTickPosX);
        double y = RenderManager.renderPosY + ActiveRenderInfo.objectY
            - queen.lastTickPosY
            - partial * (queen.posY - queen.lastTickPosY)
            - 8.12;
        double z = RenderManager.renderPosZ + ActiveRenderInfo.objectZ
            - queen.lastTickPosZ
            - partial * (queen.posZ - queen.lastTickPosZ);
        double spin = time * .011, sin = Math.sin(spin), cos = Math.cos(spin);
        double s = 1 + .018 * Math.sin(.15 * time);
        double ex = (x * cos - z * sin) / (8.9 * s), ey = y / (9.13 * s), ez = (x * sin + z * cos) / (9.88 * s);
        boolean low = Minecraft.getMinecraft().gameSettings.particleSetting == 2 || ex * ex + ey * ey + ez * ez > 20;
        try (GlScope ignored = new GlScope()) {
            ObserverGlass.setup();
            GL11.glRotatef(BossRigMotion.facing(queen.prevRotationYaw, queen.rotationYaw, partial) - 180, 0, 1, 0);
            GL11.glTranslated(0, 8.12, 0);
            GL11.glRotated(Math.toDegrees(spin), 0, 1, 0);
            GL11.glScaled(8.9 * s, 9.13 * s, 9.88 * s);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            Tessellator.instance.startDrawingQuads();
            try {
                for (Cell cell : low ? DISTANT : SHELL) cell.draw(time, ex, ey, ez, collapse);
            } finally {
                Tessellator.instance.draw();
            }
        }
    }

    /** Longitude wraps exactly. Alternate rows are staggered by half a cell. */
    static Cell[] cells(int columns, int rows) {
        Cell[] result = new Cell[columns * rows];
        double h = Math.PI / (1.5 * (rows - 1) + 1), w = Math.PI / columns;
        for (int row = 0; row < rows; row++) {
            double latitude = (row - (rows - 1) * .5) * 1.5 * h;
            for (int col = 0; col < columns; col++) {
                int id = row * columns + col;
                result[id] = new Cell((col * 2 + row % 2) * w, latitude, w, h, id);
            }
        }
        return result;
    }

    static final class Cell {

        final double x, y, z;
        final double[] vx = new double[6], vy = new double[6], vz = new double[6];
        final int id;

        Cell(double lon, double lat, double width, double height, int index) {
            id = index;
            x = Math.sin(lon) * Math.cos(lat);
            y = Math.sin(lat);
            z = Math.cos(lon) * Math.cos(lat);
            for (int i = 0; i < 6; i++) {
                double a = lon + (i % 3 == 0 ? 0 : i < 3 ? width : -width);
                double b = lat + Math.cos(i * Math.PI / 3) * height;
                b = Math.max(-Math.PI / 2, Math.min(Math.PI / 2, b));
                vx[i] = Math.sin(a) * Math.cos(b) - x;
                vy[i] = Math.sin(b) - y;
                vz[i] = Math.cos(a) * Math.cos(b) - z;
            }
        }

        void draw(double t, double ex, double ey, double ez, double collapse) {
            // Fade entire cells at the near plane. The far shell never covers the boss or an inside player.
            double dx = ex - x, dy = ey - y, dz = ez - z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance <= .14) return;
            double facing = (dx * x + dy * y + dz * z) / distance;
            boolean falling = collapse >= 0;
            if (falling ? id % 5 != 0 : facing < -.13) return;
            double rim = 1 - HiveClock.clamp(facing);
            double wave = Math.pow(.5 + .5 * Math.cos(9 * y - t * .1), 8);
            double opacity = HiveClock.smooth((distance - .14) / .33);
            double radius = 1, fall = 0, scale = 1, width = .058;
            if (falling) {
                double u = collapse;
                opacity *= 1 - HiveClock.smooth(u);
                scale = (.44 + .22 * Math.cos(id)) * (1 - u);
                radius += u * (.07 + .14 * Math.sin(id));
                fall = u * u * (.56 + .24 * Math.cos(id * 7.));
                width = .24;
                if (y * radius - fall < -.88) return;
            } else opacity *= HiveClock.smooth((facing + .13) / .18);
            if (opacity < .006) return;
            double glow = opacity * (falling ? .96 : .29 + .47 * rim + .23 * wave);
            double glass = opacity * (falling ? .63 : .026 + .25 * rim * rim + .078 * wave);
            double near = scale * (1 - width);
            Tessellator b = Tessellator.instance;
            for (int i = 0; i < 6; i++) {
                int j = (i + 1) % 6;
                ObserverGlass.color(wave > .74 ? PEARL : GOLD, glow);
                point(b, radius, fall, i, scale);
                point(b, radius, fall, j, scale);
                ObserverGlass.color(WAX, glow * .72);
                point(b, radius, fall, j, near);
                point(b, radius, fall, i, near);
            }
            ObserverGlass.color(falling ? WAX : GOLD, glass);
            for (int i = 0; i < 2; i++) {
                point(b, radius, fall, 0, near);
                for (int k = 1; k <= 3; k++) point(b, radius, fall, 2 * i + k, near);
            }
        }

        private void point(Tessellator b, double r, double fall, int i, double u) {
            b.addVertex(x * r + u * vx[i], y * r + u * vy[i] - fall, z * r + u * vz[i]);
        }
    }
}
