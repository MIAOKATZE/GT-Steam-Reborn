// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;

import org.joml.Vector3d;
import org.joml.Vector4d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.FoundryMotion;
import com.miaokatze.gtsr.client.encounter.TechniqueLight;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;
import com.miaokatze.miaokatzecore.client.render.GlScope;

/** One anchored batch for moving steel and flowing metal. No world edit, persistent particle or timer. */
final class FoundryScene extends BattlefieldScenes.Scene {

    private static final int OXIDE = 0x723B2C, RIM = 0xFF8539, EDGE = 0xFFDC83;
    private final FoundryMotion motion;
    private final MoltenCut lipA, lipB;
    private final Vector3d tip = new Vector3d(), head = new Vector3d();
    private final Vector4d basis = new Vector4d();
    private final BlockMotionSample[] paving;
    private final double[] start;
    private final double[] pose = new double[12];
    private final int first, last;
    private EntityOldEcho owner;
    private int cursor, detail;
    private double pouredAt, flow;

    FoundryScene(CombatEffects.Signal signal) {
        super(signal);
        first = FoundryClock.contact(skill, 0);
        last = FoundryClock.through(skill);
        motion = skill >= 5 && skill <= 7 ? new FoundryMotion() : null;
        lipA = skill == 5 || skill == 7 ? new MoltenCut() : null;
        lipB = lipA == null ? null : new MoltenCut();
        int count = switch (skill) {
            case 4 -> 39;
            case 5 -> 14;
            case 7 -> 18;
            case 8 -> 20;
            case 10 -> 29;
            default -> 0;
        };
        paving = new BlockMotionSample[count];
        start = new double[count];
    }

    @Override
    void orient(Entity e) {
        super.orient(e);
        owner = (EntityOldEcho) e;
    }

    private int stop() {
        return owner == null ? 0 : FoundryClock.stopped(owner.foundryFlags());
    }

    @Override
    int probe(WorldClient world, int budget) {
        int before = cursor;
        while (cursor < paving.length && cursor - before < budget) {
            int n = cursor++;
            double s = (n & 1) == 0 ? -1 : 1, a, z;
            if (skill == 4) {
                a = (n / 3 - 6) * 2;
                z = FoundryClock.JAW_Z + (n % 3 - 1) * (FoundryClock.JAW_DEPTH - .5);
                start[n] = first + Math.min(21, 2.36 * (12 - Math.abs(a))) + .35 * (n % 3);
            } else if (skill == 7) {
                a = (FoundryClock.SLAG_HALF + .3) * s;
                z = FoundryClock.SLAG_MIN + .5 + n * 1.58;
                start[n] = first + n * .09;
            } else if (skill == 10) {
                a = n < 22 ? (FoundryClock.FALL_HALF + .17) * s : (n - 25) * 3.16;
                z = n < 22 ? 1 + n / 2 * 2 : FoundryClock.FALL_MAX + .14;
                start[n] = first + .25 * (n % 6);
            } else {
                double u = (n + .5) / paving.length;
                start[n] = first + u * (last - first);
                double angle = Math.toRadians(FoundryClock.angle(skill, start[n]));
                double radius = FoundryClock.inner(skill) + .95
                    + (FoundryClock.outer(skill) - FoundryClock.inner(skill) - 2) * ((.618 * n) % 1);
                a = radius * Math.sin(angle);
                z = radius * Math.cos(angle);
            }
            paving[n] = sample(world, a, z);
        }
        return cursor - before;
    }

    @Override
    void draw(RuinBatch b, double t) {
        detail = b.detail;
        flow = 0;
        int stop = stop();
        if (skill == 4 || skill == 7 || skill == 10) {
            double w = skill == 4 ? FoundryClock.JAW_START + FoundryClock.JAW
                : skill == 7 ? FoundryClock.SLAG_HALF : FoundryClock.FALL_HALF;
            double lo = skill == 4 ? FoundryClock.JAW_MIN : skill == 7 ? FoundryClock.SLAG_MIN : 0;
            double hi = skill == 4 ? FoundryClock.JAW_MAX : skill == 7 ? FoundryClock.SLAG_MAX : FoundryClock.FALL_MAX;
            if (t < first) boundary(b, w, lo, hi, t);
            if (skill == 4) press(b, t);
            else if (skill == 7) channel(b, t);
            else if (t >= first) {
                if (t < last) boundary(b, FoundryClock.SHOCK_HALF, 0, FoundryClock.SHOCK_MAX, t);
                boolean shock = t >= last;
                double age = t - (shock ? last : first);
                if (age < 14) {
                    spall(b, age);
                    buckle(
                        b,
                        age,
                        shock ? FoundryClock.SHOCK_HALF : FoundryClock.FALL_HALF,
                        shock ? FoundryClock.SHOCK_MAX : FoundryClock.FALL_MAX);
                }
            }
        } else if (skill == 5 || skill == 8) {
            sweep(b, t, stop);
        } else if (skill == FoundryClock.VENT) {
            for (int i = 0; i < 3; i++) pressure(
                b,
                t,
                FoundryClock.warning(skill, i),
                FoundryClock.contact(skill, i),
                FoundryClock.ventInner(i),
                FoundryClock.ventOuter(i));
        } else if (skill == FoundryClock.TOW && stop == 0) {
            pressure(b, t, 0, first, 0, FoundryClock.LAND_RADIUS);
            anchor(b, t);
            if (t >= first) sweep(b, t, 0);
        }
        for (int i = 0; i < cursor; i++) {
            if (paving[i] == null || t <= start[i] || stop > 0 && start[i] >= stop) continue;
            double elapsed = t - start[i];
            if (skill == FoundryClock.SLAG && t <= last)
                elapsed -= FoundryClock.slagBeat((int) t) * FoundryClock.SLAG_STEP;
            if (skill == FoundryClock.FALL && t >= last) elapsed -= last - first;
            if (elapsed <= 0) continue;
            double age = elapsed / (skill == 5 || skill == 7 ? 6.5 : 7.5);
            if (age < 1) lift(b, paving[i], MiaoBlockMotion.pulse(age));
        }
    }

