// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.gui.mui2.lore.ProsperityJournalScreen.Model;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalChapter;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalEntry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalTab;

class ProsperityJournalTest {

    @Test
    void tacticsAreReadableBeforeBattleAndNeverGrantTheRoyalPostscript() {
        Model reader = new Model(false, 0, 0, 0);
        reader.selectTab(JournalTab.WEAKNESSES);
        for (String boss : new String[] { "foundry", "hive", "king", "antimeme", "court" }) {
            reader.selectEntry(boss);
            assertEquals(boss, reader.selectedEntry());
            JournalEntry entry = reader.currentEntry();
            List<String> keys = reader.paragraphKeys();
            assertEquals(entry.paragraphs, keys.size());
            for (int i = 0; i < entry.paragraphs; i++) assertEquals(entry.paragraphKey(i), keys.get(i));
        }
        reader.selectTab(JournalTab.CHAPTERS);
        reader.selectEntry(JournalChapter.HANGING_GREAT_TREE.id);
        assertEquals(Collections.singletonList("gtsr.scene.story_locked"), reader.paragraphKeys());
        reader.permissions(false, 0, 1 << 30, 0);
        reader.toggleAppendix();
        assertEquals(Collections.singletonList("lore.locked.body"), reader.paragraphKeys());
        reader.permissions(true, 0, 1 << 30, 0);
        assertEquals(
            JournalChapter.KING_EPILOGUE.paragraphs,
            reader.paragraphKeys()
                .size());
        reader.selectTab(JournalTab.WEAKNESSES);
        assertFalse(reader.appendix());
        assertEquals("court", reader.selectedEntry());
    }

    @Test
    void everyPageIsTranslatedAndTheOpenDirectoryAccountsForAllFifteenWitnesses() throws IOException {
        for (String locale : new String[] { "zh_CN", "en_US" }) {
            Properties text = new Properties();
            try (InputStreamReader file = new InputStreamReader(
                getClass().getResourceAsStream("/assets/gtsr/lang/" + locale + ".lang"),
                StandardCharsets.UTF_8)) {
                text.load(file);
            }
            Model reader = new Model(false, 0, 0, 0);
            reader.selectTab(JournalTab.STRUCTURES);
            StringBuilder guide = new StringBuilder();
            for (String id : reader.entries()) {
                reader.selectEntry(id);
                for (String key : reader.paragraphKeys()) guide.append(text.getProperty(key, ""));
            }
            for (String relic : FictionCinematic.REQUIRED) {
                String name = text.getProperty("item.prosperity." + relic + ".name");
                assertTrue(guide.indexOf(name) >= 0, locale + " " + relic);
            }
            reader.permissions(true, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
            for (JournalTab tab : JournalTab.values()) {
                reader.selectTab(tab);
                assertTrue(text.containsKey(tab.titleKey()));
                List<String> ids = reader.entries();
                assertEquals(ids.size(), new HashSet<>(ids).size());
                for (String id : ids) {
                    reader.selectEntry(id);
                    assertEquals(id, reader.selectedEntry());
                    assertTrue(
                        text.containsKey(
                            reader.currentEntry()
                                .titleKey()),
                        id);
                    for (String key : reader.paragraphKeys()) assertFalse(
                        text.getProperty(key, "")
                            .isEmpty(),
                        key);
                }
            }
        }
    }
}
