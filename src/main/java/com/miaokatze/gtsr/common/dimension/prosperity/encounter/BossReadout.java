// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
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
            if (echo.hiveVoiceMask() > 0) return State.BROOD;
            if (echo.isObserverBattle()) {
                int flags = echo.getDataWatcher()
                    .getWatchableObjectInt(16);
                if ((flags & ObserverCombat.WHITE) != 0) return State.WHITE;
                if ((flags & ObserverCombat.REVERSED) != 0) return State.REVERSE;
            }
            if (echo.isConvulsing()) return State.CONVULSION;
            if (echo.resistsConvulsion()) return State.RESISTANCE;
            if (echo.hasReinforcedBones()) return State.ARMOR;
            if (echo.isExposed()) return State.FRACTURED;
            if (echo.hasReactorScar()) return State.SCAR;
        }
        return State.NORMAL;
    }

    /** Never substitute a reused entity id or an adjacent arena for the owner's snapshot. */
    public static Entity tracked(SceneBossSignal signal, Entity entity) {
        if (entity == null || signal == null || entity.getEntityId() != signal.entity) return null;
        if (entity instanceof EntitySilentKing king) {
            return signal.kind == SceneBossSignal.KING && "dc-10".equals(signal.code)
                && signal.site.equals(king.getEncounterId()) ? king : null;
        }
        if (entity instanceof EntityOldEcho echo) {
            return signal.kind > SceneBossSignal.KING && signal.site.equals(echo.getEncounterId())
                && signal.code.equals(echo.getKind().code) ? echo : null;
        }
        return null;
    }

    /** A tracked body owns the current cast. Site packets are sampled less often and may trail it. */
    public static int primary(Entity subject) {
        if (subject instanceof EntitySilentKing king && king.getLockTicks() == 0) return king.getSkillId();
        if (subject instanceof EntityOldEcho echo && echo.getPhaseLockTicks() == 0) return echo.getSkillId();
        return 0;
    }

    public static int secondary(Entity subject) {
        // The crown occupies the main slot. Keep the second field empty on the existing wire format.
        return 0;
    }

    static void capture(SceneBossSignal signal, Entity subject) {
        if (signal.state != 2 || tracked(signal, subject) == null) return;
        signal.condition = state(subject);
        signal.skill = primary(subject);
        signal.secondary = secondary(subject);
    }
}