    /** Transform the native sample basis back into the cast frame. The block keeps its own grid alignment. */
    private void lift(RuinBatch b, BlockMotionSample tile, double u) {
        double a = (tile.centerX - x) * ux + (tile.centerZ - z) * uz;
        double along = (tile.centerX - x) * fx + (tile.centerZ - z) * fz;
        double dx = skill == 4 ? -a : skill == 8 ? along : a;
        double dz = skill == 10 ? along - 8 : skill == 5 ? along : skill == 8 ? -a : 0;
        double wx = dx * ux + dz * fx, wz = dx * uz + dz * fz;
        double height = skill == 10 ? 3.08 : skill == 4 ? 1.68 : skill == 8 ? 1.37 : .51;
        if (!tile.motion.sample(height * u, 27 * height * u, wx, wz)) return;
        AxisAlignedBB cell = tile.box(0);
        double cx = tile.centerX, cy = (cell.minY + cell.maxY) * .5, cz = tile.centerZ;
        double w = cell.maxX - cell.minX, h = cell.maxY - cell.minY, d = cell.maxZ - cell.minZ;
        tile.motion.transform(cx, cy, cz, pose, 0);
        tile.motion.transform(cx + 1, cy, cz, pose, 3);
        tile.motion.transform(cx, cy + 1, cz, pose, 6);
        tile.motion.transform(cx, cy, cz + 1, pose, 9);
        b.transform.translation(a, tile.top - y + .008, along)
            .rotateY(-Math.atan2(fx, fz));
        b.box(Skin.IRON, tile, w, .013, d, 1 - u * .77, 0);
        for (int i = 3; i < pose.length; i += 3) {
            double mx = pose[i] - pose[0], mz = pose[i + 2] - pose[2];
            b.transform.setColumn(i / 3 - 1, basis.set(mx * ux + mz * uz, pose[i + 1] - pose[1], mx * fx + mz * fz, 0));
        }
        b.transform.setTranslation(a, pose[1] - y, along);
        if (skill == 4) b.transform.m30(a - Math.copySign(.65 * u, a));
        if (skill == 10 && b.detail > 0 && Math.hypot(b.eyeX - a, b.eyeZ - along) > 22) {
            b.transform.translate(0, (h - .09) * .5, 0);
            h = .09;
        }
        b.box(Skin.IRON, tile, w, h, d, 1, skill == 7 || skill == 5 ? u * .5 : 0);
    }

    private void boundary(RuinBatch b, double half, double lo, double hi, double t) {
        double width = .14 + .13 * smooth(t, first - 12, first);
        for (int side = -1; side <= 1; side += 2) {
            stroke(b, side * half, lo, side * half, hi, width, .046, RIM);
            stroke(b, -half, side < 0 ? lo : hi, half, side < 0 ? lo : hi, width, .049, RIM);
            for (int i = 0; i < 3; i++) {
                double u = (t * .033 + i / 3D) % 1;
                if (skill == 4) {
                    double x = side * (half - .9 - (half - 1.15) * u);
                    stroke(b, x + side * .74, lo + .81, x, FoundryClock.JAW_Z, width, .055, EDGE);
                    stroke(b, x + side * .74, hi - .81, x, FoundryClock.JAW_Z, width, .055, EDGE);
                } else {
                    double z = lo + .86 + (hi - lo - 2) * u;
                    stroke(b, side * (half - .34), z - .58, side * (half - .34), z + .58, width, .059, EDGE);
                }
            }
        }
    }

    private static void press(RuinBatch b, double t) {
        if (t < 42 || t >= 76) return;
        double x = Math.max(.07, FoundryClock.jaw(t) - FoundryClock.JAW);
        double cool = 1 - smooth(t, 63, 75);
        for (int side = -1; side <= 1; side += 2) {
            if (t < 64) stroke(b, side * x, FoundryClock.JAW_MIN, side * x, FoundryClock.JAW_MAX, .19, .124, EDGE);
            for (int j = 0; j <= 5; j++) {
                double z = FoundryClock.JAW_MIN + 2 * j;
                double tail = side
                    * Math.min(FoundryClock.JAW_START + FoundryClock.JAW, x + 3.65 + .68 * Math.sin(j * 8));
                stroke(b, side * x, z, tail, z, .18 * cool, .055, t < 64 ? RIM : OXIDE);
            }
            if (t < 64) scrape(b, side * x, FoundryClock.JAW_Z, side * Math.PI * .5, t - 42, 1.47);
        }
        if (t >= 63)
            stroke(b, 0, FoundryClock.JAW_MIN, 0, FoundryClock.JAW_MAX, .45 * (1 - smooth(t, 63, 68)), .17, 0xFFFFCF);
    }

    /** A double rim marks the safe bore and the far edge. Rivets climb out of the deck on release. */
    private void pressure(RuinBatch b, double t, int warning, int strike, double inner, double outer) {
        if (t < warning || t >= strike + 13) return;
        double age = t - strike, fuse = unit(t, warning, strike), burst = smooth(age, 0, 12);
        double heat = 1 - burst;
        int sides = b.detail == 2 ? 48 : 80;
        double rim = age < 0 ? .09 + .12 * fuse : .39 * heat;
        double rail = inner + (outer - inner) * fuse;
        boolean steam = skill == FoundryClock.VENT;
        if (steam && age < 0) rim = .19 + .28 * fuse;
        // Thicker warnings grow into the danger band, leaving both safe sides untouched.
        double high = outer - .5 * rim, low = inner + .5 * rim;
        double front = steam ? front(inner, outer, age) : inner + .7 + (outer - inner - 1.6) * burst;
        for (int i = 0; i < sides; i++) {
            double a = i * (2 * Math.PI / sides), next = (i + 1) * (2 * Math.PI / sides);
            double x = Math.sin(a), z = Math.cos(a), dx = Math.sin(next), dz = Math.cos(next);
            int color = age >= 0 ? OXIDE : i < sides * fuse ? EDGE : RIM;
            stroke(b, x * high, z * high, dx * high, dz * high, rim, .071, color);
            if (inner > 0) stroke(b, x * low, z * low, dx * low, dz * low, rim, .071, color);
            if (age < 0) {
                if (i % 2 == 0) stroke(b, x * rail, z * rail, dx * rail, dz * rail, .14, .106, EDGE);
                if (i % 4 == 0) {
                    double span = outer - .8 - .66 * Math.sin(t * .26);
                    stroke(b, x * span, z * span, x * (outer - .13), z * (outer - .13), rim, .087, RIM);
                }
                continue;
            }
            double height = (1.2 + 2.3 * Math.abs(Math.sin(i * 6.73))) * 4 * burst * heat;
            if (steam) {
                // Incandescent lower lip. It survives minimum particles and never rises across the eye.
                if (heat <= .002) continue;
                double crest = .12 + heat * (.47 + .23 * Math.sin(11 * a + age));
                double nextCrest = .12 + heat * (.47 + .23 * Math.sin(11 * next + age));
                double far = Math.min(outer, front + .52 * heat);
                double near = Math.max(inner, front - .92 * heat);
                IIcon skin = b.icon(Skin.EMBER);
                b.transform.identity();
                b.face(0xF000F0);
                b.vertex(skin, x * near, .12, z * near, 0, 0, RIM);
                b.vertex(skin, dx * near, .12, dz * near, 1, 0, RIM);
                b.vertex(skin, dx * far, nextCrest, dz * far, 1, 1, 0xFFFCE5);
                b.vertex(skin, x * far, crest, z * far, 0, 1, 0xFFFCE5);
                if (i % 3 == 0 && b.detail < 2) {
                    double scatter = inner + (outer - inner) * (.32 + .53 * burst);
                    b.transform.translation(x * scatter, .2 + 1.43 * height, z * scatter)
                        .rotateY(a + burst * 3)
                        .rotateX(1.66 * burst + i);
                    b.box(Skin.HULL, null, .91 * heat, .42 * heat, .72 * heat, 1, heat);
                }
            } else stroke(b, x * front, z * front, x * outer, z * outer, .37 * heat, .12, EDGE);
            if (i % 2 == 0) {
                b.transform.translation(x * front, height + .16, z * front)
                    .rotateY(a)
                    .rotateX(-.33 - burst * 2.11);
                b.box(Skin.EMBER, null, .19 + .45 * heat, .31 * heat, .95 * heat, .93, heat);
            }
        }
    }

