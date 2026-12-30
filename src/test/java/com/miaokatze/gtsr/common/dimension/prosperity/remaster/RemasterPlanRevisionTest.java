// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class RemasterPlanRevisionTest {

    @Test
    void searchUsesTheBuildingCellEvenWhenItsEntranceCrossesTheCellEdge() {
        for (int cell = -2; cell <= 2; cell++) {
            int first = cell * 2048, last = first + 2047;
            assertEquals(cell, RemasterPlanner.NearestSearch.centerCell(first - 2048 - 7, 2048, -7));
            assertEquals(cell, RemasterPlanner.NearestSearch.centerCell(last + 2048 + 5, -2048, 5));
        }
        RemasterSite site = new RemasterSite("fallen_foundry", 0, 42L, -257, 70, 27);
        int x = site.entryX() - 24576, z = site.entryZ();
        assertTrue(
            RemasterPlanner.beginNearest(42L, site.prefab, x, z, 12, s -> true)
                .inRange(site));
        assertFalse(
            RemasterPlanner.beginNearest(42L, site.prefab, x, z - 1, 12, s -> true)
                .inRange(site));
    }

    @Test
    void newCourtHasClearanceAndOldCourtKeepsItsBindings() {
        ExpandedPlazaAudit.main();
        RemasterSite fresh = new RemasterSite(ExpandedPlaza.ID, 0, 42, -9, 71, 29, "natural-prefab");
        NBTTagCompound n = fresh.save();
        assertSame(
            fresh.plan(),
            RemasterSite.read(n)
                .plan());
        n.setInteger("planRevision", 1);
        RemasterData data = load(n);
        data.register(fresh);
        RemasterSite prior = data.site(fresh.id());
        assertEquals(1, prior.planRevision);
        assertEquals(109, prior.plan().max[1]);
        assertFalse(ExpandedPlaza.applies(prior));
        assertFalse(ExpandedPlaza.applies(new RemasterSite(ExpandedPlaza.ID, 0, 42, 0, 118, 0, "natural-prefab")));
        assertEquals(
            108,
            prior.plan().metadata.getAsJsonArray("nodes")
                .get(16)
                .getAsJsonObject()
                .get("z")
                .getAsInt());
        assertEquals(
            115,
            fresh.plan().metadata.getAsJsonArray("nodes")
                .get(16)
                .getAsJsonObject()
                .get("z")
                .getAsInt());
    }

    private static RemasterData load(NBTTagCompound record) {
        NBTTagList sites = new NBTTagList();
        sites.appendTag(record);
        NBTTagCompound n = new NBTTagCompound();
        n.setTag("sites", sites);
        RemasterData data = new RemasterData();
        data.readFromNBT(n);
        return data;
    }

    @Test
    void unversionedAnchorsKeepOldOwnersEntrancesAndNodeBindingsInEitherCacheOrder() {
        int count = 0;
        for (String id : RemasterCatalog.ids()) {
            if (!FutureStructurePlanner.isFuture(id) || !"nature".equals(
                RemasterCatalog.descriptor(id, 0)
                    .getAsJsonObject("placement")
                    .getAsJsonObject("futurePlacement")
                    .get("category")
                    .getAsString()))
                continue;
            RemasterSite active = new RemasterSite(id, 0, 53, 9, 72, -16, "natural-prefab");
            NBTTagCompound record = active.save();
            record.removeTag("planRevision");
            RemasterData data = load(record);
            data.register(active);
            RemasterSite old = data.site(active.id());
            assertEquals(0, old.planRevision);
            assertTrue(active.planRevision > 0);
            assertEquals(active.planRevision, RemasterSite.read(active.save()).planRevision);
            if (++count % 2 == 0) RemasterRuntime.nodes(active);
            assertEquals(15, old.entryX());
            assertEquals(-14, old.entryZ());
            assertEquals(73, old.entryY());
            assertEquals(-16, old.minZ());
            JsonObject chest = RemasterRuntime.nodes(old)
                .get(0);
            assertArrayEquals(new int[] { 15, 73, -11 }, RemasterRuntime.nodePosition(null, old, chest));
            assertEquals(2, RemasterFacing.nodeMeta(old, chest));
            JsonObject fresh = RemasterRuntime.nodes(active)
                .get(0);
            assertFalse(chest.equals(fresh));
            assertSame(
                chest,
                RemasterRuntime.nodes(old)
                    .get(0));
            assertEquals(
                id + "-cache",
                chest.get("id")
                    .getAsString());
            assertEquals(
                active.id(),
                data.nearestExisting(53, id, 15, -14)
                    .id());
        }
        assertEquals(12, count);
    }

    @Test
    void existingOwnersKeepTheirOriginalSlicesAfterTheWorkshopRevision() {
        int count = 0;
        for (String id : RemasterCatalog.ids()) {
            if (id.equals("forgotten_lake_court")) continue;
            RemasterSite active = new RemasterSite(
                id,
                0,
                67,
                17,
                80,
                35,
                FutureStructurePlanner.isFuture(id) ? "natural-prefab" : "compact-prefab");
            NBTTagCompound record = active.save();
            record.removeTag("planRevision");
            RemasterData data = load(record);
            data.register(active);
            RemasterSite original = data.site(active.id());
            assertEquals(0, original.planRevision, id);
            assertTrue(active.planRevision > original.planRevision, id);
            assertFalse(
                active.descriptor()
                    .get("file")
                    .equals(
                        original.descriptor()
                            .get("file")),
                id);
            assertEquals(id, active.plan().id);
            assertEquals(id, original.plan().id);
            assertEquals(0, RemasterSite.read(original.save()).planRevision, id);
            count++;
        }
        assertEquals(75, count);
    }

    @Test
    void unknownOrCorruptRevisionCannotReopenTheSameLedger() {
        RemasterSite active = new RemasterSite("iron_pan", 0, 7, 9, 80, 48, "natural-prefab");
        for (int revision : new int[] { -1, active.planRevision + 1, 0 }) {
            NBTTagCompound n = active.save();
            if (revision == 0) n.setString("planRevision", "0");
            else n.setInteger("planRevision", revision);
            NBTTagCompound state = new NBTTagCompound();
            state.setBoolean("claimed:iron_pan-cache", true);
            n.setTag("state", state);
            RemasterData data = load(n);
            data.register(active);
            assertNull(data.site(active.id()));
            assertFalse(data.allowsSavedPlacement(active));
            NBTTagCompound out = new NBTTagCompound();
            data.writeToNBT(out);
            NBTTagList records = out.getTagList("sites", 10);
            assertEquals(1, records.tagCount());
            assertEquals(n, records.getCompoundTagAt(0));
        }
    }
}
