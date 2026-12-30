// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStoryNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltarStory;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Authenticated reading presentation; closing never sends an activation. */
@SideOnly(Side.CLIENT)
public final class SpacetimeAltarStoryScreen extends ModularScreen {

    public static final String PANEL = "spacetime_altar_story";
    private final Model model;
    private final WorldClient world;
    private final TileEntity board;

    public SpacetimeAltarStoryScreen(Model model, WorldClient world) {
        super("gtsr", model.buildPanel());
        this.model = model;
        this.world = world;
        this.board = world.getTileEntity(model.reading.x, model.reading.y, model.reading.z);
        pausesGame(false);
    }

    /** Caller must retain the original main-thread world/player/board/instance/range checks. */
    public static void open(SpacetimeAltarStoryNetwork.Reading reading, WorldClient world) {
        ClientGUI.open(new SpacetimeAltarStoryScreen(new Model(reading), world));
    }

    public Model model() {
        return model;
    }

    @Override
    public void onResize(int width, int height) {
        model.layout(getMainPanel(), width, height);
        super.onResize(width, height);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world || mc.thePlayer == null
            || mc.thePlayer.dimension != model.reading.dimension
            || world.getTileEntity(model.reading.x, model.reading.y, model.reading.z) != board
            || !(board instanceof TileSpacetimeAltarStory)
            || !model.reading.instance.equals(((TileSpacetimeAltarStory) board).instanceId())
            || mc.thePlayer.getDistanceSq(model.reading.x + .5, model.reading.y + .5, model.reading.z + .5) > 64)
            close();
    }

    public static final class Model {

        private final SpacetimeAltarStoryNetwork.Reading reading;
        private boolean submitted;
        private final UiSkin.Context skin = new UiSkin.Context(V8Skins.of(BuiltinSkins.INDUSTRIAL));
        private int viewportWidth, viewportHeight;

        public Model(SpacetimeAltarStoryNetwork.Reading reading) {
            this.reading = reading;
        }

        public boolean submitted() {
            return submitted;
        }

        public void activate() {
            if (submitted) return;
            submitted = true;
            SpacetimeAltarStoryNetwork.activate(reading.nonce);
        }

        public ModularPanel buildPanel() {
            ModularPanel panel = new ModularPanel(PANEL);
            skin.attachPanel(panel);
            panel.background(
                skin.skin()
                    .surfaces()
                    .panelBackground());
            layout(panel, 640, 360);
            return panel;
        }

        private void layout(ModularPanel panel, int width, int height) {
            if (viewportWidth == width && viewportHeight == height) return;
            viewportWidth = width;
            viewportHeight = height;
            String[] paragraphs = new String[5];
            for (int i = 0; i < paragraphs.length; i++) {
                paragraphs[i] = StatCollector.translateToLocal("gtsr.altar.story." + (i + 1));
            }
            var font = Minecraft.getMinecraft().fontRenderer;
            AltarStoryLayout.layout(
                panel,
                skin,
                StatCollector.translateToLocal("lore.entry.structures.spacetime_altar.title"),
                paragraphs,
                StatCollector.translateToLocal("gtsr.altar.activate"),
                StatCollector.translateToLocal("gui.done"),
                () -> !submitted,
                this::activate,
                font::listFormattedStringToWidth,
                font.FONT_HEIGHT + 1,
                skin.skin()
                    .palette()
                    .textBody(),
                width,
                height);
        }
    }
}