    private static double front(double inner, double outer, double age) {
        double start = inner == 0 ? 3.6 : inner + .8;
        double elapsed = unit(age, 0, 10);
        return start + (outer - .51 - start) * elapsed * (2 - elapsed);
    }

    /** Both skids converge on the announced landing. The wrist remains planted off the player's centre. */
    private void anchor(RuinBatch b, double t) {
        if (t >= FoundryClock.LAND + 8) return;
        double remaining = geometry.radius * (1 - FoundryClock.pull(t));
        double fade = 1 - smooth(t, FoundryClock.LAND, FoundryClock.LAND + 8);
        for (int side = -1; side <= 1; side += 2) {
            double x = FoundryClock.HOOK_X + side * .82;
            double z = FoundryClock.HOOK_Z;
            stroke(b, x, z, x - side * .82, z - 1.27, .18 * fade, .065, t < 39 ? EDGE : OXIDE);
            if (t < FoundryClock.PULL) {
                stroke(b, side * 1.54, -remaining, side * 1.54, 0, .07, .052, OXIDE);
            } else if (t < FoundryClock.LAND) scrape(b, side * 1.54, -remaining, Math.PI, t - FoundryClock.PULL, .38);
        }
    }

    /** Short iron chips leave the point of friction with opposite tangential velocity. */
    private static void scrape(RuinBatch b, double x, double z, double angle, double t, double across) {
        double sin = Math.sin(angle), cos = Math.cos(angle);
        for (int i = 0; i < (16 >> b.detail); i++) {
            double duration = 4 + i % 5;
            double u = (t / duration + i * .618) % 1;
            if (u * duration > t) continue;
            double off = across * Math.sin(i * 3.66);
            double span = (.98 + i % 4) * u * (2 - u);
            double h = .12 + u * (1 - u) * (1.4 + i % 6);
            b.transform.translation(x + off * cos + span * sin, h, z - off * sin + span * cos)
                .rotateY(angle)
                .rotateX((u - .5) * 2.4);
            double size = .096 * (1 - u);
            b.box(i % 4 == 0 ? Skin.HULL : Skin.EMBER, null, size, size, .49 * (1 - u), .9, .8 * (1 - u));
        }
    }

    private void sweep(RuinBatch b, double t, int stopped) {
        boolean jet = skill == 5;
        int first = skill == FoundryClock.TOW ? FoundryClock.LASH : this.first;
        double inner = FoundryClock.inner(skill), outer = FoundryClock.outer(skill);
        double half = FoundryClock.halfArc(skill);
        double limit = FoundryClock.angle(skill, last) + half;
        double angle = FoundryClock.angle(skill, stopped > 0 ? stopped - 1 : t);
        if (stopped > 0) return;
        if (t >= last + (jet ? 10 : 1)) return;
        if (t < last + 1) {
            double left = angle - half;
            for (int k = 0; k < 2; k++) {
                double r = k == 0 ? inner : outer;
                double da = b.detail < 2 ? 4 : 7;
                for (double a = left; a < limit; a += da) {
                    double lo = Math.toRadians(a), hi = Math.toRadians(Math.min(a + da, limit));
                    stroke(
                        b,
                        r * Math.sin(lo),
                        r * Math.cos(lo),
                        r * Math.sin(hi),
                        r * Math.cos(hi),
                        .117,
                        .059,
                        a < angle + half ? EDGE : RIM);
                }
            }
            radial(b, limit, inner, outer, .112, RIM);
            if (t < first) radial(b, left, inner, outer, .15, EDGE);
        }
        if (jet && t >= first - 10 && t < last + 1) stream(b, t, first);
        if (t < first) return;
        if (jet) {
            // The spent side sheds disconnected scales. Only fresh metal has an unbroken, luminous perimeter.
            for (int i = 0; i < 36; i++) {
                double u = i / 35D, age = t - first - u * (last - first);
                if (age < .3 || age >= 10) continue;
                double dir = Math.toRadians(FoundryClock.angle(5, first + u * (last - first)) - half);
                b.transform.rotationY(dir);
                for (int j = 0; j < (b.detail == 2 ? 2 : 5); j++) {
                    int salt = i * 17 + j * 13;
                    double r = inner + 1.1 + (outer - inner - 2.2) * ((salt * .618) % 1);
                    scale(b, 0, r, .28 + .31 * (salt * .437 % 1), 1 - age / 10, salt);
                }
            }
            if (t >= last + 1) return;
            melt(b, t, angle, inner, outer);
        } else {
            radial(b, angle + half, inner, outer, .19, EDGE);
            radial(b, angle - half, inner, outer, .11, RIM);
            double a = Math.toRadians(angle + half);
            double r = outer - 2.6;
            scrape(b, r * Math.sin(a), r * Math.cos(a), a - Math.PI * .5, t - first, 2.65);
            if (skill == FoundryClock.TOW) radial(b, angle, inner, outer, .29, 0xFFF4AC);
            // Hot teeth span the moving head without marking its spent wake.
            for (int i = -4; i <= 4; i++) {
                double edge = angle + half * i * .25;
                radial(b, edge, outer - 2.6, outer, .29, i % 2 == 0 ? 0xFFF4AC : RIM);
                radial(b, edge, inner, inner + .84, .18, EDGE);
            }
        }
    }

