// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock.contact;
import static java.lang.Math.toRadians;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.miaokatzecore.client.render.GlScope;

/** DC-02. The hips carry the weight, the two shoes are rooted independently and the rams ride the wrists. */
public final class FoundryMotion {

    private static final class Side {

        final FoundryArm tool = new FoundryArm();
        float coverage = 1;
        double arm, elbow, spread, ram, strike, lift, foot, lateral, bank, thigh, knee, collar, pressure;

        void reset() {
            tool.active = tool.detached = false;
            arm = 5;
            elbow = 11;
            spread = ram = strike = lift = foot = lateral = collar = pressure = 0;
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
    private final Vector3d closest = new Vector3d(), source = new Vector3d();
    private final Quaterniond level = new Quaterniond(), rotation = new Quaterniond();
    private double drop, lean, shift, pitch, roll, yaw, nod, vent, door, fan, power;
    private final FoundryCable line = new FoundryCable();
    private int action;
    private double shell, tension, heat, rootPitch, rootRoll, vault, drift;
    private double frame, sealedAge, radiance;
    private float bodyCoverage = 1;

    private static double pulse(double t, double rise, double hold, double release) {
        return smooth(1 + t / rise) * (1 - smooth((t - hold) / release));
    }

    static boolean nearEye(int slot) {
        return slot == 4 || slot == 8 || slot == 9 || slot == 10;
    }

    /** Fade a whole tool, including its lights, before the camera passes through its nested shells. */
    void prepareOpacity(BossPose pose, RigAsset rig, double time, double form) {
        left.coverage = right.coverage = 1;
        bodyCoverage = 1;
        // Keep a player looking out from beneath the landing chassis able to see the incoming cable.
        if (action == FoundryClock.TOW && pose.renderEye.y < 8 && pose.renderEye.y > -1)
            bodyCoverage = (float) smooth((Math.hypot(pose.renderEye.x, pose.renderEye.z) - 3) / 2.4);
        if (!nearEye(action) || rig.tools == null || pose.renderEye.lengthSquared() > 32 * 32) return;
        for (FoundryArm.Shell piece : rig.tools) {
            if ((action == 8 || action == 9) && !piece.left) continue;
            Side side = piece.left ? left : right;
            if (side.coverage == 0 || !rig.visible(piece.bone, FoundryClock.clip(action), time, form)) continue;
            Matrix4d world = pose.bone(rig, piece.bone, time, form);
            double gap = piece.gap(world, pose.renderEye, shoe, closest);
            side.coverage = Math.min(side.coverage, (float) smooth((gap - .32) / 1.35));
        }
    }

    float opacity(String group) {
        if (bodyCoverage == 1 && left.coverage == 1 && right.coverage == 1) return 1;
        return switch (group) {
            case "forearm_l", "hand_l", "breaker_l", "ram_l", "forearm_l__glow", "ram_l__glow" -> left.coverage;
            case "forearm_r", "hand_r", "breaker_r", "ram_r", "forearm_r__glow", "ram_r__glow" -> right.coverage;
            default -> bodyCoverage;
        };
    }

    void sample(int skill, double t, int phase, double exposure) {
        sample(skill, t, phase, exposure, 0);
    }

    void sample(int skill, double t, int phase, double exposure, int flags) {
        int stopped = FoundryClock.stopped(flags);
        action = skill;
        frame = t;
        radiance = 0;
        sealedAge = -1;
        power = skill < 0 ? 1 - smooth((t - 21) / 37) : 1;
        right.reset();
        left.reset();
        drop = lean = shift = pitch = roll = yaw = nod = vent = door = fan = 0;
        shell = tension = heat = rootPitch = rootRoll = vault = drift = 0;
        switch (skill) {
            case -1 -> collapse(t);
            case 1 -> hammer(t);
            case 2 -> charge(t - contact(2, 0));
            case 3 -> brace(t);
            case 4 -> pincer(t);
            case 5 -> jet(t);
            case 6 -> vent(t, phase);
            case 7 -> slag(t);
            case 8 -> flail(t, stopped);
            case FoundryClock.TOW -> tow(t, stopped, FoundryClock.towLength(flags));
            case 10 -> topple(t);
            case FoundryClock.SUNDER -> sunder(SunderPose.at(t), t, this, null, null);
        }
        // A clean dodge opens the doors on the final shoulder contact. F6 has its own release gesture.
        if (exposure >= 0 && skill != 6) {
            door = smooth(exposure / 7) * smooth((FoundryClock.EXPOSED - exposure) / 9);
            vent += door;
            fan += door;
            drop += .62 * door;
            pitch -= 11 * door;
            nod -= 13 * door;
            left.spread += 15 * door;
            right.spread += 15 * door;
        }
        if (phase == 4 && !left.tool.detached) {
            double drag = skill == 2 ? hold(t, 16, 40, 70, 98) : skill == 1 ? hold(t, 8, 30, 53, 78) : 0;
            left.tool.target(-6.82 - .87 * drag, 3.055, .88 - 6.36 * drag, -.57 * drag, 0, 0);
            left.tool.swing(drag);
            tension = drag * .82;
        }
        if (skill != FoundryClock.SUNDER) drop = Math.max(0, drop);
        right.plant(drop, lean);
        left.plant(drop, lean);
    }

    void sync(EntityOldEcho echo, float partial) {
        int flags = echo.foundryFlags();
        if (flags >>> 1 != 0 && (action == 8 || action == FoundryClock.TOW))
            sample(action, echo.getSkillTicks() + (double) partial, 4, -1, flags);
        if ((flags & FoundryClock.HOT) != 0) heat = Math.max(.67, heat);
        if (action >= 0 && echo.foundryArmored()) {
            int left = echo.foundryArmorTicks();
            sealed(FoundryClock.ARMOR_TICKS - left + partial);
            if (action == 0) follow(
                echo.ticksExisted + partial,
                echo.posX - echo.prevPosX,
                echo.posZ - echo.prevPosZ,
                echo.rotationYaw);
        }
        if (action == 6 && echo.getSkillTicks() >= 32 && !echo.isExposed()) heat = -.58;
        if (action == -1) {
            left.tool.target(-6.82, 3.055, .88, 0, 0, 0);
            left.tool.swing(0);
        }
        if (action != 0 || echo.getCombatPhase() != 4) return;
        if (echo.getPhaseLockTicks() > 0) {
            double age = 60 - echo.getPhaseLockTicks() + partial;
            double jerk = arc(age, 1, 17), split = smooth(unit(age, 15, 32));
            left.tool.target(
                -5.3 - 1.52 * split - 1.5 * jerk,
                3.055 + 3.12 * jerk + .55 * arc(age, 32, 39),
                .88 + 1.8 * jerk,
                0,
                0,
                0);
            left.tool.detached = age >= 15;
            if (left.tool.detached) left.tool.swing(0);
            roll = -16 * jerk + 8 * arc(age, 17, 27);
            yaw = -18 * jerk;
            drop = .82 * arc(age, 20, 39);
            right.plant(drop, 0);
            left.plant(drop, 0);
        } else {
            double move = smooth(Math.hypot(echo.posX - echo.prevPosX, echo.posZ - echo.prevPosZ) / .25);
            left.tool.target(-6.82, 3.055, .88 - 2.38 * move, 0, 0, 0);
            left.tool.swing(move * .53);
            follow(echo.ticksExisted + partial, echo.posX - echo.prevPosX, echo.posZ - echo.prevPosZ, echo.rotationYaw);
        }
    }

    /** Compression at the third latch flows straight into the following attack. Never move a live hit surface. */
    void sealed(double age) {
        sealedAge = age;
        shell = 1;
        heat = -.78;
        vent = 0;
        if (age >= 12) return;
        double settle = 1 - smooth(age / 12), lock = strike(age, 0);
        drop += (1.14 + .57 * lock) * settle;
        lean += (.77 + .37 * lock) * settle;
        pitch += (-13 + 7 * lock) * settle;
        nod -= 14 * settle;
        left.collar += (.6 - .73 * lock) * settle;
        right.collar += (.6 - .73 * lock) * settle;
        left.tool.unlock(-1, 1 - smooth(age / 10));
        right.tool.unlock(1, 1 - smooth((age - 2) / 10));
        left.lateral += 1.24 * settle;
        right.lateral -= 1.24 * settle;
        left.foot -= 3.7 * settle;
        right.foot += 1.49 * settle;
        left.plant(drop, lean);
        right.plant(drop, lean);
    }

    void cable(EntityOldEcho owner, float partial) {
        if (shell > 0) seams();
        // Only the loaded joint spills light onto nearby steel. Keep the material-only fallback on low settings.
        if (radiance > .02 && TechniqueLight.volumeReady()) try (TechniqueLight light = TechniqueLight.begin(frame)) {
            light.pulse(0xFF883C, radiance, source.x, source.y, source.z, .91, 3.42);
        }
        // The girder pass draws this span together with the load.
        if (action == FoundryClock.SUNDER && owner.getSkillTicks() >= 10 && owner.getSkillTicks() <= 180) return;
        line.draw(left.tool, tension, frame, owner.getDeathAlpha(partial));
    }

    /** The seam rides the breastplate even if the owner turns or charges while the armour is up. */
    private void seams() {
        double age = sealedAge < 0 ? frame : 32 + sealedAge;
        if (age < 20) return;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(shift, 5.6 - drop, .3225 - lean);
            GL11.glRotated(roll, 0, 0, 1);
            GL11.glRotated(yaw, 0, 1, 0);
            GL11.glRotated(pitch, 1, 0, 0);
            try (TechniqueLight light = TechniqueLight.begin(age)) {
                for (int row = 0; row < 3; row++) {
                    double closed = latch(row);
                    if (closed < .8) continue;
                    double y = 2.31 + 1.17 * row, t = age - 22 - row * 5;
                    double flash = pulse(t, 2, .5, 5);
                    double ember = (.28 + .04 * Math.cos(.11 * age)) * smooth((closed - .8) * 5);
                    light.tube(TechniqueLight.HEAT, 0xDC3214, ember, 0, y - .52, -4.16, 0, y + .52, -4.16, .13, .73);
                    if (flash <= 0) continue;
                    light.pulse(0xFFF0BD, flash, 0, y, -4.24, .79, 2.41);
                    for (int side = -1; side <= 1; side += 2) {
                        double reach = side * 3.9 * smooth((t + 1) / 6);
                        light.beam(TechniqueLight.SPARK, 0xFFD89A, flash, reach, y, -4.17, 0, y, -4.17, .14, .03);
                    }
                }
            }
        }
    }

