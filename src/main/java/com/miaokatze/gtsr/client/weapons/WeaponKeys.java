// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import com.blamejared.controlling.keybinding.ComboKeyBinding;
import com.blamejared.controlling.keybinding.KeyModifier;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.Loader;

/** GTMD registers its bindings during init. Resolve them once in postInit and follow edits to the same objects. */
public final class WeaponKeys {

    static final int RELOAD = 1, AMMO = 2, MODE = 4;
    static WeaponKeys current;
    private static final String PREFIX = "key.gtsr.weapon.";
    private final KeyBinding reload, mode, ammo;
    private final boolean sharedReload, combos;
    private final Supplier<KeyBinding[]> bindings;

    public static void register() {
        if (current != null) return;
        Minecraft mc = Minecraft.getMinecraft();
        current = new WeaponKeys(
            () -> mc.gameSettings.keyBindings,
            ClientRegistry::registerKeyBinding,
            Loader.isModLoaded("controlling"),
            options(
                mc.mcDataDir.toPath()
                    .resolve("options.txt")));
    }

    WeaponKeys(Supplier<KeyBinding[]> bindings, Consumer<KeyBinding> add, boolean controlling,
        Map<String, String> saved) {
        this.bindings = bindings;
        KeyBinding existing = find(bindings.get(), "key.tacz.reload");
        sharedReload = existing != null && !custom(saved.get("reload"), Keyboard.KEY_R);
        reload = sharedReload ? existing : register(add, "reload", Keyboard.KEY_R);
        mode = register(add, "fire_mode", Keyboard.KEY_COMMA);
        ammo = register(add, "select_ammo", Keyboard.KEY_NONE);
        combos = controlling && Chords.available(reload);
        // FML loads current IDs after postInit. Only import non-default values from the retired IDs.
        if (!saved.containsKey("fire_mode")) migrate(mode, saved.get("mode"), Keyboard.KEY_C);
        if (!saved.containsKey("select_ammo")) migrate(ammo, saved.get("switch"), Keyboard.KEY_V);
    }

    static Map<String, String> options(Path path) {
        Map<String, String> saved = new HashMap<>();
        if (!Files.isRegularFile(path)) return saved;
        String prefix = "key_" + PREFIX;
        try {
            for (String line : Files.readAllLines(path)) {
                if (!line.startsWith(prefix)) continue;
                int separator = line.indexOf(':');
                if (separator > prefix.length())
                    saved.put(line.substring(prefix.length(), separator), line.substring(separator + 1));
            }
        } catch (IOException e) {
            GTSteamReborn.LOG.warn("Could not import portable weapon controls", e);
        }
        return saved;
    }

    private static boolean custom(String value, int original) {
        return value != null && !value.equals(Integer.toString(original)) && !value.equals(original + ":NONE");
    }

    private void migrate(KeyBinding key, String value, int original) {
        if (!custom(value, original)) return;
        String[] parts = value.split(":", 2);
        try {
            int code = Integer.parseInt(parts[0]);
            if (code < -100 || code >= Keyboard.KEYBOARD_SIZE) return;
            key.setKeyCode(code);
            if (combos && parts.length == 2) Chords.restore(key, parts[1]);
        } catch (NumberFormatException ignored) {
            // Ignore a malformed legacy entry just as GameSettings would.
        }
    }

    private static KeyBinding find(KeyBinding[] keys, String description) {
        for (KeyBinding key : keys) if (description.equals(key.getKeyDescription())) return key;
        return null;
    }

    private static KeyBinding register(Consumer<KeyBinding> add, String action, int code) {
        KeyBinding key = new KeyBinding(PREFIX + action, code, "key.categories.gtsr.weapons");
        add.accept(key);
        return key;
    }

    // An inactive gun must not carry a previous slot's pressTime into a later, rejected chord.
    void discard(int code) {
        if (code == 0) return;
        drain(mode, code);
        drain(ammo, code);
        if (!sharedReload) drain(reload, code);
    }

