// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.critical;

import net.minecraft.nbt.NBTTagCompound;

/** Persistent time checkpoint. Costs use cumulative rounding, so save/reload cannot charge twice. */
public final class CriticalConstructionProgress {

    /** Legacy jobs divide one stage among up to 200 payment rounds. */
    public static final int STAGE_DURATION = 400;
    public static final int STEP_DURATION = 5 * 20;
    private int elapsed;

    public int elapsed() {
        return elapsed;
    }

    public int next(int speed) {
        int step = speed == 3 ? STAGE_DURATION : speed == 2 ? 10 : speed == 1 ? 2 : 1;
        return Math.min(STAGE_DURATION, elapsed + step);
    }

    public static int cumulative(int count, int ticks) {
        return (int) (((long) count * ticks + STAGE_DURATION - 1) / STAGE_DURATION);
    }

    public void advance(int ticks) {
        advance(ticks, STAGE_DURATION);
    }

    void advance(int ticks, int duration) {
        elapsed = Math.max(0, Math.min(duration, ticks));
    }

    public void reset() {
        elapsed = 0;
    }

    public void write(NBTTagCompound n) {
        n.setInteger("constructionElapsed", elapsed);
    }

    public void read(NBTTagCompound n) {
        advance(n.getInteger("constructionElapsed"));
    }
}