    /** The third housing still stows the eight leaves. Deploy them only while its doors open. */
    boolean petals(String name) {
        return action >= 5 && action <= 7 && door > .01 && name.startsWith("arc_");
    }

    /** Local furnace lip, including the permanent extension of the current combat form. */
    public void nozzle(int skill, double t, int phase, Vector3d tip) {
        sample(skill, t, phase, -1);
        tip.set(0, 3.43, -2.9625 - (phase == 4 ? 1.19 : .61) - .67 * vent)
            .rotateX(toRadians(pitch))
            .rotateY(toRadians(yaw))
            .rotateZ(toRadians(roll))
            .add(shift, 5.6 - drop, .3225 - lean)
            .mul(-1, 1, -1);
    }

    /** The exposed leaves darken one at a time. Their moving lights and material share this clock. */
    public static double petalPower(int leaf, double age) {
        double end = (leaf + 1) * FoundryClock.EXPOSED / 8.0;
        return 1 - smooth((age - end + 2) / 2);
    }

    /** Use the same local furnace plane as nozzle(), including the roll of each piston stroke. */
    public void rim(Vector3d lip, int leaf, int phase, Vector3d point) {
        double a = leaf * Math.PI / 4;
        // Centre of the original arc_n__glow strip relative to the hinge, then relative to the furnace lip.
        point.set(.365, 0, -.2)
            .rotateZ(.23 * door)
            .add(1.14 + .58 * door, 0, 1.3 - .89 * door + (phase == 3 ? 1.5 * (1 - door) : 0))
            .rotateZ(a)
            .rotateX(toRadians(pitch))
            .rotateY(toRadians(yaw))
            .rotateZ(toRadians(roll))
            .mul(-1, 1, -1)
            .add(lip);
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
        // Shoulder settles over the pinned ram after contact. The die stays on the very same tile.
        double echo = contact(1, 1);
        double press = arc(t, 42, 50) + 1.84 * pulse(t - echo, 4, 1, 6);
        drop = 1.83 * fold + 2.19 * bend + .44 * kick - .99 * pry + .52 * arc(t, 61, 69);
        lean = -.88 * fold + .84 * brace + 1.69 * stride + .5 * bend - .65 * pry;
        shift = -1.23 * wind + 1.18 * bend + .66 * pry;
        yaw = Math.toDegrees(1.07 * wind - 1.14 * bend + .43 * pry - .12 * kick);
        pitch = Math.toDegrees(-.96 * bend + .54 * wind - .52 * fold + .38 * pry);
        roll = Math.toDegrees(-.36 * wind + .42 * bend - .31 * pry);
        nod = 14 * wind - 11 * bend - 7 * press;
        drop += .39 * press;
        roll += 5 * press;
        fan = .51 * wind + .72 * down;
        vent = .55 * pulse(t - 42, 2, 3, 12) + .71 * pulse(t - echo, 2, 1, 8);
        right.collar = wind - .7 * kick - .41 * press + .47 * pry;
        left.collar = -.42 * brace + .36 * pry;
        right.pressure = Math.max(wind, .66 * down + .25 * press);
        // The bracing arm carries the weight but its piston never fires.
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
        // Recoil reaches the cable socket when the split lane buckles, including the detached tether pass.
        double rebound = t - contact(FoundryClock.SUNDER, 1);
        double buckle = pulse(rebound, 3, 1, 8);
        drop += .68 * buckle;
        pitch -= .16 * buckle;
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
        pose.nod += 13 * launch - 9 * kick - 11 * buckle;
        pose.left.collar = arc(t, 0, 25) - .53 * draw + .65 * launch;
        pose.right.collar = .79 * brace - .95 * bay.catchQ + launch - .75 * kick - .67 * buckle;
        pose.left.pressure = hook + .54 * buckle;
        pose.right.pressure = .6 * hold(t, 29, 93, 115, 152) + .4 * (bay.catchQ + pulse(t - 108, 9, 1, 6) + buckle);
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
        pitch = -18 * brace - 34 * run - 21 * brake + 6 * recover - 4.8 * strike(stop, 0);
        nod = -22 * brace - 5 * run - 8 * brake;
        yaw = -17 * brace - 46 * run + 5 * stride - 13 * brake;
        roll = 5 * brace + 9 * run + 3 * stride - 7 * brake;
        right.spread += 11 * run;
        left.spread += 13 * run;
        right.arm += 43 * press - 7 * stride;
        left.arm += 25 * press + 12 * stride;
        right.collar = .92 * run + .26 * stride - .61 * brake;
        left.collar = -.38 * brace - .39 * stride + .52 * brake;
        right.elbow += 42 * press;
        left.elbow += 26 * press;
        right.ram = left.ram = .73 * run - 1.35 * brake;
        fan = .54 * press + .8 * brake;
        right.pressure = Math.max(brace, .78 * run + .22 * stride);
        left.pressure = Math.max(.36 * run - .22 * stride, .69 * brake);
    }

