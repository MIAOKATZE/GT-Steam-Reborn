// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static com.miaokatze.gtsr.common.dimension.framework.GTSRChunkProviderBase.findSurfaceY;
import static com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityDecorPlacer.MEGA_BAYOU;
import static com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityDecorPlacer.MEGA_GREATOAK;
import static com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityDecorPlacer.MEGA_REDWOOD;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** Natural giants only. Lake-island encounters have their own generator and footprint. */
final class MegaTreeForms {

    private MegaTreeForms() {}

    static boolean place(World world, long worldSeed, StructureBuilder builder, Random rand, int chunkX, int chunkZ,
        int form, Block log, Block leaves) {
        int radius = form == MEGA_GREATOAK ? 7 : 6;
        int x = (chunkX << 4) + radius + rand.nextInt(16 - 2 * radius);
        int z = (chunkZ << 4) + radius + rand.nextInt(16 - 2 * radius);
        if (GTSRVoronoiRiverField.isDryRiverColumn(worldSeed, x, z)) return false;
        int y = ProsperityDecorPlacer.naturalTopAt(world, x, z);
        if (y < 0 && form == MEGA_BAYOU) {
            // Water height varies across pools. Anchor only in shallow water within two blocks of natural land.
            y = findSurfaceY(world, x, z);
            if (y <= 0 || !ProsperityTree.water(world.getBlock(x, y, z)) || !hasBank(world, x, y, z)) return false;
        }
        if (y < 0 || y >= ProsperityDecorPlacer.TREE_LINE_MIN_Y) return false;

        int height;
        if (form == MEGA_GREATOAK) {
            int desired = 20 + rand.nextInt(9);
            height = 0;
            while (height < desired && world.isAirBlock(x, y + height + 1, z)) height++;
            if (height < 14) return false;
        } else if (form == MEGA_REDWOOD) {
            height = 28 + rand.nextInt(11);
        } else if (form == MEGA_BAYOU) {
            height = 20 + rand.nextInt(7);
        } else {
            return false;
        }

        ProsperityTree tree = new ProsperityTree(world, rand, x, y, z, radius, height, form == MEGA_BAYOU);
        int phase = rand.nextInt(8);
        if (form == MEGA_GREATOAK) {
            // Turn the leader away from the first fork so the crown spans both sides of the trunk.
            tree.lean(phase + 4, height / 2);
            for (int d = 0; d < 8; d += 2) {
                buttress(tree, d, height / 3 + rand.nextInt(6), 2 + rand.nextInt(3));
            }
            tree.branch(phase, height / 2 - 2, 5, 4, 2, 2, 0);
            tree.branch(phase + 3, height / 2, 4, 5, 3, 2, 0);
            tree.branch(phase + 6, 2 * height / 3, 4, 3, 3, 2, 0);
            tree.umbrella(phase + 1, 4 + rand.nextInt(2), 4, 3, 0);
        } else if (form == MEGA_REDWOOD) {
            // Individually grounded, tapering columns fit sloped terrain without clearing a nine-wide cube.
            for (int d = 0; d < 8; d++) {
                int top = ((d & 1) == 0 ? 3 * height / 4 : height / 2) - rand.nextInt(4);
                buttress(tree, d, top, 2 + rand.nextInt(4));
            }
            int whorls = 5 + rand.nextInt(2);
            int skirt = Math.max(height / 3, height - 3 * whorls - 6);
            tree.branch(phase & 6, skirt, 4, 1, 2, 1, 0);
            tree.branch((phase & 6) + 3, skirt + 2, 4, 1, 1, 1, 0);
            tree.spire(whorls, 3);
        } else {
            int bank = ProsperityTree.shore(world, x, y, z, phase);
            tree.lean(bank < 0 ? phase : bank, height / 3);
            for (int d = 0; d < 8; d += 2) {
                buttress(tree, d, 4 + rand.nextInt(3), 2 + rand.nextInt(2));
                if (d == bank || rand.nextBoolean()) tree.root(3 * ProsperityTree.DX[d], 3 * ProsperityTree.DZ[d], 1);
            }
            tree.branch(bank < 0 ? phase + 3 : bank, height / 2, 4, 2, 2, 1, 2);
            tree.branch(bank < 0 ? phase : bank + 3, height - 7, 4, 1, 2, 1, 4);
            tree.branch(bank < 0 ? phase + 5 : bank + 6, height - 8, 4, 3, 2, 1, 4);
            tree.umbrella(bank < 0 ? phase : bank, 5 + rand.nextInt(3), 4, 3, 5);
        }
        return tree.plant(builder, log, leaves);
    }

    private static void buttress(ProsperityTree tree, int direction, int top, int toe) {
        int dx = ProsperityTree.DX[direction], dz = ProsperityTree.DZ[direction];
        tree.root(dx, dz, top);
        if ((direction & 1) == 0) tree.root(dx * 2, dz * 2, toe);
    }

    private static boolean hasBank(World world, int x, int y, int z) {
        for (int d = 0; d < 8; d += 2) {
            int land = ProsperityDecorPlacer
                .naturalTopAt(world, x + 2 * ProsperityTree.DX[d], z + 2 * ProsperityTree.DZ[d]);
            if (land > 0 && Math.abs(land - y) <= 2) return true;
        }
        return false;
    }
}
