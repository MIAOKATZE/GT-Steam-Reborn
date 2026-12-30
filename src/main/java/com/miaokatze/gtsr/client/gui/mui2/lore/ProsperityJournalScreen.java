// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalChapter;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalEntry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalTab;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreNetwork;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.skin.V8Skins;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read-only local journal. Only server snapshots supply story permissions. */
@SideOnly(Side.CLIENT)
public final class ProsperityJournalScreen extends ModularScreen {

    public static final String PANEL = "prosperity_journal";
    private final Model model;
    private final WorldClient world;

    public ProsperityJournalScreen(Model model) {
        super("gtsr", model.buildPanel());
        this.model = model;
        world = Minecraft.getMinecraft().theWorld;
        pausesGame(false);
    }

    public static void open(LoreNetwork.Snapshot snapshot) {
        Model model = new Model(
            snapshot.kingUnlocked,
            snapshot.progress,
            snapshot.sceneEntries,
            snapshot.sceneBattles,
            snapshot.observerDefeated,
            snapshot.fictionFinished);
        ClientGUI.open(new ProsperityJournalScreen(model));
    }

    public void receive(LoreNetwork.Snapshot snapshot) {
        model.permissions(
            snapshot.kingUnlocked,
            snapshot.progress,
            snapshot.sceneEntries,
            snapshot.sceneBattles,
            snapshot.observerDefeated,
            snapshot.fictionFinished);
    }

    public Model model() {
        return model;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (Minecraft.getMinecraft().theWorld != world || Minecraft.getMinecraft().thePlayer == null) {
            close();
            return;
        }
        model.layout.restoreScroll();
    }

    @Override
    public void onResize(int width, int height) {
        model.layout.resize(width, height);
        super.onResize(width, height);
    }

    @Override
    public boolean onKeyPressed(char key, int code) {
        return model.layout.keyPressed(key, code) || super.onKeyPressed(key, code);
    }

    public static final class Model implements JournalLayout.Session {

        private boolean kingUnlocked, observerDefeated, fictionFinished, appendix;
        private int progress, sceneEntries, sceneBattles;
        private JournalTab tab = JournalTab.CHAPTERS;
        private final int[] selections = new int[JournalTab.values().length];
        private JournalLayout layout;

        public Model(boolean kingUnlocked, int progress, int sceneEntries, int sceneBattles) {
            this(kingUnlocked, progress, sceneEntries, sceneBattles, false, false);
        }

        public Model(boolean kingUnlocked, int progress, int sceneEntries, int sceneBattles, boolean observerDefeated,
            boolean fictionFinished) {
            permissions(kingUnlocked, progress, sceneEntries, sceneBattles, observerDefeated, fictionFinished);
        }

        public JournalTab tab() {
            return tab;
        }

        public boolean appendix() {
            return appendix;
        }

        public JournalEntry currentEntry() {
            return JournalCatalog.entries(tab)
                .get(selections[tab.ordinal()]);
        }

        public void permissions(boolean king, int newProgress, int entries, int battles) {
            permissions(king, newProgress, entries, battles, false, false);
        }

        public void permissions(boolean king, int newProgress, int entries, int battles, boolean observer,
            boolean finished) {
            if (kingUnlocked == king && progress == newProgress
                && sceneEntries == entries
                && sceneBattles == battles
                && observerDefeated == observer
                && fictionFinished == finished) return;
            observerDefeated = observer;
            fictionFinished = finished;
            kingUnlocked = king;
            progress = newProgress;
            sceneEntries = entries;
            sceneBattles = battles;
            if (layout != null) layout.refreshArticle(true);
        }

        public void selectTab(JournalTab selected) {
            tab = selected;
            appendix = false;
            if (layout != null) layout.selectionChanged(true);
        }

        @Override
        public void selectEntry(String id) {
            List<JournalEntry> entries = JournalCatalog.entries(tab);
            for (int i = 0; i < entries.size(); i++) {
                if (!entries.get(i).id.equals(id)) continue;
                selections[tab.ordinal()] = i;
                appendix = false;
                if (layout != null) layout.selectionChanged(false);
                return;
            }
        }

