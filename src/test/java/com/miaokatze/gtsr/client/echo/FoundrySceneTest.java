// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.ContractSupport.construct;
import static com.miaokatze.gtsr.ContractSupport.get;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** Exercise real scene geometry and Core paving transforms without an OpenGL context. */
class FoundrySceneTest {

    private static final class Trace extends RuinBatch {

        int faces, vertices, tiles, molten, crest;
        Skin skin;
        double minRadius = Double.MAX_VALUE, maxRadius, minAngle = 180, maxAngle = -180;
        double left = Double.MAX_VALUE, right = -Double.MAX_VALUE, firstX, firstZ, span;
        double near = Double.MAX_VALUE, far;
        long signature;

        @Override
        IIcon icon(Skin skin) {
            this.skin = skin;
            return null;
        }

        @Override
        void face(int light) {
            faces++;
        }

        @Override
        void vertex(IIcon texture, double x, double y, double z, double u, double v, int color) {
            vertices++;
            double a = x * transform.m00() + y * transform.m10() + z * transform.m20() + transform.m30();
            double b = x * transform.m01() + y * transform.m11() + z * transform.m21() + transform.m31();
            double c = x * transform.m02() + y * transform.m12() + z * transform.m22() + transform.m32();
            if (!Double.isFinite(a + b + c) || u < 0 || u > 1 || v < 0 || v > 1)
                throw new AssertionError("non-finite geometry or atlas coordinate");
            signature = 31 * signature + Double.doubleToLongBits(a + 17 * b + 43 * c) + color;
            if (skin == Skin.EMBER && b >= .16) crest++;
            if (skin == Skin.IRON) {
                near = Math.min(near, Math.hypot(a, c));
                far = Math.max(far, Math.hypot(a, c));
            }
            if (skin == Skin.MELT) {
                double radius = Math.hypot(a, c), angle = Math.toDegrees(Math.atan2(a, c));
                minRadius = Math.min(minRadius, radius);
                maxRadius = Math.max(maxRadius, radius);
                minAngle = Math.min(minAngle, angle);
                maxAngle = Math.max(maxAngle, angle);
                left = Math.min(left, a);
                right = Math.max(right, a);
                if ((molten++ & 3) == 0) {
                    firstX = a;
                    firstZ = c;
                } else span = Math.max(span, Math.hypot(a - firstX, c - firstZ));
            }
        }

        @Override
        void box(Skin skin, BlockMotionSample tile, double width, double height, double depth, double shade,
            double heat) {
            if (tile != null && height > .1) tiles++;
            super.box(skin, tile, width, height, depth, shade, heat);
        }
    }

    private static FoundryScene scene(int slot) {
        CombatEffects.Signal signal = new CombatEffects.Signal();
        signal.geometry = new CombatGeometry(CombatGeometry.LINE, 0, 40, 0, .6, .8, 0, 0);
        signal.skill = slot;
        FoundryScene scene = new FoundryScene(signal);
        scene.orient(null);
        return scene;
    }

    private static Trace draw(FoundryScene scene, double t, int detail) {
        Trace trace = new Trace();
        trace.detail = detail;
        trace.eyeY = 5;
        scene.draw(trace, t);
        assertEquals(4 * trace.faces, trace.vertices);
        assertTrue(trace.faces < 1024);
        return trace;
    }

    @Test
    void allWarningsSurviveMinimumParticlesAndGeometryIsSeekable() {
        for (int slot = 3; slot <= 10; slot++) {
            FoundryScene scene = scene(slot);
            boolean warning = slot != 3;
            assertEquals(warning, draw(scene, 9, 2).faces > 0, "warning " + slot);
            int end = FoundryClock.end(slot);
            for (int detail : new int[] { 0, 2 }) {
                long[] forward = new long[end];
                for (int t = 0; t < end; t++) forward[t] = draw(scene, t + .5, detail).signature;
                for (int t = end - 1; t >= 0; t--) assertEquals(forward[t], draw(scene, t + .5, detail).signature);
            }
        }
    }

