// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.crossmod.bq;

import com.miaokatze.gtsr.main.GTSteamReborn;

/**
 * BetterQuesting 可选集成探测类（任务注入）。
 * <p>
 * BQ 缺席时也必须能加载。实际 BQ 类型只在注入器中使用。
 */
public final class BqCompat {

    static final long MANAGED_QUEST_HIGH = 0x4754535200000000L;

    /** BQ 是否已加载（preInit 探测结果） */
    private static boolean bqLoaded = false;

    private BqCompat() {}

    /**
     * preInit 探测 BQ 是否存在。
     * <p>
     * 通过反射检查 BQ API 标志类 {@code betterquesting.api.questing.IQuest}：
     * 类存在即视为 BQ 已加载；缺席时静默降级（标志保持 false）。
     */
    public static void detect() {
        try {
            Class.forName("betterquesting.api.questing.IQuest");
            bqLoaded = true;
            GTSteamReborn.LOG.debug("[BQ] 检测到 BetterQuesting，任务注入集成启用");
        } catch (ClassNotFoundException e) {
            bqLoaded = false;
            GTSteamReborn.LOG.debug("[BQ] 未检测到 BetterQuesting，任务注入集成静默停用");
        }
    }

    /**
     * @return BQ 是否已加载（preInit 探测结果）
     */
    public static boolean isBqLoaded() {
        return bqLoaded;
    }
}
