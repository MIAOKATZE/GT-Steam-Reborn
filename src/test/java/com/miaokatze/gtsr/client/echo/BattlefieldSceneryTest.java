// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.IIcon;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.encounter.SunderPose;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

class BattlefieldSceneryTest {

    /** Replace only the atlas and GL sink. The actual draw code, pivots, time samples and clipping still run. */
    private static final class Trace extends RuinBatch {

        int faces, vertices, boxes, near, distant, seams;
        double previousX = Double.NaN, lastY, lastZ, lastH, lastD;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double nearest = Double.POSITIVE_INFINITY;
        boolean closed;

        @Override
        IIcon icon(Skin skin) {
            return null;
        }

        @Override
        void face(int light) {
            faces++;
        }

        @Override
        void vertex(IIcon icon, double x, double y, double z, double u, double v, int rgb) {
            double py = transform.m01() * x + transform.m11() * y + transform.m21() * z + transform.m31();
            double pz = transform.m02() * x + transform.m12() * y + transform.m22() * z + transform.m32();
            if (!(u >= 0 && u <= 1 && v >= 0 && v <= 1 && Double.isFinite(py + pz)))
                throw new AssertionError("invalid atlas coordinates or transform");
            double px = transform.m00() * x + transform.m10() * y + transform.m20() * z + transform.m30();
            double dx = px - eyeX, dy = py - eyeY, dz = pz - eyeZ;
            int coverage = RuinBatch.coverage(dx * dx + dy * dy + dz * dz);
            if (coverage == 0) near++;
            if (coverage == 255) distant++;
            vertices++;
            minZ = Math.min(minZ, pz);
            maxZ = Math.max(maxZ, pz);
            maxY = Math.max(maxY, py);
        }

        @Override
        void slab(BlockMotionSample tile, double width, double v0, double v1, double y0, double z0, double y1,
            double z1, double h0, double d0, double h1, double d1) {
            if (previousX == transform.m30()) {
                assertEquals(lastY, y0, 1e-6);
                assertEquals(lastZ, z0, 1e-6);
                assertEquals(lastH, h0, 1e-6);
                assertEquals(lastD, d0, 1e-6);
                seams++;
            } else {
                assertTrue(y0 <= 0 && h0 < 0);
                assertEquals(-4, z0, 1e-6);
            }
            double thickness = Math.hypot(y0 - h0, z0 - d0);
            // The mitre compresses on the inside of a sharp fold. The slab still carries at least 3/4 block.
            assertTrue(thickness >= .75 && thickness <= 1.191);
            previousX = transform.m30();
            lastY = y1;
            lastZ = z1;
            lastH = h1;
            lastD = d1;
            super.slab(tile, width, v0, v1, y0, z0, y1, z1, h0, d0, h1, d1);
        }

        @Override
        void box(Skin skin, BlockMotionSample tile, double w, double h, double d, double shade, double heat, double v0,
            double v1) {
            double dx = transform.m30() - eyeX, dy = transform.m31() - eyeY, dz = transform.m32() - eyeZ;
            nearest = Math.min(nearest, Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (dz < 0 && Math.abs(dx) < .48 * w && Math.abs(dy) < .48 * h) closed = true;
            boxes++;
            super.box(skin, tile, w, h, d, shade, heat, v0, v1);
        }
    }

    @Test
    void theUndisturbedFloorKeepsItsTintAndTheRaisedCrestCatchesColdLight() {
        for (int i = 0; i <= 255; i++) {
            int rgb = i * 0x010101;
            assertEquals(RuinBatch.color(rgb, .84, 0), RuinBatch.foldTint(rgb, .84, 0));
            int last = rgb;
            for (int y = 1; y <= 9; y++) {
                int c = RuinBatch.foldTint(rgb, 1, y);
                assertTrue((c >> 16) <= (last >> 16));
                assertTrue((c & 255) >= (last & 255));
                assertTrue(c >= 0 && c <= 0xFFFFFF);
                last = c;
            }
        }
    }

