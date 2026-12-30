// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.critical;

/** Client-thread cumulative counters; the runtime probe samples differences, never inferred FPS. */
public final class CriticalRenderMetrics {

    public static long frameStarts, renderCalls, meshCompiles, displayListDraws, particlesDrawn;
    public static long particleBudgetSkips, particleLodSkips, lastSunParticles, lastSunRingParticles;
    public static long lastSunRingCount, lastSunParticlesPerRing, lastSunLod;
    public static long lastSolarParticles, lastSolarLod;

    private CriticalRenderMetrics() {}
}
