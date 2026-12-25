// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.settings.KeyBinding;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.miaokatzecore.client.firearm.FirearmHud;

class WeaponHudTest {

    @Test
    void sharedBindingsFollowMouseRebindsAndConsumeOnlyTheirOwnClicks() {
        KeyBinding reload = new KeyBinding("key.tacz.reload", Keyboard.KEY_R, "key.categories.tacz");
        KeyBinding mode = new KeyBinding("key.tacz.fire_mode", Keyboard.KEY_B, "key.categories.tacz");
        KeyBinding terminal = new KeyBinding("key.gtswn.terminal_wheel", Keyboard.KEY_C, "gtswn");
        List<KeyBinding> added = new ArrayList<>();
        WeaponKeys keys = new WeaponKeys(new KeyBinding[] { terminal, reload, mode }, added::add, false);
        assertEquals(2, added.size());
        assertEquals(",", keys.modeLabel());
        KeyBinding.onTick(Keyboard.KEY_C);
        assertEquals(0, keys.press(Keyboard.KEY_C, false, false));
        assertTrue(terminal.isPressed());
        KeyBinding.onTick(Keyboard.KEY_B);
        assertEquals(WeaponKeys.MODE, keys.press(Keyboard.KEY_B, false, false));
        assertFalse(mode.isPressed());
        assertEquals(WeaponKeys.MODE, keys.press(Keyboard.KEY_COMMA, false, false));
        mode.setKeyCode(-97);
        reload.setKeyCode(-96);
        assertEquals(0, keys.press(Keyboard.KEY_B, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_R, false, false));
        assertEquals(WeaponKeys.MODE, keys.press(-97, false, false));
        assertEquals(WeaponKeys.RELOAD, keys.press(-96, false, false));
        assertEquals(WeaponKeys.AMMO, keys.press(-96, true, false));
    }

    @Test
    void standaloneOptionsCannotRestoreLegacyCOrV() {
        List<KeyBinding> added = new ArrayList<>();
        WeaponKeys keys = new WeaponKeys(new KeyBinding[0], added::add, false);
        assertEquals(3, added.size());
        for (KeyBinding key : added) {
            assertFalse("key.gtsr.weapon.mode".equals(key.getKeyDescription()));
            assertFalse("key.gtsr.weapon.switch".equals(key.getKeyDescription()));
        }
        assertEquals(0, keys.press(Keyboard.KEY_C, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_V, false, false));
        assertEquals(WeaponKeys.MODE, keys.press(Keyboard.KEY_COMMA, false, false));
        assertEquals(WeaponKeys.RELOAD, keys.press(Keyboard.KEY_R, false, false));
        assertEquals(WeaponKeys.AMMO, keys.press(Keyboard.KEY_R, true, false));
        added.get(2)
            .setKeyCode(-98);
        assertEquals(WeaponKeys.AMMO, keys.press(-98, false, false));
        assertEquals(WeaponKeys.RELOAD, keys.press(Keyboard.KEY_R, true, false));
        for (KeyBinding key : added) key.setKeyCode(0);
        assertEquals(0, keys.press(0, false, false));
        assertEquals("", keys.modeLabel());
        assertEquals("", keys.ammoLabel());
        assertEquals("", keys.reloadLabel());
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
        assertEquals(WeaponHud.Alert.LOAD, WeaponHud.alert(WeaponKind.SINGULARITY, state));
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
        state.mode = WeaponMode.DRUM;
        assertEquals(300, WeaponHud.rpm(WeaponKind.QLZ04, state));
        state.mode = WeaponMode.STANDARD;
        assertEquals(100, WeaponHud.rpm(WeaponKind.QLZ04, state));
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
