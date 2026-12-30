// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

/**
 * Pure-Java property tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3D-A optimizations:
 * cursor-incremental {@link CriticalConstructionLedger} planning/prefix tracking and direct binary
 * {@link CriticalJsonData} / {@link CriticalGeometry#decodeJsonElement} decoding.
 */
class Wave3DCriticalBuildOptimizationPropertyTest {

    @Property(tries = 200)
    void cursorIncrementalAffordableVoxelEndAndExactNextMatchLegacyFullScan(
        @ForAll @IntRange(min = 1, max = 180) int voxelCount, @ForAll @IntRange(min = 1, max = 10) int itemTypes,
        @ForAll @IntRange(min = 1, max = 12) int steps, @ForAll long seed) {
        Random rng = new Random(seed);

        long[] posKeys = new long[voxelCount];
        int[] billStart = new int[voxelCount + 1];
        int[] rawItemIdx = new int[voxelCount * 3];
        int[] rawCount = new int[voxelCount * 3];
        long[] totalCounts = new long[itemTypes];
        int edge = 0;

        for (int i = 0; i < voxelCount; i++) {
            posKeys[i] = ((long) (i + 1) << 20) ^ (seed & 0xFFFFFL);
            billStart[i] = edge;
            int entries = 1 + rng.nextInt(3);
            boolean[] used = new boolean[itemTypes];
            for (int e = 0; e < entries; e++) {
                int item = rng.nextInt(itemTypes);
                if (used[item]) continue;
                used[item] = true;
                int count = 1 + rng.nextInt(4);
                rawItemIdx[edge] = item;
                rawCount[edge] = count;
                totalCounts[item] += count;
                edge++;
            }
        }
        billStart[voxelCount] = edge;
        int[] billItemIdx = Arrays.copyOf(rawItemIdx, edge);
        int[] billCount = Arrays.copyOf(rawCount, edge);

        // Round totals up to multiples of steps (matching v6 exact-step divisibility).
        for (int k = 0; k < itemTypes; k++) {
            long rem = totalCounts[k] % steps;
            if (rem != 0) totalCounts[k] += steps - rem;
        }

        Set<Long> installedPositions = new HashSet<>();
        long[] escrow = new long[itemTypes];
        long[] incrementalInstalled = new long[itemTypes];
        int installedPrefix = 0;

        for (int round = 0; round < steps; round++) {
            // 1. Compare exactNextMissing: incremental installedCounts vs legacy full-scan.
            long[] legacyInstalled = legacyInstalledCounts(
                voxelCount,
                posKeys,
                installedPositions,
                billStart,
                billItemIdx,
                billCount,
                itemTypes);
            assertArrayEquals(legacyInstalled, incrementalInstalled);

            long[] expectedMissing = legacyExactNextMissing(totalCounts, steps, round, escrow, legacyInstalled);
            long[] actualMissing = CriticalConstructionLedger
                .computeExactNextMissing(totalCounts, steps, round, escrow, incrementalInstalled);
            assertArrayEquals(expectedMissing, actualMissing);

            // 2. Compare affordableVoxelEnd: cursor-incremental prefix vs legacy scan from 0.
            long[] budgetLegacy = new long[itemTypes];
            long[] budgetFast = new long[itemTypes];
            for (int k = 0; k < itemTypes; k++) {
                long available = escrow[k] + actualMissing[k];
                budgetLegacy[k] = available;
                budgetFast[k] = available;
            }
            int expectedEnd = legacyAffordableVoxelEnd(
                voxelCount,
                posKeys,
                installedPositions,
                billStart,
                billItemIdx,
                billCount,
                budgetLegacy);
            int actualEnd = CriticalConstructionLedger.computeAffordableVoxelEnd(
                voxelCount,
                installedPrefix,
                posKeys,
                installedPositions,
                billStart,
                billItemIdx,
                billCount,
                budgetFast);
            assertEquals(expectedEnd, actualEnd);

            // 3. Fund this round and install voxels up to actualEnd (plus occasional out-of-order/damage).
            for (int k = 0; k < itemTypes; k++) escrow[k] += actualMissing[k];

            int installLimit = rng.nextInt(4) == 0 && actualEnd > installedPrefix
                ? installedPrefix + rng.nextInt(actualEnd - installedPrefix)
                : actualEnd;
            for (int i = 0; i < installLimit; i++) {
                if (installedPositions.contains(posKeys[i])) continue;
                boolean canPay = true;
                for (int e = billStart[i]; e < billStart[i + 1]; e++) {
                    if (escrow[billItemIdx[e]] < billCount[e]) {
                        canPay = false;
                        break;
                    }
                }
                if (!canPay) break;
                for (int e = billStart[i]; e < billStart[i + 1]; e++) {
                    escrow[billItemIdx[e]] -= billCount[e];
                    incrementalInstalled[billItemIdx[e]] += billCount[e];
                }
                installedPositions.add(posKeys[i]);
                if (i == installedPrefix) {
                    installedPrefix = CriticalConstructionLedger
                        .advanceInstalledPrefix(installedPrefix, voxelCount, posKeys, installedPositions);
                }
            }

            // Inject occasional damage at an already-installed voxel and verify prefix rewind + count update.
            if (rng.nextInt(3) == 0 && !installedPositions.isEmpty()) {
                int victim = rng.nextInt(voxelCount);
                if (installedPositions.remove(posKeys[victim])) {
                    for (int e = billStart[victim]; e < billStart[victim + 1]; e++) {
                        incrementalInstalled[billItemIdx[e]] -= billCount[e];
                    }
                    if (victim < installedPrefix) installedPrefix = victim;
                }
            }
        }
    }

