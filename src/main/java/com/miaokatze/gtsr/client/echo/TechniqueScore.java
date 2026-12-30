// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.CAUSAL_OBSERVER;
import static com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.COURT;
import static com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.FOUNDRY;
import static com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.HIVE;
import static com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.KING;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

/**
 * Finite, positional cues. Delays are measured from the indicated server edge, never from an assumed hit.
 * The offline audition reads this same table. A warning can play on its own without ever sounding an impact.
 */
enum TechniqueScore {

    F1(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.attack", .88, .98), cue(0, 0, 30, At.BODY, "colossus.lock", .76, .93),
        cue(0, 0, 34, At.MARK, "king.plunge", .42, 1.21), cue(1, 0, 0, At.MARK, "colossus.slam", .84, .96),
        cue(1, 0, 0, At.MARK, "colossus.bedrock", .84, 1.07), cue(1, 0, 5, At.MARK, "colossus.jet", .37, 1.08),
        cue(1, 1, 0, At.MARK, "colossus.shear", .68, .84)),
    F2(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.vice", .76, .91), cue(0, 0, 22, At.LEFT, "colossus.press", .53, 1.17),
        cue(0, 0, 27, At.RIGHT, "colossus.press", .61, .94), cue(1, 0, 0, At.BODY, "colossus.lock", .76, .84),
        cue(1, 0, 0, At.BODY, "colossus.buckle", .61, 1.17)),
    F3(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.charge", .92, .93),
        cue(0, 0, 21, At.BODY, "colossus.buckle", .46, 1.05), cue(0, 0, 32, At.BODY, "colossus.lock", .86, 1.07),
        cue(1, 0, 0, At.BODY, "colossus.jet", .68, .87), cue(1, 0, 0, At.BODY, "colossus.stomp", .77, .97),
        cue(1, 0, 10, At.BODY, "colossus.stomp", .87, 1.06), cue(1, 0, 20, At.BODY, "colossus.stomp", .82, .93),
        cue(1, 0, 30, At.BODY, "colossus.brake", .88, .98)),
    F4(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.vice", .63, 1.17), cue(0, 0, 14, At.LEFT, "colossus.rail", .51, 1.08),
        cue(0, 0, 19, At.RIGHT, "colossus.rail", .54, .95), cue(0, 0, 34, At.BODY, "colossus.lock", .73, .94),
        cue(1, 0, 0, At.LEFT, "colossus.press", .71, .94), cue(1, 0, 0, At.RIGHT, "colossus.stomp", .65, 1.01),
        cue(1, 0, 4, At.LEFT, "colossus.brake", .53, .97), cue(1, 0, 7, At.RIGHT, "colossus.brake", .51, 1.22),
        cue(1, 0, 21, At.MID, "colossus.strike", .8, .79), cue(1, 0, 21, At.MID, "colossus.bedrock", .68, 1.18),
        cue(1, 0, 24, At.BODY, "colossus.buckle", .43, 1.07)),
    F5(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.overload", .66, .96), cue(0, 0, 27, At.BODY, "colossus.jet", .61, .79),
        cue(0, 0, 38, At.BODY, "colossus.lock", .6, .94), cue(1, 0, 0, At.BODY, "colossus.pressure", .79, .87),
        cue(1, 0, 1, At.LEFT, "colossus.overload", .57, .81), cue(1, 0, 17, At.MID, "colossus.jet", .49, 1.03),
        cue(1, 0, 24, At.MID, "colossus.overload", .58, 1.04), cue(1, 0, 38, At.RIGHT, "colossus.jet", .61, .89),
        cue(1, 0, 51, At.RIGHT, "colossus.vent", .52, 1.21)),
    F6(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.press", .63, .74), cue(0, 0, 10, At.BODY, "colossus.rail", .57, 1.04),
        cue(0, 0, 23, At.BODY, "colossus.shear", .42, 1.13), cue(1, 0, 0, At.LEFT, "colossus.pressure", .73, 1.01),
        cue(1, 0, 1, At.RIGHT, "colossus.vent", .81, .91), cue(1, 0, 10, At.BODY, "colossus.pressure", .45, .77),
        cue(1, 0, 29, At.RIGHT, "colossus.jet", .4, .82), cue(1, 0, 45, At.BODY, "colossus.lock", .66, .92),
        cue(1, 0, 18, At.LEFT, "colossus.pressure", .76, .91), cue(1, 0, 36, At.RIGHT, "colossus.jet", .83, .72)),
    F7(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.pressure", .58, .82),
        cue(0, 0, 19, At.BODY, "colossus.buckle", .54, 1.16), cue(0, 0, 34, At.BODY, "colossus.lock", .72, .99),
        cue(1, 0, 0, At.MARK, "colossus.jet", .72, .79), cue(1, 0, 0, At.MARK, "colossus.overload", .71, .98),
        cue(1, 0, 17, At.MID, "colossus.overload", .54, .86), cue(1, 0, 34, At.END, "colossus.overload", .49, 1.08),
        cue(1, 0, 50, At.END, "colossus.jet", .49, 1.08), cue(1, 0, 67, At.END, "colossus.shear", .39, .85),
        cue(1, 0, 28, At.MID, "colossus.jet", .68, .96), cue(1, 0, 56, At.END, "colossus.jet", .73, .81)),
    F8(FOUNDRY, cue(0, 0, 0, At.LEFT, "colossus.shear", .74, .87), cue(0, 0, 12, At.BODY, "colossus.stomp", .67, .84),
        cue(0, 0, 21, At.LEFT, "colossus.rail", .72, .8), cue(0, 0, 37, At.LEFT, "colossus.lock", .77, .9),
        cue(1, 0, 0, At.LEFT, "king.plunge", .83, .85), cue(1, 0, 3, At.LEFT, "colossus.buckle", .59, 1.07),
        cue(1, 0, 14, At.MID, "colossus.rail", .72, 1.14), cue(1, 0, 23, At.BODY, "king.plunge", .66, .71),
        cue(1, 0, 33, At.RIGHT, "colossus.rail", .65, .94), cue(1, 0, 44, At.RIGHT, "colossus.shear", .72, .95),
        cue(1, 0, 56, At.BODY, "colossus.brake", .76, .88)),
    F9(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.rail", .58, .79), cue(0, 0, 17, At.BODY, "colossus.press", .56, .91),
        cue(0, 0, 27, At.END, "king.plunge", .62, .8), cue(0, 0, 36, At.END, "colossus.strike", .91, .94),
        cue(0, 0, 37, At.END, "entity.do-01.shale", .56, 1.18), cue(0, 0, 42, At.BODY, "colossus.rail", .61, .91),
        cue(0, 0, 51, At.BODY, "colossus.rail", .74, 1.23), cue(0, 0, 59, At.BODY, "colossus.buckle", .56, 1.15),
        cue(1, 0, 0, At.BODY, "colossus.stomp", .76, .86), cue(1, 0, 46, At.BODY, "colossus.brake", .6, .95),
        cue(1, 0, 16, At.LEFT, "colossus.shear", .81, .87), cue(1, 0, 30, At.MID, "king.plunge", .67, .96),
        cue(1, 0, 42, At.RIGHT, "colossus.rail", .54, 1.16)),
    F10(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.upheaval", .86, 1.04),
        cue(0, 0, 21, At.BODY, "colossus.stomp", .78, .92), cue(0, 0, 30, At.BODY, "colossus.overload", .67, 1.11),
        cue(0, 0, 49, At.BODY, "colossus.buckle", .54, 1.18), cue(0, 0, 54, At.MID, "king.plunge", .71, .85),
        cue(1, 0, 0, At.MID, "colossus.bedrock", .57, .78), cue(1, 0, 0, At.BODY, "colossus.slam", .56, .8),
        cue(1, 0, 3, At.MID, "colossus.pressure", .48, .75), cue(1, 0, 6, At.END, "entity.do-01.shale", .53, .81),
        cue(1, 0, 28, At.BODY, "colossus.vent", .47, .78), cue(1, 0, 46, At.BODY, "colossus.press", .52, .84),
        cue(1, 0, 22, At.MARK, "colossus.slam", .65, .79)),
    F11(FOUNDRY, cue(0, 0, 0, At.BODY, "colossus.upheaval", .91, .89),
        cue(0, 0, 28, At.BODY, "colossus.press", .69, .84), cue(0, 0, 36, At.BODY, "colossus.buckle", .83, .78),
        cue(0, 0, 56, At.BODY, "colossus.shear", .60, .94), cue(0, 0, 65, At.BODY, "colossus.stomp", .56, .86),
        cue(0, 0, 84, At.BODY, "colossus.lock", .96, .82), cue(0, 0, 97, At.MID, "king.plunge", .77, .74),
        cue(1, 0, 0, At.MID, "colossus.bedrock", .78, .82), cue(1, 0, 0, At.MARK, "colossus.shear", .55, .83),
        cue(1, 0, 1, At.END, "colossus.slam", .50, .90), cue(1, 0, 6, At.END, "entity.do-01.shale", .54, .87),
        cue(1, 1, 0, At.END, "colossus.bedrock", .73, .81)),