    private void channel(RuinBatch b, double t) {
        if (t < 28 || t >= 141) return;
        if (t < last + 1) {
            int beat = FoundryClock.slagBeat((int) t + FoundryClock.SLAG_STEP - FoundryClock.SLAG_HOT);
            int at = FoundryClock.contact(skill, Math.max(0, beat));
            stream(b, t, at);
            if (t >= at) {
                melt(b, t, 0, FoundryClock.SLAG_MIN, FoundryClock.SLAG_MAX);
                return;
            }
            if (beat > 0) boundary(b, FoundryClock.SLAG_HALF, FoundryClock.SLAG_MIN, FoundryClock.SLAG_MAX, t);
        }
        b.transform.identity();
        int rows = FoundryClock.SLAG_MAX - FoundryClock.SLAG_MIN;
        for (int i = 0; i < rows; i++) {
            if (t < 29 + i * .45) break;
            double cool = smooth(t, last + 1, 135 + (rows - i) * .21);
            double width = (FoundryClock.SLAG_HALF - .8 + .15 * Math.sin(i * 5)) * (1 - cool);
            if (width < .015) continue;
            for (int j = -1; j <= 1; j++)
                scale(b, j * .78 * width, 2.5 + i, .57, (t < first ? .42 : .91) * (1 - cool), i * 7 + j);
            if (t <= last) continue;
            // Two banks of cold clinker creep into the middle after the last hot tick.
            double crust = (FoundryClock.SLAG_HALF - .03) * smooth(t, last + 1, 126 + (rows - i) * .23);
            if (crust <= .01) continue;
            for (int side = -1; side <= 1; side += 2) {
                b.transform.translation(side * (FoundryClock.SLAG_HALF - .5 * crust), .052 - .14 * cool, 2.5 + i);
                b.box(Skin.GRAPHITE, null, crust, .09, .98, .81, .34 * (1 - cool));
            }
            b.transform.identity();
        }
    }

    private static void scale(RuinBatch b, double x, double z, double w, double heat, int seed) {
        if (b.full()) return;
        IIcon metal = b.icon(Skin.GRAPHITE);
        double h = .48 * heat, lean = .21 * Math.sin(seed * 9.43);
        b.face(0xB000F0);
        b.vertex(metal, x - w, .031, z - h * .56, 0, 0, OXIDE);
        b.vertex(metal, x + lean, .047, z - h, 1, 0, RIM);
        b.vertex(metal, x + w, .031, z + h * .81, 1, 1, OXIDE);
        b.vertex(metal, x - lean, .046, z + h, 0, 1, heat > .63 ? RIM : OXIDE);
    }

    /**
     * A pair of transverse cuts tiles the animated surface at block scale. The crests stay inside
     * the server's annular sector or channel, leaving a broken, cooling lip on each bank.
     */
    private void melt(RuinBatch b, double t, double degrees, double from, double to) {
        b.transform.rotationY(Math.toRadians(degrees));
        double spread = skill == 5 ? Math.sin(Math.toRadians(FoundryClock.halfArc(5))) : 0;
        int pieces = (int) Math.ceil((to - from) * (b.detail == 2 ? 1.1 : 1.4));
        pouredAt = t;
        MoltenCut a = lipA, c = lipB;
        a.sample(t, from, spread, true);
        for (int i = 1; i <= pieces; i++) {
            c.sample(t, from + i * (to - from) / pieces, spread, i == pieces);
            for (int j = 0; j < 9; j++) {
                if (b.full()) return;
                if ((j == 0 || j == 8) && (i + j) % 3 == 0) continue;
                boolean rim = j == 1 || j == 7, core = j == 4;
                IIcon icon = b.icon(rim || core ? Skin.EMBER : Skin.MELT);
                int rgb = rim ? 0xFFBB6A : core ? 0xFFF5BE : j == 0 || j == 8 ? 0x672F24 : 0xFFAB54;
                // Keep atlas texels at block scale even at the widest, most distant end of the pour.
                int strips = Math.max(1, (int) Math.ceil(Math.max(a.x[j + 1] - a.x[j], c.x[j + 1] - c.x[j]) / 1.3));
                for (int k = 0; k < strips; k++) {
                    double lo = (double) k / strips, hi = (k + 1D) / strips;
                    b.face(0xF000F0);
                    a.emit(b, icon, j, lo, 0, 0, rgb);
                    a.emit(b, icon, j, hi, 1, 0, rgb);
                    c.emit(b, icon, j, hi, 1, 1, rgb);
                    c.emit(b, icon, j, lo, 0, 1, rgb);
                }
            }
            MoltenCut swap = a;
            a = c;
            c = swap;
        }
    }

    private static final class MoltenCut {

        static final double WAVE = 2.23, SPEED = .78, PITCH = 2 * Math.PI / WAVE;
        final double[] x = new double[10];
        final double[] z = new double[10];
        double surge, radius;
        boolean arc;

        void sample(double t, double r, double spread, boolean end) {
            radius = r;
            arc = spread != 0;
            double w = arc ? r * spread : FoundryClock.SLAG_HALF;
            double drift = Math.sin(1.84 * r - .42 * t), roll = Math.sin(4.31 * r - .29 * t);
            surge = .5 + .5 * Math.sin(WAVE * r - SPEED * t);
            double line = w * (.04 * drift + .015 * roll), vein = w * (.101 + .075 * surge);
            x[4] = line - vein;
            x[5] = line + vein;
            for (int side = -1; side <= 1; side += 2) {
                int p = side == -1 ? 0 : 9;
                double cut = .5 + .5 * Math.sin(5.47 * r + side * 2.18 - .23 * t);
                double bank = .858 - .08 * cut + side * .02 * roll;
                x[p] = side * w;
                x[p - side] = side * w * bank;
                x[p - 2 * side] = side * w * (bank - .063 - .042 * surge);
                x[p - 3 * side] = side * w * (.407 + .027 * cut) + line * .33;
            }
            for (int i = 0; i < x.length; i++) {
                double v = x[i] / w;
                if (end) x[i] *= 1 - .048 * v * v;
                z[i] = spread == 0 ? r : Math.sqrt(r * r - x[i] * x[i]);
            }
        }

        private double height(int i) {
            return i == 0 || i == 9 ? .032 : i == 4 || i == 5 ? .174 + .129 * surge : .086;
        }