    /** Mobile attacks circle or retreat while their warning stays fixed. Step only if the body actually moved. */
    void follow(double elapsed, double dx, double dz, float facing) {
        double length = Math.hypot(dx, dz);
        if (elapsed < 0 || length < .001 || action == 9) return;
        double scale = Math.min(1, .4 / length), angle = toRadians(facing);
        double x = (-dx * Math.cos(angle) - dz * Math.sin(angle)) * scale;
        double z = (dx * Math.sin(angle) - dz * Math.cos(angle)) * scale;
        double weight = smooth(elapsed / 3) * smooth(length / .22);
        right.stride(elapsed, weight, x, z);
        left.stride(elapsed + 4, weight, x, z);
        right.plant(drop, lean);
        left.plant(drop, lean);
    }

    private static double strike(double t, double at) {
        return t <= at ? 0 : Math.sin((t - at) * .86) * Math.exp((at - t) * .22);
    }

    private void brace(double t) {
        shell = smooth(unit(t, 8, 32));
        double fold = hold(t, 10, 32, 81, 109), lock = strike(t, 32);
        drop = 1.14 * fold + .57 * lock + .48 * arc(t, 4, 17);
        lean = .77 * fold + .37 * lock;
        pitch = -13 * fold + 7 * lock;
        nod = -14 * shell;
        fan = -.5 * shell;
        heat = -.74 * shell;
        for (int i = 0; i < 3; i++) {
            double seat = strike(t, 22 + i * 5) * (1 - smooth(unit(t, 29, 32)));
            roll += (i == 1 ? -3.8 : 3.8) * seat;
            nod -= 3 * seat;
        }
        for (int s = -1; s <= 1; s += 2) {
            Side arm = s < 0 ? left : right;
            double lift = hold(t, s < 0 ? 1 : 10, s < 0 ? 21 : 29, 89, 114);
            double close = hold(t, 18, 32, 81, 104);
            arm.collar = lift - .4 * close - .73 * lock;
            arm.pressure = lift * (1 - close);
            arm.tool.target(
                s * (4.94 + 2.42 * arc(t, 2, 24) - 1.94 * close),
                3.24 + 4.39 * lift + 2.23 * arc(t, s < 0 ? 1 : 10, s < 0 ? 21 : 31) - .52 * lock,
                .26 + 5.42 * hold(t, 1, 20, 93, 114) + .33 * lock,
                -s * Math.PI * .5 * close,
                0,
                0);
            step(arm, t, s < 0 ? 2 : 12, s < 0 ? 12 : 22, s * 1.24, s < 0 ? 3.7 : -1.49, 1.97);
            step(arm, t, s < 0 ? 91 : 102, s < 0 ? 102 : 114, 0, 0, .92);
        }
    }

