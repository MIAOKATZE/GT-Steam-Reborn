// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
