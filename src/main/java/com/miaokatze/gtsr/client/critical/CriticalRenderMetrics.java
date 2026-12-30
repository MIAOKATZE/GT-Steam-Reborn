// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.critical;

/** Client-thread cumulative counters; the runtime probe samples differences, never inferred FPS. */
public final class CriticalRenderMetrics {

    public static long frameStarts, renderCalls, meshCompiles, displayListDraws, particlesDrawn;
    public static long particleBudgetSkips, particleLodSkips, lastSunParticles, lastSunRingParticles;
    public static long lastSunRingCount, lastSunParticlesPerRing, lastSunLod;
    public static long lastSolarParticles, lastSolarLod;

    private CriticalRenderMetrics() {}
}