    private void pincer(double t) {
        double wide = hold(t, 4, 30, 74, 107), sweep = hold(t, 24, 42, 81, 105);
        double close = hold(t, 44, 63, 73, 94), grind = hold(t, 36, 43, 71, 91);
        double reach = hold(t, 34, 42, 79, 94), tug = arc(t, 79, 92);
        double kick = strike(t, 42), recoil = strike(t, 63);
        drop = 1.54 * arc(t, 1, 17) + 1.49 * grind + .81 * close + .31 * kick + .43 * recoil - .39 * tug;
        pitch = Math.toDegrees(.47 * wide - 1.07 * grind - .19 * close);
        roll = 11 * arc(t, 4, 23) - 8 * arc(t, 17, 35);
        lean = -.97 * wide + 2.55 * grind;
        fan = wide - grind + .83 * recoil;
        nod = -9 * grind + 5 * recoil;
        vent = hold(t, 60, 64, 70, 87);
        for (int s = -1; s <= 1; s += 2) {
            Side arm = s < 0 ? left : right;
            step(arm, t, s < 0 ? 2 : 15, s < 0 ? 15 : 29, s * 1.83, 1.34, 2.91);
            step(arm, t, s < 0 ? 79 : 94, s < 0 ? 94 : 109, 0, 0, 1.62);
            double wind = smooth(unit(t, s < 0 ? 1 : 9, 30)) * (1 - Math.pow(unit(t, 33, 42), 2.55));
            // Rest mesh: the two inward faces lie at z = -3.13. Seat them on the same seam, at t63.
            double x = mix(4.94, FoundryClock.jaw(t) + 1.0325, wide);
            arm.tool.target(
                s * (x + 1.48 * arc(t, 26, 41) + .56 * Math.max(0, recoil)),
                3.24 + 10.71 * wind - .588 * reach + 2.85 * tug,
                mix(.26, FoundryClock.JAW_Z - .12, sweep) - 4.68 * hold(t, 7, 23, 24, 36),
                -s * Math.PI * .5 * wide,
                0,
                s * .93 * wind);
            arm.collar = wind - .31 * grind - .48 * kick - .91 * recoil + .62 * tug;
            arm.pressure = .53 * wind + .49 * reach + .46 * pulse(t - 63, 9, 1, 5);
        }
    }

    private void jet(double t) {
        double plant = hold(t, 0, 31, 111, 143), fire = hold(t, 41, 46, 102, 120);
        double kick = strike(t, 46);
        yaw = FoundryClock.angle(5, t) * plant;
        double side = Math.sin(toRadians(yaw));
        pitch = Math.toDegrees(-.55 * plant + .34 * fire + .19 * kick);
        drop = 1.72 * plant - .66 * fire;
        lean = -1.62 * fire;
        shift = -.71 * side;
        roll = 16 * side + 4 * kick;
        nod = -8 * fire + 6 * kick;
        door = hold(t, 7, 35, 104, 132);
        fan = heat = hold(t, 4, 45, 105, 143);
        vent = fire;
        for (int s = -1; s <= 1; s += 2) {
            Side arm = s < 0 ? left : right;
            double brace = hold(t, s < 0 ? 5 : 13, s < 0 ? 24 : 32, 107, 147);
            arm.tool.target(
                s * (4.94 + 1.91 * brace),
                3.24 - .57 * brace + 4.76 * arc(t, s < 0 ? 4 : 13, s < 0 ? 24 : 32),
                .26 - 1.67 * brace - 2.37 * fire,
                s * .22 * brace,
                0,
                0);
            arm.collar = .34 * brace + .63 * s * side - .59 * kick;
            arm.pressure = (.62 + .37 * s * side) * fire;
            // Let the hips carry the sweep between two planted shoes.
            step(arm, t, s < 0 ? 1 : 10, s < 0 ? 11 : 23, s * 1.34, s * .58, 1.15);
            step(arm, t, s < 0 ? 108 : 126, s < 0 ? 126 : 147, 0, 0, .84);
        }
    }

