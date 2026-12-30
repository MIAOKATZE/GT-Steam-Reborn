// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;

import org.junit.jupiter.api.Test;

class RoyalCourtLegacyTest {

    private static final String V2 = "78:496:-366", V3 = "78:-1035:270", V4 = "78:6991:2372";
    private static final String[] CREATED = { "guard31", "platformChest7", "branchChest7", "beeSpawner82:7" };

    private static void revisit(ForgottenLakeEncounterData data) {
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        data.readFromNBT((NBTTagCompound) saved.copy());
        for (String id : new String[] { V2, V3 }) {
            data.registerLayout(id, ForgottenLakeEncounterData.CURRENT_LAYOUT);
            assertNull(data.returnBounds(id, 79));
        }
        assertArrayEquals(new int[] { 72, 142 }, data.returnBounds(V4, 79));
    }

    /** Read a graded seal as a chunk reload would, without generating inventory or opening it. */
    private static boolean unlocked(WorldServer world, String owner, int room) {
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("encounter", owner);
        saved.setInteger("platform", room);
        saved.setInteger("tier", 4);
        saved.setBoolean("gradedSeal", true);
        TileEntitySealedChest chest = new TileEntitySealedChest();
        chest.setWorldObj(world);
        chest.readFromNBT(saved);
        try {
            chest.updateEntity();
            assertEquals(-1, chest.getOpeningTicks());
            return chest.isSealReady();
        } finally {
            chest.onChunkUnload();
        }
    }

    @Test
    void lastGuardUnlocksOnlyItsOwnRoomAcrossMixedLayoutReloads() throws Exception {
        WorldServer world = allocate(WorldServer.class);
        set(world, "perWorldStorage", new MapStorage(null));
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        data.registerLayout(V2, 2);
        data.registerLayout(V3, 3);
        data.registerLayout(V4, 4);
        data.registerBounds(V4, 6991, 2372, 72, 230, 160);
        data.registerBounds(V2, 496, -366, 72, 232, 160);
        data.registerBounds(V3, -1035, 270, 72, 230, 160);
        for (int index = 0; index < 31; index++) {
            data.guardDied(V3, index);
            if (index < 15) data.guardDied(V2, index);
        }
        for (String node : CREATED) data.createdNode(V3, node);
        revisit(data);
        assertEquals(31, data.guardIndex(V3, 7, 3));
        assertEquals(1, data.remaining(V3));
        assertTrue(unlocked(world, V3, 6));
        assertFalse(unlocked(world, V3, 7));
        assertFalse(data.kingReady(V3));

        for (int pass = 0; pass < 2; pass++) {
            data.guardDied(V2, 31);
            data.guardDied(V3, 31);
            revisit(data);
            assertEquals(2, data.layoutVersion(V2));
            assertEquals(0x7fff, data.deaths(V2));
            assertEquals(0, data.guardCount(V2, 4));
            assertFalse(unlocked(world, V2, 3));
            assertFalse(unlocked(world, V2, 7));
            assertFalse(data.kingReady(V2));
            assertEquals(3, data.layoutVersion(V3));
            assertEquals(-1, data.deaths(V3));
            assertTrue(data.guardDead(V3, 7, 3));
            for (String node : CREATED) assertTrue(data.created(V3, node), node);
            assertFalse(data.created(V3, "beeSpawner82:6"));
            assertTrue(unlocked(world, V3, 7));
            assertTrue(data.kingReady(V3));
            assertFalse(unlocked(world, V3, -1));
        }
        data.kingDied(V3);
        data.guardDied(V2, 15);
        revisit(data);
        assertTrue(unlocked(world, V3, -1));
        assertFalse(data.kingReady(V3));
        assertTrue(data.kingReady(V2));
        assertTrue(unlocked(world, V2, 3));
        assertFalse(unlocked(world, V2, -1));
    }

    @Test
    void unversionedSaveRetainsEveryPossibleLastGuard() {
        for (int last = 0; last < 32; last++) {
            NBTTagCompound root = new NBTTagCompound(), entry = new NBTTagCompound(), record = new NBTTagCompound();
            NBTTagList encounters = new NBTTagList();
            record.setInteger("deaths", ~(1 << last));
            entry.setString("id", V3);
            entry.setTag("record", record);
            encounters.appendTag(entry);
            root.setTag("encounters", encounters);
            ForgottenLakeEncounterData data = new ForgottenLakeEncounterData();
            data.readFromNBT(root);
            data.registerLayout(V3, ForgottenLakeEncounterData.CURRENT_LAYOUT);
            assertEquals(3, data.layoutVersion(V3));
            assertEquals(1, data.remaining(V3));
            assertFalse(data.kingReady(V3));
            data.guardDied(V3, last);
            assertTrue(data.kingReady(V3));
        }
    }
}
