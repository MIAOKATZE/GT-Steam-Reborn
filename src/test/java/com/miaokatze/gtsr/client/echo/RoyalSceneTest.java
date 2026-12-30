// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.IIcon;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** Run the real terrain motion, culling and tessellation. Only the GL target and atlas lookup are replaced. */
class RoyalSceneTest {

    private static final class Trace extends RuinBatch {

        int faces, pieces, cards, plates, core, tilted;
        double high, center, sum;
        final boolean[] steps = new boolean[504];

        @Override
        IIcon icon(Skin skin) {
            return null;
        }

        @Override
        void face(int light) {
            ++faces;
        }

        @Override
        void vertex(IIcon tex, double x, double y, double z, double u, double v, int tint) {
            assertTrue(Double.isFinite(x + y + z) && u >= 0 && u <= 1 && v >= 0 && v <= 1);
        }

        @Override
        void card(Skin skin, double w, double h, int color) {
            cards++;
            super.card(skin, w, h, color);
        }

        @Override
        void box(Skin skin, BlockMotionSample tile, double w, double h, double d, double shade, double heat) {
            assertTrue(w > 0 && h > 0 && d > 0 && Double.isFinite(w + h + d));
            assertEquals(1, transform.determinant(), 1e-6);
            double x = transform.m30(), y = transform.m31(), z = transform.m32();
            high = Math.max(high, y + h * .5);
            // Measure the centroid of the orbiting debris independently of the tilted floor.
            if (h != .92) {
                sum += x;
                ++pieces;
            }
            if (skin == Skin.HEARTH && Math.abs(y) < .55 && h == .92 && transform.m11() < .99) tilted++;
            if (skin == Skin.AMBER) {
                ++core;
                center = y;
            }
            if (w == 1 && h == 1 && d == 1) {
                int row = (int) Math.round(z / 6) + 1;
                int index = row * 168 + (int) (x + 13.5) + 28 * (int) (z - 6 * (row - 1) + 2.5);
                assertTrue(!steps[index]);
                steps[index] = true;
                ++plates;
            }
            super.box(skin, tile, w, h, d, shade, heat);
        }
    }

    private static RoyalScene scene(int slot) {
        CombatEffects.Signal signal = new CombatEffects.Signal();
        signal.skill = slot;
        signal.geometry = RoyalTechniques.mark(slot, 0, 0, 40, 14, Math.PI / 2, 0);
        RoyalScene scene = new RoyalScene(signal);
        scene.axis(0, 14);
        return scene;
    }

    private static Trace draw(RoyalScene scene, double t, int detail) {
        Trace b = new Trace();
        b.eyeX = -6;
        b.eyeY = 3;
        b.eyeZ = 9;
        b.detail = detail;
        scene.draw(b, t);
        return b;
    }

    @Test
    void deeperTilesDarkenWithoutWrappingPackedColors() {
        for (int radius = 0; radius <= 7; radius++) {
            for (int variation = 0; variation <= 10; variation++) {
                double occlusion = VerdictScene.floorOcclusion(radius, variation / 10.);
                for (int fade = 0; fade <= 10; fade++) {
                    double previous = 1;
                    for (int step = 0; step <= 20; step++) {
                        double shade = VerdictScene.pitShade(occlusion, 1.72 * step / 20, fade / 10.);
                        assertTrue(shade >= .28 && shade <= previous);
                        if (fade == 0) assertEquals(1, shade);
                        previous = shade;
                    }
                }
            }
        }
    }

    @Test
    void liftedFloorHasAViewDependentWallAndAFixedBed() {
        assertEquals(1.72, VerdictScene.pitDepth(0, 0, 0, 12, 0));
        assertEquals(.5, VerdictScene.pitDepth(6, 0, -4, 5, 0), 1E-6);
        for (int i = -70; i <= 70; i++) {
            double x = i / 10.;
            double d = VerdictScene.pitDepth(x, 0, -12, 1.6, 0);
            assertTrue(d >= 0 && d <= 1.72);
            assertEquals(d, VerdictScene.pitDepth(0, x, 0, 1.6, -12), 1E-6);
            if (d < 1.72) assertEquals(7, x + d * (x + 12) / 1.6, 1E-6);
        }
    }

    @Test
    void allThreeStairsHaveACompleteFootprintUntilTheirOwnContact() {
        RoyalScene stairs = scene(EntitySilentKing.SKILL_SWEEP);
        for (int row = 0; row < 3; row++) {
            int hit = RoyalTechniques.impact(stairs.skill, row);
            double height = RoyalScene.stairHeight(row, hit - 10);
            assertEquals(2.7 + 2.6 * row, height, 1e-6);
            assertTrue(RoyalScene.stairHeight(row, hit - .5) > 0);
            assertEquals(0, RoyalScene.stairHeight(row, hit));
            Trace before = draw(stairs, hit - .5, 2), after = draw(stairs, hit, 2);
            assertEquals(168 * (3 - row), before.plates);
            assertEquals(168 * (2 - row), after.plates);
            for (int i = 0; i < 504; i++) {
                assertEquals(i >= row * 168, before.steps[i]);
                assertEquals(i >= (row + 1) * 168, after.steps[i]);
            }
        }
    }

    @Test
    void theStarFallsAndTheTreeOrbitsWithoutASecondKingOrAnArmy() {
        RoyalScene edict = scene(EntitySilentKing.SKILL_EDICT);
        assertEquals(0, draw(edict, 58, 0).pieces);
        RoyalScene star = scene(EntitySilentKing.SKILL_CROWN);
        for (double t = 113; t <= 124; t += .25) {
            Trace b = draw(star, t, 0);
            assertEquals(1, b.core);
            assertEquals(RoyalSkillVisual.meteorHeight(t), b.center, 1e-6);
        }
        assertEquals(0, draw(star, 157, 0).pieces);
        RoyalScene well = scene(EntitySilentKing.SKILL_WELL);
        Trace start = draw(well, 54, 0), end = draw(well, 90, 0);
        assertTrue(start.cards > 12 && end.cards > 12 && end.pieces > 24);
        assertTrue(start.sum / start.pieces > 3 && end.sum / end.pieces < -4);
        assertTrue(start.high > 10 && end.high > 7);
        assertEquals(20, end.tilted);
        assertEquals(20, draw(well, 90, 2).tilted);
        assertEquals(0, draw(well, 167, 0).tilted);
        assertTrue(draw(well, 90, 2).cards < end.cards);
        assertEquals(0, draw(well, 194, 0).pieces);
    }

    @Test
    void eachTerrainClockHasAFiniteBudgetAndACleanExit() {
        for (int slot : new int[] { 1, 2, 3, 4, 5, 6, 7, 12 }) {
            RoyalScene field = scene(slot);
            assertTrue(RuinBatch.cutsNearCamera(field));
            int peak = 0;
            for (int t = 0; t < RoyalTechniques.length(slot); t++) {
                Trace b = draw(field, t, t % 3);
                peak = Math.max(peak, b.faces);
                if (t == RoyalTechniques.length(slot) - 1) assertEquals(0, b.faces);
            }
            assertTrue(
                peak > 0 && peak <= (slot == EntitySilentKing.SKILL_SWEEP ? 3 * (504 + 9) : 700),
                "faces " + peak + " at slot " + slot);
        }
    }
}
