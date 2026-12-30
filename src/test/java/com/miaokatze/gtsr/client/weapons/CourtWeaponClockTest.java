// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.weapons.PortableWeaponClient.State;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

class CourtWeaponClockTest {

    @Test
    void sameTickReceiptAndRecoilPauseOnlyForTheLockedPlayer() {
        State locked = new State(7);
        State outside = new State(8);
        int last = CourtClock.STOP - 1;
        locked.shots.add(locked.frame(last, 0), 0, false);
        outside.shots.add(outside.frame(last, 0), 0, false);
        for (int now = CourtClock.STOP; now < CourtClock.RESUME; now++) {
            locked.hold(now);
            locked.received = locked.tick(now);
            locked.hold(now);
            locked.hold(now);
            assertEquals(last, locked.tick(now));
            assertEquals(0, locked.tick(now) - locked.received);
            assertEquals(0F, locked.shots.latestAge(locked.frame(now, .75F)));
            assertEquals((now - last) / 20F, outside.shots.latestAge(outside.frame(now, 0)), .00001F);
        }
        assertEquals(1, locked.tick(CourtClock.RESUME) - locked.received);
        assertEquals(.075F, locked.shots.latestAge(locked.frame(CourtClock.RESUME, .5F)), .00001F);
    }

    @Test
    void releasingEarlyNeverCarriesADebtIntoTheNextCast() {
        State locked = new State(9);
        locked.received = locked.tick(10);
        for (int now = 12; now < 24; now++) locked.hold(now);
        assertEquals(2, locked.tick(24) - locked.received);
        locked.hold(110);
        locked.shots.add(locked.frame(110, 0), 0, false);
        locked.hold(111);
        assertEquals(0F, locked.shots.latestAge(locked.frame(111, .5F)));
        assertEquals(88, locked.tick(112) - locked.received);
        assertEquals(.05F, locked.shots.latestAge(locked.frame(112, 0)), .00001F);
    }
}
