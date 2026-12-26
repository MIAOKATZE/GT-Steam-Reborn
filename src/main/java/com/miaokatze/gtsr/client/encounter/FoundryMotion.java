// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock.contact;
import static java.lang.Math.toRadians;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;

/** DC-02. The hips carry the weight, the two shoes are rooted independently and the rams ride the wrists. */
public final class FoundryMotion {

    private static final class Side {

        final FoundryArm tool = new FoundryArm();
        double arm, elbow, spread, ram, strike, lift, foot, lateral, bank, thigh, knee, pressure;

        void reset() {
            tool.active = tool.detached = false;
            arm = 5;
            elbow = 11;
            spread = ram = strike = lift = foot = lateral = pressure = 0;
        }

        // Match the authored hip (5.48,.29), knee (3.11,.25) and root-bound ankle (.90,.24).
        void plant(double drop, double lean) {
            double y = 4.58 - drop - lift, z = .05 - lean - foot;
            bank = Math.atan2(lateral, y);
            y = Math.hypot(y, lateral);
            double a = Math.hypot(2.37, .04), b = Math.hypot(2.21, .01);
            double d = Math.min(a + b, Math.hypot(y, z));
            double bend = Math.acos(Math.min(1, (d * d - a * a - b * b) / (2 * a * b)));
            thigh = Math.atan2(z, y) + Math.atan2(b * Math.sin(bend), a + b * Math.cos(bend)) - Math.atan2(.04, 2.37);
            knee = Math.atan2(.04, 2.37) - Math.atan2(.01, 2.21) - bend;
        }

        void stride(double t, double weight, double x, double z) {
            // Four ticks in contact. Cancel the actual entity advance for the entire planted interval.
            double step = t - 8 * Math.floor(t / 8);
            double swing = Math.max(0, (step - 4) / 4);
            double travel = weight * (2 - step + 8 * smooth(swing));
            lateral = x * travel;
            foot = z * travel;
            double arc = Math.sin(Math.PI * swing);
            lift = weight * .76 * arc * arc;
        }
    }

    private final Side right = new Side(), left = new Side();
    private final Matrix4d shoe = new Matrix4d();
    private final Quaterniond level = new Quaterniond(), rotation = new Quaterniond();
    private double drop, lean, shift, pitch, roll, yaw, nod, vent, door, fan, power;

    private static double pulse(double t, double rise, double hold, double release) {
        return smooth(1 + t / rise) * (1 - smooth((t - hold) / release));
    }

    void sample(int skill, double t, int phase, double exposure) {
        power = skill < 0 ? 1 - smooth((t - 21) / 37) : 1;
        right.reset();
        left.reset();
        drop = lean = shift = pitch = roll = yaw = nod = vent = door = fan = 0;
        if (skill < 0) collapse(t);
        else if (skill == 1) hammer(t);
        else if (skill == 2) charge(t - contact(2, 0));
        else if (skill == FoundryClock.SUNDER) sunder(SunderPose.at(t), t, this, null, null);
        else {
            double load = smooth(t / 16) * smooth((FoundryClock.end(skill) - t) / 9);
            drop = .23 * load;
            pitch = -4 * load;
            for (int beat = 0;; beat++) {
                int at = contact(skill, beat);
                if (at < 0) break;
                if ((skill == 3 || skill == 6) && beat == 3 && phase < 3) continue;
                if (phase < 4 && (skill == 7 && beat == 3 || (skill == 8 || skill == 9) && beat == 4)) continue;
                accent(skill, beat, t - at);
            }
        }
        // A clean dodge opens the doors on the final contact. Finish that stroke during decompression.
        if (exposure >= 0) {
            door = smooth(exposure / 7) * smooth((FoundryClock.EXPOSED - exposure) / 9);
            vent += door;
            fan += door;
            drop += .62 * door;
            pitch -= 11 * door;
            nod -= 13 * door;
            left.spread += 15 * door;
            right.spread += 15 * door;
        }
        if (skill != FoundryClock.SUNDER) drop = Math.max(0, drop);
        right.plant(drop, lean);
        left.plant(drop, lean);
    }

