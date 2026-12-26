// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

/**
 * Finite, positional cues. Delays are measured from the indicated server edge, never from an assumed hit.
 * The offline audition reads this same table. A warning can play on its own without ever sounding an impact.
 */
enum TechniqueScore {

    F1(0, 1, cue(0, 0, 0, At.BODY, "colossus.attack", .88, .98), cue(0, 0, 30, At.BODY, "colossus.lock", .76, .93),
        cue(0, 0, 34, At.MARK, "king.plunge", .42, 1.21), cue(1, 0, 0, At.MARK, "colossus.slam", .84, .96),
        cue(1, 0, 0, At.MARK, "colossus.bedrock", .84, 1.07), cue(1, 0, 5, At.MARK, "colossus.jet", .37, 1.08)),
    F3(0, 2, cue(0, 0, 0, At.BODY, "colossus.charge", .92, .93), cue(0, 0, 21, At.BODY, "colossus.buckle", .46, 1.05),
        cue(0, 0, 32, At.BODY, "colossus.lock", .86, 1.07), cue(1, 0, 0, At.BODY, "colossus.jet", .68, .87),
        cue(1, 0, 0, At.BODY, "colossus.stomp", .77, .97), cue(1, 0, 10, At.BODY, "colossus.stomp", .87, 1.06),
        cue(1, 0, 20, At.BODY, "colossus.stomp", .82, .93), cue(1, 0, 30, At.BODY, "colossus.brake", .88, .98)),
    F11(0, 11, cue(0, 0, 0, At.BODY, "colossus.upheaval", .91, .89), cue(0, 0, 28, At.BODY, "colossus.press", .69, .84),
        cue(0, 0, 36, At.BODY, "colossus.buckle", .83, .78), cue(0, 0, 56, At.BODY, "colossus.shear", .60, .94),
        cue(0, 0, 65, At.BODY, "colossus.stomp", .56, .86), cue(0, 0, 84, At.BODY, "colossus.lock", .96, .82),
        cue(0, 0, 97, At.MID, "king.plunge", .77, .74), cue(1, 0, 0, At.MID, "colossus.bedrock", .78, .82),
        cue(1, 0, 0, At.MARK, "colossus.shear", .55, .83), cue(1, 0, 1, At.END, "colossus.slam", .50, .90),
        cue(1, 0, 6, At.END, "entity.do-01.shale", .54, .87)),
    H2(1, 2, cue(0, 0, 0, At.BODY, "hive.tension", .67, .91), cue(0, 0, 16, At.BODY, "hive.release", .91, .87),
        cue(1, 0, 0, At.MARK, "hive.vesicle", .78, .85), cue(1, 0, 0, At.MARK, "hive.impact", .46, .87),
        cue(1, 1, 0, At.MARK, "hive.vesicle", .70, 1.05), cue(1, 2, 0, At.MARK, "hive.vesicle", .67, 1.22)),
    K3(2, 8, cue(0, 0, 0, At.BODY, "king.throne", 1, .91), cue(0, 0, 22, At.MARK, "king.crush.load", .72, .99),
        cue(1, 0, 0, At.MARK, "king.throne.lift_2", .94, 1.03), cue(1, 0, 1, At.HIGH, "king.weight", .80, .91),
        cue(1, 0, 16, At.HIGH, "king.domain.in", .43, .86), cue(1, 0, 39, At.HIGH, "king.plunge", .68, .98),
        cue(1, 4, 0, At.MARK, "king.throne.hit_4", .80, .97), cue(1, 4, 0, At.MARK, "colossus.bedrock", .76, 1.16)),
    K11(2, 10, cue(0, 0, 0, At.BODY, "king.verdict", .94, .87), cue(0, 0, 44, At.HIGH, "king.plunge", .56, 1.07),
        cue(1, 0, 0, At.MARK, "king.verdict.stamp", .89, 1.06), cue(1, 0, 0, At.MARK, "entity.do-01.shale", .49, 1.18),
        cue(0, 4, 44, At.HIGH, "king.plunge", .59, 1.02), cue(1, 4, 0, At.MARK, "king.verdict.stamp", .92, .98),
        cue(1, 4, 0, At.MARK, "entity.do-01.shale", .56, 1.11), cue(0, 8, 43, At.HIGH, "king.plunge", .62, .93),
        cue(1, 8, 0, At.MARK, "king.verdict.stamp", .97, .89), cue(1, 8, 0, At.MARK, "entity.do-01.shale", .61, .98),
        cue(1, 12, 0, At.MARK, "king.weight", .95, .76), cue(1, 12, 8, At.MARK, "entity.do-01.shale", .38, .79),
        cue(1, 12, 36, At.HIGH, "king.domain.in", .74, .83), cue(1, 12, 62, At.HIGH, "king.edict.close", .91, 1.18),
        cue(1, 12, 78, At.HIGH, "king.plunge", .86, .69), cue(1, 16, 0, At.MARK, "king.verdict.final", .69, .88),
        cue(1, 16, 0, At.MARK, "colossus.bedrock", .72, .74), cue(1, 16, 4, At.MARK, "entity.do-01.shale", .50, .83)),
    M4(3, 4, cue(0, 0, 0, At.BODY, "entity.do-02.bolt", .76, .89),
        cue(0, 0, 34, At.BODY, "entity.do-02.key", .62, 1.09), cue(1, 0, 0, At.MARK, "entity.do-02.impact", .87, .94),
        cue(1, 0, 12, At.BODY, "entity.do-02.blade", .82, 1.01)),
    C4(4, 4, cue(0, 0, 0, At.BODY, "entity.do-01.rift_storm", .82, .87),
        cue(0, 0, 50, At.MARK, "entity.do-01.lock", .93, .89), cue(1, 0, 0, At.MARK, "colossus.buckle", .64, .84),
        cue(1, 0, 0, At.MARK, "entity.do-01.shale", .77, .76), cue(1, 0, 13, At.MID, "entity.do-01.shale", .84, .95),
        cue(1, 0, 25, At.END, "entity.do-01.shale", .73, 1.13), cue(1, 0, 34, At.END, "entity.do-01.impact", .70, .82)),
    C11(4, 11, cue(0, 0, 0, At.BODY, "entity.do-01.boundary_erasure", .74, 1.08),
        cue(0, 0, 29, At.EAR, "entity.do-01.hush", .69, 1), cue(0, 0, 48, At.EAR, "entity.do-01.lock", .55, 1.26),
        cue(0, 0, 62, At.HIGH, "entity.do-02.blade", .52, .78), cue(1, 0, 0, At.EAR, "entity.do-01.sentence", .67, .95),
        cue(1, 0, 0, At.MARK, "colossus.bedrock", .62, .93), cue(1, 0, 2, At.BODY, "entity.do-02.blade", .35, .92));