    H1(HIVE, cue(0, 0, 0, At.BODY, "hive.summon", .74, 1.11), cue(0, 0, 29, At.BODY, "hive.tension", .53, 1.19),
        cue(1, 0, 0, At.BODY, "hive.wings", .75, 1.1), cue(1, 0, 0, At.MARK, "hive.hatch", .62, 1.1),
        cue(1, 1, 0, At.MARK, "hive.hatch", .72, .97), cue(1, 1, 2, At.LEFT, "entity.dr-18.attack", .47, 1.19),
        cue(1, 2, 0, At.MARK, "hive.hatch", .7, .88), cue(1, 2, 2, At.RIGHT, "entity.dr-18.attack", .52, 1.08)),
    H2(HIVE, cue(0, 0, 0, At.BODY, "hive.tension", .67, .91), cue(0, 0, 16, At.BODY, "hive.release", .91, .87),
        cue(1, 0, 0, At.MARK, "hive.vesicle", .78, .85), cue(1, 0, 0, At.MARK, "hive.impact", .46, .87),
        cue(1, 1, 0, At.MARK, "hive.vesicle", .70, 1.05), cue(1, 2, 0, At.MARK, "hive.vesicle", .67, 1.22),
        cue(1, 3, 0, At.MARK, "hive.vesicle", .58, .97), cue(1, 4, 0, At.MARK, "hive.vesicle", .56, 1.14),
        cue(1, 5, 0, At.MARK, "hive.vesicle", .48, .85), cue(1, 6, 0, At.MARK, "hive.vesicle", .48, 1.21)),
    H3(HIVE, cue(0, 0, 0, At.BODY, "hive.snare", .64, 1.08), cue(0, 0, 27, At.BODY, "hive.tension", .77, 1.08),
        cue(1, 0, 0, At.BODY, "hive.shell", .78, .92), cue(1, 0, 0, At.BODY, "hive.backwash", .69, .79),
        cue(1, 0, 4, At.BODY, "hive.vesicle", .59, 1.17)),
    H4(HIVE, cue(0, 0, 0, At.BODY, "hive.launch", .68, 1.16), cue(0, 0, 19, At.BODY, "hive.release", .74, .78),
        cue(0, 1, 19, At.LEFT, "hive.release", .73, .92), cue(1, 0, 0, At.MARK, "hive.impact", .78, .85),
        cue(0, 2, 19, At.RIGHT, "hive.release", .78, 1.1), cue(1, 1, 0, At.MARK, "hive.impact", .79, .93),
        cue(1, 2, 0, At.MARK, "hive.impact", .78, 1.03), cue(1, 2, 0, At.MARK, "hive.shell", .62, .78),
        cue(0, 3, 19, At.LEFT, "hive.release", .69, .89), cue(1, 3, 0, At.MARK, "hive.impact", .69, .89),
        cue(0, 4, 19, At.RIGHT, "hive.release", .69, 1.13), cue(1, 4, 0, At.MARK, "hive.impact", .69, 1.13),
        cue(0, 5, 19, At.BODY, "hive.release", .58, .92), cue(1, 5, 0, At.MARK, "hive.impact", .67, .91),
        cue(0, 6, 19, At.BODY, "hive.release", .61, 1.15), cue(1, 6, 0, At.MARK, "hive.impact", .72, .79)),
    H5(HIVE, cue(0, 0, 0, At.BODY, "hive.chorus", .65, 1.07), cue(0, 0, 23, At.HIGH, "entity.dr-11.mend", .47, 1.31),
        cue(1, 0, 0, At.BODY, "hive.shell", .58, .78), cue(1, 0, 0, At.MID, "entity.dr-11.healed", .72, .89),
        cue(1, 0, 14, At.LEFT, "hive.answer", .39, 1.18), cue(1, 0, 23, At.RIGHT, "hive.answer", .4, .96)),
    H6(HIVE, cue(0, 0, 0, At.BODY, "hive.wings", .78, 1.04), cue(0, 0, 29, At.LEFT, "hive.tension", .57, 1.15),
        cue(1, 0, 0, At.LEFT, "hive.shear", .68, .86), cue(1, 0, 8, At.MARK, "hive.gust", .64, .94),
        cue(1, 0, 17, At.LEFT, "hive.backwash", .58, .89), cue(0, 1, 20, At.RIGHT, "hive.wings", .55, 1.27),
        cue(0, 1, 31, At.RIGHT, "hive.tension", .58, 1.31), cue(1, 1, 0, At.RIGHT, "hive.shear", .71, 1.11),
        cue(1, 1, 8, At.MARK, "hive.gust", .69, 1.13), cue(1, 1, 17, At.RIGHT, "hive.backwash", .57, .78)),
    H7(HIVE, cue(0, 0, 0, At.BODY, "hive.snare", .72, 1.18), cue(0, 0, 31, At.BODY, "hive.release", .58, .95),
        cue(1, 0, 0, At.MARK, "hive.shell", .58, 1.09), cue(1, 0, 0, At.MARK, "entity.dr-04.attack", .53, .89),
        cue(0, 1, 30, At.BODY, "hive.release", .61, .81), cue(1, 1, 0, At.MARK, "hive.shell", .58, .92),
        cue(0, 2, 30, At.BODY, "hive.release", .64, 1.14), cue(1, 2, 0, At.MARK, "hive.shell", .64, .76),
        cue(1, 2, 3, At.MARK, "entity.dr-04.attack", .51, 1.17)),
    H8(HIVE, cue(0, 0, 0, At.BODY, "hive.tide", .83, .96), cue(0, 0, 28, At.BODY, "hive.tension", .55, 1.12),
        cue(1, 0, 0, At.MARK, "entity.dr-14.splash", .76, .85), cue(1, 0, 0, At.MARK, "hive.hatch", .48, .89),
        cue(1, 1, 0, At.MARK, "entity.dr-14.splash", .74, 1.1), cue(1, 1, 1, At.MARK, "hive.vesicle", .45, 1.18),
        cue(1, 2, 0, At.MARK, "entity.dr-14.splash", .8, .97), cue(1, 2, 0, At.MARK, "hive.hatch", .48, 1.13),
        cue(1, 3, 0, At.MARK, "entity.dr-14.splash", .74, .78), cue(1, 3, 1, At.MARK, "hive.vesicle", .48, 1.02),
        cue(1, 4, 0, At.MARK, "entity.dr-14.splash", .78, 1.19), cue(1, 4, 0, At.MARK, "hive.shell", .47, .96)),
    H9(HIVE, cue(0, 0, 0, At.BODY, "hive.snare", .82, 1.03), cue(0, 0, 25, At.BODY, "hive.tension", .72, 1.16),
        cue(1, 0, 0, At.LEFT, "hive.snap", .67, .81), cue(1, 0, 0, At.RIGHT, "hive.shear", .47, 1.06),
        cue(1, 0, 13, At.RIGHT, "hive.tension", .43, 1.25), cue(1, 0, 91, At.BODY, "hive.backwash", .39, .87)),
    H10(HIVE, cue(0, 0, 0, At.BODY, "hive.wings", .71, .94), cue(0, 0, 26, At.HIGH, "hive.tension", .72, .87),
        cue(1, 0, 0, At.BODY, "hive.chorus", .83, .78), cue(1, 0, 0, At.MARK, "hive.shell", .56, .76)),
    H11(HIVE, cue(0, 0, 0, At.BODY, "hive.summon", .71, 1.17), cue(0, 0, 29, At.BODY, "hive.shell", .43, 1.23),
        cue(1, 0, 0, At.MARK, "entity.dr-09.impact", .75, .81), cue(1, 0, 7, At.LEFT, "colossus.stomp", .42, 1.29),
        cue(1, 0, 22, At.LEFT, "colossus.stomp", .44, 1.1), cue(1, 1, 0, At.MARK, "entity.dr-09.impact", .75, 1.14),
        cue(1, 1, 7, At.RIGHT, "colossus.stomp", .43, 1.21), cue(1, 0, 38, At.LEFT, "colossus.lock", .62, 1.05),
        cue(1, 1, 22, At.RIGHT, "colossus.stomp", .45, .99), cue(1, 1, 38, At.RIGHT, "colossus.lock", .66, .88)),
    H12(HIVE, cue(0, 0, 0, At.BODY, "hive.summon", .64, 1.09), cue(0, 0, 20, At.BODY, "hive.tension", .57, .94),
        cue(0, 0, 31, At.BODY, "hive.release", .57, 1.19), cue(1, 0, 0, At.LEFT, "hive.wings", .63, .97),
        cue(1, 0, 0, At.MARK, "hive.hatch", .52, .98), cue(1, 1, 0, At.RIGHT, "hive.wings", .64, 1.12),
        cue(1, 1, 0, At.MARK, "hive.shell", .45, 1.24), cue(1, 2, 0, At.LEFT, "hive.wings", .66, .89),
        cue(1, 2, 0, At.MARK, "hive.hatch", .6, .86), cue(1, 3, 0, At.RIGHT, "hive.wings", .7, 1.04),
        cue(1, 3, 0, At.BODY, "hive.chorus", .68, .94)),
    H13(HIVE, cue(0, 0, 0, At.BODY, "hive.attack", .72, .99), cue(0, 0, 32, At.BODY, "hive.tension", .66, 1.02),
        cue(1, 0, 0, At.BODY, "hive.snap", .59, 1.18), cue(1, 0, 0, At.MID, "hive.shear", .51, .94),
        cue(1, 0, 8, At.END, "hive.spore", .62, 1.16), cue(0, 1, 32, At.BODY, "hive.tension", .55, .94),
        cue(1, 1, 0, At.BODY, "hive.snap", .62, 1.03), cue(1, 1, 0, At.MID, "hive.shear", .54, 1.25),
        cue(1, 1, 11, At.END, "hive.spore", .59, .85), cue(0, 2, 32, At.BODY, "hive.tension", .56, 1.16),
        cue(1, 2, 0, At.BODY, "hive.snap", .64, .94), cue(1, 2, 0, At.MID, "hive.shear", .56, 1.19),
        cue(1, 2, 11, At.END, "hive.spore", .54, .91), cue(0, 3, 32, At.BODY, "hive.release", .57, 1.24),
        cue(1, 3, 0, At.END, "hive.snap", .67, .85), cue(1, 3, 0, At.MID, "hive.shear", .51, 1.12),
        cue(1, 3, 11, At.END, "hive.spore", .54, .87)),
    H14(HIVE, cue(0, 0, 7, At.BODY, "hive.release", .71, .85), cue(0, 0, 21, At.HIGH, "hive.spore", .63, 1.17),
        cue(0, 1, 7, At.BODY, "hive.release", .64, .95), cue(0, 0, 31, At.HIGH, "king.plunge", .71, .93),
        cue(1, 0, 0, At.MARK, "hive.vesicle", .76, .89), cue(0, 1, 21, At.HIGH, "hive.spore", .56, 1.05),
        cue(0, 2, 7, At.BODY, "hive.release", .68, .79), cue(0, 1, 31, At.HIGH, "king.plunge", .72, .86),
        cue(1, 1, 0, At.MARK, "hive.vesicle", .75, .8), cue(0, 2, 21, At.HIGH, "hive.spore", .62, .91),
        cue(0, 2, 31, At.HIGH, "king.plunge", .72, .76), cue(1, 2, 0, At.MARK, "hive.vesicle", .59, .73),
        cue(1, 2, 0, At.MARK, "hive.impact", .48, .78), cue(0, 3, 7, At.LEFT, "hive.release", .69, .89),
        cue(0, 3, 21, At.HIGH, "hive.spore", .69, .89), cue(1, 3, 0, At.MARK, "hive.vesicle", .69, .89),
        cue(0, 4, 7, At.RIGHT, "hive.release", .69, 1.13), cue(0, 4, 21, At.HIGH, "hive.spore", .69, 1.13),
        cue(1, 4, 0, At.MARK, "hive.vesicle", .69, 1.13), cue(0, 5, 7, At.BODY, "hive.release", .65, 1.16),
        cue(0, 5, 21, At.MARK, "hive.spore", .47, 1.17), cue(1, 5, 0, At.MARK, "hive.vesicle", .74, .86)),

