// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.echo.ArenaSurface.Tile;
import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

class ArenaSurfaceTest {

    private static final ArenaSurface.Sampler FLAT = (x, y, z) -> new Tile(x, z, null);

    @Test
    void contactShadowSoftensWithoutCrossingAnUnsurveyedEdge() {
        ArenaSurface.Shade absent = (x, y, z, a) -> { throw new AssertionError("partial or grounded shadow"); };
        assertEquals(0, ArenaSurface.shadow(0, 0, 0, 0, 30, absent));
        assertEquals(0, ArenaSurface.shadow(0, 0, 0, 1, 29, absent));
        double lastAlpha = 1, lastCore = .5;
        for (double lift : new double[] { .22, 1, 1.8 }) {
            double[] core = new double[2];
            int[] count = new int[2];
            int used = ArenaSurface.shadow(-8, 4, 7, lift, 30, (x, y, z, alpha) -> {
                assertEquals(4, y);
                double r = Math.max(Math.abs(x + 8), Math.abs(z - 7));
                assertTrue(r <= .5);
                if (r == .5) {
                    assertEquals(0, alpha);
                    count[0]++;
                } else {
                    assertTrue(alpha > 0);
                    core[0] = alpha;
                    core[1] = r;
                    count[1]++;
                }
            });
            assertEquals(30, used);
            assertEquals(used, count[0] + count[1]);
            assertTrue(count[0] > 0 && count[1] > 0 && core[0] < lastAlpha && core[1] < lastCore);
            lastAlpha = core[0];
            lastCore = core[1];
        }
    }

    @Test
    void dedicatedScenesNeverSampleOrRaiseASecondFloor() {
        CombatGeometry disk = new CombatGeometry(CombatGeometry.POINT, .5, 75, .5, 0, 0, 7, 0);
        ArenaSurface.Sampler forbidden = (x, y, z) -> { throw new AssertionError("dedicated scene sampled twice"); };
        for (Style style : Style.values()) for (int slot = 0; slot <= 15; slot++) {
            if (style == Style.ROYAL
                && (slot == EntitySilentKing.SKILL_THRONE || slot == EntitySilentKing.SKILL_VERDICT)
                || style == Style.FOUNDRY && (slot == 1 || slot == 2 || slot == FoundryClock.SUNDER)
                || style == Style.HIVE && (slot == 2 || slot == 3 || slot == 4 || slot == 14)) continue;
            ArenaSurface fx = new ArenaSurface(style, ArenaSurface.MAX_TILES, 0);
            fx.scatter(disk, 32, 12, slot, 0, 0, 75, 0, forbidden);
            assertEquals(0, fx.probes);
            assertEquals(0, fx.size);
        }
        ArenaSurface fx = new ArenaSurface(Style.FOUNDRY, ArenaSurface.MAX_TILES, 0);
        fx.scatter(disk, 32, 0, FoundryClock.SUNDER, 0, 0, 75, 0, forbidden);
        assertEquals(0, fx.probes);
    }

    @Test
    void everyFootprintKeepsItsRefugeAndReturnsAllPavingBeforeExpiry() {
        for (int shape = 0; shape <= CombatGeometry.CHAIN; shape++) {
            CombatGeometry field = new CombatGeometry(
                shape,
                -19.3,
                74,
                7,
                22,
                -15,
                7,
                shape == CombatGeometry.RING ? 5 : 0);
            for (int slot : new int[] { 1, FoundryClock.SUNDER }) checkSurface(field, Style.FOUNDRY, slot);
            for (int slot : new int[] { 2, 3, 4, 14 }) checkSurface(field, Style.HIVE, slot);
        }
    }

