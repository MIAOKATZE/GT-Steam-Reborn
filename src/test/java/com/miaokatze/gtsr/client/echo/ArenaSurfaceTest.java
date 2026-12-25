// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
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
    void everyFootprintKeepsItsRefugeAndReturnsAllPavingBeforeExpiry() {
        for (Style style : Style.values()) for (int shape = 0; shape <= CombatGeometry.CHAIN; shape++) {
            CombatGeometry g = new CombatGeometry(
                shape,
                -19.3,
                74,
                7,
                22,
                -15,
                7,
                shape == CombatGeometry.RING ? 5 : 0);
            for (int seed = 0; seed < 64; seed++) {
                ArenaSurface fx = new ArenaSurface(style, 17, 0);
                fx.scatter(g, seed, 10, 3, 0, 0, 75, 0, FLAT);
                assertTrue(fx.size > 0 && fx.size <= fx.probes && fx.probes <= 17);
                Set<Long> occupied = new HashSet<>();
                for (int i = 0; i < fx.size; i++) {
                    Tile tile = fx.tiles[i];
                    assertTrue(occupied.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                    assertTrue(g.contains(tile.x + .5, g.y, tile.z + .5));
                    assertTrue(tile.start >= 0 && tile.end > tile.start && tile.end <= 10);
                    // These three use tick-end age 1 and Core's asymmetrical impulse.
                    boolean impulse = style == Style.FOUNDRY || style == Style.MIRROR || style == Style.COURT;
                    double start = tile.start + (impulse ? 1 : 0), end = tile.end + (impulse ? 1 : 0);
                    double peak = start + (end - start) * (impulse ? 4.7 / (3 * 6.35) : .5);
                    assertTrue(end <= 10);
                    assertEquals(style == Style.COURT ? .34 : 1, tile.scale(peak), 1e-12);
                    assertTrue(tile.height > 0 && tile.height < 1);
                    assertTrue(style == Style.MIRROR ? tile.angle < 0 : tile.angle > 0);
                    double still = style == Style.MIRROR ? 1 - ArenaSurface.SPLIT
                        : style == Style.COURT ? 1 - CourtClock.FREEZE : 0;
                    for (double age : new double[] { still, start, end, 10 }) {
                        assertEquals(0, tile.scale(age), 1e-12);
                    }
                }
            }
        }
    }

    @Test
    void courtOnlyRaisesFrozenPlanesAndCannotDuplicateTheCrossing() {
        ArenaSurface[] strokes = new ArenaSurface[2];
        Set<Long> cells = new HashSet<>();
        for (int side = 0; side < 2; side++) {
            CombatGeometry cross = new CombatGeometry(
                CombatGeometry.LINE,
                side == 0 ? -45 : 0,
                82,
                side == 0 ? 0 : -45,
                side == 0 ? 45 : 0,
                side == 0 ? 0 : 45,
                5,
                0);
            ArenaSurface cut = new ArenaSurface(Style.COURT, 24, 0);
            cut.scatter(cross, 34 + side, CourtClock.AFTER, 8, 0, 0, 83, 0, FLAT, strokes);
            strokes[side] = cut;
            assertTrue(cut.size > 0 && cut.probes <= 10);
            for (int i = 0; i < cut.size; i++) {
                Tile tile = cut.tiles[i];
                assertTrue(cells.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                assertTrue(cross.contains(tile.x + .5, cross.y, tile.z + .5));
                assertEquals(0, tile.scale(1 - CourtClock.FREEZE));
                assertEquals(1, tile.scale(-.5), 1e-12);
                assertTrue(tile.tilt(-.5, tile.scale(-.5)) > 0);
                assertEquals(0, tile.scale(1));
                assertTrue(tile.tilt(3, tile.scale(3)) < 0);
                assertEquals(0, tile.scale(CourtClock.AFTER));
            }
        }
    }

    @Test
    void mirrorInversionRaisesFirstThenSlamsAndTheGazeNeverWakesPaving() {
        for (int beat = 0; beat < 3; beat++) {
            CombatGeometry plate = new CombatGeometry(
                beat == 1 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
                0,
                83,
                0,
                0,
                0,
                beat == 1 ? 7 : beat == 2 ? 26 : 24,
                beat == 1 ? 0 : beat == 2 ? 8 : 6);
            ArenaSurface paving = new ArenaSurface(Style.MIRROR, 20, 0);
            paving.direction = beat;
            paving.scatter(plate, 32 + beat, 12, 3, 0, 0, 84, 0, FLAT);
            assertTrue(paving.size > 0);
            for (int i = 0; i < paving.size; i++) {
                Tile tile = paving.tiles[i];
                assertTrue(plate.contains(tile.x + .5, 83, tile.z + .5));
                assertEquals(0, tile.scale(1 - ArenaSurface.SPLIT));
                assertEquals(beat == 0 ? .22 : 1, tile.scale(0), 1e-12);
                assertEquals(0, tile.scale(1));
                double peak = 1 + tile.start + (tile.end - tile.start) * 4.7 / (3 * 6.35);
                assertEquals(beat == 0 ? 1 : .16, tile.scale(peak), 1e-12);
                assertTrue(tile.tilt(0, tile.scale(0)) > 0 && tile.tilt(peak, tile.scale(peak)) < 0);
                assertEquals(0, tile.scale(12));
            }
        }
        ArenaSurface gaze = new ArenaSurface(Style.MIRROR, 20, 0);
        CombatGeometry cone = new CombatGeometry(CombatGeometry.CONE, 0, 83, 0, 1, 0, 44, 0);
        gaze.scatter(cone, 32, 12, 6, 0, 0, 84, 0, FLAT);
        assertEquals(0, gaze.probes);
    }

    @Test
    void wingRingsDriveOppositeTangentsAndSilkKeepsTheGapClear() {
        CombatGeometry ring = new CombatGeometry(CombatGeometry.RING, 0, 84, 0, 0, 0, 16, 6);
        for (int beat = 0; beat < 2; beat++) {
            int sign = beat == 0 ? -1 : 1;
            ArenaSurface wing = new ArenaSurface(Style.HIVE, 24, 0);
            wing.direction = beat;
            wing.scatter(ring, 32 + beat, 10, 6, 0, 0, 85, 0, FLAT);
            assertTrue(wing.size > 0);
            for (int i = 0; i < wing.size; i++) {
                Tile tile = wing.tiles[i];
                assertEquals(-sign * (tile.z + .5), tile.dx);
                assertEquals(sign * (tile.x + .5), tile.dz);
                assertEquals(0, tile.scale(10));
            }
            CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, -45, 84, sign * 14.5, 45, sign * 14.5, 13, 0);
            ArenaSurface silk = new ArenaSurface(Style.HIVE, 24, 0);
            silk.scatter(lane, 32 + beat, 10, 9, 0, 0, 85, 0, FLAT);
            assertTrue(silk.size > 0 && silk.size <= 12);
            for (int i = 0; i < silk.size; i++) {
                Tile tile = silk.tiles[i];
                assertTrue(sign * (tile.z + .5) >= 2.5 && sign * tile.dz < 0);
                assertEquals(0, tile.scale(6));
            }
        }
    }

    @Test
    void chargeStopsItsFootprintAtTheActualShoulderAndOnlyTouchedPavingSettles() {
        double step = FoundryClock.CHARGE_STEP, reach = step * FoundryClock.CHARGE_STEPS + FoundryClock.SHOULDER;
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, 0, 82, 0, reach, 0, FoundryClock.SHOULDER, 0);
        assertNull(ArenaSurface.sweep(lane, 0, 0, 0, 1.25));
        assertNull(ArenaSurface.sweep(lane, 5, 0, 4, .25));
        ArenaSurface surface = new ArenaSurface(Style.FOUNDRY, 64, 0);
        surface.scatter(lane, 32, FoundryClock.CHARGE_STEPS, 2, 0, 0, 82, 0, FLAT);
        int touched = 0;
        for (int i = 0; i < 7; i++) {
            double after = (i + 1) * step;
            CombatGeometry front = ArenaSurface.sweep(lane, i * step, -.3, after, .2);
            assertEquals(i * step, front.x, 1e-6);
            assertEquals(0, front.z, 1e-6);
            assertEquals(after + FoundryClock.SHOULDER, front.tx, 1e-6);
            assertEquals(0, front.tz, 1e-6);
            surface.advanceCharge(front, i);
        }
        for (int i = 0; i < surface.size; i++) {
            Tile tile = surface.tiles[i];
            if (tile.x + .5 > 7 * step + FoundryClock.SHOULDER) {
                for (int age = 1; age < 26; age++) assertEquals(0, tile.scale(age));
            } else {
                touched++;
                assertTrue(tile.scale(tile.start + 2) > 0);
                assertEquals(0, tile.scale(8 + ArenaSurface.TRACK_RETURN));
            }
        }
        assertTrue(touched > 0 && touched < surface.size);
        assertEquals(reach, ArenaSurface.sweep(lane, 14.95, 0, 17, 0).tx, 1e-6);
    }

    @Test
    void pairedRailsLeaveTheAisleBareAndRetireTheirHotEdgesAfterContact() {
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> y);
        for (int side : new int[] { -1, 1 }) {
            int sequence = side < 0 ? 32 : 33;
            CombatGeometry rail = new CombatGeometry(CombatGeometry.LINE, -45, 82, side * 14.7, 45, side * 14.7, 13, 0);
            ArenaSurface surface = new ArenaSurface(Style.FOUNDRY, 64, 0);
            surface.scatter(rail, sequence, 10, 8, 0, 0, 82, 0, FLAT);
            assertTrue(surface.size > 0 && surface.size <= 18);
            for (int i = 0; i < surface.size; i++) {
                Tile tile = surface.tiles[i];
                assertTrue(side * (tile.z + .5) > 1.7 && side * tile.dz > 0);
            }
            for (boolean compact : new boolean[] { true, false }) {
                for (int age : new int[] { 0, 3 }) {
                    mesh.build(Style.FOUNDRY, rail, 8, 1, age, 10, compact, 0, 0, sequence, 2);
                    int hot = 0;
                    for (int i = 0; i < mesh.size; i++) {
                        assertTrue(side * mesh.z[i] >= 1.7 - 1e-6);
                        if (i < mesh.solid && mesh.rgb[i] == Style.FOUNDRY.light && mesh.alpha[i] > .5) hot++;
                    }
                    assertEquals(age == 0, hot > 0);
                }
            }
        }
    }

    @Test
    void longCutsSampleNearTheObserverWithStableParticleReduction() {
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, -64, 82, 0, 64, 0, 1.5, 0);
        ArenaSurface full = new ArenaSurface(Style.FOUNDRY, 64, 0);
        ArenaSurface reduced = new ArenaSurface(Style.FOUNDRY, 64, 1);
        for (ArenaSurface fx : new ArenaSurface[] { full, reduced }) fx.scatter(lane, 112, 10, 3, 0, 0, 82, 0, FLAT);
        assertTrue(reduced.size > 0 && reduced.size < full.size);
        for (int i = 0; i < reduced.size; i++) {
            assertEquals(full.tiles[i].x, reduced.tiles[i].x);
            assertEquals(full.tiles[i].z, reduced.tiles[i].z);
            assertEquals(full.tiles[i].start, reduced.tiles[i].start);
        }
        ArenaSurface distant = new ArenaSurface(Style.FOUNDRY, 64, 0);
        distant.scatter(lane, 112, 10, 3, 0, 0, 82, -80, FLAT);
        assertEquals(0, distant.probes);
        ArenaSurface missing = new ArenaSurface(Style.FOUNDRY, 3, 0);
        missing.scatter(lane, 112, 10, 3, 0, 0, 82, 0, (x, y, z) -> null);
        assertTrue(missing.probes > 0 && missing.probes <= 3);
        assertEquals(0, missing.size);
    }

    @Test
    void verdictSharesCellsAcrossFourSlotsWithoutSpendingProbesTwice() {
        CombatGeometry[] fields = { new CombatGeometry(CombatGeometry.POINT, 154.9, 84, 142.8, 0, 0, 5.25, 0),
            new CombatGeometry(CombatGeometry.RING, 154.9, 84, 142.8, 0, 0, 32, 7.25),
            new CombatGeometry(CombatGeometry.LINE, 122.9, 84, 142.8, 186.9, 142.8, 1.55, 0),
            new CombatGeometry(CombatGeometry.LINE, 154.9, 84, 110.8, 154.9, 174.8, 1.55, 0) };
        for (int level = 0; level <= 2; level++) {
            ArenaSurface[] peers = new ArenaSurface[4];
            Set<Long> occupied = new HashSet<>();
            for (int i = 0; i < 4; i++) {
                ArenaSurface fx = new ArenaSurface(Style.ROYAL, 64, level);
                fx.scatter(fields[i], 48 + i, 16, EntitySilentKing.SKILL_VERDICT, 0, 155, 86, 143, (x, y, z) -> {
                    assertTrue(occupied.add((long) x << 32 | (z & 0xffffffffL)));
                    return new Tile(x, z, null);
                }, peers);
                assertEquals(level == 0 ? 8 : 4, fx.size);
                assertEquals(fx.size, fx.probes);
                peers[i] = fx;
            }
        }
    }

    @Test
    void edictPinchesTheAisleFromOutsideAndFlattensAtContact() {
        for (int slot = 0; slot < 2; slot++) {
            double z = slot == 0 ? -19.1 : 19.1;
            CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, -38, 84, z, 38, z, 18, 0);
            ArenaSurface fx = new ArenaSurface(Style.ROYAL, 64, 2);
            fx.scatter(lane, slot, 14, EntitySilentKing.SKILL_EDICT, 0, 0, 86, 0, FLAT);
            assertTrue(fx.size > 4 && fx.size <= 8);
            for (int i = 0; i < fx.size; i++) {
                Tile tile = fx.tiles[i];
                assertTrue((tile.z + .5) * tile.dz <= -2);
                assertTrue(tile.scale(0) > tile.scale(-3));
                assertEquals(0, tile.scale(1));
            }
        }
    }

    @Test
    void tractionUsesTheSignalledWorldAxisEvenWhenTheSecondMarkReverses() {
        CombatGeometry g = new CombatGeometry(CombatGeometry.POINT, 0, 84, 0, 0, 0, 3.25, 0);
        for (int axis = 1; axis <= 5; axis++) {
            ArenaSurface fx = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 2);
            fx.direction = axis;
            fx.scatter(g, 32, 14, EntitySilentKing.SKILL_SWEEP, 0, 1, 86, 0, FLAT);
            assertTrue(fx.size > 0);
            for (int i = 0; i < fx.size; i++) {
                Tile tile = fx.tiles[i];
                assertEquals(axis == 2 ? -1 : axis == 3 ? 1 : 0, tile.dx);
                assertEquals(axis == 4 ? -1 : axis == 5 ? 1 : 0, tile.dz);
                assertTrue(tile.scale(2.5) > 0);
                assertEquals(0, tile.scale(8));
            }
        }
    }

    @Test
    void domainBarsFollowTheActualBodyAndReverseOutsideTheAisle() {
        for (int beat = 0; beat <= 1; beat++) {
            CombatGeometry g = new CombatGeometry(
                beat == 0 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
                .5,
                84,
                .5,
                0,
                0,
                beat == 0 ? 3 : 17,
                beat == 0 ? 0 : 6);
            ArenaSurface fx = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 2);
            fx.scatter(g, beat * 4, 24, EntitySilentKing.SKILL_SHOCK, 0, 0, 86, 0, FLAT);
            assertEquals(8, fx.size);
            for (int i = 0; i < fx.size; i++) {
                Tile tile = fx.tiles[i];
                assertEquals(1, Math.abs(tile.dx) + Math.abs(tile.dz));
                assertTrue(
                    beat == 0 ? Math.max(Math.abs(tile.x), Math.abs(tile.z)) == 5 && tile.angle < 0
                        : g.contains(tile.x + .5, g.y, tile.z + .5) && tile.angle > 0);
                assertTrue(tile.scale(0) > 0 && tile.scale(4) > .5);
                assertEquals(0, tile.scale(12));
            }
        }
    }

    @Test
    void meteorOnlyPeelsTheLockedCollarAndSettlesItsRim() {
        CombatGeometry g = new CombatGeometry(CombatGeometry.POINT, 0, 84, 0, 0, 0, 8, 0);
        ArenaSurface fx = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 0);
        fx.scatter(g, 1900000032, ArenaSurface.LOCKED, EntitySilentKing.SKILL_CROWN, 0, 1, 86, 0, FLAT);
        assertTrue(fx.size >= 12 && fx.probes <= 20);
        for (int i = 0; i < fx.size; i++) {
            Tile tile = fx.tiles[i];
            assertTrue(tile.meteor && Math.hypot(tile.dx, tile.dz) > 4.7);
            assertEquals(0, tile.scale(1 - ArenaSurface.LOCKED));
            assertTrue(tile.scale(-10) > .3 && tile.tilt(-10, 1) > 0);
            assertEquals(0, tile.scale(1));
            assertTrue(tile.scale(4) > .7 && tile.tilt(4, 1) < 0);
            assertEquals(0, tile.scale(20));
        }
    }

    @Test
    void linkedCutSkipsMeteorCellsBeforeProbingAndRefillsItsBlade() {
        CombatGeometry disk = new CombatGeometry(CombatGeometry.POINT, .5, 84, .5, 0, 0, 8, 0);
        double angle = Math.atan2(3, -14) + Math.PI / 4;
        double x = 21 * Math.cos(angle), z = 21 * Math.sin(angle);
        CombatGeometry blade = new CombatGeometry(CombatGeometry.LINE, .5 - x, 84, .5 - z, .5 + x, .5 + z, 2.65, 0);
        Set<Long> occupied = new HashSet<>();
        ArenaSurface.Sampler floor = (bx, by, bz) -> {
            assertTrue(occupied.add((long) bx << 32 | (bz & 0xffffffffL)));
            return new Tile(bx, bz, null);
        };
        ArenaSurface meteor = new ArenaSurface(Style.ROYAL, 64, 0);
        meteor.scatter(disk, 1900000032, ArenaSurface.LOCKED, EntitySilentKing.SKILL_CROWN, 0, 1, 86, 0, floor);
        assertTrue(occupied.contains(-4L << 32 | (-4 & 0xffffffffL)));
        ArenaSurface cut = new ArenaSurface(Style.ROYAL, 64, 0);
        cut.scatter(blade, 32, 32, EntitySilentKing.SKILL_SEAL, 0, 1, 86, 0, floor, meteor);
        assertEquals(20, cut.size);
        assertEquals(cut.size, cut.probes);
    }

    @Test
    void pressureFoldsInwardThenKicksBothFlanksInReverse() {
        for (int beat = 0; beat < 2; beat++) {
            CombatGeometry field = new CombatGeometry(
                beat == 0 ? CombatGeometry.POINT : CombatGeometry.RING,
                -8.5,
                148,
                .5,
                0,
                0,
                beat == 0 ? 3.25 : 12,
                beat == 0 ? 0 : 2.75);
            ArenaSurface full = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 0);
            ArenaSurface low = new ArenaSurface(Style.ROYAL, ArenaSurface.MAX_TILES, 2);
            for (ArenaSurface fx : new ArenaSurface[] { full, low }) {
                fx.scatter(
                    field,
                    32 + 4 * beat,
                    RoyalCrush.AFTER,
                    EntitySilentKing.SKILL_ECHO,
                    Math.PI,
                    -15,
                    149,
                    0,
                    FLAT);
            }
            assertEquals(8, low.size);
            assertTrue(full.size > low.size && full.probes <= 20);
            Set<Long> occupied = new HashSet<>();
            boolean outside = false, inside = false, left = false, right = false;
            double begin = 1 - RoyalCrush.LOAD;
            for (int i = 0; i < full.size; i++) {
                Tile tile = full.tiles[i];
                assertTrue(occupied.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                assertTrue(field.contains(tile.x + .5, field.y, tile.z + .5));
                assertTrue(tile.crush && tile.start >= 0 && tile.start <= 1);
                if (i < low.size) {
                    assertEquals(tile.x, low.tiles[i].x);
                    assertEquals(tile.z, low.tiles[i].z);
                    left |= tile.dz < 0 && tile.height > .58;
                    right |= tile.dz > 0 && tile.height > .58;
                }
                assertEquals(0, tile.scale(begin));
                double folded = tile.scale(begin + 8);
                assertTrue(folded * tile.height < .18 && tile.tilt(begin + 8, folded) > 0);
                outside |= tile.scale(begin + 2) > 0 && tile.scale(begin + 12.5) == 0;
                inside |= tile.scale(begin + 2) == 0 && tile.scale(begin + 12.5) > 0;
                assertEquals(0, tile.scale(1));
                double peak = 1 + 1.6 * (1 - tile.start) + (6 + 2 * tile.start) * 4.7 / (3 * 6.35);
                assertEquals(1, tile.scale(peak), 1e-10);
                assertTrue(tile.tilt(peak, tile.scale(peak)) < 0 && tile.height < .8);
                assertEquals(0, tile.scale(1 + RoyalCrush.AFTER));
            }
            assertTrue(outside && inside && left && right);
        }
    }

    @Test
    void theSamePavingDriftsRisesAndReturnsOnTheCapturedPlayersClock() {
        for (int beat = 0; beat < 4; beat++) {
            CombatGeometry field = new CombatGeometry(
                CombatGeometry.POINT,
                -8.5,
                148,
                .5,
                0,
                0,
                beat < 2 ? 4.25 : 4.75,
                0);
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
            assertEquals(beat == 0 ? 1.46 : 1.77, highest, 1e-10);
        }
    }
}