    K1(KING, cue(0, 0, 0, At.BODY, "king.crush", .88, 1.03), cue(0, 0, 16, At.BODY, "king.crush.load", .91, .91),
        cue(0, 0, 32, At.MARK, "king.silence.listen", .74, 1.17), cue(1, 0, 0, At.BODY, "king.knuckle", .76, .95),
        cue(1, 0, 0, At.MARK, "king.crush.break", .72, .87), cue(1, 0, 4, At.MARK, "king.crush.roll", .67, .94)),
    K2(KING, cue(0, 0, 0, At.BODY, "king.pull", .9, .88), cue(0, 0, 19, At.RIGHT, "king.domain", .78, .99),
        cue(0, 0, 34, At.LEFT, "king.plunge", .57, 1.06), cue(1, 0, 0, At.RIGHT, "king.weight", .84, .82),
        cue(1, 0, 4, At.MID, "king.pull.hit", .67, .94), cue(1, 0, 13, At.LEFT, "king.domain.in", .7, .76),
        cue(1, 0, 24, At.LEFT, "entity.do-01.shale", .51, .98)),
    K3(KING, cue(0, 0, 0, At.BODY, "king.throne", 1, .91), cue(0, 0, 22, At.MARK, "king.crush.load", .72, .99),
        cue(1, 0, 0, At.MARK, "king.throne.lift_2", .94, 1.03), cue(1, 0, 1, At.HIGH, "king.weight", .80, .91),
        cue(1, 0, 16, At.HIGH, "king.domain.in", .43, .86), cue(1, 0, 39, At.HIGH, "king.plunge", .68, .98),
        cue(1, 4, 0, At.MARK, "king.throne.hit_4", .80, .97), cue(1, 4, 0, At.MARK, "colossus.bedrock", .76, 1.16)),
    K4(KING, cue(0, 0, 0, At.BODY, "king.attack", .68, 1.19), cue(0, 0, 16, At.BODY, "king.pull", .91, 1.1),
        cue(0, 0, 25, At.BODY, "king.plunge", .63, .91), cue(1, 0, 0, At.BODY, "king.domain.out", .81, .89),
        cue(1, 0, 1, At.MARK, "king.pull.hit", .77, 1.22), cue(1, 0, 7, At.END, "hive.gust", .51, .75)),
    K5(KING, cue(0, 0, 0, At.BODY, "king.crush", .82, .94), cue(0, 0, 15, At.BODY, "king.weight", .62, 1.19),
        cue(0, 0, 39, At.MARK, "king.meteor.lock", .67, 1.12), cue(0, 0, 55, At.HIGH, "king.plunge", .61, .96),
        cue(1, 0, 0, At.MARK, "king.throne.hit_2", .72, 1.13), cue(1, 0, 0, At.MARK, "entity.do-01.shale", .59, 1.05),
        cue(0, 4, 71, At.HIGH, "king.plunge", .67, .87), cue(1, 4, 0, At.MARK, "king.crush.break", .84, .9),
        cue(1, 4, 0, At.MARK, "entity.do-01.shale", .61, .96), cue(0, 8, 87, At.HIGH, "king.plunge", .73, .79),
        cue(1, 8, 0, At.MARK, "king.throne.hit_4", .63, .9), cue(1, 8, 0, At.MARK, "colossus.bedrock", .48, .92)),
    K6(KING, cue(0, 0, 0, At.HIGH, "king.knuckle", .65, 1.26), cue(0, 0, 26, At.BODY, "king.edict", .91, 1.08),
        cue(0, 0, 43, At.HIGH, "king.orbit.cast", .94, .98), cue(1, 0, 0, At.LEFT, "king.orbit.pass", .97, 1.16),
        cue(1, 0, 3, At.LEFT, "oathguard.cut", .78, .94), cue(1, 0, 12, At.MID, "king.orbit.pass", .9, .82),
        cue(1, 0, 21, At.RIGHT, "oathguard.cut", .79, 1.12), cue(1, 0, 26, At.RIGHT, "king.orbit.pass", .93, 1.06),
        cue(1, 0, 38, At.HIGH, "king.edict.close", .96, .92)),
    K7(KING, cue(0, 0, 0, At.BODY, "king.seal", .91, 1.07), cue(0, 0, 7, At.HIGH, "king.orbit.cast", .85, 1.15),
        cue(1, 0, 0, At.MARK, "king.seal.first", .82, 1.19), cue(1, 4, 0, At.MARK, "king.seal.first", .8, 1.07),
        cue(1, 8, 0, At.MARK, "king.seal.first", .8, .98), cue(1, 12, 0, At.MARK, "king.seal.first", .84, 1.16),
        cue(1, 16, 0, At.MARK, "king.seal.first", .8, 1.04), cue(1, 20, 0, At.MARK, "king.seal.first", .81, .89),
        cue(1, 24, 0, At.MARK, "king.seal.second", .91, .83), cue(1, 24, 0, At.HIGH, "king.knuckle", .51, 1.13),
        cue(0, 4, 7, At.HIGH, "king.orbit.cast", .53, 1.04), cue(0, 8, 7, At.HIGH, "king.orbit.cast", .53, 1.08),
        cue(0, 12, 7, At.HIGH, "king.orbit.cast", .53, 1.12), cue(0, 16, 7, At.HIGH, "king.orbit.cast", .53, 1.16),
        cue(0, 20, 7, At.HIGH, "king.orbit.cast", .53, 1.20), cue(0, 24, 7, At.HIGH, "king.orbit.cast", .53, 1.24)),
    K8(KING, cue(0, 0, 0, At.BODY, "king.meteor", .87, .89), cue(0, 0, 23, At.HIGH, "king.orbit.cast", .78, .83),
        cue(0, 0, 46, At.HIGH, "king.weight", .66, .73), cue(0, 0, 82, At.HIGH, "king.domain.in", .64, .81),
        cue(0, 0, 98, At.MARK, "king.meteor.lock", .85, 1.02), cue(0, 0, 114, At.HIGH, "king.plunge", .82, .72),
        cue(1, 0, 0, At.MARK, "king.meteor.fall", .78, .87), cue(1, 0, 0, At.MARK, "king.knuckle", .47, .81),
        cue(1, 0, 8, At.MARK, "entity.do-01.shale", .61, .78), cue(1, 0, 31, At.HIGH, "king.edict.close", .54, 1.17)),
    K9(KING, cue(0, 0, 0, At.BODY, "king.edict", .89, .89), cue(0, 0, 16, At.HIGH, "king.silence.close", .81, .73),
        cue(0, 0, 31, At.BODY, "king.silence.listen", .69, 1.26), cue(1, 0, 0, At.BODY, "king.chant", .58, .97),
        cue(1, 0, 0, At.MARK, "king.knuckle", .57, .82), cue(1, 0, 12, At.LEFT, "entity.dr-09.impact", .52, .97),
        cue(1, 0, 22, At.RIGHT, "entity.dr-09.impact", .57, .86), cue(1, 0, 34, At.MID, "king.edict.close", .68, .82)),
    K11(KING, cue(0, 0, 0, At.BODY, "king.verdict", .94, .87), cue(0, 0, 44, At.HIGH, "king.plunge", .56, 1.07),
        cue(1, 0, 0, At.MARK, "king.verdict.stamp", .89, 1.06), cue(1, 0, 0, At.MARK, "entity.do-01.shale", .49, 1.18),
        cue(0, 4, 44, At.HIGH, "king.plunge", .59, 1.02), cue(1, 4, 0, At.MARK, "king.verdict.stamp", .92, .98),
        cue(1, 4, 0, At.MARK, "entity.do-01.shale", .56, 1.11), cue(0, 8, 43, At.HIGH, "king.plunge", .62, .93),
        cue(1, 8, 0, At.MARK, "king.verdict.stamp", .97, .89), cue(1, 8, 0, At.MARK, "entity.do-01.shale", .61, .98),
        cue(1, 12, 0, At.MARK, "king.weight", .95, .76), cue(1, 12, 8, At.MARK, "entity.do-01.shale", .38, .79),
        cue(1, 12, 36, At.HIGH, "king.domain.in", .74, .83), cue(1, 12, 62, At.HIGH, "king.edict.close", .91, 1.18),
        cue(1, 12, 78, At.HIGH, "king.plunge", .86, .69), cue(1, 16, 0, At.MARK, "king.verdict.final", .69, .88),
        cue(1, 16, 0, At.MARK, "colossus.bedrock", .72, .74), cue(1, 16, 4, At.MARK, "entity.do-01.shale", .50, .83)),
    K12(KING, cue(0, 0, 0, At.BODY, "king.orbit", .97, .87), cue(0, 0, 26, At.HIGH, "king.orbit.cast", .89, .89),
        cue(0, 0, 43, At.RIGHT, "king.plunge", .53, 1.13), cue(1, 0, 0, At.RIGHT, "king.weight", .75, .93),
        cue(1, 0, 4, At.RIGHT, "king.domain.in", .51, .79), cue(1, 0, 22, At.MID, "king.orbit.pass", .81, .94),
        cue(1, 0, 39, At.MID, "king.weight", .63, .86), cue(1, 0, 56, At.LEFT, "king.orbit.pass", .82, 1.24),
        cue(1, 0, 75, At.LEFT, "king.domain.out", .49, .89), cue(1, 0, 84, At.LEFT, "entity.do-01.shale", .53, .84)),

