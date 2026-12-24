// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

/** Presentation tabs; no tab or entry selection grants server progression. */
public enum JournalTab {

    BIOMES("biomes"),
    ITEMS("items"),
    STRUCTURES("structures"),
    CHAPTERS("chapters"),
    WEAKNESSES("weaknesses");

    public final String id;

    JournalTab(String id) {
        this.id = id;
    }

    public String titleKey() {
        return "lore.tab." + id;
    }
}
