// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.tools;

import java.util.List;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoSegmentedControl;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoSwitch;

final class WandLayout {

    public interface Session {

        String family();

        boolean air();

        List<String> families();

        List<String> keys();

        List<String> choices(String key);

        int selected(String key);

        String choice(String key);

        void select(String family);

        void choose(String key, int index);

        void done();
    }

    private static final String DEBUG = "gtsr.wand.debug.";

    private WandLayout() {}

    static int attach(ParentWidget<?> panel, UiSkin.Context skin, Session session, int width) {
        int body = width - 20;
        boolean wide = width >= 380;
        String family = session.family();
        panel.removeAll();
        String mode = family.isEmpty() ? "title" : "menu." + (session.air() ? "air_title" : "target_title");
        panel.child(
            text("title", IKey.dynamic(() -> "§l" + tr(mode))).pos(10, 8)
                .size(body - 75, 17));
        String close = !family.isEmpty() && session.air() ? DEBUG + "menu.back" : "gtsr.wand.ui.done";
        panel.child(
            button(
                skin,
                "done",
                () -> IKey.lang(close)
                    .getFormatted(),
                session::done).pos(width - 75, 7)
                    .size(65, 18));
        if (family.isEmpty()) {
            int field = wide ? (body - 8) / 2 : body;
            List<String> families = session.families();
            for (int i = 0; i < families.size(); i++) {
                String pick = families.get(i);
                int x = 10 + (wide ? i * (field + 8) : 0);
                int y = 30 + (wide ? 0 : i * 36);
                panel.child(
                    button(skin, "family." + pick, () -> tr("menu." + pick), () -> session.select(pick))
                        .variant(MiaoButton.Variant.PRIMARY)
                        .pos(x, y)
                        .size(field, 19)
                        .addTooltipLine(IKey.lang(DEBUG + "family." + pick)));
                panel.child(
                    text("detail." + pick, IKey.lang(DEBUG + "menu." + pick + "_detail")).pos(x, y + 20)
                        .size(field, 14)
                        .scale(.91f));
            }
            return wide ? 73 : 107;
        }
        panel.child(
            text("family-title", IKey.lang(DEBUG + "family." + family)).pos(10, 27)
                .size(body, 14));
        boolean construction = "construction".equals(family);
        List<String> keys = session.keys();
        int end = 46;
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            int field = construction && wide ? (body - 10) / 2 : body;
            int x = 10 + (construction && wide ? (i % 2) * (field + 10) : 0);
            int y = construction ? 45 + (wide ? i / 2 : i) * (wide ? 36 : 21) : 44 + i * 39;
            List<String> choices = session.choices(key);
            if (construction) {
                int labelWidth = wide ? field - 44 : field / 2;
                panel.child(
                    text("option." + key, IKey.lang(DEBUG + "option." + key)).pos(x, y)
                        .size(labelWidth, 15));
                if (choices.size() == 2) {
                    panel.child(
                        text("value." + key, IKey.dynamic(() -> session.choice(key)))
                            .pos(wide ? x : x + labelWidth, wide ? y + 15 : y)
                            .size(wide ? field - 34 : field - labelWidth - 42, 15)
                            .textAlign(wide ? Alignment.CenterLeft : Alignment.CenterRight)
                            .addTooltipLine(IKey.dynamic(() -> session.choice(key)))
                            .tooltipAutoUpdate(true));
                    panel.child(
                        new MiaoSwitch(
                            skin,
                            () -> session.selected(key) == 1,
                            value -> session.choose(key, value ? 1 : 0)).name("wand7.choice." + key)
                                .pos(x + field - 32, y + (wide ? 6 : 1))
                                .size(30, 13));
                } else {
                    panel.child(
                        button(
                            skin,
                            "choice." + key,
                            () -> session.choice(key),
                            () -> session.choose(key, (session.selected(key) + 1) % choices.size()))
                                .pos(x + field - 61, y)
                                .size(61, 15));
                }
                end = y + (wide ? 32 : 17);
            } else {
                panel.child(
                    text("option." + key, IKey.lang(DEBUG + "option." + key)).pos(x, y)
                        .size(field, 13));
                MiaoSegmentedControl options = new MiaoSegmentedControl(
                    skin,
                    () -> session.selected(key),
                    index -> session.choose(key, index));
                options.name("wand7.choice." + key)
                    .pos(x, y + 13)
                    .size(field, 19);
                for (int index = 0; index < choices.size(); index++) {
                    String label = choices.get(index);
                    options.option("wand7.choice." + key + "." + index, label, null);
                }
                options.addTooltipLine(IKey.dynamic(() -> session.choice(key)))
                    .tooltipAutoUpdate(true);
                panel.child(options);
                end = y + 32;
            }
        }
        String note;
        if (construction) note = session.air() ? "air_construction" : "target_construction";
        else note = session.air() ? "air" : "target_singularity";
        panel.child(
            text("hint", IKey.lang(DEBUG + "menu." + note)).pos(10, end + 4)
                .size(body, construction ? 21 : 18)
                .scale(construction ? 1f : .92f)
                .textAlign(Alignment.TopLeft));
        if (construction) {
            panel.child(
                text("scope-loom", IKey.lang(DEBUG + "menu.scope_loom")).pos(10, end + 25)
                    .size(body, 12));
            panel.child(
                text("scope-center", IKey.lang(DEBUG + "menu.scope_center")).pos(10, end + 39)
                    .size(body, 21)
                    .textAlign(Alignment.TopLeft));
        }
        return end + (construction ? 63 : 25);
    }

    private static String tr(String suffix) {
        return IKey.lang(DEBUG + suffix)
            .getFormatted();
    }

    private static MiaoButton button(UiSkin.Context skin, String id, Supplier<String> title, Runnable action) {
        return new MiaoButton(skin).name("wand7." + id)
            .label(title)
            .action(action);
    }

    private static TextWidget<?> text(String id, IKey key) {
        return key.asWidget()
            .name("wand7." + id)
            .textAlign(Alignment.CenterLeft);
    }
}