        /** Ordered original paragraph keys, exposed for content parity probes without font/GL measurement. */
        public List<String> paragraphKeys() {
            List<String> keys = new ArrayList<>();
            JournalEntry entry = currentEntry();
            boolean scene = true, battle = true;
            if (entry.isGiantTree()) scene = (sceneEntries & (1 << 30)) != 0 || kingUnlocked;
            else if (entry.tab == JournalTab.STRUCTURES)
                for (int i = 0; i < RuinSite.NAMES.length; i++) if (entry.id.equals(RuinSite.NAMES[i])) {
                    scene = (sceneEntries & (1 << i)) != 0 || entry.recordConfirmed(progress);
                    battle = entry.isSmallRuin() ? entry.recordConfirmed(progress) : (sceneBattles & (1 << i)) != 0;
                }
            if (!observerDefeated && !fictionFinished
                && (entry.tab == JournalTab.CHAPTERS && entry.id.equals("sentence")
                    || entry.tab == JournalTab.ITEMS && entry.id.equals("causal_fragment")))
                keys.add("lore.locked.letter");
            else if (!fictionFinished && (entry.tab == JournalTab.CHAPTERS && entry.id.equals("homecoming")
                || entry.tab == JournalTab.ITEMS && entry.id.equals("heterogeneous_core")))
                keys.add("lore.locked.arrival");
            else if (!scene) keys.add("gtsr.scene.story_locked");
            else if (appendix && entry.isGiantTree()) {
                if (kingUnlocked) for (int i = 0; i < JournalChapter.KING_EPILOGUE.paragraphs; i++)
                    keys.add(JournalChapter.KING_EPILOGUE.paragraphKey(i));
                else keys.add("lore.locked.body");
            } else {
                for (int i = 0; i < entry.paragraphs; i++) keys.add(
                    entry.tab == JournalTab.STRUCTURES && i > 0 && !battle ? "lore.ruin.ending.pending"
                        : entry.paragraphKey(i));
                if (entry.recordMask != 0) {
                    keys.add(entry.recordConfirmed(progress) ? "lore.record.confirmed" : "lore.record.pending");
                    if (entry.recordConfirmed(progress)) keys.add(entry.key + ".record");
                }
            }
            return keys;
        }

        public void toggleAppendix() {
            if (!currentEntry().isGiantTree()) return;
            appendix = !appendix;
            if (layout != null) layout.refreshArticle(false);
        }

        private String titleKey() {
            return appendix && currentEntry().isGiantTree()
                ? kingUnlocked ? JournalChapter.KING_EPILOGUE.titleKey() : "lore.locked.title"
                : currentEntry().titleKey();
        }

        public ModularPanel buildPanel() {
            UiSkin.Context skin = new UiSkin.Context(V8Skins.of(BuiltinSkins.INDUSTRIAL));
            Minecraft mc = Minecraft.getMinecraft();
            ScaledResolution viewport = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
            var font = mc.fontRenderer;
            var palette = skin.skin()
                .palette();
            layout = new JournalLayout(
                skin,
                this,
                font::listFormattedStringToWidth,
                font.FONT_HEIGHT + 3,
                palette.textBody(),
                palette.textTitle(),
                palette.textShadowOnSurface(),
                viewport.getScaledWidth(),
                viewport.getScaledHeight());
            ModularPanel panel = layout.panel();
            skin.attachPanel(panel);
            panel.background(
                skin.skin()
                    .surfaces()
                    .panelBackground());
            return panel;
        }

        @Override
        public List<String> tabs() {
            return Arrays.stream(JournalTab.values())
                .map(value -> value.id)
                .collect(Collectors.toList());
        }

        @Override
        public String tabTitle(String id) {
            return tr("lore.tab." + id);
        }

        @Override
        public String selectedTab() {
            return tab.id;
        }

        @Override
        public List<String> entries() {
            return JournalCatalog.entries(tab)
                .stream()
                .map(entry -> entry.id)
                .collect(Collectors.toList());
        }

        @Override
        public String entryTitle(String id) {
            return JournalCatalog.entries(tab)
                .stream()
                .filter(entry -> entry.id.equals(id))
                .findFirst()
                .map(entry -> tr(entry.titleKey()))
                .orElse("");
        }

        @Override
        public String selectedEntry() {
            return currentEntry().id;
        }

        @Override
        public void selectTab(String id) {
            for (JournalTab option : JournalTab.values()) {
                if (option.id.equals(id)) {
                    selectTab(option);
                    return;
                }
            }
        }

        @Override
        public String bookTitle() {
            return tr("lore.book.title");
        }

        @Override
        public String articleTitle() {
            return tr(titleKey());
        }

        @Override
        public List<String> paragraphs() {
            return paragraphKeys().stream()
                .map(Model::tr)
                .collect(Collectors.toList());
        }

        @Override
        public boolean hasAppendix() {
            return currentEntry().isGiantTree();
        }

        @Override
        public String appendixTitle() {
            return tr(appendix ? "lore.appendix.return" : kingUnlocked ? "lore.appendix" : "lore.appendix.locked");
        }

        @Override
        public String closeTitle() {
            return tr("gui.done");
        }

        @Override
        public String readingModeTitle(boolean reading) {
            return tr(reading ? "lore.book.contents" : "lore.book.expand");
        }

        private static String tr(String key) {
            return StatCollector.translateToLocal(key);
        }
    }
}
