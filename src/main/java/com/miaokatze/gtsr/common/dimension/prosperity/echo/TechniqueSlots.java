// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** Reserved book numbers can round-trip without being aliases for older, playable slots. */
public final class TechniqueSlots {

    /** Longest independent timer is the hive chorus cooldown. Holds use the much shorter per-skill clocks. */
    public static final int MAX_TICKS = 120 * 20;

    private TechniqueSlots() {}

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
            case SceneBossSignal.KING -> id <= EntitySilentKing.SKILL_VERDICT;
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

    static int kind(EchoKind echo) {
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
        return id > 0 && id <= capacity(kind);
    }
}
