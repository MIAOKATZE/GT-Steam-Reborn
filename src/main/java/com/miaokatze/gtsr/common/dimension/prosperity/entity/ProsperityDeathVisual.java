// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.entity;

/** Shared renderer contract; does not change entity inheritance or spawning categories. */
public interface ProsperityDeathVisual {

    int getDeathAnimationTicks();

    int getDeathAnimationDuration();

    int getDeathAnimationHoldTicks();

    boolean isGoldenDeath();

    float getDeathAlpha(float partial);
}