        void emit(RuinBatch b, IIcon icon, int i, double fraction, double u, double v, int rgb) {
            double at = x[i] + fraction * (x[i + 1] - x[i]);
            double h = height(i) + fraction * (height(i + 1) - height(i));
            b.vertex(icon, at, h, arc ? Math.sqrt(radius * radius - at * at) : radius, u, v, rgb);
        }
    }

    /** Record the two ends of the same arc submitted to the block batch. */
    private void stream(RuinBatch b, double t, int at) {
        double angle = skill == 5 ? FoundryClock.angle(5, t) : 0;
        double radius = skill == 5 ? FoundryClock.inner(5)
            : 2.8 + (FoundryClock.SLAG_MAX - 2.9) * smooth(t, at - 10, at);
        motion.nozzle(skill, t, owner == null ? 3 : owner.getCombatPhase(), tip);
        pouredAt = t;
        double u = smooth(t, at - (at == first && skill == 7 ? 14 : 10), at);
        double end = skill == 7 ? 1 - smooth(t, at + 8, at + FoundryClock.SLAG_HOT) : 1;
        if (u * end <= .001) return;
        double a = Math.toRadians(angle), dx = radius * Math.sin(a) - tip.x;
        double dz = radius * Math.cos(a) - tip.z;
        head.set(tip.x + u * dx, tip.y * (1 - u * u) + .26, tip.z + u * dz);
        flow = smooth(u, 0, .32) * end;
        int pieces = detail == 2 ? 8 : 16;
        for (int i = 0; i < pieces; i++) {
            double q = i * u / pieces, next = (i + 1) * u / pieces;
            double x = tip.x + q * dx, z = tip.z + q * dz;
            double y = tip.y * (1 - q * q) + .1;
            double vx = (next - q) * dx, vz = (next - q) * dz, vy = -tip.y * (next * next - q * q);
            double width = end * (1.32 - .48 * q + .18 * Math.sin(q * 32 - t * .74));
            double span = Math.sqrt(vx * vx + vy * vy + vz * vz);
            b.transform.translation(x + .5 * vx, y + .5 * vy, z + .5 * vz)
                .rotateY(Math.atan2(vx, vz))
                .rotateX(Math.atan2(-vy, Math.hypot(vx, vz)));
            b.box(Skin.HULL, null, width * 1.12, width * .42, span + .05, .41, .68);
            b.box(Skin.EMBER, null, width * .68, width * .51, span + .063, .93, .36);
        }
    }

    /** Both impacts buckle the floor from the chest plate to their own rim. */
    private static void buckle(RuinBatch b, double age, double half, double reach) {
        double d = .27 + .72 * (1 - Math.pow(1 - unit(age, 0, 10), 2));
        double heat = 1 - smooth(age, 2, 13);
        double lift = .18 + 2.4 * heat * (1 - heat);
        for (int side = -1; side <= 1; side += 2) {
            double edge = side * d * half;
            stroke(b, edge, 0, edge, reach, .41 * heat, lift, EDGE);
            stroke(b, 0, d * reach, edge, d * reach, .41 * heat, lift, EDGE);
            for (int i = 0; i < 11; i++) {
                double z = (i + .4) * reach / 11;
                stroke(b, 0, z, edge, z + .68 * Math.sin(i * 4.7), .19 * heat, .11, i % 2 == 0 ? RIM : EDGE);
            }
        }
    }

    private static void spall(RuinBatch b, double age) {
        if (age < 0 || age >= 14 || b.detail >= 2) return;
        int count = 54 >> b.detail;
        for (int i = 0; i < count; i++) {
            double u = age / (8.4 + 5.6 * (i * .618 % 1));
            if (u >= 1) continue;
            double span = 8 + 11 * u * (2 - u), a = i * 2.39996;
            double h = .08 + u * (1 - u) * (.9 + (i * .496 % 1) * 6);
            b.transform.translation(span * Math.sin(a), h, 8 + span * Math.cos(a))
                .rotateY(a)
                .rotateX((u - .5) * 2);
            b.box(Skin.IRON, null, .16, .16, .11 + .51 * (1 - u), .99, 0);
        }
    }

    private static void radial(RuinBatch b, double degrees, double inner, double outer, double width, int rgb) {
        double a = Math.toRadians(degrees);
        stroke(b, inner * Math.sin(a), inner * Math.cos(a), outer * Math.sin(a), outer * Math.cos(a), width, .146, rgb);
    }

    private static void stroke(RuinBatch b, double ax, double az, double bx, double bz, double width, double y,
        int rgb) {
        if (b.full() || width < .005) return;
        double length = Math.hypot(bx - ax, bz - az);
        if (length < .001) return;
        double x = (bz - az) * .5 * width / length, z = (ax - bx) * .5 * width / length;
        IIcon icon = b.icon(Skin.IRON);
        b.transform.identity();
        b.face(0xF000F0);
        b.vertex(icon, ax - x, y, az - z, 0, 0, rgb);
        b.vertex(icon, ax + x, y, az + z, 1, 0, rgb);
        b.vertex(icon, bx + x, y, bz + z, 1, 1, rgb);
        b.vertex(icon, bx - x, y, bz - z, 0, 1, rgb);
    }

