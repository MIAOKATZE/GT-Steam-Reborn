// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.chunk.storage.AnvilSaveHandler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProsperitySaveTest {

    private static Path chunks(AnvilSaveHandler save, int id) {
        WorldProviderProsperityRuins provider = new WorldProviderProsperityRuins();
        provider.setDimension(id);
        return ((AnvilChunkLoader) save.getChunkLoader(provider)).chunkSaveLocation.toPath();
    }

    @Test
    void onlyProsperityIsClearedOnceInPlace(@TempDir Path base) throws IOException {
        Path world = base.resolve("world");
        AnvilSaveHandler save = new AnvilSaveHandler(base.toFile(), "world", true);
        for (int id : new int[] { 78, 523 }) {
            Path dim = world.resolve("DIM" + id);
            assertEquals(dim, chunks(save, id));
            String[] generated = { "region/r.-8.0.mca", "data/gtsr.fictionDemonstration.dat", "forcedchunks.dat",
                "data/gtsr.prosperityRemaster7.dat", "data/villages.dat", "gregtech/Pollution.1.-3.dat",
                "gregtech/UO.-2.1.dat.tmp" };
            String[] kept = { "region/r.-8.0.mca", "data/gtsrSpacetimeAltars.dat", "DIM1/region/r.-8.0.mca",
                "DIM79/data/gtsr.prosperityRemaster7.dat", "playerdata/example.dat",
                "DIM" + id + "/region/readme.txt" };
            byte[] oldData = { 10, 3 }, newData = { 14, 8 };
            for (String name : kept) write(world.resolve(name), oldData);
            for (String name : generated) write(dim.resolve(name), oldData);
            ProsperitySave.prepare(save, id);
            assertEquals(dim, chunks(save, id));
            for (String name : generated) {
                assertFalse(Files.exists(dim.resolve(name)), name);
                write(dim.resolve(name), newData);
            }
            AnvilSaveHandler reopened = new AnvilSaveHandler(base.toFile(), "world", true);
            ProsperitySave.prepare(reopened, id);
            for (String name : generated) assertArrayEquals(newData, Files.readAllBytes(dim.resolve(name)), name);
            for (String name : kept) assertArrayEquals(oldData, Files.readAllBytes(world.resolve(name)), name);
            save = reopened;
        }
    }

    @Test
    void invalidDestinationsFailBeforeClearingTerrain(@TempDir Path base) throws IOException {
        AnvilSaveHandler save = new AnvilSaveHandler(base.toFile(), "world", true);
        for (int id : new int[] { -1, 0, 1 }) {
            assertThrows(IllegalArgumentException.class, () -> ProsperitySave.prepare(save, id));
        }
        Path dim = base.resolve("world/DIM78");
        Path region = dim.resolve("region/r.0.0.mca");
        write(region, new byte[] { 1 });
        Files.createDirectories(dim.resolve("data/not-a-file.dat"));
        assertThrows(IllegalStateException.class, () -> ProsperitySave.prepare(save, 78));
        assertTrue(Files.exists(region));
        Files.delete(dim.resolve("data/not-a-file.dat"));
        ProsperitySave.prepare(save, 78);
        assertFalse(Files.exists(region));
    }

    private static void write(Path file, byte[] contents) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, contents);
    }
}