    @Property(tries = 200)
    void directBinaryDecodeMatchesLegacyStringReadAndGsonParseForModelPayloads(
        @ForAll @IntRange(min = 0, max = 48) int blockCount, @ForAll long seed) throws IOException {
        Random rng = new Random(seed);
        String[] materials = { "v2_alloy_frame", "v2_service_hatch", "v2_reinforced_panel", "esc\\\"/\\\\\\n\\t",
            "\\u4e2d\\u6587" };
        String[] groups = { "static", "petal_0", "supply_hull_33", "core_ring" };

        StringBuilder json = new StringBuilder();
        json.append("{\"meta\":{\"version\":2,\"yaw\":")
            .append(rng.nextBoolean() ? "1.5e-2" : "-0")
            .append(",\"flags\":[true,false,null],\"big\":9007199254740993},");
        json.append("\"animationGroups\":{\"petal_0\":{\"kind\":\"rotate\",\"axis\":[0,1,0]}},");
        json.append("\"blocks\":[");
        for (int i = 0; i < blockCount; i++) {
            if (i > 0) json.append(',');
            int x = rng.nextInt(112) - 56;
            int y = rng.nextInt(180);
            int z = rng.nextInt(112) - 56;
            String mat = materials[rng.nextInt(materials.length)];
            String grp = groups[rng.nextInt(groups.length)];
            json.append('[')
                .append(x)
                .append(',')
                .append(y)
                .append(',')
                .append(z)
                .append(",\"")
                .append(mat)
                .append("\",\"")
                .append(grp)
                .append("\"]");
        }
        json.append("]}");

        String source = json.toString();
        byte[] compiled = CriticalJsonData.compile(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));

        String expanded = CriticalJsonData.read(new ByteArrayInputStream(compiled));
        assertEquals(source, expanded);