    enum At {
        BODY,
        MARK,
        MID,
        END,
        HIGH,
        EAR
    }

    @Desugar
    record Cue(int stage, int zone, int delay, At at, String key, float gain, float pitch) {}

    final int boss, skill;
    final Cue[] cues;
    private static final TechniqueScore[] ALL = values();

    TechniqueScore(int boss, int skill, Cue... cues) {
        this.boss = boss;
        this.skill = skill;
        this.cues = cues;
    }

    private static Cue cue(int stage, int zone, int delay, At at, String key, double gain, double pitch) {
        return new Cue(stage, zone, delay, at, key, (float) gain, (float) pitch);
    }

    /** The body and floor use this same clock. Client ticks can keep running during a server stall. */
    int at(Cue cue) {
        int zone = cue.zone();
        boolean warning = cue.stage() == 0;
        int edge = switch (this) {
            case F1, F3, F11 -> warning ? 0 : FoundryClock.contact(skill, 0);
            case H2 -> HiveClock.contact(skill, zone == 0 ? 0 : 1) - (warning ? HiveClock.WARNING : 0);
            case K3 -> warning ? 0 : RoyalGravity.contact(zone / 4);
            case K11 -> warning ? RoyalGravity.warning(zone / 4) : RoyalGravity.verdict(zone / 4);
            case M4 -> warning ? 0 : ObserverClock.WOUND;
            case C4, C11 -> warning ? 0 : CourtClock.contact(skill, 0);
        };
        return edge + cue.delay();
    }

    /** Initial tracking receives the current edge with its remaining time, not the original duration. */
    int elapsed(int stage, int zone, int duration) {
        int full = switch (this) {
            case F1, F11 -> stage == 0 ? FoundryClock.contact(skill, 0) : 10;
            case F3 -> stage == 0 ? FoundryClock.contact(skill, 0) : FoundryClock.CHARGE_STEPS + 1;
            case H2 -> stage == 0 ? HiveClock.WARNING : 10;
            case K3 -> stage == 0 ? RoyalGravity.FIRST : 0;
            case K11 -> stage == 0 && zone <= 8 ? RoyalGravity.verdict(0) : 0;
            case M4 -> stage == 0 ? ObserverClock.WOUND : ObserverClock.end(skill) - ObserverClock.WOUND;
            case C4, C11 -> CourtClock.end(skill) - (stage == 0 ? 0 : CourtClock.contact(skill, 0));
        };
        return Math.max(0, full - duration);
    }

    static TechniqueScore select(int boss, int skill) {
        for (TechniqueScore track : ALL) if (track.boss == boss && track.skill == skill) return track;
        return null;
    }
}
