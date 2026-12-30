// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** The book and the persistent entity slots have different ordering. Zero denotes idle or an omitted page. */
public final class TechniqueSlots {

    /** Longest independent timer is the hive chorus cooldown. Holds use the much shorter per-skill clocks. */
    public static final int MAX_TICKS = 120 * 20;

    private static final int[] KING_BOOK = { 0, 1, 2, 8, 4, 5, 7, 6, 3, 9, 11, 0, 12 };

    private TechniqueSlots() {}

    public static int book(int kind, int slot) {
        if (slot <= 0 || slot > capacity(kind)) return 0;
        if (kind == SceneBossSignal.KING) return KING_BOOK[slot];
        if (kind == SceneBossSignal.FOUNDRY && (slot == 2 || slot == 3)) return 5 - slot;
        return slot;
    }

    public static int slot(int kind, int book) {
        if (kind != SceneBossSignal.KING) return book(kind, book);
        if (book > 0) {
            for (int i = 1; i < KING_BOOK.length; i++) if (KING_BOOK[i] == book) return i;
        }
        return 0;
    }

    public static int capacity(int kind) {
        return switch (kind) {
            case SceneBossSignal.FOUNDRY, SceneBossSignal.CAUSAL_OBSERVER -> 11;
            case SceneBossSignal.HIVE -> 14;
            case SceneBossSignal.KING -> 12;
            case SceneBossSignal.COURT -> 15;
            default -> 0;
        };
    }

    public static boolean playable(int kind, int id) {
        if (id <= 0 || id > capacity(kind)) return false;
        return switch (kind) {
            case SceneBossSignal.FOUNDRY -> FoundryClock.end(id) > 0;
            case SceneBossSignal.HIVE -> HiveClock.end(id) > 0;
            case SceneBossSignal.KING -> RoyalTechniques.length(id) > 0;
            case SceneBossSignal.CAUSAL_OBSERVER -> ObserverClock.end(id) > 0;
            case SceneBossSignal.COURT -> CourtClock.end(id) > 0;
            default -> false;
        };
    }

    public static boolean matches(Entity source, int id) {
        if (id == 0) return true;
        if (source instanceof EntitySilentKing) return playable(SceneBossSignal.KING, id);
        return source instanceof EntityOldEcho echo && playable(kind(echo.getKind()), id);
    }

    public static int kind(EchoKind echo) {
        return switch (echo) {
            case DC02 -> SceneBossSignal.FOUNDRY;
            case DC08 -> SceneBossSignal.HIVE;
            case DO02 -> SceneBossSignal.CAUSAL_OBSERVER;
            case DO01 -> SceneBossSignal.COURT;
            default -> 0;
        };
    }

    // Palette three is shared by the hive and the observer. The recipient checks the actual tracked body.
    static boolean fits(int palette, int id, int duration) {
        if (duration < 0 || duration > MAX_TICKS || palette < 0 || palette > 4) return false;
        if (id == 0) return true;
        int kind = switch (palette) {
            case 0 -> SceneBossSignal.FOUNDRY;
            case 2 -> SceneBossSignal.KING;
            case 3 -> SceneBossSignal.HIVE;
            case 4 -> SceneBossSignal.COURT;
            default -> 0;
        };
        return book(kind, id) != 0;
    }
}