    int press(int code, boolean alt, boolean shift) {
        if (code == 0) return 0;
        boolean load = drain(reload, code);
        boolean select = drain(ammo, code);
        boolean change = drain(mode, code);
        if (change && usable(mode)) return MODE;
        if (select && usable(ammo)) return AMMO;
        if (!load || !usable(reload)) return 0;
        boolean modifier = altReload() ? shift : alt;
        if (modifier && ammo.getKeyCode() == 0) return ammoShortcut() ? AMMO : 0;
        return RELOAD;
    }

    private boolean drain(KeyBinding key, int code) {
        if (code != key.getKeyCode()) return false;
        boolean accepted = key.isPressed();
        while (key.isPressed()) {}
        // Vanilla dispatches only one binding per code. Controlling also filters active modifiers.
        return accepted || !combos;
    }

    private boolean same(KeyBinding key, KeyBinding other) {
        return key.getKeyCode() == other.getKeyCode() && (!combos || Chords.same(key, other));
    }

    // Only global in-world controls compete here. Inventory shortcuts and GTMD's held-gun keys are contextual.
    private boolean usable(KeyBinding key) {
        int code = key.getKeyCode();
        if (code == 0 || code == -100 || code == -99) return false;
        if (key != mode && same(key, mode) || key == reload && same(key, ammo)) return false;
        for (KeyBinding other : bindings.get()) {
            if (other.getKeyCode() != code) continue;
            String id = other.getKeyDescription();
            if (id.startsWith("key.journeymap.")) {
                // JourneyMap also polls raw keys for zoom, presets and Ctrl+waypoint.
                if (!id.equals("key.journeymap.create_waypoint") && !id.equals("key.journeymap.map_toggle")
                    || same(key, other)
                    || combos && Chords.control(key)) return false;
            } else if (reserved(id, code, same(key, other))) return false;
        }
        return true;
    }

    static boolean reserved(String id, int code, boolean sameChord) {
        // These screens compare the raw keyboard code, even when Controlling rejects the chord.
        if (id.equals("key.gtmd.front") || id.equals("key.gtswn.engineering") || id.equals("key.gtswn.dashboard"))
            return code > 0;
        return sameChord && (id.startsWith("key.gtswn.") || id.equals("gtswn.monitor.key.open")
            || id.equals("key.gtmd.battlefield")
            || id.equals("gttacz.hud.settings")
            || id.equals("key.attack")
            || id.equals("key.use"));
    }

    private boolean ammoShortcut() {
        if (!combos) return true;
        for (KeyBinding other : bindings.get()) {
            if (other.getKeyCode() == reload.getKeyCode() && Chords.shortcut(other, altReload())) return false;
        }
        return true;
    }

    private boolean altReload() {
        return combos && Chords.alt(reload);
    }

    private String label(KeyBinding key) {
        if (!usable(key)) return "";
        if (key.getKeyCode() == Keyboard.KEY_COMMA && (!combos || Chords.plain(key))) return ",";
        return combos ? Chords.label(key) : GameSettings.getKeyDisplayString(key.getKeyCode());
    }

    String modeLabel() {
        return label(mode);
    }

    String ammoLabel() {
        if (ammo.getKeyCode() != 0) return label(ammo);
        String load = reloadLabel();
        return load.isEmpty() || !ammoShortcut() ? "" : (altReload() ? "Shift+" : "Alt+") + load;
    }

    String reloadLabel() {
        return label(reload);
    }

    private static String keycap(String text) {
        if (",".equals(text)) return " §e§l,§r§7 ";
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

        static void restore(KeyBinding key, String name) {
            ((ComboKeyBinding) key).controlling$setKeyModifier(KeyModifier.fromSerializedName(name));
        }

        static boolean same(KeyBinding key, KeyBinding other) {
            return ((ComboKeyBinding) key).controlling$conflicts(other);
        }

        static boolean control(KeyBinding key) {
            return ((ComboKeyBinding) key).controlling$getKeyModifier() == KeyModifier.CONTROL;
        }

        static boolean shortcut(KeyBinding key, boolean shift) {
            return ((ComboKeyBinding) key).controlling$getKeyModifier()
                == (shift ? KeyModifier.SHIFT : KeyModifier.ALT);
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