    private void vent(double t, int phase) {
        door = hold(t, 18, 32, 86, 110);
        double surge = 0, recoil = 0, intake = 0, port = 0, starboard = 0, twist = 0;
        for (int i = 0; i < 3; i++) {
            int at = contact(FoundryClock.VENT, i);
            double age = t - at;
            // Right, left, then both pistons together. The final stroke lifts both rams overhead.
            double lift = pulse(age + 6, 11, 1, 5) * (1 + .19 * i);
            if (i != 1) starboard += lift;
            if (i != 0) port += lift;
            double blast = pulse(age, 3, 1, 11);
            surge += blast;
            recoil += strike(t, at) * (1 + i * .24);
            intake += arc(t, at - 14, at);
            twist += (i == 0 ? 1 : i == 1 ? -1 : .22) * (lift - .84 * blast);
        }
        vent = .37 * door + .63 * surge;
        heat = intake;
        double shake = Math.sin(t * 1.35) * surge;
        fan = door + .29 * shake + .4 * surge;
        nod = -17 * door + 16 * recoil + 6 * intake;
        pitch = -34 * door + 36 * surge - 13 * intake + 9 * recoil;
        roll = 8 * door + 6 * recoil - 17 * twist;
        shift = .66 * door - 1.24 * twist;
        drop = 1.66 * door + .92 * intake + .83 * recoil - 1.35 * pulse(t - contact(FoundryClock.VENT, 2) - 1, 2, 2, 9);
        lean = 1.14 * intake - 1.87 * surge;
        yaw = -6 * door + 24 * twist;
        right.collar = .84 * starboard - .49 * surge - .51 * recoil;
        left.collar = .84 * port - .49 * surge - .51 * recoil;
        right.pressure = Math.max(.73 * starboard, .62 * surge);
        left.pressure = Math.max(.73 * port, .62 * surge);
        double root = hold(t, 7, 22, 85, 108);
        right.tool.target(
            4.94 + 1.59 * root + 1.36 * starboard,
            3.24 - .588 * root + 7.43 * starboard + .69 * Math.max(0, recoil),
            .26 + 4.03 * root - 4.26 * starboard,
            -.14 * root,
            .36 * starboard,
            -.44 * starboard);
        double detached = phase == 4 ? 1 - root : 0;
        left.tool.target(
            -4.94 - 1.55 * root - 1.62 * port - 1.88 * detached,
            3.24 - .588 * root + 7.43 * port + .69 * Math.max(0, recoil) - .185 * detached,
            .26 + 4.03 * root - 4.26 * port + .62 * detached,
            .14 * root,
            .36 * port,
            .44 * port);
        if (phase == 4) left.tool.swing(.84 * root);
        step(right, t, 6, 20, .96, 1.93, 1.11);
        step(left, t, 34, 44, -1.39, -1.69, 1.41);
        step(right, t, 52, 62, 1.63, -.88, 1.84);
        step(left, t, 88, 101, 0, 0, 1.43);
        step(right, t, 102, 116, 0, 0, 1.26);
    }

    private void slag(double t) {
        double pour = hold(t, 1, 24, 110, 135);
        double stream = 0, kick = 0, draw = 0;
        for (int i = 0; i < 3; i++) {
            int hit = contact(FoundryClock.SLAG, i);
            stream += hold(t, hit - 10, hit, hit + 7, hit + 17);
            draw += arc(t, hit - 10, hit);
            kick += strike(t, hit);
        }
        door = pour;
        heat = hold(t, 6, 35, 92, 142);
        vent = .83 * stream;
        pitch = -45 * pour + 17 * stream + 9 * kick - 11 * draw;
        nod = -11 * pour + 12 * stream;
        drop = 1.83 * pour + .62 * kick + .86 * draw;
        roll = -7.5 * pour;
        shift = -.63 * pour;
        for (int s = -1; s <= 1; s += 2) {
            Side arm = s < 0 ? left : right;
            arm.tool.target(
                4.94 * s,
                3.24 - .58 * pour + 2.81 * arc(t, 2, 20) + 3.15 * draw,
                .26 + (s < 0 ? 3.71 : 1.33) * pour,
                -s * .39 * pour,
                0,
                0);
            arm.collar = .86 * draw - .31 * stream - .68 * kick;
            arm.pressure = .37 * draw + .73 * stream;
            step(arm, t, s < 0 ? 1 : 12, s < 0 ? 12 : 25, s * .94, -s * 1.18, 1.23);
            step(arm, t, s < 0 ? 115 : 131, s < 0 ? 131 : 150, 0, 0, 1.09);
        }
    }

    private static double flailAngle(double t) {
        return toRadians(FoundryClock.angle(8, t)) - 2 * Math.PI * (1 - smooth(unit(t, 8, 44)));
    }

    private static double flailReach(double lash, double wind) {
        return mix(6.82, FoundryClock.outer(8) - 5.34, lash) + 4.98 * wind;
    }

    /** Airborne wrist after pickup and before first ground contact. No extra rig samples for the afterglow. */
    public static void windingWrist(double t, Vector3d point) {
        double a = flailAngle(t), wind = hold(t, 9, 24, 34, 46);
        double reach = flailReach(hold(t, 18, 46, 103, 139), wind);
        point.set(reach * Math.sin(a), 3.055 + 7.32 * wind, reach * Math.cos(a));
    }

