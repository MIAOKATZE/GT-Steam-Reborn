// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.commands.RuinLocateCommand;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.RelicShapes.Kind;

class FieldRuinsTest {

    @Test
    void smallRelicsNeverBecomeSavedOrSearchableSites() {
        RemasterData data = new RemasterData();
        for (Kind kind : Kind.values()) {
            String id = kind.name()
                .toLowerCase(java.util.Locale.ROOT);
            assertFalse(RemasterRollout.isActive(id));
            assertFalse(
                RuinLocateCommand.names()
                    .contains(id));
            RemasterSite relic = new RemasterSite(id, 0, 37L, 8, 70, 8);
            data.register(relic);
            assertTrue(
                data.inChunk(0, 0)
                    .isEmpty());
            assertFalse(data.isDirty());
        }
    }

    @Test
    void allLocalFormsAreReachableAndBelongToExactlyOneBiome() {
        Map<Kind, BiomeId> owners = new EnumMap<>(Kind.class);
        for (BiomeId biome : BiomeId.values()) {
            Set<Kind> found = new HashSet<>();
            for (int roll = 0; roll < 8; roll++) {
                for (int pick = 0; pick < 4; pick++) {
                    FieldRuins site = new FieldRuins(-9, 8, roll << 8 | pick << 4, false);
                    assertTrue(site.fit((x, z) -> 65, null));
                    found.add(site.kind(biome));
                    assertTrue(site.fit((x, z) -> z <= 5 ? 66 : z == 11 ? 64 : 65, null));
                    found.add(site.kind(biome));
                    assertTrue(site.fit((x, z) -> 65, (x, z) -> z < 5 ? 64 : -1));
                    found.add(site.kind(biome));
                    if (biome == BiomeId.FUMAROLE_SWAMP) assertEquals(Kind.PADDLE_WHEEL, site.kind(biome));
                    if (biome == BiomeId.SANZU_RIVER) assertEquals(Kind.SLIPWAY, site.kind(biome));
                }
            }
            found.removeIf(k -> k.ordinal() <= Kind.FLOODGATE.ordinal());
            assertEquals(biome.inSelector() ? 4 : 2, found.size(), biome.name());
            for (Kind kind : found) assertTrue(owners.put(kind, biome) == null, kind.name());
        }
        assertEquals(20, owners.size());
    }

    @Test
    void shorelineMustBeReachableFromTheBackWithinTheOwner() {
        FieldRuins site = new FieldRuins(-11, -6, 0L, false);
        assertTrue(site.fit((x, z) -> 67, (x, z) -> {
            assertEquals(-1, x >> 4);
            assertEquals(-1, z >> 4);
            return x == -4 ? 67 : -1;
        }));
        assertEquals(Kind.SLIPWAY, site.kind(BiomeId.SANZU_RIVER));
        Set<Integer> path = new HashSet<>();
        site.build(Kind.SLIPWAY, (x, y, z, key, meta, flags) -> {
            if (y == 67 && z == -6) path.add(x);
            return true;
        });
        assertTrue(path.contains(-14));
        assertTrue(site.fit((x, z) -> 67, (x, z) -> 61));
        assertEquals(Kind.LAKE_BEACON, site.kind(BiomeId.SANZU_RIVER));
        assertEquals(Kind.PEAT_RACK, site.kind(BiomeId.FUMAROLE_SWAMP));
    }

    @Test
    void differentGradesSelectDistinctWorksites() {
        FieldRuins site = new FieldRuins(8, 8, 0L, false);
        assertTrue(site.fit((x, z) -> 65, null));
        assertEquals(Kind.WEIGHBRIDGE, site.kind(BiomeId.RUSTED_STEPPE));
        assertEquals(Kind.SAWBENCH, site.kind(BiomeId.GEARWORK_FOREST));
        assertEquals(Kind.SUN_DIAL, site.kind(BiomeId.BRASS_WASTES));
        assertTrue(site.fit((x, z) -> z <= 5 ? 66 : z == 11 ? 64 : 65, null));
        assertEquals(Kind.TERRACE_BUTTRESS, site.kind(BiomeId.RUSTED_STEPPE));
        assertEquals(Kind.LOG_SLIDE, site.kind(BiomeId.GEARWORK_FOREST));
        assertEquals(Kind.SAND_BAFFLES, site.kind(BiomeId.BRASS_WASTES));
    }

    @Test
    void rewardAndFacingAreIndependentOfTheSilhouette() {
        for (int turn = 0; turn < 4; turn++) {
            for (int form = 0; form < 4; form++) {
                int[] counts = new int[3];
                for (int roll = 0; roll < 16; roll++) {
                    FieldRuins site = new FieldRuins(0, 0, turn << 6 | form << 4 | roll, true);
                    counts[site.reward()]++;
                    assertEquals(RelicShapes.Kind.values()[form], site.kind(BiomeId.RUSTED_STEPPE));
                }
                assertEquals(11, counts[0]);
                assertEquals(4, counts[1]);
                assertEquals(1, counts[2]);
            }
        }
    }

    @Test
    void everyOrientationFitsTheOwnerAndBuildsDownToUnevenGround() {
        int[] dx = { 0, 0, -1, 1 }, dz = { -1, 1, 0, 0 };
        for (int variant = 0; variant < 8; variant++) {
            int turn = variant & 3;
            long detail = turn << 6 | (long) (variant / 4) << 36;
            for (RelicShapes.Kind kind : RelicShapes.Kind.values()) {
                int x = -11, z = -22;
                FieldRuins site = new FieldRuins(x, z, detail, false);
                assertTrue(site.fit((i, j) -> {
                    assertEquals(-1, i >> 4);
                    assertEquals(-2, j >> 4);
                    return Math.max(Math.abs(i - x), Math.abs(j - z)) < 3 ? 42 : 45;
                }, null));
                Set<Integer> blocks = new HashSet<>();
                site.build(kind, (i, y, j, id, meta, flags) -> {
                    assertEquals(-1, i >> 4);
                    assertEquals(-2, j >> 4);
                    assertTrue(blocks.add(y * 256 + (i - x) + 16 * (j - z)));
                    return true;
                });
                assertTrue(blocks.contains(43 * 256));
                assertTrue(blocks.contains(44 * 256));
                for (int v = 0; v <= 3; v++) {
                    int offset = v * (dx[turn] + dz[turn] * 16);
                    assertTrue(blocks.contains(45 * 256 + offset));
                    assertFalse(blocks.contains(46 * 256 + offset));
                    assertFalse(blocks.contains(47 * 256 + offset));
                }
            }
        }
    }

    @Test
    void rejectsWaterLargeDropsAndDeadEndsAndRotatesToOnlyWalkableExit() {
        FieldRuins site = new FieldRuins(0, 0, 0L, true);
        assertFalse(site.fit((i, j) -> i == -2 && j == 3 ? -1 : 48, null));
        assertFalse(site.fit((i, j) -> i > 2 ? 44 : 48, null));
        assertFalse(site.fit((i, j) -> Math.abs(i) == 5 || Math.abs(j) == 5 ? 46 : 48, null));
        assertTrue(site.fit((i, j) -> i == -5 || Math.abs(j) == 5 ? -1 : 48, null));
        Set<Integer> path = new HashSet<>();
        site.build(RelicShapes.Kind.WINCH, (i, y, j, id, meta, flags) -> {
            if (y == 48 && j == 0) path.add(i);
            return true;
        });
        for (int i = 0; i <= 3; i++) assertTrue(path.contains(i));
    }
}
