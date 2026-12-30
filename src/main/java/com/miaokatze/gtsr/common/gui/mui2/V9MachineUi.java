// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.TreeUtil;
import com.cleanroommc.modularui.widget.AbstractScrollWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoSlots;

import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Applies the industrial skin to controls which keep their native synchronization handlers. */
@SideOnly(Side.CLIENT)
public final class V9MachineUi {

    private V9MachineUi() {}

    public static ScaledResolution viewport() {
        Minecraft mc = Minecraft.getMinecraft();
        return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
    }

    public static UiSkin.Context industrial() {
        return new UiSkin.Context(V8Skins.of(BuiltinSkins.INDUSTRIAL));
    }

    public static void skin(ModularPanel panel, UiSkin.Context skin) {
        skin.attachPanel(panel);
        panel.background(
            skin.skin()
                .surfaces()
                .panelBackground());
        TreeUtil.foreachChildBFS(panel, child -> {
            if (child instanceof ItemSlot slot) {
                MiaoSlots.skinItemSlot(skin, slot);
            } else if (child instanceof TextFieldWidget field) {
                V8ControlSurfaces.skinInput(skin, field);
            } else if (child instanceof TextWidget<?>text) {
                text.color(
                    skin.skin()
                        .palette()
                        .textBody())
                    .shadow(false);
            } else if (child instanceof ButtonWidget<?>button && !(button instanceof MiaoButton)
                && button.getBackground() != IDrawable.EMPTY) {
                    IDrawable old = button.getBackground();
                    DynamicDrawable live = old instanceof DynamicDrawable dynamic ? dynamic : null;
                    IDrawable face = V8ControlSurfaces.buttonFace(
                        skin,
                        button,
                        () -> button.isEnabled() && (live == null || live.getSupplier()
                            .get() != TerminalUiStyle.DISABLED),
                        () -> live != null && live.getSupplier()
                            .get() == TerminalUiStyle.CHIP_ACTIVE,
                        DomainIconButton.KeyTone.STANDARD);
                    button.background(face)
                        .hoverBackground(face)
                        .disableThemeBackground(true);
                    if (button.getOverlay() instanceof IKey key) key.color(
                        skin.skin()
                            .palette()
                            .textBody())
                        .shadow(false);
                } else if (child instanceof Widget<?>widget && widget.getBackground() == TerminalUiStyle.CARD) {
                    widget.background(
                        skin.skin()
                            .surfaces()
                            .card());
                }
            if (child instanceof AbstractScrollWidget<?, ?>scroll) {
                var area = scroll.getScrollArea();
                if (area.getScrollX() != null) area.getScrollX()
                    .texture(
                        skin.skin()
                            .surfaces()
                            .scrollbarThumb());
                if (area.getScrollY() != null) area.getScrollY()
                    .texture(
                        skin.skin()
                            .surfaces()
                            .scrollbarThumb());
            }
            return true;
        });
    }
}
