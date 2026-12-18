// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static gregtech.api.util.GTStructureUtility.ofHatchAdder;

import net.minecraft.block.Block;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.miaokatze.gtsr.common.api.compat.IGTSRHatchCasingProvider;
import com.miaokatze.gtsr.common.api.compat.IGTSRRedstoneHatchCheck;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch;

/** Shared structure catalog and mechanical-casing policy for non-critical machines. */
public final class GTSRStructureUtility {

    private GTSRStructureUtility() {}

    /** Redstone is optional and never replaces a required material, window or air cell. */
    public static <T> IStructureElement<T> withRedstoneHatch(IStructureElement<T> port) {
        return ofChain(port, ofHatchAdder((machine, tile, texture) -> {
            if (!(tile.getMetaTileEntity() instanceof MTEGTSRRedstoneHatch hatch)
                || !(machine instanceof IGTSRRedstoneHatchCheck owner)) return false;
            GTSRRedstoneHatchCheck check = owner.getGTSRRedstoneHatchCheck();
            if (check.isChecking() && check.visit(hatch) > GTSRRedstoneHatchCheck.LIMIT) return false;
            if (machine instanceof IGTSRHatchCasingProvider casing) {
                hatch.applyStructureTexture(casing.getGTSRHatchCasingTextureIndex());
            }
            return true;
        }, 0, 1));
    }

    /** The machine spawns its singularity at runtime; hints and builders leave this cell alone. */
    public static <T> IStructureElementCheckOnly<T> singularityLocator() {
        return (machine, world, x, y, z) -> {
            Block block = world.getBlock(x, y, z);
            return block == BlocksGTSR.runawaySingularity || block.isAir(world, x, y, z);
        };
    }

    /** Only replaceable mechanical-casing positions belong in {@code shellPositions}. */
    public static int minimumCasings(int shellPositions) {
        return shellPositions <= 0 ? 0 : Math.max(1, Math.min(8, shellPositions / 10));
    }

    /** Reserve enough positions for required ports on very small structures. */
    public static int minimumCasings(int shellPositions, int requiredPorts) {
        return Math.min(minimumCasings(shellPositions), Math.max(0, shellPositions - Math.max(0, requiredPorts)));
    }

    public static int minimumCasings(MachineShape shape, String piece, int legacyMinimum) {
        if (shape == null) return legacyMinimum;
        // The native casing callback also sees the reviewed shell positions that disallow hatches.
        return shape.count(piece, "fixed") + minimumCasings(shape.count(piece, "port"));
    }

    public static boolean hasMinimumCasings(int actualCasings, int shellPositions) {
        return actualCasings >= minimumCasings(shellPositions);
    }

    public static boolean hasMinimumCasings(int actualCasings, int shellPositions, int requiredPorts) {
        return actualCasings >= minimumCasings(shellPositions, requiredPorts);
    }

    public static int countShape(String[][] shape, char... symbols) {
        int count = 0;
        for (String[] slice : shape) {
            for (String row : slice) {
                for (int i = 0; i < row.length(); i++) {
                    for (char symbol : symbols) {
                        if (row.charAt(i) == symbol) {
                            count++;
                            break;
                        }
                    }
                }
            }
        }
        return count;
    }

}
