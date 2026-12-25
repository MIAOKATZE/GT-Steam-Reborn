// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.State;

/** Derive the same priority of telegraphs for an in-range body and a distant raid member. */
public final class BossReadout {

    private BossReadout() {}

    public static State state(Entity subject) {
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (king.getLockTicks() > 0) return State.SHIFT;
            if (king.getGuardCount() > 0) return State.SHIELD;
            if (king.isSingularityExposed()) return State.SINGULARITY;
            if (king.isExposed()) return State.FRACTURED;
            if (king.isPullImmune()) return State.ANCHORED;
        } else if (subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            if (echo.getPhaseLockTicks() > 0) return State.SHIFT;
            if (echo.isTrackingStrike()) return State.TRACKING;
            if (echo.isProvoked()) return State.PROVOKED;
            if (echo.isConvulsing()) return State.CONVULSION;
            if (echo.resistsConvulsion()) return State.RESISTANCE;
            if (echo.hasReinforcedBones()) return State.ARMOR;
            if (echo.isExposed()) return State.FRACTURED;
            if (echo.hasReactorScar()) return State.SCAR;
        }
        return State.NORMAL;
    }

    static void capture(SceneBossSignal signal, Entity subject) {
        if (subject == null || signal.state != 2) return;
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (signal.kind != SceneBossSignal.KING || !"dc-10".equals(signal.code)
                || !signal.site.equals(king.getEncounterId())) return;
            signal.condition = state(king);
            if (signal.condition == State.SHIFT) return;
            signal.skill = king.getSkillId();
            if (king.getMeteorTicks() >= 0) signal.secondary = EntitySilentKing.SKILL_CROWN;
        } else if (subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            if (signal.kind <= SceneBossSignal.KING || !signal.site.equals(echo.getEncounterId())
                || !signal.code.equals(echo.getKind().code)) return;
            signal.condition = state(echo);
            if (signal.condition != State.SHIFT) signal.skill = echo.getSkillId();
        }
    }
}
