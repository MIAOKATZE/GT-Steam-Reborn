// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;

/**
 * One server strike, including its own countdown. Coordinates are longitudinal / lateral for lanes and
 * angular / radial otherwise. Both axes run from zero to one, including on the king's rounded perimeter.
 * A reusable triangle buffer keeps world lookups and animation math outside the GL draw calls.
 */
final class BossFieldMesh {

    enum Style {

        FOUNDRY(0x38251F, 0xE97431, 0xFFD78A),
        HIVE(0x32283D, 0xE99750, 0xFFE5A4),
        ROYAL(0x6624AC, 0xBA73FF, 0xFFDA71),
        MIRROR(0x191821, 0xB1A4A0, 0xFFF8E8),
        COURT(0x10292D, 0xCAA367, 0xCCF8F4);

        final int base, edge, light;

        Style(int base, int edge, int light) {
            this.base = base;
            this.edge = edge;
            this.light = light;
        }
    }

    interface Ground {

        /** Highest loaded support up to two blocks above the supplied reference height. */
        double floor(double x, double y, double z);
    }

    static final int LIMIT = 2304, COMPACT_LIMIT = 480;
    private static final double TAU = Math.PI * 2;
    private static final int KEYLINE = 0x160F1C;
    final double[] x = new double[LIMIT], y = new double[LIMIT], z = new double[LIMIT];
    final int[] rgb = new int[LIMIT];
    final float[] alpha = new float[LIMIT];
    int size, fill, solid;
    int shellStart, shellEnd;
    private final Ground ground;
    private CombatGeometry g;
    private Style style;
    private boolean lane, cone, domain, warning, compact, throne;
    private int skill, segments, beat, slot, rotation;
    private double hx, hz, angle, ux, uz, length, age, t, fade, heat, burst;
    private double eyeX, eyeY, eyeZ;
    private double refuge;

    BossFieldMesh(Ground ground) {
        this.ground = ground;
    }

    /** Four field slots per beat. Only the first beat of each pair can catch a new player. */
    static boolean throneSlam(Style style, int skill, int sequence) {
        return style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE && (sequence & 4) != 0;
    }

    void build(Style style, CombatGeometry area, int skill, int stage, double age, int duration, boolean compact,
        double halfX, double halfZ) {
        build(style, area, skill, stage, age, duration, compact, halfX, halfZ, 0, 1);
    }

