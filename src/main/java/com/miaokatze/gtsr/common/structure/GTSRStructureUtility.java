// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.miaokatze.gtsr.common.api.compat.IGTSRHatchCasingProvider;
import com.miaokatze.gtsr.common.api.compat.IGTSRRedstoneHatchCheck;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GTUtility;

/** Shared structure catalog and mechanical-casing policy for non-critical machines. */
public final class GTSRStructureUtility {

    private GTSRStructureUtility() {}

    /** Redstone is optional and never replaces a required material, window or air cell. */
    public static <T> IStructureElement<T> withRedstoneHatch(IStructureElement<T> port) {
        return ofChain(port, (IStructureElementCheckOnly<T>) (machine, world, x, y, z) -> {
            if (!world.blockExists(x, y, z) || world.getBlock(x, y, z) != GregTechAPI.sBlockMachines) return false;
            TileEntity te = world.getTileEntity(x, y, z);
            if (!(te instanceof IGregTechTileEntity tile)
                || !(tile.getMetaTileEntity() instanceof MTEGTSRRedstoneHatch hatch)
                || !(machine instanceof IGTSRRedstoneHatchCheck owner)) return false;
            GTSRRedstoneHatchCheck check = owner.getGTSRRedstoneHatchCheck();
            int fallbackTexture = resolvePortCasingTexture(port, machine, world, x, y, z);
            if (check.isChecking()) {
                return check.visit(hatch, fallbackTexture) <= GTSRRedstoneHatchCheck.LIMIT;
            }
            applyRedstoneHatchTexture(machine, hatch, fallbackTexture);
            return true;
        });
    }

    /** Extracts a casing texture index from a port's expected placement block when no explicit provider exists. */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public static int resolvePortCasingTexture(IStructureElement port, Object machine, World world, int x, int y,
        int z) {
        if (port == null || world == null) return Textures.BlockIcons.ERROR_TEXTURE_INDEX;
        try {
            BlocksToPlace blocks = port
                .getBlocksToPlace(machine, world, x, y, z, null, AutoPlaceEnvironment.fromLegacy(null, null, null));
            if (blocks == null || blocks.getStacks() == null) return Textures.BlockIcons.ERROR_TEXTURE_INDEX;
            for (ItemStack stack : blocks.getStacks()) {
                if (stack == null || stack.getItem() == null) continue;
                int idx = GTUtility
                    .getCasingTextureIndex(Block.getBlockFromItem(stack.getItem()), stack.getItemDamage());
                if (idx != Textures.BlockIcons.ERROR_TEXTURE_INDEX && idx > 0) return idx;
            }
        } catch (Exception ignored) {
            // Elements without a concrete casing block fall back to the controller's IGTSRHatchCasingProvider.
        }
        return Textures.BlockIcons.ERROR_TEXTURE_INDEX;
    }

    public static boolean applyRedstoneHatchTexture(Object controller, MTEGTSRRedstoneHatch hatch,
        int fallbackTexture) {
        if (controller instanceof IGTSRHatchCasingProvider provider) {
            int casingIndex = provider.getGTSRHatchCasingTextureIndex();
            if (casingIndex != Textures.BlockIcons.ERROR_TEXTURE_INDEX && casingIndex > 0) {
                hatch.applyStructureTexture(casingIndex);
                return true;
            }
        }
        if (fallbackTexture != Textures.BlockIcons.ERROR_TEXTURE_INDEX && fallbackTexture > 0) {
            hatch.applyStructureTexture(fallbackTexture);
            return true;
        }
        return false;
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
        return shape == null ? legacyMinimum : minimumCasings(shape.count(piece, "port"));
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