    private static void checkSurface(CombatGeometry g, Style style, int slot) {
        boolean forge = style == Style.FOUNDRY;
        for (int seed = 0; seed < 64; seed++) {
            ArenaSurface fx = new ArenaSurface(style, 17, 0);
            fx.scatter(g, seed, 10, slot, 0, 0, 75, 0, FLAT);
            assertTrue(fx.size > 0 && fx.size <= fx.probes && fx.probes <= 17);
            Set<Long> occupied = new HashSet<>();
            for (int i = 0; i < fx.size; i++) {
                Tile tile = fx.tiles[i];
                assertTrue(occupied.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                assertTrue(g.contains(tile.x + .5, g.y, tile.z + .5));
                assertTrue(tile.start >= 0 && tile.end > tile.start);
                // Foundry impulses begin on the tick-end decrement. Hive sacs retain their softer symmetric lift.
                double start = tile.start + (forge ? 1 : 0), end = tile.end + (forge ? 1 : 0);
                double peak = start + (end - start) * (forge ? 4.7 / (3 * 6.35) : .5);
                assertTrue(end <= 10);
                assertEquals(1, tile.scale(peak), 1e-12);
                assertTrue(tile.height > 0 && tile.height < 1 && tile.angle > 0);
                for (double age : new double[] { 0, start, end, 10 }) {
                    assertEquals(0, tile.scale(age), 1e-12);
                }
            }
        }
    }

    @Test
    void simultaneousImpactsOnlyProbeTheirOwnCells() {
        CombatGeometry disk = new CombatGeometry(CombatGeometry.POINT, 0, 82, 0, 0, 0, 3.6, 0);
        Set<Long> occupied = new HashSet<>();
        ArenaSurface first = new ArenaSurface(Style.FOUNDRY, 16, 0);
        ArenaSurface second = new ArenaSurface(Style.FOUNDRY, 16, 0);
        ArenaSurface.Sampler floor = (x, y, z) -> {
            assertTrue(occupied.add((long) x << 32 | (z & 0xffffffffL)));
            return new Tile(x, z, null);
        };
        first.scatter(disk, 32, 10, 1, 0, 1, 82, 0, floor);
        second.scatter(disk, 64, 10, 1, 0, 1, 82, 0, floor, first);
        assertTrue(first.size > 0 && second.size > 0);
        assertEquals(first.size + second.size, occupied.size());
    }

    @Test
    void chargeStopsItsFootprintAtTheActualShoulderAndOnlyTouchedPavingSettles() {
        double step = FoundryClock.CHARGE_STEP, reach = FoundryClock.TRAVEL + FoundryClock.FRONT;
        CombatGeometry lane = FoundryClock.shoulder(0, 82, 0, 1, 0, FoundryClock.TRAVEL);
        CombatGeometry start = ArenaSurface.sweep(lane, 0, 0, 0, 0);
        assertEquals(1.5, start.x, 1e-6);
        assertEquals(4.5, start.tx, 1e-6);
        assertNull(ArenaSurface.sweep(lane, 5, 0, 4, .25));
        ArenaSurface surface = new ArenaSurface(Style.FOUNDRY, 64, 0);
        surface.scatter(lane, 32, FoundryClock.CHARGE_STEPS + 1, 2, 0, 0, 82, 0, FLAT);
        surface.advanceCharge(start, 0);
        int touched = 0;
        for (int i = 0; i < 7; i++) {
            double after = (i + 1) * step;
            CombatGeometry front = ArenaSurface.sweep(lane, i * step, -.3, after, .2);
            assertEquals(after + FoundryClock.BACK, front.x, 1e-6);
            assertEquals(0, front.z, 1e-6);
            assertEquals(after + FoundryClock.FRONT, front.tx, 1e-6);
            assertEquals(0, front.tz, 1e-6);
            surface.advanceCharge(front, i);
        }
        for (int i = 0; i < surface.size; i++) {
            Tile tile = surface.tiles[i];
            if (tile.x + .5 > 7 * step + FoundryClock.FRONT) {
                for (int age = 1; age < 26; age++) assertEquals(0, tile.scale(age));
            } else {
                touched++;
                assertTrue(tile.scale(tile.start + 2) > 0);
                assertEquals(0, tile.scale(8 + ArenaSurface.TRACK_RETURN));
            }
        }
        assertTrue(touched > 0 && touched < surface.size);
        assertEquals(reach, ArenaSurface.sweep(lane, 17.4, 0, 18, 0).tx, 1e-6);
    }

    @Test
    void longCutsSampleNearTheObserverWithStableParticleReduction() {
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, -64, 82, 0, 64, 0, 1.5, 0);
        ArenaSurface full = new ArenaSurface(Style.FOUNDRY, 64, 0);
        ArenaSurface reduced = new ArenaSurface(Style.FOUNDRY, 64, 1);
        for (ArenaSurface fx : new ArenaSurface[] { full, reduced })
            fx.scatter(lane, 112, 10, FoundryClock.SUNDER, 0, 0, 82, 0, FLAT);
        assertTrue(reduced.size > 0 && reduced.size < full.size);
        for (int i = 0; i < reduced.size; i++) {
            assertEquals(full.tiles[i].x, reduced.tiles[i].x);
            assertEquals(full.tiles[i].z, reduced.tiles[i].z);
            assertEquals(full.tiles[i].start, reduced.tiles[i].start);
        }
        ArenaSurface distant = new ArenaSurface(Style.FOUNDRY, 64, 0);
        distant.scatter(lane, 112, 10, FoundryClock.SUNDER, 0, 0, 82, -80, FLAT);
        assertEquals(0, distant.probes);
        ArenaSurface missing = new ArenaSurface(Style.FOUNDRY, 3, 0);
        missing.scatter(lane, 112, 10, FoundryClock.SUNDER, 0, 0, 82, 0, (x, y, z) -> null);
        assertTrue(missing.probes > 0 && missing.probes <= 3);
        assertEquals(0, missing.size);
    }