    void build(Style style, CombatGeometry area, int skill, int stage, double age, int duration, boolean compact,
        double halfX, double halfZ, int sequence, int phase) {
        beat = (sequence & 31) / 4;
        slot = sequence & 3;
        rotation = phase == 4 ? -1 : 1;
        begin(style, area, skill, stage, age, duration, compact, halfX, halfZ);
        if (g.radius <= 0 || g.inner >= g.radius && !lane || fade <= 0) return;
        if (style == Style.COURT) {
            fracture(sequence & 31, duration);
            clipSurface(1);
            return;
        }
        if (style == Style.MIRROR) {
            mirror(sequence & 31);
            clipSurface(5);
            return;
        }
        if (style == Style.HIVE) {
            brood(sequence);
            return;
        }
        if (style == Style.FOUNDRY) {
            forge(sequence & 31);
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_VERDICT
            && (lane || g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING)) {
            verdict();
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_EDICT && lane) {
            edict();
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_ORBIT
            && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING)) {
            orbit();
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_SEAL && lane) {
            sealCut();
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_SWEEP
            && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING)) {
            boundary(0x83BFB4);
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_SHOCK
            && (domain || g.shape == CombatGeometry.RING)) {
            domainMarks();
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_CROWN && g.shape == CombatGeometry.POINT) {
            meteorFloor(EntitySilentKing.METEOR_IMPACT_TICKS - duration + age);
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_PULSE
            && (g.shape == CombatGeometry.RING || g.shape == CombatGeometry.CIRCLE)) {
            silence(age + RoyalSilence.LISTEN - duration);
            solid = size;
            return;
        }
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_ECHO
            && (g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING)) {
            crushFloor(warning ? RoyalCrush.pressure(RoyalCrush.LOAD + age - duration) : Math.max(0, 1 - age / 3));
            solid = size;
            return;
        }
        if (throne) {
            if (g.inner > 0) return;
            if (!warning) fade = Math.max(0, 1 - age / 2);
            if (fade == 0) return;
            throneRim(warning ? Math.max(0, 1 - (duration - age) / ArenaSurface.DRIFT) : 1);
            solid = size;
            return;
        }
        floorMarks();
        if (!compact && !lane && !cone && !domain && g.inner == 0) strikeSeal();
        solid = size;
        crown();
    }

    /** The squad uses the same footprint, clipping and camera attenuation, without a boss shader. */
    void squad(SquadMark mark, CombatGeometry area, int stage, double age, int duration, boolean compact) {
        begin(null, area, 0, stage, age, duration, compact, 0, 0);
        if (area.radius <= 0 || area.inner >= area.radius && !lane || fade <= 0) return;
        segments = lane || cone ? compact ? 6 : 14 : compact ? 16 : 32;
        refuge = lane ? 0 : innerChord();
        if (refuge >= 1) return;
        mark.paint(this, area, lane, cone, warning, segments, t, heat, burst);
        clipSurface(1);
    }

    private void begin(Style style, CombatGeometry area, int skill, int stage, double age, int duration,
        boolean compact, double halfX, double halfZ) {
        this.style = style;
        this.g = area;
        this.skill = skill;
        this.compact = compact;
        this.age = age;
        size = fill = solid = shellStart = shellEnd = 0;
        warning = stage == 0;
        lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        cone = g.shape == CombatGeometry.CONE;
        domain = style == Style.ROYAL && skill == 4 && g.shape == CombatGeometry.CIRCLE;
        throne = style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE && !lane && !cone;
        hx = halfX;
        hz = halfZ;
        t = Math.min(1, Math.max(0, age / Math.max(1, duration)));
        fade = warning ? 1 : 1 - t;
        // Staggered hazards brighten on the last ten ticks of their own clock, never the entity's next cast.
        heat = warning ? Math.min(1, Math.max(0, 1 - (duration - age) / 10)) : fade;
        burst = warning ? 0 : Math.sin(Math.PI * Math.sqrt(t));
        angle = Math.atan2(g.tz - g.z, g.tx - g.x);
        length = Math.hypot(g.tx - g.x, g.tz - g.z);
        ux = Math.cos(angle);
        uz = Math.sin(angle);
        segments = compact ? 16 : lane || cone ? 32 : 48;
    }

    /** Return the first drawable vertex. Leave the additive strike and wood splinters on their own clock. */
    int releaseFloor(double age) {
        if (throne || age >= 3) return solid;
        float strength = (float) (1 - age / 3);
        for (int i = 0; i < solid; i++) alpha[i] *= strength;
        return 0;
    }

    private double floor(double px, double pz) {
        double top = ground.floor(px, g.y, pz);
        // V3 terraces rise two blocks. Only a column continuing above that surface would pull the
        // neighbouring strip up the wall. An unloaded column also returns the rising probe ceiling.
        if ((style == Style.ROYAL || style == Style.FOUNDRY || style == Style.MIRROR) && top > g.y + 1
            && ground.floor(px, g.y + 1, pz) > top) return g.y;
        return top;
    }

    void point(double u, double v, double h, int color, double opacity) {
        double px, pz;
        if (lane) {
            double w = (v * 2 - 1) * g.radius;
            px = g.x + (g.tx - g.x) * u - uz * w;
            pz = g.z + (g.tz - g.z) * u + ux * w;
        } else {
            double a = cone ? angle + (u - .5) * Math.PI / 2 : u * TAU;
            // Map the entire squad band away from the safe inner circle, including the midpoints of its chords.
            if (style == null) v += (1 - v) * refuge;
            double r = g.inner + (g.radius - g.inner) * v;
            // One extra interval per quadrant joins the curved corners with a straight edge.
            int corner = 0;
            if (domain) {
                double quadrant = (u - Math.floor(u)) * 4;
                corner = (int) quadrant;
                double turn = Math.min(1, (quadrant - corner) * (segments + 4) / segments);
                a = (corner + turn) * Math.PI / 2;
            }
            double dx = Math.cos(a), dz = Math.sin(a);
            px = g.x + dx * r;
            pz = g.z + dz * r;
            if (domain) {
                px += (corner == 0 || corner == 3 ? hx : -hx) * v;
                pz += (corner < 2 ? hz : -hz) * v;
            }
        }
        x[size] = px;
        double support = floor(px, pz);
        y[size] = support + .105 + h;
        z[size] = pz;
        rgb[size] = color;
        // Airborne triangles use additive blending. Keep low seams sharp but let nearby fins recede
        // before their overlapping faces wash out the footprint or the player's view.
        if (solid != 0 && h > .12) {
            double near = airVisibility(px, y[size], pz, Math.min(1.4, h));
            opacity *= 1 - Math.min(1, (h - .12) * 2.5) * (.79 - .64 * near);
        }
        boolean clipped = (style == null || style == Style.HIVE || style == Style.COURT) && Math.abs(support - g.y) > 1
            || style == Style.MIRROR && Math.abs(support - g.y) > 5;
        alpha[size++] = clipped ? -1 : (float) Math.min(1, opacity * fade);
    }

    private void copy(int i) {
        x[size] = x[i];
        y[size] = y[i];
        z[size] = z[i];
        rgb[size] = rgb[i];
        alpha[size++] = alpha[i];
    }

    void strip(double a, double b, double v0, double v1, double h0, double h1, int color, double low, double high) {
        int i = size;
        point(a, v0, h0, color, low);
        point(b, v0, h0, color, low);
        point(b, v1, h1, color, high);
        copy(i);
        copy(i + 2);
        point(a, v1, h1, color, high);
    }

    void band(double a, double b, double v0, double v1, int color, double opacity) {
        strip(a, b, v0, v1, .025, .025, color, opacity, opacity);
    }

    private void tooth(double a, double b, double v, double tip, double h, int color, double intensity) {
        point(a, v, .055, color, intensity);
        point(b, v, .055, color, intensity);
        point((a + b) * .5, tip, h, style.light, intensity * .88);
    }

    /** The two grips share a footprint. Only the catch paints a rim. Flecks and dust use ordinary alpha. */
    void gravity(CombatGeometry area, int sequence, int stage, double clock, int duration, boolean compact,
        int particles) {
        boolean slam = throneSlam(Style.ROYAL, EntitySilentKing.SKILL_THRONE, sequence);
        boolean second = (sequence & 8) != 0;
        if (slam) {
            size = fill = solid = shellStart = shellEnd = 0;
            style = Style.ROYAL;
            throne = true;
        } else build(Style.ROYAL, area, EntitySilentKing.SKILL_THRONE, stage, clock, duration, compact, 0, 0);
        if (particles >= 2 || area.inner > 0 || stage > 1 || slam && stage == 0) return;
        int count = (compact ? 24 : second ? 112 : 88) >> particles;
        double elapsed = stage == 0 ? clock - duration : clock;
        if (elapsed < -14 || elapsed >= (slam ? 10 : RoyalGravity.HOLD + 4)) return;
        fade = 1;
        g = area;
        // Interleave broad curled leaves with thin chips. The seed is independent of camera, frame rate and LOD.
        for (int i = 0; i < count; i++) {
            int key = (i + 191) * 0x6B43A9B5;
            double a = i * 2.39996322973 + ((key >>> 24) - 128) / 370D;
            double dx = Math.cos(a), dz = Math.sin(a);
            double r = (key & 255) / 255D, u = (key >>> 8 & 255) / 255D, w = (key >>> 16 & 255) / 255D;
            if (slam) pressure(elapsed, dx, dz, r, u, w);
            else leaf(elapsed, dx, dz, r, u, w, second, (i & 3) == 0);
        }
    }

    /** Light material lifts before the boards. Momentum carries it past the grip, then it hangs on the same beat. */
    private void leaf(double time, double dx, double dz, double r, double u, double w, boolean second, boolean broad) {
        double begin = -14 + 10 * w, end = RoyalGravity.HOLD + u * .6;
        if (time <= begin || time >= end + 3) return;
        double lift = Math.min(1, (time - begin) / (6 + 3 * r - begin));
        double rise = lift * lift * (3 - 2 * lift);
        double fall = Math.min(1, Math.max(0, (time - RoyalGravity.FALL) / (end - RoyalGravity.FALL)));
        double radial = g.radius * (.45 + .52 * r) - .31 * rise * (1 - fall);
        double sweep = .21 * Math.sin(6 * u + rise * 3) * rise;
        double px = g.x + dx * radial - dz * sweep, pz = g.z + dz * radial + dx * sweep;
        double height = (.42 + u * u * (second ? 5.1 : 3.96)) * rise * (1 - fall * fall);
        double hop = Math.max(0, (time - end) / 3);
        double py = floor(px, pz) + .05 + height + .34 * hop * (1 - hop) + .049 * Math.sin(8 * w + time * .32) * rise;
        double alpha = Math.min(1, lift * 6) * (1 - hop) * airVisibility(px, py, pz, 1.25, 2.9);
        if (alpha < .01) return;
        double turn = 8 * r + 6 * rise + fall * 5 + Math.sin(.23 * time + w * 4) * .46;
        double width = broad ? .027 + .046 * w : .009 + .016 * w;
        double ex = width * Math.cos(turn), ez = width * Math.sin(turn);
        double trailing = .22 * (4 * lift * (1 - lift) - 2.2 * fall * (1 - hop)) * u;
        double ey = width * Math.sin(turn * 1.73);
        int color = broad ? w > .55 ? 0xF4B95C : 0xB56F37 : 0xF4DAB1;
        int first = size;
        air(px - ex, py - ey, pz - ez, color, alpha * .82);
        air(px + ez * .5, py + width * .39, pz - ex * .5, color, alpha * .95);
        air(px + ex, py + ey, pz + ez, color, alpha * .78);
        copy(first);
        copy(first + 2);
        air(px - ez * .5, py - width * .39 - trailing, pz + ex * .5, color, alpha * .12);
    }

    /** Palm contact sends separated fans of dust along the boards. Leave the next warning legible. */
    private void pressure(double time, double dx, double dz, double r, double u, double w) {
        double progress = (time - w * .85) / (5.1 + 4 * u);
        if (progress <= 0 || progress >= 1) return;
        double radius = g.radius * (.41 + .41 * r) + progress * (1.7 + 1.65 * w);
        double px = g.x + dx * radius, pz = g.z + dz * radius;
        dust(px, floor(px, pz) + .045, pz, dx, dz, progress, u, w);
    }

    private void dust(double px, double py, double pz, double dx, double dz, double progress, double u, double w) {
        double arc = 4 * progress * (1 - progress);
        double alpha = arc * (1 - progress) * airVisibility(px, py, pz, .95, 2.35);
        if (alpha < .01) return;
        double spread = (.19 + .46 * u) * (1 + progress), h = (.18 + .64 * w) * arc;
        int first = size;
        air(px - dz * spread, py, pz + dx * spread, 0xA77B53, 0);
        air(px, py + .075, pz, 0xD8B17E, alpha * .59);
        air(px + dx * .22, py + h, pz + dz * .22, 0xDFBD8E, 0);
        copy(first + 2);
        copy(first + 1);
        air(px + dz * spread, py, pz - dx * spread, 0xA77B53, 0);
        // A fast grazing edge, a few fingers above the floor.
        air(px, py + .043, pz, 0xF3CA8F, alpha * .73);
        air(px - dx * .56, py + .064, pz - dz * .56, 0xB87342, 0);
        air(px + dx * .34, py + .067, pz + dz * .34, 0xF3CA8F, alpha * .18);
    }

    private double innerChord() {
        return g.inner * (1 / Math.cos(Math.PI / segments) - 1) / (g.radius - g.inner);
    }

    // Eight cuts turn through the end-grain. The outer frame leaves a broad circular opening.
    private static final double[] STAMP = { .12, .14, .12, .82, .63, .82, .82, .63, .82, .14, .36, .14, .36, .57, .58,
        .57, .58, .36 };
    private static final double[] CORNER = { .15, .94, .61, .94, .94, .61, .94, .15, .72, .15, .72, .48, .48, .72, .15,
        .72, .15, .94 };

    /** The four petals land in succession. The whole sign comes down flat on the last beat. */
    private void verdict() {
        if (!warning && age >= 5) return;
        boundary(0x9C7663);
        boolean finalBeat = beat == 4;
        double strike = warning ? Math.min(1, (1 - heat) * 3) : 0;
        double weight = warning ? .64 + .36 * heat : 1 - age / 5;
        if (lane) {
            // Opposed bevels point down the real cut. Leave the centre clear for the stamp.
            double gap = finalBeat ? .34 * strike : .08;
            for (int i = 0; i < segments; i++) {
                if (Math.abs((i + .5) / segments - .5) < .055) continue;
                double a = (i + .08) / segments, b = (i + .92) / segments;
                double tip = i < segments / 2 ? b : a;
                for (int sign = -1; sign <= 1; sign += 2) {
                    double edge = .5 + sign * gap;
                    double back = tip == b ? a : b;
                    point(back, edge + sign * .14, -.04, 0x522832, .25 * weight);
                    point(back, edge, -.04, 0x72918B, .62 * weight);
                    point(tip, edge, .02 + .23 * strike, 0xD5A15E, .91 * weight);
                    if (finalBeat) {
                        point(tip, edge, .02 + .23 * strike, 0xC9854C, .94 * weight);
                        point(back, edge, -.04, KEYLINE, .49 * weight);
                        point(tip, .5, -.04, KEYLINE, .17 * weight);
                    }
                }
            }
            return;
        }
        boolean outer = g.inner > 0;
        double[] glyph = outer ? CORNER : STAMP;
        double extent = (outer ? Math.min(.78 * g.radius, g.inner + 5.6) : .87 * g.radius) * (1 - .1 * strike);
        double lift = warning ? (finalBeat ? .78 : .31) * strike * Math.min(1, t * 4) : 0;
        for (int q = finalBeat ? 0 : beat; q <= (finalBeat ? 3 : beat); q++) {
            for (int i = 0; i < 16; i += 2) {
                double x0 = glyph[i], z0 = glyph[i + 1], x1 = glyph[i + 2], z1 = glyph[i + 3];
                double angle = Math.atan2(z1 - z0, x1 - x0);
                double dx = Math.cos(angle), dz = Math.sin(angle);
                int face = i == 4 ? 0xE5B675 : i < 8 ? 0xC48B50 : outer ? 0x8AA59C : 0xA7553E;
                // A broad dark emboss, a cut shoulder and the raised inlay collapse to one print.
                for (int layer = compact ? 2 : 0; layer < 3; layer++) {
                    double width = layer == 0 ? .092 : layer == 1 ? .074 : compact ? .067 : .046;
                    double h = layer == 0 ? -.039 : layer == 1 ? .72 * lift - .022 : lift + .012;
                    int color = layer == 0 ? KEYLINE : layer == 1 ? 0x692C31 : face;
                    int start = size;
                    double ex = dx * .038, ez = dz * .038;
                    double nx = -dz * width, nz = dx * width;
                    printCorner(q, x0 - ex - nx, z0 - ez - nz, extent, h, color, weight * .82);
                    printCorner(q, x1 + ex - nx, z1 + ez - nz, extent, h, color, weight);
                    printCorner(q, x1 + ex + nx, z1 + ez + nz, extent, h, color, weight * .77);
                    copy(start);
                    copy(start + 2);
                    printCorner(q, x0 - ex + nx, z0 - ez + nz, extent, h, color, weight * .58);
                }
            }
        }
    }

    private void printCorner(int quadrant, double x, double z, double extent, double h, int color, double alpha) {
        // Keep even the straight chords between corners on the hazardous side of the inner edge.
        double r = Math.min(g.radius, Math.max(g.inner * 1.11, extent * Math.hypot(x, z)));
        point(quadrant * .25 + Math.atan2(z, x) / TAU, (r - g.inner) / (g.radius - g.inner), h, color, alpha);
    }

    /** Two banks of buttressed panels. The leading faces stop at the exact sides of the 2.2-block aisle. */
    private void edict() {
        if (!warning && age >= 3) return;
        boundary(0x80A9A3);
        double edge = slot == 0 ? 1 : 0, side = slot == 0 ? -1 : 1;
        double open = warning ? 1 - .43 * heat - .57 * Math.pow(heat, 4) : 0;
        double lift = warning ? Math.min(1, Math.min(t * 5, (1 - heat) * 6)) : 0;
        double fadeOut = warning ? 1 : 1 - age / 3;
        for (int i = 0; i < segments; i++) {
            double a = (i + .025) / segments, b = (i + .975) / segments;
            boolean pier = (i & 1) == 0;
            double v = edge + side * (.001 + open * (pier ? .141 : .122));
            double depth = side * (.002 + .025 * lift);
            double u = (a + b) * .5, w = (v * 2 - 1) * g.radius;
            double px = g.x + (g.tx - g.x) * u - uz * w, pz = g.z + (g.tz - g.z) * u + ux * w;
            double near = airVisibility(px, g.y + 1.3, pz, .9, 3.6);
            double high = -.036 + lift * (pier ? 1.91 : 1.56) * (.37 + .63 * near);
            double alpha = fadeOut * (.41 + .59 * near);
            // Each panel is darkest at the skirting. Fade the upper face through to the court.
            strip(a, b, v, v + depth, -.043, high, pier ? 0x50242F : 0x425A5B, .77 * alpha, .045 * alpha);
            if (!compact) {
                double post = (b - a) * .073;
                strip(a, a + post, v, v + depth, -.041, high, 0xCCA266, .9 * alpha, .27 * alpha);
                strip(b - post, b, v, v + depth, -.041, high, 0xA87445, .83 * alpha, .14 * alpha);
                strip(a, b, v + depth, v + 1.8 * depth, high, high - .026 * lift, 0x7DA69C, .32 * alpha, 0);
                strip(
                    a + post,
                    b - post,
                    v + depth * .22,
                    v + depth * .27,
                    high * .22,
                    high * .27,
                    0xB88859,
                    .64 * alpha,
                    .27 * alpha);
            }
            strip(a, b, v + .56 * depth, v, .03 + .35 * lift, -.027, 0xBD884F, .08 * alpha, .82 * fadeOut);
        }
    }

    /** A low serrated arc scuffs the floor in the same sense as the crown. */
    private void orbit() {
        if (!warning && age >= 6) return;
        boundary(0x8DBCC1);
        double turn = rotation * (beat + (warning ? t - 1 : age / 10)) * .25;
        double radius = g.inner == 0 ? .84 : .48;
        for (int i = 0; i < segments; i++) {
            double a = turn + rotation * i / (double) segments, b = a + rotation * .94 / segments;
            double blade = (i % (segments / 4) + 1D) / (segments / 4);
            strip(a, b, radius - .18 * blade, radius, -.043, -.043, KEYLINE, .05, .85 * blade);
            point(a, radius, -.025, 0x6E9696, .12);
            point(b, radius, -.025, 0xD5C38C, blade);
            point(b, radius - .14 * blade, .22 * blade, 0xE8C78D, blade * .94);
        }
    }

    /** The first groove survives only as the crossbar of the second impression, never as a second warning. */
    private void sealCut() {
        if (!warning && age >= 8) return;
        boundary(0xC8866A);
        double gap = warning ? .24 * (1 - t) + .025 : .083 * (1 - age / 8);
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, .5 - gap, .5 + gap, -.045, -.045, KEYLINE, warning ? .49 : .98, .89);
            strip(a, b, .5 + gap, .53 + gap, -.035, .027, 0xD59C6F, .96, .25);
        }
        if (warning || age >= 5) return;
        double u = Math.min(.33, 1.44 / Math.max(1, length)), v = Math.min(.45, .72 / g.radius);
        int edge = 0xB05032;
        strip(.5 - u, .5 + u, .5 - v, .5 + v, .032, .032, KEYLINE, .68, .87);
        for (int i = -1; i <= 1; i += 2) {
            double x0 = .5 + i * u, z0 = .5 + i * v;
            strip(.5 - u, .5 + u, z0, z0 - i * .16 * v, .05, .05, edge, .95, .9);
            strip(x0, x0 - i * .16 * u, .5 - v, .5 + v, .05, .05, edge, .95, .9);
        }
        if (beat == 1) strip(.5 - .18 * u, .5 + .18 * u, .05, .95, .06, .06, 0xE5B579, .76, .76);
    }

    /** All moving cues remain inside an immobile, alpha-blended footprint. */
    private void boundary(int color) {
        if (!warning) return;
        double inner = lane ? 0 : innerChord();
        double lip = Math.min(.08, .16 / (lane ? 2 * g.radius : g.radius - g.inner));
        if (inner + 2 * lip >= 1) return;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, inner, 1, -.078, -.078, KEYLINE, .12 + .16 * heat, .18 + .13 * heat);
            int edge = i % (segments / 4) + 1 <= t * (segments / 4) ? 0xF1D29F : color;
            strip(a, b, 1 - lip, 1, -.061, -.061, edge, .35, .95);
            if (lane || g.inner > 0) strip(a, b, inner, inner + lip, -.061, -.061, edge, .95, .35);
        }
    }

    /** Loose flakes stretch into one-way threads. Preserve the heading of the landed beat for its slide. */
    void traction(int direction, int particles) {
        if (!warning && age >= 6) return;
        double[] axis = RoyalSkillVisual.direction(direction);
        double dx = axis[0], dy = axis[1], dz = axis[2];
        if (warning) arrows(axis);
        if (particles >= 2) return;
        int count = (compact ? 20 : 72) >> particles;
        for (int i = 0; i < count; i++) {
            double a = i * 2.39996323;
            double u = (i * .41421356 + age * (warning ? .058 : .16)) % 1;
            double r = g.inner + (g.radius - g.inner) * (.13 + .7 * ((i * .6180339) % 1));
            double reach = warning ? .23 + 1.1 * heat : 1.8;
            double px = g.x + Math.cos(a) * r + dx * (2 * u - 1);
            double pz = g.z + Math.sin(a) * r + dz * (2 * u - 1);
            if (!g.contains(px, g.y, pz) || !g.contains(px - dx * reach, g.y, pz - dz * reach)) continue;
            double y = floor(px, pz) + .15 + dy * reach + .52 * u;
            double alpha = 3.6 * u * (1 - u) * airVisibility(px, y, pz, .9, 2.4);
            air(px, y, pz, 0xE9C48A, alpha);
            air(px + .06 * (dz + dy), y - .06, pz - .06 * dx, 0xB78A5F, alpha);
            air(px - dx * reach, y - dy * reach, pz - dz * reach, 0x6B9998, 0);
        }
    }

    /** Straight bars across the four faces of the dais. The return stroke orders the outer ranks inward. */
    private void domainMarks() {
        int steps = domain ? segments + 4 : segments;
        double inner = innerChord(), lip = domain ? .04 : .019;
        if (inner + 2 * lip >= 1 || !warning && age >= 5) return;
        double crease = warning ? .97 - .26 * t
            : domain ? .69 + .25 * Math.min(1, age / 4) : .65 - .44 * Math.min(1, age / 4);
        for (int i = 0; i < steps; i++) {
            double a = i / (double) steps, b = (i + 1D) / steps;
            if (warning) {
                strip(a, b, inner, 1, -.078, -.078, 0x26192E, .13, .28);
                strip(a, b, 1 - lip, 1, -.058, -.058, 0xEEBE71, .35, .98);
                if (!domain) strip(a, b, inner, inner + lip, -.058, -.058, 0xEEBE71, .98, .35);
            }
            boolean axis = domain ? (i + 1) % (steps / 4) == 0 : i % (steps / 4) == 0;
            double target = Math.max(inner, crease - (axis ? .19 : .08));
            if (axis) strip(a, b, target, crease, -.052, .08, 0xD69D59, .1, .95);
            else if ((i & 1) == 0) tooth(a, b, crease, target, .02, 0xA6785A, .79);
        }
    }

    /** The broken tracking marks close on lock. The growing umbra stays inside the actual strike radius. */
    private void meteorFloor(double clock) {
        boolean tracking = clock < EntitySilentKing.METEOR_TRACKING_TICKS;
        double fall = 1 - RoyalSkillVisual.meteorHeight(clock) / 32;
        double shadow = .09 + .84 * fall;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            if (warning) {
                strip(a, b, 0, shadow, -.08, -.08, 0x1F1421, .34 + .55 * fall, 0);
                strip(a, b, .86, 1, -.073, -.073, KEYLINE, 0, .91);
                strip(
                    a,
                    tracking ? a + (b - a) * .64 : b,
                    .977,
                    1,
                    -.064,
                    -.064,
                    tracking ? 0xBA8877 : 0xF2A36A,
                    .62,
                    .95);
                if (!tracking && i % 3 == 0) tooth(a, b, .975, .85 - .11 * fall, .014, 0xCC724D, .74);
            } else {
                double rim = .57 + .055 * Math.cos(21 * i), edge = .84 + .06 * Math.sin(7 * i);
                strip(a, b, 0, rim, -.079, -.079, 0x160F14, .81, .51);
                strip(a, b, rim, edge, -.072, -.072, 0x352124, .95, 0);
                point(a, rim, -.063, KEYLINE, .84);
                point(a + .25 / segments, rim, -.063, 0xAE714B, .88);
                point(b, edge + .08, -.063, KEYLINE, .13);
            }
        }
    }

    void meteorFlight(double clock, int particles) {
        shellStart = shellEnd = 0;
        if (!warning || size == 0) return;
        double height = g.y + RoyalSkillVisual.meteorHeight(clock) + 2.3;
        fallingStone(height, clock);
        if (particles >= 2 || clock <= EntitySilentKing.METEOR_TRACKING_TICKS) return;
        // Chips start at the lifting collar, curl into the falling star and vanish into the trailing face.
        int count = (compact ? 8 : 44) >> particles;
        for (int i = 0; i < count; i++) {
            double seed = (i * .41421356) % 1;
            double u = (clock - EntitySilentKing.METEOR_TRACKING_TICKS - seed * 39) / (13 + seed * 4);
            if (u <= 0 || u >= 1) continue;
            double a = i * 2.39996323 + u * 1.2;
            double radius = g.radius * (.72 + .13 * seed) * (1 - .88 * u * u);
            double dx = Math.cos(a), dz = Math.sin(a), px = g.x + dx * radius, pz = g.z + dz * radius;
            double y = floor(px, pz) + .19;
            y += (height + 1 - y) * u * u;
            double opacity = 4 * u * (1 - u) * airVisibility(px, y, pz, .7);
            double span = .05 + seed * .12;
            air(px - dz * span, y, pz + dx * span, 0x59372A, opacity);
            air(px + dz * span, y, pz - dx * span, 0xCA8759, opacity);
            air(px - dx * span, y + .25 + .48 * u, pz - dz * span, 0xDBAD7A, .61 * opacity);
        }
    }

    /** Dark broken armour around a hot leading face. The wake grows only as the stone accelerates. */
    private void fallingStone(double height, double clock) {
        double opacity = airVisibility(g.x, height, g.z, 3.15);
        if (opacity <= 0) return;
        double speed = Math.max(
            0,
            (clock - EntitySilentKing.METEOR_WARNING_TICKS)
                / (EntitySilentKing.METEOR_IMPACT_TICKS - EntitySilentKing.METEOR_WARNING_TICKS));
        double turn = .020 * clock + .57 * speed * speed;
        int sides = compact ? 6 : 10;
        double step = TAU / sides;
        // Only the fully opaque casing can occlude the following slash. Keep the wake ahead of it.
        for (int pass = 0; pass < 3; pass++) {
            if (pass == 1 && opacity == 1) shellStart = size;
            for (int i = 0; i < sides; i++) {
                double a = turn + i * step, b = a + step;
                double ax = Math.cos(a), az = Math.sin(a), bx = Math.cos(b), bz = Math.sin(b);
                double dx = ax + bx, dz = az + bz;
                if (pass == 0) {
                    if (speed <= 0) continue;
                    double trail = (5.5 + (i * 7 % 5) * 1.9) * speed * speed;
                    air(g.x + 2.46 * ax, height, g.z + 2.46 * az, 0xF4A660, .70 * opacity * speed);
                    air(g.x + 2.57 * bx, height, g.z + 2.57 * bz, 0x9D4931, .42 * opacity * speed);
                    air(g.x + 1.73 * dx, height + 1 + trail, g.z + 1.73 * dz, 0x4E3542, 0);
                    continue;
                }
                boolean front = dx * (eyeX - g.x) + dz * (eyeZ - g.z) >= 0;
                if (front != (pass == 2)) continue;
                int j = (i + 1) % sides;
                double ra = (i & 1) == 0 ? 2.94 : 2.55, rb = 5.49 - ra;
                double highA = height + 1.15 + (i * 3 % 5) * .22, highB = height + 1.15 + (j * 3 % 5) * .22;
                double lowA = height - .72 - (i * 7 % 3) * .25, lowB = height - .72 - (j * 7 % 3) * .25;
                int roof = i % 3 == 0 ? 0x6D5356 : 0x453744;
                int face = (i & 1) == 0 ? 0x291E2A : 0x4B3033;
                int v = size;
                air(g.x - .42, height + 2.34, g.z + .17, 0x2B2130, opacity);
                air(g.x + .78 * ra * ax, highA, g.z + .78 * ra * az, roof, opacity);
                air(g.x + .78 * rb * bx, highB, g.z + .78 * rb * bz, roof, opacity);
                copy(v + 1);
                copy(v + 2);
                air(g.x + ra * ax, lowA, g.z + ra * az, face, opacity);
                copy(v + 2);
                copy(v + 5);
                air(g.x + rb * bx, lowB, g.z + rb * bz, face, opacity);
                // Narrow copper bevels terminate in a blunt, fractured sole rather than a pointed gem.
                copy(v + 5);
                copy(v + 8);
                air(g.x + 1.67 * ax, height - 1.94, g.z + 1.67 * az, 0xD46033, opacity);
                copy(v + 8);
                copy(v + 11);
                air(g.x + 1.67 * bx, height - 1.94, g.z + 1.67 * bz, 0x8F3F34, opacity);
                copy(v + 11);
                copy(v + 14);
                air(g.x, height - 2.3, g.z, 0xFFD28A, opacity);
                double lipX = g.x + ra * ax, lipZ = g.z + ra * az;
                air(lipX, lowA, lipZ, 0xFFC777, opacity);
                air(lipX + .17 * (bx - ax), lowA - .07, lipZ + .17 * (bz - az), 0xEB853C, opacity);
                air(g.x + ra * ax * .9, height + .47 + i % 3 * .41, g.z + ra * az * .9, 0xA96445, opacity);
                if (!compact && i % 5 == 2) {
                    // A hairline at each of two opposite ridges, just proud of the sloping rock face.
                    air(lipX + .018 * ax, lowA, lipZ + .018 * az, 0x935231, opacity);
                    air(g.x + .79 * ra * ax, highA, g.z + .79 * ra * az, 0x835237, opacity);
                    air(
                        g.x + .89 * ra * ax + .08 * bx,
                        (lowA + highA) * .5,
                        g.z + .89 * ra * az + .08 * bz,
                        0xBF8050,
                        opacity);
                }
            }
        }
        if (opacity == 1) shellEnd = size;
    }

    /** The score is fixed against the floor. Its two voices die away together during the listening interval. */
    private void silence(double elapsed) {
        if (!warning) {
            // One transverse breath of dust on the western approach. Never draw across the inner refuge.
            if (age >= 4) return;
            double depth = g.inner + (g.radius - g.inner) * (.24 + .018 * age);
            double span = Math.sqrt(g.radius * g.radius - depth * depth) * .93;
            double px = g.x - depth;
            for (int i = 0; i < segments; i++) {
                double z0 = g.z + span * (2D * i / segments - 1), z1 = z0 + 2 * span / segments;
                double zm = (z0 + z1) / 2, base = floor(px, zm) + .035;
                double opacity = (.58 + .2 * Math.sin(i * 13)) * (1 - age / 4);
                air(px, base, z0, 0xC4B9A1, opacity);
                air(px, base, z1, 0xC4B9A1, opacity);
                air(px, base + .09 + age * .036, zm, 0x796F61, 0);
            }
            return;
        }
        double width = g.radius - g.inner;
        double inner = innerChord();
        double lip = Math.min(.08, .15 / width);
        if (inner + 2 * lip >= 1) return;
        double hush = RoyalSilence.hush(elapsed);
        int edge = elapsed < 0 ? 0x92ADA9 : 0xE4DCBC;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, inner, 1, -.078, -.078, 0x13232B, .18 + .14 * hush, .09 + .06 * hush);
            strip(a, b, 1 - lip, 1, -.06, -.06, edge, .25, .91);
            if (g.inner > 0) strip(a, b, inner, inner + lip, -.06, -.06, edge, .91, .25);
            for (int j = 0; j < (compact ? 1 : 2); j++) {
                double u = (i + (j == 0 ? .45 : .55)) / segments;
                double height = (.31 + .12 * Math.sin(1.48 * age + 2.4 * i + j)) * (1 - hush);
                double half = Math.min(.04 / segments, .06 / (TAU * g.radius));
                strip(u - half, u + half, 1, 1, -.06, -.06 + height, edge, .92, .44);
                if (g.inner > 0) strip(u - half, u + half, inner, inner, -.06, -.06 + height, edge, .92, .44);
            }
        }
    }

    /** The dangerous side darkens towards the press. The inner chord is tangent to the refuge. */
    private void crushFloor(double load) {
        double width = g.radius - g.inner;
        double inner = g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width;
        double lip = Math.min(.075, .11 / width);
        if (inner + 2 * lip >= 1) return;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            if (warning) {
                strip(a, b, inner, 1, -.083, -.083, 0x20151B, .12 + .51 * load, .035 + .1 * load);
                int span = segments / 4;
                int edge = i % span + 1 <= t * span ? 0xFFD491 : 0xAC703E;
                if (!compact) {
                    strip(a, b, 1 - lip * 2, 1, -.073, -.073, KEYLINE, .17, .97);
                    if (g.inner > 0) strip(a, b, inner, inner + lip * 2, -.073, -.073, KEYLINE, .97, .17);
                }
                strip(a, b, 1 - lip, 1, -.066, -.066, edge, .44, .99);
                if (g.inner > 0) strip(a, b, inner, inner + lip, -.066, -.066, edge, .99, .44);
                if (i % (compact ? 2 : 3) == 0) {
                    double height = 1 - load * load;
                    notch((a + b) / 2, 1, height, edge);
                    if (g.inner > 0) notch((a + b) / 2, inner, height, edge);
                }
            }
            if (load <= 0 || i % 2 == 0) continue;
            double root = .64 + .26 * Math.sin(i * 17.);
            double tip = Math.max(inner + .01, root - (.14 + .22 * grain(a)) * load);
            point(a, root, -.058, KEYLINE, .44 * load);
            point(a + .13 / segments, root, -.058, 0x452818, .83 * load);
            point(a + .29 / segments, tip, -.058, KEYLINE, .98 * load);
        }
    }

    /** Narrow copper tips remain legible at grazing angles, then sink into the wood. */
    private void notch(double u, double v, double height, int edge) {
        double radius = g.inner + (g.radius - g.inner) * v;
        double half = Math.min(.2 / segments, .055 / (TAU * radius));
        double top = -.066 + .44 * height;
        point(u - half, v, top, edge, .69 * height);
        point(u + half, v, top, edge, .69 * height);
        point(u, v, -.066, edge, .94 * height);
    }

    /** Short falling streaks terminate in the wood. Only the two flanks vent across the surface. */
    void crush(CombatGeometry area, int stage, double clock, int duration, boolean compact, int particles,
        double heading) {
        build(Style.ROYAL, area, EntitySilentKing.SKILL_ECHO, stage, clock, duration, compact, 0, 0);
        if (particles >= 2 || stage > 1 || clock >= duration || g.radius <= g.inner) return;
        double elapsed = RoyalCrush.LOAD + clock - duration;
        if (warning && elapsed <= 0) return;
        double load = warning ? RoyalCrush.pressure(elapsed) : 1;
        int count = (compact ? 24 : 88) >> particles;
        for (int i = 0; i < count; i++) {
            int key = (i + 13) * 0x6B43A9B5;
            double r = (key & 255) / 255D, u = (key >>> 8 & 255) / 255D, w = (key >>> 16 & 255) / 255D;
            double a = warning ? i * 2.39996322973 : heading + ((i & 1) == 0 ? -1 : 1) * (1.04 + 1.06 * r);
            double dx = Math.cos(a), dz = Math.sin(a);
            if (warning) {
                double radius = g.inner + (g.radius - g.inner) * (.1 + .81 * u);
                double px = g.x + dx * radius, pz = g.z + dz * radius;
                double f = (elapsed / (3.4 + w * 3) + r) % 1;
                double y = floor(px, pz) + .05 + (.33 + .42 * w) * (1 - f * f);
                double alpha = load * f * (1 - f) * 3.2 * airVisibility(px, y, pz, .88, 2.05);
                if (alpha < .01) continue;
                air(px - dz * .018, y, pz + dx * .018, 0xCDA573, alpha);
                air(px + dz * .018, y, pz - dx * .018, 0xF5CB88, alpha);
                air(px, y + .14 + .23 * f, pz, 0xBE945F, 0);
            } else {
                double f = (clock - .9 * w) / (5 + 4 * u);
                if (f <= 0 || f >= 1) continue;
                double radius = g.inner + (g.radius - g.inner) * (.18 + .15 * u + .42 * (2 - f) * f);
                double px = g.x + dx * radius, pz = g.z + dz * radius;
                double top = floor(px, pz), arc = 4 * f * (1 - f);
                dust(px, top + .045, pz, dx, dz, f, u, w);
                double y = top + .06 + (.24 + .51 * r) * arc;
                double alpha = (1 - f) * airVisibility(px, y, pz, 1, 2.5);
                if (alpha < .01) continue;
                double h = .1 * arc * Math.sin(8 * f + 12 * w);
                air(px - dx * .15, y - h, pz - dz * .15, 0x522A16, alpha);
                air(px + dz * .06, y + .05, pz - dx * .06, 0xBC8C5A, alpha);
                air(px + dx * .11, y + h, pz + dz * .11, 0x81502D, alpha);
            }
        }
    }

    private void throneRim(double clock) {
        int steps = compact ? 24 : 64;
        double edge = 1, scale = -Math.min(.44, 1 / g.radius);
        int span = steps / 4;
        for (int i = 0; i < steps; i++) {
            double a = i / (double) steps, b = (i + 1D) / steps;
            double hot = Math.max(0, Math.min(1, clock * span - i % span));
            int metal = 0xB87938 + ((int) (71 * hot) << 16) + ((int) (97 * hot) << 8) + (int) (57 * hot);
            strip(a, b, edge, edge + .82 * scale, -.074, -.074, KEYLINE, .86, 0);
            strip(a, b, edge, edge + .115 * scale, -.062, -.062, metal, .98, .78);
            if (compact) continue;
            double from = edge + scale * grain(a), to = edge + scale * grain(b);
            int start = size;
            point(a, from, -.054, metal, .51);
            point(b, to, -.054, metal, .51);
            point(b, to + .035 * scale, -.054, metal, .28);
            copy(start);
            copy(start + 2);
            point(a, from + .035 * scale, -.054, metal, .28);
            if (i % 3 == 0) {
                // The split points into the capture disk.
                double bend = a + .32 / steps;
                point(a, edge + .09 * scale, -.046, metal, .9);
                point(a + .08 / steps, edge + .09 * scale, -.046, metal, .9);
                point(bend, edge + .36 * scale, -.046, metal, .65);
                point(bend - .06 / steps, edge + .31 * scale, -.046, metal, .65);
                point(bend + .025 / steps, edge + .31 * scale, -.046, metal, .65);
                point(a + .18 / steps, edge + .69 * scale, -.046, metal, .18);
            }
        }
    }

    private static double grain(double u) {
        return .24 + .051 * Math.sin(TAU * u * 5) + .023 * Math.sin(TAU * u * 13);
    }

    private void floorMarks() {
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double lip = Math.min(.075, .22 / Math.max(.01, width));
        boolean hollow = lane || g.inner > 0;
        // Keep the inner chord tangent to the refuge. Inscribing it would tint the safe side of the ring.
        double min = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        int steps = domain ? segments + 4 : segments;
        // One contiguous material pass. The clock, lip and vertical curtain keep their original colors.
        for (int i = 0; i < steps; i++)
            strip(i / (double) steps, (i + 1D) / steps, min, 1, 0, 0, style.base, .15 + .23 * heat, .39 + .19 * heat);
        fill = size;
        for (int i = 0; i < steps; i++) {
            double a = i / (double) steps, b = (i + 1D) / steps;
            // Repeat the countdown in each quadrant. A short visible part of a large ring or a
            // crossing lane must still show the approaching strike. Keep both refuge edges in sync.
            int span = steps / 4;
            int edge = !warning || i % span + 1 <= t * span ? style.light : style.edge;
            band(a, b, 1 - lip, 1, edge, .86);
            if (hollow) band(a, b, min, min + lip, edge, .9);
            if (compact) continue;
            // A dark inner keyline separates the locked outline from luminous metal or overlapping casts.
            band(a, b, 1 - lip * 1.56, 1 - lip, KEYLINE, .71);
            // Subtle vertical edge stays visible at eye level and reads on bright floors.
            double height = .19 + heat * .32 + burst * .85;
            strip(a, b, 1, 1, .03, height, style.edge, .65, 0);
            if (hollow) strip(a, b, min, min, .03, height, style.edge, .55, 0);
            if (i % 4 == 0) {
                // This pointer reaches the keyline at impact and then recoils into the spent field.
                double travel = warning ? 1 - heat : 1 - fade * fade;
                double lead = lip * (1.56 + travel * 2.3);
                tooth(a, b, 1 - lead - lip, 1 - lead, .06, style.light, .46 + .44 * heat);
            }
        }
        if (lane || cone) {
            double end = lane ? Math.min(.05, .26 / Math.max(.01, length)) : .01;
            band(0, end, 0, 1, style.light, .8);
            band(1 - end, 1, 0, 1, style.light, .8);
        }
    }

    /**
     * Small landing marks. The outer damage outline never moves. A new impact packet starts
     * where the warning ends, so even a short cast gets a readable contact frame.
     */
    private void strikeSeal() {
        int count = style == Style.HIVE ? 6 : style == Style.ROYAL ? 8 : style == Style.MIRROR ? 2 : 4;
        double travel = warning ? 1 - t * t : 1 - fade * fade * fade;
        double scale = Math.min(1, 4 / g.radius);
        double radius = (.12 + .32 * travel) * scale;
        double glow = .52 + .44 * heat;
        for (int i = 0; i < count; i++) {
            double u = i / (double) count;
            switch (style) {
                case FOUNDRY:
                    // Opposed, square-ended jaws close over the heated die.
                    band(u - .055, u + .055, radius, radius + .08 * scale, style.light, glow);
                    band(u - .023, u + .023, radius + .08 * scale, radius + .17 * scale, style.edge, glow);
                    break;
                case HIVE:
                    // Six pointed petals split apart from the cell.
                    double tip = radius + (.11 + .08 * travel) * scale;
                    tooth(u - .056, u + .056, radius, tip, .09 + .22 * burst, style.edge, glow);
                    tooth(u - .056, u + .056, radius, radius * .52, .07, style.light, glow);
                    break;
                case ROYAL:
                    // Alternating long and short points of a gold star.
                    tooth(
                        u - .048,
                        u + .048,
                        radius,
                        radius + (i % 2 == 0 ? .19 : .09) * scale,
                        .13,
                        style.light,
                        glow);
                    break;
                case MIRROR:
                    // Two misaligned blades snap into a split hourglass.
                    double hand = u + .24 * travel;
                    tooth(hand - .105, hand + .105, radius, .025 * scale, .1, i == 0 ? style.edge : style.light, glow);
                    band(hand - .085, hand + .085, radius, radius + .036 * scale, style.light, glow);
                    break;
                case COURT:
                    // Four folded corners converge on the same projected centre.
                    double corner = u + .125;
                    tooth(corner - .072, corner + .072, radius, radius * 1.42, .14, style.light, glow);
                    tooth(corner - .072, corner + .072, radius, radius * .69, .08, style.edge, glow);
                    break;
            }
        }
    }

    /** Dark rolled steel carries a filament on the danger side only. No translucent fill across the aisle. */
    private void forge(int index) {
        boolean rail = lane && skill == 8;
        boolean sweep = lane && skill == 2 && !warning;
        boolean opposed = lane || g.inner > 0;
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double lip = Math.min(.064, .16 / width);
        double inner = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        if (sweep) fade = 1;
        double hot = warning || sweep ? 1 : Math.max(0, 1 - age / (rail ? 1.75 : 3.5));
        double shoe = Math.min(.18, lip * 2.6);
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, 1 - shoe, 1, 0, 0, style.base, .2, .88);
            if (opposed) strip(a, b, inner, inner + shoe, 0, 0, style.base, .88, .2);
        }
        fill = size;
        int span = segments / 4;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            int metal = hot == 0 ? 0x4B4742 : !warning || i % span + 1 <= t * span ? style.light : style.edge;
            double glow = .35 + .57 * hot;
            band(a, b, 1 - lip, 1, metal, glow);
            if (opposed) band(a, b, inner, inner + lip, metal, glow);
        }
        if (lane || cone) {
            double end = lane ? Math.min(.06, .18 / Math.max(.01, length)) : .006;
            band(0, end, 0, 1, style.edge, .82 * hot);
            band(1 - end, 1, 0, 1, style.light, .88 * hot);
        } else if (!compact && !opposed) {
            strikeSeal();
            if (skill == 1) {
                // A bevelled hammer face fills the space between the converging jaw marks.
                double die = (.11 + .29 * (warning ? 1 - t * t : 1 - fade * fade * fade)) * Math.min(1, 4 / g.radius);
                for (int i = 0; i < 4; i++) {
                    double a = i * .25 + .125;
                    point(a, die, .016, KEYLINE, .74);
                    point(a + .25, die, .016, KEYLINE, .74);
                    point(a, 0, .016, KEYLINE, .36);
                }
            }
        }
        solid = size;
        int count = compact ? 4 : lane ? 12 : 16;
        for (int i = 0; i < count; i++) {
            double a = (i + .13) / count, b = (i + .78) / count;
            if (lane) {
                forgeLane(a, b, index, hot);
            } else {
                boolean inward = skill == 9 || skill == 5 && opposed || skill == 10 && opposed;
                double v = inward ? .91 : inner + .10;
                double tip = v + (inward ? -1 : 1) * (.11 + .18 * heat);
                if (skill == 1 && !opposed) {
                    v = .94;
                    tip = .72;
                }
                double h = warning ? .14 + .15 * heat : .14 + .35 * burst;
                tooth(a, b, v, tip, h, style.edge, .7 * hot);
                if (!compact && opposed && g.radius - g.inner > 8) {
                    // One broken pressing seam per sector. A player in the wide annulus can see which way it closes.
                    double middle = (a + b) / 2;
                    point(a, .32, .05, 0x8B4E30, .45 * hot);
                    point(a + .003, .31, .05, style.edge, .53 * hot);
                    point(middle, .72, .08, style.edge, .38 * hot);
                    tooth(a, b, inner + .16, inner + .035, .1, style.edge, .68 * hot);
                }
                if (!compact && (skill == 3 || cone || skill == 10))
                    band(a, b, .51 + .16 * t, .55 + .16 * t, style.edge, .7 * hot);
            }
        }
        if (!warning && !compact) slag(inner, sweep);
    }

    private void forgeLane(double a, double b, int index, double hot) {
        if (skill == 6 || skill == 8) {
            // The two jaws point into the gap. Their tips stop inside their own locked rail.
            boolean pair = skill == 6 ? index < 4 : g.radius > 8;
            boolean left = skill == 6 ? index % 2 == 0 : index % 3 == 0;
            double reach = .14 + .22 * heat;
            double h = .16 + (skill == 6 ? .44 : .13) * (warning ? heat : burst);
            if (!pair || left) tooth(a, b, pair ? .59 : .10, pair ? .93 : .1 + reach, h, style.edge, .76 * hot);
            if (!pair || !left) tooth(a, b, pair ? .41 : .90, pair ? .07 : .9 - reach, h, style.edge, .76 * hot);
            if (!compact) band(a, a + (b - a) * .24, .08, .92, 0x795348, .34 + .38 * hot);
        } else if (skill == 7) {
            // The third pulse reverses its endpoints on the server, reversing the feed as well.
            double gap = .045 + .21 * (1 - heat);
            strip(a, b, .47 - gap, .51 - gap, .045, .1, style.edge, .61 * hot, .86 * hot);
            strip(a, b, .49 + gap, .53 + gap, .045, .1, style.edge, .86 * hot, .61 * hot);
            if (!compact) {
                point(a, .42, .06, style.edge, .46 * hot);
                point(a, .58, .06, style.edge, .46 * hot);
                point(b, .5, .2 + .55 * burst, style.light, hot);
            }
        } else {
            for (int j = 0; j < 2; j++) {
                double side = j == 0 ? 1 : -1;
                double back = a + (b - a) * .38 * (warning ? t : 0);
                point(back, .5 + side * .39, .05, style.edge, .84 * hot);
                point(back, .5 + side * .28, .05, style.edge, .36 * hot);
                point(b, .5 + side * .04, .15 + .34 * burst, style.light, .91 * hot);
            }
            if (!compact && skill == 10) band(a, b, .47, .53, KEYLINE, .78);
        }
    }

    /** Split off bright splinters first. Dark clinker bounces back onto the displaced paving. */
    private void slag(double inner, boolean sweep) {
        double progress = Math.min(1, age / 8);
        if (progress >= 1 && !sweep) return;
        boolean press = skill == 9 || skill == 5 && g.inner > 0 || skill == 10 && g.inner > 0;
        double reach = sweep ? .53 : skill == 1 || skill == 10 ? 1.59 : skill == 7 ? 1.04 : .86;
        int count = lane ? 28 : 24;
        for (int i = 0; i < count && size + 6 <= LIMIT; i++) {
            double u = (i + .5) / count, spin = (i * 17 + skill) % 13 / 12.;
            double q = sweep ? (age * .23 + u) % 1 : progress * (1.32 - .32 * spin);
            if (q >= 1) continue;
            double roll = q * (2 - q), side = (i & 1) == 0 ? 1 : -1;
            double rise = q < .74 ? 7.3 * q * (.74 - q) : 6 * (q - .74) * (1 - q);
            double v = lane ? .5 + side * (.04 + (.21 + .18 * spin) * roll)
                : inner + (.91 - inner) * (press ? .94 - .83 * roll : .18 + (.42 + .37 * spin) * roll);
            if (sweep) u = .93 - .66 * q;
            double h = .11 + rise * reach * (.56 + .71 * spin);
            double w = .13 / Math.max(1, lane ? length : TAU * g.radius * v);
            double back = v + (lane ? -side : press ? 1 : -1) * Math.min(.072, .98 / Math.max(1, g.radius));
            double glow = 1 - q;
            point(u - w, v, h, 0x62311D, glow);
            point(u + w, v, h + .08, 0xDE7732, glow);
            point(u, back, h + .21, style.edge, glow);
            if (q < .58) {
                double tail = Math.max(.02, h - .24 - .51 * spin);
                point(u, back, tail, 0xB1270D, .32);
                point(u - w * .57, v, h + .15, style.light, .96);
                point(u + w * .57, v, h + .15, 0xFFF4A1, 1);
            }
        }
    }

    /** Wax edges carry the clock. Leave the eye, the split in a web and the field between singers clear. */
    private void brood(int sequence) {
        boolean opposed = lane || g.inner > 0;
        int voice = skill == HiveClock.CHORUS && lane ? sequence & 31 : 0;
        int tint = voice > 0 ? CombatEffectsClient.hiveTint(voice) : style.edge;
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double seam = Math.min(.075, (voice > 0 ? .27 : .19) / width);
        double inner = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        double lip = 2.9 * seam;
        double load = warning ? 1 : Math.max(0, 1 - age / 3);
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, 1 - lip, 1, 0, 0, style.base, .07, .89);
            if (opposed) strip(a, b, inner, inner + lip, 0, 0, style.base, .89, .07);
        }
        fill = size;
        int span = segments / 4;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            boolean ready = !warning || i % span + 1 <= t * span;
            int edge = load == 0 ? 0x62576B : ready && voice == 0 ? style.light : tint;
            double alpha = .2 + load * (ready ? .79 : .44);
            band(a, b, 1 - seam, 1, edge, alpha);
            if (opposed) band(a, b, inner, inner + seam, edge, alpha);
        }
        if (lane) {
            double cap = Math.min(.04, .2 / Math.max(1, length));
            band(0, cap, 0, 1, tint, .75 * load);
            band(1 - cap, 1, 0, 1, tint, .75 * load);
        } else if (!compact && !cone && !opposed) strikeSeal();
        solid = size;
        int count = compact ? 6 : lane ? 28 : skill == 6 ? 12 : skill == 8 ? 10 : 6;
        double close = warning ? t * t : 1;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count, u = (a + b) * .5;
            if (lane) {
                // A narrow weave at the two lips. The silk breaks outwards at impact, never over the gap.
                double side = i % 2 == 0 ? 1 : -1;
                double v = .5 - side * (.5 - seam);
                double in = v + side * Math.min(.8 / width, skill == 9 ? .035 + .1 * (1 - close) : .18);
                double h = .17 + .22 * heat + .22 * burst;
                double barb = Math.min(.5 / count, .93 / Math.max(1, length));
                point(u - barb, v, .06, tint, .72 * load);
                point(u, in, h, skill == 9 ? 0xD3C5E7 : tint, .82 * load);
                point(u - .56 * barb, v, .06, tint, .26 * load);
                if (skill == 9) {
                    point(a, in, .14, 0xA889AE, .24 * load);
                    point(u, v, h, style.light, .85 * load);
                    point(b, in, .13, 0xD9CAE6, .24 * load);
                    // The short cross-stitches always recede from the free side of this particular corridor.
                    double hem = (sequence & 1) == 0 ? 1 - seam : seam;
                    double stop = hem + (.5 - hem) * (.38 + .36 * close);
                    point(a, hem, .07, style.light, .86 * load);
                    point(u, stop, .23, 0xC7BCE0, .34 * load);
                    point(a + .24 / count, hem, .11, 0x8C779D, .18 * load);
                } else {
                    // The mortar has opposed ribs. A singer sends one advancing pulse down its locked axis.
                    double wave = voice > 0 ? Math.max(0, 1 - Math.abs(u - t) * 5) : heat;
                    double half = Math.min(.109, .44 / width);
                    double tip = voice > 0 ? u + barb : u;
                    double far = voice > 0 ? .5 : .5 + (in - .5) * .49;
                    for (int wing = -1; wing <= 1; wing += 2) {
                        double back = .5 + wing * half;
                        point(u - barb, back, .08, tint, (.22 + wave * .38) * load);
                        point(u - .34 * barb, back, .094, tint, (.26 + wave * .58) * load);
                        point(tip, far, h * .62 + wave * .46, style.light, (.36 + .61 * wave) * load);
                    }
                    if (!compact && voice > 0 && wave > .45) comb(u, .5, .84 * barb, half, .11, tint);
                }
            } else if (skill == 7 || skill == 8) {
                // The shell peels back from the refuge. Only real spawns say that this clutch survived.
                double v = skill == 7 ? .36 : .41 + .13 * (i % 2);
                double h = .21 + .79 * close + .35 * burst;
                double arc = Math.min(.30 / count, .67 / (TAU * Math.max(1, g.inner + v * width)));
                double half = Math.min(.16, .7 / width);
                if (!compact) comb(u, v, arc, half, .075, style.edge);
                for (int side = -1; side <= 1; side += 2) {
                    double hinge = u + side * arc, split = u + side * .91 * arc * burst;
                    point(hinge, v, .06, 0x835031, .52);
                    point(u, v - half, .18, style.edge, .55);
                    point(split, v, h, style.light, .83);
                    point(hinge, v, .06, 0x835031, .41);
                    point(u, v + half * (1 + .54 * burst), .12, style.edge, .39);
                    point(split, v, h, style.light, .71);
                }
            } else if (skill == 6) {
                // Edge-on wing strokes follow the tangential push. Keep the shaft open at its centre.
                double sign = (sequence & 31) == 0 ? -1 : 1;
                double open = g.inner > 0 ? close : 1 - close;
                double tip = u + sign * (.37 * (1 - open) + .12 * burst) / count;
                double v = .47 + .17 * (i % 2);
                double sweep = sign * Math.min(.49 / count, 2.3 / (TAU * Math.max(1, g.inner + width * v)));
                double half = Math.min(.097, .62 / width);
                double h = .13 + .31 * open + .27 * burst;
                for (int side = -1; side <= 1; side += 2) {
                    double stem = v + side * half;
                    point(tip - sweep, stem, .09, 0x569B99, .28);
                    point(tip - sweep * .6, stem, .14, 0x9AF2DC, .92);
                    point(tip, v, h, style.light, .95);
                    if (!compact) {
                        point(tip - sweep * 1.22, stem, .061, 0x497B82, .14);
                        point(tip - sweep * .87, stem + side * half * .29, .14, 0x66B9BA, .76);
                        point(tip - sweep * .53, stem, .14, 0xBDFCEA, .87);
                    }
                }
            } else {
                // Inward filaments return to the queen. The first chorus travels out, its last reply in.
                boolean inward = skill == 2 || skill == 5
                    || skill == HiveClock.CHORUS && (sequence & 31) == HiveClock.FINAL;
                double v = switch (skill) {
                    case 1 -> .55 + .09 * heat;
                    case 3 -> .37 + .29 * close;
                    case 5 -> .76 - .39 * close;
                    case HiveClock.CHORUS -> inward ? .74 - .39 * close : .28 + .32 * close;
                    default -> .65;
                };
                double arc = Math.min(.29 / count, .86 / (TAU * Math.max(1, g.inner + v * width)));
                double half = Math.min(.154, .95 / width);
                double reach = inward ? -half : half;
                double h = .19 + .38 * heat + .57 * burst;
                int wax = skill == 5 ? 0x76DDC4 : tint;
                if (!compact) comb(u, v, arc, half, .07 + .105 * burst, wax);
                for (int side = -1; side <= 1; side += 2) {
                    double shoulder = u + side * arc;
                    point(shoulder, v - .5 * reach, .08, wax, .26);
                    point(u + side * .4 * arc, v, .086, wax, .84);
                    point(u, v + .79 * reach, h, style.light, .92);
                    if (!compact) {
                        // A narrow distal vein rises from the cell, then breaks away from the tile.
                        point(u, v + .66 * reach, h * .71, style.light, .94);
                        point(u + side * .18 * arc, v + .85 * reach, h, wax, .76);
                        point(
                            u + side * arc * burst,
                            v + (1.24 + .43 * burst) * reach,
                            h + (skill == 1 ? .36 : .14) * heat,
                            wax,
                            .15);
                    }
                }
            }
        }
        clipSurface(1);
    }

    /** Discard whole triangles over a drop, never interpolate down to a lower floor. */
    private void clipSurface(double reach) {
        clipSurface(reach, 0);
    }

    private void clipSurface(double reach, int first) {
        for (int i = first; i < size; i += 3) {
            boolean clipped = alpha[i] < 0 || alpha[i + 1] < 0 || alpha[i + 2] < 0;
            if (!clipped && (lane || g.radius > 10)) {
                double px = (x[i] + x[i + 1] + x[i + 2]) / 3, pz = (z[i] + z[i + 1] + z[i + 2]) / 3;
                clipped = Math.abs(floor(px, pz) - g.y) > reach;
            }
            if (clipped) alpha[i] = alpha[i + 1] = alpha[i + 2] = 0;
        }
    }

    /** A hollow six-sided cell. Dimensions are capped in blocks rather than growing with the arena. */
    private void comb(double u, double v, double du, double dv, double h, int wax) {
        double a = 0, b = 1;
        for (int i = 0; i < 6; i++) {
            double c = i == 2 || i == 5 ? 0 : i < 3 ? 1 : -1;
            double d = switch (i) {
                case 0, 4 -> .5;
                case 1, 3 -> -.5;
                case 2 -> -1;
                default -> 1;
            };
            int start = size;
            double weight = .46 + .43 * heat;
            point(u + a * du, v + b * dv, h, wax, weight);
            point(u + c * du, v + d * dv, h, wax, weight);
            point(u + .84 * c * du, v + .84 * d * dv, h + .047, style.light, weight);
            copy(start);
            copy(start + 2);
            point(u + .84 * a * du, v + .84 * b * dv, h + .047, style.light, weight);
            a = c;
            b = d;
        }
    }

    /** An open V over the actual singer. The number of wax barbs survives a lost intervening slot. */
    void singer(double px, double py, double pz, int voice) {
        if (!warning || voice < 1 || voice > HiveClock.VOICES) return;
        int color = CombatEffectsClient.hiveTint(voice);
        double dx = px - eyeX, dz = pz - eyeZ, d = Math.max(.01, Math.hypot(dx, dz));
        double rx = -dz / d, rz = dx / d;
        double alpha = airVisibility(px, py, pz, .64, 2.1);
        double tip = py + .19 + .32 * (1 - t);
        for (int side = -1; side <= 1; side += 2) {
            air(px, tip, pz, color, alpha);
            air(px + .48 * side * rx, tip + .56, pz + .48 * side * rz, color, alpha);
            air(px + .09 * side * rx, tip + .34, pz + .09 * side * rz, 0xFFF2D3, .95 * alpha);
        }
        for (int i = 0; i < voice; i++) {
            double q = .17 * (i - (voice - 1) * .5);
            air(px + (q - .066) * rx, tip + .76, pz + (q - .066) * rz, color, alpha);
            air(px + (q + .066) * rx, tip + .76, pz + (q + .066) * rz, color, alpha);
            air(px + q * rx, tip + .54, pz + q * rz, 0xFFF1CC, alpha);
        }
    }

    /** Burst at the server collision, including wall and mid-air hits. Never cast a new mark on a floor below. */
    void spore(CombatGeometry impact, double clock, boolean low) {
        size = fill = solid = 0;
        double life = Math.max(0, Math.min(1, clock / 6));
        fade = 1 - life;
        int count = low ? 6 : 12;
        double radius = impact.radius * (.23 + .76 * Math.sqrt(life));
        double alpha = airVisibility(impact.x, impact.y, impact.z, .55, 2.35);
        for (int i = 0; i < count; i++) {
            double a = TAU * i / count;
            double dx = Math.cos(a), dz = Math.sin(a);
            double px = impact.x + radius * dx, pz = impact.z + radius * dz;
            double py = impact.y + .09 + (i % 3) * .14 * Math.sin(life * Math.PI);
            double h = (i % 2 == 0 ? .35 : .63) * fade;
            air(px - .21 * dz, py, pz + .21 * dx, 0x76506F, alpha * .33);
            air(px + .21 * dz, py, pz - .21 * dx, 0xF4AC61, alpha * .9);
            air(px - .37 * dx, py + h, pz - .37 * dz, 0xFFEFAC, alpha);
        }
    }

    /** Interlocking amber diadem and paired long sword cuts. */
    private void crown() {
        if (!warning && skill >= 8 && age < 8) woodSplits();
        int ornament = size;
        int count = compact ? 6 : lane ? 12 : skill == 7 ? 8 : 12;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count, m = (a + b) / 2;
            if (lane) {
                double opening = warning ? .36 * (1 - t) : .18 * burst;
                double h = warning ? .16 + .8 * t : 4.8 * burst;
                strip(a, b, .5 - opening, .5, .05, h, style.edge, .1, .74);
                strip(a, b, .5 + opening, .5, .05, h, style.edge, .1, .74);
                strip(a, b, .5, .5, h, h + .12, style.light, .96, .96);
                tooth(a, b, .13, .45, .24, style.light, .72);
                tooth(a, b, .87, .55, .24, style.light, .72);
            } else if (skill == 7) {
                double spin = age * .011;
                tooth(a + spin, m + spin, .25, .89, .8 + burst * 3, style.light, .93);
                strip(a + spin, m + spin, .32, .44, .08, 1, style.edge, 0, .74);
                tooth(m - spin, b - spin, .8, .35, .44, style.edge, .68);
            } else {
                double h = .47 + heat * .45 + burst * 2.5;
                strip(a, b, .76, .76, .04, h, style.edge, .09, .39);
                strip(a, b, .76, .76, h, h + .085, style.light, .93, .93);
                double peak = h + (i % 3 == 0 ? 1 : .45);
                point(a, .76, h, style.edge, .33);
                point(m, .8, peak, style.light, .96);
                point(b, .76, h, style.edge, .33);
                if (g.inner > 0) tooth(a, b, .1, .36, .56, style.light, .58);
            }
        }
        // Verdict stacks two cuts, a disk and a ring. Keep their additive faces below the next warning.
        if (skill == 10 && !warning) for (int i = ornament; i < size; i++) alpha[i] *= .38F;
    }

    /** The west-east grain catches the blow. Keep these low slivers independent of the optional debris pass. */
    private void woodSplits() {
        int count = compact ? 4 : 12;
        double travel = Math.min(1, age / 5);
        double reach = Math.min(5, (g.radius - g.inner) * .55) * travel;
        if (reach <= 0) return;
        for (int i = 0; i < count; i++) {
            double u = (i + .5) / count;
            double r = g.inner + (g.radius - g.inner) * (.18 + .1 * (i % 3));
            double px = lane ? g.x + (g.tx - g.x) * u : g.x + r * Math.cos(TAU * u);
            double pz = lane ? g.z + (g.tz - g.z) * u : g.z + r * Math.sin(TAU * u);
            double dir = lane ? (i % 2 == 0 ? -1 : 1) : Math.signum(px - g.x);
            double tip = px + dir * reach, bend = pz + .15 * Math.sin(i * 4 + travel);
            // Both corners stay inside the lock. On rings the tip always travels away from the inner eye.
            if (!g.contains(px, g.y, pz - .1) || !g.contains(px, g.y, pz + .1) || !g.contains(tip, g.y, bend)) continue;
            double y0 = floor(px, pz), y1 = floor(tip, bend);
            if (Math.abs(y1 - y0) > .5 || Math.abs(y0 - g.y) > 1) continue;
            double glow = .94 * (1 - age / 8);
            air(px, y0 + .16, pz - .1, style.edge, glow * .5);
            air(px, y0 + .16, pz + .1, style.light, glow);
            air(tip, y1 + .16, bend, style.light, glow);
        }
    }

    /** A crossing verdict has two live planes with one contact. An earlier strip always retires first. */
    static boolean courtLead(int skill, int zone, double clock) {
        int beat = CourtClock.beat(skill, zone);
        return beat <= 0 || clock >= CourtClock.contact(skill, beat - 1);
    }

    /** A thin oxidised lip, never a fill. Each edge is lit on its own six-tick execution window. */
    private void fracture(int zone, int duration) {
        slot = zone;
        boolean lead = !warning || courtLead(skill, zone, age);
        boolean paired = lane || g.inner > 0;
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double lip = Math.min(.08, .15 / width);
        double inner = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        double left = warning ? duration - age : 0;
        double execution = Math.min(1, Math.max(0, 1 - left / CourtClock.FREEZE));
        double load = !warning ? Math.max(0, 1 - age / 2) : lead ? 1 : .39;
        double fall = warning ? Math.min(1, Math.max(0, left / 1.5)) : 0;
        double edge = lead ? .68 + .32 * execution : .37;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, 1 - 2.7 * lip, 1, 0, 0, style.base, .17 * load, .92 * load);
            if (paired) strip(a, b, inner, inner + 2.7 * lip, 0, 0, style.base, .92 * load, .17 * load);
        }
        fill = size;
        int span = segments / 4;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + .97) / segments;
            boolean lit = i % span + 1 <= span * (!warning ? 1 : skill == 1 && !lane ? t : execution);
            int color = !lead ? 0x648F8B : lit ? style.light : style.edge;
            double strength = edge * load;
            band(a, b, 1 - lip, 1, color, strength);
            if (paired) band(a, b, inner, inner + lip, color, strength);
        }
        if (lane || cone) {
            double cap = cone ? .004 : .0022;
            band(0, cap, 0, 1, style.edge, .67 * load);
            band(1 - cap, 1, 0, 1, style.edge, .67 * load);
        } else if (!compact && lead && !paired && (skill == 1 || warning && (skill == 3 || skill == 8))) strikeSeal();
        solid = size;
        if (lane) courtAxis(zone, fall, load, execution);
        else courtFold(zone, fall, load, execution);
    }

    /** Thin opposed planes. The cut closes vertically, without moving either edge of the hit area. */
    private void courtAxis(int zone, double fall, double load, double execution) {
        int count = compact ? 8 : 32;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count;
            double u = (a + b) * .5, side = (i & 1) == 0 ? -1 : 1;
            double v = .5, tip = .5, hinge = .5;
            double height = .34 + 1.4 * execution;
            if (skill == 4) {
                // Teeth pointing from the previous rift towards the next one, with a violet broken back.
                v += .18 * side;
                tip = v - .14;
                height *= .55 + .23 * ((i + zone) % 3);
            } else if (skill == 5) {
                // The second cut lives on the reflected axis. Reverse the hinge, not the locked geometry.
                double hand = zone == 0 ? -1 : 1;
                v += hand * .33;
                tip = .5 - hand * .24 * fall;
                hinge = side < 0 ? 0 : 1;
                height *= .7 + .38 * Math.sin(u * Math.PI);
            } else if (skill == 7) {
                // Two counter-running shear edges seize the orbit in the selected plane.
                v += side * .36;
                tip = .5 + side * (.035 + .19 * (1 - execution));
                hinge = side < 0 ? 1 : 0;
            } else if (skill == 8) {
                v += side * .39;
                tip = .5 + side * .065 * fall;
                height *= 1.45 - .7 * Math.abs(u - .5);
            } else {
                // The first erasure is a single straight blade drawn in from the two ends.
                v += side * .024;
                tip = .5;
                height *= .48 + Math.abs(u - .5);
            }
            double h = .11 + height * fall * load;
            double iris = a + (b - a) * hinge;
            point(a, v, .06, 0x194248, .63 * load);
            double bevel = Math.min(.17 / count, .48 / Math.max(1, length));
            point(skill == 1 ? b : a + bevel, v, .06, style.edge, .57 * load);
            point(iris, tip, h, style.light, .8 * load);
            point(b - bevel, v, .08, !warning || skill == 4 ? 0x73568C : 0x508888, .68 * load);
            point(b, v - side * .035, .09, 0x263B50, .72 * load);
            point(iris, tip, h * .87, style.edge, .48 * load);
            if (!compact && (i & 3) == 0) {
                double root = .5 + side * .44;
                tooth(a, b, root, root - .12 * side, .15 + h * .32, style.edge, .74 * load);
            }
        }
    }

    private void courtFold(int zone, double fall, double load, double execution) {
        int count = compact ? 8 : skill == 3 ? 4 : 16;
        double roll = warning ? fall : burst * .25;
        double strength = warning ? load : .35 * burst;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count, u = (a + b) * .5;
            double root = .73, tip = .41, h = 1.05;
            if (skill == 2) {
                // The first sheet buckles towards the centre. Only the outer sheet unfolds on the second beat.
                root = zone == 0 ? .81 : .15;
                tip = zone == 0 ? .12 + .35 * (1 - execution) : .41 + .26 * execution;
                h = .75 + (i % 2) * .85;
            } else if (skill == 3) {
                // Four bevels define a hanging square die at each of the three projections.
                root = .81;
                tip = .48 - .22 * execution;
                h = 1.75 + .32 * zone;
            } else if (skill == 6) {
                // The tide comb sweeps towards the refuge and then clasps the inner point.
                root = g.inner > 0 ? .76 - .4 * execution : .31;
                tip = g.inner > 0 ? root - .22 : .66;
                h = .65 + .55 * Math.sin(Math.PI * (u * 4 + execution));
            } else if (skill == 8) {
                // Opposed seals open the centre before the two perpendicular blades arrive together.
                root = (i & 1) == 0 ? .84 : .34;
                tip = .57;
                h = 1.2 + .32 * (i % 3);
            }
            double crest = .12 + h * (.33 + .67 * heat) * roll * strength;
            point(a, root, .08, 0x204E4E, .55 * strength);
            double radius = g.inner + root * (g.radius - g.inner);
            double bevel = Math.min(.22 / count, .72 / Math.max(1, TAU * radius));
            point(a + bevel, root, .08, style.edge, .67 * strength);
            point(u, tip, crest, style.light, .81 * strength);
            point(b, root, .09, warning ? 0x7EA6A2 : 0x806492, .6 * strength);
            point(b - bevel * .5, root, .11, style.edge, .88 * strength);
            point(u, tip, crest, style.light, .53 * strength);
            if (!compact && skill == 3) {
                strip(a, b, tip, tip, crest, crest + .12 * roll, style.edge, .76 * strength, .34 * strength);
            }
        }
    }

    /** Porcelain lips are chipped on the outside and cut square at the locked boundary. */
    private void mirror(int index) {
        boolean paired = lane || g.inner > 0;
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double cut = Math.min(.09, .16 / width);
        double inner = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        int span = segments / 4;
        boolean trace = g.shape == CombatGeometry.POINT && skill >= 5;
        for (int i = 0; i < segments; i++) {
            if (trace && i % span >= span / 2) continue;
            double a = i / (double) segments, b = (i + 1D) / segments;
            double chip = cut * (i % 3 == 0 ? 3 : 1.6);
            strip(a, b, 1 - chip, 1, 0, 0, style.base, .22, .94);
            if (paired) strip(a, b, inner, inner + chip, 0, 0, style.base, .94, .22);
        }
        fill = size;
        for (int i = 0; i < segments; i++) {
            if (trace && i % span >= span / 2) continue;
            double a = i / (double) segments, b = (i + .85) / segments;
            boolean stop = !warning || i % span + 1 <= t * (trace ? span / 2 : span);
            int edge = stop ? style.light : style.edge;
            double value = stop ? .96 : .53;
            band(a, b, 1 - cut, 1, edge, value);
            if (paired) band(a, b, inner, inner + cut, edge, value);
        }
        if (lane || cone) {
            double lip = cone ? .005 : .0025;
            band(0, lip, 0, 1, style.light, .85);
            band(1 - lip, 1, 0, 1, style.light, .85);
        } else if (!compact && !paired && skill == 1) strikeSeal();
        solid = size;
        double close = warning ? t * t * t : 1;
        if (lane) shear(index, close);
        else if (cone) eyelids(false);
        else if (g.inner > 0 || skill == 3 || skill == 8 && g.shape == CombatGeometry.CIRCLE) {
            // Only the first inversion lifts. The return stroke drops against the refuge edge.
            boolean lift = skill == 3 && index == 0;
            int count = compact ? 8 : 24;
            for (int i = 0; i < count; i++) {
                double a = (i + .1) / count, b = (i + .9) / count;
                double v = lift ? .27 + .38 * close : .77 - .4 * close;
                double h = lift ? .22 + .49 * close + .83 * burst : .16 + (1 - close) * (.6 + .22 * (i % 3));
                double tip = lift ? v + .18 : v - .14;
                tooth(a, b, v, tip, h, KEYLINE, .87);
                tooth(a, a + .17 / count, v, tip, h, style.light, .92);
            }
        } else {
            double parity = (index & 1) == 0 ? 1 : -1;
            double skew = skill == 5 ? index == 2 ? 0 : parity * .18 : skill == 7 || skill == 8 ? parity * .125 : .04;
            double off = (1 - close) * (skill == 5 ? .26 : .1);
            double gap = .025 + (1 - close) * (skill == 7 ? .55 : .39);
            for (int i = 0; i < 2; i++) {
                double u = i * .5 + skew + off * (i == 0 ? 1 : -1);
                double rise = .19 + .39 * heat + .56 * burst;
                double outer = warning ? .68 + .16 * (1 - close) : .68 - .45 * Math.min(1, age / 3);
                point(u - .039, outer, .07, KEYLINE, .94);
                point(u + .039, outer, .07, style.edge, .8);
                point(u, gap, rise, style.light, .99);
                point(u + .032, outer, .06, style.light, .96);
                point(u + .061, outer - .14, .07, KEYLINE, .78);
                point(u, gap, rise, style.light, .94);
                if (skill == 8) {
                    // A second fault at the forecast, reversed when the old step is erased.
                    tooth(u + .17, u + .22, .65, gap, rise * .74, style.light, .93);
                    tooth(u + .17, u + .2, .64, .86, .17, KEYLINE, .84);
                }
            }
            if (skill == 7 && warning) {
                // One to five chips counted on the locked step. Never connect a trace through safe ground.
                for (int i = 0; i <= Math.min(index, 4); i++) {
                    double u = skew + .14 + .042 * i;
                    tooth(u, u + .022, .54, .38, .17, style.edge, .95);
                }
            }
        }
    }

    private void shear(int index, double close) {
        int count = compact ? 10 : 36;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + .95) / count;
            double side = ((i + index) & 1) == 0 ? -1 : 1;
            double u = skill == 4 ? a : .5 * (a + b);
            double v = .5 + side * (.04 + .31 * (1 - close));
            double blade = skill == 4 ? Math.max(0, 1 - Math.abs(a - t) * 5) : heat;
            double h = .18 + .53 * blade + .55 * burst;
            // The bolt rakes along its line. Excision closes across it. Erasure runs back down the earlier axis.
            point(a, v, .08, KEYLINE, .93);
            point(b, v - side * .08, .08, style.edge, .64);
            point(skill == 8 ? a : b, .5, h, style.light, .92);
            point(a, v, .11, style.light, .9);
            point(b, v + side * .034, .1, style.edge, .5);
            point(u, skill == 4 ? .5 : 1 - v, .24 + .18 * blade, KEYLINE, .9);
        }
    }

    /** Two transverse slits make an averted gaze legible even with the owner behind the player. */
    private void eyelids(boolean shut) {
        int count = compact ? 6 : 12;
        for (int j = 0; j < 2; j++) {
            double v = .29 + .44 * j;
            for (int i = 0; i < count; i++) {
                double a = i / (double) count, b = (i + 1D) / count;
                double opening = shut ? .005 : .074 + .049 * (1 - heat);
                double p = Math.sin(Math.PI * a) * opening, q = Math.sin(Math.PI * b) * opening;
                for (int side = -1; side <= 1; side += 2) {
                    double w = .009 * side;
                    int start = size;
                    point(a, v + side * p, .09, style.light, .92);
                    point(b, v + side * q, .09, style.light, .92);
                    point(a, v + side * p + w, .08, KEYLINE, .92);
                    copy(start + 2);
                    copy(start + 1);
                    point(b, v + side * q + w, .08, KEYLINE, .92);
                }
            }
            if (!shut) {
                tooth(.482, .518, v, v - .054, .38, 0xC95642, .98);
                tooth(.482, .518, v, v + .054, .38, 0xC95642, .98);
            }
        }
    }

    /** Withhold the second cut until the preceding contact. Drain spent porcelain to a short ash crack. */
    void focusMirror(int index, double remaining, boolean away) {
        if (size == 0) return;
        boolean queued = warning && index > 0
            && ObserverClock.contact(skill, index) - remaining < ObserverClock.contact(skill, index - 1);
        if (away && cone) {
            size = solid;
            eyelids(true);
            clipSurface(5);
        }
        if (warning && !queued && !away) return;
        double release = Math.min(1, age / 2);
        for (int i = 0; i < size; i++) {
            if (away || queued || release == 1) rgb[i] = i < fill ? KEYLINE : 0x968F98;
            if (away || queued) alpha[i] *= i < solid ? .32F : away ? .68F : .16F;
            else alpha[i] *= 1 - release * (i < solid ? 1 : .56);
        }
    }

    private void air(double px, double py, double pz, int color, double opacity) {
        x[size] = px;
        y[size] = py;
        z[size] = pz;
        rgb[size] = color;
        alpha[size++] = (float) (opacity * fade);
    }

    void eye(double x, double y, double z) {
        eyeX = x;
        eyeY = y;
        eyeZ = z;
    }

    // Additive front and back faces of several incoming fragments can cover the entire view at the same time.
    // Fade the ornament as a whole, leaving the locked footprint at full strength even directly underfoot.
    double airVisibility(double px, double py, double pz, double height) {
        double near = Math.max(1.2, height * 1.18);
        return airVisibility(px, py, pz, near, near + Math.max(3.6, height * 2.1));
    }

    private double airVisibility(double px, double py, double pz, double near, double full) {
        double dxEye = px - eyeX, dyEye = py - eyeY, dzEye = pz - eyeZ;
        double d2 = dxEye * dxEye + dyEye * dyEye + dzEye * dzEye;
        if (d2 <= near * near) return 0;
        if (d2 >= full * full) return 1;
        double a = (Math.sqrt(d2) - near) / (full - near);
        return a * a * (3 - 2 * a);
    }

    /** Only a provoked cast has pursuing metal clasps. Position stays on the packet plane even between updates. */
    void flight(int direction) {
        if (style != Style.COURT || !warning || direction != 1 || size == 0) return;
        int brake = CourtClock.brake(skill, slot), freeze = CourtClock.freeze(skill, slot);
        if (brake < 0 || freeze <= brake) return;
        int begin = size;
        boolean locked = age >= freeze;
        double brakePhase = Math.max(0, Math.min(1, (age - brake) / (freeze - brake)));
        double travel = (1 - brakePhase) * (1 - brakePhase);
        double shut = Math.min(1, Math.max(0, (freeze + CourtClock.FREEZE - age) / 1.5));
        double value = courtLead(skill, slot, age) ? .93 : .42;
        for (int i = 0; i < 4; i++) {
            double side = (i & 1) == 0 ? -1 : 1;
            double u = lane ? .5 + (i < 2 ? -1 : 1) * (.064 + .05 * travel) : (i + .5) * .25;
            double v = lane ? .5 + side * (.42 - .21 * travel) : .9 - .23 * travel;
            double w = lane ? .012 : .035;
            double peak = .15 + shut * (locked ? .37 : .82 + .3 * Math.sin(age * .48) * travel);
            double tip = v - (lane ? side : 1) * .12;
            point(u - w, v, peak, style.edge, value);
            point(u + w, v, peak, locked ? style.light : style.edge, value);
            point(u, tip, .15, locked ? style.light : 0x78DED2, value);
            point(u - w, v, peak, 0x477076, value);
            point(u + w, v, peak, style.edge, value);
            point(u, v, peak + .28 * shut, style.edge, value);
        }
        clipSurface(1, begin);
    }

    private void arrows(double[] d) {
        double scale = Math.min(1.3, (g.radius - g.inner) * .35);
        // Moving arrowheads, including the vertical variant, all start inside the dangerous annulus.
        for (int i = 0; i < 3; i++) {
            double u = (age * .038 + i / 3D) % 1;
            double r = g.inner + scale + u * Math.max(0, g.radius - g.inner - scale * 1.35);
            double px = g.x + d[0] * r, py = g.y + .8 + d[1] * Math.min(2.5, r), pz = g.z + d[2] * r;
            if (d[1] != 0 && g.inner > 0) px -= r;
            double dx = d[0] * scale, dy = d[1] * scale, dz = d[2] * scale;
            // Fade both planes together in a short window inside the 3.25-block opening disk.
            double glow = airVisibility(px - dx * .5, py - dy * .5, pz - dz * .5, .82, 2);
            if (glow <= 0) continue;
            air(px, py, pz, style.light, glow);
            air(px - dx + (dz + dy) * .5, py - dy, pz - dz + dx * .5, style.light, .74 * glow);
            air(px - dx - (dz + dy) * .5, py - dy, pz - dz - dx * .5, style.light, .74 * glow);
            air(px, py, pz, style.edge, .95 * glow);
            air(px - dx, py - dy + (dx + dz) * .5, pz - dz + dy * .5, style.light, .75 * glow);
            air(px - dx, py - dy - (dx + dz) * .5, pz - dz - dy * .5, style.light, .75 * glow);
        }
    }
}
