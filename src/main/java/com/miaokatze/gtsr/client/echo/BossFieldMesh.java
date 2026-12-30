// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

/**
 * One server strike, including its own countdown. Coordinates are longitudinal / lateral for lanes and
 * angular / radial otherwise. Both axes run from zero to one.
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
    private final Ground ground;
    private final FoundryContact contact = new FoundryContact(this);
    private CombatGeometry g;
    private Style style;
    private boolean lane, cone, warning, compact;
    private int skill, segments;
    private double angle, ux, uz, length, age, t, fade, heat, burst;
    private double eyeX, eyeY, eyeZ;
    private double refuge;

    BossFieldMesh(Ground ground) {
        this.ground = ground;
    }

    /** The second beat is contact only. It must never catch another player. */
    static boolean throneSlam(Style style, int skill, int sequence) {
        return style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE && (sequence & 31) / 4 == 1;
    }

    void build(Style style, CombatGeometry area, int skill, int stage, double age, int duration, boolean compact,
        int sequence) {
        begin(style, area, skill, stage, age, duration, compact);
        if (g.radius <= 0 || g.inner >= g.radius && !lane || fade <= 0) return;
        if (style == Style.COURT && skill == CourtClock.FOLD && lane) {
            fold(duration);
            clipSurface(1);
        } else if (style == Style.HIVE) {
            brood();
        } else if (style == Style.FOUNDRY && FoundryContact.accepts(skill, area)) {
            forge();
        } else if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_VERDICT
            && (lane || g.shape == CombatGeometry.POINT || g.shape == CombatGeometry.RING)) {
                verdict((sequence & 31) / 4);
                solid = size;
            } else
            if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE && !lane && !cone && g.inner == 0) {
                if (!warning) fade = Math.max(0, 1 - age / 2);
                if (fade == 0) return;
                throneRim(warning ? Math.max(0, 1 - (duration - age) / ArenaSurface.DRIFT) : 1);
                solid = size;
            }
    }

    /** The squad uses the same footprint, clipping and camera attenuation, without a boss shader. */
    void squad(SquadMark mark, CombatGeometry area, int stage, double age, int duration, boolean compact) {
        begin(null, area, 0, stage, age, duration, compact);
        if (area.radius <= 0 || area.inner >= area.radius && !lane || fade <= 0) return;
        segments = lane || cone ? compact ? 6 : 14 : compact ? 16 : 32;
        refuge = lane ? 0 : innerChord();
        if (refuge >= 1) return;
        mark.paint(this, area, lane, cone, warning, segments, t, heat, burst);
        clipSurface(1);
    }

    private void begin(Style style, CombatGeometry area, int skill, int stage, double age, int duration,
        boolean compact) {
        this.style = style;
        this.g = area;
        this.skill = skill;
        this.compact = compact;
        this.age = age;
        size = fill = solid = 0;
        warning = stage == 0;
        lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        cone = g.shape == CombatGeometry.CONE;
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

    double floor(double px, double pz) {
        double top = ground.floor(px, g.y, pz);
        // V3 terraces rise two blocks. Only a column continuing above that surface would pull the
        // neighbouring strip up the wall. An unloaded column also returns the rising probe ceiling.
        if ((style == Style.ROYAL || style == Style.FOUNDRY) && top > g.y + 1 && ground.floor(px, g.y + 1, pz) > top)
            return g.y;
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
            px = g.x + Math.cos(a) * r;
            pz = g.z + Math.sin(a) * r;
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
        boolean clipped = (style == null || style == Style.HIVE || style == Style.COURT) && Math.abs(support - g.y) > 1;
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

    /** The catch paints a rim. The landing only throws loose leaves and dust. */
    void gravity(CombatGeometry area, int sequence, int stage, double clock, int duration, boolean compact,
        int particles) {
        boolean slam = throneSlam(Style.ROYAL, EntitySilentKing.SKILL_THRONE, sequence);
        if (slam) {
            size = fill = solid = 0;
            style = Style.ROYAL;
        } else build(Style.ROYAL, area, EntitySilentKing.SKILL_THRONE, stage, clock, duration, compact, sequence);
        if (particles >= 2 || area.inner > 0 || stage > 1 || slam && stage == 0) return;
        int count = (compact ? 24 : 88) >> particles;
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
            else leaf(elapsed, dx, dz, r, u, w, (i & 3) == 0);
        }
    }

    /** Light material lifts before the boards. Momentum carries it past the grip, then it hangs on the same beat. */
    private void leaf(double time, double dx, double dz, double r, double u, double w, boolean broad) {
        double begin = -14 + 10 * w, end = RoyalGravity.HOLD + u * .6;
        if (time <= begin || time >= end + 3) return;
        double lift = Math.min(1, (time - begin) / (6 + 3 * r - begin));
        double rise = lift * lift * (3 - 2 * lift);
        double fall = Math.min(1, Math.max(0, (time - RoyalGravity.FALL) / (end - RoyalGravity.FALL)));
        double radial = g.radius * (.45 + .52 * r) - .31 * rise * (1 - fall);
        double sweep = .21 * Math.sin(6 * u + rise * 3) * rise;
        double px = g.x + dx * radial - dz * sweep, pz = g.z + dz * radial + dx * sweep;
        double height = (.42 + u * u * 3.96) * rise * (1 - fall * fall);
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

    /** Under the falling bricks only the actual hit edges survive. Beat three is a grab, not a strike. */
    private void verdict(int beat) {
        if (!warning && age >= 5) return;
        boolean gather = beat == 3;
        int color = gather ? 0x8BD1AF : 0xF3BE79;
        boundary(color);
        double strength = warning ? .45 + .45 * heat : .86 * (1 - age / 5);
        double inner = lane ? 0 : innerChord();
        double width = Math.min(.08, (warning ? .13 : .28) / (lane ? 2 * g.radius : g.radius - g.inner));
        if (!compact || !warning) for (int i = 0; i < segments; i++) {
            double a = (double) i / segments, b = (i + 1D) / segments;
            band(a, b, 1 - width, 1, color, strength);
            if (lane || g.inner > 0) band(a, b, inner, inner + width, color, strength);
        }
        if (lane) {
            double cap = Math.min(.04, .14 / Math.max(.01, length));
            band(0, cap, 0, 1, color, strength);
            band(1 - cap, 1, 0, 1, color, strength);
        }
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

    /**
     * Small landing marks. The outer damage outline never moves. A new impact packet starts
     * where the warning ends, so even a short cast gets a readable contact frame.
     */
    private void strikeSeal() {
        int count = style == Style.HIVE ? 6 : 4;
        double travel = warning ? 1 - t * t : 1 - fade * fade * fade;
        double scale = Math.min(1, 4 / g.radius);
        double radius = (.12 + .32 * travel) * scale;
        double glow = .52 + .44 * heat;
        for (int i = 0; i < count; i++) {
            double u = i / (double) count;
            if (style == Style.HIVE) {
                // Six pointed petals split apart from the cell.
                double tip = radius + (.11 + .08 * travel) * scale;
                tooth(u - .056, u + .056, radius, tip, .09 + .22 * burst, style.edge, glow);
                tooth(u - .056, u + .056, radius, radius * .52, .07, style.light, glow);
            } else {
                // Opposed, square-ended jaws close over the heated die.
                band(u - .055, u + .055, radius, radius + .08 * scale, style.light, glow);
                band(u - .023, u + .023, radius + .08 * scale, radius + .17 * scale, style.edge, glow);
            }
        }
    }

    /** Dark rolled steel carries a filament on the danger side only. No translucent fill across the aisle. */
    private void forge() {
        if (!warning && compact && lane) segments = 8;
        double width = lane ? 2 * g.radius : g.radius;
        double lip = Math.min(.064, .16 / width);
        if (skill == 2 && !warning) fade = 1;
        double hot = warning || skill == 2 ? 1 : Math.max(0, 1 - age / 3.5);
        double shoe = warning && !compact ? Math.min(.27, .93 / width) : Math.min(.18, lip * 2.6);
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, 1 - shoe, 1, 0, 0, style.base, .2, .88);
            if (lane || g.inner > 0) strip(a, b, 0, shoe, 0, 0, style.base, .88, .2);
        }
        fill = size;
        int span = segments / 4;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            int metal = hot == 0 ? 0x4B4742 : !warning || i % span + 1 <= t * span ? style.light : style.edge;
            double glow = .35 + .57 * hot;
            band(a, b, 1 - lip, 1, metal, glow);
            if (lane || g.inner > 0) band(a, b, 0, lip, metal, glow);
        }
        if (lane) {
            double end = Math.min(.06, .18 / Math.max(.01, length));
            band(0, end, 0, 1, style.edge, .82 * hot);
            band(1 - end, 1, 0, 1, style.light, .88 * hot);
        } else if (!compact && g.inner == 0) {
            strikeSeal();
            // A bevelled hammer face fills the space between the converging jaw marks.
            double die = (.11 + .29 * (warning ? 1 - t * t : 1 - fade * fade * fade)) * Math.min(1, 4 / g.radius);
            for (int i = 0; i < 4; i++) {
                double a = i * .25 + .125;
                point(a, die, .016, KEYLINE, .74);
                point(a + .25, die, .016, KEYLINE, .74);
                point(a, 0, .016, KEYLINE, .36);
            }
        }
        solid = size;
        if (!warning) {
            contact.draw(g, skill, age, compact, ux, uz, length, eyeX, eyeY, eyeZ);
            return;
        }
        int count = compact ? 4 : lane ? 12 : 16;
        for (int i = 0; i < count; i++) {
            double a = (i + .13) / count, b = (i + .78) / count;
            if (lane) {
                double back = a + (b - a) * .38 * t;
                for (int side = 1; side >= -1; side -= 2) {
                    point(back, .5 + side * .39, .05, style.edge, .84);
                    point(back, .5 + side * .28, .05, style.edge, .36);
                    point(b, .5 + side * .04, .15, style.light, .91);
                }
            } else tooth(a, b, .94, .72, .14 + .15 * heat, style.edge, .7);
        }
    }

    final HiveField hive = new HiveField(this);

    void hiveSurface(CombatGeometry area) {
        size = fill = solid = 0;
        style = Style.HIVE;
        g = area;
        fade = 1;
    }

    /** The split-shell warning and its inlay share the same unbroken wax edge. */
    private void brood() {
        boolean opposed = lane || g.inner > 0;
        int tint = style.edge;
        double width = lane ? 2 * g.radius : g.radius - g.inner;
        double seam = Math.min(.075, .19 / width);
        double inner = g.inner == 0 ? 0 : Math.min(.2, g.inner * (1 / Math.cos(Math.PI / segments) - 1) / width);
        double lip = warning && !compact && skill == HiveClock.SPORE ? Math.min(.31, .88 / width) : 2.9 * seam;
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
            int edge = load == 0 ? 0x62576B : ready ? style.light : tint;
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
        if (skill == HiveClock.SPORE) {
            double v = .65, arc = Math.min(.29 / 6, .86 / (TAU * Math.max(1, g.inner + v * width)));
            double half = Math.min(.154, .95 / width);
            double h = .19 + .38 * heat + .57 * burst;
            for (int i = 0; i < 6; i++) {
                double u = (i + .5) / 6;
                if (!compact) comb(u, v, arc, half, .07 + .105 * burst, tint);
                for (int side = -1; side <= 1; side += 2) {
                    double shoulder = u + side * arc;
                    point(shoulder, v + .5 * half, .08, tint, .26);
                    point(u + side * .4 * arc, v, .086, tint, .84);
                    point(u, v - .79 * half, h, style.light, .92);
                    if (!compact) {
                        point(u, v - .66 * half, h * .71, style.light, .94);
                        point(u + side * .18 * arc, v - .85 * half, h, tint, .76);
                        point(u + side * arc * burst, v - (1.24 + .43 * burst) * half, h + .14 * heat, tint, .15);
                    }
                }
            }
        }
        clipSurface(1);
    }

    /** Discard whole triangles over a drop, never interpolate down to a lower floor. */
    private void clipSurface(double reach) {
        for (int i = 0; i < size; i += 3) {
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

    /** A fixed bevel rides the moving C4 crease. Both lips light up in the last six ticks. */
    private void fold(int duration) {
        double width = 2 * g.radius;
        double lip = Math.min(.08, .15 / width);
        double left = warning ? duration - age : 0;
        double execution = Math.min(1, Math.max(0, 1 - left / CourtClock.FREEZE));
        if (!warning) fade = 1;
        double edge = .68 + .32 * execution;
        double bevel = warning && !compact ? Math.min(.14, 1.3 / width) : 2.7 * lip;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1D) / segments;
            strip(a, b, 1 - bevel, 1, 0, 0, style.base, .17, .92);
            strip(a, b, 0, bevel, 0, 0, style.base, .92, .17);
        }
        fill = size;
        int span = segments / 4;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + .97) / segments;
            int color = i % span + 1 <= span * execution ? style.light : style.edge;
            band(a, b, 1 - lip, 1, color, edge);
            band(a, b, 0, lip, color, edge);
        }
        band(0, .0022, 0, 1, style.edge, .67);
        band(.9978, 1, 0, 1, style.edge, .67);
        solid = size;
        // The glint on each side indicates travel before the first slab lifts.
        double sweep = warning ? age % 22 / 22 : .82;
        double head = Math.max(0, sweep - .048), tail = Math.min(1, sweep + .048);
        strip(head, tail, 0, 1.16 * lip, .016, .021, style.light, .25, .92);
        strip(head, tail, 1 - 1.16 * lip, 1, .016, .021, style.light, .92, .25);
    }

    void air(double px, double py, double pz, int color, double opacity) {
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
}