    /** Light the furnace mouth, the head of the pour and two crests of the actual molten surface. */
    private void current(TechniqueLight l, double t) {
        if (flow > .01) {
            l.pulse(0xFF863B, .75 * flow, tip.x, tip.y + .12, tip.z, .82, 2.04);
            l.pulse(0xFFBA58, .92 * flow, head.x, head.y, head.z, .93, 2.42);
            if (detail == 0 && flow > .22) droplets(l, t);
        }
        if (FoundryClock.liveBeat(skill, (int) t) < 0) return;
        boolean jet = skill == 5;
        double angle = jet ? Math.toRadians(FoundryClock.angle(5, t)) : 0;
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double spread = jet ? Math.sin(Math.toRadians(FoundryClock.halfArc(5))) : 0;
        double from = jet ? FoundryClock.inner(5) : FoundryClock.SLAG_MIN;
        double extent = (jet ? FoundryClock.outer(5) : FoundryClock.SLAG_MAX) - from;
        if (flow > .1) {
            l.curve(
                TechniqueLight.HEAT,
                EDGE,
                .69 * flow,
                tip.x,
                tip.y,
                tip.z,
                (tip.x + head.x) * .5,
                .75 * tip.y + .1,
                (tip.z + head.z) * .5,
                head.x,
                head.y,
                head.z,
                .63,
                1.84);
        }
        if (jet) {
            double a = angle + Math.toRadians(FoundryClock.halfArc(5));
            l.tube(
                TechniqueLight.HEAT,
                RIM,
                .85,
                from * Math.sin(a),
                .16,
                from * Math.cos(a),
                (from + extent) * Math.sin(a),
                .16,
                (from + extent) * Math.cos(a),
                .27,
                1.07);
        }
        int waves = (int) (extent / MoltenCut.PITCH);
        double span = waves * MoltenCut.PITCH;
        double crest = (MoltenCut.SPEED * t + Math.PI * .5) / MoltenCut.WAVE - from;
        for (int i = 0; i < (detail == 0 ? 2 : 1); i++) {
            double u = ((crest + i * (waves / 2) * MoltenCut.PITCH) % span) / span;
            double power = smooth(u, 0, .16) * (1 - smooth(u, .85, 1)) * (1 - smooth(t, last - 5, last + 1));
            if (power < .01) continue;
            double r = from + u * span;
            lipA.sample(t, r, spread, false);
            lipB.sample(t, Math.max(from, r - 2.17), spread, false);
            double ax = (lipA.x[4] + lipA.x[5]) * .5, az = (lipA.z[4] + lipA.z[5]) * .5;
            double bx = (lipB.x[4] + lipB.x[5]) * .5, bz = (lipB.z[4] + lipB.z[5]) * .5;
            l.tube(
                TechniqueLight.HEAT,
                RIM,
                .84 * power,
                ax * cos + az * sin,
                .23 + .085 * lipA.surge,
                az * cos - ax * sin,
                bx * cos + bz * sin,
                .21 + .085 * lipB.surge,
                bz * cos - bx * sin,
                .61,
                1.85);
        }
    }

    /** Follow stream()'s parabola, including partial pours. Hot beads split off on either side of the dark crust. */
    private void droplets(TechniqueLight l, double t) {
        double dx = head.x - tip.x, dz = head.z - tip.z, drop = tip.y + .26 - head.y;
        double angle = skill == 5 ? Math.toRadians(FoundryClock.angle(5, t)) : 0;
        double cx = Math.cos(angle), cz = -Math.sin(angle);
        for (int i = 0; i < 8; i++) {
            double u = (t * .11 + .618 * i) % 1, v = Math.max(0, u - .079);
            double side = (i % 2 == 0 ? 1 : -1) * (.38 + .69 * u);
            double x = tip.x + cx * side, z = tip.z + cz * side, y = tip.y + .31 + .19 * Math.sin(3 * i + t);
            l.beam(
                TechniqueLight.SPARK,
                i % 3 == 0 ? 0xFFF5CA : EDGE,
                .81 * flow * (1 - u * u),
                x + u * dx,
                y - u * u * drop,
                z + u * dz,
                x + v * dx,
                y - v * v * drop,
                z + v * dz,
                .16,
                .04);
        }
    }

    /** A few incandescent filings, each drawn from the head back along its own ballistic path. */
    private void filings(TechniqueLight l, double age, double x, double z, double direction, double reach) {
        if (age < 0 || age >= 13) return;
        for (int i = 0; i < (10 >> detail); i++) {
            double seed = (i * .61803 + .27) % 1, u = (age - i % 3 * .75) / (6 + 5 * seed);
            if (u <= 0 || u >= 1) continue;
            double a = direction + 1.83 * (seed - .5), past = Math.max(0, u - .21);
            double span = reach * (.62 + .57 * (i * .31 % 1)), lift = 2.42 + 8.5 * (i * .437 % 1);
            double dx = span * Math.sin(a), dz = span * Math.cos(a);
            l.beam(
                TechniqueLight.SPARK,
                i % 3 == 0 ? EDGE : RIM,
                .75 * (1 - u * u),
                x + dx * u,
                .12 + lift * u * (1 - u),
                z + dz * u,
                x + dx * past,
                .12 + lift * past * (1 - past),
                z + dz * past,
                .08 + .068 * seed,
                .034);
        }
    }

    private void forge(TechniqueLight l, double t) {
        double age = t - last;
        if (age >= 0 && age < 4) {
            double flash = 1 - smooth(age, 0, 4);
            double z = FoundryClock.JAW_Z;
            l.tube(TechniqueLight.HEAT, 0xFFF5D8, flash, 0, .42, z - 4.9, 0, .42, z + 4.9, .68 * flash, 2.7);
        }
        for (int side = -1; side <= 1; side += 2) {
            if (age < 0) {
                // Move with the inner face. Lower the heat as both sources converge on the seam.
                double x = side * (FoundryClock.jaw(t) - FoundryClock.JAW);
                if (detail == 0)
                    filings(l, t - first, side * FoundryClock.JAW_START, FoundryClock.JAW_Z, side * 1.57, 3);
                double power = (.52 + .3 * smooth(Math.abs(x), 0, 1.5)) * smooth(t, first, first + 2);
                l.tube(
                    TechniqueLight.HEAT,
                    RIM,
                    power,
                    x,
                    .22,
                    FoundryClock.JAW_MIN + .19,
                    x,
                    .22,
                    FoundryClock.JAW_MAX - .19,
                    .54,
                    1.86);
            } else {
                double z = FoundryClock.JAW_Z + side * FoundryClock.JAW_DEPTH;
                if (age < 8) l.pulse(0xFFBC64, 1.05 * (1 - smooth(age, 0, 8)), 0, .63, z, .93, 2.43);
                filings(l, age, 0, z, side < 0 ? Math.PI : 0, 4.8);
            }
        }
    }

    /** Only the loaded teeth generate heat. On a jam their last contact cools in place. */
    private void grind(TechniqueLight l, double t, int stop) {
        if (t < first) {
            double wind = smooth(t, 13, 20) * (1 - smooth(t, first - 5, first));
            FoundryMotion.windingWrist(t, head);
            for (int i = 1; i <= 8; i++) {
                double ago = .72 * i;
                if (t - ago < 13) break;
                FoundryMotion.windingWrist(t - ago, tip);
                tip.y -= .08 * ago * ago;
                double u = i / 9.0;
                l.beam(
                    TechniqueLight.SPARK,
                    i % 3 == 1 ? EDGE : RIM,
                    .71 * wind * (1 - u),
                    head.x,
                    head.y,
                    head.z,
                    tip.x,
                    tip.y,
                    tip.z,
                    .28 * (1 - u),
                    .13 * (1 - u));
                head.set(tip);
            }
            return;
        }
        double end = stop > 0 ? stop - 1 : last;
        double head = Math.min(t, end);
        double angle = Math.toRadians(FoundryClock.angle(8, head) + FoundryClock.halfArc(8));
        double edge = FoundryClock.outer(8) - .33;
        double x = edge * Math.sin(angle), z = edge * Math.cos(angle);
        if (t >= end) filings(l, t - end, x, z, angle + Math.PI * .5, 4.36);
        if (t >= end + 8) return;
        double power = smooth(t, first, first + 2) * (1 - smooth(t, end, end + 8));
        double tail = angle - .15;
        l.tube(
            TechniqueLight.HEAT,
            0xFFAD4D,
            .9 * power,
            x,
            .26,
            z,
            edge * Math.sin(tail),
            .13,
            edge * Math.cos(tail),
            .63,
            2.18);
        if (detail == 0) l.pulse(RIM, .61 * power, 11.42 * Math.sin(tail), .27, 11.42 * Math.cos(tail), .46, 1.56);
    }

