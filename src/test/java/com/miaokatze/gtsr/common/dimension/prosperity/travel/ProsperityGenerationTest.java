// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

class ProsperityGenerationTest {

    @Test
    void aNewSurveyAndPersonalHistorySurviveSubsequentLogins() {
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(SurveyTarget.pin(data, 78, 7L, "fallen_foundry", 8, 9));
        data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .setBoolean("history", true);
        assertTrue(SpacetimeTravel.updateGeneration(data));
        assertNull(SurveyTarget.read(data, 78, 7L));
        assertTrue(SurveyTarget.pin(data, 78, 7L, "fallen_foundry", 10, 11));
        NBTTagCompound reloaded = (NBTTagCompound) data.copy();
        assertFalse(SpacetimeTravel.updateGeneration(reloaded));
        assertArrayEquals(new int[] { 10, 11 }, SurveyTarget.read(reloaded, 78, 7L));
        assertTrue(
            reloaded.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                .getBoolean("history"));
    }
}
