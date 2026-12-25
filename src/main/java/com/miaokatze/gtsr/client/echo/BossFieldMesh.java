// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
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

        FOUNDRY(0xD53210, 0xFF741D, 0xFFF2A4),
        HIVE(0x007854, 0x66F593, 0xF3FF76),
        ROYAL(0x6624AC, 0xBA73FF, 0xFFDA71),
        MIRROR(0xB1175F, 0xFF4E9E, 0x58F7FF),
        COURT(0x123886, 0x54DDFF, 0xFFE39A);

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
        if (g.radius <= 0 || g.inner >= g.radius && !lane || fade <= 0) return;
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
        switch (style) {
            case FOUNDRY:
                forge();
                break;
            case HIVE:
                brood();
                break;
            case ROYAL:
                crown();
                break;
            case MIRROR:
                if ((skill == 7 || skill == 8) && g.shape == CombatGeometry.POINT) rewind();
                else mirror();
                break;
            case COURT:
                fracture();
                break;
        }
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
        if (style == Style.ROYAL && top > g.y + 1 && ground.floor(px, g.y + 1, pz) > top) return g.y;
        return top;
    }

    private void point(double u, double v, double h, int color, double opacity) {
        double px, pz;
        if (lane) {
            double w = (v * 2 - 1) * g.radius;
            px = g.x + (g.tx - g.x) * u - uz * w;
            pz = g.z + (g.tz - g.z) * u + ux * w;
        } else {
            double a = cone ? angle + (u - .5) * Math.PI / 2 : u * TAU;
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
        y[size] = floor(px, pz) + .105 + h;
        z[size] = pz;
        rgb[size] = color;
        // Airborne triangles use additive blending. Keep low seams sharp but let nearby fins recede
        // before their overlapping faces wash out the footprint or the player's view.
        if (solid != 0 && h > .12) {
            double near = airVisibility(px, y[size], pz, Math.min(1.4, h));
            opacity *= 1 - Math.min(1, (h - .12) * 2.5) * (.79 - .64 * near);
        }
        alpha[size++] = (float) Math.min(1, opacity * fade);
    }

    private void copy(int i) {
        x[size] = x[i];
        y[size] = y[i];
        z[size] = z[i];
        rgb[size] = rgb[i];
        alpha[size++] = alpha[i];
    }

    private void strip(double a, double b, double v0, double v1, double h0, double h1, int color, double low,
        double high) {
        int i = size;
        point(a, v0, h0, color, low);
        point(b, v0, h0, color, low);
        point(b, v1, h1, color, high);
        copy(i);
        copy(i + 2);
        point(a, v1, h1, color, high);
    }

    private void band(double a, double b, double v0, double v1, int color, double opacity) {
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

    /** Stamped chevrons, ram teeth and the white-hot bore of the overload shot. */
    private void forge() {
        int count = compact ? 6 : lane ? 10 : cone ? 9 : skill == 3 ? 18 : 12;
        double piston = warning ? .38 + 1.8 * (1 - t) : 4.6 * burst;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + .72) / count;
            if (lane) {
                if (skill == 6) {
                    double v = warning ? .08 + t * .22 : .31 + .18 * t;
                    strip(a, b, .04, v, .05, piston, style.edge, .25, .85);
                    strip(a, b, .96, 1 - v, .05, piston, style.edge, .25, .85);
                    strip(a, b, v, v, piston, piston + .09, style.light, 1, 1);
                    strip(a, b, 1 - v, 1 - v, piston, piston + .09, style.light, 1, 1);
                } else if (skill == 7) {
                    double gap = warning ? .04 + .27 * (1 - t) : .04 + .1 * burst;
                    band(a, b, .47 - gap, .51 - gap, style.edge, .8);
                    band(a, b, .49 + gap, .53 + gap, style.edge, .8);
                    strip(a, (i + 1D) / count, .5, .5, 0, warning ? .55 : 3.8 * burst, style.light, .94, 0);
                } else {
                    // The charge's moving front covers only a short section of its original lane.
                    double u = (i + (age * .12) % 1) / count;
                    double back = Math.max(0, u - .05);
                    for (int j = 0; j < 2; j++) {
                        point(back, j == 0 ? .13 : .87, .07, style.edge, .8);
                        point(back, j == 0 ? .32 : .68, .07, style.edge, .4);
                        point(u, .5, .16, style.light, .97);
                    }
                }
            } else {
                double v = skill == 5 ? .33 + t * .48 : .9 - .57 * t;
                tooth(a, b, .9, v, cone ? .2 : piston, style.edge, .38 + .23 * heat);
                strip(a, b, .76, .76, 0, piston * (i % 2 == 0 ? 1 : .62), style.edge, .62, 0);
                if (!compact) band(a, b, .65, .69, style.light, .69);
            }
        }
        if (lane && skill == 2 && !warning) {
            double front = .26 + .74 * t;
            band(front - .06, front, 0, 1, style.light, 1);
            strip(front - .035, front, 0, 1, 1.9, 1.9, style.edge, .84, .84);
        }
    }

    /** Pairs of folded wings on rings, hatching pods on points, and a creeping split seam on lines. */
    private void brood() {
        int count = compact ? 5 : skill == 6 ? 12 : skill == 7 ? 6 : 8;
        for (int i = 0; i < count; i++) {
            double sway = Math.sin(i * 2.4 + age * .18);
            double a = i / (double) count, m = a + .5 / count, b = a + 1D / count;
            double h = .46 + .16 * sway + heat * .4 + burst * (2.5 + sway);
            if (lane) {
                double v = .5 + .17 * sway;
                tooth(a, b, .11, v, h, style.edge, .55);
                tooth(a, b, .89, v, h, style.edge, .55);
                strip(a, b, v, v, 0, h, style.light, .4, .07);
            } else if (g.inner > 0 || skill == 5) {
                double arc = (skill == 6 ? -.008 : .003) * age;
                a += arc;
                m += arc;
                b += arc;
                tooth(a, m, .29, .89, h, style.edge, .58);
                tooth(m, b, .29, .89, h, style.edge, .58);
                tooth(m - .08 / count, m + .08 / count, .22, .84, h * .85, style.light, .86);
            } else {
                double v = .65 + .08 * sway;
                // An egg swells, cracks down its seam, then sheds its two luminous halves.
                double split = warning ? 0 : .2 * t;
                for (int j = -1; j <= 1; j += 2) {
                    double hinge = m + j * split / count;
                    point(hinge, v, .06, style.edge, .28);
                    point(hinge + j * .31 / count, v + .13, h * .6, style.edge, .58);
                    point(hinge, v, h * 1.55, style.light, .43 + .23 * heat);
                    point(hinge, v, .06, style.edge, .26);
                    point(hinge + j * .31 / count, v - .14, h * .65, style.edge, .44);
                    point(hinge, v, h * 1.55, style.light, .39 + .2 * heat);
                }
                band(a, m, .29, .35, style.edge, .7);
            }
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

    /** A broken dial winds backwards at each recorded footprint. The forecast also has a forward hand. */
    private void rewind() {
        int count = compact ? 12 : 24;
        double hand = -t * 1.5;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + .72) / count;
            boolean hour = i % (count / 4) == 0;
            band(a, b, hour ? .72 : .81, .87, hour ? style.light : style.edge, .85);
            double u = hand + a, v = hand + b;
            double tail = 1 - a;
            strip(u, v, .6, .65, .08, .18 + burst * tail * 3, style.light, tail * .86, tail * .28);
            if (skill == 8) band(-v, -u, .38, .45, style.edge, tail);
        }
        for (int i = 0; i < (skill == 8 ? 2 : 1); i++) {
            double u = i == 0 ? hand : -hand;
            int color = i == 0 ? style.light : style.edge;
            tooth(u - .033, u + .033, .69, .02, .28 + burst, color, .94);
            tooth(u - .033, u + .033, .69, .81, .12, color, .94);
        }
    }

    /** Angular faults open into alternating planes. Only the rim marks the extent of the damage. */
    private void fracture() {
        int count = compact ? 6 : lane ? 20 : 16;
        double split = warning ? .22 * (1 - t) : .18 * burst;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count;
            double side = (i & 1) == 0 ? 1 : -1;
            double jag = (i % 3 == 0 ? .17 : .08) * side;
            double h = warning ? .28 + .8 * heat : burst * (i % 3 == 0 ? 8 : 4);
            if (skill == 3 || skill == 8) h += warning ? 3 * (1 - t) : 3 * burst;
            for (int j = -1; j <= 1; j += 2) {
                double v = .5 + j * split;
                int color = j > 0 ? style.light : style.edge;
                // Leave the broad glass face translucent. Only the narrow broken seam carries the hot edge.
                point(a, v + jag, .07, color, .16 + .12 * heat);
                point(b, v - jag, .07, color, .32 + .16 * heat);
                point(a + (b - a) * (j > 0 ? .29 : .71), v + .18 * j, h, color, .1);
                point(a, v + jag, .07, color, .86);
                point(b, v - jag, .07, color, .95);
                point(b, v - jag + .04 * j, .12, color, .92);
            }
            if (!compact) {
                double base = side > 0 ? .88 : .12;
                tooth(a, (a + b) * .5, base, base - side * .13, .19 + h * .36, style.edge, .76);
            }
        }
    }

    /** Two misregistered spectral images come into focus at the strike. No screen-space flash or camera shake. */
    private void mirror() {
        int count = compact ? (lane ? 5 : 8) : lane ? 24 : 16;
        double gap = warning ? .27 * (1 - t) + .02 : .3 * t;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count, b = (i + 1D) / count;
            double split = (i % 4 == 1 ? .6 : 1) * gap;
            for (int side = -1; side <= 1; side += 2) {
                int color = side > 0 ? style.edge : style.light;
                double v = .5 + side * split;
                if (lane) {
                    // Offset bars turn into a single fault, then separate vertically like panes of glass.
                    double h = warning ? .23 + heat * .62 : burst * (i % 3 == 0 ? 4.5 : 2.3);
                    band(a, b - .003, v - .037, v + .037, color, .72);
                    strip(a, b - .003, v, v, .05, h, color, .52, .04);
                    if (skill == 4) band(a, a + .009, .15, .85, color, .48);
                } else if (cone) {
                    double r = .8 - .44 * Math.sin(Math.PI * a);
                    double s = .8 - .44 * Math.sin(Math.PI * b);
                    double d = side * (.08 + split) * Math.sin(a * Math.PI);
                    double e = side * (.08 + split) * Math.sin(b * Math.PI);
                    point(a, r + d, .16, color, .8);
                    point(b, s + e, .16, color, .8);
                    point(a, r + d + .05, .19 + burst * 3, color, .6);
                    point(a, r + d + .05, .19 + burst * 3, color, .6);
                    point(b, s + e, .16, color, .8);
                    point(b, s + e + .05, .19 + burst * 3, color, .6);
                } else if (g.inner > 0 || skill == 3) {
                    double spin = side * .003 * age;
                    band(a + spin, b + spin - .008, v - .05, v + .05, color, .83);
                    strip(a + spin, b + spin - .008, v, v, .04, .6 + burst * 3, color, .5, 0);
                } else {
                    double shift = side * gap * .24;
                    double iris = .35 + side * split;
                    tooth(a + shift, b + shift, .74, iris, .3 + 2.6 * burst, color, .42);
                    band(a + shift, b + shift - .01, iris, iris + .045, color, .88);
                    if (skill == 5 && i % 2 == 0) strip(a, b, .76, .76, .06, 1.7 + 3.3 * burst, color, .57, 0);
                }
            }
        }
        if (cone) {
            tooth(.44, .56, .5, .26, 1.3, style.light, .84);
            tooth(.44, .56, .5, .64, 1.3, style.light, .84);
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

    private void crystal(double px, double py, double pz, double width, double height, double turn, double glow) {
        glow *= airVisibility(px, py, pz, height);
        if (glow <= 0) return;
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2;
            double dx = Math.cos(a) * width, dz = Math.sin(a) * width;
            int start = size;
            air(px + dx, py, pz + dz, style.edge, glow * .45);
            air(px - dz, py, pz + dx, style.edge, glow * .86);
            air(px, py + height, pz, style.light, glow);
            copy(start);
            copy(start + 1);
            air(px, py - height, pz, style.light, glow * .82);
        }
    }

    /** Airborne ornament never adds another ground marker. All paths end on the server's locked strike. */
    void flight(double sx, double sy, double sz, int direction) {
        if (size == 0) return;
        if (style == Style.HIVE && warning && g.shape == CombatGeometry.POINT) {
            double progress = Math.max(0, (t - .25) / .75);
            for (int i = 0; i < (compact ? 1 : 6); i++) {
                double u = progress - .038 * i;
                if (u < 0) break;
                double h = sy + (g.y - sy) * u + 22 * u * (1 - u);
                double w = .67 - i * .097;
                crystal(sx + (g.x - sx) * u, h + .45, sz + (g.z - sz) * u, w, w * 1.4, age * .13, .67 - .11 * i);
            }
        }
        if (style == Style.COURT && warning && direction == 1) {
            // Paired brackets follow the projected footprint, including the last locked position.
            for (int i = 0; i < 4; i++) {
                double u = lane ? .45 + .1 * (i / 2) : i * .25 + age * .005;
                double v = lane && i % 2 == 0 ? .08 : .92;
                double du = lane ? .023 : .04;
                tooth(u - du, u + du, v, .5, .9 + heat, style.light, .96);
                tooth(u - du, u + du, v, .5, .55 + heat, style.edge, .94);
            }
        }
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
