// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** Compass destinations come from the player's last successful survey or a previously generated scene. */
final class SurveyTarget {

    private static final String KEY = "gtsr.surveyTarget";

    private SurveyTarget() {}

    static int[] nearestGenerated(RemasterData data, long seed, double x, double z) {
        RemasterSite nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        // The index contains each built scene once, in stable ID order even for exact distance ties.
        for (RemasterSite site : data.generatedSites()) {
            if (site.seed != seed) continue;
            double candidate = site.entryDistanceSquared(x, z);
            if (candidate < distance) {
                nearest = site;
                distance = candidate;
            }
        }
        return nearest == null ? null : new int[] { nearest.entryX(), nearest.entryZ() };
    }

    static boolean inBounds(int x, int z) {
        return GTSRVoronoiRiverField.ArrivalSearch.fitsWorld(x, z, 0);
    }

    static boolean pin(NBTTagCompound data, int dimension, long seed, String structure, int x, int z) {
        if (!RemasterRollout.isActive(structure) || !inBounds(x, z)) return false;
        NBTTagCompound target = new NBTTagCompound();
        target.setInteger("dimension", dimension);
        target.setLong("seed", seed);
        target.setString("structure", structure);
        target.setInteger("x", x);
        target.setInteger("z", z);
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        saved.setTag(KEY, target);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, saved);
        return true;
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