    private void crush(TechniqueLight l, double age, boolean second) {
        if (age >= 13) return;
        double w = second ? FoundryClock.SHOCK_HALF : FoundryClock.FALL_HALF;
        double length = second ? FoundryClock.SHOCK_MAX : FoundryClock.FALL_MAX;
        for (int side = -1; side <= 1; side += 2) {
            filings(l, age, side * (w - .3), length - .03, side * .73, 5.25);
            if (age < 7) l.pulse(0xFFBE70, 1 - smooth(age, 0, 7), side * (w - .3), .36, length - .03, 1.02, 2.88);
            // The front of the chassis bites first. The two shoulders heat up as its weight settles.
            double z = 10.9 - 7.4 * smooth(age, 0, 8);
            double power = smooth(age, 0, 2.2) * (1 - smooth(age, 5, 13));
            l.tube(TechniqueLight.HEAT, RIM, .81 * power, side * w, .21, z, side * w, .12, z + 2.42, .66, 2.23);
        }
    }

    void plume(Minecraft mc, double ox, double oy, double oz, float partial) {
        double t = tick + partial;
        if (mc.gameSettings.particleSetting >= 2 || detail >= 2) return;
        int stop = stop();
        double strike = switch (skill) {
            case 3 -> t < 22 ? 12 : t < 27 ? 22 : 27;
            case 4 -> t < 63 ? 42 : 63;
            case 6 -> 32;
            case 8 -> stop > 0 ? stop : 100;
            case 9 -> t < (stop > 0 ? stop : 72) ? 32 : stop > 0 ? stop : 72;
            case 10 -> t >= last ? last : first;
            default -> -1;
        };
        double age = t - strike;
        int beat = skill != FoundryClock.VENT || t < first ? -1 : FoundryClock.ventBeat((int) t);
        double pulse = beat < 0 ? -1 : t - FoundryClock.contact(skill, beat);
        boolean wave = pulse >= 0 && pulse < 13;
        boolean dust = skill == FoundryClock.VENT ? wave : strike >= 0 && age > 0 && age <= (skill == 10 ? 31 : 16);
        boolean hot = switch (skill) {
            case 4 -> t >= first && t < last + 13;
            case 5, 7 -> pouredAt == t && t >= first - (skill == 5 ? 10 : 14) && t < last + 1;
            case 6 -> wave || age >= 0 && age < FoundryClock.EXPOSED && (owner == null || owner.isExposed());
            case 8 -> t > (detail == 0 ? 14 : first) && t < strike + 12;
            case 9 -> stop == 0 && (t > 32 && t < 45 || t >= first && t < last + 8);
            case 10 -> age > 0 && age < 15;
            default -> false;
        };
        if (!dust && !hot) return;
        try (GlScope ignored = new GlScope()) {
            GL11.glTranslated(x - ox, y - oy, z - oz);
            GL11.glRotated(Math.toDegrees(Math.atan2(fx, fz)), 0, 1, 0);
            if (hot) try (TechniqueLight light = TechniqueLight.begin(t)) {
                switch (skill) {
                    case 4 -> forge(light, t);
                    case 5, 7 -> current(light, t);
                    case 6 -> {
                        if (wave) flare(light, beat, pulse);
                        int phase = owner == null ? 3 : owner.getCombatPhase();
                        motion.nozzle(skill, t, phase, tip);
                        double burst = wave ? 1 - smooth(pulse, 0, 7) : 0;
                        light.pulse(0xFFEFCA, .88 + burst, tip.x, tip.y, tip.z, .83 + burst, 2.56 + burst);
                        if (owner == null || owner.isExposed()) for (int i = 0; i < 8; i++) {
                            double power = FoundryMotion.petalPower(i, age);
                            if (power <= 0) continue;
                            motion.rim(tip, i, phase, head);
                            light.pulse(0xD0F2FF, .73 * power, head.x, head.y, head.z, .39, .93);
                        }
                    }
                    case 8 -> grind(light, t, stop);
                    case 9 -> {
                        if (t < first) {
                            double x = FoundryClock.HOOK_X, z = FoundryClock.HOOK_Z;
                            if (t < 39) light.pulse(RIM, .91 * (1 - smooth(t, 32, 39)), x, .28, z, .77, 2.27);
                            filings(light, t - 32, x, z, -.82, 3.61);
                        } else if (t < FoundryClock.LASH) {
                            light.pulse(
                                EDGE,
                                1 - smooth(t, first, FoundryClock.LASH),
                                0,
                                .23,
                                0,
                                2.21,
                                FoundryClock.LAND_RADIUS);
                        } else {
                            double a = Math.toRadians(FoundryClock.angle(skill, t));
                            double x = Math.sin(a), z = Math.cos(a);
                            double power = 1 - smooth(t, last, last + 8);
                            double inner = FoundryClock.inner(skill), outer = FoundryClock.outer(skill);
                            light.tube(
                                TechniqueLight.HEAT,
                                EDGE,
                                power,
                                inner * x,
                                .21,
                                inner * z,
                                outer * x,
                                .21,
                                outer * z,
                                .86,
                                2.4);
                            if (t >= last) filings(light, t - last, outer * x, outer * z, a + 1.57, 5.42);
                        }
                    }
                    case 10 -> crush(light, age, t >= last);
                }
            }
            if (!dust) return;
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            Tessellator v = Tessellator.instance;
            v.startDrawingQuads();
            if (skill == 6) {
                // A steam wave always runs the hot pass above. Reuse its moving nozzle.
                steamFront(v, beat, pulse, Math.hypot(ox - x, oz - z));
                for (int side = -1; side <= 1; side += 2) steam(v, tip, side, pulse);
            } else if (skill == 10) {
                ash(v, 0, 8, age / 31, 4.7, 13, 2.14);
                ash(v, 0, 8, age / 31, 3.6, 9.4, 1.19);
            } else if (skill == 8) {
                double a = Math.toRadians(FoundryClock.angle(8, strike));
                ash(v, 13 * Math.sin(a), 13 * Math.cos(a), age / 16, 1.7, 4, 1.5);
            } else if (skill == 9) {
                if (strike == 32) ash(v, FoundryClock.HOOK_X, FoundryClock.HOOK_Z, age / 16, 1.7, 4, 1.5);
                else ash(v, 0, 0, age / 16, 3, FoundryClock.LAND_RADIUS, 2.8);
            } else {
                for (int s = -1; s <= 1; s += 2) {
                    double x = skill == 4 && strike == 42 ? FoundryClock.JAW_START : 2.2;
                    double z = skill == 4 ? FoundryClock.JAW_Z : .2;
                    ash(v, x * s, z, age / 16, 1.34, 2.7, skill == 4 ? 1.42 : .73);
                }
            }
            v.draw();
        }
    }

