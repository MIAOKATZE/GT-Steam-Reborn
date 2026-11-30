// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.function.IntSupplier;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widgets.ListWidget;

/** Storage diagnostics use the same live, server-synchronized counts as the hub GUI. */
public final class HubStorageGuiHelper {

    public static final String MISSING_WARNING_NAME = "gtsr.hub.storage.missing";
    public static final String CONSEQUENCE_WARNING_NAME = "gtsr.hub.storage.consequence";

    private HubStorageGuiHelper() {}

    public static void appendWarningRows(ListWidget<IWidget, ?> list, IntSupplier tier, IntSupplier matching,
        IntSupplier total) {
        list.child(
            IKey.dynamic(
                () -> EnumChatFormatting.RED + StatCollector.translateToLocal(
                    missingUnitKey(tier.getAsInt()))
                    + EnumChatFormatting.RESET)
                .asWidget()
                .name(MISSING_WARNING_NAME)
                .setEnabledIf(
                    w -> isMissing(tier.getAsInt(), matching.getAsInt(), total.getAsInt()))
                .marginBottom(2)
                .fullWidth());
        list.child(
            IKey.dynamic(
                () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal(
                    total.getAsInt() == 0
                        ? "gtsr.gui.hub.storage_no_capacity"
                        : "gtsr.gui.hub.storage_cannot_form")
                    + EnumChatFormatting.RESET)
                .asWidget()
                .name(CONSEQUENCE_WARNING_NAME)
                .setEnabledIf(
                    w -> isMissing(tier.getAsInt(), matching.getAsInt(), total.getAsInt()))
                .marginBottom(2)
                .fullWidth());
    }

    private static boolean isMissing(int tier, int matching, int total) {
        if (tier > 0) return matching == 0;
        // Before a complete structure scan the tier is unknown; report only the observed absence.
        return total == 0;
    }

    private static String missingUnitKey(int tier) {
        return switch (tier) {
            case 3 -> "gtsr.gui.hub.storage_missing_overpressure";
            case 2 -> "gtsr.gui.hub.storage_missing_reinforced";
            case 1 -> "gtsr.gui.hub.storage_missing_normal";
            case 4, 5, 6 -> "gtsr.gui.hub.storage_missing_matching";
            default -> "gtsr.gui.hub.storage_missing";
        };
    }
}
