// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.IIcon;

import org.joml.Matrix4d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

public class CourtSceneTest {

    static CourtScene scene(int slot) {
        CombatEffects.Signal s = new CombatEffects.Signal();
        s.skill = slot;
        s.geometry = new CombatGeometry(CombatGeometry.LINE, 0, 0, 0, 0, 30, 36, 0);
        CourtScene scene = new CourtScene(s);
        scene.orient(null);
        return scene;
    }

    private static final class Stone extends RuinBatch {

        int quads;
        double nearest = Double.POSITIVE_INFINITY, highest, extentX, extentZ;

        @Override
        IIcon icon(Skin skin) {
            return null;
        }

        @Override
        void face(int light) {
            ++quads;
        }

        @Override
        void vertex(IIcon icon, double x, double y, double z, double u, double v, int color) {
            Matrix4d m = transform;
            double a = x * m.m00() + y * m.m10() + z * m.m20() + m.m30();
            double h = x * m.m01() + y * m.m11() + z * m.m21() + m.m31();
            double b = x * m.m02() + y * m.m12() + z * m.m22() + m.m32();
            if (!Double.isFinite(a + h + b)) throw new AssertionError("Invalid displaced vertex");
            nearest = Math.min(nearest, Math.abs(a));
            highest = Math.max(highest, h);
            extentX = Math.max(extentX, Math.abs(a));
            extentZ = Math.max(extentZ, Math.abs(b - 14));
        }
    }

    private static final class Light extends CourtLight {

        final int skill;
        int vertices, wash, anchors;
        double highest, left, right, center, highMark, nearestRibbon, lip, curtain, crest, leading;
        double nearLeft, nearRight;

        Light(int slot) {
            super(slot);
            skill = slot;
        }

        @Override
        void vertex(double x, double y, double z, double u, double v, int rgb, double alpha) {
            if (!Double.isFinite(x + y + z + alpha)) throw new AssertionError("Invalid light vertex");
            vertices++;
            if (v == 2 && alpha > .001 && Math.abs(z - 14) < .45 && Math.abs(x) < .15)
                nearestRibbon = Math.max(nearestRibbon, alpha);
            if (v == 5) {
                crest = Math.max(crest, y);
                if (skill == CourtClock.CROSS && y > 5) anchors |= x < -5 ? 1 : x > 5 ? 2 : 4;
            }
            if (v == 4) {
                curtain = Math.max(curtain, alpha);
                if (Math.abs(Math.hypot(x, z) - 16) < .001) lip = Math.max(lip, alpha);
            }
            if (skill == CourtClock.BOUNCE && v == 3 && y > 1) leading = Math.max(leading, alpha);
            if (v < 0) {
                wash++;
                highMark = Math.max(highMark, y);
            }
            highest = Math.max(highest, y);
            if (skill == CourtClock.TIDE && v >= 0 && v <= 1) {
                if (x > 2 && x < 10 || x < -20 || x > 20 || Math.abs(center - z) > 2.50001)
                    throw new AssertionError("Wave outside the moving band");
                if (x <= 2) left = Math.max(left, y);
                else right = Math.max(right, y);
                if (x >= 1.5 && x <= 2) nearLeft = Math.max(nearLeft, y);
                if (x >= 10 && x <= 10.5) nearRight = Math.max(nearRight, y);
            }
        }
    }

    @Test
    public void activeWarningMatchesTheContactEvenWithParticlesAtMinimum() {
        for (int slot = 1; slot <= CourtClock.TIDE; slot++) {
            if (slot == CourtClock.FOLD || slot == CourtClock.STASIS) continue;
            CourtScene scene = scene(slot);
            Light mesh = new Light(slot);
            for (int detail = 0; detail <= 2; detail += 2) {
                for (int t = CourtClock.end(slot); t >= 0; --t) {
                    mesh.vertices = mesh.wash = 0;
                    mesh.highest = mesh.left = mesh.right = mesh.highMark = 0;
                    mesh.nearLeft = mesh.nearRight = 0;
                    mesh.center = 27 * CourtClock.progress(CourtClock.TIDE, 0, t);
                    mesh.emit(scene, t, detail > 0);
                    assertTrue(mesh.vertices % 4 == 0 && mesh.vertices <= 16384);
                    if (slot == 5 || slot == 13) assertEquals(0, mesh.wash);
                    else for (int i = 0; i < CourtClock.count(slot); ++i) {
                        if (t >= CourtClock.contact(slot, i) - 1 && t <= CourtClock.through(slot, i))
                            assertTrue(mesh.wash >= 4, "Missing warning for C" + slot + " at " + t);
                    }
                    if (slot == CourtClock.TIDE && t >= 64 && t <= 108) {
                        assertTrue(mesh.left > 8 && mesh.right > 8);
                        assertTrue(mesh.nearLeft > 6.5 && mesh.nearRight > 6.5);
                    }
                    if (slot == CourtClock.RAIN) {
                        if (t >= 58 && t <= 69 || t >= 80 && t <= 91) assertEquals(20, mesh.wash);
                        if (t == 73 || t == 95) assertTrue(mesh.highest > 24);
                    }
                    if (slot == CourtClock.BOLT && t == 120) assertTrue(mesh.highest > 16);
                    if (slot == 10 && t == 147) assertTrue(mesh.highMark > 5.25);
                }
            }
        }
    }