    private static double unit(double t, double a, double b) {
        return Math.max(0, Math.min(1, (t - a) / (b - a)));
    }

    private static double hold(double t, double a, double b, double c, double d) {
        return smooth(unit(t, a, b)) * (1 - smooth(unit(t, c, d)));
    }

    private static double arc(double t, double a, double b) {
        double u = unit(t, a, b);
        return 4 * u * (1 - u);
    }

    private static double mix(double a, double b, double progress) {
        return a + (b - a) * progress;
    }

    private static void step(Side leg, double t, double a, double b, double side, double ahead, double lift) {
        double u = smooth(unit(t, a, b));
        leg.foot = mix(leg.foot, -ahead, u);
        leg.lateral = mix(leg.lateral, -side, u);
        leg.lift += lift * arc(t, a, b);
    }

    private void hammer(double t) {
        double fold = hold(t, 0, 10, 12, 24), wind = smooth(unit(t, 7, 26)) * (1 - Math.pow(unit(t, 31, 40), 2));
        double brace = hold(t, 4, 20, 53, 79), stride = hold(t, 15, 36, 55, 77);
        double swing = Math.pow(unit(t, 30, 40), 2.72);
        double down = swing * (1 - smooth(unit(t, 61, 70)));
        double bend = hold(t, 31, 42, 50, 68), pry = arc(t, 49, 61);
        double kick = t < 40 ? 0 : Math.exp((40 - t) * .19) * Math.sin((t - 40) * .65);
        drop = 1.83 * fold + 2.19 * bend + .44 * kick - .99 * pry + .52 * arc(t, 61, 69);
        lean = -.88 * fold + .84 * brace + 1.69 * stride + .5 * bend - .65 * pry;
        shift = -1.23 * wind + 1.18 * bend + .66 * pry;
        yaw = Math.toDegrees(1.07 * wind - 1.14 * bend + .43 * pry - .12 * kick);
        pitch = Math.toDegrees(-.96 * bend + .54 * wind - .52 * fold + .38 * pry);
        roll = Math.toDegrees(-.36 * wind + .42 * bend - .31 * pry);
        nod = 14 * wind - 11 * bend;
        fan = .51 * wind + .72 * down;
        vent = .55 * pulse(t - 42, 2, 3, 12);
        right.pressure = Math.max(wind, .73 * down);
        // The breaker face is 1.75 blocks in front of the wrist. Pin its centre over (0,9) through the rebound.
        right.tool.target(
            4.88 + 2.31 * wind - 5 * down - 2.25 * arc(t, 31, 40),
            3.24 - .52 * fold + 14.05 * smooth(unit(t, 8, 26)) * (1 - swing) - .588 * down + 5.2 * arc(t, 61, 77),
            .26 - 4.41 * hold(t, 6, 24, 27, 37) + 6.97 * hold(t, 28, 40, 64, 80) + 3.61 * arc(t, 31, 40),
            -1.44 * hold(t, 16, 29, 32, 40),
            .75 * wind,
            -.39 * wind);
        left.tool.target(
            -4.88 - 1.93 * brace + .84 * wind,
            3.24 - .59 * brace + 2.46 * arc(t, 2, 18),
            .26 + 5.11 * brace,
            0,
            0,
            0);
        step(left, t, 3, 18, -1.24, 3.88, 2.68);
        step(right, t, 15, 28, 1.45, -1.66, 2.32);
        step(right, t, 32, 43, .61, 2.78, 2.37);
        step(right, t, 55, 67, .84, 4.33, 1.56);
        step(left, t, 65, 77, 0, 0, 1.29);
        step(right, t, 75, 86, 0, 0, 1.33);
    }

    /** The two cable attachment points use exactly the same rotation and lift as the detached arm. */
    public static void tether(SunderPose bay, double tick, Vector3d stump, Vector3d elbow) {
        sunder(bay, tick, null, stump, elbow);
    }

