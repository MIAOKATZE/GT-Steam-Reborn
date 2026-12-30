// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;

/**
 * A locked edge survives until contact. Inside it a moving gauge shows the beat, then leaves room for the next swing.
 */
enum SquadMark {

    BLADE(0xDB9861, 0xFFF2C1),
    PLATE(0x81ACDB, 0xEFFBFF),
    EMBER(0xE56738, 0xFFE58B),
    THORN(0x9ABC65, 0xFCE5A2),
    PULSE(0xC59368, 0xFFE7B0),
    NEEDLE(0xC9779A, 0xFFE6F1),
    ARC(0x6BACC9, 0xCAFEFF),
    TIDE(0xA895D6, 0xF4E6FF),
    MEND(0x51B78D, 0xBEFFCA);

    static final int LIMIT = 1020;
    final int edge, light;

    SquadMark(int edge, int light) {
        this.edge = edge;
        this.light = light;
    }

    static SquadMark forAttack(EchoKind kind, CombatGeometry area, boolean projectile) {
        if (projectile) return ARC;
        if (kind == null) return BLADE;
        return switch (kind.canonical()) {
            case DR11 -> area.shape == CombatGeometry.CHAIN ? MEND : TIDE;
            case DI10, DR09 -> PLATE;
            case DR12, DR03 -> EMBER;
            case DI07, DR04, DR17, DR18 -> THORN;
            case DI13, DR20 -> PULSE;
            case DI08, DI05, DR15 -> NEEDLE;
            case DI11, DR14 -> ARC;
            case DI12, DI01 -> TIDE;
            default -> BLADE;
        };
    }

    void paint(BossFieldMesh m, CombatGeometry g, boolean lane, boolean cone, boolean warning, int n, double t,
        double heat, double burst) {
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double lip = Math.min(.17, .075 / width);
        double contrast = warning ? .64 + .25 * heat : .48;
        boolean inside = lane || g.inner > 0;
        if (this != MEND) {
            for (int i = 0; i < n; i++) {
                double a = i / (double) n, b = (i + 1.) / n;
                m.band(a, b, 0, 1, 0x170F17, warning ? .24 : .12);
                m.band(a, b, 1 - lip, 1, edge, contrast);
                if (inside) m.band(a, b, 0, lip, edge, contrast);
            }
            if (lane || cone) {
                double cap = Math.min(.07, .07 / Math.max(1, Math.hypot(g.tx - g.x, g.tz - g.z)));
                m.band(0, cap, 0, 1, edge, contrast);
                m.band(1 - cap, 1, 0, 1, edge, contrast);
            }
        }
        m.solid = m.size;
        if (lane) {
            // One seam between the caster and patient. The only green mark has no danger outline.
            double stop = warning ? t : 1;
            for (int i = 0; i < n; i++) {
                double u = i / (double) n;
                if (this == MEND) {
                    double p = (u + t * .6) % 1;
                    double h = warning ? .32 : .32 + .44 * burst * u;
                    m.strip(u, u + .96 / n, .31, .69, h, h, edge, .5, .5);
                    m.strip(p, Math.min(1, p + .46 / n), .12, .88, h + .02, h + .02, light, .92, .92);
                } else if (warning) {
                    if (stop < u) break;
                    double end = Math.min(stop, u + .8 / n);
                    m.point(u, .27, .04, edge, .45);
                    m.point(u, .73, .04, edge, .45);
                    m.point(end, .5, .05, light, .6 + heat * .36);
                } else {
                    double spread = this == NEEDLE ? .07 : this == THORN ? .38 : .2;
                    double bias = this == THORN ? (i % 2 == 0 ? -.11 : .11) : 0;
                    double h = this == PLATE ? .64 : this == ARC ? .33 : .18;
                    m.strip(u, u + 1. / n, .5 - spread + bias, .5 + spread + bias, .055, .055, edge, .33, .65);
                    m.strip(u, u + .98 / n, .5, .5 + bias, .06, .09 + h * burst, light, .85, .08);
                }
            }
            return;
        }
        // Never move the outer rim or put the contracting tide inside an annulus's safe centre.
        boolean pull = this == TIDE && (g.inner == 0 || g.inner < 3);
        double front = warning ? .25 + .64 * t : .08 + .83 * Math.sqrt(t);
        if (pull) front = 1 - front;
        for (int i = 0; i < n; i++) {
            double u = i / (double) n, v = (i + 1.) / n;
            if (warning) {
                m.band(u, v, front - .035, front + .035, edge, .30 + .46 * heat);
                if ((i & 1) == 0) {
                    m.point(u, .96, .06, edge, .73);
                    m.point(v, .96, .06, edge, .73);
                    m.point((u + v) * .5, .84 - t * .12, .06, light, .68 + heat * .32);
                }
            } else if (this == PULSE || this == TIDE) {
                m.strip(u, v, front - .065, front + .065, .08, .09 + burst * .26, light, .84, .16);
                if (this == PULSE && front > .26) m.band(u, v, front - .24, front - .21, edge, .68);
            } else if (this == BLADE || this == PLATE) {
                double cut = cone ? Math.max(0, 1 - Math.abs(u - t) * 3) : burst;
                double h = this == PLATE ? .7 + .16 * Math.cos(i * 1.7) : .38 - u * .19;
                m.strip(u, v, .6, .96, .06, .09 + cut * h, edge, .08, .58 * cut);
                m.strip(u, v, .94, .995, .09 + cut * h, .10 + cut * h, light, .85 * cut, .47 * cut);
            } else {
                double hard = (i * 7 % 13) / 13.;
                double h = this == EMBER ? 1.1 : this == THORN ? .83 : .58;
                double base = .24 + hard * .56;
                m.point(u, base, .05, edge, .6);
                m.point(v, base + .13, .05, light, .87);
                m.point(v, .95, .08 + h * burst * (.32 + hard * .68), edge, this == EMBER ? .04 : .41);
            }
        }
    }
}