    private void flail(double t, int stopped) {
        boolean jam = stopped > 0 && t >= stopped;
        double live = jam ? stopped - 1 : t;
        double coil = hold(t, 0, 16, 114, 146), lash = hold(t, 18, 46, 103, 139);
        double wind = hold(t, 9, 24, 34, 46), drag = hold(t, 37, 46, 100, 114);
        double recovery = smooth(unit(t, 106, 148));
        double release = jam ? smooth(unit(t, stopped, stopped + 9)) : 0;
        double strike = strike(t, jam ? stopped : 100);
        double stumble = jam ? hold(t, stopped, stopped + 8, 105, 134) : hold(t, 98, 113, 119, 142);
        // Spin once behind the back, then follow the exact head angle. Only a clear strike follows through.
        double a = flailAngle(live);
        if (!jam) a += 2.68 * (1 - Math.pow(1 - unit(t, 100, 124), 2));
        double reach = flailReach(lash, wind) - .93 * release;
        double turn = a + Math.PI * .5 + .88 * coil + .34 * arc(t, 21, 37) - .41 * release;
        double recoverYaw = jam ? Math.rint(turn / (2 * Math.PI)) * 2 * Math.PI : 2 * Math.PI;
        double yawAngle = mix(turn, recoverYaw, recovery);
        yaw = Math.toDegrees(yawAngle);
        roll = Math.toDegrees(.36 * coil * Math.cos(a) - .47 * stumble + .16 * strike);
        pitch = -24 * lash - 7 * strike(t, 46) - 19 * stumble;
        shift = -1.34 * Math.sin(a) * lash + 1.09 * stumble;
        lean = -1.38 * Math.cos(a) * lash;
        drop = 1.32 * drag + 1.66 * arc(t, 6, 19)
            - .37 * wind
            + .48 * strike(t, 46)
            + 1.94 * stumble
            - 1.2 * drag * stumble;
        fan = wind;
        tension = lash * (1 - .8 * release);
        double snap = smooth(unit(t, 0, 13)) * (1 - recovery);
        double carry = jam ? 0 : arc(t, 100, 129);
        double socket = t < 13 ? mix(-2 * Math.PI, a, snap) : mix(a, jam ? 0 : 2 * Math.PI, recovery);
        left.tool.target(
            mix(-6.82, reach * Math.sin(a), snap),
            3.055 + 7.32 * wind + 7.81 * carry + (jam ? 1.47 * arc(t, 106, 132) : 0),
            mix(.88, reach * Math.cos(a), snap),
            socket,
            .54 * wind,
            .74 * carry + .17 * strike);
        left.tool.swing(tension);
        left.collar = wind - .55 * stumble - .78 * strike;
        right.collar = -.39 * wind + .49 * drag + .43 * strike;
        left.pressure = jam ? 0 : Math.max(.62 * wind, drag);
        right.pressure = .53 * tension;
        right.tool.target(
            6.13 * Math.cos(yawAngle) + .72 * stumble,
            Math.max(2.66, 3.26 + 1.12 * coil + 2.72 * drag - 1.49 * stumble + .77 * arc(t, 104, 119)),
            -6.13 * Math.sin(yawAngle),
            yawAngle,
            0,
            0);
        step(right, t, 7, 18, 1.48, -1.94, 2.23);
        step(left, t, 19, 32, -1.36, 2.51, 3.14);
        step(right, t, 39, 49, 1.75, 1.1, 2.51);
        step(left, t, 62, 74, -1.56, -1.87, 2.38);
        step(right, t, 87, 99, .88, -2.71, 2.77);
        step(left, t, 103, 113, -.44, 2.87, 3.06);
        step(left, t, 119, 132, 0, 0, .84);
        step(right, t, 132, 146, 0, 0, .88);
    }

    private void tow(double t, int stopped, double distance) {
        boolean jam = stopped > 0 && t >= stopped;
        int end = jam ? stopped : 72;
        double hook = hold(t, 17, 32, 79, 102), raise = hold(t, 1, 14, 21, 32);
        double tug = hold(t, 29, 37, end, end + 19), pull = hold(t, 30, 42, end - 4, end + 14);
        double fly = arc(t, 43, 67) * (jam ? 1 - smooth(unit(t, end, end + 6)) : 1);
        double brake = hold(t, jam ? end : 63, end + 1, end + 11, end + 32);
        double remaining = distance * (1 - FoundryClock.pull(t));
        double kick = strike(t, end);
        vault = 2.12 * fly;
        tension = tug;
        pitch = Math.toDegrees(-.34 * tug + .34 * raise - .39 * brake);
        roll = Math.toDegrees(-.47 * tug + .31 * raise + .33 * brake);
        drop = 1.83 * hold(t, 21, 34, 36, 44) + 1.97 * brake + .42 * strike(t, 32) + .54 * kick;
        yaw = Math.toDegrees(1.23 * raise - 1.39 * tug + .48 * kick);
        shift = .86 * raise - 1.51 * pull - .69 * brake;
        lean = .94 * tug;
        // The planted socket stays in world space. Release it into one tangential whip after the impact.
        double wind = jam ? 0 : hold(t, 72, FoundryClock.LASH, 118, 146);
        double turn = toRadians(FoundryClock.angle(FoundryClock.TOW, t));
        double reach = FoundryClock.outer(FoundryClock.TOW) - 5.34;
        double recoil = jam ? 0 : strike(t, 118);
        double lift = jam ? 0 : arc(t, 72, 88) + arc(t, 118, 146);
        double socketX = mix(-6.82, FoundryClock.HOOK_X, hook) - 1.42 * arc(t, 17, 32);
        double socketZ = mix(.88, FoundryClock.HOOK_Z + remaining, hook) - 5.37 * raise;
        tension = Math.max(tug, wind);
        yaw = mix(yaw, Math.toDegrees(turn) * .83 + 13 * recoil, wind);
        roll += 19 * Math.sin(turn) * wind;
        lean += 1.18 * Math.cos(turn) * wind;
        drop += 1.09 * wind + .49 * recoil;
        pitch -= 19 * wind;
        fan = wind;
        left.tool.target(
            mix(socketX, reach * Math.sin(turn), wind),
            3.055 + 10.91 * raise + 2.46 * arc(t, 17, 32) + 4.88 * lift,
            mix(socketZ, reach * Math.cos(turn), wind),
            mix(-.82 * hook, turn, wind),
            0,
            -1.03 * raise + .63 * lift);
        left.tool.swing(Math.max(hook, wind));
        left.collar = raise - .62 * tug + .77 * lift - .53 * recoil;
        right.collar = .58 * fly - .47 * brake - .72 * kick + .43 * wind;
        left.pressure = Math.max(.63 * raise + .74 * tug, wind);
        right.pressure = .83 * brake + .41 * lift;
        nod = -14 * tug + 12 * fly - 11 * kick + 9 * lift;
        right.tool.target(
            4.94 - 2.34 * pull + 1.61 * wind,
            mix(3.31 + 3.5 * fly, 2.66, brake) + 2.45 * wind,
            .26 + 4.56 * tug - 4.11 * Math.sin(turn) * wind,
            0,
            0,
            0);
        step(right, t, 5, 19, 1.06, -2.54, 2.47);
        step(left, t, 26, 38, -2.43, 2.13, 2.81);
        step(right, t, 39, 69, 1.16, 2.24, 2.71);
        step(left, t, 43, 64, -1.43, -.81, 3.52);
        step(right, t, 70, 78, -.51, 2.55, 1.31);
        step(left, t, 76, 88, -1.66, 2.7, 1.4);
        step(right, t, 93, 104, 1.39, -2.66, 1.95);
        step(left, t, 111, 125, 0, 0, 1.66);
        step(right, t, 128, 143, 0, 0, 1.18);
        if (jam) {
            double stop = smooth(unit(t, end, end + 6));
            right.lift *= 1 - stop;
            left.lift *= 1 - stop;
        }
    }

