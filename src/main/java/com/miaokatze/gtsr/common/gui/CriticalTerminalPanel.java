// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.FluidDrawable;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.TerminalViewport;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.template.MiaoTemplates;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoNumberStepper;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.AnnunciatorLampBank;
import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class CriticalTerminalPanel extends ResponsiveTerminalPanel {

    static final int FG = 0xfff4f6f8, MUTED = 0xffb4c5d5, GOLD = 0xffffbf58, AQUA = 0xff73ded9;
    static final int RED = 0xffff8e7e, OK = 0xffa1dc95, PURPLE = 0xffd2abff;
    final CriticalTerminalAccess link;
    final CriticalLoomConsole loom;
    final CriticalPowerConsole power;
    final CriticalBlendConsole blend;
    private ParentWidget<?> body;
    private CriticalBusinessSnapshot seen;
    private CriticalMachineKind kind;
    UiSkin.Context skin;
    int w, h, meterHeight;
    boolean small;
    private boolean invalid;

    CriticalTerminalPanel(CriticalTerminalAccess link) {
        super(MTECriticalMachineTerminalGui.PANEL, 568, 300, BuiltinSkins.INDUSTRIAL);
        this.link = link;
        loom = new CriticalLoomConsole(this);
        power = new CriticalPowerConsole(this);
        blend = new CriticalBlendConsole(this);
        onUpdateListener(panel -> updateView());
    }

    private void updateView() {
        CriticalBusinessSnapshot next = sample();
        if (next != seen && next.hasSample()) {
            boolean change = seen == null || !seen.hasSample() || next.configuration().kind != kind;
            invalid |= change || (link.loom() ? loom.changed(seen, next) : power.changed(kind, seen, next));
            seen = next;
        }
        if (kind == CriticalMachineKind.BATTERY && !link.loom()) invalid |= blend.sync();
        if (invalid && skin != null) {
            redraw();
            scheduleResize();
        }
        if (kind == CriticalMachineKind.BATTERY && !link.loom()) blend.update();
    }

    void rebuild() {
        invalid = true;
    }

    CriticalBusinessSnapshot sample() {
        return link.sample();
    }

    @Override
    protected void layout(UiSkin.Context skin, int width, int height) {
        removeAll();
        invalid = false;
        this.skin = skin;
        background(
            (ctx, x, y, sw, sh, theme) -> MiaoTemplates
                .drawThemedPanelChrome((ModularGuiContext) ctx, skin.skin(), x, y, sw, sh, false, theme));
        w = Math.max(368, width);
        h = Math.max(228, height);
        small = w < 480 || h < 260;
        body = new ParentWidget<>().name("critical_content")
            .size(w, h);
        seen = sample();
        kind = seen.configuration().kind;
        meterHeight = small ? 41 : 59;
        if (!seen.hasSample()) {
            text(() -> tr("ui.state.loading"), 12, 12, w - 24, 16, MUTED, false);
        } else if (link.loom()) {
            loom.layout();
        } else if (kind == CriticalMachineKind.BATTERY) {
            blend.sync();
            blend.layout();
        } else {
            power.layout(kind);
        }
        if (w > width || h > height) child(TerminalViewport.wrapExact("critical_scroll", body, w, h));
        else child(body);
    }

    void add(IWidget child) {
        body.child(child);
    }

    String status() {
        CriticalBusinessSnapshot snapshot = sample();
        if (!link.permitted()) return tr("action.permission");
        if (snapshot.dismantleRequested()) return tr("ui.dismantle.await_delivery");
        if (snapshot.structureDamaged()) return tr("ui.repair.damaged");
        if (link.loom()) {
            String key = snapshot.engineeringReasonKey();
            return tr(key.isEmpty() ? snapshot.engineeringStatusKey() : key);
        }
        return snapshot.runtimeBlockerKey()
            .isEmpty() ? tr(snapshot.runtimeStatusKey()) : snapshot.runtimeBlockerDetail();
    }

    void foot(Supplier<String> message, BooleanSupplier warning) {
        add(
            new StatusFooterDock(skin, "feedback").message(message)
                .tone(() -> warning.getAsBoolean() ? DockTone.DIRTY : DockTone.READY)
                .pos(8, h - 27)
                .size(w - 16, 20));
    }

    void box(int x, int y, int width, int height) {
        add(
            new MiaoCard(skin).pos(x, y)
                .size(width, height));
    }

    void text(Supplier<String> value, int x, int y, int width, int height, int color, boolean right) {
        add(
            new ParentWidget<>().pos(x, y)
                .size(width, height)
                .background(fitted(value, () -> color, right)));
    }

    static IDrawable fitted(Supplier<String> value, IntSupplier color, boolean right) {
        return (ctx, x, y, w, h, theme) -> UiBehaviors.drawFittedSingleLine(
            value.get(),
            x,
            y,
            w,
            h,
            color.getAsInt(),
            false,
            right ? Alignment.CenterRight : Alignment.CenterLeft);
    }

    static IDrawable fluid(FluidStack stack) {
        return stack == null ? IDrawable.EMPTY : new FluidDrawable(stack);
    }

    MiaoButton button(String name, Supplier<String> caption, int x, int y, int width, int height, boolean primary,
        Runnable action) {
        MiaoButton button = new MiaoButton(skin).name(name)
            .pos(x, y)
            .size(width, height)
            .variant(primary ? MiaoButton.Variant.PRIMARY : MiaoButton.Variant.DEFAULT)
            .label(caption)
            .action(action);
        add(button);
        return button;
    }

    void action(String key, Supplier<String> caption, int x, int y, int width, boolean primary,
        BooleanSupplier allowed) {
        button("critical_action_" + key, caption, x, y, width, 18, primary, () -> link.press(key))
            .availableIf(() -> link.permitted() && allowed.getAsBoolean());
    }

    void confirm(String key, String title, String message, int x, int y, int width, BooleanSupplier allowed) {
        IPanelHandler confirm = IPanelHandler.simple(
            this,
            (owner, player) -> MiaoTemplates
                .createConfirmDialog(skin, title, message, title, true, () -> link.press(key)),
            true);
        button("critical_action_" + key, () -> title, x, y, width, 18, false, confirm::openPanel)
            .availableIf(() -> link.permitted() && allowed.getAsBoolean());
    }

    void header(String title, String[] names, Supplier<LampState[]> states) {
        int lampWidth = small ? 148 : 211;
        int right = w - 8 - lampWidth;
        box(8, 7, right - 12, 23);
        text(() -> title, 14, 8, right - 24, 21, FG, false);
        AnnunciatorLampBank lamps = new AnnunciatorLampBank(skin, "condition").columns(3)
            .pos(right, 7)
            .size(lampWidth, 23);
        for (int i = 0; i < 3; i++) {
            int index = i;
            lamps.addLamp("l" + i, () -> names[index], () -> states.get()[index]);
        }
        add(lamps);
    }

    HeroReadoutCard metric(int i, String title, Supplier<String> value, Supplier<String> caption, DoubleSupplier ratio,
        int color) {
        int width = (w - 24) / 3, x = 8 + i * (width + 4);
        return meter("meter" + i, x, 34, i == 2 ? w - 8 - x : width, meterHeight, title, value, caption, ratio, color);
    }

    HeroReadoutCard meter(String id, int x, int y, int width, int height, String title, Supplier<String> value,
        Supplier<String> caption, DoubleSupplier ratio, int color) {
        HeroReadoutCard meter = new HeroReadoutCard(skin, id).pos(x, y)
            .size(width, height)
            .title(() -> title)
            .currentText(value)
            .nextText(caption)
            .ratio(ratio)
            .barColor(() -> color);
        add(meter);
        return meter;
    }

    /** Core owns editing, min/max and reset. Forward only wheel events the nested controls did not handle. */
    ButtonWidget<?> number(String name, int max, int reset, IntSupplier read, IntConsumer write) {
        MiaoTextField[] backing = new MiaoTextField[1];
        MiaoNumberStepper stepper = new MiaoNumberStepper(skin, 1, max, 1, reset, read::getAsInt, v -> {
            write.accept((int) Math.round(v));
            backing[0].getStringValue()
                .setStringValue(Integer.toString(read.getAsInt()));
        }).controlNames(name);
        for (IWidget child : stepper.getChildren()) if (child instanceof MiaoTextField field) backing[0] = field;
        ButtonWidget<?> wheel = new ButtonWidget<>();
        wheel.disableThemeBackground(true)
            .disableHoverThemeBackground(true);
        wheel.child(
            stepper.name(name + "_stepper")
                .sizeRel(1f));
        wheel.onMouseScrolled((direction, amount) -> {
            String target = name + (direction.modifier > 0 ? "_plus" : "_minus");
            for (IWidget child : stepper.getChildren())
                if (child instanceof MiaoButton b && target.equals(b.getName())) return b.triggerIfAvailable();
            return false;
        });
        return wheel.name(name);
    }

    static String tr(String key, Object... values) {
        String full = "gtsr.critical." + key;
        return values.length == 0 ? StatCollector.translateToLocal(full)
            : StatCollector.translateToLocalFormatted(full, values);
    }

    static String label(String key, Object... values) {
        return tr("deck." + key, values);
    }

    static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", 100 * value);
    }

    static String compact(String value) {
        if (value == null || value.isEmpty()) return "—";
        try {
            BigDecimal n = new BigDecimal(value);
            String[] suffix = { "", "k", "M", "G", "T", "P", "E" };
            int index = 0;
            while (n.abs()
                .compareTo(BigDecimal.valueOf(1000)) >= 0 && index < suffix.length - 1) {
                n = n.movePointLeft(3);
                index++;
            }
            return n.setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString() + suffix[index];
        } catch (NumberFormatException malformed) {
            return "—";
        }
    }
}
