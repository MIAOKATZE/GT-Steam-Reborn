// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.client.settings.KeyBinding;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.input.Keyboard;

class WeaponKeysTest {

    private final List<KeyBinding> bindings = new ArrayList<>();

    private KeyBinding add(String id, int code) {
        KeyBinding key = new KeyBinding(id, code, "controls");
        bindings.add(key);
        return key;
    }

    private WeaponKeys register(Map<String, String> saved) {
        return new WeaponKeys(() -> bindings.toArray(new KeyBinding[0]), bindings::add, false, saved);
    }

    private KeyBinding weapon(String action) {
        for (KeyBinding key : bindings) {
            if (key.getKeyDescription()
                .equals("key.gtsr.weapon." + action)) return key;
        }
        throw new AssertionError(action);
    }

    @Test
    void neverConsumesAnotherGunsModeOrASuspendedSeatsReload() {
        KeyBinding reload = add("key.tacz.reload", Keyboard.KEY_R);
        KeyBinding mode = add("key.tacz.fire_mode", Keyboard.KEY_B);
        WeaponKeys keys = register(Collections.emptyMap());
        assertEquals(4, bindings.size());
        assertEquals(net.minecraft.util.StatCollector.translateToLocal("gtsr.weapon.key.comma"), keys.modeLabel());
        KeyBinding.onTick(Keyboard.KEY_B);
        assertEquals(0, keys.press(Keyboard.KEY_B, false, false));
        assertTrue(mode.isPressed());
        KeyBinding.onTick(Keyboard.KEY_R);
        keys.discard(Keyboard.KEY_R);
        assertTrue(reload.isPressed());
        KeyBinding.onTick(Keyboard.KEY_COMMA);
        keys.discard(Keyboard.KEY_COMMA);
        assertFalse(weapon("fire_mode").isPressed());

        mode.setKeyCode(-97);
        reload.setKeyCode(-96);
        assertEquals(0, keys.press(-97, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_R, false, false));
        assertEquals(WeaponKeys.RELOAD, keys.press(-96, false, false));
        assertEquals(WeaponKeys.AMMO, keys.press(-96, true, false));
        weapon("fire_mode").setKeyCode(0);
        assertEquals("", keys.modeLabel());
        assertEquals(0, keys.press(-97, false, false));
    }

    @Test
    void oldDefaultsYieldToTerminalAndMapAndCustomConflictsTrackLiveRebinds(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("options.txt");
        Files.write(
            file,
            Arrays.asList(
                "key_key.gtsr.weapon.mode:46",
                "key_key.gtsr.weapon.switch:47",
                "key_key.gtsr.weapon.reload:19"));
        add("key.tacz.reload", Keyboard.KEY_R);
        add("key.tacz.fire_mode", Keyboard.KEY_B);
        add("key.tacz.melee", Keyboard.KEY_V);
        KeyBinding terminal = add("key.gtswn.terminal_wheel", Keyboard.KEY_C);
        WeaponKeys keys = register(WeaponKeys.options(file));
        assertEquals(6, bindings.size());
        KeyBinding waypoint = add("key.journeymap.create_waypoint", Keyboard.KEY_B);
        assertEquals(WeaponKeys.MODE, keys.press(Keyboard.KEY_COMMA, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_V, false, false));
        for (KeyBinding other : Arrays.asList(terminal, waypoint)) {
            int code = other.getKeyCode();
            KeyBinding.onTick(code);
            assertEquals(0, keys.press(code, false, false));
            weapon("fire_mode").setKeyCode(code);
            assertEquals(0, keys.press(code, false, false));
            assertEquals("", keys.modeLabel());
            assertTrue(other.isPressed());
            other.setKeyCode(0);
            assertEquals(WeaponKeys.MODE, keys.press(code, false, false));
        }
    }

    @Test
    void rawCameraKeysIgnoreModifiersButGunSettingsRespectThem() {
        for (String id : Arrays.asList("key.gtmd.front", "key.gtswn.engineering", "key.gtswn.dashboard")) {
            assertTrue(WeaponKeys.reserved(id, Keyboard.KEY_K, false));
            assertTrue(WeaponKeys.reserved(id, Keyboard.KEY_K, true));
            assertFalse(WeaponKeys.reserved(id, -97, true));
        }
        assertFalse(WeaponKeys.reserved("gttacz.hud.settings", Keyboard.KEY_BACKSLASH, false));
        KeyBinding settings = add("gttacz.hud.settings", Keyboard.KEY_BACKSLASH);
        WeaponKeys keys = register(Collections.emptyMap());
        weapon("fire_mode").setKeyCode(Keyboard.KEY_BACKSLASH);
        KeyBinding.onTick(Keyboard.KEY_BACKSLASH);
        assertEquals(0, keys.press(Keyboard.KEY_BACKSLASH, false, false));
        assertEquals("", keys.modeLabel());
        assertTrue(settings.isPressed());
    }

    @Test
    void customLegacyButtonsSurviveButCannotOverrideNewIds(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("options.txt");
        Files.write(
            file,
            Arrays.asList(
                "key_key.gtsr.weapon.mode:-97",
                "key_key.gtsr.weapon.switch:-96",
                "key_key.gtsr.weapon.reload:0",
                "key_key.gtsr.weapon.select_ammo:0"));
        add("key.tacz.reload", Keyboard.KEY_R);
        WeaponKeys keys = register(WeaponKeys.options(file));
        assertEquals(Keyboard.KEY_R, weapon("reload").getKeyCodeDefault());
        assertEquals(Keyboard.KEY_COMMA, weapon("fire_mode").getKeyCodeDefault());
        assertEquals(WeaponKeys.MODE, keys.press(-97, false, false));
        assertEquals(0, keys.press(-96, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_COMMA, false, false));
    }

    @Test
    void sideButtonsAndUnboundActionsUseOnlyTheAdvertisedShortcut() {
        WeaponKeys keys = register(Collections.singletonMap("switch", "-96"));
        assertEquals(3, bindings.size());
        assertEquals(WeaponKeys.AMMO, keys.press(-96, false, false));
        assertEquals(WeaponKeys.RELOAD, keys.press(Keyboard.KEY_R, true, false));
        weapon("select_ammo").setKeyCode(0);
        assertEquals(WeaponKeys.AMMO, keys.press(Keyboard.KEY_R, true, false));
        for (KeyBinding key : bindings) key.setKeyCode(0);
        assertEquals(0, keys.press(0, false, false));
        assertEquals(0, keys.press(Keyboard.KEY_R, true, false));
        assertEquals("", keys.modeLabel());
        assertEquals("", keys.ammoLabel());
        assertEquals("", keys.reloadLabel());
    }

    @Test
    void duplicatesHaveOneOwnerAndNoStaleHints() {
        WeaponKeys keys = register(Collections.emptyMap());
        for (int code : new int[] { Keyboard.KEY_R, Keyboard.KEY_COMMA, -97, -96, -100, -99, 0 }) {
            for (KeyBinding key : bindings) key.setKeyCode(code);
            int expected = code == 0 || code <= -99 ? 0 : WeaponKeys.MODE;
            assertEquals(expected, keys.press(code, false, false));
            assertEquals("", keys.reloadLabel());
            assertEquals("", keys.ammoLabel());
        }
    }
}