    private static void sunder(SunderPose bay, double t, FoundryMotion pose, Vector3d stump, Vector3d elbow) {
        double hook = hold(t, 6, 25, 51, 70), grab = hold(t, 23, 54, 117, 163);
        double hit = bay.swing * (1 - bay.recover), brace = hold(t, 31, 57, 89, 107);
        double draw = hold(t, 12, 25, 34, 45), launch = arc(t, 70, 102);
        double pitch = .26 * brace - .93 * hit - .67 * draw - .66 * bay.catchQ + .23 * launch;
        double roll = -.26 * brace + .34 * hit + .36 * bay.catchQ;
        double yaw = .69 * draw - 1.04 * brace + 1.86 * arc(t, 68, 104) - 1.26 * hit;
        double shift = -1.26 * brace + 1.19 * draw + 1.21 * hit;
        double lean = -3.6 * bay.raised + 1.09 * hit - .64 * launch;
        double kick = t < 108 ? 0 : Math.exp((108 - t) * .19) * Math.sin((t - 108) * .65);
        double drop = 2.13 * draw + 2.49 * bay.catchQ + 2.39 * hit + .42 * kick - 2.25 * launch;
        double lx = mix(-6.82, bay.seamX - .53, hook) + .87 * launch;
        double ly = mix(2.654, Math.max(2.654, bay.seamY + .74), hook) + 4.78 * arc(t, 0, 25) + 5.51 * launch;
        double lz = mix(.88 - 3.6 * bay.raised, bay.seamZ + .33, hook) - 3.63 * launch;
        if (pose == null) {
            stump.set(4.65, 5.05, 0)
                .rotateX(pitch)
                .rotateY(yaw)
                .rotateZ(roll)
                .add(shift + 1.11, 5.6 - drop - 2.88, .3225 - lean - 1.06)
                .mul(-1, 1, -1);
            elbow.set(lx + .64, Math.max(3.055, ly) + 2.83 - 2.51 * hook, lz - 1.46);
            return;
        }
        pose.pitch = Math.toDegrees(pitch);
        pose.roll = Math.toDegrees(roll);
        pose.yaw = Math.toDegrees(yaw);
        pose.shift = shift;
        pose.lean = lean;
        pose.drop = drop;
        pose.nod = 24 * draw - 27 * hold(t, 35, 56, 86, 98);
        pose.fan = .62 * hook + .75 * hit;
        pose.vent = .65 * bay.catchQ + .74 * hold(t, 101, 108, 113, 137);
        pose.left.pressure = hook;
        pose.right.pressure = hold(t, 29, 93, 115, 152);
        pose.left.tool.target(lx, ly, lz, 0, 0, 0);
        pose.left.tool.detach(hook);
        double weld = hold(t, 40, 55, 123, 158);
        pose.right.tool.target(
            mix(mix(6.15, 4.03, grab), bay.pickX + .37 + 1.11 * bay.swing, weld),
            mix(mix(3.21, 9.73, grab), Math.max(2.654, bay.pickY - .08 + 1.29 * bay.swing), weld),
            mix(mix(.43 - 3.6 * bay.raised, -2.18, grab), bay.pickZ - .75, weld),
            -.28 * grab,
            0,
            0);
        step(pose.left, t, 1, 16, -1.31, 1.68, 2.12);
        step(pose.right, t, 13, 29, .67, -2.59, 1.99);
        step(pose.left, t, 29, 45, -.87, -5.35, 1.86);
        step(pose.right, t, 46, 58, .86, -5.69, 2.30);
        step(pose.left, t, 62, 76, -1.83, -3.71, 2.16);
        step(pose.right, t, 84, 101, 1.28, -.41, 3.41);
        step(pose.left, t, 119, 144, 0, 0, 1.48);
        step(pose.right, t, 143, 173, 0, 0, 1.39);
    }

