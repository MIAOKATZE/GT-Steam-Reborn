// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

/** Stable content identity, separate from display order and server-owned event permissions. */
public final class JournalEntry {

    public final JournalTab tab;
    public final String id, key;
    private final String title;
    public final int paragraphs, recordMask;

    public JournalEntry(JournalTab tab, String id, String key, int paragraphs, int recordMask) {
        this.tab = tab;
        this.id = id;
        this.key = key;
        this.paragraphs = paragraphs;
        int site = tab == JournalTab.STRUCTURES ? LoreSources.kind(id) : -1;
        this.recordMask = site >= 7 && site < 27 ? 1 << (site + 4) : recordMask;
        this.title = resolveTitle();
    }

    private String resolveTitle() {
        if (isSmallRuin()) {
            String current = LoreSources.surveyTitle(id);
            if (current != null) return "lore.entry.structures." + current + ".title";
        }
        if (tab == JournalTab.STRUCTURES) for (LoreSources.Cache cache : LoreSources.Cache.ALL)
            if (cache.legacy.equals(id)) return "lore.entry.structures." + cache.site + ".title";
        return key + ".title";
    }

    public String titleKey() {
        return title;
    }

    public String paragraphKey(int index) {
        return key + ".p" + index;
    }

    public boolean recordConfirmed(int progress) {
        return recordMask != 0 && (progress & recordMask) == recordMask;
    }

    public boolean isGiantTree() {
        return tab == JournalTab.CHAPTERS && id.equals("hanging_great_tree");
    }

    public boolean isSmallRuin() {
        return tab == JournalTab.STRUCTURES && (recordMask & ~0x7FF) != 0;
    }
}
