// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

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

        double floor(double x, double y, double z);
    }

    static final int LIMIT = 2304, COMPACT_LIMIT = 480;
    private static final double TAU = Math.PI * 2;
    final double[] x = new double[LIMIT], y = new double[LIMIT], z = new double[LIMIT];
    final int[] rgb = new int[LIMIT];
    final float[] alpha = new float[LIMIT];
    int size, fill, solid;
    private final Ground ground;
    private CombatGeometry g;
    private Style style;
    private boolean lane, cone, domain, warning, compact;
    private int skill, segments;
    private double hx, hz, angle, ux, uz, length, age, t, fade, heat, burst;
    private double eyeX, eyeY, eyeZ;

    BossFieldMesh(Ground ground) {
        this.ground = ground;
    }

    void build(Style style, CombatGeometry area, int skill, int stage, double age, int duration, boolean compact,
        double halfX, double halfZ) {
        this.style = style;
        this.g = area;
        this.skill = skill;
        this.compact = compact;
        this.age = age;
        size = fill = solid = 0;
        warning = stage == 0;
        lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        cone = g.shape == CombatGeometry.CONE;
        domain = style == Style.ROYAL && skill == 4 && g.shape == CombatGeometry.CIRCLE;
        hx = halfX;
        hz = halfZ;
        t = Math.min(1, Math.max(0, age / Math.max(1, duration)));
        fade = warning ? 1 : 1 - t;
        // Staggered hazards brighten on the last ten ticks of their own clock, never the entity's next cast.
        heat = warning ? Math.max(0, 1 - (duration - age) / 10) : fade;
        burst = warning ? 0 : Math.sin(Math.PI * Math.sqrt(t));
        angle = Math.atan2(g.tz - g.z, g.tx - g.x);
        length = Math.hypot(g.tx - g.x, g.tz - g.z);
        ux = Math.cos(angle);
        uz = Math.sin(angle);
        segments = compact ? 16 : lane || cone ? 32 : 48;
        if (g.radius <= 0 || g.inner >= g.radius && !lane || fade <= 0) return;
        floorMarks();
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
        y[size] = ground.floor(px, g.y, pz) + .105 + h;
        z[size] = pz;
        rgb[size] = color;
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
            double progress = warning ? t : 1;
            int edge = b <= progress ? style.light : style.edge;
            band(a, b, 1 - lip, 1, edge, .86);
            if (hollow) band(a, b, min, min + lip, edge, .9);
            if (compact) continue;
            // Subtle vertical edge stays visible at eye level and reads on bright floors.
            double height = .19 + heat * .32 + burst * .85;
            strip(a, b, 1, 1, .03, height, style.edge, .65, 0);
            if (hollow) strip(a, b, min, min, .03, height, style.edge, .55, 0);
            if (warning && i % 2 == 0) band(a, b, 1 - lip * 2.7, 1 - lip * 1.7, style.edge, .63);
        }
        if (lane || cone) {
            double end = lane ? Math.min(.05, .26 / Math.max(.01, length)) : .01;
            band(0, end, 0, 1, style.light, .8);
            band(1 - end, 1, 0, 1, style.light, .8);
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
                tooth(a, b, .9, v, cone ? .2 : piston, style.edge, .79);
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
                    point(hinge + j * .31 / count, v + .13, h * .6, style.edge, .88);
                    point(hinge, v, h * 1.55, style.light, .82);
                    point(hinge, v, .06, style.edge, .26);
                    point(hinge + j * .31 / count, v - .14, h * .65, style.edge, .44);
                    point(hinge, v, h * 1.55, style.light, .72);
                }
                band(a, m, .29, .35, style.edge, .7);
            }
        }
    }

    /** Interlocking amber diadem, descending teeth of the press, and paired long sword cuts. */
    private void crown() {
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
                double h = warning && skill == 1 ? .46 + 4 * (1 - t) : .47 + heat * .45 + burst * 2.5;
                strip(a, b, .76, .76, .04, h, style.edge, .09, .39);
                strip(a, b, .76, .76, h, h + .085, style.light, .93, .93);
                double peak = h + (i % 3 == 0 ? 1 : .45);
                point(a, .76, h, style.edge, .33);
                point(m, .8, peak, style.light, .96);
                point(b, .76, h, style.edge, .33);
                if (g.inner > 0) tooth(a, b, .1, .36, .56, style.light, .58);
            }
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
                point(a, v + jag, .07, color, .86);
                point(b, v - jag, .07, color, .95);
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
        double dxEye = px - eyeX, dyEye = py - eyeY, dzEye = pz - eyeZ;
        double d2 = dxEye * dxEye + dyEye * dyEye + dzEye * dzEye;
        double near = Math.max(1.2, height * 1.18);
        double full = near + Math.max(3.6, height * 2.1);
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
    void flight(double sx, double sy, double sz, double meteorTick, int direction) {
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
        if (style != Style.ROYAL) return;
        if (skill == 3 && warning) {
            double height = g.y + RoyalSkillVisual.meteorHeight(meteorTick) + 1.5;
            crystal(g.x, height, g.z, 1.8, 2.3, meteorTick * .08, .93);
            if (compact) return;
            for (int i = 0; i < 8; i++) {
                double a = i * TAU / 8 + meteorTick * .09;
                crystal(g.x + Math.cos(a) * 2, height + Math.sin(a * 2), g.z + Math.sin(a) * 2, .3, .75, a, .9);
            }
            for (int i = 0; i < 3; i++) crystal(g.x, height + 2 + i * 1.6, g.z, 1 - i * .26, 1.8, i, .34 - .1 * i);
        } else if (skill == 5) {
            double[] d = RoyalSkillVisual.direction(direction);
            double scale = Math.min(1.3, (g.radius - g.inner) * .35);
            // Moving arrowheads, including the vertical variant, all start inside the dangerous annulus.
            for (int i = 0; i < 3; i++) {
                double u = (age * .038 + i / 3D) % 1;
                double r = g.inner + scale + u * Math.max(0, g.radius - g.inner - scale * 1.35);
                double px = g.x + d[0] * r, py = g.y + .8 + d[1] * r, pz = g.z + d[2] * r;
                double dx = d[0] * scale, dy = d[1] * scale, dz = d[2] * scale;
                air(px, py, pz, style.light, 1);
                air(px - dx + (dz + dy) * .5, py - dy, pz - dz + dx * .5, style.light, .74);
                air(px - dx - (dz + dy) * .5, py - dy, pz - dz - dx * .5, style.light, .74);
                air(px, py, pz, style.edge, .95);
                air(px - dx, py - dy + (dx + dz) * .5, pz - dz + dy * .5, style.light, .75);
                air(px - dx, py - dy - (dx + dz) * .5, pz - dz - dy * .5, style.light, .75);
            }
        } else if (skill == 7 && g.shape == CombatGeometry.POINT) {
            crystal(g.x, g.y + 1.3 + (warning ? 3 * (1 - t) : 0), g.z, .4, 1.3, age * .23, .95);
        }
    }
}