    @Test
    void verdictSamplesOnlyTheCurrentColumnOrDisk() {
        for (int level = 0; level <= 2; level++) {
            for (int beat = 0; beat < 5; beat++) {
                double x = beat == 0 ? -8 : beat == 1 ? 8 : 0;
                CombatGeometry zone = beat < 3 ? new CombatGeometry(CombatGeometry.LINE, x, 84, 8, x, 20, 3, 0)
                    : new CombatGeometry(CombatGeometry.POINT, x, 84, 14, 0, 0, beat == 3 ? 7 : 9, 0);
                ArenaSurface fx = new ArenaSurface(Style.ROYAL, 64, level);
                Set<Long> occupied = new HashSet<>();
                fx.scatter(zone, 32 + beat * 4, 12, EntitySilentKing.SKILL_VERDICT, 0, 0, 86, 14, (bx, y, bz) -> {
                    assertTrue(occupied.add((long) bx << 32 | (bz & 0xffffffffL)));
                    assertTrue(zone.contains(bx + .5, y, bz + .5));
                    return new Tile(bx, bz, null);
                });
                assertEquals(beat == 3 ? 0 : level == 0 ? 8 : 4, fx.size);
                for (int i = 0; i < fx.size; i++) {
                    Tile tile = fx.tiles[i];
                    assertEquals(0, tile.scale(-9));
                    assertTrue(tile.scale(-2) > 0);
                    assertEquals(0, tile.scale(1));
                    assertTrue(tile.scale(4) > 0);
                    assertEquals(0, tile.scale(12));
                }
                assertEquals(fx.size, fx.probes);
            }
        }
    }

    @Test
    void theSamePavingDriftsRisesAndReturnsOnTheCapturedPlayersClock() {
        for (int beat = 0; beat < 2; beat++) {
            CombatGeometry field = new CombatGeometry(CombatGeometry.POINT, -8.5, 148, .5, 0, 0, 4.25, 0);
            ArenaSurface full = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 0);
            ArenaSurface low = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 2);
            for (ArenaSurface fx : new ArenaSurface[] { full, low }) {
                fx.scatter(
                    field,
                    32 + 4 * beat,
                    RoyalGravity.HOLD + 5,
                    EntitySilentKing.SKILL_THRONE,
                    Math.PI,
                    -15,
                    149,
                    0,
                    FLAT);
            }
            if ((beat & 1) != 0) {
                assertEquals(0, full.probes);
                assertEquals(0, low.probes);
                continue;
            }
            assertEquals(8, low.size);
            assertEquals(16, full.size);
            Set<Long> occupied = new HashSet<>();
            double highest = 0;
            for (int i = 0; i < full.size; i++) {
                Tile tile = full.tiles[i];
                assertTrue(occupied.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                assertTrue(field.contains(tile.x + .5, field.y, tile.z + .5));
                assertEquals(tile.x + .5 - field.x, tile.dx);
                assertEquals(tile.z + .5 - field.z, tile.dz);
                assertTrue(i % 2 == 0 ? tile.dz <= -2 : tile.dz >= 2);
                assertTrue(tile.height > 0 && tile.height * 1.03 <= 2 && tile.angle > 0);
                highest = Math.max(highest, tile.height);
                if (i < low.size) {
                    assertEquals(tile.x, low.tiles[i].x);
                    assertEquals(tile.z, low.tiles[i].z);
                    assertEquals(tile.start, low.tiles[i].start);
                }
                // The tick-end decrement puts age 1 at the instant the warning becomes a catch.
                assertEquals(0, tile.scale(1 - ArenaSurface.DRIFT));
                assertTrue(tile.scale(-2) > 0 && tile.scale(-2) < tile.scale(1));
                assertEquals(.11, tile.scale(1), 1e-10);
                for (int t = RoyalGravity.APEX + 1; t <= RoyalGravity.FALL; t++) {
                    assertEquals(1, tile.scale(1 + t), .031);
                }
                for (int t = RoyalGravity.FALL; t < RoyalGravity.HOLD; t++) {
                    assertEquals(RoyalGravity.rise(t), tile.scale(1 + t), .031);
                }
                int slam = 1 + RoyalGravity.contact(beat + 1) - RoyalGravity.contact(beat);
                assertEquals(0, tile.scale(slam));
                assertEquals(.09, tile.scale(slam + 4.7 / 6.35), 1e-10);
                assertEquals(0, tile.scale(slam + 3));
                assertEquals(0, tile.scale(RoyalGravity.HOLD + 5));
            }
            assertEquals(1.46, highest, 1e-10);
        }
    }
}
