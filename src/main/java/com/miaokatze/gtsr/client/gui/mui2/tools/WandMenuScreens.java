// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.tools;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.miaokatze.gtsr.common.debug.MachineDebugRegistry;
import com.miaokatze.gtsr.common.debug.MachineDebugRegistry.Option;
import com.miaokatze.gtsr.common.gui.mui2.BoundedTerminalScreen;
import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.TerminalViewport;
import com.miaokatze.gtsr.common.items.SingularityTuningWand;
import com.miaokatze.gtsr.common.network.WandNet;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The server continues to authorize target profiles and to validate every profile update. */
@SideOnly(Side.CLIENT)
public final class WandMenuScreens {

    public static final String FAMILIES = "wand_families", PROFILE = "wand_profile";
    private static final int WIDTH = 432, HEIGHT = 300;

    private WandMenuScreens() {}

    public static void openFamilies() {
        open(familiesPanel());
    }

    public static void openProfile(int token, String family, Option[] options, int[] values, boolean air) {
        open(profilePanel(token, family, options, values, air));
    }

    private static void open(ModularPanel panel) {
        ClientGUI.open(new BoundedTerminalScreen("gtsr", panel, WIDTH, HEIGHT).pausesGame(false));
    }

    public static ModularPanel familiesPanel() {
        return new Menu(FAMILIES, new Profile(0, "", new Option[0], new int[0], true));
    }

    public static ModularPanel profilePanel(int token, String family, Option[] options, int[] initial, boolean air) {
        return new Menu(PROFILE, new Profile(token, family, options, initial, air));
    }

    private static final class Menu extends ResponsiveTerminalPanel {

        private final Profile profile;

        Menu(String name, Profile profile) {
            super(name, WIDTH, HEIGHT, BuiltinSkins.INDUSTRIAL);
            this.profile = profile;
        }

        @Override
        protected void layout(UiSkin.Context skin, int width, int height) {
            removeAll();
            ParentWidget<?> body = new ParentWidget<>().pos(0, 0)
                .width(width);
            int contentHeight = WandLayout.attach(body, skin, profile, width);
            body.height(contentHeight);
            height(Math.min(height, contentHeight));
            if (height >= contentHeight) child(body);
            else child(
                TerminalViewport.wrapExact("wand.viewport", body, width, contentHeight)
                    .sizeRel(1f));
        }

        @Override
        public boolean onKeyPressed(char typedChar, int keyCode) {
            if (keyCode == Keyboard.KEY_ESCAPE && PROFILE.equals(getName()) && profile.air()) {
                profile.done();
                return true;
            }
            return super.onKeyPressed(typedChar, keyCode);
        }
    }

    private static final class Profile implements WandLayout.Session {

        private final int token;
        private final String family;
        private final Option[] options;
        private final int[] values;
        private final boolean air;
        private final Map<String, Integer> indices = new LinkedHashMap<>();

        Profile(int token, String family, Option[] options, int[] initial, boolean air) {
            this.token = token;
            this.family = family;
            this.options = options;
            this.values = Arrays.copyOf(initial, options.length);
            this.air = air;
            for (int i = 0; i < values.length; i++) {
                indices.put(options[i].key(), i);
                if (values[i] < 0 || values[i] >= options[i].values().length) values[i] = 0;
            }
        }

        @Override
        public String family() {
            return family;
        }

        @Override
        public boolean air() {
            return air;
        }

        @Override
        public List<String> families() {
            return Arrays.asList(MachineDebugRegistry.families());
        }

        @Override
        public List<String> keys() {
            return new java.util.ArrayList<>(indices.keySet());
        }

        @Override
        public List<String> choices(String key) {
            return Arrays.stream(options[indices.get(key)].values())
                .map(StatCollector::translateToLocal)
                .collect(Collectors.toList());
        }

        @Override
        public int selected(String key) {
            return values[indices.get(key)];
        }

        @Override
        public String choice(String key) {
            int i = indices.get(key);
            return StatCollector.translateToLocal(options[i].values()[values[i]]);
        }

        @Override
        public void select(String selectedFamily) {
            var player = Minecraft.getMinecraft().thePlayer;
            var held = player == null ? null : player.getHeldItem();
            if (held == null || !(held.getItem() instanceof SingularityTuningWand)) return;
            var adapter = MachineDebugRegistry.findFamily(selectedFamily);
            if (adapter == null) return;
            int[] saved = MachineDebugRegistry.readProfile(held, adapter, null);
            WandNet.sendMode(selectedFamily);
            openProfile(0, selectedFamily, adapter.options(null), saved, true);
        }

        @Override
        public void choose(String key, int choice) {
            int index = indices.get(key);
            if (choice < 0 || choice >= options[index].values().length || values[index] == choice) return;
            values[index] = choice;
            if (air) WandNet.sendAirProfile(family, values);
            else WandNet.sendProfile(token, values);
        }

        @Override
        public void done() {
            if (!family.isEmpty() && air) {
                openFamilies();
            } else {
                ModularScreen screen = ModularScreen.getCurrent();
                if (screen != null) screen.close();
            }
        }
    }
}
