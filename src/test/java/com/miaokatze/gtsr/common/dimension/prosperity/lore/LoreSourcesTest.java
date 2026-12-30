// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite;

class LoreSourcesTest {

    @Test
    void sharedOfferingsCannotReplaceAnyPersonalArchiveWitness() {
        Set<String> evidence = new HashSet<>(Arrays.asList(FictionCinematic.REQUIRED));
        for (String id : evidence) {
            assertFalse(LoreSources.archiveRelic(id), id);
            assertTrue(ProsperityAchievements.earnable("relic." + id), id);
        }
        String[] archive = { "brass_chronicle", "patina_seal", "sigh_glass", "mire_memory", "royal_sap",
            "broken_edict" };
        evidence.addAll(Arrays.asList(archive));
        for (String last : archive) {
            assertTrue(LoreSources.archiveRelic(last), last);
            evidence.remove(last);
            assertFalse(LoreSources.completeArchive(evidence), last);
            evidence.add(last);
            assertTrue(LoreSources.completeArchive(evidence), last);
        }
    }

    @Test
    void aliasesShareVisitAndCompletionSlotsButOnlyARealReadingAwardsThePersonalArchive() {
        Set<String> sites = new HashSet<>();
        Set<String> relics = new HashSet<>();
        Set<String> artifacts = new HashSet<>();
        for (int kind = 2; kind < 27; kind++) {
            String old = RuinSite.NAMES[kind];
            String site = LoreSources.surveyTitle(old);
            assertTrue(sites.add(site));
            assertEquals(kind, LoreSources.kind(site));
            assertEquals(kind, LoreSources.kind(old));
            assertEquals(-1, LoreSources.survey(site, old + "-memory"));
            assertEquals(-1, LoreSources.survey(site, site + "-chest-0"));
            assertEquals(-1, LoreSources.survey(old, old + "-memory"));
            assertEquals(kind < 7 ? -1 : kind, LoreSources.survey(site, site + "-memory"));
            if (kind < 7) continue;
            JournalEntry entry = new JournalEntry(JournalTab.STRUCTURES, old, "lore.entry.structures." + old, 2, 0);
            assertEquals("lore.entry.structures." + site + ".title", entry.titleKey());
            assertTrue(entry.recordConfirmed(1 << (kind + 4)));
            assertFalse(entry.recordConfirmed(~(1 << (kind + 4))));
            String relic = LoreSources.chestRelic(kind);
            if (!relic.isEmpty()) assertTrue(artifacts.add(relic));
            if (LoreSources.archiveRelic(relic)) assertTrue(relics.add(relic));
        }
        assertEquals(10, artifacts.size());
        assertEquals(5, relics.size());
        assertFalse(LoreSources.completeArchive(relics));
        relics.add("patina_seal");
        assertTrue(LoreSources.completeArchive(relics));
        assertEquals(-1, LoreSources.survey("ruin_street_corner", "ruin_street_corner-memory"));
        assertEquals(-1, LoreSources.kind("missing"));
    }

    @Test
    void streetCacheNeedsItsMatchingRecordAndNeverOccupiesASmallRuinSlot() {
        Set<Integer> bits = new HashSet<>();
        for (LoreSources.Cache cache : LoreSources.Cache.values()) {
            assertTrue(bits.add(cache.bit));
            assertFalse(LoreSources.archiveRelic(cache.relic));
            assertEquals(-1, LoreSources.kind(cache.site));
            for (LoreSources.Cache other : LoreSources.Cache.values())
                assertEquals(cache == other ? cache : null, LoreSources.Cache.reading(cache.site, other.node));
            JournalEntry entry = new JournalEntry(JournalTab.STRUCTURES, cache.legacy, "", 2, 1 << cache.bit);
            assertEquals("lore.entry.structures." + cache.site + ".title", entry.titleKey());
            assertTrue(entry.recordConfirmed(1 << cache.bit));
        }
        assertEquals(new HashSet<>(Arrays.asList(8, 9, 10)), bits);
    }

    @Test
    void eachReleasedExplorationStatAcceptsItsExistingEntryId() {
        Set<String> sites = new HashSet<>();
        for (ProsperityAchievements.Definition entry : ProsperityAchievements.CATALOG.values()) {
            if (!"explore".equals(entry.kind)) continue;
            assertEquals("explore." + entry.source, entry.id);
            assertTrue(sites.add(entry.source), entry.id);
            assertTrue(ProsperityAchievements.earnable(entry.id), entry.id);
        }
        assertEquals(33, sites.size());
    }
}
