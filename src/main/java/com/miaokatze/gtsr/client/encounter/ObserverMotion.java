// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
    static final String[] PORTS = { "cognition_4_mass_3", "cognition_0_mass_3", "cognition_3_mass_2",
        "cognition_4_mass_1", "cognition_0_mass_0", "cognition_1_mass_3", "cognition_2_mass_1", "cognition_0_mass_1",
        "cognition_2_mass_2" };
    private final Flight blades = new Flight();
    private int action;
    private double frame, plate, negative, mirror, detach, floor, azimuth, modelScale, bloom, fold;
    private double flat, shellRadius, shellAngle, shellTilt;
    private boolean released;
    private double last = Double.NaN, drag, bank, spasm;
    private float heading;
    private boolean authored;
    private double flare, slit, lid, focus, flash, light, hover, plunge, pitch, iris, roll, depth, shear, dilate, aim,
        shakeX, shakeY;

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
        plate = negative = mirror = detach = azimuth = bloom = fold = flat = 0;
        floor = -6.25;
        modelScale = .3;
        Arrays.fill(page, 0);
        flare = slit = lid = focus = flash = plunge = iris = roll = depth = shear = dilate = 0;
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
            if (skill == ObserverClock.ECLIPSE) eclipsePose(tick);
            else if (ObserverClock.causal(skill))
                release(skill, tick - ObserverClock.contact(skill, 0) - ObserverClock.AFTER);
            else for (int i = 0; i < ObserverClock.count(skill, phase); i++) {
                int start = ObserverClock.lock(skill, i);
                if (i > 0) start = Math.max(start, ObserverClock.contact(skill, i - 1) + 1);
                if (tick >= start) beat(skill, i, tick - ObserverClock.contact(skill, i), tick - start);
            }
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
                double open = smooth(age / (i == 0 ? 29 : 10)) * smooth((12 - t) / 12);
                double close = smooth((t + 6) / 6) * smooth((13 - t) / 11);
                lid = Math.max(lid, close);
                plunge += side * 2.3 * open - 3.4 * tail;
                depth += 3.2 * open - 4.8 * hit;
                dilate += 16 * open;
                iris += side * (52 * close + 23 * open);
                roll -= 13 * side * open;
                slit = Math.max(slit, smooth((t + 19) / 9) * smooth((4 - t) / 5));
                focus += open;
            }
            case ObserverClock.SKIP -> {
                plate = step(age);
                double ghost = afterimage(age);
                for (int k = 0; k < page.length; k++) page[k] = 2.1 * (step(age - .79 * k) - plate);
                shear += 51 * (step(age - 2) - plate);
                roll += 8 * ghost;
                depth -= 4 * ghost;
                iris += 25 * ghost;
                plunge += 2.6 * ghost;
            }
            case ObserverClock.NEGATIVE -> {
                double present = smooth(age / 34) * smooth((ObserverClock.end(skill) - age) / 8);
                shear += 18 * present;
                roll -= 12 * present;
                dilate += 12 * present;
                iris += 82 * (prime - tail * present);
                depth -= 4 * present;
                roll += 18 * pulse(t, 21, 8);
                plunge += 3.3 * present;
            }
            case ObserverClock.VOLLEY -> {
                detach = smooth(frame / 26) * smooth((122 - frame) / 16);
                double lift = smooth((t + 16) / 3) * smooth((-3 - t) / 9);
                shear += side * (14 * lift - 11 * tail);
                iris += 38 * side * prime;
                depth += 3.8 * lift;
                plunge += 4.2 * lift - 2.6 * tail;
                pitch += 8 * lift;
                roll += side * 11 * prime;
            }
            case ObserverClock.GAZE -> {
                if (i == 0) {
                    // Hold at the far edge and wind the iris backwards before the returning sweep.
                    double active = smooth(age / 35) * smooth((144 - age) / 18);
                    double angle = ObserverPattern.sweep(frame);
                    double wind = pulse(frame - 89, 9, 7);
                    roll += (angle * .41 - 23 * wind) * active;
                    pitch += (7 * Math.sin(toRadians(angle)) - 12 * wind) * active;
                    shear -= 26 * active;
                    depth += 6 * wind - 5 * active;
                    plunge += (3.3 + 2.6 * Math.cos(toRadians(angle * 2))) * active + 3.2 * wind;
                    iris += 1.6 * angle * active + 58 * wind;
                    dilate += 11 * active;
                    focus += active;
                }
            }
            case ObserverClock.REVERSE -> {
                lid = 0;
                negative = .17 * smooth((age - 22) / 12) + .83 * smooth((age - 34) / 6);
                double invert = pulse(t + 3, 22, 11);
                iris -= 78 * invert;
                shear += 24 * invert;
                roll -= 16 * invert;
                plunge -= 3.8 * invert;
                depth -= 3.7 * tail;
            }
        }
        for (int k = 0; k < page.length; k++) {
            double offset = 2.5 + (side < 0 ? 4 - k : k) * 1.16;
            page[k] += side * (.62 * pulse(age - offset, 2, 7) + pulse(t - offset, 2.4, 7));
        }
    }

    /** The first slam hits close to the eye. The second throws the same petals back out to the farther ring. */
    private void eclipsePose(double tick) {
        double launch = pulse(tick - 32, 30, 29);
        double close = ObserverGlass.smooth(tick, 60, 112);
        double crown = crown(tick), slam = pulse(tick - 134, 6, 12) + pulse(tick - 154, 6, 18);
        detach = smooth((tick - 8) / 44) * smooth((172 - tick) / 18);
        bloom = .92 * launch + .65 * crown + .51 * pulse(tick - 144, 9, 25);
        fold = close * smooth((145 - tick) / 18);
        double crank = 180 * smooth(tick / 54) + 145 * close
            + 35 * smooth((tick - 112) / 22)
            - 90 * pulse(tick - 147, 13, 22);
        iris = crank + 52 * crown - 27 * slam;
        roll = -19 * launch + 13 * detach - 26 * crown + 7 * slam;
        // Turn the whole chassis over before the blades descend. During the two impacts the optical
        // axis stays vertical. Recoil is translation along that axis, independent of the target's height.
        flat = smooth((tick - 3) / 36) * smooth((174 - tick) / 11);
        pitch += (90 - pitch) * flat;
        aim += (Math.PI / 2 - aim) * flat;
        plunge = 7.6 * launch + (20 - 7.4 * close) * flat + 13 * crown - 4.8 * slam;
        depth = -4.3 * flat + 2 * crown - 2 * slam;
        shellRadius = 9.6 - 3.9 * close + 2.1 * crown + 1.65 * slam;
        shellAngle = .014 * tick + .85 * close - .46 * slam;
        shellTilt = .14 + .26 * crown;
        shear = -29 * fold + 22 * (pulse(tick - 134, 5, 12) - pulse(tick - 154, 5, 14));
        slit = (.52 * detach + .48 * fold) * (1 - slam);
        flash = .48 * detach + .9 * pulse(tick - 60, 6, 11) + 1.2 * slam;
        for (int k = 0; k < page.length; k++) {
            page[k] = 1.7 * pulse(tick - 22 - 4 * k, 19, 21) + .76 * Math.sin(tick * .16 - k) * detach
                - 1.9 * pulse(tick - 134 - 2 * k, 8, 14)
                + 1.9 * pulse(tick - 154 - 2 * (4 - k), 8, 12);
        }
    }

    static double crown(double tick) {
        return smooth((tick - 112) / 14) * smooth((134 - tick) / 6)
            + smooth((tick - 134) / 12) * smooth((154 - tick) / 6);
    }

    static double bladeHeight(double tick) {
        return 1.5 + 7.8 * crown(tick);
    }

    static double bladeRadius(double tick) {
        return ObserverPattern.outer(tick) - .6 + 5 * smooth((tick - 112) / 16) + 12 * smooth((tick - 134) / 15);
    }

    /** Damage has already been resolved when this motion starts. */
    private void release(int skill, double t) {
        // Until the delayed cause even the shutters use the neutral pose. Only the victim sees the wound.
        if (t <= 0) return;
        flare = smooth(t / 3) * smooth((21 - t) / 14);
        double fling = pulse(t - 5, 5, 14);
        double recoil = pulse(t - 3, 3, 18);
        plunge += 3.4 * recoil;
        pitch -= 9 * recoil;
        depth += 2.7 * recoil;
        if (skill == ObserverClock.BLADE) {
            iris += -62 * fling;
            shear += 24 * fling;
            depth -= 4.2 * fling;
        } else if (skill == ObserverClock.CINDER) {
            double breath = smooth(t / 5) * smooth((27 - t) / 14);
            depth += 2.6 * breath;
            dilate += 13 * breath;
            // Rotate the carrier instead of turning each blade tip through the pupil.
            iris += 360 * smooth(t / 19) - 43 * breath;
            roll -= 17 * breath;
            plunge += .91 * breath;
        } else if (skill == ObserverClock.IMPLOSION) {
            double fold = pulse(t - 3, 3, 6);
            dilate -= 8 * fold;
            shear += 12 * fold - 14 * fling;
            depth -= 3 * fling;
            plunge -= 8 * fling;
        } else {
            double beam = smooth(t / 3) * smooth((27 - t) / 11);
            roll += 14 * beam;
            iris += 80 * beam;
            depth -= 4.8 * beam;
            dilate += 11 * beam;
            focus += beam;
        }
        flash += .75 * fling;
        for (int k = 0; k < page.length; k++) page[k] += 1.68 * pulse(t - 3 - k, 3, 17);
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
            if (flare > 0 && (action == ObserverClock.LANCE || action == ObserverClock.IMPLOSION)) {
                double a = k * Math.PI / 4;
                double x = Math.sin(a), y = Math.cos(a);
                if (action == ObserverClock.LANCE) out.translate(0, 0, -5.36 * flare)
                    .rotateX(.74 * y * flare)
                    .rotateY(-.74 * x * flare);
                else out.rotateX(1.12 * x * flare);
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
                    if (action == ObserverClock.IMPLOSION) ring -= .36 * pulse(frame - 67, 3, 7);
                    if (action == ObserverClock.ECLIPSE) {
                        ring += .46 * bloom - .28 * fold;
                        out.translate(0, 0, sign * (6.3 * bloom - 4 * fold))
                            .rotateZ(toRadians(sign * (37 * bloom + 52 * fold)))
                            .rotateY(toRadians(sign * (12 * bloom - 16 * fold)));
                    }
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
                    if (flat > 0) {
                        orbit(layer, petal, parent, out);
                    } else if (action == ObserverClock.VOLLEY && detach > 0) {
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
        double i = index - ObserverPattern.COLUMNS / 2, lift = 0;
        for (int k = 0; k < ObserverClock.count(ObserverClock.VOLLEY, 4); k++) {
            double t = tick - ObserverClock.contact(ObserverClock.VOLLEY, k);
            lift += smooth((t + 16) / 3) * smooth((-3 - t) / 9);
        }
        return result.set(5.6 * i, 18.1 - .58 * i * i + 1.4 * lift, 1.47 + 1.31 * Math.abs(i) - 1.84 * lift);
    }

    /** The twenty shell panels counter-rotate in two tiers behind the downward-facing aperture. */
    private void orbit(int layer, int petal, Matrix4d parent, Matrix4d out) {
        int index = petal * page.length + layer;
        double sign = (index & 1) == 0 ? 1 : -1;
        double a = (index - 2) * Math.PI / 10 + sign * shellAngle;
        double r = shellRadius * (sign > 0 ? 1.22 : .93);
        double y = 9.4 + modelScale * (plunge + depth) + .74 * sign + .34 * Math.sin(3 * a);
        blades.position.set(-Math.sin(a) * r, floor + y, -Math.cos(a) * r)
            .div(modelScale);
        blades.turn.rotationYXZ(a, -Math.PI / 2 + sign * shellTilt, petal * Math.PI / 2 + .14 * sign);
        double size = (petal & 1) == 0 ? .19 : .22;
        blades.align(parent, out, flat, size * shellRadius / 9.6 / modelScale);
    }

    private void port(int index, Matrix4d parent, Matrix4d out) {
        double i = index - ObserverPattern.COLUMNS / 2;
        socket(index, frame, blades.position).mul(-1, 1, -1)
            .add(0, floor, 0)
            .div(modelScale)
            .rotateY(azimuth);
        blades.turn.rotationYXZ(azimuth - .093 * i, -.52, -.52 * i);
        blades.align(parent, out, detach, .245 / modelScale);
    }

    /** Fade the one shutter crossing the camera, including its glow. Use both ends of the posed blade. */
    float opacity(int index, Matrix4d world, Vector3d view) {
        if (action != ObserverClock.ECLIPSE || world == null) return 1;
        double a = index * Math.PI / 4;
        double x = Math.sin(a), y = Math.cos(a);
        Vector3d base = world.transformPosition(blades.target.set(14.35 * x, 20 + 14.35 * y, -9.83))
            .mul(modelScale);
        Vector3d edge = world.transformDirection(blades.targetTemp.set(10.2 * x, 10.2 * y, 0))
            .mul(modelScale);
        double along = clamp((view.dot(edge) - base.dot(edge)) / Math.max(1e-8, edge.lengthSquared()));
        return (float) ObserverGlass.smooth(
            base.fma(along, edge)
                .distance(view),
            1.55,
            4.5);
    }

    private void eclipse(int index, Matrix4d parent, Matrix4d out) {
        double go = smooth((frame - 13 - 1.8 * index) / (41 - 1.8 * index))
            * smooth((165 + index - frame) / (11 + index));
        double a = azimuth + index * Math.PI / 4;
        double r = bladeRadius(frame);
        double y = bladeHeight(frame) + 4.7 * smooth((60 - frame) / 31) + 5.15 * Math.sin(Math.PI * go);
        // Pivot in the radial plane only. A short reverse pitch sells the bite without widening the shutters.
        double strike = pulse(frame - ObserverClock.contact(ObserverClock.ECLIPSE, 0), 5, 8)
            + pulse(frame - ObserverClock.contact(ObserverClock.ECLIPSE, 1), 3, 6)
            + pulse(frame - ObserverClock.contact(ObserverClock.ECLIPSE, 2), 3, 6);
        blades.position.set(-Math.sin(a) * r, floor + y, -Math.cos(a) * r)
            .div(modelScale);
        blades.turn.rotationY(a)
            .rotateX(Math.PI / 2 + .145 + .92 * crown(frame) - .34 * strike)
            .rotateZ(index * Math.PI / 4);
        blades.align(parent, out, go, .832 / modelScale);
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
        if (slit > 0) out.scale(1 - .72 * slit * centred, 1, 1);
        if (radius > 1e-6)
            out.rotate(centred * Math.min(.154, Math.asin(Math.min(1, radius))), y / radius, -x / radius, 0);
    }

    float illumination() {
        return (float) light;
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