    private void charge(double t) {
        double brace = pulse(t + 19, 17, 10, 9);
        double run = smooth((t + 13) / 13) * smooth((FoundryClock.CHARGE_STEPS + 9 - t) / 9);
        double stop = t - FoundryClock.CHARGE_STEPS;
        double brake = pulse(stop - 4, 4, 8, 18);
        double recover = pulse(stop - 16, 7, 2, 20);
        double press = .62 * brace + run;
        double travel = Math.min(t, FoundryClock.CHARGE_STEPS);
        right.stride(travel, run, 0, -FoundryClock.CHARGE_STEP);
        left.stride(travel + 4, run, 0, -FoundryClock.CHARGE_STEP);
        // The chest carries through launch, but the shoes must finish pushing off before the first step.
        double push = brace * smooth(-t / 3);
        right.foot += .94 * push;
        left.foot -= .67 * push;
        double stride = Math.sin(t * Math.PI / 4) * run;
        right.lateral -= .96 * brake;
        right.foot -= 1.83 * brake;
        left.lateral += 1.21 * brake;
        left.foot += 1.37 * brake;
        drop = 1.48 * brace + .85 * run + 1.24 * brake + .19 * recover;
        // Pitch and twist put the right pauldron in front. Keep the leading shell inside the moving lane.
        shift = .82 * run - .37 * stride + .38 * brake;
        lean = -.31 * brace - 2.76 * run + .61 * brake;
        pitch = -18 * brace - 34 * run - 21 * brake + 6 * recover;
        nod = -22 * brace - 5 * run - 8 * brake;
        yaw = -17 * brace - 46 * run + 5 * stride - 13 * brake;
        roll = 5 * brace + 9 * run + 3 * stride - 7 * brake;
        right.arm += 43 * press;
        left.arm += 25 * press;
        right.elbow += 42 * press;
        left.elbow += 26 * press;
        right.ram = left.ram = .73 * run - 1.35 * brake;
        fan = .54 * press + .8 * brake;
        right.pressure = Math.min(1, brace + .75 * run);
        left.pressure = .36 * run;
    }

    /** Mobile attacks circle or retreat while their warning stays fixed. Step only if the body actually moved. */
    void follow(double elapsed, double dx, double dz, float facing) {
        double length = Math.hypot(dx, dz);
        if (elapsed < 0 || length < .001) return;
        double scale = Math.min(1, .4 / length), angle = toRadians(facing);
        double x = (-dx * Math.cos(angle) - dz * Math.sin(angle)) * scale;
        double z = (dx * Math.sin(angle) - dz * Math.cos(angle)) * scale;
        double weight = smooth(elapsed / 3) * smooth(length / .22);
        right.stride(elapsed, weight, x, z);
        left.stride(elapsed + 4, weight, x, z);
        right.plant(drop, lean);
        left.plant(drop, lean);
    }