        JsonElement legacy = new JsonParser().parse(expanded);
        JsonElement direct = CriticalGeometry.decodeJsonElement(new ByteArrayInputStream(compiled));
        assertEquals(legacy, direct);
    }

    @Property(tries = 200)
    void directBinaryDecodeMatchesLegacyForArbitraryNestedJsonTrees(
        @ForAll @IntRange(min = 0, max = 32) int rowTableSize, @ForAll long seed) throws IOException {
        Random rng = new Random(seed);
        StringBuilder sb = new StringBuilder();
        sb.append("{\"edgeInts\":[-1073741824,1073741823,1073741824,-1073741825,0,-0],");
        sb.append("\"dup\":{\"k\":1,\"k\":2,\"empty\":{},\"arr\":[]},");
        sb.append("\"escapes\":[\"\\b\\f\\n\\r\\t\\\"\\\\\\/\",\"\\u0041\\u4e2d\",\"\"],");
        sb.append("\"rows\":[");
        for (int i = 0; i < rowTableSize; i++) {
            if (i > 0) sb.append(',');
            int deltaInt = (i * 17 - 100) + rng.nextInt(5);
            sb.append('[')
                .append(deltaInt)
                .append(",\"tok_")
                .append(i % 4)
                .append("\",null,true,false,1.25e+3]");
        }
        sb.append("],\"nested\":");
        appendRandomValue(sb, rng, 0);
        sb.append('}');

        String source = sb.toString();
        byte[] compiled = CriticalJsonData.compile(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));

        String expanded = CriticalJsonData.read(new ByteArrayInputStream(compiled));
        assertEquals(source, expanded);

        JsonElement legacy = new JsonParser().parse(expanded);
        JsonElement direct = CriticalGeometry.decodeJsonElement(new ByteArrayInputStream(compiled));
        assertEquals(legacy, direct);
    }

    @Property(tries = 200)
    void corruptedBinaryPayloadsAreRejectedByBothReadAndDirectDecode(@ForAll long seed) throws IOException {
        Random rng = new Random(seed);
        String source = "{\"a\":" + rng.nextInt(10000) + ",\"b\":[\"x\",\"y\",true,null]}";
        byte[] valid = CriticalJsonData.compile(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));

        // Corrupt last payload byte (CRC mismatch).
        byte[] badCrc = valid.clone();
        badCrc[badCrc.length - 1] ^= 1;
        assertThrows(IOException.class, () -> CriticalJsonData.read(new ByteArrayInputStream(badCrc)));
        assertThrows(IOException.class, () -> CriticalGeometry.decodeJsonElement(new ByteArrayInputStream(badCrc)));

        // Truncated payload.
        byte[] truncated = Arrays.copyOf(valid, valid.length - 1);
        assertThrows(IOException.class, () -> CriticalJsonData.read(new ByteArrayInputStream(truncated)));
        assertThrows(IOException.class, () -> CriticalGeometry.decodeJsonElement(new ByteArrayInputStream(truncated)));

        // Trailing byte.
        byte[] trailing = Arrays.copyOf(valid, valid.length + 1);
        assertThrows(IOException.class, () -> CriticalJsonData.read(new ByteArrayInputStream(trailing)));
        assertThrows(IOException.class, () -> CriticalGeometry.decodeJsonElement(new ByteArrayInputStream(trailing)));
    }

    private static void appendRandomValue(StringBuilder sb, Random rng, int depth) {
        int kind = depth >= 4 ? rng.nextInt(5) : rng.nextInt(7);
        switch (kind) {
            case 0:
                sb.append("null");
                break;
            case 1:
                sb.append(rng.nextBoolean() ? "true" : "false");
                break;
            case 2:
                sb.append(rng.nextInt(200000) - 100000);
                break;
            case 3:
                sb.append(rng.nextInt(100))
                    .append('.')
                    .append(rng.nextInt(100));
                break;
            case 4:
                sb.append("\"str_")
                    .append(rng.nextInt(8))
                    .append('"');
                break;
            case 5: {
                int len = rng.nextInt(4);
                sb.append('[');
                for (int i = 0; i < len; i++) {
                    if (i > 0) sb.append(',');
                    appendRandomValue(sb, rng, depth + 1);
                }
                sb.append(']');
                break;
            }
            default: {
                int len = rng.nextInt(4);
                sb.append('{');
                for (int i = 0; i < len; i++) {
                    if (i > 0) sb.append(',');
                    sb.append("\"k")
                        .append(rng.nextInt(5))
                        .append("\":");
                    appendRandomValue(sb, rng, depth + 1);
                }
                sb.append('}');
                break;
            }
        }
    }

    private static long[] legacyInstalledCounts(int voxelCount, long[] posKeys, Set<Long> installedPositions,
        int[] billStart, int[] billItemIdx, int[] billCount, int itemTypes) {
        long[] counts = new long[itemTypes];
        for (int i = 0; i < voxelCount; i++) {
            if (installedPositions.contains(posKeys[i])) {
                for (int e = billStart[i]; e < billStart[i + 1]; e++) {
                    counts[billItemIdx[e]] += billCount[e];
                }
            }
        }
        return counts;
    }

    private static long[] legacyExactNextMissing(long[] totalCounts, int steps, int round, long[] escrowCounts,
        long[] installedCounts) {
        long[] missing = new long[totalCounts.length];
        for (int i = 0; i < totalCounts.length; i++) {
            long need = totalCounts[i] / steps * (round + 1) - escrowCounts[i] - installedCounts[i];
            if (need > 0) missing[i] = need;
        }
        return missing;
    }

    private static int legacyAffordableVoxelEnd(int voxelCount, long[] posKeys, Set<Long> installedPositions,
        int[] billStart, int[] billItemIdx, int[] billCount, long[] budget) {
        int end = 0;
        for (int i = 0; i < voxelCount; i++) {
            if (!installedPositions.contains(posKeys[i])) {
                for (int e = billStart[i]; e < billStart[i + 1]; e++) {
                    if (budget[billItemIdx[e]] < billCount[e]) return end;
                }
                for (int e = billStart[i]; e < billStart[i + 1]; e++) {
                    budget[billItemIdx[e]] -= billCount[e];
                }
            }
            end++;
        }
        return end;
    }
}
