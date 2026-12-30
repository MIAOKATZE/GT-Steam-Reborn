// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * Property-based verification for Wave 2 {@link CriticalConstructionEconomy} selection paths:
 * bounded prefix insertion in {@code equipmentPositions} / {@code insertSmallestKey} and
 * single-pass signed-minimum selection in {@code carrierPositions}.
 */
class CriticalConstructionEconomySelectionPropertyTest {

    private static final Item SHELL_A = new Item();
    private static final Item SHELL_B = new Item();
    private static final Item SHELL_C = new Item();

    private static final Constructor<CriticalGeometry.Voxel> VOXEL_CTOR;

    static {
        try {
            VOXEL_CTOR = CriticalGeometry.Voxel.class.getDeclaredConstructor(
                int.class,
                int.class,
                int.class,
                Block.class,
                int.class,
                String.class,
                String.class,
                String.class);
            VOXEL_CTOR.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static CriticalGeometry.Voxel voxel(int x, int y, int z, int stage, String material, String group) {
        try {
            return VOXEL_CTOR.newInstance(x, y, z, null, stage, material, group, "test_model");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Property(tries = 200)
    void equipmentPositionsMatchesFullSortAcrossShufflesTiesAndMixedFamilies(
        @ForAll @Size(min = 1, max = 48) List<@IntRange(min = -512, max = 512) Integer> xs,
        @ForAll @Size(min = 1, max = 48) List<@IntRange(min = -64, max = 256) Integer> ys,
        @ForAll @Size(min = 1, max = 48) List<@IntRange(min = -512, max = 512) Integer> zs,
        @ForAll @IntRange(min = 0, max = 16) int requestedCount, @ForAll long seed) {
        Map<String, ItemStack> standard = new HashMap<>();
        ItemStack target = new ItemStack(SHELL_A, 1, 0);
        ItemStack altA = new ItemStack(SHELL_A, 1, 0);
        ItemStack familyB = new ItemStack(SHELL_B, 1, 0);
        ItemStack familyC = new ItemStack(SHELL_C, 1, 0);
        standard.put("mat_a1", target);
        standard.put("mat_a2", altA);
        standard.put("mat_b", familyB);
        standard.put("mat_c", familyC);
        String[] materials = { "mat_a1", "mat_a2", "mat_b", "mat_c", "mat_missing" };

        Random rng = new Random(seed);
        int n = Math.max(xs.size(), Math.max(ys.size(), zs.size()));
        List<CriticalGeometry.Voxel> group = new ArrayList<>(n + 4);
        List<Long> matchingKeys = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int x = xs.get(i % xs.size());
            int y = ys.get(i % ys.size());
            int z = zs.get(i % zs.size());
            String mat = materials[rng.nextInt(materials.length)];
            CriticalGeometry.Voxel v = voxel(x, y, z, 4, mat, "petal_0");
            group.add(v);
            if ("mat_a1".equals(mat) || "mat_a2".equals(mat)) {
                matchingKeys.add(v.positionKey());
            }
            // Inject explicit duplicate-key ties with a mix of matching and non-matching families.
            if (i % 7 == 0) {
                String tieMat = rng.nextBoolean() ? "mat_a2" : "mat_b";
                CriticalGeometry.Voxel tie = voxel(x, y, z, 4, tieMat, "petal_0");
                group.add(tie);
                if ("mat_a2".equals(tieMat)) {
                    matchingKeys.add(tie.positionKey());
                }
            }
        }

        Collections.shuffle(group, rng);
        matchingKeys.sort(Long::compare);

        int count = Math.min(requestedCount, matchingKeys.size());
        long[] expected = new long[count];
        for (int i = 0; i < count; i++) expected[i] = matchingKeys.get(i);

        long[] actual = CriticalConstructionEconomy.equipmentPositions(group, standard, target, count);
        assertArrayEquals(expected, actual);

        // Requesting more than available matching carriers must throw.
        assertThrows(
            IllegalStateException.class,
            () -> CriticalConstructionEconomy.equipmentPositions(group, standard, target, matchingKeys.size() + 1));
    }

    @Property(tries = 200)
    void insertSmallestKeyMatchesFullSignedLongSort(@ForAll @Size(min = 1, max = 64) List<Long> rawKeys,
        @ForAll @IntRange(min = 1, max = 16) int requestedCount, @ForAll long seed) {
        List<Long> input = new ArrayList<>(rawKeys);
        // Always exercise signed extremes, negative values, zero, and duplicate ties.
        input.add(Long.MIN_VALUE);
        input.add(Long.MIN_VALUE);
        input.add(-1L);
        input.add(0L);
        input.add(Long.MAX_VALUE);
        input.add(Long.MAX_VALUE);
        Collections.shuffle(input, new Random(seed));

        int count = Math.min(requestedCount, input.size());
        long[] keys = new long[count];
        int size = 0;
        for (long key : input) {
            if (size == count && key >= keys[count - 1]) continue;
            size = CriticalConstructionEconomy.insertSmallestKey(keys, size, count, key);
        }
        assertEquals(count, size);

        long[] sorted = new long[input.size()];
        for (int i = 0; i < input.size(); i++) sorted[i] = input.get(i);
        Arrays.sort(sorted);
        assertArrayEquals(Arrays.copyOf(sorted, count), keys);
    }

    @Example
    void equipmentPositionsCountZeroReturnsEmptyWithoutIndexingError() {
        Map<String, ItemStack> standard = new HashMap<>();
        ItemStack target = new ItemStack(SHELL_A, 1, 0);
        standard.put("mat_a", target);
        List<CriticalGeometry.Voxel> group = Collections.singletonList(voxel(1, 2, 3, 4, "mat_a", "petal_0"));
        assertArrayEquals(new long[0], CriticalConstructionEconomy.equipmentPositions(group, standard, target, 0));
        assertArrayEquals(
            new long[0],
            CriticalConstructionEconomy.equipmentPositions(Collections.emptyList(), standard, target, 0));
    }

    @Property(tries = 200)
    void carrierPositionsMatchesPerGroupSignedMinimumAcrossShuffles(@ForAll @IntRange(min = 0, max = 3) int kindIndex,
        @ForAll @Size(min = 1, max = 40) List<@IntRange(min = -256, max = 256) Integer> coords, @ForAll long seed) {
        CriticalMachineKind[] kinds = { CriticalMachineKind.SOLAR, CriticalMachineKind.TURBINE,
            CriticalMachineKind.BATTERY, CriticalMachineKind.SUN };
        CriticalMachineKind kind = kinds[kindIndex];
        String[] requiredGroups = switch (kind) {
            case SOLAR -> new String[] { "petal_0", "petal_1", "petal_2", "petal_3", "petal_4", "petal_5", "petal_6",
                "petal_7", "receiver" };
            case TURBINE -> new String[] { "rotor_0", "rotor_1", "rotor_2", "rotor_3", "guide_vane_0", "guide_vane_1",
                "guide_vane_2", "guide_vane_3" };
            case BATTERY -> new String[] { "electrode_0", "electrode_1", "electrode_2", "electrode_3" };
            case SUN -> new String[] { "confinement_0", "confinement_1", "confinement_2", "confinement_3" };
            default -> throw new AssertionError(kind);
        };

        Random rng = new Random(seed);
        List<CriticalGeometry.Voxel> paid = new ArrayList<>();
        // Ensure at least one stage-4 voxel per required group, plus additional stage-4 and non-stage-4 noise.
        for (String group : requiredGroups) {
            int copies = 1 + rng.nextInt(4);
            for (int c = 0; c < copies; c++) {
                int x = coords.get(rng.nextInt(coords.size()));
                int y = coords.get(rng.nextInt(coords.size()));
                int z = coords.get(rng.nextInt(coords.size()));
                paid.add(voxel(x, y, z, 4, "mat_a", group));
            }
            // Add non-stage-4 entries with smaller keys that must be ignored.
            paid.add(voxel(0, 0, 0, 3, "mat_a", group));
            paid.add(voxel(0, 0, 0, 0, "mat_a", group));
            paid.add(voxel(0, 0, 0, 5, "mat_a", group));
        }
        // Add null and extra group names that must not disrupt required group lookup.
        paid.add(voxel(0, 0, 0, 4, "mat_a", null));
        paid.add(voxel(1, 0, 0, 4, "mat_a", "extra_group"));
        paid.add(voxel(2, 0, 0, 4, "mat_a", ""));

        Collections.shuffle(paid, rng);

        Map<String, Long> expected = new LinkedHashMap<>();
        for (String group : requiredGroups) {
            Long minKey = null;
            for (CriticalGeometry.Voxel v : paid) {
                if (v.stage == 4 && group.equals(v.group)) {
                    long key = v.positionKey();
                    if (minKey == null || key < minKey) minKey = key;
                }
            }
            expected.put(group, minKey);
        }

        Map<String, Long> actual = CriticalConstructionEconomy.carrierPositions(kind, paid);
        assertEquals(expected, actual);
        assertEquals(new ArrayList<>(expected.keySet()), new ArrayList<>(actual.keySet()));
    }
}
