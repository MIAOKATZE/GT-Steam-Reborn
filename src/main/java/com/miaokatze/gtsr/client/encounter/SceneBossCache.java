// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.UUID;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** The ordered server stream owns scene departures; client ticks must not expire a stalled server's scene. */
public final class SceneBossCache {

    private Object world;
    private SceneBossSignal signal;
    private int kingVictoryTicks;

    public void receive(Object current, int dimension, UUID player, SceneBossSignal s) {
        if (current == null || !s.valid || !s.sane() || dimension != s.dimension || !s.player.equals(player)) return;
        // A clear is a transition. The persistent site snapshot also reaches players returning to an empty treasury.
        if (s.kind != SceneBossSignal.KING || s.state != 3
            || current != world
            || signal == null
            || signal.kind != s.kind
            || !s.site.equals(signal.site)
            || !s.player.equals(signal.player)
            || signal.dimension != dimension) kingVictoryTicks = 0;
        else if (signal.state == 2) kingVictoryTicks = 60;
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
        if (kingVictoryTicks > 0) kingVictoryTicks--;
        if (current == null || current != world) clear();
        else if (signal != null && signal.state == 1) signal.renderRevivalTicks = Math
            .min(signal.revivalDuration(), Math.min(signal.revivalTicks + 10, signal.renderRevivalTicks + 1));
    }

    public SceneBossSignal get(Object current) {
        return current != null && current == world ? signal : null;
    }

    public boolean showKingVictory() {
        return kingVictoryTicks > 0;
    }

    public void clear() {
        world = null;
        signal = null;
        kingVictoryTicks = 0;
    }
}
