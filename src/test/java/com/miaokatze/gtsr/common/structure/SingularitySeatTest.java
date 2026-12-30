// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldProviderSurface;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

class SingularitySeatTest {

    @Test
    void calibrationOwnerSurvivesReloadWithoutAParentSeatOrLiveLease() throws Exception {
        BaseSparseWorld world = allocate(BaseSparseWorld.class);
        set(world, "provider", new WorldProviderSurface());
        world.provider.dimensionId = 7;
        IGregTechTileEntity controller = owner(world, 12, 42);
        NBTTagCompound saved = new NBTTagCompound();
        saved.setBoolean("calibrationHasOwner", true);
        saved.setInteger("calibrationOwnerDimension", 7);
        saved.setInteger("calibrationOwnerX", 12);
        saved.setInteger("calibrationOwnerY", 64);
        saved.setInteger("calibrationOwnerZ", -3);
        saved.setBoolean("calibrationActive", true);
        saved.setBoolean("calibrationVisible", true);
        TileRunawaySingularity core = new TileSpacetimeSingularity();
        core.setWorldObj(world);
        core.readFromNBT(saved);
        assertNull(core.getManagedSeat());
        assertEquals(0, core.getActiveFactor());
        assertTrue(core.isManagedBy(controller));
        assertFalse(core.isManagedBy(owner(world, 13, 42)));
        world.provider.dimensionId++;
        assertFalse(core.isManagedBy(controller));
        world.provider.dimensionId--;
        saved.setBoolean("calibrationHasOwner", false);
        saved.setTag("gtsrSingularityOwner", ordinarySeat());
        core.readFromNBT(saved);
        assertFalse(core.isManagedBy(controller));
        assertNull(core.getManagedSeat());
    }

    @Test
    void ordinarySeatsStillRequireTheControllerIdAndStableType() {
        BaseSparseWorld world = allocate(BaseSparseWorld.class);
        IGregTechTileEntity controller = owner(world, 12, 42);
        NBTTagCompound saved = new NBTTagCompound();
        saved.setTag("gtsrSingularityOwner", ordinarySeat());
        TileRunawaySingularity core = new TileRunawaySingularity();
        core.setWorldObj(world);
        core.readFromNBT(saved);
        assertTrue(core.isManagedBy(controller));
        assertFalse(core.isManagedBy(owner(world, 12, 43)));
        core.setType(TileRunawaySingularity.SingularityType.RUNAWAY);
        assertFalse(core.isManagedBy(controller));
    }

    private static NBTTagCompound ordinarySeat() {
        NBTTagCompound seat = new NBTTagCompound();
        seat.setString("seat", SingularityPreset.DENSE_DRIVER.key());
        seat.setInteger("controller", 42);
        seat.setInteger("x", 12);
        seat.setInteger("y", 64);
        seat.setInteger("z", -3);
        return seat;
    }

    private static IGregTechTileEntity owner(BaseSparseWorld world, int x, int id) {
        return (IGregTechTileEntity) Proxy.newProxyInstance(
            IGregTechTileEntity.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getWorld" -> world;
            case "getXCoord" -> x;
            case "getYCoord" -> (short) 64;
            case "getZCoord" -> -3;
            case "getMetaTileID" -> id;
            default -> throw new AssertionError(method);
            });
    }
}
