// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/** Pure-Java jqwik property tests for lossless Schema 1 -> 2 migration, EXTRACTOR mapping, and split linearization. */
class CenterGraphSchemaMigrationPropertyTest {

    private static NBTTagCompound buildV1LinearTag(long id, String name, int priority, boolean enabled,
        String[] processNames, int[] circuits) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("Id", id);
        tag.setString("Name", name);
        tag.setInteger("Priority", priority);
        tag.setBoolean("Enabled", enabled);

        NBTTagList rules = new NBTTagList();
        rules.appendTag(new NBTTagString("rawOre.*"));
        tag.setTag("Rules", rules);

        NBTTagList nodes = new NBTTagList();
        for (int i = 0; i < processNames.length; i++) {
            NBTTagCompound step = new NBTTagCompound();
            step.setString("Process", processNames[i]);
            step.setInteger("Circuit", circuits[i]);
            int next = i + 1 < processNames.length ? i + 1 : CenterGraph.BUS;
            step.setIntArray("Targets", new int[] { next, CenterGraph.BUS });
            step.setTag("Filters", new NBTTagList());
            nodes.appendTag(step);
        }
        tag.setTag("Nodes", nodes);
        return tag;
    }

    @Property(tries = 200)
    void schema1LinearSavesMigrateLosslesslyAndRoundTripInSchema2(@ForAll @IntRange(min = 1, max = 6) int stepCount,
        @ForAll @IntRange(min = 1, max = 1000) int id, @ForAll @IntRange(min = -10, max = 10) int priority,
        @ForAll boolean enabled, @ForAll long seed) {
        Random rng = new Random(seed);
        CenterProcess[] all = CenterProcess.values();
        String[] procNames = new String[stepCount];
        CenterProcess[] expectedProcs = new CenterProcess[stepCount];
        int[] circuits = new int[stepCount];

        for (int i = 0; i < stepCount; i++) {
            if (rng.nextInt(5) == 0) {
                procNames[i] = "EXTRACTOR";
                expectedProcs[i] = CenterProcess.FLUID_EXTRACTOR;
            } else {
                CenterProcess p = all[rng.nextInt(all.length)];
                procNames[i] = p.name();
                expectedProcs[i] = p;
            }
            circuits[i] = rng.nextInt(25);
        }

        NBTTagCompound v1 = buildV1LinearTag(id, "Legacy" + id, priority, enabled, procNames, circuits);
        assertEquals(CenterGraphSchema.SCHEMA_V1, CenterGraphSchema.detectSchemaVersion(v1));

        CenterGraph migrated = CenterGraph.load(v1);
        assertEquals(id, migrated.id);
        assertEquals("Legacy" + id, migrated.name);
        assertEquals(priority, migrated.priority);
        assertEquals(enabled, migrated.enabled);
        assertEquals(stepCount, migrated.nodes.size());
        assertTrue(migrated.runnable());

        for (int i = 0; i < stepCount; i++) {
            CenterGraph.Node node = migrated.nodes.get(i);
            assertEquals(expectedProcs[i], node.process);
            assertEquals(i + 1 < stepCount ? i + 1 : CenterGraph.BUS, node.next);
            int expectedCircuit = expectedProcs[i].supportsCircuit() ? circuits[i] : 0;
            assertEquals(expectedCircuit, node.circuit);
        }

        NBTTagCompound v2 = migrated.save();
        assertEquals(CenterGraphSchema.SCHEMA_V2, CenterGraphSchema.detectSchemaVersion(v2));
        assertEquals(CenterGraphSchema.SCHEMA_V2, v2.getInteger(CenterGraphSchema.SCHEMA_KEY));
        CenterGraph reloaded = CenterGraph.load(v2);
        assertEquals(migrated, reloaded);
    }

    @Property(tries = 200)
    void legacyExtractorAlwaysMigratesToFluidExtractor(@ForAll @IntRange(min = 0, max = 24) int circuit) {
        NBTTagCompound v1 = buildV1LinearTag(
            42L,
            "ExtLine",
            1,
            true,
            new String[] { "EXTRACTOR", "CRUSHER" },
            new int[] { circuit, 0 });
        CenterGraph migrated = CenterGraphSchema.loadGraph(v1);
        assertEquals(CenterProcess.FLUID_EXTRACTOR, migrated.nodes.get(0).process);
        assertEquals(circuit, migrated.nodes.get(0).circuit);
        assertEquals(CenterProcess.CRUSHER, migrated.nodes.get(1).process);
        assertEquals(1, migrated.nodes.get(0).next);
        assertEquals(CenterGraph.BUS, migrated.nodes.get(1).next);
    }

    @Property(tries = 200)
    void splitTargetV1GraphsLinearizeIntoAcyclicChainsPreservingAllBranches(
        @ForAll @IntRange(min = 2, max = 4) int branchCount, @ForAll long seed) {
        Random rng = new Random(seed);
        CenterProcess[] all = CenterProcess.values();

        // Node 0 fans out via Targets[] to nodes 1..branchCount, each with its own process and optional OutletFilter.
        NBTTagCompound v1 = new NBTTagCompound();
        v1.setLong("Id", 7L);
        v1.setString("Name", "SplitOre");
        v1.setInteger("Priority", 5);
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
            fRules.appendTag(new NBTTagString("crushedBranch" + b));
            f.setTag("Rules", fRules);
            filters.appendTag(f);
        }
        root.setIntArray("Targets", targets);
        root.setTag("Filters", filters);
        nodes.appendTag(root);

        Set<CenterProcess> expectedProcesses = new HashSet<>();
        expectedProcesses.add(CenterProcess.CRUSHER);
        for (int b = 0; b < branchCount; b++) {
            CenterProcess p = all[rng.nextInt(all.length)];
            expectedProcesses.add(p);
            NBTTagCompound leaf = new NBTTagCompound();
            leaf.setString("Process", p.name());
            leaf.setInteger("Circuit", 0);
            leaf.setIntArray("Targets", new int[] { CenterGraph.BUS });
            leaf.setTag("Filters", new NBTTagList());
            nodes.appendTag(leaf);
        }
        v1.setTag("Nodes", nodes);

        NBTTagList list = new NBTTagList();
        list.appendTag(v1);
        List<CenterGraph> migrated = CenterGraphSchema.loadGraphs(list);

        // Primary trunk + (branchCount - 1) companion linear chains.
        assertEquals(branchCount, migrated.size());
        assertTrue(CenterGraph.validateAcyclic(migrated).valid);

        Set<CenterProcess> actualProcesses = new HashSet<>();
        for (CenterGraph g : migrated) {
            assertTrue(g.runnable());
            for (CenterGraph.Node node : g.nodes) actualProcesses.add(node.process);
        }
        assertEquals(expectedProcesses, actualProcesses, "All split-target processing stages must be preserved");
        assertEquals(
            Collections.singletonList("crushedBranch1"),
            migrated.get(1)
                .rules());
    }
}