    M1(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.attack", .7, .93),
        cue(0, 0, 23, At.BODY, "entity.do-02.key", .54, .78), cue(0, 0, 34, At.MID, "entity.do-02.shutter", .58, 1.17),
        cue(1, 0, 0, At.MARK, "entity.do-02.erase", .66, .96), cue(1, 0, 0, At.BODY, "entity.do-02.impact", .59, .86),
        cue(1, 0, 4, At.BODY, "entity.do-02.shutter", .39, 1.08),
        cue(1, 0, 16, At.BODY, "entity.do-02.erase", .59, 1.12),
        cue(1, 0, 32, At.BODY, "entity.do-02.erase", .62, 1.21)),
    M2(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.rewind", .71, 1.16),
        cue(0, 0, 17, At.BODY, "entity.do-02.shutter", .56, 1.09),
        cue(0, 0, 24, At.BODY, "entity.do-02.key", .55, 1.23), cue(1, 0, 0, At.BODY, "entity.do-02.shutter", .76, .71),
        cue(1, 0, 3, At.BODY, "entity.do-02.key", .47, 1.17), cue(1, 0, 6, At.BODY, "entity.do-02.key", .36, .86)),
    M3(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.mirror", .75, 1.11),
        cue(0, 0, 27, At.HIGH, "entity.do-02.key", .54, 1.17), cue(1, 0, 0, At.LEFT, "entity.do-02.shutter", .58, .98),
        cue(1, 1, 0, At.BODY, "entity.di-10.parry", .67, 1.06), cue(1, 1, 0, At.MARK, "entity.di-10.return", .76, .94)),
    M4(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.bolt", .76, .89),
        cue(0, 0, 34, At.BODY, "entity.do-02.key", .62, 1.09), cue(1, 0, 0, At.MARK, "entity.do-02.impact", .87, .94),
        cue(1, 0, 12, At.BODY, "entity.do-02.blade", .82, 1.01)),
    M5(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.excision", .73, .87),
        cue(0, 0, 34, At.BODY, "entity.do-02.key", .49, .94), cue(0, 0, 48, At.BODY, "entity.do-02.shutter", .51, .82),
        cue(1, 0, 0, At.MARK, "entity.do-02.impact", .71, .81), cue(1, 0, 0, At.MARK, "colossus.jet", .62, .91),
        cue(1, 0, 12, At.BODY, "entity.do-02.erase", .73, .99), cue(1, 0, 12, At.BODY, "colossus.pressure", .58, 1.08)),
    M6(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.mirror", .72, .99),
        cue(0, 0, 35, At.LEFT, "entity.do-02.shutter", .58, 1.12), cue(1, 0, 0, At.MID, "entity.do-02.blade", .73, .94),
        cue(1, 0, 0, At.BODY, "entity.do-02.key", .54, .79), cue(1, 0, 12, At.RIGHT, "entity.do-02.shutter", .54, 1.17),
        cue(1, 0, 18, At.MID, "entity.do-02.blade", .66, 1.14), cue(1, 0, 18, At.BODY, "entity.do-02.key", .47, 1.09),
        cue(1, 0, 30, At.LEFT, "entity.do-02.shutter", .6, .92), cue(1, 0, 36, At.MID, "entity.do-02.blade", .72, .83),
        cue(1, 0, 36, At.BODY, "entity.di-10.shatter", .53, .92),
        cue(1, 0, 48, At.BODY, "entity.do-02.shutter", .56, 1.15),
        cue(1, 0, 54, At.BODY, "entity.do-02.blade", .61, .87)),
    M7(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.paradox", .67, .87),
        cue(0, 0, 26, At.BODY, "entity.do-02.key", .54, .91), cue(0, 0, 34, At.MARK, "entity.do-01.hush", .6, 1.14),
        cue(1, 0, 0, At.MARK, "entity.do-02.erase", .61, .78), cue(1, 0, 0, At.MARK, "king.knuckle", .56, .71),
        cue(1, 0, 12, At.BODY, "entity.do-02.tremor", .72, .93), cue(1, 0, 12, At.BODY, "king.domain.out", .64, .85)),
    M8(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.gaze", .74, 1.19),
        cue(0, 0, 34, At.LEFT, "entity.do-02.key", .52, 1.06),
        cue(0, 0, 43, At.BODY, "entity.do-02.shutter", .51, 1.21),
        cue(1, 0, 0, At.LEFT, "entity.do-02.mirror", .59, 1.03), cue(1, 0, 9, At.LEFT, "entity.do-02.key", .42, .92),
        cue(1, 0, 24, At.MID, "entity.do-02.key", .5, 1.19), cue(1, 0, 39, At.RIGHT, "entity.do-02.key", .48, .78),
        cue(1, 0, 48, At.RIGHT, "entity.do-02.shutter", .72, .94),
        cue(1, 0, 46, At.RIGHT, "entity.do-02.mirror", .72, .91)),
    M9(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.inversion", .71, 1.17),
        cue(0, 0, 28, At.HIGH, "entity.do-02.key", .59, .95), cue(1, 0, 0, At.BODY, "entity.do-02.exposed", .66, .97),
        cue(1, 0, 0, At.BODY, "entity.do-02.shutter", .53, .83), cue(1, 0, 7, At.BODY, "entity.do-02.key", .35, .73)),
    M10(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.mirror", .58, .74),
        cue(0, 0, 22, At.RIGHT, "entity.do-02.shutter", .5, .77),
        cue(0, 0, 36, At.LEFT, "entity.do-02.shutter", .53, 1.12), cue(0, 0, 49, At.HIGH, "entity.do-02.key", .72, .84),
        cue(1, 0, 0, At.BODY, "entity.do-02.inversion", .67, .84), cue(1, 0, 8, At.LEFT, "entity.do-02.blade", .55, .8),
        cue(1, 0, 19, At.RIGHT, "entity.do-02.blade", .55, 1.1),
        cue(1, 0, 30, At.LEFT, "entity.do-02.blade", .53, 1.17),
        cue(1, 0, 43, At.RIGHT, "entity.do-02.shutter", .6, .84),
        cue(1, 0, 52, At.BODY, "entity.do-02.erase", .71, .75),
        cue(1, 0, 52, At.BODY, "entity.di-10.shatter", .61, .86),
        cue(1, 0, 66, At.HIGH, "entity.do-02.shutter", .51, 1.21),
        cue(1, 0, 74, At.BODY, "entity.do-02.impact", .83, .78),
        cue(1, 0, 86, At.HIGH, "entity.do-02.shutter", .65, 1.19),
        cue(1, 0, 94, At.BODY, "entity.do-02.impact", .79, .93)),
    M11(CAUSAL_OBSERVER, cue(0, 0, 0, At.BODY, "entity.do-02.gaze", .73, .93),
        cue(0, 0, 26, At.HIGH, "entity.do-02.shutter", .52, .83), cue(0, 0, 38, At.LEFT, "entity.do-02.key", .56, .73),
        cue(0, 0, 50, At.RIGHT, "entity.do-02.key", .54, 1.15), cue(0, 0, 62, At.BODY, "entity.do-01.hush", .67, 1.17),
        cue(1, 0, 0, At.MARK, "entity.do-02.impact", .71, .84), cue(1, 0, 0, At.MARK, "entity.do-02.shutter", .54, .81),
        cue(1, 0, 12, At.BODY, "entity.do-02.blade", .7, .77), cue(1, 0, 12, At.BODY, "entity.do-01.rend", .62, 1.17),
        cue(1, 0, 16, At.END, "entity.do-02.erase", .49, 1.16)),

