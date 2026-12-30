// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.world.WorldServer;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterProgress.Visit;

import cpw.mods.fml.common.gameevent.PlayerEvent;

class ArenaFlightTest {

    @Test
    @SuppressWarnings("unchecked")
    void respawnReusingAnEntityIdAndSameTickDimensionReturnBothStartFresh() throws Exception {
        EncounterProgress progress = new EncounterProgress();
        Map<EntityPlayerMP, Visit> visits = (Map<EntityPlayerMP, Visit>) get(progress, "visits");
        EntityPlayerMP old = allocate(EntityPlayerMP.class), fresh = allocate(EntityPlayerMP.class);
        old.setEntityId(41);
        fresh.setEntityId(41);
        assertEquals(old, fresh);
        Visit previous = new Visit(), current = new Visit();
        assertTrue(previous.flightChanged(true));
        visits.put(old, previous);
        assertNull(visits.get(fresh));
        visits.put(fresh, current);
        assertTrue(current.flightChanged(true));

        fresh.worldObj = allocate(WorldServer.class);
        set(fresh.worldObj, "provider", allocate(WorldProviderProsperityRuins.class));
        progress.arrived(new PlayerEvent.PlayerChangedDimensionEvent(fresh, 0, 1));
        assertNull(visits.get(fresh));
        assertSame(previous, visits.get(old));
    }

    @Test
    void onlyAnUnbrokenArrivalLockNeedsASingleFlightRepair() {
        for (int phases = 0; phases < 32; phases++) {
            Visit visit = new Visit();
            boolean last = false;
            int repairs = 0;
            for (int tick = 0; tick < 200; tick++) {
                boolean lock = (phases & 1 << Math.min(4, tick / 5)) != 0;
                assertEquals(last != lock, visit.flightChanged(lock));
                if (tick % 5 == 4 && visit.arrivalSample() && visit.groundedOnArrival) {
                    assertEquals(19, tick);
                    repairs++;
                }
                last = lock;
            }
            assertEquals((phases & 15) == 15 ? 1 : 0, repairs);
        }
        Visit departed = new Visit();
        assertTrue(departed.flightChanged(true));
        assertTrue(departed.flightChanged(false));
        assertTrue(departed.flightChanged(true));
        assertFalse(departed.groundedOnArrival);
    }

    @Test
    void onlyCreativePlayersRetainFlightIncludingEquipmentRegrants() {
        PlayerCapabilities caps = new PlayerCapabilities();
        for (int bits = 0; bits < 8; bits++) {
            caps.isCreativeMode = (bits & 4) != 0;
            for (int tick = 0; tick < 3; tick++) {
                caps.allowFlying = (bits & 2) != 0;
                caps.isFlying = (bits & 1) != 0;
                caps.allowEdit = false;
                ArenaFlight.ground(caps);
                assertEquals((bits & 6) == 6, caps.allowFlying);
                assertEquals((bits & 5) == 5, caps.isFlying);
                assertEquals((bits & 4) != 0, caps.isCreativeMode);
                assertEquals(false, caps.allowEdit);
            }
        }
    }
}
