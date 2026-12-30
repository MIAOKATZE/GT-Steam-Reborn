// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.workeffects;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.client.particle.EntityCloudFX;
import net.minecraft.client.particle.EntityFX;

import org.junit.jupiter.api.Test;

import com.google.gson.Gson;

class CloudBirthTest {

    @Test
    void firstFrameStaysAtTheOutletBeforeAnyParticleUpdate() {
        for (double x : new double[] { -19234.5, 0, 94.375 }) {
            double[] origin = { x, 16.5, -70.75 };
            ReviewedExhaust.Puff puff = new Gson().fromJson(
                "{origin:[" + x + ",16.5,-70.75],lifetime:20,scale:1,birthSize:0.24}",
                ReviewedExhaust.Puff.class);
            checkBirth(new ReviewedCloudFX(null, puff), origin);
            EntityFX vanilla = new EntityCloudFX(null, x, origin[1], origin[2], 0, .3, 0);
            CloudParticleQueue.initializePosition(vanilla);
            checkBirth(vanilla, origin);
        }
    }

    private static void checkBirth(EntityFX fx, double[] origin) {
        for (double partial : new double[] { 0, .125, .5, .99, 1 }) {
            assertEquals(origin[0], fx.prevPosX + (fx.posX - fx.prevPosX) * partial);
            assertEquals(origin[1], fx.prevPosY + (fx.posY - fx.prevPosY) * partial);
            assertEquals(origin[2], fx.prevPosZ + (fx.posZ - fx.prevPosZ) * partial);
        }
    }
}