    @Test
    public void everyBounceTouchesItsPublishedCentreBeforeTakingOffAgain() {
        int skill = CourtClock.BOUNCE;
        CourtScene c = scene(skill);
        int[] impacts = { 60, 82, 104, 126 };
        assertEquals(impacts.length, CourtClock.count(skill));
        for (int i = 0; i < impacts.length; ++i) {
            int t = impacts[i];
            assertEquals(t, CourtClock.contact(skill, i));
            CourtClock.Area a = CourtClock.area(skill, i);
            assertEquals(a.x, CourtLight.jumpX(c, t), 1e-8);
            assertEquals(.32, CourtLight.jumpY(c, t), 1e-8);
            assertEquals(a.z, CourtLight.jumpZ(c, t), 1e-8);
            if (i > 0) assertTrue(CourtLight.jumpY(c, t - 11) > 5);
        }
    }

    @Test
    public void ceilingHingeAndTileBudgetHoldInBothDirections() {
        for (int slot : new int[] { 1, 2, 3, 6, 7, 8, 9, 10, 14 }) {
            CourtScene scene = scene(slot);
            int peak = 0;
            for (int pass = 0; pass < 2; ++pass) {
                Stone b = new Stone();
                b.eyeY = pass == 0 ? 1.62 : 26;
                b.eyeX = pass == 0 ? 0 : 35;
                b.eyeZ = pass == 0 ? 14 : -29;
                b.detail = pass * 2;
                for (int t = 0; t <= CourtClock.end(slot); t++) {
                    double at = pass == 0 ? t : CourtClock.end(slot) - t;
                    b.quads = 0;
                    b.highest = b.extentX = b.extentZ = 0;
                    scene.draw(b, at);
                    peak = Math.max(peak, b.quads);
                    if (slot == CourtClock.BOOK) {
                        assertTrue(b.nearest >= 3.999, "Book crossed its hinge");
                        if (at == 90) assertTrue(b.highest > 12);
                    }
                    if (slot == CourtClock.FALL && at >= 27 && at <= 80) {
                        assertEquals(7, b.extentX, .00001);
                        assertEquals(7, b.extentZ, .00001);
                        double top = b.detail == 0 ? 1.505 : .92;
                        assertEquals(CourtScene.ceiling(at) + top, b.highest, .01);
                    }
                    if (at == 0 || at == CourtClock.end(slot)) assertEquals(0, b.quads);
                }
            }
            assertTrue(peak > 0 && peak <= 6144, "C" + slot + " peak = " + peak);
        }
    }

    @Test
    public void visorClearsAtContactWithoutLosingTheDistantHeadOrTheThreePressureBeats() {
        for (boolean low : new boolean[] { true, false }) {
            Light near = new Light(CourtClock.GATE);
            near.viewpoint(0, 1.62, 14);
            near.emit(scene(CourtClock.GATE), 62, low);
            assertTrue(near.nearestRibbon == 0 && near.curtain == 0 && near.wash > 0);
            Light far = new Light(CourtClock.GATE);
            far.viewpoint(8, 6, 25);
            far.emit(scene(CourtClock.GATE), 62, low);
            assertTrue(far.curtain > .5);
            CourtScene arc = scene(CourtClock.BOUNCE);
            Light head = new Light(CourtClock.BOUNCE);
            head.viewpoint(8, 6, 25);
            head.emit(arc, 58, low);
            assertEquals(1, head.leading, .001);
            Light close = new Light(CourtClock.BOUNCE);
            close.viewpoint(0, 1.62, 14);
            close.emit(arc, 59.4, low);
            assertEquals(0, close.leading, .001);
            for (int i = 0; i < 3; i++) for (int dt = 0; dt <= 4; dt++) {
                Light lip = new Light(CourtClock.SURGE);
                lip.viewpoint(0, 1.62, 14);
                lip.emit(scene(CourtClock.SURGE), CourtClock.contact(CourtClock.SURGE, i) + dt, low);
                assertTrue(lip.lip > .4 && lip.highest > 2.5);
            }
        }
    }

    @Test
    public void crossingKeepsBothTiersOfBladesVisibleWithoutWhitingOutTheVictim() {
        for (boolean low : new boolean[] { true, false }) {
            for (int hit = 0; hit < 3; hit++) {
                CourtScene cuts = scene(CourtClock.CROSS);
                int at = CourtClock.contact(CourtClock.CROSS, hit);
                Light near = new Light(CourtClock.CROSS);
                near.viewpoint(0, 1.62, 14);
                near.emit(cuts, at, low);
                Light far = new Light(CourtClock.CROSS);
                far.viewpoint(8, 6, 25);
                far.emit(cuts, at, low);
                assertTrue(near.curtain > .1 && near.curtain < .25);
                assertTrue(far.curtain > .7);
                // Two straight blades originate on opposite sides of the crown.
                assertEquals(3, far.anchors);
                assertEquals(3, near.anchors);
                assertEquals(33, far.crest, .001);
                assertEquals(far.crest, near.crest, .001);
            }
        }
    }

