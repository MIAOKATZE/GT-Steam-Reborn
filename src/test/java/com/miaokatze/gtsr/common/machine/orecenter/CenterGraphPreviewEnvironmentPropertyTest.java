// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

/** Guards historical commits 7266998d and f218db1a (center recipe preview environment invalidation boundary). */
class CenterGraphPreviewEnvironmentPropertyTest {

    private static final String[] TRACKED_KEYS = { "Tier", "Voltage", "Power", "Formed", "Sectors", "Modules", "Grades",
        "Fluids", "BatchMode", "ConfiguredBatchModifier", "SteamSpeedTenths" };

    @Property(tries = 200)
    void sameEnvironmentIgnoresProgressNoiseButDetectsTrackedKeyChanges(@ForAll int tier, @ForAll long voltage,
        @ForAll boolean formed, @ForAll int sectors, @ForAll long progressA, @ForAll long progressB,
        @ForAll @IntRange(min = 0, max = 10) int mutatedIndex) {
        NBTTagCompound before = snapshot(tier, voltage, formed, sectors, progressA);
        NBTTagCompound noisyAfter = snapshot(tier, voltage, formed, sectors, progressB);
        noisyAfter.setLong("SteamLedger", progressA ^ progressB);
        noisyAfter.setInteger("CycleTicks", (int) progressB);

        assertTrue(CenterGraphPreview.sameEnvironment(before, before));
        assertTrue(CenterGraphPreview.sameEnvironment(before, noisyAfter));
        assertTrue(CenterGraphPreview.sameEnvironment(noisyAfter, before));

        NBTTagCompound mutated = (NBTTagCompound) before.copy();
        String key = TRACKED_KEYS[mutatedIndex];
        mutated.setInteger(key, mutated.getInteger(key) ^ 1);
        assertFalse(CenterGraphPreview.sameEnvironment(before, mutated));
        assertEquals(
            CenterGraphPreview.sameEnvironment(before, mutated),
            CenterGraphPreview.sameEnvironment(mutated, before));
    }

    private static NBTTagCompound snapshot(int tier, long voltage, boolean formed, int sectors, long progress) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("Tier", tier);
        tag.setLong("Voltage", voltage);
        tag.setInteger("Power", (int) (voltage & 0xFFFF));
        tag.setInteger("Formed", formed ? 1 : 0);
        tag.setInteger("Sectors", sectors);
        tag.setInteger("Modules", sectors ^ 0x55);
        tag.setInteger("Grades", tier & 3);
        tag.setInteger("Fluids", sectors & 7);
        tag.setLong("Progress", progress);
        return tag;
    }
}