    /** Pitch the complete chassis, including the ankles. The planted right arm works in world space. */
    private void topple(double t) {
        double rise = hold(t, 0, 35, 43, 61), tip = hold(t, 25, 61, 96, 137);
        double prep = hold(t, 3, 22, 26, 35), jump = arc(t, 33, 62);
        double pry = .14 * arc(t, 78, 93) + .23 * arc(t, 95, 106);
        double fall = Math.pow(unit(t, 46, 62), 2.56) * (1 - smooth(unit(t, 104, 139))) * (1 - pry);
        // The deck arrests the downward stroke. Two small bounces dissipate before the machine pries itself up.
        double shock = .66 * arc(t, 62, 65.7) + .13 * arc(t, 65.7, 68.2);
        rootPitch = -1.52 * fall + .46 * jump + .045 * shock;
        rootRoll = .13 * jump + .16 * pry;
        vent = .59 * hold(t, 60, 65, 74, 107);
        // Rotate back over the toe and the extending furnace lip; neither may travel through the deck.
        vault = (3.595 + .67 * vent) * Math.sin(1.52 * fall) + 9.13 * jump + .31 * shock;
        // Steam catches the tilted front plate, then drops it a second time against the wider deck.
        double second = contact(FoundryClock.FALL, 1);
        vault += 1.59 * arc(t, second - 13, second) + .36 * arc(t, second, second + 5);
        drift = 1.1 * fall;
        drop = 2.56 * prep + .81 * arc(t, 104, 133);
        pitch = -35 * prep + 11 * rise;
        door = .81 * tip * (1 - hold(t, 46, 62, 108, 128));
        shift = 1.03 * prep;
        roll = 13 * prep - 14 * jump;
        heat = .82 * hold(t, 0, 47, 73, 120);
        tension = .5 * tip;
        double catchArm = pulse(t - second, 5, 1, 9);
        right.collar = jump - .88 * shock - .58 * catchArm + 2.65 * pry;
        left.collar = .57 * jump - .83 * shock - .51 * catchArm;
        right.pressure = .55 * tip + .42 * catchArm + 1.69 * pry;
        left.pressure = jump;
        nod = -11 * prep + 16 * jump - 13 * shock + 31 * pry;
        left.tool.target(-6.82 - 2.41 * jump, 3.055 + 5.47 * jump, .88 + 5.42 * tip - 5.34 * jump, 0, 0, 0);
        left.tool.swing(tip);
        right.tool.target(
            6.69 + 1.1 * rise + 2 * jump,
            3.24 - .588 * hold(t, 0, 21, 104, 136) + 14.57 * jump,
            1.1 + 3.45 * rise + 8.3 * fall - 6.33 * jump,
            0,
            0,
            .81 * jump);
        step(left, t, 1, 12, -1.28, -1.28, 2.15);
        step(right, t, 12, 23, 1.28, 1.28, 2.15);
        right.foot += 1.48 * smooth(unit(t, 35, 58));
        step(left, t, 108, 122, 0, 0, 1.16);
        step(right, t, 122, 137, 0, 0, 1.16);
    }

    /** Keep a cold housing on the unladen side. The exposed coal bed is the only white-hot surface. */
    float illumination() {
        return (float) power;
    }