    private void accent(int skill, int beat, double t) {
        if (t < -32 || t > 14) return;
        int side = (beat & 1) == 0 ? -1 : 1;
        Side lead = side < 0 ? right : left, counter = side < 0 ? left : right;
        double wind = pulse(t + 9, beat == 0 ? 20 : 6, 4, 5);
        double hit = pulse(t, 4, 2, 6);
        double tail = pulse(t - 5, 4, 0, 7);
        double blow = hit - .24 * tail;
        double pressure = Math.max(wind, .74 * hit);
        if (skill == 5 || skill == 6 || skill == 9 || skill == 10 && (beat == 2 || beat == 3)) {
            left.pressure = Math.max(left.pressure, pressure);
            right.pressure = Math.max(right.pressure, pressure);
        } else lead.pressure = Math.max(lead.pressure, pressure);
        switch (skill) {
            case 3 -> {
                double raise = pulse(t + 5, beat == 3 ? 5 : 8, 1, 4);
                lead.lift += 1.34 * raise;
                lead.foot -= .88 * raise;
                shift -= side * .48 * raise;
                drop += .56 * blow;
                roll -= side * (8 * raise + 4 * hit);
                counter.arm += 42 * raise;
                lead.elbow += 20 * hit;
            }
            case 4 -> {
                double thrust = beat == 0 ? 1 : beat == 1 ? -1 : 0;
                yaw += 22 * thrust * (wind - blow);
                pitch -= 9 * thrust * blow;
                left.arm += 36 * wind + 47 * thrust * hit;
                right.arm += 36 * wind + 47 * thrust * hit;
                left.spread += 40 * (1 - Math.abs(thrust)) * hit;
                right.spread += 40 * (1 - Math.abs(thrust)) * hit;
                left.ram += blow;
                right.ram += blow;
            }
            case 5 -> {
                double spread = beat == 1 ? -8 : 24;
                drop += .63 * hit;
                pitch += 6 * wind - 13 * blow;
                left.spread += spread * wind;
                right.spread += spread * wind;
                left.arm += 63 * wind + 21 * hit;
                right.arm += 63 * wind + 21 * hit;
                left.strike += hit;
                right.strike += hit;
                fan += wind;
            }
            case 6 -> {
                double close = (22 - Math.min(beat, 2) * 16) * hit;
                right.spread += 27 * wind + close;
                left.spread += 20 * wind + close;
                right.arm += 23 * wind + 35 * hit;
                left.arm += 32 * wind + 35 * hit;
                left.ram += blow;
                right.ram += blow;
                pitch -= 9 * hit;
            }
            case 7 -> {
                double aim = wind + hit;
                lead.arm += 56 * aim;
                lead.elbow += 18 * aim;
                lead.ram += .95 * wind - .96 * blow;
                yaw += side * (beat == 1 ? 27 : 9) * (wind - blow);
                pitch += 10 * blow;
                fan += aim;
                vent += beat == 2 ? hit : .48 * wind;
            }
            case 8 -> {
                double cut = (beat < 2 ? 1 : -1) * (wind - blow);
                yaw += 24 * cut;
                roll -= side * 7 * wind;
                lead.spread += 23 * wind - 13 * hit;
                lead.arm += 58 * wind + 35 * hit;
                counter.elbow += 31 * wind;
                lead.ram += blow;
            }
            case 9 -> {
                double squeeze = Math.min(beat + 1, 4) * .25;
                drop += squeeze * .54 * hit;
                vent += .9 * wind - .23 * hit;
                fan += squeeze * wind;
                left.arm += 33 * wind + 24 * hit;
                right.arm += 33 * wind + 24 * hit;
                left.spread += 26 * wind - 8 * squeeze * hit;
                right.spread += 26 * wind - 8 * squeeze * hit;
                pitch -= 10 * squeeze * blow;
            }
            case 10 -> {
                boolean shear = beat < 2 || beat >= 4;
                yaw += shear ? 30 * side * (blow - wind) : 0;
                roll += shear ? side * (10 * wind - 6 * hit) : 0;
                fan += wind + hit;
                pitch += 8 * wind - 12 * hit;
                lead.arm += 60 * wind + 35 * hit;
                counter.arm += shear ? 17 * wind : 60 * wind + 26 * hit;
                lead.ram += blow;
                if (!shear) {
                    drop += .62 * hit;
                    left.strike += hit;
                    right.strike += hit;
                }
            }
            default -> {}
        }
    }

    /** Keep a cold housing on the unladen side. The exposed coal bed is the only white-hot surface. */
    static float light(FoundryMotion pose, String bone) {
        double power = pose == null ? 1 : pose.power;
        if (bone.equals("head__glow")) return (float) (.78 * power);
        boolean cell = bone.equals("furnace__glow") || bone.equals("core__glow");
        double open = pose == null ? 0 : pose.door;
        if (cell) return (float) (power * (.39 + .61 * open));
        double pressure = 0;
        if (pose != null) pressure = bone.contains("_r") ? pose.right.pressure
            : bone.contains("_l") ? pose.left.pressure : Math.min(1, Math.max(0, pose.vent));
        double load = bone.startsWith("shoulder_") ? .78 : bone.startsWith("ram_") ? .64 : .54;
        return (float) (power * (.17 + load * pressure * (1 - open)));
    }

