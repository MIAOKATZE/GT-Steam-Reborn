// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;

class SceneApronTest {

    private static RemasterSite site(String id, int x) {
        return new RemasterSite(id, 0, 20261001L, x, 68, -15, "natural-prefab");
    }

    private static RemasterData roundTrip(RemasterData source) {
        NBTTagCompound data = new NBTTagCompound();
        source.writeToNBT(data);
        RemasterData restored = new RemasterData();
        restored.readFromNBT(data);
        return restored;
    }

    @Test
    void oldPartialSiteKeepsItsOwnersAndHeightInSpiteOfNewPrediction() {
        RemasterSite old = site("silt_sampling_booth", -16);
        RemasterSite planned = old.atSurface(72, 4);
        assertEquals(old.id(), planned.id());
        assertFalse(
            old.save()
                .hasKey("landApron"));
        RemasterData data = new RemasterData();
        data.register(old);
        data.flag(old.id(), "geom:-1:-1", true);
        data = roundTrip(data);
        data.register(planned);
        assertEquals(68, data.site(planned.id()).y);
        assertEquals(0, data.site(planned.id()).apron);
        assertTrue(data.flag(planned.id(), "geom:-1:-1"));
        assertFalse(data.flag(planned.id(), "geom:-1:0"));
        assertTrue(
            data.inChunk(-2, -1)
                .isEmpty());
        assertEquals(
            68,
            data.inChunk(-1, 0)
                .get(0).y);
    }

    @Test
    void terrainOwnersProtectTheSkirtButDoNotReceiveProgressOrSpawnerRetries() {
        RemasterSite s = site("silt_sampling_booth", -16).atSurface(68, 4);
        RemasterData data = new RemasterData();
        data.register(s);
        data.flag(s.id(), "geom:-2:-1", true);
        data = roundTrip(data);
        RemasterSite restored = data.inChunk(-2, -1)
            .get(0);
        assertEquals(-20, restored.ownerMinX());
        assertEquals(-16, restored.minX());
        assertFalse(restored.containsAuthored(-17, 69, -10));
        assertFalse(restored.hasContent(-2, -1));
        assertTrue(restored.intersects(-2, -1));
        assertEquals(
            1,
            data.generatedOwners()
                .size());
        assertTrue(
            data.retryOwners()
                .isEmpty());
        assertFalse(data.allowsSavedPlacement(site("silt_sampling_booth", -32)));
        assertTrue(data.allowsSavedPlacement(site("silt_sampling_booth", -34)));
        RemasterData older = new RemasterData();
        older.register(site("silt_sampling_booth", -32));
        assertFalse(older.allowsSavedPlacement(s));
        NBTTagCompound broken = s.save();
        broken.setByte("landApron", (byte) 127);
        assertEquals(0, RemasterSite.read(broken).apron);
    }

    @Test
    void newPerimetersFitTheOriginalSpacingAndLeaveNatureAndBossPlansAlone() {
        int changed = 0;
        for (String id : RemasterCatalog.ids()) {
            if (!FutureStructurePlanner.isFuture(id)) continue;
            RemasterSite s = site(id, -16);
            int width = SceneApron.maxWidth(s.descriptor());
            assertTrue(2 * width < 12);
            if (width > 0) changed++;
            assertEquals(
                width,
                RemasterSite.read(
                    s.atSurface(68, width)
                        .save()).apron);
        }
        assertEquals(60, changed);
        assertEquals(0, SceneApron.maxWidth(site("iron_pan", -16).descriptor()));
        assertEquals(0, SceneApron.maxWidth(site("fiction_expansion_project", -16).descriptor()));
    }

    @Test
    void ownerOrderAndReloadPreserveEveryVoxelAndEntrance() {
        for (String id : new String[] { "silt_sampling_booth", "canal_measure_hut", "ruin_kiln_side",
            "last_shift_shelter", "broken_clock_balcony", "ruin_ticket_hall", "pressure_registry" }) {
            RemasterSite base = site(id, -16);
            int floor = ProsperityTerrainProfile.heightAt(base.seed, base.entryX(), base.entryZ());
            RemasterSite scene = base
                .atSurface(base.y + floor - base.entryY() + 1, SceneApron.maxWidth(base.descriptor()));
            Map<Long, String> blocks = build(scene, false);
            assertEquals(blocks, build(RemasterSite.read(scene.save()), true), id);
            assertEquals("minecraft:air#0", blocks.get(key(scene.entryX(), floor + 1, scene.entryZ())), id);
            assertEquals("minecraft:air#0", blocks.get(key(scene.entryX(), floor + 2, scene.entryZ())), id);
            RemasterSite old = scene.atSurface(scene.y, 0);
            Map<Long, String> original = build(old, false);
            assertTrue(blocks.size() > original.size(), id);
            for (Map.Entry<Long, String> cell : original.entrySet()) {
                long k = cell.getKey();
                int x = (int) (k >> 36), z = (int) (k << 28 >> 36);
                if (x >= scene.x && x <= scene.x + scene.plan().max[0]
                    && z >= scene.z
                    && z <= scene.z + scene.plan().max[2]) assertEquals(cell.getValue(), blocks.get(k), id);
            }
        }
    }

    private static long key(int x, int y, int z) {
        return (long) x << 36 | (z & 0xfffffffL) << 8 | y;
    }

    private static Map<Long, String> build(RemasterSite s, boolean reverse) {
        Map<Long, String> blocks = new HashMap<>();
        int minX = s.ownerMinX() >> 4, maxX = s.ownerMaxX() >> 4;
        int minZ = s.ownerMinZ() >> 4, maxZ = s.ownerMaxZ() >> 4;
        for (int i = minX; i <= maxX; i++) for (int j = minZ; j <= maxZ; j++) {
            int cx = reverse ? maxX + minX - i : i, cz = reverse ? maxZ + minZ - j : j;
            RemasterWorldgen.geometry(s, s.plan(), (x, y, z, block, meta, flags) -> {
                assertEquals(cx, x >> 4);
                assertEquals(cz, z >> 4);
                assertTrue(y > 0 && y < 255);
                assertTrue(x >= s.ownerMinX() && x <= s.ownerMaxX() && z >= s.ownerMinZ() && z <= s.ownerMaxZ());
                blocks.put(key(x, y, z), block + "#" + meta);
                return true;
            }, cx, cz);
        }
        return blocks;
    }
}