    C1(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.edict_projection", .74, .96),
        cue(0, 0, 34, At.LEFT, "entity.do-01.mirror_plane", .46, 1.34),
        cue(0, 0, 54, At.MID, "entity.do-01.lock", .66, .91), cue(1, 0, 0, At.MID, "entity.do-01.rend", .73, 1.02),
        cue(1, 0, 0, At.MID, "entity.do-01.impact", .61, .88), cue(1, 0, 3, At.LEFT, "entity.do-01.lock", .45, .75),
        cue(1, 0, 3, At.RIGHT, "entity.do-01.lock", .43, 1.19)),
    C2(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.gravity_fold", .68, 1.03),
        cue(0, 0, 36, At.MID, "entity.do-01.shale", .47, 1.13), cue(0, 0, 53, At.MID, "entity.do-01.lock", .64, .97),
        cue(1, 0, 0, At.MID, "entity.do-01.impact", .75, .81), cue(1, 0, 0, At.MID, "entity.do-01.shale", .68, .89),
        cue(1, 0, 5, At.HIGH, "entity.do-01.rend", .58, 1.16), cue(1, 0, 14, At.MID, "entity.do-01.shale", .45, 1.28)),
    C3(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.rift_storm", .74, .95),
        cue(0, 0, 34, At.HIGH, "entity.do-02.key", .58, .79), cue(0, 0, 46, At.MID, "entity.do-01.hush", .62, 1.37),
        cue(1, 0, 0, At.MID, "entity.do-01.rend", .83, 1.08), cue(1, 0, 0, At.HIGH, "entity.do-01.impact", .6, 1.11),
        cue(1, 0, 6, At.HIGH, "entity.do-01.shale", .46, 1.13), cue(1, 0, 25, At.LEFT, "entity.do-01.lock", .67, .86),
        cue(1, 1, 0, At.RIGHT, "entity.do-01.rend", .74, .78), cue(1, 1, 0, At.MID, "entity.do-01.sentence", .55, 1.14),
        cue(1, 2, 0, At.MID, "entity.do-01.rend", .69, 1.11)),
    C4(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.rift_storm", .82, .87),
        cue(0, 0, 50, At.MARK, "entity.do-01.lock", .93, .89), cue(1, 0, 0, At.MARK, "colossus.buckle", .64, .84),
        cue(1, 0, 0, At.MARK, "entity.do-01.shale", .77, .76), cue(1, 0, 13, At.MID, "entity.do-01.shale", .84, .95),
        cue(1, 0, 25, At.END, "entity.do-01.shale", .73, 1.13), cue(1, 0, 34, At.END, "entity.do-01.impact", .70, .82)),
    C5(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.edict_projection", .71, 1.1),
        cue(0, 0, 30, At.HIGH, "colossus.pressure", .4, .92), cue(0, 0, 40, At.BODY, "entity.do-01.lock", .63, .86),
        cue(1, 0, 0, At.BODY, "entity.do-01.provoke", .61, .87), cue(1, 0, 0, At.EAR, "king.knuckle", .49, .72),
        cue(1, 0, 20, At.EAR, "colossus.jet", .38, .83)),
    C6(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.gravity_fold", .68, .82),
        cue(0, 0, 18, At.LEFT, "colossus.buckle", .55, .87), cue(0, 0, 25, At.RIGHT, "colossus.buckle", .54, .91),
        cue(0, 0, 44, At.RIGHT, "king.weight", .63, .84), cue(0, 0, 55, At.LEFT, "entity.do-01.shale", .57, .79),
        cue(0, 0, 67, At.RIGHT, "entity.do-01.shale", .55, .98), cue(0, 0, 78, At.BODY, "entity.do-01.hush", .61, 1.44),
        cue(1, 0, 0, At.LEFT, "entity.do-01.rend", .61, .76), cue(1, 0, 0, At.RIGHT, "entity.do-01.sentence", .61, .85),
        cue(1, 0, 6, At.BODY, "colossus.bedrock", .5, .88), cue(1, 0, 18, At.LEFT, "entity.do-01.shale", .51, 1.17),
        cue(1, 0, 32, At.RIGHT, "entity.do-01.shale", .44, .86), cue(1, 0, 49, At.MID, "entity.do-01.lock", .48, .74)),
    C7(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.mirror_plane", .63, .79),
        cue(0, 0, 32, At.HIGH, "entity.do-01.gravity_fold", .51, 1.16),
        cue(0, 0, 53, At.HIGH, "king.weight", .56, 1.28), cue(0, 0, 70, At.HIGH, "king.plunge", .71, .76),
        cue(1, 0, 0, At.MID, "colossus.bedrock", .64, .75), cue(1, 0, 0, At.MID, "entity.do-01.rend", .54, .84),
        cue(1, 0, 4, At.LEFT, "entity.do-01.shale", .61, .88), cue(1, 0, 8, At.RIGHT, "entity.do-01.shale", .51, 1.19),
        cue(1, 0, 24, At.MID, "entity.do-01.shale", .4, .74)),
    C8(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.orbital_shear", .7, .97),
        cue(0, 0, 48, At.MID, "entity.do-01.lock", .67, 1.09), cue(1, 0, 0, At.LEFT, "entity.do-02.blade", .65, .94),
        cue(1, 0, 0, At.RIGHT, "entity.do-01.impact", .57, 1.1), cue(1, 0, 20, At.MID, "entity.do-01.lock", .64, 1.18),
        cue(1, 1, 0, At.RIGHT, "entity.do-02.blade", .68, 1.13), cue(1, 1, 0, At.LEFT, "entity.do-01.impact", .59, .93),
        cue(1, 1, 20, At.MID, "entity.do-01.lock", .66, .83), cue(1, 2, 0, At.LEFT, "entity.do-02.blade", .69, .82),
        cue(1, 2, 0, At.MID, "entity.do-01.rend", .61, 1.1)),
    C9(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.tidal_lock", .67, .91),
        cue(0, 0, 47, At.BODY, "entity.do-01.lock", .62, .78), cue(1, 0, 0, At.BODY, "entity.do-01.sentence", .68, .97),
        cue(1, 0, 0, At.BODY, "king.domain.out", .63, .88), cue(1, 0, 23, At.END, "king.domain.in", .52, 1.17),
        cue(1, 1, 0, At.END, "entity.do-01.rend", .74, 1.04), cue(1, 1, 0, At.END, "entity.do-01.impact", .55, .78),
        cue(1, 1, 24, At.BODY, "entity.do-01.lock", .55, 1.21),
        cue(1, 2, 0, At.BODY, "entity.do-01.sentence", .67, .78), cue(1, 2, 0, At.BODY, "colossus.bedrock", .65, .89)),
    C10(COURT, cue(0, 0, 0, At.HIGH, "entity.do-01.court_verdict", .72, .81),
        cue(0, 0, 21, At.LEFT, "entity.do-01.gravity_fold", .52, .85),
        cue(0, 0, 48, At.RIGHT, "entity.do-01.shale", .63, .84), cue(0, 0, 63, At.END, "entity.do-01.shale", .59, 1.13),
        cue(0, 0, 73, At.HIGH, "entity.do-01.lock", .71, .8), cue(1, 0, 0, At.END, "entity.do-01.rend", .74, .78),
        cue(1, 0, 0, At.LEFT, "entity.do-01.shale", .66, .89), cue(1, 0, 9, At.RIGHT, "entity.do-01.shale", .56, 1.14),
        cue(1, 0, 27, At.MID, "entity.do-01.gravity_fold", .59, 1.16),
        cue(1, 0, 52, At.MID, "entity.do-01.lock", .74, .83), cue(1, 1, 0, At.MID, "colossus.buckle", .58, .82),
        cue(1, 1, 0, At.MID, "entity.do-01.impact", .67, .81), cue(1, 1, 8, At.END, "entity.do-01.rend", .59, .78),
        cue(1, 1, 22, At.HIGH, "entity.do-01.orbital_shear", .63, 1.33),
        cue(1, 1, 39, At.EAR, "entity.do-01.hush", .58, 1.48), cue(1, 2, 0, At.MID, "entity.do-01.rend", .62, .72),
        cue(1, 2, 0, At.HIGH, "entity.do-01.sentence", .5, .78), cue(1, 2, 2, At.LEFT, "entity.do-02.blade", .47, .81),
        cue(1, 2, 4, At.RIGHT, "entity.do-02.blade", .41, 1.17), cue(1, 2, 23, At.BODY, "colossus.bedrock", .53, .84),
        cue(1, 2, 34, At.LEFT, "entity.do-01.shale", .52, .89), cue(1, 2, 46, At.RIGHT, "entity.do-01.shale", .47, .79),
        cue(1, 2, 64, At.MID, "entity.do-01.lock", .47, .76), cue(1, 1, 12, At.MID, "entity.do-01.impact", .46, 0.82),
        cue(1, 1, 24, At.MID, "entity.do-01.impact", .46, 0.86),
        cue(1, 1, 36, At.MID, "entity.do-01.impact", .46, 0.91), cue(1, 2, 12, At.MID, "colossus.bedrock", .46, 0.82),
        cue(1, 2, 24, At.MID, "colossus.bedrock", .46, 0.86), cue(1, 2, 36, At.MID, "colossus.bedrock", .46, 0.91),
        cue(1, 2, 48, At.MID, "colossus.bedrock", .46, 0.95), cue(1, 2, 60, At.MID, "colossus.bedrock", .46, 0.99)),
    // The two wings fly for eight ticks. The centre blade hangs in silence until the release edge.
    C11(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.boundary_erasure", .84, .96),
        cue(0, 0, 29, At.EAR, "entity.do-01.hush", .67, 1), cue(0, 0, 48, At.EAR, "entity.do-01.lock", .63, 1.08),
        cue(0, 0, 58, At.MID, "entity.do-01.impact", .62, .74), cue(0, 0, 58, At.LEFT, "king.orbit.pass", .85, .89),
        cue(0, 0, 60, At.RIGHT, "king.orbit.pass", .81, 1.07), cue(0, 0, 66, At.LEFT, "entity.do-02.blade", .43, .92),
        cue(0, 0, 68, At.RIGHT, "entity.do-02.blade", .41, 1.14), cue(0, 0, 74, At.MID, "entity.do-02.key", .54, .93),
        cue(0, 0, 102, At.EAR, "king.plunge", .4, 1.17), cue(1, 0, 0, At.EAR, "entity.do-01.sentence", .78, .9),
        cue(1, 0, 0, At.MARK, "colossus.bedrock", .56, .84), cue(1, 0, 0, At.MID, "entity.do-02.blade", .5, .75)),
    C12(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.rift_storm", .62, 1.04),
        cue(0, 0, 34, At.LEFT, "entity.dr-14.splash", .56, .77),
        cue(0, 0, 38, At.RIGHT, "entity.dr-14.splash", .58, .9), cue(0, 0, 50, At.MID, "entity.do-01.lock", .53, 1.19),
        cue(1, 0, 0, At.LEFT, "entity.dr-14.splash", .67, .84), cue(1, 0, 0, At.RIGHT, "hive.backwash", .56, .93),
        cue(1, 0, 5, At.MID, "entity.dr-14.splash", .72, 1.22), cue(1, 0, 12, At.HIGH, "entity.dr-14.splash", .66, .93),
        cue(1, 0, 18, At.RIGHT, "entity.dr-14.splash", .54, 1.09), cue(1, 0, 27, At.HIGH, "hive.gust", .55, .87),
        cue(1, 1, 0, At.MID, "hive.backwash", .79, .87)),
    C13(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.gravity_fold", .62, 1.19),
        cue(0, 0, 27, At.HIGH, "entity.do-01.lock", .61, .72), cue(1, 0, 0, At.BODY, "king.weight", .69, .91),
        cue(1, 0, 0, At.BODY, "entity.do-01.impact", .61, .83), cue(1, 0, 6, At.MID, "entity.do-01.shale", .42, .83)),
    C14(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.orbital_shear", .67, .93),
        cue(0, 0, 35, At.HIGH, "king.orbit.cast", .61, .83), cue(0, 0, 50, At.MID, "king.plunge", .59, .99),
        cue(1, 0, 0, At.MID, "entity.do-01.impact", .74, 1.08), cue(1, 0, 0, At.HIGH, "entity.do-02.shutter", .51, 1.1),
        cue(1, 0, 18, At.LEFT, "king.plunge", .67, .92), cue(1, 1, 0, At.LEFT, "entity.do-01.impact", .74, .97),
        cue(1, 1, 0, At.HIGH, "entity.do-02.shutter", .49, .92), cue(1, 1, 18, At.RIGHT, "king.plunge", .71, .79),
        cue(1, 2, 0, At.RIGHT, "entity.do-01.impact", .69, .76), cue(1, 2, 0, At.RIGHT, "entity.do-01.rend", .66, .87),
        cue(1, 2, 4, At.RIGHT, "entity.do-01.shale", .49, 1.17), cue(1, 2, 18, At.RIGHT, "king.plunge", .62, 1.15),
        cue(1, 3, 0, At.MID, "entity.do-01.impact", .78, .86)),
    C15(COURT, cue(0, 0, 0, At.BODY, "entity.do-01.tidal_lock", .67, .85),
        cue(0, 0, 35, At.HIGH, "hive.gust", .48, .72), cue(0, 0, 53, At.BODY, "entity.do-01.lock", .62, .82),
        cue(1, 0, 0, At.LEFT, "hive.backwash", .73, .74), cue(1, 0, 0, At.RIGHT, "entity.do-01.shale", .55, .78),
        cue(1, 0, 8, At.MID, "entity.do-01.rift_storm", .57, 1.06), cue(1, 0, 20, At.LEFT, "hive.gust", .54, .71),
        cue(1, 0, 31, At.RIGHT, "hive.backwash", .57, .86), cue(1, 0, 43, At.END, "entity.do-01.rend", .55, .94));

