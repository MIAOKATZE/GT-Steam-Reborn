// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.miaokatzecore.client.firearm.FirearmHud;

class WeaponHudTest {

    @Test
    void ammoAvailabilityAndModeInvalidateThePanelEvenWithoutFiring() {
        Snapshot old = new Snapshot(), next = new Snapshot();
        assertTrue(WeaponHud.sameReadout(WeaponKind.T20, old, next));
        next.alternateAmmo = true;
        assertFalse(WeaponHud.sameReadout(WeaponKind.T20, old, next));
        old.alternateAmmo = true;
        next.mode = WeaponMode.ALTERNATE;
        assertFalse(WeaponHud.sameReadout(WeaponKind.T20, old, next));
        old.mode = next.mode;
        next.ammoType = 1;
        assertFalse(WeaponHud.sameReadout(WeaponKind.T20, old, next));
        assertEquals("", WeaponHud.hint(""));
        assertEquals("[Alt+Mouse 4] ", WeaponHud.hint("Alt+Mouse 4"));
    }

    @Test
    void activeBeltNeverCountsAsSpareOrOffersToReloadItself() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            Snapshot state = new Snapshot();
            int low = kind.capacity / 5;
            for (int rounds = 1; rounds <= kind.capacity; rounds++) {
                state.magazine = state.reserve = rounds;
                assertFalse(WeaponHud.showReload(kind, state));
                assertEquals(
                    rounds <= low ? WeaponHud.Alert.LOW : WeaponHud.Alert.NO_RESERVE,
                    WeaponHud.alert(kind, state));
                state.reserve += kind.capacity - 1;
                assertEquals(rounds <= low, WeaponHud.showReload(kind, state));
                assertEquals(
                    rounds <= low ? WeaponHud.Alert.LOW : WeaponHud.Alert.RESERVE,
                    WeaponHud.alert(kind, state));
                state.reserve++;
                assertEquals(rounds <= low ? WeaponHud.Alert.LOW : WeaponHud.Alert.NONE, WeaponHud.alert(kind, state));
            }
        }
    }

    @Test
    void anAlternativeBeltIsAvailableWithoutBeingCountedTwice() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            Snapshot state = new Snapshot();
            state.alternateAmmo = true;
            for (int rounds = 1; rounds <= kind.capacity; rounds++) {
                state.alternateReserve = rounds;
                assertTrue(WeaponHud.showReload(kind, state));
                assertEquals(WeaponHud.Alert.LOAD, WeaponHud.alert(kind, state));
                assertEquals(0, WeaponHud.spare(kind, state));
            }
            state.reserve = state.magazine = kind.capacity;
            assertEquals(WeaponHud.Alert.NONE, WeaponHud.alert(kind, state));
            assertFalse(WeaponHud.showReload(kind, state));
        }
    }

    @Test
    void focusAndReloadKeepTextOutOfTheSight() {
        Snapshot state = new Snapshot();
        state.reserve = 1;
        assertTrue(WeaponHud.showWarning(state, .49f));
        assertFalse(WeaponHud.showWarning(state, .5f));
        assertFalse(WeaponHud.showWarning(state, 1));
        assertFalse(WeaponHud.showReload(WeaponKind.SINGULARITY, state));
        assertFalse(WeaponHud.showReload(WeaponKind.CONTAINMENT, state));
        state.inFlight = true;
        assertFalse(WeaponHud.showReload(WeaponKind.SINGULARITY, state));
        state.inFlight = false;
        state.remoteTicks = 1;
        assertFalse(WeaponHud.showReload(WeaponKind.SINGULARITY, state));
        state.remoteTicks = 0;
        state.reloadTicks = 1;
        assertFalse(WeaponHud.showWarning(state, 0));
        assertFalse(WeaponHud.showReload(WeaponKind.SINGULARITY, state));
    }

    @Test
    void everyModeHasItsOwnLabelAndOnlyBeltsAreStillInInventory() {
        Snapshot state = new Snapshot();
        for (WeaponKind kind : WeaponKind.values()) {
            Set<String> names = new HashSet<>();
            for (int mode = 0; mode < WeaponMode.count(kind); mode++) {
                assertTrue(names.add(WeaponHud.modeName(kind, mode)));
                for (int rounds = 0; rounds <= WeaponMode.capacity(kind, mode); rounds++) {
                    state.magazine = rounds;
                    state.reserve = 13 + rounds;
                    int expected = kind == WeaponKind.LM12 || kind == WeaponKind.T20 ? 13 : 13 + rounds;
                    assertEquals(expected, WeaponHud.spare(kind, state));
                }
            }
            assertEquals(
                kind == WeaponKind.CONTAINMENT,
                WeaponHud.ammoName(kind, 0)
                    .equals(WeaponHud.ammoName(kind, 1)));
        }
    }

    @Test
    void warningsFollowThePaidWindowAndNeverAskForAContainmentReload() {
        Snapshot state = new Snapshot();
        state.mode = WeaponMode.ALTERNATE;
        for (int reserve = 0; reserve < 4; reserve++) {
            state.reserve = reserve;
            for (int ticks = 120; ticks > 0; ticks--) {
                state.beamTicks = ticks;
                assertEquals(
                    ticks > 20 ? WeaponHud.Alert.NONE : WeaponHud.Alert.BEAM,
                    WeaponHud.alert(WeaponKind.CONTAINMENT, state));
            }
            state.beamTicks = 0;
            assertEquals(
                reserve == 0 ? WeaponHud.Alert.EMPTY : reserve == 1 ? WeaponHud.Alert.LOW : WeaponHud.Alert.NONE,
                WeaponHud.alert(WeaponKind.CONTAINMENT, state));
        }
    }

    @Test
    void emptyReloadRemoteAndHeatHaveDistinctPriorities() {
        Snapshot state = new Snapshot();
        assertEquals(WeaponHud.Alert.EMPTY, WeaponHud.alert(WeaponKind.SINGULARITY, state));
        state.reserve = 1;
        assertEquals(WeaponHud.Alert.LOW, WeaponHud.alert(WeaponKind.SINGULARITY, state));
        state.inFlight = true;
        assertEquals(WeaponHud.Alert.NONE, WeaponHud.alert(WeaponKind.SINGULARITY, state));
        state.inFlight = false;
        state.remoteTicks = 50;
        assertEquals(WeaponHud.Alert.NONE, WeaponHud.alert(WeaponKind.SINGULARITY, state));
        state.remoteTicks = 0;
        state.reloadTicks = 12;
        assertEquals(WeaponHud.Alert.NONE, WeaponHud.alert(WeaponKind.T20, state));
        state.overheated = true;
        assertEquals(WeaponHud.Alert.HOT, WeaponHud.alert(WeaponKind.T20, state));
    }

    @Test
    void switchingDrumsAndSpinningDownCannotKeepThePreviousRoundsRate() {
        Snapshot state = new Snapshot();
        state.shotInterval = 12;
        state.mode = WeaponMode.STANDARD;
        assertEquals(300, WeaponHud.rpm(WeaponKind.QLZ04, state));
        assertEquals("quick", WeaponHud.modeName(WeaponKind.QLZ04, state.mode));
        state.shotInterval = 4;
        for (int mode : new int[] { WeaponMode.ALTERNATE, WeaponMode.DRUM }) {
            state.mode = mode;
            assertEquals(100, WeaponHud.rpm(WeaponKind.QLZ04, state));
        }
        for (int mode = 0; mode <= 1; mode++) {
            state.mode = mode;
            int rate = 0;
            for (int spin = 0; spin <= 160; spin++) {
                state.chargeTicks = spin;
                int next = WeaponHud.rpm(WeaponKind.LM12, state);
                assertTrue(next >= rate);
                rate = next;
            }
            assertEquals(mode == 0 ? 1200 : 600, rate);
        }
    }

    @Test
    void legacyRoundsStayVisibleUntilTheyAreFiredOrRefunded() {
        WeaponKind kind = WeaponKind.QLZ04;
        Snapshot state = new Snapshot();
        state.kind = kind.id;
        for (int mode = 0; mode < WeaponMode.count(kind); mode++) {
            state.mode = mode;
            for (int rounds = 0; rounds <= 13; rounds++) {
                state.magazine = rounds;
                assertEquals(rounds <= (mode == WeaponMode.DRUM ? 8 : 12), WeaponHud.readable(kind, state));
            }
        }
    }

    @Test
    void staleOrNegativeReceiptsNeverReachTheRenderer() {
        WeaponHud hud = new WeaponHud();
        for (WeaponKind kind : WeaponKind.values()) {
            Snapshot state = new Snapshot();
            state.kind = kind.id;
            state.magazine = -1;
            hud.update(null, kind, state, 0);
            hud.draw(null, 0, 0, state, 0, 0);
            state.magazine = 0;
            state.reserve = Integer.MIN_VALUE;
            hud.update(null, kind, state, 0);
            hud.draw(null, 0, 0, state, 0, 0);
            state.reserve = 0;
            state.magazine = kind.capacity + 1;
            hud.update(null, kind, state, 0);
            hud.draw(null, 0, 0, state, 0, 0);
            state.magazine = 0;
            state.ammoType = -1;
            hud.update(null, kind, state, 0);
            hud.draw(null, 0, 0, state, 0, 0);
            state.ammoType = 0;
            state.kind = -1;
            hud.update(null, kind, state, 0);
            hud.draw(null, 0, 0, state, 0, 0);
        }
    }

    @Test
    void focusTightensTheReticleAndEachShotDecaysToHipWidth() {
        assertEquals(8, FirearmHud.gap(0, 0));
        assertEquals(5, FirearmHud.gap(0, 1000));
        for (int age = 0; age <= 10; age++) {
            assertEquals(2, FirearmHud.gap(1, age));
            for (int step = 1; step <= 100; step++) {
                float focus = step / 100f;
                assertTrue(FirearmHud.gap(focus, age) <= FirearmHud.gap((step - 1) / 100f, age));
                assertTrue(FirearmHud.gap(focus, age) >= FirearmHud.gap(focus, age + 1));
            }
        }
    }
}