    @Test
    public void crossingSweepsFromEndToEndAndReachesTheIntersectionOnContact() {
        for (int zone = 0; zone < CourtClock.zones(CourtClock.CROSS); zone++) {
            CourtClock.Area cut = CourtClock.area(CourtClock.CROSS, zone);
            double previous = -.5;
            for (int frame = -24; frame <= 24; ++frame) {
                double front = CourtLight.front(frame / 4.);
                assertTrue(front >= previous);
                assertTrue(cut.contains(cut.x + cut.sin * front * cut.depth, cut.z + cut.cos * front * cut.depth, 0));
                if (frame % 12 == 0) assertEquals(Math.signum(frame) * .5, front, 1e-9);
                previous = front;
            }
        }
    }

    @Test
    public void firstShockTravelsOutFromTheCenterAndOnlyTheLastShockReverses() {
        for (double field : new double[] { 26, 36 }) {
            assertEquals(0, CourtScene.wavefront(0, 0, field));
            assertEquals(16, CourtScene.wavefront(1, 0, field));
            assertEquals(16, CourtScene.wavefront(2, 0, field));
            assertEquals(field, CourtScene.wavefront(1, 11, field));
            for (double age = 0; age <= 20; age += .25) {
                double first = CourtScene.wavefront(0, age, field);
                double second = CourtScene.wavefront(1, age, field);
                double third = CourtScene.wavefront(2, age, field);
                assertTrue(first >= 0 && first <= 16);
                assertTrue(second >= 16 && second <= field);
                assertEquals(16, first + third, 1e-9);
                assertTrue(CourtScene.wavefront(0, age + .25, field) >= first);
                assertTrue(CourtScene.wavefront(1, age + .25, field) >= second);
            }
        }
    }

    @Test
    public void fractureClimbsAboveTheRingWithoutShadersAndClosesAsTheCourtRecovers() {
        CourtScene scene = scene(CourtClock.RIFT);
        int impact = CourtClock.contact(CourtClock.RIFT, 2);
        for (boolean low : new boolean[] { true, false }) {
            for (int tick = 0; tick <= CourtClock.end(CourtClock.RIFT); ++tick) {
                double force = CourtLight.fracture(tick);
                assertTrue(force >= 0 && force <= 1);
                if (tick <= 166 || tick >= 231) assertEquals(0, force);
                if (tick == impact) assertEquals(1, force);
                Light fallback = new Light(CourtClock.RIFT);
                fallback.viewpoint(0, 1.62, 17);
                fallback.emit(scene, tick, low);
                if (tick == impact) assertTrue(fallback.highest > 35 && fallback.wash >= 12);
                if (tick >= 231) assertTrue(fallback.highest < 16);
            }
        }
    }

    @Test
    public void everyLiveRiftHasFullWidthUntilItsLastPulse() {
        int skill = CourtClock.RIFT;
        CourtScene scene = scene(skill);
        for (int beat = 1; beat < 3; ++beat) {
            int start = CourtClock.contact(skill, beat), end = CourtClock.through(skill, beat);
            int first = CourtClock.firstZone(skill, beat), last = CourtClock.firstZone(skill, beat + 1);
            for (int t = start; t <= end; ++t) {
                assertEquals((t - start) % 12 == 0, CourtLight.riftPulse(beat, t) == 1);
                int[] corners = { 0 };
                CourtLight capture = new CourtLight(skill) {

                    @Override
                    void vertex(double x, double y, double z, double u, double v, int rgb, double alpha) {
                        if (y != .101 || v != 3) return;
                        CourtClock.Area a = CourtClock.area(skill, first + corners[0]++ / 4);
                        assertEquals(1, alpha, 1e-9);
                        assertEquals(.5 * a.width, Math.abs((x - a.x) * a.cos - (z - a.z) * a.sin), 1e-8);
                        assertEquals(.5 * a.depth, Math.abs((x - a.x) * a.sin + (z - a.z) * a.cos), 1e-8);
                    }
                };
                capture.emit(scene, t, t % 2 == 0);
                assertEquals(4 * (last - first), corners[0]);
            }
        }
    }

    @Test
    public void bloodHeatPulsesEightTimesAcrossSubsequentCasts() {
        for (int tick = 0; tick <= 208; tick++) {
            boolean hit = tick >= 20 && tick <= 160 && tick % 20 == 0;
            assertEquals(hit, CourtHeat.pulse(tick) == 1);
            if (hit) {
                assertTrue(CourtHeat.conduction(tick, 0) > CourtHeat.conduction(tick, 3));
                assertTrue(CourtHeat.conduction(tick + 3, 3) > CourtHeat.conduction(tick + 3, 0));
            }
            if (tick >= 165) assertEquals(0, CourtHeat.conduction(tick, 3), .001);
        }
    }
}
