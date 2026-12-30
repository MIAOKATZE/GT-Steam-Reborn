// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.workeffects;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.world.World;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.machinevisual.VirtualStructureNetwork;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTStructureUtility.ProxyStructureElement;

/** Visual data from actual, successful server-side structure checks. */
public final class FireboxEffects {

    public static final int MATERIAL_COUNT = 6;
    private static final ThreadLocal<Check> CURRENT = new ThreadLocal<>();

    private FireboxEffects() {}

    public interface Host {
    }

    private static final class Check {

        final MTEMultiBlockBase owner;
        final Map<Long, Integer> positions = new HashMap<>();

        Check(MTEMultiBlockBase owner) {
            this.owner = owner;
        }
    }

    public static int material(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings3 && meta >= 13 && meta <= 15) {
            return meta == 15 ? 3 : meta - 13;
        }
        if (block == GregTechAPI.sBlockCasings4 && meta == 3) return 2;
        if (meta == 0 && block != null) {
            if (block == BlocksGTSR.aluminiumFirebox) return 4;
            if (block == BlocksGTSR.stainlessSteelFirebox) return 5;
        }
        return -1;
    }

    public static boolean isFireboxRegistry(String registry, int meta) {
        if ("gregtech:gt.blockcasings3".equals(registry) && meta >= 13 && meta <= 15) return true;
        if ("gregtech:gt.blockcasings4".equals(registry) && meta == 3) return true;
        return meta == 0 && ("gtsr:machine_casing_firebox_aluminium".equals(registry)
            || "gtsr:machine_casing_firebox_stainlesssteel".equals(registry));
    }

    public static <T extends MTEMultiBlockBase> IStructureElement<T> element(IStructureElement<T> delegate) {
        return wrap(delegate);
    }

    public static <T> IStructureElement<T> wrap(IStructureElement<T> delegate) {
        return new ProxyStructureElement<>(delegate) {

            @Override
            public boolean check(T machine, World world, int x, int y, int z) {
                if (!delegate.check(machine, world, x, y, z)) return false;
                Check check = CURRENT.get();
                if (check != null && check.owner == machine) {
                    int material = material(world.getBlock(x, y, z), world.getBlockMetadata(x, y, z));
                    if (material >= 0) check.positions.put(CoordinatePacker.pack(x, y, z), material);
                }
                return true;
            }
        };
    }

    public static boolean check(MTEMultiBlockBase machine, IGregTechTileEntity tile, boolean force,
        BooleanSupplier original) {
        if (!(machine instanceof Host) || !tile.isServerSide() || !force && !machine.mStructureChanged) {
            return original.getAsBoolean();
        }
        Check previous = CURRENT.get();
        Check check = new Check(machine);
        CURRENT.set(check);
        boolean formed = false;
        try {
            formed = original.getAsBoolean();
            return formed;
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
            if (formed) publish(tile, check.positions);
            else remove(tile);
        }
    }

    public static void publish(IGregTechTileEntity tile, Map<Long, Integer> positions) {
        VirtualStructureNetwork.publishFireboxes(tile, positions);
    }

    public static void setWorking(IGregTechTileEntity tile, boolean working) {
        VirtualStructureNetwork.setFireboxesWorking(tile, working);
    }

    public static void remove(IGregTechTileEntity tile) {
        VirtualStructureNetwork.removeFireboxes(tile);
    }
}