    enum At {
        BODY,
        MARK,
        MID,
        END,
        HIGH,
        EAR,
        LEFT,
        RIGHT
    }

    @Desugar
    record Cue(int stage, int zone, int delay, At at, String key, float gain, float pitch) {}

    final int boss, skill;
    final Cue[] cues;
    private static final TechniqueScore[][] TRACKS = new TechniqueScore[COURT + 1][];

    static {
        for (TechniqueScore score : values()) {
            int kind = score.boss;
            if (TRACKS[kind] == null) TRACKS[kind] = new TechniqueScore[TechniqueSlots.capacity(kind) + 1];
            TRACKS[kind][score.skill] = score;
        }
    }

    TechniqueScore(int kind, Cue... cues) {
        boss = kind;
        skill = TechniqueSlots.slot(kind, Integer.parseInt(name().substring(1)));
        this.cues = cues;
    }

    private static Cue cue(int stage, int zone, int delay, At at, String key, double gain, double pitch) {
        return new Cue(stage, zone, delay, at, key, (float) gain, (float) pitch);
    }

    /** All workers on one beat share a voice. The six secondary pods of H2 have separate landings. */
    int zone(int wire, int direction) {
        if (boss == HIVE && this != H2) return direction;
        if (boss == COURT) return CourtClock.beat(skill, wire);
        return wire;
    }

