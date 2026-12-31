// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.nei;

import static com.miaokatze.gtsr.api.recipe.CriticalNEILayout.*;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;

import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps;
import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.DisplayInfo;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import gregtech.nei.GTNEIDefaultHandler;

/** Per-line processing pattern imports replace the whole-page overlay on loom pages. */
public final class CriticalLoomButton extends GuiRecipeButton {

    public final int row;
    public final boolean total;
    private final GuiContainer terminal;
    private final DisplayInfo info;

    static void addButtons(UpdateRecipeButtonsEvent.Pre event) {
        var ref = event.handlerRef;
        if (!(ref.handler instanceof GTNEIDefaultHandler handler)
            || handler.getRecipeMap() != CriticalRecipeMaps.construction
            || !(handler.arecipes.get(ref.recipeIndex) instanceof GTNEIDefaultHandler.CachedDefaultRecipe recipe))
            return;
        DisplayInfo info = CriticalRecipeMaps.displayInfo(recipe.mRecipe);
        if (info == null || !info.construction()) return;
        event.setCanceled(true);
        for (int row = 0; row < 3; row++) {
            event.buttonList.add(new CriticalLoomButton(event, info, row, false));
            if (info.constructionGroup() != 0 || row != 2)
                event.buttonList.add(new CriticalLoomButton(event, info, row, true));
        }
    }

    private CriticalLoomButton(UpdateRecipeButtonsEvent.Pre event, DisplayInfo info, int row, boolean total) {
        super(event.handlerRef, BUILD_BUTTON_X, buildY(row, total) + 3, row * 2 + (total ? 1 : 0), "+");
        this.row = row;
        this.total = total;
        this.info = info;
        terminal = ((GuiRecipe<?>) event.gui).getFirstScreen();
        if (curing()) {
            displayString = "?";
            yPosition = buildY(row, false) - 13;
        } else enabled = CriticalPatternTransfer.supports(terminal);
        // RecipeWidget shifts the GT card and slots, but draws buttons from the unshifted widget origin.
        yPosition += event.handlerInfo.getYShift();
    }

    private boolean curing() {
        return row == 2 && info.constructionGroup() == 0;
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        return !curing() && super.mousePressed(mc, mouseX, mouseY)
            && CriticalPatternTransfer
                .transfer(terminal, info.constructionItemRow(row, total), info.constructionFluidRow(row, total));
    }

    @Override
    public List<String> handleTooltip(List<String> tip) {
        if (curing()) {
            for (String key : new String[] { "title", "optional", "interval", "reduction", "scope" })
                tip.add(CriticalRecipeMaps.text("showcase.curing." + key));
        } else {
            tip.add(CriticalRecipeMaps.text("simple.build." + (enabled ? "import" : "terminal")));
            if (row == 0 && total && info.constructionGroup() == 0)
                tip.add(CriticalRecipeMaps.text("simple.build.example"));
        }
        return tip;
    }

    @Override
    public Map<String, String> handleHotkeys(int mouseX, int mouseY, Map<String, String> hotkeys) {
        return hotkeys;
    }

    @Override
    public void lastKeyTyped(char keyChar, int keyID) {}

    @Override
    public void drawItemOverlay() {}
}