    @Test
    void rejoiningMidAttackKeepsBothTheCastAgeAndTheRemainingTime() {
        CombatEffects.Signal s = new CombatEffects.Signal();
        for (int i = 0; i < 5; i++) {
            s.sequence = 352 + i * 4;
            for (int now = RoyalGravity.warning(i); now < RoyalGravity.verdict(i); now++) {
                int remaining = RoyalGravity.verdict(i) - now;
                int full = CombatEffectsClient.span(Style.ROYAL, EntitySilentKing.SKILL_VERDICT, s, remaining);
                assertEquals(now - RoyalGravity.warning(i), full - remaining);
            }
        }
        s.sequence = 352;
        assertEquals(40, CombatEffectsClient.span(Style.FOUNDRY, 1, s, 5));
        assertEquals(40, CombatEffectsClient.span(Style.FOUNDRY, 2, s, 5));
        assertEquals(108, CombatEffectsClient.span(Style.FOUNDRY, FoundryClock.SUNDER, s, 5));
        assertEquals(40, CombatEffectsClient.span(Style.HIVE, HiveClock.SPORE, s, 5));
        assertEquals(40, CombatEffectsClient.span(Style.ROYAL, EntitySilentKing.SKILL_THRONE, s, 12));
        assertEquals(58, CombatEffectsClient.span(Style.COURT, CourtClock.FOLD, s, 5));
        assertEquals(48, CombatEffectsClient.span(Style.MIRROR, 4, s, 8));
        s.stage = 1;
        for (int age = 48; age < 105; age++) {
            int remaining = 105 - age;
            assertEquals(remaining, CombatEffectsClient.span(Style.MIRROR, 4, s, remaining) - (age - 48));
        }
        assertEquals(10, CombatEffectsClient.span(Style.FOUNDRY, 1, s, 5));
        assertEquals(31, CombatEffectsClient.span(Style.FOUNDRY, 2, s, 5));
        assertEquals(10, CombatEffectsClient.span(Style.FOUNDRY, FoundryClock.SUNDER, s, 0));
        assertEquals(12, CombatEffectsClient.span(Style.HIVE, HiveClock.SPORE, s, 5));
        assertEquals(83, CombatEffectsClient.span(Style.COURT, CourtClock.FOLD, s, 5));
        assertEquals(12, CombatEffectsClient.span(Style.ROYAL, EntitySilentKing.SKILL_VERDICT, s, 12));
    }

    @Test
    void rollingFootprintTracksAllThirtyFiveDamageTicksOnArbitraryAxes() {
        for (double angle : new double[] { 0, .29, 1.57, 2.78, 3.87, 4.95 }) {
            double x = Math.cos(angle), z = Math.sin(angle);
            CombatGeometry g = new CombatGeometry(CombatGeometry.LINE, -17, 75, 8, -17 + 30 * x, 8 + 30 * z, 7, 4);
            for (int t = CourtClock.FOLD_START; t <= CourtClock.FOLD_LAST; t++) {
                CombatGeometry slice = CreaseScene.footprint(g, false, t - CourtClock.FOLD_START);
                double mid = CourtClock.crease(t);
                for (double along : new double[] { mid - 4.01, mid - 3.99, mid, mid + 3.99, mid + 4.01 }) {
                    for (double side : new double[] { -7.01, -6.99, 0, 6.99, 7.01 }) {
                        assertEquals(
                            CourtClock.folded(t, along, side),
                            slice.contains(-17 + along * x - side * z, 75, 8 + along * z + side * x));
                    }
                }
            }
        }
    }

    @Test
    void foldedPavingIsReversibleAndEveryAtlasCutStaysInRange() {
        CreaseScene crease = new CreaseScene(new CombatEffects.Signal());
        for (double t = 44; t <= 104; t += .25) {
            Trace trace = new Trace();
            trace.eyeX = 21;
            trace.eyeY = 11;
            trace.eyeZ = 44;
            crease.draw(trace, t);
            assertEquals(4 * trace.faces, trace.vertices);
            assertTrue(trace.faces < 1800);
            if (t == 44 || t == 104) assertEquals(0, trace.faces);
            if (t >= 58 && t <= 92) {
                assertTrue(trace.maxY > 8 && trace.maxY < 9);
                assertTrue(trace.seams >= 15 * 12);
                assertTrue(trace.lastY <= 0 && trace.lastH < 0);
                assertEquals(4, trace.lastZ, 1e-6);
            }
        }
    }

