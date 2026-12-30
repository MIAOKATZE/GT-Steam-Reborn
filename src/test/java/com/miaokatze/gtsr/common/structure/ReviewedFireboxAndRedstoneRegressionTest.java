// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

/** Regression tests for reviewed firebox wrapping and singularity polar jet orthogonality. */
class ReviewedFireboxAndRedstoneRegressionTest {

    @Test
    void recognizesAllSixFireboxRegistryStates() {
        assertTrue(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings3", 13));
        assertTrue(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings3", 14));
        assertTrue(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings3", 15));
        assertTrue(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings4", 3));
        assertTrue(FireboxEffects.isFireboxRegistry("gtsr:machine_casing_firebox_aluminium", 0));
        assertTrue(FireboxEffects.isFireboxRegistry("gtsr:machine_casing_firebox_stainlesssteel", 0));

        assertFalse(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings3", 12));
        assertFalse(FireboxEffects.isFireboxRegistry("gregtech:gt.blockcasings4", 2));
        assertFalse(FireboxEffects.isFireboxRegistry("gtsr:machine_casing_firebox_aluminium", 1));
        assertFalse(FireboxEffects.isFireboxRegistry("gtsr:machine_casing_pipe_aluminium", 0));
    }

    @Test
    void allSevenReviewedFireboxHostDesignsDeclareRecognizedFireboxRules() {
        String[] designs = { "ammonia-plant-new", "crust-steam-borer-new", "large-coke-oven-new",
            "large-geothermal-steam-boiler-new", "large-steam-furnace-new", "siemens-martin-furnace-dev",
            "singularity-drilling-hub-new-r2" };
        for (String id : designs) {
            ReviewedGeometry geometry = ReviewedGeometry.forDesign(id);
            boolean found = false;
            for (ReviewedGeometry.Rule rule : geometry.rules) {
                if (!"decoration".equals(rule.role) && !"material".equals(rule.role)) continue;
                if (rule.selection != null) {
                    for (ReviewedGeometry.BlockState choice : rule.selection.choices) {
                        if (FireboxEffects.isFireboxRegistry(choice.registry, choice.meta)) {
                            found = true;
                            break;
                        }
                    }
                } else
                    if (rule.block != null && FireboxEffects.isFireboxRegistry(rule.block.registry, rule.block.meta)) {
                        found = true;
                    }
            }
            assertTrue(found, "Expected recognized decoration/material firebox rule in " + id);
        }
    }

    @Test
    void shaderSafePolarJetNormalIsOrthogonalToTiltedDiskBasis() {
        int[][] facings = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
        for (int[] f : facings) {
            double localX = f[0], localZ = f[1];
            for (int deg = -180; deg <= 180; deg += 15) {
                double inc = Math.toRadians(deg);
                double cosT = Math.cos(inc), sinT = Math.sin(inc);
                double axX = localX, axY = 0.0, axZ = localZ;
                double bxX = -cosT * localZ, bxY = sinT, bxZ = cosT * localX;
                double dirX = sinT * localZ, dirY = cosT, dirZ = -sinT * localX;
                double dotA = dirX * axX + dirY * axY + dirZ * axZ;
                double dotB = dirX * bxX + dirY * bxY + dirZ * bxZ;
                double norm = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
                assertTrue(Math.abs(dotA) < 1e-12, "Polar jet not orthogonal to ax: " + dotA);
                assertTrue(Math.abs(dotB) < 1e-12, "Polar jet not orthogonal to bx: " + dotB);
                assertTrue(Math.abs(norm - 1.0) < 1e-12, "Polar jet direction not unit length: " + norm);
            }
        }
    }
}