    /** The white core rolls under the steam. Broken spark trails carry the impulse over the dark floor. */
    private void flare(TechniqueLight light, int beat, double elapsed) {
        double radius = front(FoundryClock.ventInner(beat), FoundryClock.ventOuter(beat), elapsed);
        double heat = 1 - smooth(elapsed, 3, 12);
        int count = detail == 0 ? 72 : 48;
        for (int i = 0; i < count; i++) {
            double a = i * 2 * Math.PI / count, q = (i + 1) * 2 * Math.PI / count;
            double x = Math.sin(a), z = Math.cos(a);
            double h = .28 + heat * (.41 + .15 * Math.sin(11 * a + elapsed));
            double end = .28 + heat * (.41 + .15 * Math.sin(11 * q + elapsed));
            light.beam(
                TechniqueLight.HEAT,
                0xFFF7D9,
                1.32 * heat,
                x * radius,
                h,
                z * radius,
                Math.sin(q) * radius,
                end,
                Math.cos(q) * radius,
                1.18,
                1.18);
            if (i % 3 != 0) continue;
            double air = unit(elapsed, 0, 10);
            double lift = 4 * air * (1 - air) * (1.5 + 3.61 * Math.abs(Math.sin(i * 3.74)));
            light.beam(
                TechniqueLight.SPARK,
                EDGE,
                .98 * heat,
                x * radius,
                h + lift,
                z * radius,
                x * (radius - .94),
                h + .58 * lift,
                z * (radius - .94),
                .19,
                .047);
        }
    }

    /** Two transparent sheets curl back above the hot crest. Fade the nearest part at ground-level cameras. */
    private static void steamFront(Tessellator v, int beat, double age, double eyeRadius) {
        double inner = FoundryClock.ventInner(beat), outer = FoundryClock.ventOuter(beat);
        double radius = front(inner, outer, age);
        double life = 1 - smooth(age, 4, 13);
        double alpha = life * (.33 + .67 * smooth(Math.abs(eyeRadius - radius), .12, 1.61));
        double rise = (.67 + .33 * smooth(age, 0, 4)) * (2.64 + .46 * beat);
        int count = 96;
        for (int i = 0; i < count; i++) {
            for (int band = 0; band < 3; band++) {
                for (int j = 0; j < 4; j++) {
                    double a = (i + (j == 1 || j == 2 ? 1 : 0)) * 2 * Math.PI / count;
                    int row = band + (j < 2 ? 0 : 1);
                    double curl = .72 + .17 * Math.sin(14 * a + age * .62) + .11 * Math.cos(23 * a - age * .54);
                    double span = row == 0 ? -2.53 : row == 1 ? 0 : row == 2 ? .85 : -1.44;
                    double r = Math.min(outer, Math.max(inner, radius + span * curl));
                    double height = row == 0 ? .09 : row == 1 ? .54 : row == 2 ? .51 * rise : rise;
                    double opacity = row == 1 ? .82 : row == 2 ? .39 * curl : 0;
                    v.setColorRGBA_F(1, row < 2 ? .91F : .97F, row < 2 ? .69F : 1, (float) (alpha * opacity));
                    v.addVertex(r * Math.sin(a), height * curl, r * Math.cos(a));
                }
            }
        }
    }

    private static void steam(Tessellator v, Vector3d lip, double side, double t) {
        int segments = 22;
        double length = smooth(t, 0, 2) * (1 - smooth(t, 4, 13));
        for (int i = 0; i < segments; i++) {
            double u = i / (double) segments, q = (i + 1D) / segments;
            for (int k = 0; k < 2; k++) {
                for (int j = 0; j < 4; j++) {
                    double f = j == 0 || j == 3 ? u : q;
                    double x = lip.x + side * (1.46 + 8.4 * f * length);
                    double y = lip.y + .86 + 3.22 * f * f * length + .15 * f * Math.sin(t * .64 - f * 14);
                    double h = .12 + (1.61 + .36 * Math.cos(18 * f - .51 * t)) * f * length;
                    int edge = j >= 2 ? 0 : (k == 0 ? -1 : 1);
                    double alpha = edge == 0 ? .54 * (1 - f * f) * length : 0;
                    v.setColorRGBA_F(.91F, .91F, .85F, (float) alpha);
                    v.addVertex(x, y + edge * h, lip.z - 1.34 + edge * h * .73);
                }
            }
        }
    }

    /** Two fading pressure fronts, transparent on the inside and at the crest. */
    private static void ash(Tessellator v, double x, double z, double u, double start, double distance, double rise) {
        double span = start + distance * u * (2 - u), opacity = .39 * (1 - u) * smooth(u, 0, .075);
        for (int i = 0; i < 44; i++) {
            for (int k = 0; k < 2; k++) {
                for (int j = 0; j < 4; j++) {
                    double a = (i + (j == 0 || j == 3 ? 0 : 1)) * Math.PI / 22;
                    double ripple = .76 + .13 * Math.sin(a * 7 + u * 3) + .11 * Math.sin(a * 11 - u * 6);
                    int edge = j >= 2 ? 0 : k == 0 ? -1 : 1;
                    double r = span + .73 * ripple + (edge < 0 ? -2.18 : edge * .54);
                    double h = edge > 0 ? rise * ripple * (1 - u) : edge == 0 ? .25 * rise : .03;
                    v.setColorRGBA_F(.66F, .59F, .53F, edge == 0 ? (float) opacity : 0);
                    v.addVertex(x + r * Math.sin(a), h, z + r * Math.cos(a));
                }
            }
        }
    }
}