    @Test
    void clippingOnlyOpensTheNearFacesAtTheContactEyePositions() {
        CombatEffects.Signal s = new CombatEffects.Signal();
        CreaseScene fold = new CreaseScene(s);
        SunderScene beam = new SunderScene(s);
        assertTrue(RuinBatch.cutsNearCamera(fold));
        assertTrue(RuinBatch.cutsNearCamera(beam));
        assertFalse(RuinBatch.cutsNearCamera(new VerdictScene(s)));
        assertEquals(0, RuinBatch.coverage(1.55 * 1.55));
        assertEquals(255, RuinBatch.coverage(4.45 * 4.45));
        for (int i = 1; i <= 50; i++) {
            assertTrue(RuinBatch.coverage(.01 * i * i) >= RuinBatch.coverage(.01 * (i - 1) * (i - 1)));
        }
        double[][] contacts = { { 76, .055, 1.981, 18.396 }, { 81, .179, 2.534, 19.30 }, { 84, .23, 1.924, 19.67 },
            { 108, 0, 1.62, 19 }, { 109, -.58, 1.981, 19.14 } };
        for (double[] at : contacts) {
            Trace trace = new Trace();
            trace.eyeX = at[1];
            trace.eyeY = at[2];
            trace.eyeZ = at[3];
            (at[0] < 100 ? fold : beam).draw(trace, at[0]);
            assertTrue(trace.near > 0 && trace.distant > trace.near, "contact at " + at[0]);
        }
    }

    @Test
    void crossBeamBecomesTheLongitudinalLaneAtImpact() {
        Trace trace = new Trace();
        SunderBeam.draw(trace, SunderPose.at(108), 108);
        assertEquals(992, trace.faces);
        assertEquals(4 * trace.faces, trace.vertices);
        assertEquals(-3, trace.minZ, 1e-6);
        assertEquals(27, trace.maxZ, 1e-6);
        assertTrue(trace.maxY > 2 && trace.maxY < 3);
    }

    @Test
    void minimalParticlesKeepTheBeamTheCrestAndTheClosedWall() {
        CombatEffects.Signal s = new CombatEffects.Signal();
        BattlefieldScenes.Scene[] casts = { new SunderScene(s), new CreaseScene(s), new VerdictScene(s) };
        double[] times = { 80.5, 78, 198.25 };
        for (int i = 0; i < casts.length; i++) {
            Trace full = new Trace(), minimal = new Trace();
            full.eyeX = minimal.eyeX = 19;
            full.eyeY = minimal.eyeY = 12;
            full.eyeZ = minimal.eyeZ = 45;
            minimal.detail = 2;
            casts[i].draw(full, times[i]);
            casts[i].draw(minimal, times[i]);
            assertTrue(minimal.faces < full.faces);
            assertTrue(minimal.vertices > 0 && minimal.vertices < 12000);
            if (i == 0) assertTrue(minimal.faces >= 992 && minimal.maxY > 20);
            if (i == 1) assertEquals(full.maxY, minimal.maxY, .001);
            if (i == 2) assertEquals(682, minimal.boxes);
        }
    }

    @Test
    void exposedTilesStayLegibleAndTheShadowSoftensTowardsTheRim() {
        for (int i = 0; i <= 20; i++) {
            double previous = 1;
            for (int j = 0; j <= 70; j++) {
                double shade = VerdictScene.floorOcclusion(j * .1, i * .05);
                assertTrue(0 <= shade && shade <= previous && shade <= .57);
                previous = shade;
            }
            assertTrue(previous < .1);
        }
    }

    @Test
    void theSameBricksCloseTheEyeOpeningThenScatterWithoutResidue() {
        VerdictScene verdict = new VerdictScene(new CombatEffects.Signal());
        for (int t : new int[] { 0, 52, 78, 104, 166, 196, 203, 215, 291 }) {
            Trace trace = new Trace();
            trace.eyeY = RoyalGravity.verdictHeight(t, 1.06) + .72;
            verdict.draw(trace, t);
            assertEquals(trace.faces * 4, trace.vertices);
            assertTrue(trace.faces < 2100);
            if (t == 0 || t == 291) assertEquals(0, trace.boxes);
            if (t == 104) assertEquals(216, trace.boxes);
            if (t == 166) assertFalse(trace.closed);
            if (t >= 196 && t <= 215) {
                assertTrue(trace.closed);
                assertTrue(trace.nearest > 1.45);
                assertEquals(682, trace.boxes);
            }
        }
    }
}