    @Test
    void theLastWarningFrameMarksBothBanksOfEachWaveAndTheWholeCableSweep() {
        for (int detail : new int[] { 0, 2 }) {
            FoundryScene vent = scene(6), tow = scene(9);
            for (int i = 0; i < 3; i++) {
                Trace ring = draw(vent, 31.5 + 18 * i, detail);
                assertEquals(12 + 9 * i, ring.far, .12);
                if (i > 0) assertEquals(8 * i - 1, ring.near, .12);
                assertTrue(draw(vent, 34 + 18 * i, detail).crest >= 96);
                assertEquals(0, draw(vent, 46 + 18 * i, detail).crest);
            }
            assertEquals(9, draw(tow, 71.5, detail).far, .12);
            Trace arc = draw(tow, 87.5, detail);
            assertEquals(3, arc.near, .12);
            assertEquals(20, arc.far, .12);
        }
    }

    @Test
    void moltenCrestsReachBothBanksWithoutStretchingIntoTheSafeArea() {
        for (int slot : new int[] { 5, 7 }) for (int detail : new int[] { 0, 2 }) {
            FoundryScene scene = scene(slot);
            int first = FoundryClock.contact(slot, 0), last = FoundryClock.through(slot);
            assertEquals(0, draw(scene, first - .01, detail).molten);
            assertEquals(0, draw(scene, last + 1, detail).molten);
            for (double t = first; t < last + 1; t += .5) {
                Trace trace = draw(scene, t, detail);
                if (slot == 7 && (t >= 60 && t < 70 || t >= 88 && t < 98)) {
                    assertEquals(0, trace.molten, "no molten sheet during breathing space");
                    assertTrue(trace.faces > 0, "the next pulse stays marked");
                    continue;
                }
                assertTrue(
                    trace.molten > 200 && trace.span < 2.3,
                    "F" + slot
                        + " at "
                        + t
                        + " detail "
                        + detail
                        + " vertices "
                        + trace.molten
                        + " span "
                        + trace.span);
                if (slot == 5) {
                    double angle = FoundryClock.angle(slot, t);
                    assertEquals(angle - 15, trace.minAngle, 1E-6);
                    assertEquals(angle + 15, trace.maxAngle, 1E-6);
                    assertEquals(5, trace.minRadius, 1E-6);
                    assertEquals(31, trace.maxRadius, 1E-6);
                } else {
                    assertEquals(-6, trace.left, 1E-6);
                    assertEquals(6, trace.right, 1E-6);
                }
            }
        }
    }

    @Test
    void authoredTilesAreBoundedByTheProbeBudgetAndOnlyRealPavingRises() throws Exception {
        int[] counts = { 0, 0, 0, 0, 39, 14, 0, 18, 20, 0, 29 };
        for (int id = 3; id <= 10; id++) {
            FoundryScene scene = scene(id);
            int left = counts[id];
            while (left > 0) {
                int batch = Math.min(7, left);
                assertEquals(batch, scene.probe(null, 7));
                left -= batch;
            }
            assertEquals(0, scene.probe(null, 7));
            BlockMotionSample[] tiles = (BlockMotionSample[]) get(scene, "paving");
            assertEquals(counts[id], tiles.length);
            if (tiles.length == 0) continue;
            double tick = ((double[]) get(scene, "start"))[0] + 1.6;
            assertEquals(0, draw(scene, tick, 0).tiles);
            tiles[0] = construct(
                BlockMotionSample.class,
                new Class<?>[] { int.class, int.class, int.class, int.class, int.class, IIcon[].class,
                    AxisAlignedBB[].class },
                2,
                39,
                8,
                0xC0C0C0,
                0xA000B0,
                new IIcon[6],
                new AxisAlignedBB[] { AxisAlignedBB.getBoundingBox(2, 39, 8, 3, 40, 9) });
            assertEquals(1, draw(scene, tick, 0).tiles);
            tiles[0].motion.constrain(2, 40, 8, 3, 42, 9);
            assertEquals(0, draw(scene, tick, 0).tiles, "blocked lifting surface " + id);
        }
    }
}
