// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.tick;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltar;

class SingularityVisualPropertyTest {

    @Property(tries = 100)
    void clientStateWithoutVisualTag(@ForAll boolean active, @ForAll boolean modernLayout, @ForAll boolean paid,
        @ForAll @IntRange(min = 0, max = 600) int preheat) {
        BaseSparseWorld world = allocate(BaseSparseWorld.class);
        world.isRemote = true;
        TileSpacetimeSingularity lens = new TileSpacetimeSingularity();
        TileSpacetimeAltar altar = new TileSpacetimeAltar();
        lens.setWorldObj(world);
        altar.setWorldObj(world);
        NBTTagCompound packet = new NBTTagCompound();
        packet.setBoolean("calibrationActive", active);
        packet.setInteger("calibrationPreheat", preheat);
        packet.setBoolean("altarNewLayout", modernLayout);
        packet.setBoolean("altarPaid", paid);
        for (boolean visible : new boolean[] { false, true, false }) {
            packet.setBoolean("calibrationVisible", visible);
            lens.readFromNBT(packet);
            altar.readFromNBT(packet);
            lens.updateEntity();
            altar.updateEntity();
            assertEquals(visible, lens.isVisualWorking());
            assertEquals(visible ? (active ? 1 : Math.max(.1, preheat / 600.0)) : 0, lens.getActiveFactor());
            assertEquals(paid, altar.isVisualWorking());
            assertEquals(modernLayout ? .5 : .9, altar.getVisualZOffset());
            assertSame(lens.visual(), lens.visual());
            assertSame(altar.visual(), altar.visual());
        }
    }
}
