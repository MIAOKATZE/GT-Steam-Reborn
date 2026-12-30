// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.UUID;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** The ordered server stream owns scene departures; client ticks must not expire a stalled server's scene. */
public final class SceneBossCache {

    private Object world;
    private SceneBossSignal signal;
    private int victoryTicks;

    public void receive(Object current, int dimension, UUID player, SceneBossSignal s) {
        if (current == null || !s.valid || !s.sane() || dimension != s.dimension || !s.player.equals(player)) return;
        // A clear is a transition. The persistent site snapshot also reaches players returning to an empty treasury.
        if (s.state != 3 || current != world
            || signal == null
            || signal.kind != s.kind
            || !s.site.equals(signal.site)
            || !s.player.equals(signal.player)
            || signal.dimension != dimension) victoryTicks = 0;
        else if (signal.state == 2) victoryTicks = 60;
        if (s.state == 1) {
            s.renderRevivalTicks = s.revivalTicks;
            if (current == world && signal != null
                && signal.state == 1
                && s.kind == signal.kind
                && s.entity == signal.entity
                && s.site.equals(signal.site)) {
                s.renderRevivalTicks = Math.max(s.renderRevivalTicks, signal.renderRevivalTicks);
                s.minimumVisibleHealth = signal.minimumVisibleHealth;
            }
        }
        world = current;
        signal = s.kind == 0 ? null : s;
    }

    public void tick(Object current, int dimension, UUID player) {
        if (signal != null && (signal.dimension != dimension || !signal.player.equals(player))) clear();
        tick(current);
    }

    public void tick(Object current) {
        if (victoryTicks > 0) victoryTicks--;
        if (current == null || current != world) clear();
        else if (signal != null && signal.state == 1) signal.renderRevivalTicks = Math
            .min(signal.revivalDuration(), Math.min(signal.revivalTicks + 10, signal.renderRevivalTicks + 1));
    }

    public SceneBossSignal get(Object current) {
        return current != null && current == world ? signal : null;
    }

    public boolean showVictory() {
        return victoryTicks > 0;
    }

    public void clear() {
        world = null;
        signal = null;
        victoryTicks = 0;
    }
}
