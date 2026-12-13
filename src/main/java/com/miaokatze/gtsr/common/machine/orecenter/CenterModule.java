// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

/** Stable package and assembly identities (17 modules, ordinals 0..16, metas 0..50). */
public enum CenterModule {

    CRUSHER("crusher", 0, 1, 2000, 0, 10, 50, 3, 10),
    WASHER("washer", 0, 1, 500, 0, 10, 50, 3, 10),
    SIFTER("sifter", 0, 1, 1000, 0, 10, 50, 3, 10),
    CENTRIFUGE("centrifuge", 0, 1, 3000, 0),
    SMELTING("smelting", 0, 1, 2000, 0),
    THERMAL_CENTRIFUGE("thermalCentrifuge", 1, 1, 1000, 16),
    SEPARATOR("separator", 1, 1, 300, 12),
    ELECTROLYZER("electrolyzer", 1, 1, 1000, 24),
    EXTRACTOR("extractor", 1, 1, 600, 12),
    REACTOR("reactor", 2, 1, 2400, 32, 75, 75, 9, 72),
    FURNACE("furnace", 2, 1, 4000, 64, 75, 75, 9, 72),
    DRYER("dryer", 3, 1, 4000, 64),
    SPEED("speed", 0, 0, 0, 0),
    PARALLEL("parallel", 0, 0, 0, 0),
    YIELD("yield", 0, 0, 0, 0),
    SECONDARY("secondary", 0, 0, 0, 0),
    LOGISTICS("logistics", 0, 2, 0, 0);

    public static final int MODULE_COUNT = values().length;
    public static final int GRADES = 3;

    public final String key;
    public final int tier;
    public final int kind;
    /** Remaining percentages of native recipe duration and total processing energy. */
    public final int recipeTimePercent, recipeEnergyPercent;
    private final int speedII, speedIII;
    final int steamRate;
    final int standbyEU;

    CenterModule(String key, int tier, int kind, int steamRate, int standbyEU) {
        this(key, tier, kind, steamRate, standbyEU, 50, 10, 6, 48);
    }

    CenterModule(String key, int tier, int kind, int steamRate, int standbyEU, int recipeTimePercent,
        int recipeEnergyPercent, int speedII, int speedIII) {
        this.key = key;
        this.tier = tier;
        this.kind = kind;
        this.steamRate = steamRate;
        this.standbyEU = standbyEU;
        this.recipeTimePercent = recipeTimePercent;
        this.recipeEnergyPercent = recipeEnergyPercent;
        this.speedII = speedII;
        this.speedIII = speedIII;
    }

    public int steamRate() {
        return steamRate;
    }

    public int standbyEU() {
        return standbyEU;
    }

    public boolean isProcessingModule() {
        return kind == 1;
    }

    public int gradeSpeed(int grade) {
        return switch (grade) {
            case 1 -> 1;
            case 2 -> speedII;
            case 3 -> speedIII;
            default -> throw new IllegalArgumentException("Invalid processing package grade: " + grade);
        };
    }

    /** Linear total physical bay count across grades I..III. */
    public int bayCount(int[] gradeCounts) {
        if (gradeCounts == null) return 0;
        int total = 0;
        int len = Math.min(GRADES, gradeCounts.length);
        for (int g = 0; g < len; g++) {
            int count = gradeCounts[g];
            if (count < 0) throw new IllegalArgumentException("Negative bay count: " + count);
            total += count;
        }
        return total;
    }

    /** Linear sum of processing speed multipliers across duplicate physical bays of grades I..III. */
    public int baySpeedSum(int[] gradeCounts) {
        if (gradeCounts == null) return 0;
        int sum = 0;
        int len = Math.min(GRADES, gradeCounts.length);
        for (int g = 0; g < len; g++) {
            int count = gradeCounts[g];
            if (count < 0) throw new IllegalArgumentException("Negative bay count: " + count);
            if (count > 0) sum += count * gradeSpeed(g + 1);
        }
        return sum;
    }

    /** Linear sum of standby EU/t across duplicate physical bays. */
    public long bayStandbyEuSum(int[] gradeCounts) {
        return (long) standbyEU * bayCount(gradeCounts);
    }

    /** Linear sum of standby EU/t for an explicit bay count. */
    public long bayStandbyEuSum(int bayCount) {
        if (bayCount < 0) throw new IllegalArgumentException("Negative bay count: " + bayCount);
        return (long) standbyEU * bayCount;
    }

    /** Linear sum of hold steam (L/s or per-cycle rate) across duplicate physical bays. */
    public long baySteamHoldSum(int[] gradeCounts) {
        return (long) steamRate * bayCount(gradeCounts);
    }

    /** Linear sum of hold steam for an explicit bay count. */
    public long baySteamHoldSum(int bayCount) {
        if (bayCount < 0) throw new IllegalArgumentException("Negative bay count: " + bayCount);
        return (long) steamRate * bayCount;
    }

    public double timeMultiplier(int grade) {
        return recipeTimePercent / (100.0 * gradeSpeed(grade));
    }

    /** Effective recipe duration multiplier using linearly summed bay speeds. */
    public double effectiveTimeMultiplier(int[] gradeCounts) {
        int speedSum = baySpeedSum(gradeCounts);
        if (speedSum <= 0) return Double.POSITIVE_INFINITY;
        return recipeTimePercent / (100.0 * speedSum);
    }

    public double energyMultiplier() {
        return recipeEnergyPercent / 100.0;
    }

    public boolean acceptsGrade(int grade, int centerTier) {
        int capabilityTier = centerTier == 4 || centerTier == 5 ? 1 : centerTier;
        return capabilityTier >= tier && grade >= 1 && grade <= (capabilityTier >= 3 ? 3 : capabilityTier >= 2 ? 2 : 1);
    }
}
