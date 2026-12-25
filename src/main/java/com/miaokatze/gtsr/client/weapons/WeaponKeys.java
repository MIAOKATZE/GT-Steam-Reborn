// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import com.blamejared.controlling.keybinding.ComboKeyBinding;
import com.blamejared.controlling.keybinding.KeyModifier;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.Loader;

/** GTMD registers its bindings during init. Resolve them once in postInit and follow edits to the same objects. */
public final class WeaponKeys {

    static final int RELOAD = 1, AMMO = 2, MODE = 4;
    static WeaponKeys current;
    private final KeyBinding reload, sharedMode, mode, ammo;
    private final boolean combos;

    public static void register() {
        if (current == null) current = new WeaponKeys(
            Minecraft.getMinecraft().gameSettings.keyBindings,
            ClientRegistry::registerKeyBinding,
            Loader.isModLoaded("controlling"));
    }

    WeaponKeys(KeyBinding[] keys, Consumer<KeyBinding> add, boolean controlling) {
        KeyBinding existing = find(keys, "key.tacz.reload");
        reload = existing != null ? existing : register(add, "reload", Keyboard.KEY_R);
        sharedMode = find(keys, "key.tacz.fire_mode");
        // New action IDs retire the old options.txt defaults C (GTSWN terminal) and V (GTMD melee).
        mode = register(add, "fire_mode", Keyboard.KEY_COMMA);
        ammo = register(add, "select_ammo", Keyboard.KEY_NONE);
        combos = controlling && Chords.available(reload);
    }

    private static KeyBinding find(KeyBinding[] keys, String description) {
        for (KeyBinding key : keys) if (description.equals(key.getKeyDescription())) return key;
        return null;
    }

    private static KeyBinding register(Consumer<KeyBinding> add, String action, int code) {
        KeyBinding key = new KeyBinding("key.gtsr.weapon." + action, code, "key.categories.gtsr.weapons");
        add.accept(key);
        return key;
    }

    // Only called for a held GTSR gun. GTMD also reads reload on this event, and mode at tick end.
    int press(int code, boolean alt, boolean shift) {
        if (code == 0) return 0;
        boolean load = edge(reload, code);
        boolean select = edge(ammo, code);
        boolean change = edge(mode, code) | edge(sharedMode, code);
        if (change) return MODE;
        if (select) return AMMO;
        if (!load) return 0;
        boolean modifier = altReload() ? shift : alt;
        return modifier && ammo.getKeyCode() == 0 ? AMMO : RELOAD;
    }

    private boolean edge(KeyBinding key, int code) {
        if (key == null || code != key.getKeyCode()) return false;
        boolean accepted = key.isPressed();
        while (key.isPressed()) {}
        // Vanilla dispatches only one binding per code. Controlling also filters active modifiers.
        return accepted || !combos;
    }

    private boolean altReload() {
        return combos && Chords.alt(reload);
    }

    private String label(KeyBinding key) {
        if (key == null || key.getKeyCode() == 0) return "";
        if (key.getKeyCode() == Keyboard.KEY_COMMA && (!combos || Chords.plain(key))) return ",";
        return combos ? Chords.label(key) : GameSettings.getKeyDisplayString(key.getKeyCode());
    }

    String modeLabel() {
        // GTMD's default B also creates a JourneyMap waypoint in SH. Keep it playable without advertising both.
        return label(mode.getKeyCode() == 0 ? sharedMode : mode);
    }

    String ammoLabel() {
        String select = label(ammo);
        if (!select.isEmpty() || reload == null || reload.getKeyCode() == 0) return select;
        return (altReload() ? "Shift+" : "Alt+") + label(reload);
    }

    String reloadLabel() {
        return label(reload);
    }

    private static String keycap(String text) {
        return text.isEmpty() ? StatCollector.translateToLocal("miaokatzecore.keys.unbound") : text;
    }

    public static String tooltip(String template) {
        return String.format(
            Locale.ROOT,
            template,
            keycap(current.modeLabel()),
            keycap(current.ammoLabel()),
            keycap(current.reloadLabel()));
    }

    private static final class Chords {

        static boolean available(KeyBinding key) {
            return key instanceof ComboKeyBinding;
        }

        static boolean plain(KeyBinding key) {
            return ((ComboKeyBinding) key).controlling$getKeyModifier() == KeyModifier.NONE;
        }

        static boolean alt(KeyBinding key) {
            return ((ComboKeyBinding) key).controlling$getKeyModifier() == KeyModifier.ALT;
        }

        static String label(KeyBinding key) {
            return ((ComboKeyBinding) key).controlling$getDisplayName();
        }
    }
}
