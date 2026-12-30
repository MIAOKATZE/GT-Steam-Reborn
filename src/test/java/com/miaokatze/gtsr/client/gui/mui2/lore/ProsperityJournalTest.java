// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.client.gui.mui2.lore.ProsperityJournalScreen.Model;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalChapter;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.JournalTab;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class ProsperityJournalTest {

    @Test
    void eachWrappedLineClosesItsOwnUnderlineBeforeTheNextDrawPass() {
        String clue = "西炉承压台";
        for (String prefix : Arrays.asList("", "交班时，", "§n北厅§r交班时，")) {
            assertEquals(prefix, JournalLayout.closeUnderline(prefix));
            for (int cut = 1; cut < clue.length(); cut++) {
                String first = prefix + "§n" + clue.substring(0, cut);
                String next = "§n" + clue.substring(cut) + "§r验压。";
                assertEquals(first + "§r", JournalLayout.closeUnderline(first));
                assertEquals(next, JournalLayout.closeUnderline(next));
            }
        }
    }

    @Test
    void onlyTheOriginalFourTabsRemainAndTheRoyalPostscriptStillRequiresTheKing() {
        Model reader = new Model(false, 0, 0, 0);
        assertEquals(Arrays.asList("biomes", "items", "structures", "chapters"), reader.tabs());
        reader.selectTab("weaknesses");
        assertEquals(JournalTab.CHAPTERS, reader.tab());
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
        reader.selectTab(JournalTab.STRUCTURES);
        assertFalse(reader.appendix());
        reader.selectEntry("fallen_foundry");
        assertEquals(Collections.singletonList("gtsr.scene.story_locked"), reader.paragraphKeys());
        reader.permissions(false, 0, 1, 0);
        assertTrue(
            reader.paragraphKeys()
                .contains("lore.entry.structures.fallen_foundry.p0"));
        assertFalse(
            reader.paragraphKeys()
                .contains("lore.entry.structures.fallen_foundry.p1"));
        reader.permissions(false, 0, 1, 1);
        assertTrue(
            reader.paragraphKeys()
                .contains("lore.entry.structures.fallen_foundry.p1"));
        assertFalse(
            reader.paragraphKeys()
                .contains("lore.entry.structures.fallen_foundry.record"));
    }

    @Test
    void nuclearRetaliationOpensTheCourtHistoryBeforeTheArrivalRegister() {
        Model reader = new Model(true, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        for (boolean finished : new boolean[] { false, true, false }) {
            for (boolean defeated : new boolean[] { false, true, false }) {
                reader.permissions(true, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, defeated, finished);
                reader.selectEntry("sentence");
                assertEquals(
                    defeated || finished,
                    reader.paragraphKeys()
                        .contains("lore.chapter.sentence.p1"));
                if (!defeated && !finished)
                    assertEquals(Collections.singletonList("lore.locked.letter"), reader.paragraphKeys());
                reader.selectEntry("homecoming");
                assertEquals(
                    finished,
                    reader.paragraphKeys()
                        .contains("lore.chapter.homecoming.p1"));
                if (!finished) assertEquals(Collections.singletonList("lore.locked.arrival"), reader.paragraphKeys());
            }
        }
    }

    @Test
    void surveyingTheNewSiteUsesTheOldSlotAndKeepsTheConclusionPersonal() {
        Model reader = new Model(false, 0, 1 << 14, 1 << 14);
        reader.selectTab(JournalTab.STRUCTURES);
        reader.selectEntry("rift_observatory");
        assertEquals(
            "lore.entry.structures.lens_inspection_box.title",
            reader.currentEntry()
                .titleKey());
        assertTrue(
            reader.paragraphKeys()
                .contains("lore.entry.structures.rift_observatory.p0"));
        assertFalse(
            reader.paragraphKeys()
                .contains("lore.entry.structures.rift_observatory.p1"));
        reader.permissions(false, 1 << 18, 0, 0);
        assertTrue(
            reader.paragraphKeys()
                .contains("lore.entry.structures.rift_observatory.p1"));
        assertTrue(
            reader.paragraphKeys()
                .contains("lore.entry.structures.rift_observatory.record"));
    }

    @Test
    void endingRelicsFollowTheirOwnChaptersAndRevokeStalePermissions() {
        Model reader = new Model(false, 0, 0, 0);
        reader.selectTab(JournalTab.ITEMS);
        for (String witness : FictionCinematic.REQUIRED) assertTrue(
            reader.entries()
                .contains(witness),
            witness);
        for (boolean finished : new boolean[] { false, true, false }) {
            for (boolean defeated : new boolean[] { false, true, false }) {
                reader.permissions(true, 0, 0, 0, defeated, finished);
                reader.selectEntry("causal_fragment");
                assertEquals(
                    defeated || finished,
                    reader.paragraphKeys()
                        .contains("lore.entry.items.causal_fragment.p1"));
                if (!defeated && !finished)
                    assertEquals(Collections.singletonList("lore.locked.letter"), reader.paragraphKeys());
                reader.selectEntry("heterogeneous_core");
                assertEquals(
                    finished,
                    reader.paragraphKeys()
                        .contains("lore.entry.items.heterogeneous_core.p1"));
                if (!finished) assertEquals(Collections.singletonList("lore.locked.arrival"), reader.paragraphKeys());
            }
        }
    }

    @Test
    void journalSnapshotRejectsTruncationTrailingBytesAndMalformedPermissions() {
        LoreNetwork.Snapshot source = new LoreNetwork.Snapshot();
        source.player = new UUID(1, 2);
        source.observerDefeated = true;
        source.sceneEntries = 1 << 30;
        ByteBuf bytes = Unpooled.buffer();
        try {
            source.toBytes(bytes);
            int size = bytes.readableBytes();
            LoreNetwork.Snapshot target = new LoreNetwork.Snapshot();
            target.fromBytes(bytes.duplicate());
            assertTrue(target.valid);
            assertTrue(target.observerDefeated);
            assertFalse(target.fictionFinished);
            assertEquals(source.sceneEntries, target.sceneEntries);
            for (int i = 0; i < size; i++) {
                target.fromBytes(bytes.slice(0, i));
                assertFalse(target.valid);
            }
            for (int i = size - 2; i < size; i++) {
                int value = bytes.getUnsignedByte(i);
                bytes.setByte(i, 2);
                target.fromBytes(bytes.duplicate());
                assertFalse(target.valid);
                bytes.setByte(i, value);
            }
            target.fromBytes(bytes.writeByte(0));
            assertFalse(target.valid);
        } finally {
            bytes.release();
        }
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
            if (locale.equals("zh_CN")) checkWitnessLabels(text);
            int records = 0;
            for (String key : text.stringPropertyNames()) {
                if (!key.startsWith("gtsr.record.")) continue;
                if (key.endsWith(".title")) assertTrue(text.containsKey(key.substring(0, key.length() - 6)), key);
                else {
                    assertFalse(
                        text.getProperty(key + ".title", "")
                            .trim()
                            .isEmpty(),
                        key);
                    records++;
                }
            }
            assertEquals(97, records, locale);
            String memo = text.getProperty("gtsr.record.expansion-calibration-record.title");
            assertTrue(
                text.getProperty("lore.relic.future_city_return_witness")
                    .contains(memo),
                locale);
            assertFalse(text.containsKey("lore.tab.weaknesses"));
            for (String key : text.stringPropertyNames()) {
                assertFalse(key.startsWith("lore.weakness."), key);
                if (!key.startsWith("lore.chapter.") && !key.startsWith("lore.entry.")) continue;
                String value = text.getProperty(key);
                assertFalse(value.matches("(?i).*(?:[0-9]|第十五笔|右击|right-click).*"), key);
                assertFalse(value.matches("(?i).*(?:[我你您「」“”]|\\b(?:I|me|my|we|our|you|your)\\b).*"), key);
                assertFalse(
                    value.replaceAll("§n[^§]+§r", "")
                        .contains("§"),
                    key);
            }
            for (String id : Arrays.asList("prologue", "steam", "swamp", "seals", "sky_court", "causal_observer")) {
                reader.selectEntry(id);
                assertTrue(
                    reader.paragraphKeys()
                        .stream()
                        .anyMatch(
                            key -> text.getProperty(key)
                                .contains("§n")),
                    id);
            }
            reader.selectTab(JournalTab.STRUCTURES);
            StringBuilder guide = new StringBuilder();
            for (String id : reader.entries()) {
                reader.selectEntry(id);
                for (String key : reader.paragraphKeys()) guide.append(text.getProperty(key, ""));
            }
            for (String relic : FictionCinematic.REQUIRED) {
                String name = text.getProperty("item.prosperity." + relic + ".name");
                assertTrue(guide.indexOf("§n" + name + "§r") >= 0, locale + " " + relic);
                assertEquals(name, text.getProperty("lore.entry.items." + relic + ".title"), locale + " " + relic);
            }
            reader.permissions(true, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, true, true);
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

    private static void checkWitnessLabels(Properties text) {
        JsonObject hall = RemasterCatalog.get("fiction_expansion_project", 0).metadata;
        for (int i = 0; i < FictionCinematic.REQUIRED.length; i++) {
            String relic = FictionCinematic.REQUIRED[i];
            String name = text.getProperty("item.prosperity." + relic + ".name");
            for (String table : new String[] { "nodes", "witnessSlots", "futureLabelMarkers" }) {
                JsonObject row = hall.getAsJsonArray(table)
                    .get(i)
                    .getAsJsonObject();
                assertEquals(
                    relic,
                    row.get(table.equals("futureLabelMarkers") ? "id" : "relicId")
                        .getAsString(),
                    table);
                assertEquals(
                    name,
                    row.get("label")
                        .getAsString(),
                    relic + " in " + table);
                if (table.equals("nodes")) assertTrue(
                    row.get("text")
                        .getAsString()
                        .startsWith(name + "\n"),
                    relic);
            }
        }
    }
}