    // Sample the existing 96-frame death clip clock, already stretched to the encounter's exit deadline.
    private void collapse(double t) {
        double buckle = smooth((t - 21) / 27), sink = smooth((t - 44) / 29);
        vent = pulse(t - 15, 15, 10, 42);
        door = pulse(t - 19, 14, 19, 45);
        fan = vent - .33 * sink;
        drop = 1.28 * buckle + .79 * sink;
        lean = .62 * buckle;
        pitch = -6 * vent - 27 * sink;
        roll = 8 * buckle - 6 * sink;
        nod = -33 * smooth((t - 16) / 44);
        right.arm += 22 * buckle + 43 * sink;
        left.arm += 27 * buckle + 44 * sink;
        left.spread = 12 * vent;
        right.strike = buckle;
        left.strike = sink;
    }

    static void armor(String name, Matrix4d out, double hurt) {
        if (hurt == 0) return;
        if (name.startsWith("plate_")) out.translate(0, 0, .17 * hurt);
        if (name.equals("head")) out.rotateX(toRadians(5 * hurt));
    }

    void apply(RigAsset rig, String name, Matrix4d parent, double form, Matrix4d out, double hurt) {
        armor(name, out, hurt);
        int s = name.endsWith("_r") || name.startsWith("mantlet_r_") ? -1 : 1;
        Side limb = s < 0 ? right : left;
        switch (name) {
            case "body" -> out.translate(0, -drop, -lean);
            case "torso" -> out.translate(shift, 0, 0)
                .rotateZYX(toRadians(roll), toRadians(yaw), toRadians(pitch));
            case "head" -> out.rotateYXZ(toRadians(-.55 * yaw), toRadians(nod - .44 * pitch), toRadians(-.38 * roll));
            case "furnace" -> out.translate(0, 0, -.67 * vent);
            case "door_l", "door_r" -> out.rotateY(toRadians(-s * 106 * door));
            case "foot_l", "foot_r" -> out.translate(limb.lateral, limb.lift, limb.foot);
            case "leg_l", "leg_r" -> out.rotateZ(limb.bank)
                .rotateX(limb.thigh);
            case "shin_l", "shin_r" -> out.rotateX(limb.knee);
            case "shoulder_l", "shoulder_r" -> out.rotateZ(toRadians(s * (limb.spread * .32 + 3 * fan)))
                .rotateX(toRadians(limb.arm * .16));
            case "arm_l", "arm_r" -> {
                if (limb.tool.active) limb.tool.arm(parent, out, s, floor(rig, form, s));
                else out.rotateZ(toRadians(s * limb.spread))
                    .rotateX(toRadians(limb.arm));
            }
            case "forearm_l", "forearm_r" -> {
                if (limb.tool.active) limb.tool.forearm(parent, out, s);
                else out.rotateX(toRadians(limb.elbow));
            }
            case "hand_l", "hand_r" -> {
                if (limb.tool.active) limb.tool.wrist(parent, out);
                else wrist(rig, parent, form, out, limb, s);
            }
            case "ram_l", "ram_r" -> out.translate(0, 0, -.64 * limb.ram);
            default -> {
                if (name.startsWith("mantlet_") && !name.endsWith("__glow"))
                    out.rotateZ(toRadians(s * (7 + 3 * (name.charAt(10) - '0')) * fan));
            }
        }
    }

    private double floor(RigAsset rig, double form, int side) {
        shoe.identity();
        if (form >= 0) rig.transform(shoe, side < 0 ? "breaker_r" : "breaker_l", "combat_forms", form);
        return 3.45 - .60 - shoe.m31() + .025;
    }

    private void wrist(RigAsset rig, Matrix4d parent, double form, Matrix4d out, Side limb, int side) {
        // The breaker extends by a different amount in each form. Level its face before compressing the piston.
        double floor = floor(rig, form, side);
        double height = parent.m31();
        double pin = Math.max(limb.strike, smooth((floor + 2.7 - height) / 1.7));
        if (pin <= 0) return;
        parent.getNormalizedRotation(level)
            .conjugate();
        double dy = Math.max(floor - height, (floor - height) * limb.strike);
        out.translate(parent.m01() * dy, parent.m11() * dy, parent.m21() * dy)
            .rotate(
                rotation.identity()
                    .slerp(level, pin));
    }
}
