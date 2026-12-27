// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;

/** The pupil takes the server sightline first. The five leaves of the shell catch up from front to back. */
final class ObserverMotion {

    private final double[] page = new double[5];
    static final String[] PORTS = { "cognition_3_mass_2", "cognition_4_mass_1", "cognition_0_mass_0",
        "cognition_1_mass_3", "cognition_2_mass_1" };
    private final Flight blades = new Flight();
    private int action;
    private double frame, plate, negative, mirror, detach, floor, azimuth, modelScale;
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
        action = skill;
        frame = tick;
        plate = negative = mirror = detach = azimuth = 0;
        floor = -6.25;
        modelScale = .3;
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
            for (int i = 0; i < ObserverClock.count(skill, phase); i++) {
                int start = ObserverClock.lock(skill, i);
                if (i > 0) start = Math.max(start, ObserverClock.contact(skill, i - 1) + 1);
                if (tick >= start) beat(skill, i, tick - ObserverClock.contact(skill, i), tick - start);
            }
            if (ObserverClock.causal(skill))
                release(skill, tick - ObserverClock.contact(skill, 0) - ObserverClock.AFTER);
        }
        roll += 7 * shakeX;
        iris += 13 * shakeY;
    }

    /** The cue ends long before the three coatings. Join-in-progress reads the actual, watchable film. */
    void status(EntityOldEcho eye) {
        if (authored || eye.getHealth() <= 0) return;
        int flags = eye.getDataWatcher()
            .getWatchableObjectInt(16);
        if ((flags & ObserverCombat.SKIPPING) != 0) plate = 1;
        if ((flags & ObserverCombat.WHITE) != 0) mirror = 1;
        if ((flags & ObserverCombat.REVERSED) != 0) negative = 1;
        modelScale = eye.height / 40.0;
        if (action != ObserverClock.VOLLEY && action != ObserverClock.ECLIPSE) return;
        CombatGeometry field = CausalBlade.wound(eye);
        if (field == null) return;
        floor = field.y - eye.posY;
        azimuth = Math.atan2(field.tx - field.x, field.tz - field.z) + toRadians(heading);
    }

    private static double step(double t) {
        return .18 * smooth((t - 4) / 1.4) + .23 * smooth((t - 12) / 1.5)
            + .27 * smooth((t - 20) / 1.4)
            + .32 * smooth((t - 30) / 1.5);
    }

    static double afterimage(double t) {
        return (step(t) - step(t - 1.9)) * 2.8;
    }

    private void beat(int skill, int i, double t, double age) {
        double side = (i & 1) == 0 ? 1 : -1;
        double prime = pulse(t + 6, 13, 6), hit = pulse(t, 2, 5), tail = pulse(t - 3, 3, 9);
        focus = Math.max(focus, pulse(age - 3, 3, 6));
        flash = Math.max(flash, pulse(t, 1, 3));
        // Keep the real leaves apart until the pupil has cleared their travel plane.
        lid = Math.max(lid, clamp(Math.min((t + 9) / 5, -t / 3)));
        switch (skill) {
            case ObserverClock.EXPOSURE -> {
                // The only exposure is the *closing* edge. The aperture opens again over an inert afterimage.
                double open = smooth(frame / 29) * smooth((66 - frame) / 22);
                lid = smooth((t + 6) / 6) * smooth((13 - t) / 11);
                depth += 1.8 * open - 2.3 * hit;
                dilate += 12 * open;
                iris += 52 * lid;
                roll -= 8 * open;
                focus += open;
            }
            case ObserverClock.SKIP -> {
                plate = step(age);
                for (int k = 0; k < page.length; k++) page[k] = step(age - .79 * k) - plate;
                shear += 15 * (step(age - 2) - plate);
            }
            case ObserverClock.NEGATIVE -> {
                double present = smooth(age / 34) * smooth((ObserverClock.end(skill) - age) / 8);
                shear += 9 * present;
                iris += 82 * (prime - tail * present);
                depth -= 2 * present;
                roll += 10 * pulse(t, 21, 9);
            }
            case ObserverClock.VOLLEY -> {
                detach = smooth(frame / 26) * smooth((122 - frame) / 25);
                double lift = smooth((t + 16) / 3) * smooth((-3 - t) / 9);
                iris += 19 * side * prime;
                depth += 2.2 * lift;
            }
            case ObserverClock.GAZE -> {
                double active = smooth(age / 35) * smooth((137 - age) / 39);
                roll += ObserverPattern.sweep(frame) * .19 * active;
                shear -= 15 * active;
                depth -= 3 * active;
                dilate += 11 * active;
                focus += active;
            }
            case ObserverClock.REVERSE -> {
                lid = 0;
                negative = .17 * smooth((age - 22) / 12) + .83 * smooth((age - 34) / 6);
                shear += 7 * smooth(age / 31);
                depth -= 1.46 * tail;
            }
            case ObserverClock.ECLIPSE -> {
                lid = 0;
                detach = smooth((age - 8) / 44) * smooth((166 - age) / 52);
                iris += 3.5 * age * detach;
                roll += 4 * detach;
                depth += 3 * detach;
            }
            default -> {
                depth += prime;
                iris += 11 * prime;
            }
        }
        for (int k = 0; k < page.length; k++) {
            double offset = 2.5 + (side < 0 ? 4 - k : k) * 1.16;
            page[k] += side * (.62 * pulse(age - offset, 2, 7) + pulse(t - offset, 2.4, 7));
        }
    }

    /** Damage has already been resolved when this motion starts. */
    private void release(int skill, double t) {
        double hold = smooth(frame / 32) * (1 - smooth(t / 8));
        double fling = pulse(t - 5, 5, 14);
        if (skill == ObserverClock.BLADE) {
            iris += 26 * hold - 44 * fling;
            shear -= 10 * hold - 18 * fling;
            depth += 1.7 * hold - 3.2 * fling;
        } else if (skill == ObserverClock.CINDER) {
            double breath = smooth(t / 5) * smooth((27 - t) / 14);
            depth += 1.5 * hold + 2.6 * breath;
            dilate += 13 * breath;
            iris -= 70 * breath;
            roll -= 5 * breath;
            plunge += .91 * breath;
        } else if (skill == ObserverClock.IMPLOSION) {
            double fold = pulse(t - 1, 12, 6);
            dilate -= 8 * fold;
            shear += 12 * fold - 14 * fling;
            depth -= 3 * fling;
            plunge -= 1.5 * fling;
        } else {
            double beam = smooth(t / 3) * smooth((27 - t) / 11);
            roll += 4 * hold;
            iris += 27 * hold + 80 * beam;
            depth += 3.8 * beam;
            dilate += 11 * beam;
            focus += beam;
        }
        flash += .75 * fling;
        for (int k = 0; k < page.length; k++) page[k] += pulse(t - 3 - k, 3, 17);
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d parent, Matrix4d out, double hurt) {
        if (name.endsWith("__glow")) return;
        if (name.equals("pupil")) {
            pupil(parent, out);
        } else if (name.startsWith("shutter_")) {
            // Park all eight leaves outside the 7.2 bore during transit. Their unrotated tips point outwards.
            double spread = 49 + dilate + 2 * shakeY;
            out.rotateZ(toRadians(180 - spread * (1 - smooth((lid - .7) / .3))));
            int k = name.charAt(8) - '0';
            // Stagger both sets outwards. Turning one set inwards clips the pupil under overlapping coatings.
            if (plate + negative > 0 && lid < .2) {
                boolean front = (k & 1) == 0;
                double open = 1 - smooth(lid / .2);
                out.translate(0, 0, -(plate * (front ? 3.76 : 2.52) + negative * 1.5) * open)
                    .rotateZ((front ? -.25 : -.77) * plate * open)
                    .scale(1 - .26 * plate * open);
            }
            if (released && (k == 2 || k == 6)) blades.move(k == 2 ? 1 : -1, parent, out);
            if (action == ObserverClock.ECLIPSE && detach > 0) eclipse(k, parent, out);
        } else {
            if (authored) rig.transform(out, name, clip, time);
            if (name.equals("root")) {
                out.translate(0, 20 + hover + plunge, 0)
                    .rotateYXZ(toRadians(drag), toRadians(-pitch), toRadians(roll))
                    .translate(0, -20, 0);
            } else if (name.equals("aperture")) {
                out.translate(0, 0, depth - .46 * focus - .29 * hover - 1.02 * plate)
                    .rotateZ(toRadians(iris + 45 * (plate + negative)));
            } else if (name.startsWith("cognition_")) {
                int layer = name.charAt(10) - '0';
                double sign = (layer & 1) == 0 ? 1 : -1;
                double flip = page[layer];
                if (name.length() == 11) {
                    double ring = authored ? 1 : 1.23 - .083 * plate;
                    if (action == ObserverClock.IMPLOSION) ring -= .36 * pulse(frame - 65, 12, 7);
                    if (action == ObserverClock.ECLIPSE) ring -= .61 * detach;
                    out.translate(
                        0,
                        sign * hover * .47,
                        .84 * Math.abs(flip) + hurt * .51 - 2.29 * plate - 1.74 * negative)
                        .rotateZ(toRadians(sign * (13 * flip + 4 * hover) + shear))
                        .rotateY(toRadians(sign * (2 * flip + 3 * shakeX)))
                        .scale(ring, ring, 1);
                } else if (name.startsWith("_mass_", 11)) {
                    int petal = name.charAt(17) - '0';
                    int arm = (petal & 1) == 0 ? -1 : 1;
                    if (!authored) out.scale(.882, .882, 1.085);
                    out.rotateZ(toRadians(sign * (4 * flip + 6 * hurt) + arm * (7 * plate + 6 * negative)));
                    if (action == ObserverClock.VOLLEY && detach > 0) {
                        for (int i = 0; i < PORTS.length; i++) if (name.equals(PORTS[i])) port(i, parent, out);
                    }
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
        released = true;
        blades.target.set(x, y, z);
        blades.travel = smooth(t / 6) * (1 - smooth((t - 16) / 18));
        blades.swing = smooth((t - 4) / 6);
        blades.scale = scale;
    }

    static Vector3d socket(int index, double tick, Vector3d result) {
        double i = index - 2, lift = 0;
        for (int k = 0; k < 3; k++) {
            double t = tick - ObserverClock.contact(ObserverClock.VOLLEY, k);
            lift += smooth((t + 16) / 3) * smooth((-3 - t) / 9);
        }
        return result.set(6.1 * i, 16.92 - 1.46 * i * i + .68 * lift, 1.47 + 1.31 * Math.abs(i) - 1.06 * lift);
    }

    private void port(int index, Matrix4d parent, Matrix4d out) {
        double i = index - 2;
        socket(index, frame, blades.position).mul(-1, 1, -1)
            .add(0, floor, 0)
            .div(modelScale)
            .rotateY(azimuth);
        blades.turn.rotationYXZ(azimuth - .093 * i, -.52, -.52 * i);
        blades.align(parent, out, detach, .245 / modelScale);
    }

    private void eclipse(int index, Matrix4d parent, Matrix4d out) {
        double go = smooth((frame - 13 - 1.8 * index) / (41 - 1.8 * index))
            * smooth((148 + 2 * index - frame) / (36 + 1.1 * index));
        double a = azimuth + index * Math.PI / 4;
        double r = ObserverPattern.outer(frame) - .6;
        double y = 1.5 + 4.7 * smooth((60 - frame) / 31) + 5.15 * Math.sin(Math.PI * go);
        blades.position.set(-Math.sin(a) * r, floor + y, -Math.cos(a) * r)
            .div(modelScale);
        blades.turn.rotationY(a)
            .rotateX(Math.PI / 2 + .087)
            .rotateZ(index * Math.PI / 4);
        blades.align(parent, out, go, .444 / modelScale);
    }

    private static final class Flight {

        private final Vector3d target = new Vector3d(), position = new Vector3d();
        private final Matrix4d origin = new Matrix4d(), destination = new Matrix4d();
        private final Quaterniond rotation = new Quaterniond(), turn = new Quaterniond();
        double travel, swing, scale;

        /** Position an actual child at its world-space pivot, compensating for its moving, scaled parents. */
        void align(Matrix4d parent, Matrix4d local, double go, double size) {
            if (go <= 0) return;
            if (go < 1) {
                parent.mul(local, origin);
                origin.getTranslation(targetTemp)
                    .lerp(position, go, position);
                origin.getUnnormalizedRotation(rotation)
                    .slerp(turn, go)
                    .normalize();
                origin.getScale(targetTemp);
                targetTemp.lerp(target.set(size), go);
                destination.translation(position)
                    .rotate(rotation)
                    .scale(targetTemp);
            } else destination.translation(position)
                .rotate(turn)
                .scale(size);
            parent.invertAffine(local)
                .mul(destination);
        }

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

    /** The film turns about z = -12.6. Keep the projected figure and outgoing light on the exposed face. */
    double front() {
        return -12.6 - 4.9 * Math.cos(Math.PI * negative * (1 - smooth(lid / .2)));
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
        out.translate(x * slide, y * slide, -1.05 + 8.65 * travel - 1.14 * negative * centred);
        if (centred > 0 && plate + negative + mirror > 0) {
            out.rotateZ(Math.PI * .25 * (negative - plate) * centred)
                .rotateX(Math.PI * negative * centred)
                .scale(1 + (.11 * plate + .19 * negative + .13 * mirror) * centred);
        }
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
