// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Receives the clamped logical bounds before ModularUI sizes the child controls. */
@SideOnly(Side.CLIENT)
public abstract class ResponsiveTerminalPanel extends ModularPanel {

    private final UiSkin fallback;
    private UiSkin.Context skin;
    private int contentWidth, contentHeight;

    protected ResponsiveTerminalPanel(String name, int width, int height, UiSkin fallback) {
        super(name);
        this.fallback = fallback;
        this.contentWidth = width;
        this.contentHeight = height;
        size(width, height);
    }

    public static UiSkin.Context attachSkin(ModularPanel panel, UiSkin fallback) {
        String theme = panel.getTheme()
            .getId();
        UiSkin selected = V8Skins.fromTheme(theme);
        if (selected == null) {
            for (UiSkin standard : new UiSkin[] { BuiltinSkins.INDUSTRIAL, BuiltinSkins.SCIFI, BuiltinSkins.NEKO,
                BuiltinSkins.KRAFT, BuiltinSkins.ENAMEL }) {
                if (standard.themeId()
                    .equals(theme)) {
                    selected = V8Skins.of(standard);
                    break;
                }
            }
        }
        UiSkin.Context context = new UiSkin.Context(selected == null ? V8Skins.of(fallback) : selected);
        context.attachPanel(panel);
        panel.background(
            context.skin()
                .surfaces()
                .panelBackground());
        return context;
    }

    @Override
    public void onInit() {
        super.onInit();
        skin = attachSkin(this, fallback);
        redraw();
    }

    final void sizeContent(int width, int height) {
        if (contentWidth == width && contentHeight == height) return;
        contentWidth = width;
        contentHeight = height;
        size(width, height);
        if (skin != null) redraw();
    }

    protected final void redraw() {
        layout(skin, contentWidth, contentHeight);
    }

    protected abstract void layout(UiSkin.Context skin, int width, int height);
}