    int edge(int stage, int zone) {
        boolean warning = stage == 0;
        int beat = this == H2 && zone > 0 ? 1 : zone;
        return switch (boss) {
            case FOUNDRY -> warning ? FoundryClock.warning(skill, zone) : FoundryClock.contact(skill, zone);
            case HIVE -> HiveClock.contact(skill, beat) - (warning ? HiveClock.span(skill, beat, 0) : 0);
            case KING -> warning ? RoyalTechniques.warning(skill, zone / 4) : RoyalTechniques.impact(skill, zone / 4);
            case CAUSAL_OBSERVER -> warning ? 0 : ObserverClock.contact(skill, 0);
            case COURT -> warning ? 0 : CourtClock.contact(skill, zone);
            default -> -1;
        };
    }

    int at(Cue cue) {
        return edge(cue.stage(), cue.zone()) + cue.delay();
    }

    /** Subtract only the time the joining listener actually missed. Acknowledged hits are never predicted. */
    int elapsed(int stage, int zone, int duration) {
        boolean warning = stage == 0;
        int full = switch (boss) {
            case FOUNDRY -> warning ? edge(1, zone) - edge(0, zone)
                : this == F1 || this == F11 ? 10
                    : this == F3 ? FoundryClock.CHARGE_STEPS + 1
                        : FoundryClock.end(skill) - FoundryClock.contact(skill, 0);
            case HIVE -> HiveClock.span(skill, this == H2 && zone > 0 ? 1 : zone, stage);
            case KING -> warning ? edge(1, zone) - edge(0, zone) : 0;
            case CAUSAL_OBSERVER -> warning ? ObserverClock.contact(skill, 0)
                : this == M3 && zone == 1 ? 12 : ObserverClock.end(skill) - ObserverClock.contact(skill, 0);
            case COURT -> CourtClock.end(skill) - edge(stage, zone);
            default -> 0;
        };
        return Math.max(0, full - duration);
    }

    static TechniqueScore select(int kind, int skill) {
        return kind > 0 && kind < TRACKS.length && skill > 0 && skill < TRACKS[kind].length ? TRACKS[kind][skill]
            : null;
    }
}
