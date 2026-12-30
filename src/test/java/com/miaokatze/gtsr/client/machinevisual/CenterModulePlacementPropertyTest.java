// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Vector3f;

import com.miaokatze.gtsr.common.critical.CriticalStructureAlignment;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;

class CenterModulePlacementPropertyTest {

    @Property(tries = 32)
    void cellCentresRemainAlignedAcrossAllSlotsAndFacings(@ForAll byte x, @ForAll byte y, @ForAll byte z) {
        for (int slot = 0; slot < 36; slot++) {
            CenterStructure.ModulePlacement at = CenterStructure.modulePlacement(slot);
            int dx = x, dz = z;
            for (int turn = 0; turn < at.quarterTurns(); turn++) {
                int previous = dx;
                dx = -dz;
                dz = previous;
            }
            dx += at.offsetX();
            dz += at.offsetZ();
            for (ForgeDirection facing : ForgeDirection.VALID_DIRECTIONS) {
                if (facing.offsetY != 0) continue;
                Vector3f center = CenterModuleRenderer.placement(at, facing)
                    .transformPosition(x + .5F, y + .5F, z + .5F, new Vector3f());
                assertEquals(CriticalStructureAlignment.rotateX(dx, dz, facing) + .5F, center.x);
                assertEquals(at.offsetY() + y + .5F, center.y);
                assertEquals(CriticalStructureAlignment.rotateZ(dx, dz, facing) + .5F, center.z);
            }
        }
    }
}
