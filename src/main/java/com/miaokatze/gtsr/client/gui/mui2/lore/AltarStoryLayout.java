// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

/** The original story's heading, five paragraphs, activation and close. */
final class AltarStoryLayout {

    private AltarStoryLayout() {}

    static void layout(ModularPanel panel, UiSkin.Context skin, String title, String[] paragraphs, String activate,
        String close, BooleanSupplier canActivate, Runnable requestActivation,
        BiFunction<String, Integer, List<String>> wrap, int lineHeight, int bodyColor, int width, int height) {
        int w = Math.max(1, Math.min(398, width - 16));
        int textWidth = Math.max(1, w - 42);
        List<List<String>> lines = new ArrayList<>(paragraphs.length);
        int bodyHeight = 8;
        for (int i = 0; i < paragraphs.length; i++) {
            List<String> paragraph = wrap.apply(paragraphs[i], Math.max(1, textWidth - 2));
            lines.add(paragraph);
            bodyHeight += paragraph.size() * lineHeight + (i + 1 == paragraphs.length ? 0 : 7);
        }
        int h = Math.max(1, Math.min(bodyHeight + 61, height - 16));
        panel.removeAll();
        panel.size(w, h);
        panel.child(
            IKey.str("§l" + title)
                .asWidget()
                .name("altar.title")
                .alignment(Alignment.CenterLeft)
                .pos(12, 7)
                .size(w - 24, 15));

        MiaoScrollList story = new MiaoScrollList(skin);
        story.name("altar.paragraphs")
            .pos(10, 25)
            .size(w - 20, Math.max(1, h - 60));
        ParentWidget<?> body = new ParentWidget<>().pos(0, 0)
            .size(textWidth + 10, bodyHeight);
        int offset = 4;
        for (int i = 0; i < lines.size(); i++) {
            List<String> paragraph = lines.get(i);
            for (int j = 0; j < paragraph.size(); j++) {
                body.child(
                    new StoryLine(paragraph.get(j), bodyColor).name("altar.paragraph." + (i + 1) + ".line." + (j + 1))
                        .pos(5, offset)
                        .size(textWidth, lineHeight));
                offset += lineHeight;
            }
            offset += 7;
        }
        story.addRow(body);
        panel.child(story);
        int closeWidth = Math.min(78, (w - 28) / 3);
        panel.child(
            new MiaoButton(skin).label(close)
                .action(panel::closeIfOpen)
                .name("altar.close")
                .pos(10, h - 28)
                .size(closeWidth, 19));
        panel.child(
            new MiaoButton(skin).variant(MiaoButton.Variant.PRIMARY)
                .label(activate)
                .availableIf(canActivate)
                .action(requestActivation)
                .name("altar.activate")
                .pos(16 + closeWidth, h - 28)
                .size(w - 26 - closeWidth, 19));
    }

    private static final class StoryLine extends TextWidget<StoryLine> {

        private final int color;

        StoryLine(String text, int color) {
            super(IKey.str(text));
            this.color = color;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            UiBehaviors.drawFittedSingleLine(
                getKey().get(),
                0,
                0,
                getArea().width,
                getArea().height,
                color,
                false,
                Alignment.TopLeft,
                false);
        }
    }
}
