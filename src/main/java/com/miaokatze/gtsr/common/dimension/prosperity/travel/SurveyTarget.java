// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;

/** A player's last successful survey. Compasses remain stackable and never carry another player's destination. */
final class SurveyTarget {

    private static final String KEY = "gtsr.surveyTarget";

    private SurveyTarget() {}

    static boolean inBounds(int x, int z) {
        return Math.abs((long) x) <= 30000000 && Math.abs((long) z) <= 30000000;
    }

    static void pin(NBTTagCompound data, int dimension, long seed, String structure, int x, int z) {
        NBTTagCompound target = new NBTTagCompound();
        target.setInteger("dimension", dimension);
        target.setLong("seed", seed);
        target.setString("structure", structure);
        target.setInteger("x", x);
        target.setInteger("z", z);
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        saved.setTag(KEY, target);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, saved);
    }

    static boolean clear(NBTTagCompound data) {
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (!saved.hasKey(KEY)) return false;
        saved.removeTag(KEY);
        return true;
    }

    static int[] read(NBTTagCompound data, int dimension, long seed) {
        NBTTagCompound target = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag(KEY);
        if (!target.hasKey("dimension", 3) || dimension != target.getInteger("dimension")
            || !target.hasKey("seed", 4)
            || seed != target.getLong("seed")
            || !target.hasKey("x", 3)
            || !target.hasKey("z", 3)
            || !RemasterRollout.isActive(target.getString("structure"))) return null;
        int x = target.getInteger("x"), z = target.getInteger("z");
        return inBounds(x, z) ? new int[] { x, z } : null;
    }
}