    static float light(FoundryMotion pose, String bone) {
        double power = pose == null ? 1 : pose.power;
        if (bone.equals("head__glow")) return (float) (.78 * power);
        boolean cell = bone.equals("furnace__glow") || bone.equals("core__glow");
        if (pose != null && bone.startsWith("mantlet_") && pose.shell > 0) {
            int row = bone.charAt(10) - '0';
            double t = pose.sealedAge < 0 ? pose.frame : 32 + pose.sealedAge;
            double flash = pulse(t - 22 - row * 5, 2, 1, 5);
            return (float) (power * (.16 + .22 * pose.latch(row) + .62 * flash));
        }
        double open = pose == null ? 0 : pose.door;
        if (cell) {
            double heat = pose == null ? 0 : pose.heat;
            return (float) (power * (.39 + .61 * open + .39 * Math.max(0, heat) * (1 - open))
                * (1 + Math.min(0, heat)));
        }
        if (pose == null) return .17f;
        if (bone.startsWith("arc_") && pose.action == FoundryClock.VENT) {
            double age = pose.frame - contact(FoundryClock.VENT, 0);
            double lit = pose.heat < 0 ? 0 : petalPower(bone.charAt(4) - '0', age);
            return (float) (.17 + .8 * open * lit);
        }
        Side side = bone.contains("_r") ? pose.right : bone.contains("_l") ? pose.left : null;
        double pressure = side == null ? pose.vent : side.pressure;
        boolean cap = bone.startsWith("shoulder_");
        if (cap && side != null && pressure > 0) pressure = Math.max(pressure, .85 * Math.abs(side.collar));
        if (cap && pose.action == 2) pressure *= 1 - open;
        double load = cap ? .78 : bone.startsWith("ram_") ? .72 : .56;
        return (float) (power * (.17 + load * Math.min(1, Math.max(0, pressure)) * (1 - .45 * open)));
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
            case "root" -> out.translate(0, vault, drift)
                .rotateZ(rootRoll)
                .rotateX(rootPitch);
            case "body" -> out.translate(0, -drop, -lean);
            case "torso" -> out.translate(shift, 0, 0)
                .rotateZYX(toRadians(roll), toRadians(yaw), toRadians(pitch));
            case "head" -> out.rotateYXZ(
                action == 8 ? -.55 * Math.sin(toRadians(yaw)) : toRadians(-.55 * yaw),
                toRadians(nod - .44 * pitch),
                toRadians(-.38 * roll));
            case "furnace" -> out.translate(0, 0, -.67 * vent);
            case "door_l", "door_r" -> out.rotateY(toRadians(-s * 106 * door));
            case "foot_l", "foot_r" -> out.translate(limb.lateral, limb.lift, limb.foot);
            case "leg_l", "leg_r" -> out.rotateZ(limb.bank)
                .rotateX(limb.thigh);
            case "shin_l", "shin_r" -> {
                out.rotateX(limb.knee);
                if (action > 0) seatGuard(parent, out, s);
            }
            // The shoulder cap travels on its own slide. Its recoil must never shift the wrist or the locked plates.
            case "shoulder_l", "shoulder_r" -> {
                double clamp = sealedAge < 0 ? shell : 1 - smooth(sealedAge / 12);
                out.translate(0, .54 * limb.collar, 0)
                    .rotateZ(
                        s * (toRadians(limb.spread * .32 + 3 * fan) + .23 * limb.collar + .14 * vent + .19 * clamp))
                    .rotateY(-s * .54 * clamp)
                    .rotateX(toRadians(limb.arm * .16));
                if (s < 0 && (action == 2 || action == FoundryClock.FALL || action == FoundryClock.SUNDER)) {
                    out.transformPosition(-1.7, .73, -3.12, source);
                    parent.transformPosition(source);
                    radiance = .86 * limb.pressure;
                }
            }
            case "breaker_r" -> {
                if (action == 1) {
                    out.translate(0, 1.12 * hold(frame, 2, 26, 38, 40), 0);
                    out.transformPosition(.06, -1.54, -3.1, source);
                    parent.transformPosition(source);
                    radiance = limb.pressure;
                }
            }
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
                if (shell > 0 && name.startsWith("plate_") && name.length() == 9) {
                    double seal = latch(name.charAt(8) - '0');
                    out.translate(0, 0, -.58 * seal);
                } else if (shell > 0 && name.startsWith("mantlet_") && !name.endsWith("__glow")) {
                    lockPanel(parent, out, s, name.charAt(10) - '0');
                } else if (action == 6 && name.startsWith("mantlet_") && !name.endsWith("__glow")) {
                    int row = name.charAt(10) - '0';
                    double flare = hold(frame, 3 + row * 6, 17 + row * 6, 72 + row * 4, 96 + row * 3);
                    out.rotateZ(s * 1.15 * flare)
                        .rotateX(-.51 * flare);
                } else if (name.startsWith("mantlet_") && !name.endsWith("__glow"))
                    out.rotateZ(toRadians(s * (7 + 3 * (name.charAt(10) - '0')) * fan));
                else if (door > 0 && name.startsWith("arc_") && name.length() == 5) {
                    double angle = (name.charAt(4) - '0') * Math.PI / 4;
                    if (form <= 120 && petals(name)) out.rotateZ(toRadians(-92))
                        .translate(0, 0, 1.5 * (1 - door));
                    out.translate(.58 * Math.cos(angle) * door, .58 * Math.sin(angle) * door, -.89 * door)
                        .rotateZ(.23 * door);
                }
            }
        }
    }

    // Eight support points of dc-02's cast shin guard, mirrored across the bind pose.
    private static final double[] SHIN_RIM = { 1.07, 1.299, -2.25, .552, 1.82, -2.25, .294, 3.141, -2.25, .544, .977,
        -1.227, .922, 2.617, -2.539, .505, 3.094, -2.375, .87, .794, 1.297, .74, 2.531, -2.461 };

    /** The guard retracts around the leg when its flared lower rim meets the floor. */
    private void seatGuard(Matrix4d parent, Matrix4d out, int s) {
        shoe.set(parent)
            .mul(out)
            .translate(-s * 1.54, -3.11, -.2525);
        double low = 0;
        for (int i = 0; i < SHIN_RIM.length; i += 3) low = Math.min(
            low,
            shoe.m31() + s * shoe.m01() * SHIN_RIM[i]
                + shoe.m11() * SHIN_RIM[i + 1]
                + shoe.m21() * SHIN_RIM[i + 2]
                - .012);
        if (low < 0) out.translate(-shoe.m01() * low, -shoe.m11() * low, -shoe.m21() * low);
    }

    /** Opposite pairs close from below on beats 22, 27 and 32. The upper pair peels away first. */
    double latch(int row) {
        if (sealedAge < 0) return smooth(unit(frame, 8 + row * 5, 22 + row * 5));
        return smooth((FoundryClock.ARMOR_TICKS - sealedAge - row * 2) / 9);
    }

    /** Fold each of the six existing shoulder plates onto its own horizontal chest latch. */
    private void lockPanel(Matrix4d parent, Matrix4d out, int side, int row) {
        double closed = latch(row);
        shoe.set(parent)
            .invertAffine()
            .translate(shift, 5.6 - drop, .3225 - lean)
            .rotateZYX(toRadians(roll), toRadians(yaw), toRadians(pitch))
            .translate(side * (5.55 - .57 * row), 2.31 + 1.17 * row, -3.72)
            .rotateZ(-side * Math.PI * .5);
        shoe.getNormalizedRotation(level);
        out.translation(shoe.m30() * closed, shoe.m31() * closed, shoe.m32() * closed)
            .rotate(
                rotation.identity()
                    .slerp(level, closed));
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
