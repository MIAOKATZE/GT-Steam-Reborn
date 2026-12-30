// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.commands.RuinLocateCommand;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField.ArrivalSearch;

class RoyalCourtLocateTest {

    @Test
    void clippedPierMovesNewCourtsToTheNextStationButKeepsLegacyShores() throws Exception {
        for (int version : new int[] { 0, 2, 3, 4 }) {
            WorldServer world = allocate(WorldServer.class);
            set(world, "provider", new WorldProviderSurface());
            set(world, "perWorldStorage", new MapStorage(null));
            ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
            String id = ForgottenLakeEncounterStructure.encounterId(world, -29999930, 989);
            if (version != 0) data.registerLayout(id, version);
            RuinLocateCommand.Lookup lookup = RuinLocateCommand
                .beginNearest(124L, "forgotten_lake_court", -29999700, 989, world);
            while (!lookup.done()) lookup.step();
            boolean legacy = version == 2 || version == 3;
            assertEquals(legacy ? -29999695 : -29998998, lookup.result().x);
            assertEquals(legacy ? 942 : 3979, lookup.result().z);
            assertEquals(legacy ? -29999695 : -29999236, lookup.compassResult().x);
            assertEquals(legacy ? 942 : 3776, lookup.compassResult().z);
            assertEquals(version != 0, data.known(id));
        }
    }

    @Test
    void dryShoreBeyondTheBorderDoesNotWinOrChangeTheNativeAnchor() {
        int[] center = new int[2], shore = new int[2];
        assertTrue(GTSRVoronoiRiverField.nearestActiveLakeCenter(32L, -29999700, -996, center));
        assertArrayEquals(new int[] { -29999973, -996 }, center);
        assertTrue(GTSRVoronoiRiverField.nearestSanzuArrival(32L, -29999700, -996, center, shore));
        assertArrayEquals(new int[] { -29996238, 98 }, center);
        assertArrayEquals(new int[] { -29995987, 48 }, shore);
        assertTrue(ArrivalSearch.fitsWorld(-29999840, 29999839, 160));
        assertFalse(ArrivalSearch.fitsWorld(-29999841, 0, 160));
        assertFalse(ArrivalSearch.fitsWorld(0, 29999840, 160));
    }
}
