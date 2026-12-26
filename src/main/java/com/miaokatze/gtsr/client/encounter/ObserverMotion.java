// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;

/** The pupil takes the server sightline first. The five leaves of the shell catch up from front to back. */
final class ObserverMotion {

    private final double[] page = new double[5];
    private Flight blades;
    private boolean released;
    private double last = Double.NaN, drag, bank, spasm;
    private float heading;
    private boolean authored;
    private double lid, focus, flash, light, hover, plunge, pitch, iris, roll, depth, shear, dilate, aim, shakeX,
        shakeY;

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
    }

    private static double pulse(double t, double before, double after) {
        return smooth(1 + t / before) * smooth(1 - t / after);
    }

    void sample(String clip, int skill, double tick, int phase, double phaseLeft, double now, float yaw, double sight,
        boolean confused) {
        double dt = now - last;
        boolean fresh = !(dt >= 0 && dt <= 6);
        boolean precise = phase >= 4;
        double miss = confused && !precise ? 1 : 0;
        if (fresh) {
            drag = 0;
            bank = sight;
            spasm = miss;
        } else if (dt > 0) {
            double decay = Math.exp(-(precise ? .68 : .41) * dt);
            double delta = BossRigMotion.facing(heading, yaw, 1) - heading;
            drag = Math.max(-17, Math.min(17, (drag + delta) * decay));
            bank += (sight - bank) * (1 - decay);
            spasm += (miss - spasm) * (1 - Math.exp(-dt * .76));
        }
        last = now;
        heading = yaw;
        if (precise) spasm = 0;
        Arrays.fill(page, 0);
        lid = focus = flash = plunge = iris = roll = depth = shear = dilate = 0;
        light = 1;
        aim = toRadians(sight);
        pitch = Math.max(-30, Math.min(49, bank * .86));
        shakeX = spasm * Math.sin(now * 1.38);
        shakeY = spasm * Math.cos(now * .93);
        hover = .49 * Math.sin(now * .077);
        boolean death = clip.startsWith("death");
        authored = death || "spawn".equals(clip);
        released = false;
        if (authored) {
            if (death) {
                boolean scar = "death_b".equals(clip);
                double t = scar ? tick * 2 : tick;
                lid = scar ? pulse(t - 34, 12, 9) : smooth((t - 74) / 35);
                light = smooth((127 - t) / (scar ? 20 : 61));
                flash = scar ? pulse(t - 45, 4, 11) : 0;
                depth = scar ? -3 * flash : 1.4 * lid;
                shear = (scar ? -15 : 6) * pulse(t - 65, 60, 76);
                for (int k = 0; k < page.length; k++) page[k] = (scar ? -1 : 1) * smooth((t - 15 - 9 * k) / 11);
            } else {
                lid = 1 - smooth((tick - 70) / 16);
                light = smooth((tick - 58) / 31);
                flash = pulse(tick - 88, 5, 14);
            }
            return;
        }
        if (phaseLeft > 0) {
            double progress = 1 - phaseLeft / BossVitality.SHIFT_TICKS;
            lid = pulse(progress - .44, .24, .19);
            flash = pulse(progress - .65, .04, .14);
            depth = -1.5 * flash;
            for (int k = 0; k < page.length; k++) page[k] = pulse(progress - .2 - k * .12, .09, .21);
        } else if (skill > 0) {
            int count = ObserverClock.count(skill, phase);
            for (int i = 0; i < count; i++) {
                int start = ObserverClock.lock(skill, i);
                if (i > 0) start = Math.max(start, ObserverClock.contact(skill, i - 1) + 1);
                if (tick >= start) beat(skill, i, tick - ObserverClock.contact(skill, i), tick - start);
            }
            if (skill == ObserverClock.BLADE) {
                double t = tick - ObserverClock.DRAW;
                double tense = smooth((tick - 8) / 34) * (1 - smooth(t / 7));
                double throwBlade = pulse(t - 5, 5, 14);
                iris += 26 * tense - 44 * throwBlade;
                shear -= 10 * tense - 18 * throwBlade;
                depth += 1.7 * tense - 3.2 * throwBlade;
                flash += .75 * throwBlade;
                for (int k = 0; k < page.length; k++) page[k] += pulse(t - 3 - k, 3, 17);
            }
            if ("exposed".equals(clip)) {
                double exposed = smooth((tick - ObserverClock.contact(skill, count - 1)) / 6);
                depth -= 2.6 * exposed;
                dilate += 10 * exposed;
                shear += exposed * 7;
            }
        }
        roll += 7 * shakeX;
        iris += 13 * shakeY;
    }

    private void beat(int skill, int i, double t, double age) {
        if (t > 16) return;
        double side = (i & 1) == 0 ? 1 : -1;
        double prime = pulse(t + 6, 13, 6), hit = pulse(t, 2, 5), tail = pulse(t - 3, 3, 9);
        double catchUp = pulse(age - 3, 3, 6);
        focus = Math.max(focus, catchUp);
        flash = Math.max(flash, pulse(t, 1, 3));
        // Retract before cutting across the pupil. The iris is clear again on the actual damage tick.
        lid = Math.max(lid, clamp(Math.min((t + 9) / 5, -t / 3)));
        double leaves = side;
        switch (skill) {
            case 1 -> { // Erasure: draw the single point into the socket, expel the wider echo.
                depth += 1.4 * prime - (i == 0 ? 3.3 : 1.7) * hit;
                iris += side * (22 * prime - 35 * hit);
                dilate += 12 * tail;
            }
            case 2 -> { // Excision: brace, then index the edge to the next cutting axis.
                roll += side * (6 * prime - 9 * hit);
                iris += (i == 0 ? -1 : 1) * (34 * prime - 42 * hit);
                shear += side * 8 * tail;
            }
            case 3 -> {
                plunge += side * (2.3 * prime - 3.1 * hit + .75 * tail);
                roll += side * 12 * hit;
                iris += side * 89 * (prime - hit);
                depth -= 1.6 * hit;
            }
            case 5 -> {
                double mirror = i == 2 ? 0 : side;
                shear += mirror * (12 * prime - 8 * hit);
                roll += mirror * (8 * catchUp + 6 * prime);
                depth -= (i == 2 ? 3.4 : 1.4) * hit;
                iris += mirror * 39 * tail;
            }
            case 6 -> { // A long still stare before each snap.
                depth -= 2.2 * smooth(age / 8) * smooth((10 - t) / 6);
                dilate += 13 * prime + 16 * hit;
                iris += 10 * side * tail;
                leaves = .4 * side;
            }
            case 7 -> { // Five steps back through the same set of plates.
                leaves = -1;
                iris -= 41 * catchUp + 24 * hit;
                depth -= 1.53 * hit;
                shear -= 5 * tail;
                page[4 - i] -= pulse(t + 4, 6, 6);
            }
            case 8 -> { // Forecast, recoil to the past, then fold the axis and close the annulus.
                leaves = i == 0 ? 1 : -1;
                iris += leaves * (i < 2 ? 50 * catchUp + 42 * hit : 28 * prime);
                shear += leaves * (i < 2 ? 14 : 6) * tail;
                depth += i == 0 ? -2 * prime : i == 1 ? 1.8 * prime : -2.7 * hit;
                roll += i == 2 ? 13 * hit : -6 * leaves * prime;
                dilate += i == 3 ? 11 * hit : 0;
            }
        }
        for (int k = 0; k < page.length; k++) {
            int index = leaves < 0 ? 4 - k : k;
            double offset = 2.5 + index * 1.16;
            page[k] += leaves * (.62 * pulse(age - offset, 2, 7) + pulse(t - offset, 2.4, 7));
        }
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d parent, Matrix4d out, double hurt) {
        if (name.endsWith("__glow")) return;
        if (name.equals("pupil")) {
            pupil(parent, out);
        } else if (name.startsWith("shutter_")) {
            // Park all eight leaves outside the 7.2 bore during transit. Their unrotated tips point outwards.
            double spread = 49 + dilate + 2 * shakeY;
            out.rotateZ(toRadians(180 - spread * (1 - smooth((lid - .7) / .3))));
            if (released && (name.equals("shutter_2") || name.equals("shutter_6")))
                blades.move(name.charAt(8) == '2' ? 1 : -1, parent, out);
        } else {
            if (authored) rig.transform(out, name, clip, time);
            if (name.equals("root")) {
                out.translate(0, 20 + hover + plunge, 0)
                    .rotateYXZ(toRadians(drag), toRadians(-pitch), toRadians(roll))
                    .translate(0, -20, 0);
            } else if (name.equals("aperture")) {
                out.translate(0, 0, depth - .46 * focus - .29 * hover)
                    .rotateZ(toRadians(iris));
            } else if (name.startsWith("cognition_")) {
                int layer = name.charAt(10) - '0';
                double sign = (layer & 1) == 0 ? 1 : -1;
                double flip = page[layer];
                if (name.length() == 11) {
                    out.translate(0, sign * hover * .47, .84 * Math.abs(flip) + hurt * .51)
                        .rotateZ(toRadians(sign * (13 * flip + 4 * hover) + shear))
                        .rotateY(toRadians(sign * (2 * flip + 3 * shakeX)));
                } else if (name.startsWith("_mass_", 11)) {
                    out.rotateZ(toRadians(sign * (4 * flip + 6 * hurt)));
                } else {
                    out.rotateX(toRadians(sign * (11 * flip + 4 * shakeY)));
                }
            }
        }
    }

    /** Bring the two actual leaves out of their parent rig, then seat both back in their own pivots. */
    void draw(double tick, double x, double y, double z, double scale) {
        double t = tick - ObserverClock.DRAW;
        if (t <= 0 || t >= 34) return;
        if (blades == null) blades = new Flight();
        released = true;
        blades.target.set(x, y, z);
        blades.travel = smooth(t / 6) * (1 - smooth((t - 16) / 18));
        blades.swing = smooth((t - 4) / 6);
        blades.scale = scale;
    }

    private static final class Flight {

        private final Vector3d target = new Vector3d(), position = new Vector3d();
        private final Matrix4d origin = new Matrix4d(), destination = new Matrix4d();
        private final Quaterniond rotation = new Quaterniond(), turn = new Quaterniond();
        double travel, swing, scale;

        void move(int side, Matrix4d parent, Matrix4d local) {
            // Root-space travel keeps the tip on the already resolved wound while the eye recoils.
            parent.mul(local, origin);
            double wind = 1 - swing;
            double span = side * (6.85 * wind + 2.62);
            double rise = 1.96 + 4.7 * wind + 3.1 * Math.sin(Math.PI * travel);
            position.set(span, rise, .33 * side - .42)
                .div(scale)
                .add(target);
            origin.getTranslation(targetTemp)
                .lerp(position, travel, position);
            double tilt = side * (.29 + swing * .09);
            turn.rotationY(side * .12)
                .rotateZ(Math.PI + tilt);
            origin.getNormalizedRotation(rotation)
                .slerp(turn, travel)
                .normalize();
            destination.translation(position)
                .rotate(rotation)
                .scale(1 + travel * (.5 / scale - 1));
            parent.invertAffine(local)
                .mul(destination);
        }

        private final Vector3d targetTemp = new Vector3d();
    }

    private void pupil(Matrix4d parent, Matrix4d out) {
        // Project the head-space sightline back through the spinning iris rather than rolling the gaze with it.
        double s = Math.sin(aim), c = Math.cos(aim);
        double x = -parent.m01() * s - parent.m02() * c + .32 * shakeX;
        double y = -parent.m11() * s - parent.m12() * c + .23 * shakeY;
        double radius = Math.hypot(x, y);
        double centred = 1 - smooth(lid / .2);
        double travel = smooth((lid - .2) / .5);
        // The deepest rear edge is -3.95. The blade plane is crossed centred, square and fully open.
        double slide = centred * Math.min(11 + 4 * focus, 2.55 / Math.max(.001, radius));
        out.translate(x * slide, y * slide, -1.05 + 8.65 * travel);
        if (radius > 1e-6)
            out.rotate(centred * Math.min(.154, Math.asin(Math.min(1, radius))), y / radius, -x / radius, 0);
    }

    float light(String name) {
        double gain;
        if (name.startsWith("pupil")) gain = (.60 + .4 * flash + .1 * focus) * (1 - .96 * lid);
        else if (name.startsWith("aperture")) gain = .36 + .63 * flash;
        else if (name.startsWith("shutter_")) gain = .16 + .31 * lid + .49 * flash;
        else if (name.startsWith("cognition_")) gain = .15 + .36 * Math.abs(page[name.charAt(10) - '0']);
        else return 1;
        return (float) Math.min(1, gain * light);
    }
}
