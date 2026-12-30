// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import org.junit.jupiter.api.Test;

/**
 * Pure-Java regression tests for {@link CenterGraphSchema#loadGraphsBounded(NBTTagList, int)}
 * verifying overflow accounting and deep-copied V1 legacy backup preservation.
 */
class CenterGraphSchemaBoundedLoadTest {

    private static NBTTagCompound buildV1SplitTag(long id, int branchCount) {
        NBTTagCompound v1 = new NBTTagCompound();
        v1.setLong("Id", id);
        v1.setString("Name", "Split" + id);
        v1.setInteger("Priority", 1);
        v1.setBoolean("Enabled", true);
        NBTTagList rules = new NBTTagList();
        rules.appendTag(new NBTTagString("rawOre.*"));
        v1.setTag("Rules", rules);

        NBTTagList nodes = new NBTTagList();
        NBTTagCompound root = new NBTTagCompound();
        root.setString("Process", CenterProcess.CRUSHER.name());
        root.setInteger("Circuit", 0);
        int[] targets = new int[branchCount];
        NBTTagList filters = new NBTTagList();
        for (int b = 0; b < branchCount; b++) {
            targets[b] = b + 1;
            NBTTagCompound f = new NBTTagCompound();
            f.setInteger("Slot", b);
            f.setBoolean("Allow", true);
            NBTTagList fRules = new NBTTagList();
            fRules.appendTag(new NBTTagString("branch" + b));
            f.setTag("Rules", fRules);
            filters.appendTag(f);
        }
        root.setIntArray("Targets", targets);
        root.setTag("Filters", filters);
        nodes.appendTag(root);

        for (int b = 0; b < branchCount; b++) {
            NBTTagCompound leaf = new NBTTagCompound();
            leaf.setString("Process", CenterProcess.WASHER.name());
            leaf.setInteger("Circuit", 0);
            leaf.setIntArray("Targets", new int[] { CenterGraph.BUS });
            leaf.setTag("Filters", new NBTTagList());
            nodes.appendTag(leaf);
        }
        v1.setTag("Nodes", nodes);
        return v1;
    }

    @Test
    void nullOrEmptyListReturnsEmptyBoundedResultWithoutBackup() {
        CenterGraphSchema.LoadResult nullResult = CenterGraphSchema.loadGraphsBounded(null, 8);
        assertTrue(nullResult.graphs.isEmpty());
        assertEquals(0, nullResult.overflowCount);
        assertFalse(nullResult.migratedFromV1);
        assertNull(nullResult.rawLegacyBackup);

        CenterGraphSchema.LoadResult emptyResult = CenterGraphSchema.loadGraphsBounded(new NBTTagList(), 8);
        assertTrue(emptyResult.graphs.isEmpty());
        assertEquals(0, emptyResult.overflowCount);
        assertFalse(emptyResult.migratedFromV1);
        assertNull(emptyResult.rawLegacyBackup);
    }

    @Test
    void v1SplitExpansionOverflowPreservesDeepCopyLegacyBackup() {
        NBTTagList list = new NBTTagList();
        list.appendTag(buildV1SplitTag(10L, 4));

        CenterGraphSchema.LoadResult result = CenterGraphSchema.loadGraphsBounded(list, 2);
        assertEquals(2, result.graphs.size());
        assertEquals(2, result.overflowCount);
        assertTrue(result.migratedFromV1);
        assertNotNull(result.rawLegacyBackup);
        assertEquals(1, result.rawLegacyBackup.tagCount());
        assertEquals(
            10L,
            result.rawLegacyBackup.getCompoundTagAt(0)
                .getLong("Id"));

        // Mutating the original list must not affect the preserved backup deep copy.
        list.getCompoundTagAt(0)
            .setString("Name", "Mutated");
        assertEquals(
            "Split10",
            result.rawLegacyBackup.getCompoundTagAt(0)
                .getString("Name"));
    }

    @Test
    void v1MigrationWithinLimitProducesNoBackup() {
        NBTTagList list = new NBTTagList();
        list.appendTag(buildV1SplitTag(20L, 3));

        CenterGraphSchema.LoadResult result = CenterGraphSchema.loadGraphsBounded(list, 4);
        assertEquals(3, result.graphs.size());
        assertEquals(0, result.overflowCount);
        assertTrue(result.migratedFromV1);
        assertNull(result.rawLegacyBackup);
    }

    @Test
    void v2OnlyOverflowReportsOverflowCountWithoutLegacyBackup() {
        NBTTagList v1List = new NBTTagList();
        v1List.appendTag(buildV1SplitTag(30L, 3));
        NBTTagList v2List = new NBTTagList();
        for (CenterGraph graph : CenterGraphSchema.loadGraphs(v1List)) {
            v2List.appendTag(graph.save());
        }

        CenterGraphSchema.LoadResult result = CenterGraphSchema.loadGraphsBounded(v2List, 2);
        assertEquals(2, result.graphs.size());
        assertEquals(1, result.overflowCount);
        assertFalse(result.migratedFromV1);
        assertNull(result.rawLegacyBackup);
    }
}
