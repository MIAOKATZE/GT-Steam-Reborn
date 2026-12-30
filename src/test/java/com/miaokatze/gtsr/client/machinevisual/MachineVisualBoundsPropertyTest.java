// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.Map;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;

class MachineVisualBoundsPropertyTest {

    private static final MachineVisualDefinition CROWN = MachineVisualDefinition
        .decorative("/assets/gtsr/orecenter/crown-motion.json");

    @Example
    void everyOrientedEndAndItsObserverShellFitTheStrictControllerGate() {
        for (int stacks = -1; stacks <= 4; stacks++) {
            MachineVisualDefinition d = stacks < 0 ? CROWN
                : MachineVisualDefinition.get("mega_steam_turbine_" + stacks)
                    .reviewed();
            assertTrue(d.extendsBeyondObserverRange);
            assertTrue(d.maxRenderDistanceSquared <= 200 * 200);
            for (ExtendedFacing facing : ExtendedFacing.values()) {
                AxisAlignedBB bounds = d.bounds(facing, -101, 88, 203);
                for (int i = 0; i < 8; i++) {
                    double[] local = { ((i & 1) == 0 ? d.minX : d.maxX) - .5, .5 - ((i & 2) == 0 ? d.minY : d.maxY),
                        ((i & 4) == 0 ? d.minZ : d.maxZ) - .5 };
                    double[] p = new double[3];
                    facing.getWorldOffset(local, p);
                    double x = p[0] + .5, y = p[1] + .5, z = p[2] + .5;
                    assertTrue(bounds.minX == x - 101 || bounds.maxX == x - 101);
                    assertTrue(bounds.minY == y + 88 || bounds.maxY == y + 88);
                    assertTrue(bounds.minZ == z + 203 || bounds.maxZ == z + 203);
                    assertTrue(d.near(facing, x, y, z));
                    double sign = bounds.minZ == z + 203 ? -1 : 1;
                    assertTrue(d.near(facing, x, y, z + 64 * sign));
                    assertFalse(d.near(facing, x, y, z + 64.01 * sign));
                    double far = 64 + Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
                    assertTrue(far * far < d.maxRenderDistanceSquared);
                }
            }
        }
    }

    @Example
    void distanceFollowsActualStackAndUsesTheRoundedBoundaryAtCorners() {
        ExtendedFacing facing = ExtendedFacing.of(ForgeDirection.NORTH);
        MachineVisualDefinition shortArray = MachineVisualDefinition.get("mega_steam_turbine_0")
            .reviewed();
        MachineVisualDefinition longArray = MachineVisualDefinition.get("mega_steam_turbine_4")
            .reviewed();
        assertTrue(longArray.near(facing, 36.5, 20.38, 102));
        assertTrue(longArray.near(facing, 0, 0, 160));
        assertFalse(shortArray.near(facing, 0, 0, 160));
        assertFalse(longArray.near(facing, 0, 0, -65));
        AxisAlignedBB box = longArray.bounds(facing, 0, 0, 0);
        assertFalse(longArray.near(facing, box.maxX + 46, box.maxY + 46, box.maxZ));
        assertTrue(CROWN.near(facing, -15.5, 71.38, 43));
    }

    @Property(tries = 64)
    void onlyArrivalOfTheMissingChunkOpensOneRetry(@ForAll int x, @ForAll int z) {
        var entrance = new MachineVisualVisibility.Entrance();
        assertEquals(0, entrance.filter(3, 0, group -> {
            if (group == 1) entrance.waitForChunk(group, x, z);
            return false;
        }));
        entrance.chunkLoaded(x ^ 1, z);
        entrance.chunkLoaded(x, z ^ 1);
        assertEquals(0, entrance.filter(3, 0, group -> true));
        entrance.chunkLoaded(x, z);
        assertEquals(2, entrance.filter(3, 0, group -> true));
        assertEquals(0, entrance.filter(3, 0, group -> false));
        entrance.chunkLoaded(x, z);
        assertEquals(0, entrance.filter(3, 0, group -> true));
    }

    @Example
    @SuppressWarnings("unchecked")
    void rendererReloadCoalescesOnlyUnacknowledgedSectionsWithinTheTickBudget() throws Exception {
        var owner = ContractSupport.allocate(MachineVisualClient.Entry.class);
        ContractSupport.set(owner, "definition", CROWN);
        ContractSupport.set(owner, "maskEpochs", new long[] { 1 });
        ContractSupport.set(owner, "neighbourSections", Collections.emptyMap());
        owner.mask = 1;
        Class<?> visibility = MachineVisualVisibility.class;
        MachineVisualVisibility.clear();
        try {
            Map<String, MachineVisualVisibility.CellEntry> cells = (Map<String, MachineVisualVisibility.CellEntry>) ContractSupport
                .get(visibility, "CELLS");
            for (int i = 0; i < 4; i++) {
                var cell = new MachineVisualVisibility.CellEntry(owner, 1, 16 * i + 2, 85, -5, null, 0);
                if (i == 0) {
                    cell.uploaded = cell.uploadedHidden = true;
                    cell.uploadedEpoch = 1;
                }
                cells.put(cell.key, cell);
            }
            ContractSupport.method(visibility, "indexTargets")
                .invoke(null);
            for (int i = 0; i < 16; i++) MachineVisualVisibility.sectionAdded(null, i % 4, 5, -1);
            assertNotNull(MachineVisualVisibility.pollInstallation(null));
            assertNotNull(MachineVisualVisibility.pollInstallation(null));
            assertNull(MachineVisualVisibility.pollInstallation(null));
            MachineVisualVisibility.pollRestorations(null, null);
            assertNotNull(MachineVisualVisibility.pollInstallation(null));
            assertNull(MachineVisualVisibility.pollInstallation(null));
        } finally {
            MachineVisualVisibility.clear();
        }
    }
}
